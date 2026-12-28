namespace Orbit.Core.Discover;

/// <summary>One headline or free game. <see cref="Time"/> is Unix seconds, 0 when the source gives none.</summary>
public sealed record Story(string Id, string Title, string Source, long Time, string Link, string? Ends = null);

/// <param name="Updated">When the PC last fetched this list successfully (Unix seconds); 0 if never.</param>
/// <param name="Failed">The latest try did not work, so the items are older ones.</param>
public sealed record StoryList(string Name, long Updated, bool Failed, Story[] Items);
