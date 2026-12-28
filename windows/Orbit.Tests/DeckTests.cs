using System.Text.Json;
using Orbit.Core;
using Orbit.Core.Deck;

namespace Orbit.Tests;

public sealed class DeckTests : IDisposable
{
    private sealed class Fake : ILauncher, IPower, IAudio, IScreen, IApprover
    {
        public List<string> Did = [];
        public bool Locked { get; set; }
        public bool Answer;
        public (string, string)? Website;
        private int _volume = 40;
        private bool _muted;
        public void Open(Key key) => Did.Add("open " + key.Name);
        public void Lock() => Did.Add("lock");
        public void Shutdown() => Did.Add("shutdown");
        public void Restart() => Did.Add("restart");
        public void CloseAll() => Did.Add("close all");
        public (int, bool) Read() => (_volume, _muted);
        public void SetVolume(int percent) => _volume = percent;
        public void ToggleMute() => _muted = !_muted;
        public void PlayPause() => Did.Add("play");
        public void Screenshot() => Did.Add("screenshot");
        public Task<bool> Approve(string title, string details) { Did.Add("asked"); return Task.FromResult(Answer); }
        public Task<(string, string)?> PickWebsite() => Task.FromResult(Website);
        public void EditMacro(string keyId) => Did.Add("edit macro");
        public void ShowCountdown(string title, int seconds, CancellationToken cancel, Action cancelled) => Did.Add("countdown");
    }

    private readonly string _dir = Directory.CreateTempSubdirectory("orbit-deck-").FullName;
    private readonly Fake _pc = new();
    private readonly DeckStore _store;
    private DateTime _now = DateTime.UtcNow;
    private readonly DeckService _deck;
    private readonly Key _code = DeckService.NewKey("VS Code", "code", Kind.App, @"C:\secret\Code.exe", null, "code");
    private readonly Key _off = DeckService.NewKey("Shut down", "pc", Kind.Shutdown, null, null, "power");
    private readonly Key _macro;

    public DeckTests()
    {
        _store = new DeckStore(_dir);
        _macro = DeckService.NewKey("Start work", "code", Kind.Macro, null, null, "rocket")
            with { Steps = [new Step(_code.Id), new Step(Volume: 30), new Step(_off.Id)] };
        _store.Add([_code, _off, _macro]);
        var items = new[] { new Item("a1", "Notepad", Kind.App, @"C:\Windows\notepad.exe") };
        _deck = new DeckService(_store, _pc, _pc, _pc, _pc, _pc, () => items, new Log(), () => _now) { CountdownSeconds = 1, StepDelayMs = 0 };
    }

    public void Dispose() => Directory.Delete(_dir, true);

    [Fact]
    public void FindingOpenWindowsLeavesTheDesktopAndTaskbarAlone()
    {
        // Only looks: nothing is closed.
        var classes = OpenWindows.Find().Select(OpenWindows.ClassOf).ToList();
        Assert.DoesNotContain("Progman", classes);
        Assert.DoesNotContain("Shell_TrayWnd", classes);
        File.WriteAllLines(Path.Combine(Path.GetTempPath(), "orbit-windows.txt"), classes);
    }

    [Fact]
    public async Task CloseTabsNeedsASecondTapFromTheSamePhone()
    {
        var key = DeckService.NewKey("Close tabs", "web", Kind.CloseTabs, null, null, "tabs");
        _store.Add([key]);
        var phone = new object();
        var (reason, token) = await _deck.Press(key.Id, phone);
        Assert.Equal("confirm", reason);
        Assert.DoesNotContain("close all", _pc.Did);
        Assert.Equal("not_confirmed", _deck.Confirm(token, new object()));
        Assert.Null(_deck.Confirm(token, phone));
        Assert.Contains("close all", _pc.Did);
    }

    [Fact]
    public void ASetUpDeckGetsCloseTabsOnceAndKeepsItRemoved()
    {
        _store.Add([], setUp: false);
        var file = Path.Combine(_dir, "deck.json");
        File.WriteAllText(file, File.ReadAllText(file).Replace("\"SetUp\": false", "\"SetUp\": true"));
        var store = new DeckStore(_dir);
        var added = Assert.Single(store.Keys, k => k.Kind == Kind.CloseTabs);
        store.Remove(added.Id);
        Assert.DoesNotContain(new DeckStore(_dir).Keys, k => k.Kind == Kind.CloseTabs);
    }

    [Fact]
    public void ThePhoneNeverSeesPaths()
    {
        var sent = JsonSerializer.Serialize(_store.ForPhone()) + JsonSerializer.Serialize(_deck.Catalog());
        Assert.DoesNotContain("secret", sent);
        Assert.DoesNotContain("notepad.exe", sent);
    }

    [Fact]
    public async Task ShutdownNeedsItsOwnFreshOneTimeToken()
    {
        var me = new object();
        var (reason, token) = await _deck.Press(_off.Id, me);
        Assert.Equal("confirm", reason);
        Assert.Equal("not_confirmed", _deck.Confirm("guess", me));
        Assert.Equal("not_confirmed", _deck.Confirm(token, new object()));
        _now += DeckService.ConfirmLifetime + TimeSpan.FromSeconds(1);
        Assert.Equal("expired", _deck.Confirm(token, me));
        Assert.Equal("not_confirmed", _deck.Confirm(token, me));
        Assert.DoesNotContain("shutdown", _pc.Did);

        (_, token) = await _deck.Press(_off.Id, me);
        Assert.Null(_deck.Confirm(token, me));
        await Task.Delay(1600);
        Assert.Single(_pc.Did, "shutdown");
    }

