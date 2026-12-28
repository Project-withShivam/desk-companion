using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Orbit.Core.Discover;

/// <param name="State">"live", "next" or "done".</param>
/// <param name="Start">Unix seconds, 0 if unknown.</param>
public sealed record CricketMatch(string Team1, string Team2, string Score1, string Score2, string Type, string State,
    string Status, long Start, bool India);

/// <param name="Updated">When the PC last got an answer (Unix seconds); 0 if never.</param>
/// <param name="Problem">A short sentence when something is wrong, else null.</param>
public sealed record CricketBoard(long Updated, bool NeedsKey, string? Problem, CricketMatch[] Matches);

/// <summary>The CricketData key, encrypted for this Windows user. It never leaves the PC except to CricketData.</summary>
public sealed class CricketKey(string dir)
{
    private readonly string _file = Path.Combine(dir, "cricket.key");

    public bool Has => File.Exists(_file);

    public void Save(string key)
    {
        if (string.IsNullOrWhiteSpace(key)) File.Delete(_file);
        else File.WriteAllBytes(_file, ProtectedData.Protect(Encoding.UTF8.GetBytes(key.Trim()), null, DataProtectionScope.CurrentUser));
    }

    public string? Read()
    {
        try { return Encoding.UTF8.GetString(ProtectedData.Unprotect(File.ReadAllBytes(_file), null, DataProtectionScope.CurrentUser)); }
        catch (Exception e) when (e is IOException or CryptographicException or UnauthorizedAccessException) { return null; }
    }
}

/// <summary>Scores from CricketData's free plan: fetched when someone taps Refresh, not on a timer.</summary>
public sealed partial class CricketService
{
    /// <summary>The free plan gives 100 requests a day; 10 are kept spare.</summary>
    public const int DailyLimit = 90;
    private const string Url = "https://api.cricapi.com/v1/cricScore?apikey=";

    private sealed class Saved
    {
        public long Updated { get; set; }
        public long Tried { get; set; }
        public string Day { get; set; } = "";
        public int Used { get; set; }
        public string? Problem { get; set; }
        public List<CricketMatch> Matches { get; set; } = [];
    }

    private readonly CricketKey _key;
    private readonly string _file;
    private readonly string _raw;
    private readonly Log _log;
    private readonly Func<string, Task<string>> _fetch;
    private readonly Func<DateTimeOffset> _now;
    private readonly SemaphoreSlim _turn = new(1);
    private Saved _saved = new();

    public CricketService(string dir, CricketKey key, Log log, Func<string, Task<string>>? fetch = null, Func<DateTimeOffset>? now = null)
    {
        (_key, _log, _now) = (key, log, now ?? (() => DateTimeOffset.Now));
        _file = Path.Combine(dir, "cricket.json");
        _raw = Path.Combine(dir, "cricket-last.json");
        if (fetch is null)
        {
            var http = new HttpClient { Timeout = TimeSpan.FromSeconds(15), MaxResponseContentBufferSize = 4 * 1024 * 1024 };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("ORBIT/1.0");
            fetch = url => http.GetStringAsync(url);
        }
        _fetch = fetch;
        try { _saved = JsonSerializer.Deserialize<Saved>(File.ReadAllText(_file)) ?? new Saved(); }
        catch (Exception e) when (e is IOException or JsonException or UnauthorizedAccessException) { }
    }

    /// <param name="refresh">Someone tapped Refresh.</param>
    public async Task<CricketBoard> Get(bool refresh = false)
    {
        await _turn.WaitAsync();
        try
        {
            if (_key.Read() is not { } key) return new CricketBoard(0, true, null, []);
            var now = _now().ToUnixTimeSeconds();
            var day = _now().UtcDateTime.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
            if (_saved.Day != day) (_saved.Day, _saved.Used) = (day, 0);

            // Without a tap: only so that the next match is known, and once when an India match has begun.
            var began = _saved.Matches.Any(m => m.India && m.State == "next" && m.Start > _saved.Updated && m.Start <= now);
            var wanted = refresh || now - _saved.Updated > 6 * 3600 || began;
            var gap = refresh ? 30 : 600;
            if (wanted && now - _saved.Tried >= gap)
            {
                if (_saved.Used >= DailyLimit) _saved.Problem = "Today's free score requests are used up.";
                else
                {
                    _saved.Tried = now;
                    _saved.Used++;
                    await Fetch(key, now);
                }
                Save();
            }
            return new CricketBoard(_saved.Updated, false, _saved.Problem, Order(_saved.Matches, now));
        }
        finally { _turn.Release(); }
    }

