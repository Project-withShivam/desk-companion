using System.Text;
using System.Text.Json;

namespace Orbit.Core.Claude;

/// <summary>Turns a permission request into the card the phone shows. Nothing is added to what Claude said.</summary>
public static class Cards
{
    /// <summary>More than this cannot be shown in full on the phone, so it can only be answered on the PC.</summary>
    public const int MaxShown = 30_000;
    private const int MaxDiffLines = 1500;

    public static string Str(this JsonElement e, string name) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString()! : "";

    private static bool Flag(this JsonElement e, string name) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.True;

    public static Card Build(string id, string session, string project, string folder, string tool, JsonElement input, string? message)
    {
        var hidden = false;
        string Safe(string text)
        {
            var (clean, found) = Secrets.Hide(Visible(text));
            hidden |= found;
            return clean;
        }

        var card = new Card { Id = id, Session = session, Project = project, Folder = folder, Kind = "tool", Tool = tool };
        var reason = input.Str("description");
        card = card with { Message = message is null ? null : Safe(message), Reason = reason.Length == 0 ? null : Safe(reason) };
        string? why = null;

        switch (tool)
        {
            case "Bash" or "PowerShell" or "Monitor":
                card = card with { Kind = "command", Text = Safe(input.Str("command")) };
                break;
            case "Edit" or "Write" or "MultiEdit" or "NotebookEdit":
                var file = Diff(tool, input, folder);
                if (file is null) why = "This change is too large to show in full.";
                else card = card with { File = file with { Path = Safe(file.Path), Lines = file.Lines.Select(l => l with { Text = Safe(l.Text) }).ToArray() } };
                card = card with { Kind = "edit" };
                break;
            case "AskUserQuestion":
                card = card with { Kind = "question", Questions = Questions(input, Safe) };
                if (card.Questions!.Length == 0) why = "Puffy could not read this question.";
                break;
            case "ExitPlanMode":
                card = card with { Kind = "plan", Text = Safe(input.Str("plan")) };
                if (card.Text!.Length == 0) why = "Puffy could not read the plan.";
                break;
            default:
                card = card with { Text = Safe(JsonSerializer.Serialize(input, new JsonSerializerOptions { WriteIndented = true })) };
                break;
        }

        var size = (card.Text?.Length ?? 0) + (card.Message?.Length ?? 0) + (card.Reason?.Length ?? 0)
            + (card.File?.Lines.Sum(l => l.Text.Length + 2) ?? 0)
            + (card.Questions?.Sum(q => q.Text.Length + q.Options.Sum(o => o.Label.Length + o.Description.Length)) ?? 0);
        if (size > MaxShown)
        {
            why = "This is too long to show in full.";
            card = card with { Text = card.Text is null ? null : Short(card.Text, 4000), File = null, Questions = null, Message = card.Message is null ? null : Short(card.Message, 2000) };
        }
        if (hidden) why = "A secret is hidden here.";
        return why is null ? card : card with { Can = false, Why = why };
    }

    public static string Short(string text, int length) => text.Length <= length ? text : text[..length] + "…";

    /// <summary>Invisible and direction-changing characters are written out, so what is shown is what would run.</summary>
    public static string Visible(string text)
    {
        var result = new StringBuilder(text.Length);
        foreach (var c in text)
        {
            if (c is '\n' or '\t' || !(char.IsControl(c) || c is >= '\u200B' and <= '\u200F' or >= '\u202A' and <= '\u202E' or >= '\u2066' and <= '\u2069' or '\uFEFF'))
                result.Append(c);
            else if (c != '\r') result.Append($"\\u{(int)c:x4}");
        }
        return result.ToString();
    }

