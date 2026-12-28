using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using Orbit.Core.Deck;

namespace Orbit.Core.Claude;

/// <summary>
/// What Claude Code is doing, built only from its hook events. Everything here lives in memory: the feed is never
/// written to disk or to the log.
/// </summary>
public sealed class Monitor
{
    public static readonly TimeSpan Wait = TimeSpan.FromMinutes(2);
    private const int MaxSessions = 12, MaxItems = 80, MaxRaw = 60_000, ShortText = 280;

    private sealed class Item
    {
        public long N, At;
        public string Kind = "", Title = "";
        public StringBuilder Raw = new();
        public string? MessageId;
    }

    private sealed class Session
    {
        public string Id = "", Folder = "", State = "idle";
        public long Since, Touched;
        public string? Request, Final;
        /// <summary>Claude's latest message in this turn.</summary>
        public Item? Said;
        public readonly List<Item> Items = [];
    }

    private sealed class Pending
    {
        public required Card Card;
        public required JsonElement Input;
        public required string InputText;
        public required DateTimeOffset Until;
        public readonly TaskCompletionSource<string?> Answer = new(TaskCreationOptions.RunContinuationsAsynchronously);
    }

    private readonly object _lock = new();
    private readonly Dictionary<string, Session> _sessions = [];
    private readonly Dictionary<string, Pending> _pending = [];
    private readonly LinkedList<Note> _recent = new();
    private readonly Log _log;
    private readonly ILauncher _launcher;
    private readonly IScreen _screen;
    private readonly Func<DateTimeOffset> _now;
    private readonly string _folders;
    private long _next;

    public Pin Pin { get; }

    /// <summary>How many connected phones would see a card. With none, nothing waits.</summary>
    public Func<int> Watchers = () => 0;

    /// <summary>Raised after anything the phone shows has changed; the session ID if only its feed did.</summary>
    public event Action<string?>? Changed;

    public Monitor(string dir, Log log, ILauncher launcher, IScreen screen, Func<DateTimeOffset>? now = null)
    {
        (_log, _launcher, _screen, _now) = (log, launcher, screen, now ?? (() => DateTimeOffset.Now));
        _folders = Path.Combine(dir, "claude-folders.json");
        Pin = new Pin(dir, _now);
    }

    private long Time => _now().ToUnixTimeSeconds();

    // ---- events from the hooks ----

    /// <summary>Returns the hook's answer: null means "no decision", so Claude Code carries on as usual.</summary>
    public async Task<string?> Handle(JsonElement e, CancellationToken gone)
    {
        var name = e.Str("hook_event_name");
        var id = e.Str("session_id");
        if (id.Length == 0 || id.Length > 100) return null;
        var input = e.TryGetProperty("tool_input", out var i) ? i : default;
        var tool = e.Str("tool_name");

        if (name == "PermissionRequest") return await Ask(e, id, tool, input, gone);
        if (name is not ("UserPromptSubmit" or "MessageDisplay" or "PreToolUse" or "PostToolUse" or "PostToolUseFailure"
            or "Stop" or "StopFailure" or "Interrupt" or "SessionEnd")) return null;

        var feedOnly = true;
        lock (_lock)
        {
            if (name == "SessionEnd")
            {
                if (_sessions.Remove(id)) Drop(id);
                feedOnly = false;
            }
            else
            {
                var s = Find(id, e.Str("cwd"));
                var sub = e.Str("agent_id").Length > 0 ? " (subagent)" : "";
                var before = s.State;
                switch (name)
                {
                    case "UserPromptSubmit":
                        (s.Request, s.Final, s.Said) = (e.Str("prompt"), null, null);
                        Add(s, "you", "You asked", s.Request);
                        To(s, "working");
                        feedOnly = false;
                        break;
                    case "MessageDisplay":
                        var message = e.Str("message_id");
                        var item = s.Items.LastOrDefault(x => x.MessageId == message) ?? Add(s, "claude", "Claude" + sub, "");
                        item.MessageId = message;
                        if (item.Raw.Length < MaxRaw) item.Raw.Append(e.Str("delta"));
                        if (sub.Length == 0) s.Said = item;
                        break;
                    case "PreToolUse":
                        Describe(s, tool, input, sub);
                        if (s.State != "needs") To(s, "working");
                        break;
                    case "PostToolUse" or "PostToolUseFailure":
                        Settled(id, input);
                        if (name == "PostToolUseFailure") Add(s, "error", $"{tool} failed{sub}", e.Str("error"));
                        else if (tool is "Bash" or "PowerShell" && e.TryGetProperty("tool_response", out var r))
                        {
                            var output = string.Join("\n", new[] { r.Str("stdout"), r.Str("stderr") }.Where(x => x.Length > 0));
                            if (output.Length > 0) Add(s, "result", "Result" + sub, output);
                        }
                        if (s.State is "pc" or "needs" && _pending.Values.All(p => p.Card.Session != id)) To(s, "working");
                        break;
                    case "Stop":
                        Drop(id);
                        s.Final = e.Str("last_assistant_message") is { Length: > 0 } final ? final : null;
                        To(s, "done");
                        Remember(s, "finished");
                        break;
                    case "StopFailure":
                        Drop(id);
                        Add(s, "error", "Stopped by an error", $"{e.Str("error")} {e.Str("error_details")}".Trim());
                        To(s, "error");
                        Remember(s, "hit an error");
                        break;
                    case "Interrupt":
                        Drop(id);
                        To(s, "stopped");
                        break;
                }
                if (before != s.State) feedOnly = false;
            }
        }
        Changed?.Invoke(feedOnly ? id : null);
        return null;
    }

