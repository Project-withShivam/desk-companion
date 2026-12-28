using System.Net;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using Orbit.Core;

namespace Orbit.Tests;

public sealed class ServerTests : IAsyncLifetime
{
    private readonly string _dir = Directory.CreateTempSubdirectory("orbit-test-").FullName;
    private readonly PairingCodes _codes = new();
    private readonly Log _log = new();
    private Store _store = null!;
    private Server _server = null!;

    public Task InitializeAsync()
    {
        _store = new Store(_dir);
        _server = Start();
        return Task.CompletedTask;
    }

    public async Task DisposeAsync()
    {
        await _server.DisposeAsync();
        Directory.Delete(_dir, true);
    }

    private Server Start()
    {
        var actions = new Actions();
        actions.Add("test", () => null);
        return new Server(_store, _codes, actions, _log, IPAddress.Loopback, 0, 0);
    }

    private sealed class Phone : IDisposable
    {
        private readonly TcpClient _tcp = new();
        private SslStream _tls = null!;
        private LineReader _reader = null!;
        private readonly CancellationTokenSource _timeout = new(TimeSpan.FromSeconds(10));

        public static async Task<Phone> Connect(int port, string fingerprint)
        {
            var phone = new Phone();
            await phone._tcp.ConnectAsync(IPAddress.Loopback, port);
            phone._tls = new SslStream(phone._tcp.GetStream(), false, (_, cert, _, _) =>
                Convert.ToHexString(SHA256.HashData(cert!.GetRawCertData())).Equals(fingerprint, StringComparison.OrdinalIgnoreCase));
            await phone._tls.AuthenticateAsClientAsync("orbit");
            phone._reader = new LineReader(phone._tls);
            return phone;
        }

        public async Task<Message?> Ask(Message message)
        {
            await _tls.WriteAsync(Encoding.UTF8.GetBytes(message.ToJson() + "\n"), _timeout.Token);
            var line = await _reader.ReadLine(_timeout.Token);
            return line is null ? null : Message.Parse(line);
        }

        public void Dispose() { _tls.Dispose(); _tcp.Dispose(); }
    }

    private Task<Phone> Connect() => Phone.Connect(_server.Port, _store.Fingerprint);

    private async Task<Message> Pair()
    {
        using var phone = await Connect();
        return (await phone.Ask(new Message { T = "pair", Code = _codes.Start(), Name = "Test" }))!;
    }

    [Fact]
    public async Task PairsThenSignsInAndRunsOnlyListedActions()
    {
        var paired = await Pair();
        Assert.Equal("paired", paired.T);
        using var phone = await Connect();
        Assert.Equal("welcome", (await phone.Ask(new Message { T = "hello", DeviceId = paired.DeviceId, Key = paired.Key }))!.T);
        Assert.Equal("pong", (await phone.Ask(new Message { T = "ping", Id = 1 }))!.T);
        Assert.True((await phone.Ask(new Message { T = "action", Id = 2, Action = "test" }))!.Ok);
        var bad = await phone.Ask(new Message { T = "action", Id = 3, Action = @"C:\Windows\System32\cmd.exe" });
        Assert.Equal("unknown_action", bad!.Reason);
    }

    [Fact]
    public async Task PingSaysOnlyWhetherSomethingIsPlaying()
    {
        await using var server = new Server(_store, _codes, new Actions(), _log, IPAddress.Loopback, 0, 0, playing: () => true);
        var (device, key) = _store.AddDevice("Test");
        using var phone = await Phone.Connect(server.Port, _store.Fingerprint);
        await phone.Ask(new Message { T = "hello", DeviceId = device.Id, Key = key });
        var pong = await phone.Ask(new Message { T = "ping", Id = 1 });
        Assert.True(pong!.Playing);
        Assert.Contains("\"playing\":true", pong.ToJson());
    }

    [Fact]
    public void ReadsThisPcWithoutAdminRights()
    {
        var reader = new PcReader();
        reader.Read();
        Thread.Sleep(600);
        var stats = reader.Read();
        Assert.InRange(stats.Cpu!.Value, 0, 100);
        Assert.InRange(stats.RamUsed!.Value, 1, stats.RamTotal!.Value);
        Assert.InRange(stats.DiskFree!.Value, 0, stats.DiskTotal!.Value);
    }

