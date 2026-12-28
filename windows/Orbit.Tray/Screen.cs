using System.Diagnostics;
using System.Drawing.Imaging;
using Orbit.Core;
using Orbit.Core.Deck;

namespace Orbit.Tray;

internal sealed class TrayScreen : IScreen
{
    public bool Locked => Session.Locked();

    /// <summary>Saved on this PC; never sent to the phone.</summary>
    public void Screenshot()
    {
        var folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyPictures), "Screenshots");
        Directory.CreateDirectory(folder);
        var area = SystemInformation.VirtualScreen;
        using var image = new Bitmap(area.Width, area.Height);
        using (var graphics = Graphics.FromImage(image)) graphics.CopyFromScreen(area.Location, Point.Empty, area.Size);
        image.Save(Path.Combine(folder, $"Puffy {DateTime.Now:yyyy-MM-dd HHmmss}.png"), ImageFormat.Png);
    }
}

#if !DEBUG
internal sealed class WindowsPower : IPower
{
    [System.Runtime.InteropServices.DllImport("user32.dll")] private static extern bool LockWorkStation();

    public void Lock() { if (!LockWorkStation()) throw new InvalidOperationException("lock refused"); }
    public void Shutdown() => Run("/s /t 0");
    public void Restart() => Run("/r /t 0");
    public void CloseAll() => OpenWindows.CloseAll();

    // No /f: Windows may still ask about unsaved work.
    private static void Run(string arguments) =>
        Process.Start(new ProcessStartInfo("shutdown.exe", arguments) { CreateNoWindow = true, UseShellExecute = false })?.Dispose();
}
#else
internal sealed class TestLauncher(Log log) : ILauncher
{
    public void Open(Key key) => log.Add($"TEST MODE: would open {key.Name}");
}

internal sealed class TestScreen(Log log) : IScreen
{
    public bool Locked => File.Exists(Path.Combine(Path.GetTempPath(), "orbit-test-locked"));
    public void Screenshot() => log.Add("TEST MODE: would take a screenshot");
}

internal sealed class TestAudio(Log log) : IAudio
{
    private int _volume = 40;
    private bool _muted;
    public (int Volume, bool Muted) Read() => (_volume, _muted);
    public void SetVolume(int percent) => _volume = percent;
    public void ToggleMute() => _muted = !_muted;
    public void PlayPause() => log.Add("TEST MODE: would play or pause");
}
#endif
