namespace Orbit.Core.Deck;

/// <summary>Everything the deck does to Windows goes through these, so tests never touch the real PC.</summary>
public interface ILauncher { void Open(Key key); }

public interface IPower
{
    void Lock();
    void Shutdown();
    void Restart();
    /// <summary>Asks every open window to close, as the X button does.</summary>
    void CloseAll();
}

public interface IAudio
{
    (int Volume, bool Muted) Read();
    void SetVolume(int percent);
    void ToggleMute();
    void PlayPause();
}

public interface IScreen
{
    bool Locked { get; }
    void Screenshot();
}

/// <summary>Records what would have happened. Used by tests and by every debug build.</summary>
public sealed class TestPower(Log log) : IPower
{
    public void Lock() => log.Add("TEST MODE: would lock");
    public void Shutdown() => log.Add("TEST MODE: would shut down");
    public void Restart() => log.Add("TEST MODE: would restart");
    public void CloseAll() => log.Add("TEST MODE: would close every window");
}

/// <summary>A catalog entry. The phone sees only <see cref="Cid"/>, the name and the type.</summary>
public sealed record Item(string Cid, string Name, Kind Kind, string Target, string? Args = null, string Icon = "app");

public sealed record CatalogEntry(string Cid, string Name, string Kind);

/// <summary>Windows on the PC that ask the person sitting there. Every "no" or timeout returns false.</summary>
public interface IApprover
{
    Task<bool> Approve(string title, string details);
    /// <summary>Shows the website picker on the PC; returns the chosen name and address, or null.</summary>
    Task<(string Name, string Url)?> PickWebsite();
    void EditMacro(string keyId);
    /// <summary>Shows the countdown with Cancel; <paramref name="cancel"/> closes it from the phone's side.</summary>
    void ShowCountdown(string title, int seconds, CancellationToken cancel, Action cancelled);
}