    private async Task<string?> Ask(JsonElement e, string id, string tool, JsonElement input, CancellationToken gone)
    {
        Pending pending;
        var watched = Watchers() > 0;
        lock (_lock)
        {
            var s = Find(id, e.Str("cwd"));
            var card = Cards.Build(Guid.NewGuid().ToString("N")[..12], id, Project(s.Folder), s.Folder, tool, input, s.Said?.Raw.ToString());
            pending = new Pending
            {
                Card = card, Input = input.ValueKind == JsonValueKind.Undefined ? default : input.Clone(),
                InputText = input.ValueKind == JsonValueKind.Undefined ? "" : input.GetRawText(), Until = _now() + Wait,
            };
            Remember(s, card.Kind switch { "question" => "asked a question", "plan" => "showed a plan", _ => "asked for approval" });
            To(s, watched ? "needs" : "pc");
            if (watched) _pending[card.Id] = pending;
        }
        _log.Add(watched ? "Claude: request sent to the phone" : "Claude: request left on the PC (no phone connected)");
        Changed?.Invoke(null);
        if (!watched) return null;

        string? answer = null;
        using (var limit = CancellationTokenSource.CreateLinkedTokenSource(gone))
        {
            limit.CancelAfter(Wait);
            try { answer = await pending.Answer.Task.WaitAsync(limit.Token); }
            catch (OperationCanceledException) { _log.Add("Claude: no answer from the phone, left to the PC"); }
        }
        lock (_lock)
        {
            _pending.Remove(pending.Card.Id);
            if (_sessions.TryGetValue(id, out var s) && s.State == "needs" && _pending.Values.All(p => p.Card.Session != id))
                To(s, answer is null ? "pc" : "working");
        }
        Changed?.Invoke(null);
        return answer;
    }

    // ---- answers from the phone ----

