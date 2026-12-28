using Orbit.Core;
using Orbit.Core.Deck;
using Orbit.Core.Discover;

namespace Orbit.Tests;

public sealed class DiscoverTests : IDisposable
{
    private readonly string _dir = Directory.CreateTempSubdirectory("orbit-discover-").FullName;
    private readonly Log _log = new();
    private readonly Recorder _launcher = new();
    private readonly Screen _screen = new();
    private DateTimeOffset _now = new(2026, 12, 24, 12, 0, 0, TimeSpan.Zero);
    private bool _offline;

    private sealed class Recorder : ILauncher
    {
        public List<string?> Opened { get; } = [];
        public void Open(Key key) => Opened.Add(key.Target);
    }

    private sealed class Screen : IScreen
    {
        public bool Locked { get; set; }
        public void Screenshot() { }
    }

    public void Dispose() => Directory.Delete(_dir, true);

    private static string Item(string title, string link) =>
        $"<item><title>{title} - Paper</title><link>{link}</link><pubDate>Thu, 24 Dec 2026 05:00:00 GMT</pubDate><source url=\"https://p.example\">Paper</source></item>";

    private static string Rss(params string[] items) => $"<rss><channel>{string.Concat(items)}</channel></rss>";

    private string Answer(string url)
    {
        if (_offline) throw new HttpRequestException("offline");
        if (url == Feeds.India) return Rss(
            Item("Dense fog blankets Delhi, flights disrupted", "https://a.example/1"),
            Item("Delhi flights disrupted as dense fog blankets city", "https://b.example/2"),
            Item("Parliament passes the transport bill", "https://a.example/3"),
            Item("Not secure", "http://a.example/4"));
        if (url == Feeds.Ai) return Rss(Enumerable.Range(1, 12).Select(i => Item($"Company{i} launches gadget{i} assistant{i}", $"https://ai.example/{i}")).ToArray());
        if (url == Feeds.Papers) return "<feed xmlns=\"http://www.w3.org/2005/Atom\">" + string.Concat(Enumerable.Range(1, 4).Select(i =>
            $"<entry><id>http://arxiv.org/abs/{i}</id><title>Paper {i}</title><published>2026-12-23T00:00:00Z</published></entry>")) + "</feed>";
        return """
            [{"title":"Comet (Epic Games) Giveaway","end_date":"2026-12-31 23:59:00","published_date":"2026-12-20 10:00:00","gamerpower_url":"https://www.gamerpower.com/comet"},
             {"title":"Old (Steam) Giveaway","end_date":"2026-12-01 23:59:00","gamerpower_url":"https://www.gamerpower.com/old"}]
            """;
    }

    private DiscoverService Service() => new(_dir, _launcher, _screen, _log, url => Task.FromResult(Answer(url)), () => _now);

    [Fact]
    public async Task Lists_are_merged_capped_and_mostly_news()
    {
        var lists = await Service().Get();
        var india = lists[0].Items;
        Assert.Equal(["Dense fog blankets Delhi, flights disrupted", "Parliament passes the transport bill"], india.Select(s => s.Title));
        Assert.Equal("Paper", india[0].Source);
        Assert.Equal(10, lists[1].Items.Length);
        Assert.Equal(2, lists[1].Items.Count(s => s.Source == "arXiv paper"));
        Assert.NotEqual("arXiv paper", lists[1].Items[0].Source);
        var game = Assert.Single(lists[2].Items);
        Assert.Equal(("Comet", "Epic Games", "2026-12-31"), (game.Title, game.Source, game.Ends));
    }

    [Fact]
    public async Task Only_items_from_the_PCs_own_lists_open_and_never_when_locked()
    {
        var service = Service();
        var lists = await service.Get();
        Assert.Null(service.Open(lists[0].Items[0].Id));
        Assert.Equal("gone", service.Open("https://evil.example"));
        Assert.Equal("gone", service.Open(null));
        _screen.Locked = true;
        Assert.Equal("locked", service.Open(lists[0].Items[0].Id));
        Assert.Equal(["https://a.example/1"], _launcher.Opened);
    }

    [Fact]
    public async Task Old_lists_stay_and_say_so_when_a_source_fails()
    {
        var first = await Service().Get();
        _offline = true;
        _now = _now.AddHours(5);
        var later = await Service().Get();
        Assert.True(later[0].Failed);
        Assert.Equal(first[0].Updated, later[0].Updated);
        Assert.Equal(first[0].Items.Length, later[0].Items.Length);
    }

    [Fact]
    public async Task Refresh_fetches_early_but_not_twice_in_a_minute()
    {
        var service = Service();
        var first = (await service.Get())[0].Updated;
        _now = _now.AddSeconds(30);
        Assert.Equal(first, (await service.Get(force: true))[0].Updated);
        _now = _now.AddSeconds(60);
        Assert.Equal(first, (await service.Get())[0].Updated);
        Assert.True((await service.Get(force: true))[0].Updated > first);
    }

    [Fact]
    public async Task A_source_that_never_answered_gives_an_empty_list()
    {
        _offline = true;
        var lists = await Service().Get();
        Assert.All(lists, l => { Assert.Empty(l.Items); Assert.Equal(0, l.Updated); Assert.True(l.Failed); });
    }
}
