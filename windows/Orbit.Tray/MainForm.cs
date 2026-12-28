using System.Net;
using Microsoft.Win32;
using Orbit.Core;
using Orbit.Core.Claude;
using Orbit.Core.Deck;
using Orbit.Core.Discover;
using QRCoder;

namespace Orbit.Tray;

internal sealed class MainForm : Form
{
    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";

    private readonly Store _store;
    private readonly PairingCodes _codes;
    private readonly Server _server;
    private readonly Log _log;
    private readonly Options _options;
    private readonly PictureBox _qr = new() { Size = new Size(320, 320), SizeMode = PictureBoxSizeMode.Zoom, BackColor = Color.White };
    private readonly Label _hint = new() { AutoSize = true, Text = "Press \"Pair a phone\" to show a QR code." };
    private readonly ListBox _devices = new() { Width = 320, Height = 80 };
    private readonly TextBox _logBox = new() { Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Vertical, Width = 320, Height = 140 };
    private readonly System.Windows.Forms.Timer _expiry = new() { Interval = (int)PairingCodes.Lifetime.TotalMilliseconds };

    public MainForm(Store store, PairingCodes codes, Server server, Log log, Options options, DeckStore deck, TrayApprover approver, CricketKey cricket)
    {
        (_store, _codes, _server, _log, _options) = (store, codes, server, log, options);
        Text = "Puffy";
        Icon = Art.Icon;
        AutoScaleMode = AutoScaleMode.Dpi;
        AutoSize = true;
        AutoSizeMode = AutoSizeMode.GrowAndShrink;
        MaximizeBox = false;
        FormBorderStyle = FormBorderStyle.FixedSingle;

        var pair = new Button { Text = "Pair a phone", AutoSize = true };
        pair.Click += (_, _) => NewPairingText();
        var remove = new Button { Text = "Remove selected phone", AutoSize = true };
        remove.Click += (_, _) => { if (_devices.SelectedItem is Row row) _server.Remove(row.Id); };
        var autoStart = new CheckBox { Text = "Start Puffy when I sign in to Windows", AutoSize = true, Checked = StartsWithWindows() };
        autoStart.CheckedChanged += (_, _) => SetStartWithWindows(autoStart.Checked);

        var keys = new Button { Text = "Deck keys…", AutoSize = true };
        var menu = new ContextMenuStrip();
        menu.Items.Add("Set up starter keys", null, (_, _) => approver.ShowStarter());
        menu.Items.Add("Add a website", null, async (_, _) =>
        {
            if (await approver.PickWebsite() is var (name, url)) deck.Add([DeckService.NewKey(name, "web", Kind.Url, url, null, "globe")]);
        });
        menu.Items.Add("Add a folder", null, (_, _) => approver.AddFolder());
        menu.Items.Add("Add a command", null, (_, _) => approver.AddCommand());
        menu.Items.Add("Edit macros", null, (_, _) => approver.EditMacro(null));
        menu.Items.Add("Restore previous key list", null, (_, _) =>
        {
            if (!deck.RestoreBackup()) MessageBox.Show(this, "There is no earlier version yet.", "Puffy");
        });
        keys.Click += (_, _) => menu.Show(keys, new Point(0, keys.Height));

        var scores = new Button { Text = "Cricket key…", AutoSize = true };
        scores.Click += (_, _) => AskCricketKey(cricket);

        var panel = new FlowLayoutPanel
        {
            FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoSize = true,
            AutoSizeMode = AutoSizeMode.GrowAndShrink, Padding = new Padding(12),
        };
        panel.Controls.AddRange([pair, keys, scores, _qr, _hint, new Label { Text = "Paired phones", AutoSize = true }, _devices, remove,
            autoStart, new Label { Text = "Log", AutoSize = true }, _logBox]);
        Controls.Add(panel);

        _expiry.Tick += (_, _) => ClearQr("The code expired. Press \"Pair a phone\" again.");
        _panel = panel;
        _server.Changed += () => Post(() => { Refill(); if (_qr.Image is not null) ClearQr("Phone paired."); });
        _log.Changed += () => Post(ShowLog);
        Refill();
        ShowLog();
    }

    private readonly FlowLayoutPanel _panel;

