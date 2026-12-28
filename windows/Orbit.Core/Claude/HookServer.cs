using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace Orbit.Core.Claude;

/// <summary>A very small web server for Claude Code's hooks. It listens on 127.0.0.1 only and wants the secret.</summary>
public sealed class HookServer : IDisposable
{
    public const string Route = "/orbit-hook";
    public const string Header = "X-Orbit-Key";
    private const int MaxHead = 16 * 1024, MaxBody = 8 * 1024 * 1024;

    private readonly TcpListener _listener;
    private readonly byte[] _key;
    private readonly Monitor _monitor;
    private readonly CancellationTokenSource _stop = new();

    public int Port { get; }

    public HookServer(Monitor monitor, string key, int port)
    {
        (_monitor, _key) = (monitor, Encoding.ASCII.GetBytes(key));
        _listener = new TcpListener(IPAddress.Loopback, port);
        _listener.Start();
        Port = ((IPEndPoint)_listener.LocalEndpoint).Port;
        _ = Accept();
    }

    /// <summary>The secret shared with the hooks, made once and stored encrypted for this Windows user.</summary>
    public static string Key(string dir)
    {
        var file = Path.Combine(dir, "claude.key");
        if (File.Exists(file))
            return Encoding.ASCII.GetString(ProtectedData.Unprotect(File.ReadAllBytes(file), null, DataProtectionScope.CurrentUser));
        var key = Convert.ToHexString(RandomNumberGenerator.GetBytes(24));
        File.WriteAllBytes(file, ProtectedData.Protect(Encoding.ASCII.GetBytes(key), null, DataProtectionScope.CurrentUser));
        return key;
    }

    private async Task Accept()
    {
        while (!_stop.IsCancellationRequested)
        {
            try { _ = Serve(await _listener.AcceptTcpClientAsync(_stop.Token)); }
            catch (OperationCanceledException) { return; }
            catch (SocketException) { await Task.Delay(200); }
        }
    }

    private async Task Serve(TcpClient client)
    {
        using var _ = client;
        try
        {
            var stream = client.GetStream();
            using var limit = CancellationTokenSource.CreateLinkedTokenSource(_stop.Token);
            limit.CancelAfter(TimeSpan.FromSeconds(10));
            var (status, body) = await Read(stream, limit.Token);
            if (body is null) { await Reply(stream, status, null); return; }

            using var doc = JsonDocument.Parse(body);
            // While a card waits, a closed connection means Claude Code stopped waiting.
            using var gone = CancellationTokenSource.CreateLinkedTokenSource(_stop.Token);
            var closed = Task.Run(async () =>
            {
                try { if (await stream.ReadAsync(new byte[1], gone.Token) == 0) gone.Cancel(); }
                catch (Exception e) when (e is IOException or OperationCanceledException or ObjectDisposedException)
                {
                    if (e is IOException) gone.Cancel();
                }
            });
            var answer = await _monitor.Handle(doc.RootElement, gone.Token);
            if (!gone.IsCancellationRequested) await Reply(stream, 200, answer);
            gone.Cancel();
        }
        catch (Exception e) when (e is IOException or SocketException or JsonException or OperationCanceledException
            or ObjectDisposedException or InvalidOperationException) { }
    }

    private async Task<(int Status, byte[]? Body)> Read(Stream stream, CancellationToken token)
    {
        var buffer = new byte[MaxHead];
        int count = 0, end;
        while ((end = buffer.AsSpan(0, count).IndexOf("\r\n\r\n"u8)) < 0)
        {
            if (count == buffer.Length) return (431, null);
            var read = await stream.ReadAsync(buffer.AsMemory(count), token);
            if (read == 0) return (400, null);
            count += read;
        }
        var lines = Encoding.ASCII.GetString(buffer, 0, end).Split("\r\n");
        var headers = lines.Skip(1).Select(l => l.Split(':', 2)).Where(p => p.Length == 2)
            .GroupBy(p => p[0].Trim(), StringComparer.OrdinalIgnoreCase)
            .ToDictionary(g => g.Key, g => g.First()[1].Trim(), StringComparer.OrdinalIgnoreCase);
        if (!lines[0].StartsWith($"POST {Route} ")) return (404, null);
        if (!headers.TryGetValue(Header, out var key) || !CryptographicOperations.FixedTimeEquals(Encoding.ASCII.GetBytes(key), _key)) return (403, null);
        if (!headers.TryGetValue("Content-Length", out var text) || !int.TryParse(text, out var length) || length is < 2 or > MaxBody) return (413, null);
        if (headers.ContainsKey("Expect")) await stream.WriteAsync("HTTP/1.1 100 Continue\r\n\r\n"u8.ToArray(), token);
        var body = new byte[length];
        var have = Math.Min(count - end - 4, length);
        Array.Copy(buffer, end + 4, body, 0, have);
        await stream.ReadExactlyAsync(body.AsMemory(have), token);
        return (200, body);
    }

    private static async Task Reply(Stream stream, int status, string? json)
    {
        var body = json is null ? [] : Encoding.UTF8.GetBytes(json);
        var head = $"HTTP/1.1 {status} {(status == 200 ? "OK" : "No")}\r\nContent-Type: application/json\r\nContent-Length: {body.Length}\r\nConnection: close\r\n\r\n";
        await stream.WriteAsync(Encoding.ASCII.GetBytes(head));
        await stream.WriteAsync(body);
        await stream.FlushAsync();
    }

    public void Dispose()
    {
        _stop.Cancel();
        _listener.Stop();
    }
}