    [Fact]
    public async Task CountdownCanBeCancelled()
    {
        var me = new object();
        var (_, token) = await _deck.Press(_off.Id, me);
        Assert.Null(_deck.Confirm(token, me));
        _deck.CancelPower();
        await Task.Delay(1600);
        Assert.DoesNotContain("shutdown", _pc.Did);
    }

    [Fact]
    public async Task LockedPcOpensNothingButStillControlsSound()
    {
        _pc.Locked = true;
        Assert.Equal("locked", (await _deck.Press(_code.Id, this)).Reason);
        Assert.Equal("locked", (await _deck.Press(_macro.Id, this)).Reason);
        Assert.Equal("locked", await _deck.RequestAdd("a1", "code"));
        Assert.Null(_deck.Control("volUp"));
        Assert.Null(_deck.Control("playPause"));
        Assert.Equal(45, _deck.Sound().Volume);
        Assert.DoesNotContain(_pc.Did, d => d.StartsWith("open"));
    }

    [Fact]
    public async Task AMacroNeverShutsDown()
    {
        var (reason, _) = await _deck.Press(_macro.Id, this);
        Assert.Contains("Shut down", reason);
        Assert.Contains("open VS Code", _pc.Did);
        Assert.Equal(30, _deck.Sound().Volume);
        Assert.DoesNotContain("shutdown", _pc.Did);
    }

    [Fact]
    public async Task AddingNeedsAllowOnThePc()
    {
        _deck.Catalog();
        Assert.Equal("denied", await _deck.RequestAdd("a1", "code"));
        Assert.Equal(3, _store.Keys.Length);
        _pc.Answer = true;
        Assert.Equal("unknown_item", await _deck.RequestAdd(@"C:\Windows\System32\cmd.exe", "code"));
        Assert.Null(await _deck.RequestAdd("a1", "code"));
        Assert.Equal(4, _store.Keys.Length);
    }

    [Fact]
    public async Task OnlyWebAddressesBecomeWebsiteKeys()
    {
        _pc.Answer = true;
        _pc.Website = ("Bad", "file:///C:/Windows/System32/cmd.exe");
        Assert.Equal("denied", await _deck.RequestWebsite("web"));
        _pc.Website = ("Good", "https://example.com/");
        Assert.Null(await _deck.RequestWebsite("web"));
    }

    [Fact]
    public void OnlySmallPngsBecomeLogos()
    {
        var art = new ArtStore(_dir);
        var deck = new DeckService(_store, _pc, _pc, _pc, _pc, _pc, () => [], new Log()) { Art = art };
        var png = Convert.FromBase64String("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");
        Assert.Equal("bad_picture", deck.SetArt(_code.Id, "not base64!"));
        Assert.Equal("bad_picture", deck.SetArt(_code.Id, Convert.ToBase64String("MZ this is not a picture at all"u8)));
        Assert.Null(deck.SetArt(_code.Id, Convert.ToBase64String(png)));
        Assert.Equal(png, art.Read(_store.Find(_code.Id)!.Art));
        Assert.Null(art.Read(@"..\..\deck"));
        Assert.Null(deck.SetArt(_code.Id, null));
        Assert.Null(_store.Find(_code.Id)!.Art);
    }

    [Fact]
    public async Task ShortcutStepsNeedAllowAndCanOpenTheMostPlayedGame()
    {
        var one = DeckService.NewKey("One", "games", Kind.Game, "steam://rungameid/1", null, "pad");
        var two = DeckService.NewKey("Two", "games", Kind.Game, "steam://rungameid/2", null, "pad");
        _store.Add([one, two]);
        await _deck.Press(two.Id, this);
        List<Step> steps = [new(Top: "games")];

        Assert.Equal("denied", await _deck.RequestSteps(_macro.Id, steps));
        _pc.Answer = true;
        Assert.Equal("not_changed", await _deck.RequestSteps(_macro.Id, [new Step(_off.Id)]));
        Assert.Equal("not_changed", await _deck.RequestSteps(_macro.Id, [new Step(_macro.Id)]));
        Assert.Null(await _deck.RequestSteps(_macro.Id, steps));

        _pc.Did.Clear();
        await _deck.Press(_macro.Id, this);
        Assert.Equal(["open Two"], _pc.Did);
    }

    [Fact]
    public void EditRemoveUndoAndBackup()
    {
        Assert.Null(_deck.Edit("rename", _code.Id, "  Editor  ", null, null));
        Assert.Null(_deck.Edit("recolor", _code.Id, null, "a", null));
        Assert.Equal("not_changed", _deck.Edit("recolor", _code.Id, null, "zz", null));
        Assert.Null(_deck.Edit("move", _code.Id, null, null, 5));
        Assert.Equal([_macro.Id, _code.Id], _store.Keys.Where(k => k.Page == "code").Select(k => k.Id));
        Assert.Null(_deck.Edit("remove", _code.Id, null, null, null));
        Assert.Equal(2, _store.Keys.Length);
        Assert.Null(_deck.Edit("undo", null, null, null, null));
        Assert.Equal("Editor", _store.Find(_code.Id)!.Name);

        File.WriteAllText(Path.Combine(_dir, "deck.json"), "broken");
        Assert.True(new DeckStore(_dir).Keys.Length >= 2);
    }
}
