namespace Orbit.Tray;

internal static class Program
{
    [STAThread]
    private static void Main(string[] args)
    {
        // Run by a Claude Code hook: pass the event on and leave, without opening anything.
        if (args is [Core.Claude.HookForwarder.Flag, var port, var data] && int.TryParse(port, out var app))
        {
            using var input = Console.OpenStandardInput();
            using var output = Console.OpenStandardOutput();
            Core.Claude.HookForwarder.Run(app, data, input, output).GetAwaiter().GetResult();
            return;
        }
        var options = Options.Parse(args);
        using var single = new Mutex(true, $"Local\\ORBIT-{options.Port}", out var first);
        if (!first) return;
        ApplicationConfiguration.Initialize();
        try { Application.Run(new TrayApp(options)); }
        catch (Exception e)
        {
            MessageBox.Show($"Puffy could not start: {e.Message}", "Puffy", MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
    }
}

/// <param name="Loopback">Listen on this PC only (used with the emulator; needs no firewall rule).</param>
internal sealed record Options(bool Loopback, bool Hidden, string DataDir, int Port, string? PairingFile, bool Fake, string ClaudeSettings)
{
    public static Options Parse(string[] args)
    {
        string? Value(string name)
        {
            var i = Array.IndexOf(args, name);
            return i >= 0 && i + 1 < args.Length ? args[i + 1] : null;
        }
        string? pairingFile = null;
        var port = Core.Protocol.TcpPort;
        var fake = false;
        var claude = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".claude", "settings.json");
#if DEBUG
        fake = args.Contains("--dev-fake");
        if (int.TryParse(Value("--dev-port"), out var chosen)) port = chosen;
        pairingFile = Value("--dev-pairing-file");
        // A test copy points "Install hooks" at a throwaway project instead of the real settings.
        claude = Value("--dev-claude-settings") ?? claude;
#endif
        return new Options(
            args.Contains("--loopback"),
            args.Contains("--hidden"),
            Value("--data") ?? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "ORBIT"),
            port,
            pairingFile,
            fake,
            claude);
    }
}
