using System.Net;
using Orbit.Core;
using Orbit.Core.Claude;
using Orbit.Core.Deck;
using Orbit.Core.Discover;

namespace Orbit.Tray;

internal sealed class TrayApp : ApplicationContext
{
    private readonly NotifyIcon _icon;
    private readonly MainForm _form;
    private readonly Server _server;
    private readonly HookServer? _hooks;

    public TrayApp(Options options)
    {
        Directory.CreateDirectory(options.DataDir);
        var log = new Log(Path.Combine(options.DataDir, "orbit.log"));
        var store = new Store(options.DataDir);
        var codes = new PairingCodes();
        var actions = new Actions();
        actions.AddApps();

        var deck = new DeckStore(options.DataDir);
        var approver = new TrayApprover(deck);
        ILauncher launcher = new WindowsLauncher();
        IAudio audio = new WindowsAudio();
        IScreen screen = new TrayScreen();
#if DEBUG
        IPower power = new TestPower(log); // debug builds never lock, shut down or restart the PC
        if (options.Fake) (launcher, audio, screen) = (new TestLauncher(log), new TestAudio(log), new TestScreen(log));
#else
        IPower power = new WindowsPower();
#endif
        var service = new DeckService(deck, launcher, power, audio, screen, approver, Finder.All, log) { Art = new ArtStore(options.DataDir), FindArt = Logos.Find };
        deck.Changed += () => Task.Run(service.FillArt);
        _ = Task.Run(service.FillArt);

        var cricketKey = new CricketKey(options.DataDir);
        _server = new Server(store, codes, actions, log, options.Loopback ? IPAddress.Loopback : IPAddress.Any,
            options.Port, options.Port + 1, service,
            new DiscoverService(options.DataDir, launcher, screen, log)
            {
                Cricket = new CricketService(options.DataDir, cricketKey, log),
            },
            new MediaStatus().Playing, new PcReader().Read);
        var monitor = new Core.Claude.Monitor(options.DataDir, log, launcher, screen);
        _server.Watch(monitor);
        HookSetup? setup = null;
        try
        {
            var key = HookServer.Key(options.DataDir);
            _hooks = new HookServer(monitor, key, options.Port + 2);
            setup = new HookSetup(options.ClaudeSettings, Environment.ProcessPath!, options.Port, options.DataDir);
        }
        catch (Exception e) when (e is System.Net.Sockets.SocketException or IOException or System.Security.Cryptography.CryptographicException)
        {
            log.Add($"Claude Code monitor is off: {e.GetType().Name}");
        }
        _form = new MainForm(store, codes, _server, log, options, deck, approver, cricketKey);
        _form.AddClaude(monitor, setup);
        _ = _form.Handle; // lets background threads post to the window before it is shown
        approver.Ui = _form;

        _icon = new NotifyIcon { Text = "Puffy", Icon = Art.Icon, Visible = true };
        var menu = new ContextMenuStrip();
        menu.Items.Add("Open Puffy", null, (_, _) => Open());
        menu.Items.Add("Quit", null, (_, _) => Quit());
        _icon.ContextMenuStrip = menu;
        _icon.DoubleClick += (_, _) => Open();

        actions.Add("test", () =>
        {
            _form.BeginInvoke(() => _icon.ShowBalloonTip(2000, "Puffy", "Test button pressed on your phone.", ToolTipIcon.Info));
            return null;
        });

        log.Add(options.Loopback ? "Started (this PC only)" : "Started");
        if (options.PairingFile is not null) File.WriteAllText(options.PairingFile, _form.NewPairingText());
        if (!options.Hidden)
        {
            Open();
            if (!deck.SetUp) _form.BeginInvoke(approver.ShowStarter);
        }
    }

    private void Open()
    {
        _form.Show();
        _form.WindowState = FormWindowState.Normal;
        _form.Activate();
    }

    private void Quit()
    {
        _icon.Visible = false;
        _icon.Dispose();
        _hooks?.Dispose();
        _ = _server.DisposeAsync();
        ExitThread();
    }
}
