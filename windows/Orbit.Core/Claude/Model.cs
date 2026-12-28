using System.Text.Json.Serialization;

namespace Orbit.Core.Claude;

/// <param name="State">working, needs (waiting on the phone), pc (waiting at the PC), done, error, stopped or idle.</param>
/// <param name="Final">Claude's last message of a finished turn, in its own words.</param>
public sealed record SessionView(string Id, string Project, string Folder, string State, long Since, string? Request, string? Final, bool FinalCut);

public sealed record Note(long At, string Session, string Project, string Text);

public sealed record Folder(string Id, string Name, string Path);

public sealed record Board(SessionView[] Sessions, string[] Cards, Note[] Recent, Folder[] Folders, bool PinSet);

/// <param name="Kind">you, claude, command, edit, tool, result or error.</param>
public sealed record FeedItem(long N, long At, string Kind, string Title, string Text, bool Cut);

/// <param name="Sign">"+" added, "-" removed, " " unchanged.</param>
public sealed record DiffLine(string Sign, string Text);

public sealed record FileDiff(string Path, string Note, int Added, int Removed, DiffLine[] Lines);

public sealed record Option(string Label, string Description, bool Recommended);

public sealed record Question(string Text, string Header, bool Multi, Option[] Options);

/// <summary>Something Claude is waiting for. <see cref="Can"/> false means it must be answered on the PC.</summary>
public sealed record Card
{
    public required string Id { get; init; }
    public required string Session { get; init; }
    public required string Project { get; init; }
    public required string Folder { get; init; }
    /// <summary>command, edit, question, plan or tool.</summary>
    public required string Kind { get; init; }
    public string Tool { get; init; } = "";
    public string? Message { get; init; }
    public string? Reason { get; init; }
    public string? Text { get; init; }
    public FileDiff? File { get; init; }
    public Question[]? Questions { get; init; }
    public bool Can { get; init; } = true;
    public string? Why { get; init; }
    public int Left { get; init; }
}
