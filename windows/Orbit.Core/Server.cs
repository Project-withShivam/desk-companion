using System.Collections.Concurrent;
using System.Net;
using System.Net.Security;
using System.Net.Sockets;
using System.Runtime.CompilerServices;
using System.Security.Authentication;
using System.Text;
using Orbit.Core.Claude;
using Orbit.Core.Deck;
using Orbit.Core.Discover;

namespace Orbit.Core;

public sealed class Server : IAsyncDisposable
{
    private const int MaxConnections = 16;
    /// <summary>Not-yet-signed-in connections from one address, so one device cannot take every place.</summary>
    private const int MaxStrangers = 4;
    private readonly Store _store;
    private readonly PairingCodes _codes;
    private readonly Actions _actions;
    private readonly Log _log;
    private readonly CancellationTokenSource _stop = new();
    private readonly TcpListener _tcp;
    private readonly UdpClient _udp;
    private readonly ConcurrentDictionary<TcpClient, string?> _clients = new();
    private readonly ConcurrentDictionary<TcpClient, Link> _deckPhones = new();
    private readonly DeckService? _deck;
    private readonly DiscoverService? _discover;
    private readonly Func<bool>? _playing;
    private readonly Func<PcStats>? _stats;
    private Claude.Monitor? _claude;
    private readonly ConcurrentDictionary<TcpClient, Watcher> _watchers = new();

    /// <summary>A phone that shows Claude Code: what it has open, and whether an update is on its way.</summary>
    private sealed class Watcher(Link link)
    {
        public Link Link => link;
        public string? Session;
        public int BoardDue, FeedDue;
    }

    public void Watch(Claude.Monitor monitor)
    {
        _claude = monitor;
        monitor.Watchers = () => _watchers.Count;
        monitor.Changed += session =>
        {
            foreach (var watcher in _watchers.Values)
            {
                if (session is null) Later(watcher, ref watcher.BoardDue, () => SendBoard(watcher));
                if (watcher.Session is { } open && (session is null || session == open))
                    Later(watcher, ref watcher.FeedDue, () => SendFeed(watcher));
            }
        };
    }

    /// <summary>Many events arrive together, so updates are gathered for a moment and sent once.</summary>
    private void Later(Watcher watcher, ref int due, Func<Task> send)
    {
        if (Interlocked.Exchange(ref due, 1) == 1) return;
        var board = Unsafe.AreSame(ref due, ref watcher.BoardDue);
        _ = Task.Run(async () =>
        {
            try
            {
                await Task.Delay(250, _stop.Token);
                Interlocked.Exchange(ref board ? ref watcher.BoardDue : ref watcher.FeedDue, 0);
                await send();
            }
            catch (Exception e) when (e is IOException or ObjectDisposedException or OperationCanceledException) { }
        });
    }

    private async Task SendBoard(Watcher watcher)
    {
        // Cards go first, one line each, so the board never names a card the phone does not have.
        foreach (var card in _claude!.Waiting()) await watcher.Link.Send(new Message { T = "claudeCard", Ask = card }, _stop.Token);
        await watcher.Link.Send(new Message { T = "claude", Board = _claude.Board() }, _stop.Token);
    }

    private Task SendFeed(Watcher watcher) => watcher.Session is { } s
        ? watcher.Link.Send(new Message { T = "claudeFeed", Session = s, Feed = _claude!.Feed(s) }, _stop.Token)
        : Task.CompletedTask;

    private void Unwatch(TcpClient client)
    {
        if (_watchers.TryRemove(client, out _) && _watchers.IsEmpty) _claude?.Release();
    }

    /// <summary>One signed-in connection; replies can come from more than one task, so writes take turns.</summary>
    private sealed class Link(Stream stream)
    {
        private readonly SemaphoreSlim _turn = new(1);
        public async Task Send(Message message, CancellationToken token)
        {
            await _turn.WaitAsync(token);
            try { await Server.Send(stream, message, token); }
            finally { _turn.Release(); }
        }
    }

    public int Port { get; }
    public int DiscoveryPort { get; }

    /// <summary>Raised when a phone pairs, connects or leaves.</summary>
    public event Action? Changed;

