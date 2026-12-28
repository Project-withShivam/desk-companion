using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using Microsoft.Win32;

namespace Orbit.Core.Deck;

/// <summary>Looks on this PC for things that can become keys.</summary>
public static partial class Finder
{
    private static string Folder(Environment.SpecialFolder folder) => Environment.GetFolderPath(folder);

    public static Item Make(string name, Kind kind, string target, string? args = null, string icon = "app") =>
        new(Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(kind + target + args)))[..12], name, kind, target, args, icon);

    public static Item[] All() => [.. Apps(), .. Games(), .. Folders()];

    [GeneratedRegex("uninstall|readme|release notes|documentation|help|website|manual|license", RegexOptions.IgnoreCase)]
    private static partial Regex Noise();

    public static Item[] Apps()
    {
        var found = new Dictionary<string, Item>(StringComparer.OrdinalIgnoreCase);
        var options = new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true };
        foreach (var root in new[] { Folder(Environment.SpecialFolder.CommonPrograms), Folder(Environment.SpecialFolder.Programs) })
        {
            if (!Directory.Exists(root)) continue;
            foreach (var link in Directory.EnumerateFiles(root, "*.lnk", options))
            {
                var name = Path.GetFileNameWithoutExtension(link);
                if (!Noise().IsMatch(name)) found.TryAdd(name, Make(name, Kind.App, link));
            }
        }
        foreach (var (name, id) in StoreApps())
            if (!Noise().IsMatch(name)) found.TryAdd(name, Make(name, Kind.App, @"shell:AppsFolder\" + id));
        return [.. found.Values.OrderBy(i => i.Name, StringComparer.OrdinalIgnoreCase)];
    }

    /// <summary>Packaged apps (such as Xbox) have no shortcut file; the Windows shell lists them.</summary>
    private static List<(string Name, string Id)> StoreApps()
    {
        var found = new List<(string, string)>();
        var thread = new Thread(() =>
        {
            try
            {
                dynamic shell = Activator.CreateInstance(Type.GetTypeFromProgID("Shell.Application")!)!;
                foreach (dynamic item in shell.NameSpace("shell:AppsFolder").Items())
                {
                    string name = item.Name, id = item.Path;
                    if (id.Contains('!') && !id.Contains("://")) found.Add((name, id));
                }
            }
            catch (Exception e) when (e is System.Runtime.InteropServices.COMException or Microsoft.CSharp.RuntimeBinder.RuntimeBinderException) { }
        });
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
        thread.Join(TimeSpan.FromSeconds(20));
        return found;
    }

    [GeneratedRegex("\"(path|appid|name)\"\\s+\"((?:[^\"\\\\]|\\\\.)*)\"", RegexOptions.IgnoreCase)]
    private static partial Regex VdfPair();

    public static Item[] Games()
    {
        var steam = Path.GetDirectoryName(Actions.SteamPath());
        if (steam is null) return [];
        var libraries = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { steam };
        var list = Path.Combine(steam, @"steamapps\libraryfolders.vdf");
        if (File.Exists(list))
            foreach (Match m in VdfPair().Matches(File.ReadAllText(list)))
                if (m.Groups[1].Value.Equals("path", StringComparison.OrdinalIgnoreCase)) libraries.Add(m.Groups[2].Value.Replace(@"\\", @"\"));

        var games = new List<Item>();
        foreach (var apps in libraries.Select(l => Path.Combine(l, "steamapps")).Where(Directory.Exists))
            foreach (var manifest in Directory.EnumerateFiles(apps, "appmanifest_*.acf"))
            {
                string? id = null, name = null;
                foreach (Match m in VdfPair().Matches(File.ReadAllText(manifest)))
                {
                    if (m.Groups[1].Value.Equals("appid", StringComparison.OrdinalIgnoreCase)) id ??= m.Groups[2].Value;
                    if (m.Groups[1].Value.Equals("name", StringComparison.OrdinalIgnoreCase)) name ??= m.Groups[2].Value;
                }
                if (id is null || name is null || !id.All(char.IsAsciiDigit)) continue;
                if (name.StartsWith("Steamworks", StringComparison.Ordinal) || name.StartsWith("Proton", StringComparison.Ordinal)
                    || name.StartsWith("Steam Linux", StringComparison.Ordinal)) continue;
                games.Add(Make(name, Kind.Game, "steam://rungameid/" + id, icon: "pad"));
            }
        return [.. games.DistinctBy(g => g.Target).OrderBy(g => g.Name, StringComparer.OrdinalIgnoreCase)];
    }

    public static string Downloads() => Path.Combine(Folder(Environment.SpecialFolder.UserProfile), "Downloads");

    public static Item[] Folders()
    {
        var user = Folder(Environment.SpecialFolder.UserProfile);
        var documents = Folder(Environment.SpecialFolder.MyDocuments);
        var known = new[]
        {
            Folder(Environment.SpecialFolder.DesktopDirectory), documents, Downloads(), Folder(Environment.SpecialFolder.MyPictures),
            Folder(Environment.SpecialFolder.MyMusic), Folder(Environment.SpecialFolder.MyVideos),
        };
        var projects = new[] { Path.Combine(user, @"source\repos"), Path.Combine(user, "Projects"), Path.Combine(documents, "GitHub"), Downloads() }
            .Where(Directory.Exists)
            .SelectMany(root => Directory.EnumerateDirectories(root, "*", new EnumerationOptions { IgnoreInaccessible = true }))
            .Where(dir => Directory.Exists(Path.Combine(dir, ".git")) || File.Exists(Path.Combine(dir, "CLAUDE.md")));
        return [.. known.Concat(projects).Where(Directory.Exists).Distinct(StringComparer.OrdinalIgnoreCase)
            .Select(dir => Make(Path.GetFileName(dir), Kind.Folder, dir, icon: "folder"))];
    }

    private static string? Python()
    {
        foreach (var hive in new[] { Registry.CurrentUser, Registry.LocalMachine })
        {
            using var core = hive.OpenSubKey(@"Software\Python\PythonCore");
            foreach (var version in core?.GetSubKeyNames().Reverse() ?? [])
            {
                using var path = core!.OpenSubKey(version + @"\InstallPath");
                if (path?.GetValue("ExecutablePath") is string exe && File.Exists(exe)) return exe;
            }
        }
        return null;
    }

    private static string? OnPath(params string[] names) => (Environment.GetEnvironmentVariable("PATH") ?? "")
        .Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries)
        .SelectMany(dir => names.Select(n => Path.Combine(dir.Trim('"'), n)))
        .FirstOrDefault(File.Exists);

    /// <summary>A starter key and whether it is ticked when first shown.</summary>
    public sealed record Suggestion(Key Key, bool Ticked);

    /// <summary>The keys from the design, limited to what is really installed. The user approves them on the PC.</summary>
    public static Suggestion[] Starter(Item[] apps, Item[] games)
    {
        var keys = new List<Suggestion>();
        Key? Add(string page, string name, string color, string icon, Kind kind, string? target, string? args = null, bool ticked = true)
        {
            if (kind is Kind.App or Kind.Command or Kind.Game && target is null) return null;
            var key = new Key { Id = DeckStore.NewId(), Page = page, Name = name, Color = color, Icon = icon, Kind = kind, Target = target, Args = args };
            keys.Add(new Suggestion(key, ticked));
            return key;
        }
        string? App(params string[] names) => names.Select(n => apps.FirstOrDefault(a => a.Name.Equals(n, StringComparison.OrdinalIgnoreCase))?.Target)
            .FirstOrDefault(t => t is not null);
        string? Game(string part) => games.FirstOrDefault(g => g.Name.Contains(part, StringComparison.OrdinalIgnoreCase))?.Target;

        var code = Add("code", "VS Code", "c", "code", Kind.App, Actions.VsCodePath());
        Add("code", "Claude", "v", "claude", Kind.App, App("Claude"));
        var claudeCode = OnPath("claude.exe", "claude.cmd") is { } claude
            ? Add("code", "Claude Code", "v", "claude", Kind.Command, $"\"{claude}\"", Folder(Environment.SpecialFolder.UserProfile))
            : null;
        Add("code", "Terminal", "a", "terminal", Kind.App, App("Terminal", "Windows Terminal", "Windows PowerShell"));
        Add("code", "Python", "m", "python", Kind.App, Python());
        Add("code", "GitHub", "p", "branch", Kind.App, App("GitHub Desktop"));

        Add("web", "Chrome", "a", "globe", Kind.App, Actions.ChromePath());
        Key? chatGpt = null;
        foreach (var (name, color, icon, url) in new[]
        {
            ("Gmail", "p", "mail", "https://mail.google.com/"), ("YouTube", "p", "video", "https://www.youtube.com/"),
            ("ChatGPT", "m", "chat", "https://chatgpt.com/"), ("Claude", "v", "chat", "https://claude.ai/"),
            ("Drive", "c", "folder", "https://drive.google.com/"),
            ("Netflix", "p", "video", "https://www.netflix.com/"), ("Hotstar", "c", "video", "https://www.hotstar.com/"),
        })
        {
            var site = Add("web", name, color, icon, Kind.Url, url);
            if (name == "ChatGPT") chatGpt = site;
        }

        var discord = Add("games", "Discord", "p", "headset", Kind.App, App("Discord"));
        Add("games", "Valorant", "a", "pad", Kind.App, App("VALORANT"));
        Add("games", "FC 26", "m", "pad", Kind.Game, Game("FC\u2122 26") ?? Game("FC 26"));
        Add("games", "Cricket 19", "c", "pad", Kind.Game, Game("Cricket 19"));
        Add("games", "Epic", "v", "pad", Kind.App, App("Epic Games Launcher"));
        Add("games", "Steam", "c", "pad", Kind.App, Actions.SteamPath(), ticked: false);
        Add("games", "Xbox", "m", "pad", Kind.App, App("Xbox"), ticked: false);

        Add("pc", "Screenshot", "m", "shot", Kind.Screenshot, null);
        Add("pc", "Downloads", "c", "download", Kind.Folder, Downloads());
        Add("pc", "Explorer", "a", "folder", Kind.Folder, Folder(Environment.SpecialFolder.UserProfile));
        Add("pc", "Close all", "p", "tabs", Kind.CloseTabs, null);
        Add("pc", "Lock", "v", "lock", Kind.Lock, null);
        Add("pc", "Restart", "p", "restart", Kind.Restart, null);
        Add("pc", "Shut down", "p", "power", Kind.Shutdown, null);

        void Macro(string page, string name, IEnumerable<Key?> steps, int? volume = null, string? top = null)
        {
            var list = steps.OfType<Key>().Select(k => new Step(k.Id)).ToList();
            if (list.Count == 0) return;
            if (top is not null) list.Add(new Step(Top: top));
            if (volume is not null) list.Add(new Step(Volume: volume));
            keys.Add(new Suggestion(new Key { Id = DeckStore.NewId(), Page = page, Name = name, Color = "v", Icon = "rocket", Kind = Kind.Macro, Steps = list }, true));
        }
        Macro("code", "Start work", [code, claudeCode, chatGpt]);
        Macro("games", "Gaming setup", [discord], 40, "games");
        return [.. keys];
    }

    public sealed record Bookmark(string Name, string Url) { public override string ToString() => $"{Name}  —  {Url}"; }

    /// <summary>Read only while the website picker is open. Never logged, saved or sent anywhere.</summary>
    public static Bookmark[] Bookmarks(string? userData = null)
    {
        userData ??= Path.Combine(Folder(Environment.SpecialFolder.LocalApplicationData), @"Google\Chrome\User Data");
        var found = new List<Bookmark>();
        if (!Directory.Exists(userData)) return [];
        foreach (var file in Directory.EnumerateDirectories(userData).Select(d => Path.Combine(d, "Bookmarks")).Where(File.Exists))
        {
            try
            {
                using var json = JsonDocument.Parse(File.ReadAllBytes(file));
                void Walk(JsonElement node)
                {
                    if (node.ValueKind != JsonValueKind.Object) return;
                    if (node.TryGetProperty("url", out var url) && node.TryGetProperty("name", out var name) && DeckService.IsWebAddress(url.GetString() ?? ""))
                        found.Add(new Bookmark(name.GetString() ?? "", url.GetString()!));
                    if (node.TryGetProperty("children", out var children))
                        foreach (var child in children.EnumerateArray()) Walk(child);
                }
                foreach (var root in json.RootElement.GetProperty("roots").EnumerateObject()) Walk(root.Value);
            }
            catch (Exception e) when (e is JsonException or IOException or KeyNotFoundException or UnauthorizedAccessException) { }
        }
        return [.. found.DistinctBy(b => b.Url).OrderBy(b => b.Name, StringComparer.CurrentCultureIgnoreCase)];
    }
}