    [Fact]
    public async Task OneAddressCannotHoldEveryPlace()
    {
        await using var server = new Server(_store, _codes, new Actions(), _log, IPAddress.Loopback, 0, 0);
        var silent = new List<TcpClient>();
        for (var i = 0; i < 5; i++)
        {
            var client = new TcpClient();
            await client.ConnectAsync(IPAddress.Loopback, server.Port);
            silent.Add(client);
        }
        // The fifth is closed at once; the first four are still waiting to sign in.
        using var soon = new CancellationTokenSource(TimeSpan.FromSeconds(3));
        int read;
        try { read = await silent[4].GetStream().ReadAsync(new byte[1], soon.Token); }
        catch (IOException) { read = 0; }
        Assert.Equal(0, read);
        foreach (var client in silent) client.Dispose();
    }

    [Fact]
    public async Task RefusesUnpairedDevices()
    {
        var paired = await Pair();
        foreach (var message in new[]
        {
            new Message { T = "hello", DeviceId = paired.DeviceId, Key = "wrong" },
            new Message { T = "hello", DeviceId = "nobody", Key = paired.Key },
            new Message { T = "hello" },
        })
        {
            using var phone = await Connect();
            Assert.Equal("unpaired", (await phone.Ask(message))!.Reason);
        }
        using var skipper = await Connect();
        Assert.Equal("unpaired", (await skipper.Ask(new Message { T = "action", Id = 1, Action = "test" }))!.Reason);
    }

    [Fact]
    public async Task ACodeWorksOnce()
    {
        var code = _codes.Start();
        using var first = await Connect();
        Assert.Equal("paired", (await first.Ask(new Message { T = "pair", Code = code }))!.T);
        using var second = await Connect();
        Assert.Equal("bad_code", (await second.Ask(new Message { T = "pair", Code = code }))!.Reason);
    }

    [Fact]
    public void ACodeExpiresAndIsDroppedAfterTenWrongTries()
    {
        var now = DateTime.UtcNow;
        var codes = new PairingCodes(() => now);
        var code = codes.Start();
        now += PairingCodes.Lifetime + TimeSpan.FromSeconds(1);
        Assert.False(codes.Claim(code));
        code = codes.Start();
        for (var i = 0; i < PairingCodes.MaxFailures; i++) Assert.False(codes.Claim("nope"));
        Assert.False(codes.Claim(code));
    }

    [Fact]
    public async Task RemovedPhoneIsRefused()
    {
        var paired = await Pair();
        _server.Remove(paired.DeviceId!);
        using var phone = await Connect();
        Assert.Equal("unpaired", (await phone.Ask(new Message { T = "hello", DeviceId = paired.DeviceId, Key = paired.Key }))!.Reason);
    }

    [Fact]
    public async Task PairingSurvivesARestartOfThePcApp()
    {
        var paired = await Pair();
        var fingerprint = _store.Fingerprint;
        await _server.DisposeAsync();
        _store = new Store(_dir);
        _server = Start();
        Assert.Equal(fingerprint, _store.Fingerprint);
        using var phone = await Connect();
        Assert.Equal("welcome", (await phone.Ask(new Message { T = "hello", DeviceId = paired.DeviceId, Key = paired.Key }))!.T);
    }

    [Fact]
    public async Task AnswersDiscoveryOnlyForItsOwnId()
    {
        using var udp = new UdpClient(new IPEndPoint(IPAddress.Loopback, 0));
        var target = new IPEndPoint(IPAddress.Loopback, _server.DiscoveryPort);
        await udp.SendAsync(Encoding.UTF8.GetBytes(new Message { T = "find", PcId = "someone-else" }.ToJson()), target);
        await udp.SendAsync(Encoding.UTF8.GetBytes(new Message { T = "find", PcId = _store.PcId }.ToJson()), target);
        using var timeout = new CancellationTokenSource(TimeSpan.FromSeconds(5));
        var reply = Message.Parse(Encoding.UTF8.GetString((await udp.ReceiveAsync(timeout.Token)).Buffer))!;
        Assert.Equal(_store.PcId, reply.PcId);
        Assert.Equal(_server.Port, reply.Port);
        Assert.Equal(0, udp.Available);
    }

    [Fact]
    public async Task LogNeverHoldsKeysOrCodes()
    {
        var code = _codes.Start();
        using (var phone = await Connect())
        {
            var paired = (await phone.Ask(new Message { T = "pair", Code = code, Name = "Test" }))!;
            await phone.Ask(new Message { T = "action", Id = 1, Action = paired.Key });
            var all = string.Join("\n", _log.Lines());
            Assert.DoesNotContain(code, all);
            Assert.DoesNotContain(paired.Key![..19], all.Replace("[hidden]", ""));
        }
        _log.Add($"oops {code} orbit://pair?c={code}");
        Assert.DoesNotContain(code, string.Join("\n", _log.Lines()));
    }
}
