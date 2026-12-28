using System.Net.Http.Headers;

namespace Orbit.Core.Claude;

/// <summary>
/// What the hooks run: "Orbit.exe --orbit-hook PORT DATA". It passes Claude Code's event to the running ORBIT and
/// prints ORBIT's answer. If ORBIT is closed, or anything goes wrong, it says nothing, so Claude Code carries on as
/// it would without ORBIT. It can never allow anything by itself.
/// </summary>
public static class HookForwarder
{
    public const string Flag = "--orbit-hook";

    public static async Task Run(int appPort, string dir, Stream input, Stream output)
    {
        try
        {
            // The running app holds this; looking for it costs nothing, unlike a refused connection.
            if (!Mutex.TryOpenExisting($"Local\\ORBIT-{appPort}", out var running)) return;
            running.Dispose();
            using var body = new MemoryStream();
            await input.CopyToAsync(body);
            using var http = new HttpClient(new HttpClientHandler { UseProxy = false }) { Timeout = TimeSpan.FromSeconds(125) };
            var request = new HttpRequestMessage(HttpMethod.Post, $"http://127.0.0.1:{appPort + 2}{HookServer.Route}")
            { Content = new ByteArrayContent(body.ToArray()) };
            request.Content.Headers.ContentType = new MediaTypeHeaderValue("application/json");
            request.Headers.Add(HookServer.Header, HookServer.Key(dir));
            using var reply = await http.SendAsync(request);
            if (!reply.IsSuccessStatusCode) return;
            await output.WriteAsync(await reply.Content.ReadAsByteArrayAsync());
            await output.FlushAsync();
        }
        catch (Exception) { }
    }
}
