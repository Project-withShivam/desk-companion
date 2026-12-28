using Orbit.Core.Deck;

namespace Orbit.Tray;

/// <summary>Shared look for the small windows.</summary>
internal class Dialog : Form
{
    protected readonly FlowLayoutPanel Body = new()
    {
        FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoSize = true,
        AutoSizeMode = AutoSizeMode.GrowAndShrink, Padding = new Padding(14),
    };

    protected Dialog(string title)
    {
        Text = title;
        Icon = Art.Icon;
        AutoScaleMode = AutoScaleMode.Dpi;
        AutoSize = true;
        AutoSizeMode = AutoSizeMode.GrowAndShrink;
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = MinimizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        TopMost = true;
        Controls.Add(Body);
    }

    protected static Button Button(string text, Action? click = null)
    {
        var button = new Button { Text = text, AutoSize = true, MinimumSize = new Size(100, 30) };
        if (click is not null) button.Click += (_, _) => click();
        return button;
    }

    protected void Row(params Control[] controls)
    {
        var row = new FlowLayoutPanel { AutoSize = true, WrapContents = false };
        row.Controls.AddRange(controls);
        Body.Controls.Add(row);
    }

    protected static Label Note(string text) => new() { Text = text, AutoSize = true, MaximumSize = new Size(520, 0), Margin = new Padding(3, 3, 3, 10) };

    /// <summary>Deny is the default button, and the window closes as Deny after 60 seconds.</summary>
    protected void DenyByDefault(Button deny)
    {
        var left = 60;
        var countdown = Note($"Closes as Deny in {left} seconds.");
        Body.Controls.Add(countdown);
        var timer = new System.Windows.Forms.Timer { Interval = 1000 };
        timer.Tick += (_, _) =>
        {
            countdown.Text = $"Closes as Deny in {--left} seconds.";
            if (left <= 0) { DialogResult = DialogResult.Cancel; Close(); }
        };
        deny.DialogResult = DialogResult.Cancel;
        AcceptButton = CancelButton = deny;
        ActiveControl = deny;
        Shown += (_, _) => { deny.Focus(); Activate(); timer.Start(); };
        FormClosed += (_, _) => timer.Dispose();
    }
}

internal sealed class ApprovalForm : Dialog
{
    public ApprovalForm(string title, string details) : base("Puffy — approve?")
    {
        Body.Controls.Add(Note(title));
        Body.Controls.Add(new TextBox { Text = details.ReplaceLineEndings(), Multiline = true, ReadOnly = true, Width = 520, Height = 110, TabStop = false });
        var allow = Button("Allow");
        allow.DialogResult = DialogResult.OK;
        var deny = Button("Deny");
        Row(deny, allow);
        DenyByDefault(deny);
    }
}

internal sealed class StarterForm : Dialog
{
    private readonly CheckedListBox _list = new() { Width = 560, Height = 420, CheckOnClick = true };

    private sealed record Line(Key Key, string Text) { public override string ToString() => Text; }

    public StarterForm(Finder.Suggestion[] suggestions) : base("Puffy — starter keys")
    {
        Body.Controls.Add(Note("Found on this PC. Untick what you don't want, then approve the rest."));
        var names = suggestions.ToDictionary(s => s.Key.Id, s => s.Key.Name);
        foreach (var (key, ticked) in suggestions.OrderBy(s => Array.IndexOf(Pages.All, s.Key.Page)))
        {
            var what = key.Kind == Kind.Macro
                ? string.Join(", ", key.Steps.Select(s => s.Volume is { } v ? $"volume {v}%" : s.Top is not null ? "most played game" : names[s.KeyId!]))
                : key.Target ?? key.Kind.ToString();
            _list.Items.Add(new Line(key, $"{key.Page.ToUpperInvariant()}  {key.Name}  —  {what}"), ticked);
        }
        _list.HorizontalScrollbar = true;
        Body.Controls.Add(_list);
        var approve = Button("Approve ticked keys");
        approve.DialogResult = DialogResult.OK;
        var deny = Button("Deny");
        Row(deny, approve);
        DenyByDefault(deny);
    }