    private static Question[] Questions(JsonElement input, Func<string, string> safe)
    {
        if (input.ValueKind != JsonValueKind.Object || !input.TryGetProperty("questions", out var list) || list.ValueKind != JsonValueKind.Array) return [];
        return list.EnumerateArray().Select(q => new Question(safe(q.Str("question")), safe(q.Str("header")), q.Flag("multiSelect"),
            q.TryGetProperty("options", out var options) && options.ValueKind == JsonValueKind.Array
                ? options.EnumerateArray().Select(o => new Option(safe(o.Str("label")), safe(o.Str("description")),
                    // Highlighted only when Claude itself wrote that it recommends it.
                    o.Str("label").Contains("(recommended)", StringComparison.OrdinalIgnoreCase))).ToArray()
                : [])).ToArray();
    }

    /// <summary>The lines added and removed; null if they cannot all be worked out.</summary>
    private static FileDiff? Diff(string tool, JsonElement input, string folder)
    {
        var path = input.Str("file_path");
        if (path.Length == 0) path = input.Str("notebook_path");
        var shown = path.StartsWith(folder, StringComparison.OrdinalIgnoreCase) && path.Length > folder.Length
            ? path[folder.Length..].TrimStart('\\', '/') : path;
        switch (tool)
        {
            case "Edit":
                var note = input.Flag("replace_all") ? "Every place this text appears is changed." : "";
                return Make(shown, note, input.Str("old_string"), input.Str("new_string"));
            case "Write":
                string before = "";
                var exists = false;
                try
                {
                    var file = new FileInfo(path);
                    if (file.Exists)
                    {
                        if (file.Length > 200_000) return null;
                        (before, exists) = (File.ReadAllText(path), true);
                    }
                }
                catch (Exception e) when (e is IOException or UnauthorizedAccessException or ArgumentException) { return null; }
                return Make(shown, exists ? "Replaces the whole file." : "New file.", before, input.Str("content"));
            case "MultiEdit":
                if (!input.TryGetProperty("edits", out var edits) || edits.ValueKind != JsonValueKind.Array) return null;
                var parts = edits.EnumerateArray().Select(e => Make(shown, "", e.Str("old_string"), e.Str("new_string"))).ToArray();
                return parts.Any(p => p is null) ? null : new FileDiff(shown, $"{parts.Length} changes.",
                    parts.Sum(p => p!.Added), parts.Sum(p => p!.Removed), parts.SelectMany(p => p!.Lines).ToArray());
            default:
                return Make(shown, $"Notebook cell, {input.Str("edit_mode")}".TrimEnd(' ', ','), "", input.Str("new_source"));
        }
    }

    public static FileDiff? Make(string path, string note, string before, string after)
    {
        static string[] Split(string s) => s.Length == 0 ? [] : s.Replace("\r\n", "\n").TrimEnd('\n').Split('\n');
        var (a, b) = (Split(before), Split(after));
        var start = 0;
        while (start < a.Length && start < b.Length && a[start] == b[start]) start++;
        var end = 0;
        while (end < a.Length - start && end < b.Length - start && a[^(end + 1)] == b[^(end + 1)]) end++;
        var (n, m) = (a.Length - start - end, b.Length - start - end);
        if (n + m > MaxDiffLines) return null;

        // Longest common run of lines between the two changed parts.
        var common = new int[n + 1, m + 1];
        for (var i = n - 1; i >= 0; i--)
            for (var j = m - 1; j >= 0; j--)
                common[i, j] = a[start + i] == b[start + j] ? common[i + 1, j + 1] + 1 : Math.Max(common[i + 1, j], common[i, j + 1]);

        var lines = new List<DiffLine>();
        for (var i = Math.Max(0, start - 2); i < start; i++) lines.Add(new(" ", a[i]));
        var (x, y, added, removed) = (0, 0, 0, 0);
        while (x < n || y < m)
        {
            if (x < n && y < m && a[start + x] == b[start + y]) { lines.Add(new(" ", a[start + x])); x++; y++; }
            else if (x < n && (y == m || common[x + 1, y] >= common[x, y + 1])) { lines.Add(new("-", a[start + x])); x++; removed++; }
            else { lines.Add(new("+", b[start + y])); y++; added++; }
        }
        for (var i = a.Length - end; i < a.Length - end + Math.Min(2, end); i++) lines.Add(new(" ", a[i]));
        return new FileDiff(path, note, added, removed, lines.ToArray());
    }
}
