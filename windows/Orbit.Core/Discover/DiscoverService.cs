using System.Text.Json;
using Orbit.Core.Deck;

namespace Orbit.Core.Discover;

/// <summary>Fetches the lists, keeps them on disk and opens one item on the PC by its ID.</summary>
public sealed class DiscoverService
{
    public const string Credit = "credit-gamerpower";
    public CricketService? Cricket { get; init; }
    private const int Top = 10;

    private sealed class Cached
    {
        public long Updated { get; set; }
        public long Tried { get; set; }
        public bool Failed { get; set; }
        public List<Story> Items { get; set; } = [];
    }

    private sealed class Saved
    {
        public Dictionary<string, Cached> Sources { get; set; } = [];
        /// <summary>Links the phone may still hold after a list has moved on.</summary>
        public List<string[]> Seen { get; set; } = [];
    }

    private readonly string _file;
    private readonly Func<string, Task<string>> _fetch;
    private readonly ILauncher _launcher;
    private readonly IScreen _screen;
    private readonly Log _log;
    private readonly Func<DateTimeOffset> _now;
    private readonly SemaphoreSlim _turn = new(1);
    private readonly object _gate = new();
    private readonly Saved _saved;

    public DiscoverService(string dir, ILauncher launcher, IScreen screen, Log log,
        Func<string, Task<string>>? fetch = null, Func<DateTimeOffset>? now = null)
    {
        _file = Path.Combine(dir, "discover.json");
        (_launcher, _screen, _log, _now) = (launcher, screen, log, now ?? (() => DateTimeOffset.Now));
        if (fetch is null)
        {
            var http = new HttpClient { Timeout = TimeSpan.FromSeconds(15), MaxResponseContentBufferSize = 4 * 1024 * 1024 };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("ORBIT/1.0");
            fetch = url => http.GetStringAsync(url);
        }
        _fetch = fetch;
        Saved? loaded = null;
        try { loaded = JsonSerializer.Deserialize<Saved>(File.ReadAllText(_file)); }
        catch (Exception e) when (e is IOException or JsonException or UnauthorizedAccessException) { }
        _saved = loaded ?? new Saved();
    }

    /// <param name="force">Someone tapped Refresh: fetch now, though never twice within a minute.</param>
    public async Task<StoryList[]> Get(bool force = false)
    {
        await _turn.WaitAsync();
        try
        {
            var today = _now().LocalDateTime;
            await Task.WhenAll(
                Refresh("india", Feeds.India, 20, Feeds.GoogleNews, force),
                Refresh("ai", Feeds.Ai, 30, Feeds.GoogleNews, force),
                Refresh("papers", Feeds.Papers, 12 * 60, Feeds.Arxiv, false),
                Refresh("games", Feeds.Games, 60, json => Feeds.GamerPower(json, today), force));
            lock (_gate)
            {
                StoryList[] lists = [Shown("india", Feeds.Merge(Of("india").Items).Take(Top)), Shown("ai", Mixed()), Shown("games", Of("games").Items.Take(20))];
                Remember(lists);
                Save();
                return lists;
            }
        }
        finally { _turn.Release(); }
    }

    /// <summary>Mostly news, with at most two papers, placed at fifth and last.</summary>
    private List<Story> Mixed()
    {
        var papers = Of("papers").Items.Take(2).ToList();
        var list = Feeds.Merge(Of("ai").Items).Take(Top - papers.Count).ToList();
        if (list.Count == 0) return papers;
        if (papers.Count > 0) list.Insert(Math.Min(4, list.Count), papers[0]);
        if (papers.Count > 1) list.Add(papers[1]);
        return list;
    }

    private Cached Of(string name)
    {
        lock (_gate)
        {
            if (!_saved.Sources.TryGetValue(name, out var cached)) _saved.Sources[name] = cached = new Cached();
            return cached;
        }
    }

    private StoryList Shown(string name, IEnumerable<Story> items)
    {
        var source = Of(name);
        return new StoryList(name, source.Updated, source.Failed, items.ToArray());
    }

    private async Task Refresh(string name, string url, int minutes, Func<string, List<Story>> parse, bool force)
    {
        var source = Of(name);
        var now = _now().ToUnixTimeSeconds();
        // After a failure, wait two minutes before trying again by itself.
        if (!force && now - source.Updated < minutes * 60) return;
        if (now - source.Tried < (force ? 60 : 120)) return;
        source.Tried = now;
        try
        {
            var items = parse(await _fetch(url));
            if (items.Count == 0 && name != "games") throw new InvalidDataException("empty feed");
            (source.Items, source.Updated, source.Failed) = (items, now, false);
        }
        catch (Exception e)
        {
            // Any trouble with a source keeps the older list; only the kind of error is logged.
            source.Failed = true;
            _log.Add($"Discover: could not refresh {name} ({e.GetType().Name})");
        }
    }

    private void Remember(StoryList[] lists)
    {
        foreach (var story in lists.SelectMany(l => l.Items))
        {
            _saved.Seen.RemoveAll(s => s[0] == story.Id);
            _saved.Seen.Add([story.Id, story.Link]);
        }
        if (_saved.Seen.Count > 300) _saved.Seen.RemoveRange(0, _saved.Seen.Count - 300);
    }

    private void Save()
    {
        try { File.WriteAllText(_file, JsonSerializer.Serialize(_saved)); }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { _log.Add("Discover: could not save the lists"); }
    }

    /// <summary>Null when opened. Only an https link from the PC's own lists can ever be opened.</summary>
    public string? Open(string? id)
    {
        if (_screen.Locked) return "locked";
        string? link;
        lock (_gate) link = id == Credit ? "https://www.gamerpower.com/" : _saved.Seen.FirstOrDefault(s => s[0] == id)?[1];
        if (link is null || !Feeds.Safe(link)) return "gone";
        try
        {
            _launcher.Open(new Key { Id = "discover", Name = "Story", Kind = Kind.Url, Target = link });
            return null;
        }
        catch (Exception e) when (e is System.ComponentModel.Win32Exception or IOException or InvalidOperationException)
        {
            _log.Add($"Discover: could not open ({e.GetType().Name})");
            return "failed";
        }
    }
}