    /// <summary>Macro steps that point at an unticked key are dropped.</summary>
    public Key[] Chosen()
    {
        var keys = _list.CheckedItems.Cast<Line>().Select(l => l.Key).ToArray();
        var ids = keys.Select(k => k.Id).ToHashSet();
        return keys.Select(k => k.Kind != Kind.Macro ? k : k with { Steps = k.Steps.Where(s => s.KeyId is null || ids.Contains(s.KeyId)).ToList() })
            .Where(k => k.Kind != Kind.Macro || k.Steps.Any(s => s.KeyId is not null)).ToArray();
    }
}

/// <summary>Chrome bookmarks are read when this opens and forgotten when it closes. Nothing here is logged.</summary>
internal sealed class WebsiteForm : Dialog
{
    private Finder.Bookmark[] _marks = Finder.Bookmarks();
    private readonly ListBox _list = new() { Width = 560, Height = 280, HorizontalScrollbar = true };
    private readonly TextBox _search = new() { Width = 560, PlaceholderText = "Search your Chrome bookmarks" };
    private readonly TextBox _name = new() { Width = 180, PlaceholderText = "Name" };
    private readonly TextBox _url = new() { Width = 370, PlaceholderText = "https://…" };

    public (string Name, string Url)? Chosen { get; private set; }

    public WebsiteForm() : base("Puffy — add a website")
    {
        Body.Controls.AddRange([_search, _list]);
        Row(_name, _url);
        var cancel = Button("Cancel");
        cancel.DialogResult = DialogResult.Cancel;
        var choose = Button("Choose this website", () =>
        {
            var url = _url.Text.Trim();
            var name = Pages.CleanName(_name.Text);
            if (!DeckService.IsWebAddress(url) || name.Length == 0) { MessageBox.Show(this, "Enter a name and an http or https address.", "Puffy"); return; }
            Chosen = (name, url);
            DialogResult = DialogResult.OK;
        });
        Row(cancel, choose);
        CancelButton = cancel;
        _search.TextChanged += (_, _) => Fill();
        _list.SelectedIndexChanged += (_, _) =>
        {
            if (_list.SelectedItem is Finder.Bookmark mark) (_name.Text, _url.Text) = (Pages.CleanName(mark.Name), mark.Url);
        };
        Fill();
        var idle = new System.Windows.Forms.Timer { Interval = 5 * 60_000 };
        idle.Tick += (_, _) => Close();
        idle.Start();
        FormClosed += (_, _) => { idle.Dispose(); _marks = []; _list.Items.Clear(); };
    }

    private void Fill()
    {
        _list.Items.Clear();
        _list.Items.AddRange(_marks.Where(m => m.ToString().Contains(_search.Text, StringComparison.CurrentCultureIgnoreCase)).Cast<object>().ToArray());
    }
}

internal sealed class CommandForm : Dialog
{
    private readonly TextBox _name = new() { Width = 420, PlaceholderText = "Key name, for example Dev server" };
    private readonly TextBox _command = new() { Width = 420, PlaceholderText = "Command, for example npm run dev" };
    private readonly TextBox _folder = new() { Width = 420, PlaceholderText = "Folder to run it in" };

    public Key? Result { get; private set; }

    public CommandForm() : base("Puffy — add a command key")
    {
        Body.Controls.Add(Note("This command runs on your PC when the key is pressed. It never goes to the phone."));
        Body.Controls.AddRange([_name, _command, _folder]);
        Body.Controls.Add(Button("Choose folder…", () =>
        {
            using var pick = new FolderBrowserDialog();
            if (pick.ShowDialog(this) == DialogResult.OK) _folder.Text = pick.SelectedPath;
        }));
        var cancel = Button("Cancel");
        cancel.DialogResult = DialogResult.Cancel;
        Row(cancel, Button("Add key", () =>
        {
            if (Pages.CleanName(_name.Text).Length == 0 || _command.Text.Trim().Length == 0 || !Directory.Exists(_folder.Text))
            {
                MessageBox.Show(this, "Enter a name, a command and an existing folder.", "Puffy");
                return;
            }
            Result = DeckService.NewKey(_name.Text, "code", Kind.Command, _command.Text.Trim(), _folder.Text, "server");
            DialogResult = DialogResult.OK;
        }));
        CancelButton = cancel;
    }
}