    public Server(Store store, PairingCodes codes, Actions actions, Log log, IPAddress bind,
        int port = Protocol.TcpPort, int udpPort = Protocol.UdpPort, DeckService? deck = null, DiscoverService? discover = null, Func<bool>? playing = null, Func<PcStats>? stats = null)
    {
        _stats = stats;
        _discover = discover;
        _playing = playing;
        (_store, _codes, _actions, _log, _deck) = (store, codes, actions, log, deck);
        if (_deck is not null) _deck.Store.Changed += PushDeck;
        _tcp = new TcpListener(bind, port);
        _tcp.Start();
        Port = ((IPEndPoint)_tcp.LocalEndpoint).Port;
        _udp = new UdpClient(new IPEndPoint(bind, udpPort));
        DiscoveryPort = ((IPEndPoint)_udp.Client.LocalEndPoint!).Port;
        _ = AcceptLoop();
        _ = DiscoveryLoop();
    }

    public bool IsConnected(string deviceId) => _clients.Values.Contains(deviceId);

    public void Remove(string deviceId)
    {
        _store.Remove(deviceId);
        foreach (var pair in _clients.Where(p => p.Value == deviceId)) pair.Key.Close();
        _log.Add("Phone removed");
        Changed?.Invoke();
    }

    private async Task AcceptLoop()
    {
        while (!_stop.IsCancellationRequested)
        {
            try
            {
                var client = await _tcp.AcceptTcpClientAsync(_stop.Token);
                var address = (client.Client.RemoteEndPoint as IPEndPoint)?.Address;
                var strangers = _clients.Count(p => p.Value is null && Address(p.Key)?.Equals(address) == true);
                if (_clients.Count >= MaxConnections || strangers >= MaxStrangers) { client.Close(); continue; }
                _clients[client] = null;
                _ = Serve(client);
            }
            catch (OperationCanceledException) { return; }
            catch (SocketException e) { _log.Add($"Accept failed: {e.SocketErrorCode}"); await Task.Delay(500); }
        }
    }

    private static IPAddress? Address(TcpClient client)
    {
        try { return (client.Client?.RemoteEndPoint as IPEndPoint)?.Address; }
        catch (Exception e) when (e is SocketException or ObjectDisposedException) { return null; }
    }

    private async Task Serve(TcpClient client)
    {
        Device? device = null;
        try
        {
            client.NoDelay = true;
            var from = ((IPEndPoint)client.Client.RemoteEndPoint!).Address;
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(_stop.Token);
            timeout.CancelAfter(TimeSpan.FromSeconds(10));
            await using var tls = new SslStream(client.GetStream());
            await tls.AuthenticateAsServerAsync(new SslServerAuthenticationOptions
            {
                ServerCertificate = _store.Certificate,
                EnabledSslProtocols = SslProtocols.Tls12 | SslProtocols.Tls13,
            }, timeout.Token);

            var reader = new LineReader(tls);
            var first = Message.Parse(await reader.ReadLine(timeout.Token) ?? "");
            if (first is null || first.V != Protocol.Version) return;

            Message answer;
            if (first.T == "pair" && _codes.Claim(first.Code))
            {
                var name = string.IsNullOrWhiteSpace(first.Name) ? "Phone" : first.Name.Trim();
                (device, var key) = _store.AddDevice(name.Length > 40 ? name[..40] : name);
                answer = new Message { T = "paired", DeviceId = device.Id, Key = key, PcName = Environment.MachineName };
                _log.Add($"Paired a new phone from {from}");
            }
            else if (first.T == "hello" && (device = _store.Authenticate(first.DeviceId, first.Key)) is not null)
            {
                answer = new Message { T = "welcome", PcName = Environment.MachineName };
                _log.Add($"Phone connected from {from}");
            }
            else
            {
                var reason = first.T == "pair" ? "bad_code" : "unpaired";
                _log.Add($"Refused {from}: {reason}");
                await Send(tls, new Message { T = "error", Reason = reason }, timeout.Token);
                return;
            }

            _clients[client] = device.Id;
            Changed?.Invoke();
            await Send(tls, answer, timeout.Token);

            var link = new Link(tls);
            reader.MaxLine = 140 * 1024; // only now: a signed-in phone may send a logo
            while (true)
            {
                timeout.CancelAfter(TimeSpan.FromSeconds(20));
                var line = await reader.ReadLine(timeout.Token);
                if (line is null) return;
                var message = Message.Parse(line);
                if (message is null) return;
                await Handle(client, link, message, timeout.Token);
            }
        }
        catch (Exception e) when (e is IOException or SocketException or AuthenticationException
            or OperationCanceledException or ObjectDisposedException or InvalidDataException)
        {
            if (device is not null) _log.Add($"Connection ended: {e.GetType().Name}");
        }
        finally
        {
            _clients.TryRemove(client, out _);
            _deckPhones.TryRemove(client, out _);
            Unwatch(client);
            client.Dispose();
            if (device is not null) Changed?.Invoke();
        }
    }

