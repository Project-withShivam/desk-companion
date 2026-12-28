using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Xml.Linq;

namespace Orbit.Core.Discover;

/// <summary>Turns what each source sends into stories. No network here, so it can be tested.</summary>
public static partial class Feeds
{
    // Only sources whose terms allow this use. Company blogs were checked and left out: see protocol/DISCOVER.md.
    public const string India = "https://news.google.com/rss/headlines/section/topic/NATION?hl=en-IN&gl=IN&ceid=IN:en";
    public static readonly string Ai = "https://news.google.com/rss/search?hl=en-IN&gl=IN&ceid=IN:en&q=" + Uri.EscapeDataString(
        "intitle:AI (intitle:launches OR intitle:unveils OR intitle:releases OR intitle:introduces) (model OR tool OR assistant OR app) when:3d");
    public const string Papers = "https://export.arxiv.org/api/query?search_query=cat:cs.AI&sortBy=submittedDate&sortOrder=descending&max_results=4";
    public const string Games = "https://www.gamerpower.com/api/giveaways?platform=pc&type=game";

    public static string Id(string link) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(link)))[..12];

    public static bool Safe(string? link) => Uri.TryCreate(link, UriKind.Absolute, out var uri) && uri.Scheme == Uri.UriSchemeHttps;

    private static Story? Make(string title, string source, long time, string link, string? ends = null)
    {
        title = Spaces().Replace(title, " ").Trim();
        if (title.Length == 0 || !Safe(link)) return null;
        return new Story(Id(link), title.Length > 300 ? title[..299] + "…" : title, source, time, link, ends);
    }

    private static long Seconds(string? text) =>
        DateTimeOffset.TryParse(text, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var when) ? when.ToUnixTimeSeconds() : 0;

    /// <summary>Google News RSS. Each title ends with " - Publisher", which is shown as the source instead.</summary>
    public static List<Story> GoogleNews(string xml) =>
        XDocument.Parse(xml).Descendants("item").Select(item =>
        {
            var title = (string?)item.Element("title") ?? "";
            var source = ((string?)item.Element("source"))?.Trim();
            if (!string.IsNullOrEmpty(source) && title.EndsWith(" - " + source)) title = title[..^(source.Length + 3)];
            return Make(title, string.IsNullOrEmpty(source) ? "Google News" : source,
                Seconds((string?)item.Element("pubDate")), (string?)item.Element("link") ?? "");
        }).OfType<Story>().ToList();

    public static List<Story> Arxiv(string xml)
    {
        XNamespace atom = "http://www.w3.org/2005/Atom";
        return XDocument.Parse(xml).Descendants(atom + "entry").Select(entry => Make(
            (string?)entry.Element(atom + "title") ?? "", "arXiv paper", Seconds((string?)entry.Element(atom + "published")),
            ((string?)entry.Element(atom + "id") ?? "").Replace("http://", "https://"))).OfType<Story>().ToList();
    }

    public static List<Story> GamerPower(string json, DateTime today)
    {
        using var doc = JsonDocument.Parse(json);
        if (doc.RootElement.ValueKind != JsonValueKind.Array) return [];
        var list = new List<Story>();
        foreach (var game in doc.RootElement.EnumerateArray())
        {
            string Text(string name) => game.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString()! : "";
            var title = Text("title");
            var store = Store().Match(title) is { Success: true } found ? found.Groups[1].Value : "PC";
            title = Store().Replace(title, "").Replace(" Giveaway", "", StringComparison.OrdinalIgnoreCase);
            string? ends = null;
            if (DateTime.TryParse(Text("end_date"), CultureInfo.InvariantCulture, DateTimeStyles.None, out var end))
            {
                if (end.Date < today.Date) continue;
                ends = end.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
            }
            if (Make(title, store, Seconds(Text("published_date")), Text("gamerpower_url"), ends) is { } story) list.Add(story);
        }
        return list;
    }

    /// <summary>Keeps the first of any stories that tell the same thing.</summary>
    public static List<Story> Merge(IEnumerable<Story> stories)
    {
        var kept = new List<(Story Story, HashSet<string> Words)>();
        foreach (var story in stories)
        {
            var words = Word().Matches(story.Title.ToLowerInvariant()).Select(m => m.Value)
                .Where(w => w.Length > 2 && !Common.Contains(w)).ToHashSet();
            var same = kept.Any(k =>
            {
                var shared = k.Words.Count(words.Contains);
                var smaller = Math.Min(k.Words.Count, words.Count);
                return k.Story.Link == story.Link || (smaller > 0 && shared == smaller && smaller >= 3)
                    || (shared >= 4 && shared >= smaller * 0.6);
            });
            if (!same) kept.Add((story, words));
        }
        return kept.Select(k => k.Story).ToList();
    }

    private static readonly HashSet<string> Common =
        ["the", "and", "for", "with", "from", "its", "new", "after", "over", "says", "launches", "launch", "unveils", "releases", "introduces", "model", "tool"];

    [GeneratedRegex(@"\s+")] private static partial Regex Spaces();
    [GeneratedRegex(@"\s*\(([^)]*)\)")] private static partial Regex Store();
    [GeneratedRegex(@"[\p{L}\p{N}]+")] private static partial Regex Word();
}
