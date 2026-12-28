namespace Orbit.Core.Deck;

public enum Kind { App, Game, Folder, Url, Command, Macro, Screenshot, Lock, Restart, Shutdown, CloseTabs }

/// <summary>One step of a macro: press another key, set the volume, or open the most played game.</summary>
public sealed record Step(string? KeyId = null, int? Volume = null, string? Top = null);

/// <summary>A key as the PC stores it. <see cref="Target"/> and <see cref="Args"/> never leave the PC.</summary>
public sealed record Key
{
    public string Id { get; init; } = "";
    public string Page { get; init; } = "code";
    public string Name { get; init; } = "";
    public string Color { get; init; } = "v";
    public string Icon { get; init; } = "app";
    public Kind Kind { get; init; }
    public string? Target { get; init; }
    public string? Args { get; init; }
    public List<Step> Steps { get; init; } = [];
    /// <summary>Hash of the key's logo, if it has one.</summary>
    public string? Art { get; init; }
    /// <summary>How often the phone has pressed it.</summary>
    public int Uses { get; init; }
}

/// <summary>What the phone is allowed to know about a key.</summary>
public sealed record PhoneKey(string Id, string Page, string Name, string Color, string Icon, string Kind, string Sub, string? Art, List<Step> Steps);

public static class Pages
{
    public static readonly string[] All = ["code", "web", "games", "pc"];
    public static readonly string[] Colors = ["c", "v", "m", "a", "p"];
    public const int NameLength = 24;

    public static string CleanName(string? name)
    {
        var clean = new string((name ?? "").Where(c => !char.IsControl(c)).ToArray()).Trim();
        return clean.Length > NameLength ? clean[..NameLength].Trim() : clean;
    }
}