    private async Task Handle(TcpClient client, Link link, Message message, CancellationToken token)
    {
        if (message.T == "ping")
        {
            var pong = new Message { T = "pong", Id = message.Id, Playing = _playing?.Invoke() };
            if (_deck is not null && _deckPhones.ContainsKey(client))
                (pong.Volume, pong.Muted, pong.Locked) = (_deck.Sound().Volume, _deck.Sound().Muted, _deck.Locked);
            await link.Send(pong, token);
            return;
        }

        if (message.T == "pcStats")
        {
            if (_stats is not null) await link.Send(new Message { T = "pcStats", Stats = _stats() }, token);
            return;
        }

        Message Result(string? reason, string? confirm = null) =>
            new() { T = "result", Id = message.Id, Ok = reason is null, Reason = reason, Token = confirm };

        if (message.T == "action")
        {
            // The three Home keys open apps, so a locked PC refuses them too.
            var reason = _deck is { Locked: true } && message.Action?.StartsWith("open.") == true ? "locked" : _actions.Run(message.Action);
            _log.Add($"Action {_actions.Known(message.Action)}: {reason ?? "ok"}");
            await link.Send(Result(reason), token);
            return;
        }
        // Anything that waits for a macro or for the person at the PC runs beside the read loop, so pings keep flowing.
        void Later(Func<Task<Message>> work) => _ = Task.Run(async () =>
        {
            try { await link.Send(await work(), _stop.Token); }
            catch (Exception e) when (e is IOException or ObjectDisposedException or OperationCanceledException) { }
        });

        if (_discover is not null && message.T == "discover")
        {
            // Fetching can take seconds, so it must not hold up the read loop.
            Later(async () =>
            {
                var refresh = message.Force == true;
                var lists = _discover.Get(refresh);
                var cricket = _discover.Cricket?.Get(refresh);
                return new Message { T = "discover", Id = message.Id, Lists = await lists, Cricket = cricket is null ? null : await cricket };
            });
            return;
        }
        if (_discover is not null && message.T == "openItem")
        {
            await link.Send(Result(_discover.Open(message.Cid)), token);
            return;
        }
        if (_claude is not null && message.T.StartsWith("claude"))
        {
            switch (message.T)
            {
                case "claude":
                    var watcher = _watchers.GetOrAdd(client, _ => new Watcher(link));
                    await SendBoard(watcher);
                    break;
                case "claudeWatch":
                    if (_watchers.TryGetValue(client, out var open))
                    {
                        open.Session = string.IsNullOrEmpty(message.Session) ? null : message.Session;
                        await SendFeed(open);
                    }
                    break;
                case "claudeFull":
                    await link.Send(new Message { T = "claudeText", Id = message.Id, Text = _claude.Full(message.Session ?? "", message.Item ?? 0) }, token);
                    break;
                case "claudeAnswer":
                    await link.Send(Result(_claude.Answer(message.Card, message.Choice, message.Note, message.Answers, message.Pin)), token);
                    break;
                case "claudeNew":
                    await link.Send(Result(_claude.Start(message.Folder)), token);
                    break;
            }
            return;
        }
        if (_deck is null) return;

        switch (message.T)
        {
            case "getDeck":
                _deckPhones[client] = link;
                await link.Send(DeckMessage(), token);
                break;
            case "press":
                Later(async () => { var (reason, confirm) = await _deck.Press(message.KeyId, link); return Result(reason, confirm); });
                break;
            case "confirm":
                await link.Send(Result(_deck.Confirm(message.Token, link)), token);
                break;
            case "cancelPower":
                _deck.CancelPower();
                await link.Send(Result(null), token);
                break;
            case "control":
                var failed = _deck.Control(message.Action);
                var answer = Result(failed);
                (answer.Volume, answer.Muted) = _deck.Sound();
                await link.Send(answer, token);
                break;
            case "edit":
                await link.Send(Result(_deck.Edit(message.Op, message.KeyId, message.Name, message.Color, message.Index)), token);
                break;
            case "catalog":
                Later(() => Task.FromResult(new Message { T = "catalog", Id = message.Id, Items = _deck.Catalog() }));
                break;
            case "add":
                Later(async () => Result(await _deck.RequestAdd(message.Cid, message.Page)));
                break;
            case "web":
                Later(async () => Result(await _deck.RequestWebsite(message.Page)));
                break;
            case "art":
                await link.Send(new Message { T = "art", Art = message.Art, Data = _deck.Art?.Read(message.Art) is { } png ? Convert.ToBase64String(png) : null }, token);
                break;
            case "setArt":
                await link.Send(Result(_deck.SetArt(message.KeyId, message.Data)), token);
                break;
            case "setSteps":
                Later(async () => Result(await _deck.RequestSteps(message.KeyId, message.Steps)));
                break;
            case "editMacro":
                await link.Send(Result(_deck.RequestMacroEdit(message.KeyId)), token);
                break;
        }
    }

