using System.Diagnostics;
using System.Runtime.InteropServices;

namespace Orbit.Core.Deck;

/// <summary>Opens what a key points to. Targets come only from deck.json on this PC.</summary>
public sealed class WindowsLauncher : ILauncher
{
    public void Open(Key key)
    {
        var target = key.Target ?? throw new InvalidOperationException("key has no target");
        var start = key.Kind switch
        {
            Kind.Command => new ProcessStartInfo("cmd.exe", "/k " + target) { WorkingDirectory = key.Args ?? "" },
            Kind.Folder when !Directory.Exists(target) => throw new IOException("folder is gone"),
            Kind.Folder when key.Args == "code" && Actions.VsCodePath() is { } code => new ProcessStartInfo(code, $"\"{target}\""),
            Kind.Folder => new ProcessStartInfo("explorer.exe", $"\"{target}\""),
            _ when target.StartsWith("shell:", StringComparison.Ordinal) => new ProcessStartInfo("explorer.exe", target),
            // Through Explorer, like a double-click: the app gets your normal environment and can come to the front.
            _ when File.Exists(target) => new ProcessStartInfo("explorer.exe", $"\"{target}\""),
            _ => new ProcessStartInfo(target),
        };
        start.UseShellExecute = true;
        Process.Start(start)?.Dispose();
    }
}

public sealed class WindowsAudio : IAudio
{
    [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] private class Enumerator;

    [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IMMDeviceEnumerator
    {
        void EnumAudioEndpoints();
        [PreserveSig] int GetDefaultAudioEndpoint(int flow, int role, out IMMDevice device);
    }

    [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IMMDevice
    {
        [PreserveSig] int Activate(ref Guid id, int context, IntPtr parameters, [MarshalAs(UnmanagedType.IUnknown)] out object result);
    }

    [ComImport, Guid("5CDF2C82-841E-4546-9722-0CF74078229A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IEndpointVolume
    {
        void RegisterControlChangeNotify(); void UnregisterControlChangeNotify(); void GetChannelCount();
        void SetMasterVolumeLevel();
        [PreserveSig] int SetMasterVolumeLevelScalar(float level, ref Guid context);
        void GetMasterVolumeLevel();
        [PreserveSig] int GetMasterVolumeLevelScalar(out float level);
        void SetChannelVolumeLevel(); void SetChannelVolumeLevelScalar(); void GetChannelVolumeLevel(); void GetChannelVolumeLevelScalar();
        [PreserveSig] int SetMute([MarshalAs(UnmanagedType.Bool)] bool mute, ref Guid context);
        [PreserveSig] int GetMute([MarshalAs(UnmanagedType.Bool)] out bool mute);
    }

    private static T With<T>(Func<IEndpointVolume, T> use)
    {
        var enumerator = (IMMDeviceEnumerator)new Enumerator();
        Marshal.ThrowExceptionForHR(enumerator.GetDefaultAudioEndpoint(0, 1, out var device));
        var id = typeof(IEndpointVolume).GUID;
        Marshal.ThrowExceptionForHR(device.Activate(ref id, 23, IntPtr.Zero, out var volume));
        try { return use((IEndpointVolume)volume); }
        finally { Marshal.ReleaseComObject(volume); Marshal.ReleaseComObject(device); Marshal.ReleaseComObject(enumerator); }
    }

    public (int Volume, bool Muted) Read() => With(v =>
    {
        Marshal.ThrowExceptionForHR(v.GetMasterVolumeLevelScalar(out var level));
        Marshal.ThrowExceptionForHR(v.GetMute(out var muted));
        return ((int)Math.Round(level * 100), muted);
    });

    public void SetVolume(int percent) => With(v =>
    {
        var context = Guid.Empty;
        Marshal.ThrowExceptionForHR(v.SetMasterVolumeLevelScalar(percent / 100f, ref context));
        return 0;
    });

    public void ToggleMute() => With(v =>
    {
        var context = Guid.Empty;
        Marshal.ThrowExceptionForHR(v.GetMute(out var muted));
        Marshal.ThrowExceptionForHR(v.SetMute(!muted, ref context));
        return 0;
    });

    [DllImport("user32.dll")] private static extern void keybd_event(byte key, byte scan, uint flags, UIntPtr extra);

    public void PlayPause()
    {
        const byte mediaPlayPause = 0xB3;
        keybd_event(mediaPlayPause, 0, 1, UIntPtr.Zero);
        keybd_event(mediaPlayPause, 0, 3, UIntPtr.Zero);
    }
}

public static class Session
{
    [DllImport("wtsapi32.dll", EntryPoint = "WTSQuerySessionInformationW")]
    private static extern bool Query(IntPtr server, int session, int info, out IntPtr buffer, out int bytes);

    [DllImport("wtsapi32.dll")] private static extern void WTSFreeMemory(IntPtr memory);

    /// <summary>True while this Windows session shows the lock screen.</summary>
    public static bool Locked()
    {
        const int currentSession = -1, sessionInfoEx = 25, flagsOffset = 16, lockedFlag = 0;
        if (!Query(IntPtr.Zero, currentSession, sessionInfoEx, out var buffer, out var bytes)) return false;
        try { return bytes >= flagsOffset + 4 && Marshal.ReadInt32(buffer, flagsOffset) == lockedFlag; }
        finally { WTSFreeMemory(buffer); }
    }
}
