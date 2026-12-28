using Orbit.Core;
using Orbit.Core.Discover;

namespace Orbit.Tests;

/// <summary>The sample follows CricketData's cricScore format; it is not a real response.</summary>
public sealed class CricketTests : IDisposable
{
    private readonly string _dir = Directory.CreateTempSubdirectory("orbit-cricket-").FullName;
    private readonly Log _log = new();
    private DateTimeOffset _now = new(2026, 12, 24, 14, 0, 0, TimeSpan.Zero);
    private int _calls;

    public void Dispose() => Directory.Delete(_dir, true);

    private const string Sample = """
        {"apikey":"secret-key-1","status":"success","info":{"hitsToday":1,"hitsLimit":100},"data":[
          {"t1":"England [ENG]","t2":"Pakistan [PAK]","t1s":"312/8 (90)","t2s":"","matchType":"test","ms":"live","status":"Day 1","dateTimeGMT":"2026-12-24T10:00:00"},
          {"t1":"India [IND]","t2":"Sri Lanka [SL]","t1s":"186/4 (18.2)","t2s":"","matchType":"t20","ms":"live","status":"India chose to bat","dateTimeGMT":"2026-12-24T13:30:00"},
          {"t1":"India [IND]","t2":"Sri Lanka [SL]","matchType":"t20","ms":"fixture","status":"Match not started","dateTimeGMT":"2026-12-27T13:30:00"},
          {"t1":"India A [INDA]","t2":"England A [ENGA]","matchType":"odi","ms":"result","status":"India A won","dateTimeGMT":"2026-12-22T04:00:00"}]}
        """;

    private CricketService Service(CricketKey key) =>
        new(_dir, key, _log, url => { _calls++; return Task.FromResult(Sample); }, () => _now);

    [Fact]
    public async Task Without_a_key_nothing_is_fetched()
    {
        var board = await Service(new CricketKey(_dir)).Get(refresh: true);
        Assert.True(board.NeedsKey);
        Assert.Equal(0, _calls);
    }

    [Fact]
    public async Task India_comes_first_and_the_key_stays_out_of_files()
    {
        var key = new CricketKey(_dir);
        key.Save("secret-key-1");
        var board = await Service(key).Get();
        Assert.Equal(["live India", "next India", "live England", "done India A"], board.Matches.Select(m => $"{m.State} {m.Team1}"));
        Assert.Equal("186/4 (18.2)", board.Matches[0].Score1);
        Assert.All(Directory.GetFiles(_dir), f => Assert.DoesNotContain("secret-key-1", File.ReadAllText(f)));
    }

    [Fact]
    public async Task Scores_are_fetched_on_refresh_and_never_past_the_daily_limit()
    {
        var key = new CricketKey(_dir);
        key.Save("secret-key-1");
        var service = Service(key);
        await service.Get();
        _now = _now.AddMinutes(30);
        await service.Get();
        Assert.Equal(1, _calls);
        await service.Get(refresh: true);
        Assert.Equal(2, _calls);
        for (var i = 0; i < 100; i++)
        {
            _now = _now.AddSeconds(31);
            await service.Get(refresh: true);
        }
        Assert.Equal(CricketService.DailyLimit, _calls);
        Assert.Contains("used up", (await service.Get(refresh: true)).Problem);
    }
}