    private async Task Fetch(string key, long now)
    {
        try
        {
            var body = await _fetch(Url + Uri.EscapeDataString(key));
            // Kept to check the format when something looks wrong. The answer can echo the key, so that is removed.
            try { File.WriteAllText(_raw, body.Replace(key, "[key]")); }
            catch (IOException) { }
            using var doc = JsonDocument.Parse(body);
            var root = doc.RootElement;
            if (root.TryGetProperty("info", out var info) && info.TryGetProperty("hitsToday", out var hits) && hits.TryGetInt32(out var used))
                _saved.Used = Math.Max(_saved.Used, used);
            if (!root.TryGetProperty("data", out var data) || data.ValueKind != JsonValueKind.Array)
            {
                _saved.Problem = "CricketData said no. Check the key, or today's limit.";
                _log.Add("Cricket: request refused");
                return;
            }
            (_saved.Matches, _saved.Updated, _saved.Problem) = (Parse(data), now, null);
        }
        catch (Exception e)
        {
            // The address holds the key, so only the kind of error is logged.
            _saved.Problem = "Couldn't get the score.";
            _log.Add($"Cricket: could not refresh ({e.GetType().Name.Replace("Exception", "")})");
        }
    }

    public static List<CricketMatch> Parse(JsonElement data)
    {
        var matches = new List<CricketMatch>();
        foreach (var item in data.EnumerateArray())
        {
            if (item.ValueKind != JsonValueKind.Object) continue;
            string Text(string name) => item.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString()!.Trim() : "";
            // Team names arrive as "India [IND]".
            var team1 = Code().Replace(Text("t1"), "");
            var team2 = Code().Replace(Text("t2"), "");
            if (team1.Length == 0 || team2.Length == 0) continue;
            var state = Text("ms") switch { "live" => "live", "result" => "done", "fixture" => "next", _ => "" };
            if (state.Length == 0) continue;
            var start = DateTime.TryParse(Text("dateTimeGMT"), CultureInfo.InvariantCulture,
                DateTimeStyles.AssumeUniversal | DateTimeStyles.AdjustToUniversal, out var at) ? new DateTimeOffset(at).ToUnixTimeSeconds() : 0;
            matches.Add(new CricketMatch(team1, team2, Text("t1s"), Text("t2s"), Text("matchType").ToUpperInvariant(),
                state, Text("status"), start, team1 == "India" || team2 == "India"));
        }
        return matches;
    }

    /// <summary>India live, India next, other live, then the latest results.</summary>
    public static CricketMatch[] Order(IEnumerable<CricketMatch> all, long now)
    {
        var list = all.ToList();
        IEnumerable<CricketMatch> Next(bool india) =>
            list.Where(m => m.State == "next" && m.India == india && m.Start > now - 3600).OrderBy(m => m.Start);
        return list.Where(m => m.State == "live" && m.India)
            .Concat(Next(true).Take(4))
            .Concat(list.Where(m => m.State == "live" && !m.India).Take(6))
            .Concat(list.Where(m => m.State == "done").OrderByDescending(m => m.India).ThenByDescending(m => m.Start).Take(6))
            .ToArray();
    }

    private void Save()
    {
        try { File.WriteAllText(_file, JsonSerializer.Serialize(_saved)); }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { _log.Add("Cricket: could not save"); }
    }

    [GeneratedRegex(@"\s*\[[^\]]*\]\s*$")] private static partial Regex Code();
}
