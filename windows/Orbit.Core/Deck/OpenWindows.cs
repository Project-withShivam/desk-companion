using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text;

namespace Orbit.Core.Deck;

/// <summary>The windows you would see on the taskbar, so they can all be closed.</summary>
public static class OpenWindows
{
    /// <summary>The desktop and taskbar are Windows itself and are never touched.</summary>
    private static readonly string[] Shell = ["Progman", "WorkerW", "Shell_TrayWnd", "Shell_SecondaryTrayWnd", "Windows.UI.Core.CoreWindow"];

    public static string ClassOf(IntPtr window)
    {
        var type = new StringBuilder(128);
        GetClassName(window, type, type.Capacity);
        return type.ToString();
    }

    public static List<IntPtr> Find()
    {
        const int owner = 4, style = -20, toolWindow = 0x80, appWindow = 0x40000, cloaked = 14;
        var found = new List<IntPtr>();
        var own = Environment.ProcessId;
        EnumWindows((window, _) =>
        {
            if (!IsWindowVisible(window) || GetWindowTextLength(window) == 0) return true;
            var extra = GetWindowLong(window, style);
            if ((extra & toolWindow) != 0 || (GetWindow(window, owner) != IntPtr.Zero && (extra & appWindow) == 0)) return true;
            // Store apps and other virtual desktops keep hidden ("cloaked") windows that look visible.
            if (DwmGetWindowAttribute(window, cloaked, out var hidden, sizeof(int)) == 0 && hidden != 0) return true;
            GetWindowThreadProcessId(window, out var process);
            if (process != own && !Shell.Contains(ClassOf(window))) found.Add(window);
            return true;
        }, IntPtr.Zero);
        return found;
    }

    /// <summary>The same as pressing each window's X: nothing is killed, so an app may still ask to save.</summary>
    public static void CloseAll()
    {
        const uint close = 0x0010;
        foreach (var window in Find()) PostMessage(window, close, IntPtr.Zero, IntPtr.Zero);
    }

    private delegate bool EachWindow(IntPtr window, IntPtr data);
    [DllImport("user32.dll")] private static extern bool EnumWindows(EachWindow each, IntPtr data);
    [DllImport("user32.dll")] private static extern bool IsWindowVisible(IntPtr window);
    [DllImport("user32.dll")] private static extern int GetWindowTextLength(IntPtr window);
    [DllImport("user32.dll", EntryPoint = "GetWindowLongW")] private static extern int GetWindowLong(IntPtr window, int index);
    [DllImport("user32.dll")] private static extern IntPtr GetWindow(IntPtr window, int which);
    [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(IntPtr window, out int process);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetClassName(IntPtr window, StringBuilder name, int length);
    [DllImport("user32.dll")] private static extern bool PostMessage(IntPtr window, uint message, IntPtr w, IntPtr l);
    [DllImport("dwmapi.dll")] private static extern int DwmGetWindowAttribute(IntPtr window, int attribute, out int value, int size);
}
