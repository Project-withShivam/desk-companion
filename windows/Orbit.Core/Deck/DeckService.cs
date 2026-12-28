using System.Security.Cryptography;

namespace Orbit.Core.Deck;

/// <summary>The rules of the deck: what a phone may ask for, and what the PC checks before doing it.</summary>
public sealed class DeckService(DeckStore store, ILauncher launcher, IPower power, IAudio audio, IScreen screen,
    IApprover approver, Func<Item[]> findItems, Log log, Func<DateTime>? clock = null)
{
    public static readonly TimeSpan ConfirmLifetime = TimeSpan.FromSeconds(10);
    public int CountdownSeconds { get; init; } = 10;
    public int StepDelayMs { get; init; } = 700;

    private readonly Func<DateTime> _now = clock ?? (() => DateTime.UtcNow);
    private readonly object _lock = new();
    private (string Token, string KeyId, object Owner, DateTime Expires)? _confirm;
    private CancellationTokenSource? _countdown;
    private Item[] _items = [];
    private bool _asking;

    public DeckStore Store => store;

    private readonly HashSet<string> _noArt = [];
    private int _finding;

    /// <summary>How the PC app finds real logos. Unset in tests.</summary>
    public Func<Key, byte[]?>? FindArt { get; init; }
    public ArtStore? Art { get; init; }

    /// <summary>Gives every app, game and website key its logo, one at a time.</summary>
    public void FillArt()
    {
        if (FindArt is null || Art is null || Interlocked.Exchange(ref _finding, 1) == 1) return;
        try
        {
            Key? Next() { lock (_noArt) return store.Keys.FirstOrDefault(k => k.Art is null && k.Kind is Kind.App or Kind.Game or Kind.Url && !_noArt.Contains(k.Id)); }
            while (Next() is { } key)
            {
                if (Art.Save(FindArt(key)) is { } hash) store.SetArt(key.Id, hash);
                else lock (_noArt) _noArt.Add(key.Id);
            }
        }
        finally { _finding = 0; }
    }

    /// <summary>A picture chosen on the phone; no picture means go back to the normal logo.</summary>
    public string? SetArt(string? keyId, string? base64)
    {
        if (Art is null || store.Find(keyId) is not { } key) return "unknown_key";
        if (string.IsNullOrEmpty(base64))
        {
            lock (_noArt) _noArt.Remove(key.Id);
            store.SetArt(key.Id, null);
            return null;
        }
        var data = new byte[base64.Length];
        if (!Convert.TryFromBase64String(base64, data, out var length) || Art.Save(data[..length]) is not { } hash) return "bad_picture";
        store.SetArt(key.Id, hash);
        return null;
    }
    public bool Locked => screen.Locked;

    public (int Volume, bool Muted) Sound()
    {
        try { return audio.Read(); }
        catch (System.Runtime.InteropServices.COMException) { return (0, false); }
    }

    private static readonly Kind[] Opens = [Kind.App, Kind.Game, Kind.Folder, Kind.Url, Kind.Command, Kind.Macro, Kind.Screenshot];

    /// <summary>Presses a key. Null means done; "confirm" comes with a one-time token.</summary>
    public async Task<(string? Reason, string? Token)> Press(string? keyId, object owner)
    {
        var key = store.Find(keyId);
        if (key is null) return ("unknown_key", null);
        if (key.Kind == Kind.CloseTabs && screen.Locked) return ("locked", null);
        if (key.Kind is Kind.Shutdown or Kind.Restart or Kind.CloseTabs)
        {
            var token = Convert.ToHexString(RandomNumberGenerator.GetBytes(16));
            lock (_lock) _confirm = (token, key.Id, owner, _now() + ConfirmLifetime);
            return ("confirm", token);
        }
        if (Opens.Contains(key.Kind) && screen.Locked) return ("locked", null);
        if (key.Kind == Kind.Macro) return (await RunMacro(key), null);
        var failed = Run(key);
        if (failed is null) store.CountUse(key.Id);
        return (failed, null);
    }

    private string? Run(Key key)
    {
        try
        {
            switch (key.Kind)
            {
                case Kind.Lock: power.Lock(); break;
                case Kind.Screenshot: screen.Screenshot(); break;
                case Kind.App or Kind.Game or Kind.Folder or Kind.Url or Kind.Command: launcher.Open(key); break;
                default: return "not_allowed"; // power keys and macros are never a step of anything
            }
            log.Add($"Key pressed ({key.Kind}): ok");
            return null;
        }
        catch (Exception e) when (e is System.ComponentModel.Win32Exception or IOException or InvalidOperationException
            or System.Runtime.InteropServices.ExternalException)
        {
            log.Add($"Key pressed ({key.Kind}): failed, {e.GetType().Name}");
            return "could_not_start";
        }
    }

    private async Task<string?> RunMacro(Key macro)
    {
        var failed = new List<string>();
        foreach (var step in macro.Steps)
        {
            if (step.Volume is { } volume) { audio.SetVolume(Math.Clamp(volume, 0, 100)); continue; }
            var key = step.Top is null ? store.Find(step.KeyId) : store.MostPlayed();
            if (key is null) continue;
            if (screen.Locked) return "locked";
            if (Run(key) is not null) failed.Add(key.Name);
            await Task.Delay(StepDelayMs);
        }
        return failed.Count == 0 ? null : "failed: " + string.Join(", ", failed);
    }

    /// <summary>Second step of shut down and restart: the token works once, soon, and only for the phone that asked.</summary>
    public string? Confirm(string? token, object owner)
    {
        Key? key;
        CancellationTokenSource countdown;
        lock (_lock)
        {
            if (_confirm is not var (expected, keyId, asker, expires) || token != expected || !ReferenceEquals(owner, asker)) return "not_confirmed";
            _confirm = null;
            if (_now() > expires) return "expired";
            key = store.Find(keyId);
            if (key is null) return "unknown_key";
            // Closing happens at once: there is nothing to count down to.
            if (key.Kind == Kind.CloseTabs)
            {
                if (screen.Locked) return "locked";
                power.CloseAll();
                log.Add("Open windows asked to close");
                return null;
            }
            if (_countdown is not null) return "busy";
            countdown = _countdown = new CancellationTokenSource();
        }
        var restart = key.Kind == Kind.Restart;
        log.Add($"{(restart ? "Restart" : "Shut down")} confirmed, counting down");
        approver.ShowCountdown(restart ? "Restarting" : "Shutting down", CountdownSeconds, countdown.Token, CancelPower);
        _ = Task.Run(async () =>
        {
            try
            {
                await Task.Delay(TimeSpan.FromSeconds(CountdownSeconds), countdown.Token);
                if (restart) power.Restart(); else power.Shutdown();
            }
            catch (OperationCanceledException) { log.Add("Shut down or restart cancelled"); }
            finally
            {
                lock (_lock) _countdown = null;
                countdown.Cancel();
            }
        });
        return null;
    }

    public void CancelPower() { lock (_lock) _countdown?.Cancel(); }

    public string? Control(string? action)
    {
        try
        {
            switch (action)
            {
                case "volUp": audio.SetVolume(Math.Min(100, audio.Read().Volume + 5)); break;
                case "volDown": audio.SetVolume(Math.Max(0, audio.Read().Volume - 5)); break;
                case "mute": audio.ToggleMute(); break;
                case "playPause": audio.PlayPause(); break;
                default: return "unknown_action";
            }
            return null;
        }
        catch (System.Runtime.InteropServices.COMException) { return "no_audio"; }
    }

    /// <summary>Changes that only move or relabel existing keys, so a phone may make them.</summary>
    public string? Edit(string? op, string? keyId, string? name, string? color, int? index)
    {
        var done = op switch
        {
            "rename" => store.Rename(keyId ?? "", name),
            "recolor" => store.Recolor(keyId ?? "", color),
            "move" => store.Move(keyId ?? "", index ?? 0),
            "remove" => store.Remove(keyId ?? ""),
            "undo" => store.Undo(),
            _ => false,
        };
        return done ? null : "not_changed";
    }

    /// <summary>Names only: paths stay here.</summary>
    public CatalogEntry[] Catalog()
    {
        _items = findItems();
        return _items.Select(i => new CatalogEntry(i.Cid, i.Name, i.Kind.ToString().ToLowerInvariant())).ToArray();
    }

    /// <summary>Asks the person at the PC, one window at a time.</summary>
    private async Task<string?> Ask(Func<Task<string?>> ask)
    {
        if (screen.Locked) return "locked";
        lock (_lock)
        {
            if (_asking) return "busy";
            _asking = true;
        }
        try { return await ask(); }
        finally { lock (_lock) _asking = false; }
    }

    public Task<string?> RequestAdd(string? cid, string? page) => Ask(async () =>
    {
        var item = _items.FirstOrDefault(i => i.Cid == cid);
        if (item is null || !Pages.All.Contains(page)) return "unknown_item";
        var details = $"Add \"{item.Name}\" to the {page} page?\n\n{item.Kind}: {item.Target}{(item.Args is null ? "" : " " + item.Args)}";
        if (!await approver.Approve("Your phone wants to add a key", details)) return "denied";
        store.Add([NewKey(item.Name, page!, item.Kind, item.Target, item.Args, item.Icon)]);
        log.Add($"Key added ({item.Kind})");
        return null;
    });

    public Task<string?> RequestWebsite(string? page) => Ask(async () =>
    {
        if (!Pages.All.Contains(page)) return "unknown_item";
        if (await approver.PickWebsite() is not var (name, url) || !IsWebAddress(url)) return "denied";
        if (!await approver.Approve("Add this website as a key?", $"{name}\n\n{url}")) return "denied";
        store.Add([NewKey(name, page!, Kind.Url, url, null, "globe")]);
        log.Add("Key added (website)");
        return null;
    });

    public string? RequestMacroEdit(string? keyId)
    {
        if (screen.Locked) return "locked";
        if (store.Find(keyId) is not { Kind: Kind.Macro }) return "unknown_key";
        approver.EditMacro(keyId!);
        return null;
    }

    public const int MostSteps = 8;

    /// <summary>The phone may propose what a shortcut opens; the person at the PC decides.</summary>
    public Task<string?> RequestSteps(string? keyId, List<Step>? steps) => Ask(async () =>
    {
        if (store.Find(keyId) is not { Kind: Kind.Macro } macro) return "unknown_key";
        if (steps is null || steps.Count is 0 or > MostSteps) return "not_changed";
        var lines = new List<string>();
        foreach (var step in steps)
        {
            if (step is { KeyId: null, Top: null, Volume: >= 0 and <= 100 }) lines.Add($"Set volume to {step.Volume}%");
            else if (step is { KeyId: null, Volume: null, Top: "games" }) lines.Add("Open the most played game");
            else if (step is { Volume: null, Top: null } && store.Find(step.KeyId) is { } key && key.Kind is not (Kind.Macro or Kind.Shutdown or Kind.Restart or Kind.CloseTabs))
                lines.Add($"{key.Name} ({key.Kind}): {key.Target}");
            else return "not_changed";
        }
        if (!await approver.Approve($"Your phone wants to change what \"{macro.Name}\" does", string.Join("\n", lines))) return "denied";
        store.SetSteps(macro.Id, steps);
        log.Add("Shortcut steps changed");
        return null;
    });

    public static bool IsWebAddress(string url) =>
        Uri.TryCreate(url, UriKind.Absolute, out var u) && (u.Scheme == Uri.UriSchemeHttp || u.Scheme == Uri.UriSchemeHttps);

    public static Key NewKey(string name, string page, Kind kind, string? target, string? args, string icon) => new()
    {
        Id = DeckStore.NewId(), Page = page, Name = Pages.CleanName(name) is { Length: > 0 } n ? n : "Key",
        Color = Pages.Colors[RandomNumberGenerator.GetInt32(Pages.Colors.Length)],
        Kind = kind, Target = target, Args = args, Icon = icon,
    };
}
