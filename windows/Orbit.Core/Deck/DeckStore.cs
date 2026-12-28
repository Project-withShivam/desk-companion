using System.Security.Cryptography;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace Orbit.Core.Deck;

/// <summary>The key list, saved as deck.json with the last five versions kept beside it.</summary>
public sealed class DeckStore
{
    private const int Backups = 5;
    private static readonly JsonSerializerOptions Json = new() { WriteIndented = true, Converters = { new JsonStringEnumConverter() } };

    private sealed class State
    {
        public bool SetUp { get; set; }
        /// <summary>The Close all key has been offered once; removing it keeps it removed.</summary>
        public bool TabsKey { get; set; }
        public List<Key> Keys { get; set; } = [];
    }

    private readonly object _lock = new();
    private readonly string _path;
    private State _state;
    private (Key Key, int Index)? _removed;

    public event Action? Changed;

    public DeckStore(string dir)
    {
        Directory.CreateDirectory(dir);
        _path = Path.Combine(dir, "deck.json");
        _state = Read(_path) ?? Enumerable.Range(1, Backups).Select(i => Read(Backup(i))).FirstOrDefault(s => s is not null) ?? new State();
        AddTabsKey();
    }

    /// <summary>A key added by a later ORBIT, for a deck that was already set up.</summary>
    private void AddTabsKey()
    {
        // It was first put on the Web page; it belongs on PC.
        var misplaced = _state.Keys.FindIndex(k => k is { Kind: Kind.CloseTabs, Page: "web" });
        if (misplaced >= 0)
        {
            _state.Keys[misplaced] = _state.Keys[misplaced] with { Page = "pc" };
            Save(backup: true);
        }
        if (!_state.SetUp || _state.TabsKey) return;
        if (_state.Keys.All(k => k.Kind != Kind.CloseTabs))
            _state.Keys.Add(new Key { Id = NewId(), Page = "pc", Name = "Close all", Color = "p", Icon = "tabs", Kind = Kind.CloseTabs });
        _state.TabsKey = true;
        Save(backup: true);
    }

    private string Backup(int number) => _path + $".bak{number}";

    private static State? Read(string path)
    {
        try { return File.Exists(path) ? JsonSerializer.Deserialize<State>(File.ReadAllText(path), Json) : null; }
        catch (Exception e) when (e is JsonException or IOException) { return null; }
    }

    private void Save(bool backup)
    {
        if (backup && Read(_path) is not null)
        {
            for (var i = Backups; i > 1; i--)
                if (File.Exists(Backup(i - 1))) File.Copy(Backup(i - 1), Backup(i), true);
            File.Copy(_path, Backup(1), true);
        }
        File.WriteAllText(_path + ".tmp", JsonSerializer.Serialize(_state, Json));
        File.Move(_path + ".tmp", _path, true);
    }

    private bool Change(Func<State, bool> change, bool backup = true)
    {
        lock (_lock)
        {
            if (!change(_state)) return false;
            Save(backup);
        }
        Changed?.Invoke();
        return true;
    }

    public bool SetUp { get { lock (_lock) return _state.SetUp; } }
    public bool CanUndo { get { lock (_lock) return _removed is not null; } }
    public Key[] Keys { get { lock (_lock) return [.. _state.Keys]; } }
    public Key? Find(string? id) { lock (_lock) return _state.Keys.FirstOrDefault(k => k.Id == id); }

    public static string NewId() => Convert.ToHexString(RandomNumberGenerator.GetBytes(6)).ToLowerInvariant();

    /// <summary>Only the PC calls this, after the user has approved the keys there.</summary>
    public void Add(IEnumerable<Key> keys, bool setUp = false) => Change(s =>
    {
        s.Keys.AddRange(keys);
        s.SetUp |= setUp;
        s.TabsKey |= setUp;
        return true;
    });

    public bool Rename(string id, string? name) => Replace(id, k => Pages.CleanName(name) is { Length: > 0 } clean ? k with { Name = clean } : null);

    public bool Recolor(string id, string? color) => Replace(id, k => Pages.Colors.Contains(color) ? k with { Color = color! } : null);

    /// <summary>A logo only changes how a key looks, so it does not push a real change out of the backups.</summary>
    public bool SetArt(string id, string? art) => Change(s =>
    {
        var i = s.Keys.FindIndex(k => k.Id == id);
        if (i < 0 || s.Keys[i].Art == art) return false;
        s.Keys[i] = s.Keys[i] with { Art = art };
        return true;
    }, backup: false);

    /// <summary>Counted quietly: no backup, and nothing is pushed to the phone.</summary>
    public void CountUse(string id)
    {
        lock (_lock)
        {
            var i = _state.Keys.FindIndex(k => k.Id == id);
            if (i < 0) return;
            _state.Keys[i] = _state.Keys[i] with { Uses = _state.Keys[i].Uses + 1 };
            Save(backup: false);
        }
    }

    private static readonly string[] Launchers = ["Discord", "Epic", "Steam", "Xbox"];

    /// <summary>The game on the Games page that has been pressed most; the first one if none has.</summary>
    public Key? MostPlayed() => Keys.Where(k => k.Page == "games" && k.Kind is Kind.App or Kind.Game && !Launchers.Contains(k.Name))
        .OrderByDescending(k => k.Uses).FirstOrDefault();

    /// <summary>Changes what a macro does. Only after the user has agreed on the PC.</summary>
    public bool SetSteps(string id, List<Step> steps) => Replace(id, k => k.Kind == Kind.Macro ? k with { Steps = steps } : null);

    private bool Replace(string id, Func<Key, Key?> update) => Change(s =>
    {
        var i = s.Keys.FindIndex(k => k.Id == id);
        if (i < 0 || update(s.Keys[i]) is not { } changed) return false;
        s.Keys[i] = changed;
        return true;
    });

    /// <summary>Moves a key to a new place among the keys of its own page.</summary>
    public bool Move(string id, int index) => Change(s =>
    {
        var key = s.Keys.FirstOrDefault(k => k.Id == id);
        if (key is null) return false;
        var page = s.Keys.Where(k => k.Page == key.Page && k.Id != id).ToList();
        page.Insert(Math.Clamp(index, 0, page.Count), key);
        var next = 0;
        for (var i = 0; i < s.Keys.Count; i++)
            if (s.Keys[i].Page == key.Page) s.Keys[i] = page[next++];
        return true;
    });

    public bool Remove(string id) => Change(s =>
    {
        var i = s.Keys.FindIndex(k => k.Id == id);
        if (i < 0) return false;
        _removed = (s.Keys[i], i);
        s.Keys.RemoveAt(i);
        return true;
    });

    public bool Undo() => Change(s =>
    {
        if (_removed is not var (key, index)) return false;
        s.Keys.Insert(Math.Min(index, s.Keys.Count), key);
        _removed = null;
        return true;
    });

    public bool RestoreBackup()
    {
        var older = Read(Backup(1));
        return older is not null && Change(_ => { _state = older; return true; });
    }

    public PhoneKey[] ForPhone()
    {
        var keys = Keys;
        return keys.Select(k => new PhoneKey(k.Id, k.Page, k.Name, k.Color, k.Icon, k.Kind.ToString().ToLowerInvariant(),
            k.Kind != Kind.Macro ? "" : string.Join(", ", k.Steps.Select(step => step.Volume is { } v ? $"volume {v}%"
                : step.Top is not null ? "most played game" : keys.FirstOrDefault(x => x.Id == step.KeyId)?.Name).Where(n => n is not null)),
            k.Art, k.Steps)).ToArray();
    }
}