    /// <summary>The Claude Code buttons. Nothing touches Claude's settings until "Install hooks" is pressed.</summary>
    public void AddClaude(Core.Claude.Monitor monitor, HookSetup? setup)
    {
        var install = new Button { Text = "Install hooks", AutoSize = true };
        var remove = new Button { Text = "Remove hooks", AutoSize = true };
        var folders = new Button { Text = "Claude folders…", AutoSize = true };
        var pin = new Button { Text = "Approval PIN…", AutoSize = true };
        void Show()
        {
            var installed = setup?.Installed == true;
            (install.Enabled, remove.Enabled) = (setup is not null && !installed, installed);
        }
        void Change(Action change, string done)
        {
            try
            {
                change();
                _log.Add(done);
                MessageBox.Show(this, $"{done}.\n\n{setup!.Path}\n\nThe earlier file is saved beside it, ending .orbit-backup.", "Puffy");
            }
            catch (Exception e) when (e is IOException or System.Text.Json.JsonException or UnauthorizedAccessException or InvalidOperationException)
            {
                MessageBox.Show(this, $"Nothing was changed: {e.Message}", "Puffy", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            }
            Show();
        }
        install.Click += (_, _) =>
        {
            if (MessageBox.Show(this, $"Add Puffy's hooks to this file?\n\n{setup!.Path}\n\nThey tell Puffy what Claude Code is doing, and let your phone answer it. Your other settings stay as they are.",
                "Install hooks", MessageBoxButtons.YesNo, MessageBoxIcon.Question, MessageBoxDefaultButton.Button2) == DialogResult.Yes)
                Change(setup.Install, "Claude Code hooks installed");
        };
        remove.Click += (_, _) => Change(setup!.Remove, "Claude Code hooks removed");
        folders.Click += (_, _) => AskFolders(monitor);
        pin.Click += (_, _) => AskPin(monitor.Pin);
        Show();
        var row = new FlowLayoutPanel { AutoSize = true, Margin = new Padding(0), MaximumSize = new Size(330, 0) };
        row.Controls.AddRange([install, remove, folders, pin]);
        _panel.Controls.Add(row);
        _panel.Controls.SetChildIndex(row, 3);
    }

    private void AskFolders(Core.Claude.Monitor monitor)
    {
        using var window = Dialog("Folders the phone can start Claude Code in");
        var list = new ListBox { Width = 420, Height = 140 };
        list.Items.AddRange(monitor.Folders().Select(f => (object)f.Path).ToArray());
        var add = new Button { Text = "Add folder…", AutoSize = true };
        add.Click += (_, _) =>
        {
            using var picker = new FolderBrowserDialog();
            if (picker.ShowDialog(window) == DialogResult.OK) list.Items.Add(picker.SelectedPath);
        };
        var drop = new Button { Text = "Remove selected", AutoSize = true };
        drop.Click += (_, _) => { if (list.SelectedIndex >= 0) list.Items.RemoveAt(list.SelectedIndex); };
        var save = new Button { Text = "Save", AutoSize = true, DialogResult = DialogResult.OK };
        Fill(window, list, Buttons(add, drop, save));
        if (window.ShowDialog(this) == DialogResult.OK) monitor.SetFolders(list.Items.Cast<string>());
    }

    private void AskPin(Pin pin)
    {
        using var window = Dialog("Approval PIN");
        var box = new TextBox { Width = 320, UseSystemPasswordChar = true, MaxLength = 12, PlaceholderText = pin.Set ? "A PIN is set. Type a new one to replace it." : "4 to 12 digits (optional)" };
        var save = new Button { Text = "Save", AutoSize = true, DialogResult = DialogResult.OK };
        var off = new Button { Text = "Turn PIN off", AutoSize = true, DialogResult = DialogResult.Abort, Enabled = pin.Set };
        Fill(window, box, Buttons(save, off));
        window.AcceptButton = save;
        var answer = window.ShowDialog(this);
        if (answer == DialogResult.Abort) { pin.Save(""); _log.Add("Approval PIN turned off"); }
        else if (answer == DialogResult.OK && box.Text.Length >= 4 && box.Text.All(char.IsAsciiDigit)) { pin.Save(box.Text); _log.Add("Approval PIN set"); }
        else if (answer == DialogResult.OK) MessageBox.Show(this, "Use 4 to 12 digits. Nothing was changed.", "Puffy");
    }

    private static Form Dialog(string title) => new()
    {
        Text = title, AutoScaleMode = AutoScaleMode.Dpi, AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink,
        FormBorderStyle = FormBorderStyle.FixedDialog, MaximizeBox = false, MinimizeBox = false, StartPosition = FormStartPosition.CenterParent,
    };

    private static FlowLayoutPanel Buttons(params Control[] buttons)
    {
        var row = new FlowLayoutPanel { AutoSize = true };
        row.Controls.AddRange(buttons);
        return row;
    }

    private static void Fill(Form window, params Control[] controls)
    {
        var panel = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, AutoSize = true, Padding = new Padding(12), WrapContents = false };
        panel.Controls.AddRange(controls);
        window.Controls.Add(panel);
    }

