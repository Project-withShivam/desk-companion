using System.Text.RegularExpressions;

namespace Orbit.Core;

/// <summary>
/// Small size-capped log. Callers never pass keys or pairing codes; <see cref="Redact"/> is a second net.
/// </summary>
public sealed partial class Log(string? file = null)
{
    private const int Keep = 300;
    private readonly object _lock = new();
    private readonly Queue<string> _lines = new();

    public event Action? Changed;

    public static string Redact(string text) => Secret().Replace(Link().Replace(text, "[pairing text]"), "[hidden]");

    [GeneratedRegex(@"orbit://\S+")]
    private static partial Regex Link();

    // Any long run of key-like characters: codes, keys, hashes.
    [GeneratedRegex(@"[A-Za-z0-9_\-+/=]{20,}")]
    private static partial Regex Secret();

    public void Add(string text)
    {
        var line = $"{DateTime.Now:MM-dd HH:mm:ss} {Redact(text)}";
        lock (_lock)
        {
            _lines.Enqueue(line);
            while (_lines.Count > Keep) _lines.Dequeue();
            if (file is not null)
            {
                try
                {
                    if (File.Exists(file) && new FileInfo(file).Length > 200_000) File.Move(file, file + ".old", true);
                    File.AppendAllText(file, line + Environment.NewLine);
                }
                catch (IOException) { }
            }
        }
        Changed?.Invoke();
    }

    public string[] Lines() { lock (_lock) return [.. _lines]; }
}