    /// <param name="choice">allow, deny, approve, changes, answer or pc.</param>
    /// <returns>Null if done, otherwise why not.</returns>
    public string? Answer(string? card, string? choice, string? note, Dictionary<string, string>? answers, string? pin)
    {
        Pending? p;
        lock (_lock) _pending.TryGetValue(card ?? "", out p);
        if (p is null || p.Answer.Task.IsCompleted) return "gone";
        note = note?.Trim() is { Length: > 0 } n ? Cards.Short(n, 1000) : null;
        var kind = p.Card.Kind;
        string? output;
        switch (choice)
        {
            case "pc":
                output = null;
                break;
            case "deny" when kind is not ("question" or "plan"):
                output = Decision("deny", null, "Denied from the phone." + (note is null ? "" : $" The user says: {note}"));
                break;
            case "changes" when kind == "plan" && note is not null:
                output = Decision("deny", null, $"Do not start yet. The user wants changes to the plan: {note}");
                break;
            case "allow" or "approve" or "answer":
                if (!p.Card.Can) return "onpc";
                if (choice != (kind == "question" ? "answer" : kind == "plan" ? "approve" : "allow")) return "failed";
                JsonNode? updated = null;
                if (kind == "question")
                {
                    var asked = p.Card.Questions!.Select(q => q.Text).ToArray();
                    if (answers is null || asked.Any(q => !answers.TryGetValue(q, out var a) || a.Trim().Length == 0 || a.Length > 2000)) return "answerall";
                    var obj = JsonNode.Parse(p.InputText)!.AsObject();
                    obj["answers"] = new JsonObject(asked.Select(q => KeyValuePair.Create(q, (JsonNode?)JsonValue.Create(answers[q]))));
                    updated = obj;
                }
                else if (kind == "plan") updated = JsonNode.Parse(p.InputText);
                if (Pin.Check(pin) is { } refused) return refused;
                output = Decision("allow", updated, null);
                break;
            default:
                return "failed";
        }
        if (!p.Answer.TrySetResult(output)) return "gone";
        _log.Add($"Claude: {choice} from the phone");
        return null;
    }

    private static string Decision(string behavior, JsonNode? updatedInput, string? message)
    {
        var decision = new JsonObject { ["behavior"] = behavior };
        if (updatedInput is not null) decision["updatedInput"] = updatedInput;
        if (message is not null) decision["message"] = message;
        return new JsonObject { ["hookSpecificOutput"] = new JsonObject { ["hookEventName"] = "PermissionRequest", ["decision"] = decision } }.ToJsonString();
    }

    /// <summary>The last phone left: stop making Claude Code wait.</summary>
    public void Release()
    {
        Pending[] waiting;
        lock (_lock) waiting = [.. _pending.Values];
        foreach (var p in waiting) p.Answer.TrySetResult(null);
    }

    // ---- what the phone reads ----

    public Board Board()
    {
        lock (_lock)
        {
            var sessions = _sessions.Values.OrderByDescending(s => s.State == "needs").ThenByDescending(s => s.Touched).Select(s =>
            {
                var final = s.Final is null ? null : Secrets.Hide(Cards.Visible(s.Final)).Text;
                return new SessionView(s.Id, Project(s.Folder), s.Folder, s.State, s.Since,
                    s.Request is null ? null : Cards.Short(Secrets.Hide(Cards.Visible(s.Request)).Text, 200),
                    final is null ? null : Cards.Short(final, 1500), final?.Length > 1500);
            }).ToArray();
            return new Board(sessions, [.. _pending.Keys], [.. _recent], Folders(), Pin.Set);
        }
    }

    public Card[] Waiting()
    {
        lock (_lock)
            return _pending.Values.Select(p => p.Card with { Left = Math.Max(0, (int)(p.Until - _now()).TotalSeconds) }).ToArray();
    }

    public FeedItem[] Feed(string session)
    {
        lock (_lock)
        {
            if (!_sessions.TryGetValue(session, out var s)) return [];
            return s.Items.Where(x => x.Raw.Length > 0).TakeLast(50).Select(x =>
            {
                var text = Secrets.Hide(Cards.Visible(x.Raw.ToString())).Text.Trim();
                return new FeedItem(x.N, x.At, x.Kind, x.Title, Cards.Short(text, ShortText), text.Length > ShortText);
            }).ToArray();
        }
    }

    /// <summary>The whole of one feed item; 0 is the final summary.</summary>
    public string? Full(string session, long item)
    {
        lock (_lock)
        {
            if (!_sessions.TryGetValue(session, out var s)) return null;
            var raw = item == 0 ? s.Final : s.Items.FirstOrDefault(x => x.N == item)?.Raw.ToString();
            if (raw is null) return null;
            var text = Secrets.Hide(Cards.Visible(raw)).Text;
            return text.Length <= Cards.MaxShown ? text : text[..Cards.MaxShown] + "\n\n(Cut here. The rest is on your PC.)";
        }
    }

    // ---- starting a session ----

    public Folder[] Folders()
    {
        try { return JsonSerializer.Deserialize<Folder[]>(File.ReadAllText(_folders)) ?? []; }
        catch (Exception e) when (e is IOException or JsonException or UnauthorizedAccessException) { return []; }
    }