internal sealed class MacroForm : Dialog
{
    private sealed record Choice(string? Id, string Text) { public override string ToString() => Text; }
    private sealed record Line(Step Step, string Text) { public override string ToString() => Text; }

    private readonly DeckStore _store;
    private readonly ComboBox _macros = new() { Width = 420, DropDownStyle = ComboBoxStyle.DropDownList };
    private readonly ListBox _steps = new() { Width = 420, Height = 180 };
    private readonly ComboBox _keys = new() { Width = 300, DropDownStyle = ComboBoxStyle.DropDownList };
    private readonly NumericUpDown _volume = new() { Width = 70, Maximum = 100, Value = 40 };

    public MacroForm(DeckStore store, string? keyId) : base("Puffy — macros")
    {
        _store = store;
        Body.Controls.AddRange([_macros, _steps]);
        Row(_keys, Button("Add step", () => { if (_keys.SelectedItem is Choice c) Append(new Step(c.Id)); }));
        Row(_volume, Button("Add volume step", () => Append(new Step(Volume: (int)_volume.Value))));
        Row(Button("Move up", () =>
            {
                var i = _steps.SelectedIndex;
                if (i < 1) return;
                var item = _steps.Items[i];
                _steps.Items.RemoveAt(i);
                _steps.Items.Insert(i - 1, item);
                _steps.SelectedIndex = i - 1;
            }),
            Button("Remove step", () => { if (_steps.SelectedIndex >= 0) _steps.Items.RemoveAt(_steps.SelectedIndex); }),
            Button("New macro", () =>
            {
                var page = (_macros.SelectedItem as Choice) is { } now ? _store.Find(now.Id)?.Page ?? "code" : "code";
                var macro = DeckService.NewKey("New macro", page, Kind.Macro, null, null, "rocket");
                _store.Add([macro]);
                FillMacros(macro.Id);
            }));
        var cancel = Button("Cancel");
        cancel.DialogResult = DialogResult.Cancel;
        Row(cancel, Button("Save", () =>
        {
            if (_macros.SelectedItem is not Choice c) return;
            _store.SetSteps(c.Id!, _steps.Items.Cast<Line>().Select(l => l.Step).ToList());
            DialogResult = DialogResult.OK;
        }));
        CancelButton = cancel;
        // Shut down, restart and other macros can never be steps.
        _keys.Items.AddRange(store.Keys.Where(k => k.Kind is not (Kind.Macro or Kind.Shutdown or Kind.Restart))
            .Select(k => (object)new Choice(k.Id, $"{k.Page}: {k.Name}")).ToArray());
        if (_keys.Items.Count > 0) _keys.SelectedIndex = 0;
        _macros.SelectedIndexChanged += (_, _) => FillSteps();
        FillMacros(keyId);
    }

    private void Append(Step step) => _steps.Items.Add(new Line(step, Describe(step)));

    private string Describe(Step step) => step.Top is not null ? "Open the most played game" : step.Volume is { } v ? $"Set volume to {v}%" : $"Press {_store.Find(step.KeyId)?.Name ?? "(removed key)"}";

    private void FillMacros(string? select)
    {
        _macros.Items.Clear();
        foreach (var k in _store.Keys.Where(k => k.Kind == Kind.Macro)) _macros.Items.Add(new Choice(k.Id, $"{k.Page}: {k.Name}"));
        _macros.SelectedIndex = _macros.Items.Count == 0 ? -1
            : Math.Max(0, _macros.Items.Cast<Choice>().ToList().FindIndex(c => c.Id == select));
    }

