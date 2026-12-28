using System.Text.Json;
using System.Text.Json.Nodes;

namespace Orbit.Core.Claude;

/// <summary>Adds or removes ORBIT's hooks in a Claude Code settings file, leaving everything else as it was.</summary>
public sealed class HookSetup(string settings, string program, int appPort, string dataDir)
{
    // PermissionRequest waits for a person; the others must not slow Claude down.
    private static readonly (string Event, int Timeout)[] Events =
    [
        ("UserPromptSubmit", 5), ("PreToolUse", 5), ("PostToolUse", 5), ("PostToolUseFailure", 5), ("PermissionRequest", 130),
        ("MessageDisplay", 3), ("Stop", 5), ("StopFailure", 5), ("Interrupt", 5), ("SessionEnd", 3),
    ];

    public string Path => settings;

    public bool Installed
    {
        get
        {
            try { return Load()["hooks"] is JsonObject hooks && hooks.Any(e => e.Value is JsonArray groups && groups.Any(Ours)); }
            catch (Exception e) when (e is IOException or JsonException or InvalidOperationException or UnauthorizedAccessException) { return false; }
        }
    }

    /// <summary>Throws, changing nothing, if the file cannot be read as settings.</summary>
    public void Install() => Change(hooks =>
    {
        foreach (var (name, timeout) in Events)
        {
            if (hooks[name] is null) hooks[name] = new JsonArray();
            hooks[name]!.AsArray().Add(new JsonObject
            {
                ["hooks"] = new JsonArray(new JsonObject
                {
                    ["type"] = "command",
                    // With "args" Claude Code starts the program directly, without a shell.
                    ["command"] = program,
                    ["args"] = new JsonArray(HookForwarder.Flag, appPort.ToString(), dataDir),
                    ["timeout"] = timeout,
                }),
            });
        }
    });

    public void Remove() => Change(_ => { });

    private static bool Ours(JsonNode? group) => group?["hooks"] is JsonArray list && list.Any(h =>
        h?["args"] is JsonArray { Count: > 0 } args && args[0]?.GetValue<string>() == HookForwarder.Flag);

    private JsonObject Load()
    {
        if (!File.Exists(settings)) return [];
        var text = File.ReadAllText(settings);
        if (string.IsNullOrWhiteSpace(text)) return [];
        return JsonNode.Parse(text) as JsonObject ?? throw new JsonException("The settings file is not a JSON object.");
    }

    private void Change(Action<JsonObject> add)
    {
        var root = Load();
        if (File.Exists(settings)) File.Copy(settings, settings + ".orbit-backup", true);
        var hooks = root["hooks"] as JsonObject ?? [];
        foreach (var (name, value) in hooks.ToList())
        {
            if (value is not JsonArray groups) continue;
            foreach (var group in groups.Where(Ours).ToList()) groups.Remove(group);
            if (groups.Count == 0) hooks.Remove(name);
        }
        add(hooks);
        if (hooks.Parent is null) root["hooks"] = hooks;
        if (hooks.Count == 0) root.Remove("hooks");
        Directory.CreateDirectory(System.IO.Path.GetDirectoryName(settings)!);
        File.WriteAllText(settings + ".tmp", root.ToJsonString(new JsonSerializerOptions
        {
            WriteIndented = true, Encoder = System.Text.Encodings.Web.JavaScriptEncoder.UnsafeRelaxedJsonEscaping,
        }));
        File.Move(settings + ".tmp", settings, true);
    }
}