    /// <summary>Only the PC window adds folders; the phone picks one by its ID.</summary>
    public void SetFolders(IEnumerable<string> paths)
    {
        var list = paths.Distinct(StringComparer.OrdinalIgnoreCase)
            .Select(p => new Folder(Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(Encoding.UTF8.GetBytes(p.ToLowerInvariant())))[..10], Project(p), p))
            .ToArray();
        File.WriteAllText(_folders, JsonSerializer.Serialize(list));
        Changed?.Invoke(null);
    }

    public string? Start(string? folder)
    {
        var chosen = Folders().FirstOrDefault(f => f.Id == folder);
        if (chosen is null || !Directory.Exists(chosen.Path)) return "gone";
        if (_screen.Locked) return "locked";
        var exe = (Environment.GetEnvironmentVariable("PATH") ?? "").Split(Path.PathSeparator)
            .Append(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".local", "bin"))
            .SelectMany(d => new[] { "claude.exe", "claude.cmd" }.Select(n => Path.Combine(d.Trim(), n)))
            .FirstOrDefault(File.Exists);
        if (exe is null) return "noclaude";
        try { _launcher.Open(DeckService.NewKey("Claude Code", "code", Kind.Command, $"\"{exe}\"", chosen.Path, "claude")); }
        catch (Exception) { return "failed"; }
        _log.Add("Claude: started a session from the phone");
        return null;
    }

    // ---- helpers (called with the lock held) ----

    private static string Project(string folder) =>
        Path.GetFileName(folder.TrimEnd('\\', '/')) is { Length: > 0 } name ? name : folder;

    private Session Find(string id, string cwd)
    {
        if (!_sessions.TryGetValue(id, out var s))
        {
            if (_sessions.Count >= MaxSessions) _sessions.Remove(_sessions.Values.MinBy(x => x.Touched)!.Id);
            _sessions[id] = s = new Session { Id = id, Folder = cwd, Since = Time };
        }
        // The folder a session started in names it, even if Claude changes directory later.
        if (s.Folder.Length == 0) s.Folder = cwd;
        s.Touched = Time;
        return s;
    }

    private void To(Session s, string state)
    {
        if (s.State == state) return;
        (s.State, s.Since) = (state, Time);
    }

    private Item Add(Session s, string kind, string title, string text)
    {
        var item = new Item { N = ++_next, At = Time, Kind = kind, Title = title };
        item.Raw.Append(text.Length > MaxRaw ? text[..MaxRaw] : text);
        s.Items.Add(item);
        if (s.Items.Count > MaxItems) s.Items.RemoveAt(0);
        return item;
    }

    private void Describe(Session s, string tool, JsonElement input, string sub)
    {
        var path = input.Str("file_path");
        switch (tool)
        {
            case "Bash" or "PowerShell" or "Monitor": Add(s, "command", "Command" + sub, input.Str("command")); break;
            case "Edit" or "Write" or "MultiEdit" or "NotebookEdit":
                Add(s, "edit", (tool == "Write" ? "Writing a file" : "Editing a file") + sub, path); break;
            case "AskUserQuestion": Add(s, "tool", "Asking you" + sub, "A question"); break;
            case "ExitPlanMode": Add(s, "tool", "Plan" + sub, input.Str("plan")); break;
            default:
                var detail = new[] { path, input.Str("pattern"), input.Str("url"), input.Str("query"), input.Str("description"), tool }.First(x => x.Length > 0);
                Add(s, "tool", tool + sub, detail);
                break;
        }
    }

    /// <summary>The tool ran or failed, so any card for it was answered at the PC.</summary>
    private void Settled(string session, JsonElement input)
    {
        var text = input.ValueKind == JsonValueKind.Undefined ? "" : input.GetRawText();
        foreach (var p in _pending.Values.Where(p => p.Card.Session == session && (p.InputText == text || p.Card.Kind == "question")))
            p.Answer.TrySetResult(null);
    }

    private void Drop(string session)
    {
        foreach (var p in _pending.Values.Where(p => p.Card.Session == session)) p.Answer.TrySetResult(null);
    }

    private void Remember(Session s, string what)
    {
        _recent.AddFirst(new Note(Time, s.Id, Project(s.Folder), what));
        while (_recent.Count > 20) _recent.RemoveLast();
    }
}