    private void FillSteps()
    {
        _steps.Items.Clear();
        if (_macros.SelectedItem is Choice c) foreach (var step in _store.Find(c.Id)?.Steps ?? []) Append(step);
    }
}

internal sealed class CountdownForm : Dialog
{
    public CountdownForm(string title, int seconds, CancellationToken finished, Action cancelled) : base("Puffy")
    {
        var text = Note($"{title} in {seconds} seconds.");
        Body.Controls.Add(text);
        var cancel = Button("Cancel", () => { cancelled(); Close(); });
        Body.Controls.Add(cancel);
        AcceptButton = CancelButton = cancel;
        var timer = new System.Windows.Forms.Timer { Interval = 500 };
        var end = DateTime.UtcNow.AddSeconds(seconds);
        timer.Tick += (_, _) =>
        {
            if (finished.IsCancellationRequested) Close();
            else text.Text = $"{title} in {Math.Max(0, (int)Math.Ceiling((end - DateTime.UtcNow).TotalSeconds))} seconds.";
        };
        Shown += (_, _) => { cancel.Focus(); Activate(); timer.Start(); };
        FormClosed += (_, _) => timer.Dispose();
    }
}

/// <summary>Puts the deck's questions on screen. Calls may come from any thread.</summary>
internal sealed class TrayApprover(DeckStore store) : IApprover
{
    private bool _starting;

    public Control Ui { get; set; } = null!;

    private Task<T> OnUi<T>(Func<T> work)
    {
        var done = new TaskCompletionSource<T>();
        Ui.BeginInvoke(() =>
        {
            try { done.SetResult(work()); }
            catch (Exception e) { done.SetException(e); }
        });
        return done.Task;
    }

    public Task<bool> Approve(string title, string details) => OnUi(() =>
    {
        using var form = new ApprovalForm(title, details);
        return form.ShowDialog() == DialogResult.OK;
    });

    public Task<(string Name, string Url)?> PickWebsite() => OnUi(() =>
    {
        using var form = new WebsiteForm();
        return form.ShowDialog() == DialogResult.OK ? form.Chosen : null;
    });

    public void EditMacro(string? keyId) => Ui.BeginInvoke(() =>
    {
        using var form = new MacroForm(store, keyId);
        form.ShowDialog();
    });

    void IApprover.EditMacro(string keyId) => EditMacro(keyId);

    public void ShowCountdown(string title, int seconds, CancellationToken cancel, Action cancelled) =>
        Ui.BeginInvoke(() => new CountdownForm(title, seconds, cancel, cancelled).Show());

    public async void ShowStarter()
    {
        if (_starting) return;
        _starting = true;
        try
        {
            var suggestions = await Task.Run(() => Finder.Starter(Finder.Apps(), Finder.Games()));
            var have = store.Keys.Select(k => (k.Page, k.Name)).ToHashSet();
            var missing = suggestions.Where(s => !have.Contains((s.Key.Page, s.Key.Name))).ToArray();
            if (missing.Length == 0) return;
            using var form = new StarterForm(missing);
            if (form.ShowDialog() == DialogResult.OK) store.Add(form.Chosen(), setUp: true);
        }
        finally { _starting = false; }
    }

    public void AddFolder()
    {
        using var pick = new FolderBrowserDialog { Description = "Choose a folder to add as a key" };
        if (pick.ShowDialog() != DialogResult.OK) return;
        var project = MessageBox.Show("Open this folder in VS Code? Choose No to open it in Explorer.", "Puffy",
            MessageBoxButtons.YesNo, MessageBoxIcon.Question, MessageBoxDefaultButton.Button2) == DialogResult.Yes;
        store.Add([DeckService.NewKey(Path.GetFileName(pick.SelectedPath), project ? "code" : "pc", Kind.Folder,
            pick.SelectedPath, project ? "code" : null, "folder")]);
    }

    public void AddCommand()
    {
        using var form = new CommandForm();
        if (form.ShowDialog() == DialogResult.OK) store.Add([form.Result!]);
    }
}