    private Message DeckMessage()
    {
        var (volume, muted) = _deck!.Sound();
        return new Message { T = "deck", Keys = _deck.Store.ForPhone(), Volume = volume, Muted = muted, Locked = _deck.Locked, CanUndo = _deck.Store.CanUndo };
    }

    private void PushDeck()
    {
        var message = DeckMessage();
        foreach (var link in _deckPhones.Values)
            _ = Task.Run(async () =>
            {
                try { await link.Send(message, _stop.Token); }
                catch (Exception e) when (e is IOException or ObjectDisposedException or OperationCanceledException) { }
            });
    }

    private static async Task Send(Stream stream, Message message, CancellationToken token)
    {
        await stream.WriteAsync(Encoding.UTF8.GetBytes(message.ToJson() + "\n"), token);
        await stream.FlushAsync(token);
    }

    private async Task DiscoveryLoop()
    {
        while (!_stop.IsCancellationRequested)
        {
            try
            {
                var packet = await _udp.ReceiveAsync(_stop.Token);
                if (packet.Buffer.Length > 256) continue;
                var message = Message.Parse(Encoding.UTF8.GetString(packet.Buffer));
                if (message is not { T: "find" } || message.PcId != _store.PcId) continue;
                var reply = Encoding.UTF8.GetBytes(new Message { T = "here", PcId = _store.PcId, Port = Port }.ToJson());
                await _udp.SendAsync(reply, packet.RemoteEndPoint, _stop.Token);
            }
            catch (OperationCanceledException) { return; }
            catch (SocketException) { await Task.Delay(200); }
        }
    }

    public ValueTask DisposeAsync()
    {
        _claude?.Release();
        _stop.Cancel();
        _tcp.Stop();
        _udp.Dispose();
        foreach (var client in _clients.Keys) client.Close();
        return ValueTask.CompletedTask;
    }
}

/// <summary>Reads newline-ended lines and refuses anything longer than the protocol allows.</summary>
public sealed class LineReader(Stream stream)
{
    private byte[] _buffer = new byte[Protocol.MaxLine + 1];
    private int _count;

    /// <summary>Longest line accepted; small until the other side has signed in.</summary>
    public int MaxLine { get; set; } = Protocol.MaxLine;

    public async Task<string?> ReadLine(CancellationToken token)
    {
        while (true)
        {
            var end = Array.IndexOf(_buffer, (byte)'\n', 0, _count);
            if (end >= 0)
            {
                var line = Encoding.UTF8.GetString(_buffer, 0, end);
                _count -= end + 1;
                Array.Copy(_buffer, end + 1, _buffer, 0, _count);
                return line;
            }
            if (_count > MaxLine) throw new InvalidDataException("line too long");
            if (_count == _buffer.Length) Array.Resize(ref _buffer, Math.Min(_buffer.Length * 2, MaxLine + 1));
            var read = await stream.ReadAsync(_buffer.AsMemory(_count), token);
            if (read == 0) return null;
            _count += read;
        }
    }
}
