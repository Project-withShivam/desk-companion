using Orbit.Core.Deck;
using Xunit.Abstractions;

namespace Orbit.Tests;

public sealed class FinderTests(ITestOutputHelper output)
{
    [Fact]
    public void BookmarksKeepOnlyWebAddresses()
    {
        var dir = Directory.CreateTempSubdirectory("orbit-marks-").FullName;
        Directory.CreateDirectory(Path.Combine(dir, "Default"));
        File.WriteAllText(Path.Combine(dir, "Default", "Bookmarks"), """
            {"roots":{"bar":{"children":[
              {"name":"Site","url":"https://example.com/"},
              {"name":"Script","url":"javascript:alert(1)"},
              {"name":"Sub","children":[{"name":"Two","url":"http://two.example/"}]}]}}}
            """);
        Assert.Equal(["Site", "Two"], Finder.Bookmarks(dir).Select(b => b.Name));
        Directory.Delete(dir, true);
    }

    /// <summary>Reads this PC without changing it. Prints counts and starter names only.</summary>
    [Fact]
    public void FindsThingsOnThisPc()
    {
        var apps = Finder.Apps();
        output.WriteLine($"apps {apps.Length}, games {Finder.Games().Length}, folders {Finder.Folders().Length}");
        var starter = Finder.Starter(apps, Finder.Games());
        foreach (var page in Pages.All)
            output.WriteLine($"{page}: {string.Join(", ", starter.Where(k => k.Key.Page == page).Select(k => k.Key.Name + (k.Ticked ? "" : " [unticked]")))}");
        Assert.NotEmpty(apps);
        var (volume, muted) = new WindowsAudio().Read();
        output.WriteLine($"volume {volume}, muted {muted}, locked {Session.Locked()}");
    }
}