    /// <summary>The key is typed here, on the PC, and nowhere else. It is never shown again or logged.</summary>
    private void AskCricketKey(CricketKey cricket)
    {
        using var window = new Form
        {
            Text = "CricketData key", AutoScaleMode = AutoScaleMode.Dpi, AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink,
            FormBorderStyle = FormBorderStyle.FixedDialog, MaximizeBox = false, MinimizeBox = false, StartPosition = FormStartPosition.CenterParent,
        };
        var box = new TextBox { Width = 320, UseSystemPasswordChar = true, PlaceholderText = cricket.Has ? "A key is saved. Paste a new one to replace it." : "Paste your key from cricketdata.org" };
        var save = new Button { Text = "Save", AutoSize = true, DialogResult = DialogResult.OK };
        var remove = new Button { Text = "Remove key", AutoSize = true, DialogResult = DialogResult.Abort, Enabled = cricket.Has };
        var buttons = new FlowLayoutPanel { AutoSize = true };
        buttons.Controls.AddRange([save, remove]);
        var panel = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, AutoSize = true, Padding = new Padding(12), WrapContents = false };
        panel.Controls.AddRange([box, buttons]);
        window.Controls.Add(panel);
        window.AcceptButton = save;
        var answer = window.ShowDialog(this);
        if (answer == DialogResult.OK && box.Text.Trim().Length > 0) { cricket.Save(box.Text); _log.Add("Cricket key saved"); }
        else if (answer == DialogResult.Abort) { cricket.Save(""); _log.Add("Cricket key removed"); }
    }

    /// <summary>Starts a new pairing, shows its QR code and returns its text.</summary>
    public string NewPairingText()
    {
        var hosts = _options.Loopback ? [IPAddress.Loopback] : Network.LocalAddresses();
        var text = _store.PairingText(hosts, _codes.Start(), Environment.MachineName, _server.Port, _server.DiscoveryPort);
        using var generator = new QRCodeGenerator();
        using var data = generator.CreateQrCode(text, QRCodeGenerator.ECCLevel.M);
        var png = new PngByteQRCode(data).GetGraphic(8);
        using var stream = new MemoryStream(png);
        _qr.Image?.Dispose();
        _qr.Image = new Bitmap(stream);
        _hint.Text = "Scan with Puffy on your phone. Works once, for 2 minutes.";
        _expiry.Stop();
        _expiry.Start();
        return text;
    }

    private void ClearQr(string hint)
    {
        _expiry.Stop();
        _codes.Cancel();
        _qr.Image?.Dispose();
        _qr.Image = null;
        _hint.Text = hint;
    }

    private sealed record Row(string Id, string Text) { public override string ToString() => Text; }

    private void Refill()
    {
        _devices.Items.Clear();
        foreach (var d in _store.Devices)
            _devices.Items.Add(new Row(d.Id, $"{d.Name} ({(_server.IsConnected(d.Id) ? "connected" : "not connected")})"));
    }

    private void ShowLog()
    {
        _logBox.Text = string.Join(Environment.NewLine, _log.Lines());
        _logBox.SelectionStart = _logBox.TextLength;
        _logBox.ScrollToCaret();
    }

    private void Post(Action action) { if (IsHandleCreated && !IsDisposed) BeginInvoke(action); }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        // Closing the window keeps ORBIT in the tray. The QR code does not stay live behind a hidden window.
        if (e.CloseReason == CloseReason.UserClosing)
        {
            e.Cancel = true;
            if (_qr.Image is not null) ClearQr("Press \"Pair a phone\" to show a QR code.");
            Hide();
        }
        base.OnFormClosing(e);
    }

    private static bool StartsWithWindows()
    {
        using var key = Registry.CurrentUser.OpenSubKey(RunKey);
        return key?.GetValue("ORBIT") is not null;
    }

    private static void SetStartWithWindows(bool on)
    {
        using var key = Registry.CurrentUser.CreateSubKey(RunKey);
        if (on) key.SetValue("ORBIT", $"\"{Environment.ProcessPath}\" --hidden");
        else key.DeleteValue("ORBIT", false);
    }
}
