using System.Diagnostics;
using Microsoft.Win32;

namespace Orbit.Core;

/// <summary>The approved list. A phone can only name an ID from here.</summary>
public sealed class Actions
{
    private readonly Dictionary<string, Func<string?>> _list = new();

    /// <summary>Registers an action; it returns null on success or a short reason.</summary>
    public void Add(string id, Func<string?> run) => _list[id] = run;

    /// <summary>The ID if it is on the list. Only these are ever written to a log.</summary>
    public string Known(string? id) => id is not null && _list.ContainsKey(id) ? id : "(unknown)";

    public string? Run(string? id)
    {
        if (id is null || !_list.TryGetValue(id, out var run)) return "unknown_action";
        try { return run(); }
        catch (Exception e) when (e is System.ComponentModel.Win32Exception or FileNotFoundException or InvalidOperationException)
        {
            return "could_not_start";
        }
    }

    public void AddApps()
    {
        Add("open.vscode", () => Launch(VsCodePath()));
        Add("open.chrome", () => Launch(ChromePath()));
        Add("open.steam", () => Launch(SteamPath()));
    }

    private static string? Launch(string? path)
    {
        if (path is null) return "not_installed";
        Process.Start(new ProcessStartInfo(path) { UseShellExecute = true })?.Dispose();
        return null;
    }

    private static string? FirstFile(params string?[] paths) => paths.FirstOrDefault(p => p is not null && File.Exists(p));

    public static string? VsCodePath() => FirstFile(
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), @"Programs\Microsoft VS Code\Code.exe"),
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), @"Microsoft VS Code\Code.exe"));

    public static string? ChromePath() => FirstFile(
        Registry.GetValue(@"HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\chrome.exe", "", null) as string,
        Registry.GetValue(@"HKEY_CURRENT_USER\SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\chrome.exe", "", null) as string,
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), @"Google\Chrome\Application\chrome.exe"));

    public static string? SteamPath() => FirstFile(
        (Registry.GetValue(@"HKEY_CURRENT_USER\Software\Valve\Steam", "SteamExe", null) as string)?.Replace('/', '\\'));
}
