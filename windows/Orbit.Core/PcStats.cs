using System.Net.NetworkInformation;
using System.Runtime.InteropServices;

namespace Orbit.Core;

/// <summary>Numbers only, never app names. A null is a reading this PC could not give.</summary>
public sealed record PcStats(int? Cpu, long? RamUsed, long? RamTotal, int? Gpu, long? DiskFree, long? DiskTotal,
    long? Down, long? Up, long? UpSeconds);

/// <summary>Reads the PC with what Windows has built in: no admin rights, drivers or extra packages.</summary>
public sealed class PcReader
{
    private readonly object _turn = new();
    private (long Idle, long Total, long Down, long Up, long At) _last;
    private IntPtr _query, _counter;

    public PcStats Read()
    {
        lock (_turn)
        {
            var now = Environment.TickCount64;
            // Rates need an earlier reading that is recent; after a long gap they start over.
            var fresh = _last.At > 0 && now - _last.At is > 200 and < 10_000;
            var seconds = (now - _last.At) / 1000.0;

            int? cpu = null;
            long idle = 0, total = 0;
            if (GetSystemTimes(out var i, out var kernel, out var user))
            {
                (idle, total) = (i, kernel + user); // kernel time includes idle time
                if (fresh && total > _last.Total) cpu = Percent(100.0 * (1 - (double)(idle - _last.Idle) / (total - _last.Total)));
            }

            var memory = new MemoryStatus { Length = (uint)Marshal.SizeOf<MemoryStatus>() };
            var haveMemory = GlobalMemoryStatusEx(ref memory);

            var (down, up) = Network();
            var rates = fresh && down >= _last.Down && up >= _last.Up;
            var stats = new PcStats(cpu,
                haveMemory ? (long)(memory.TotalPhys - memory.AvailPhys) : null, haveMemory ? (long)memory.TotalPhys : null,
                Gpu(fresh), Disk()?.AvailableFreeSpace, Disk()?.TotalSize,
                rates ? (long)((down - _last.Down) / seconds) : null, rates ? (long)((up - _last.Up) / seconds) : null,
                now / 1000);
            _last = (idle, total, down, up, now);
            return stats;
        }
    }

    private static int Percent(double value) => (int)Math.Round(Math.Clamp(value, 0, 100));

    private static DriveInfo? Disk()
    {
        try { return new DriveInfo(Path.GetPathRoot(Environment.SystemDirectory)!) is { IsReady: true } drive ? drive : null; }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or ArgumentException) { return null; }
    }

    /// <summary>Bytes through the adapters that lead somewhere, so virtual ones are not counted twice.</summary>
    private static (long, long) Network()
    {
        long down = 0, up = 0;
        try
        {
            foreach (var card in NetworkInterface.GetAllNetworkInterfaces())
            {
                if (card.OperationalStatus != OperationalStatus.Up || card.GetIPProperties().GatewayAddresses.Count == 0) continue;
                var bytes = card.GetIPStatistics();
                (down, up) = (down + bytes.BytesReceived, up + bytes.BytesSent);
            }
        }
        catch (NetworkInformationException) { }
        return (down, up);
    }

    /// <summary>The busiest graphics engine, as Task Manager shows it.</summary>
    private int? Gpu(bool fresh)
    {
        if (_query == IntPtr.Zero)
        {
            if (PdhOpenQuery(null, IntPtr.Zero, out _query) != 0) return null;
            if (PdhAddEnglishCounter(_query, @"\GPU Engine(*)\Utilization Percentage", IntPtr.Zero, out _counter) != 0) return null;
        }
        if (_counter == IntPtr.Zero || PdhCollectQueryData(_query) != 0 || !fresh) return null;

        const uint asDouble = 0x200, moreData = 0x800007D2;
        uint size = 0;
        if (PdhGetFormattedCounterArray(_counter, asDouble, ref size, out _, IntPtr.Zero) != moreData) return null;
        var buffer = Marshal.AllocHGlobal((int)size);
        try
        {
            if (PdhGetFormattedCounterArray(_counter, asDouble, ref size, out var count, buffer) != 0) return null;
            var engines = new Dictionary<string, double>();
            var step = Marshal.SizeOf<CounterItem>();
            for (var n = 0; n < count; n++)
            {
                var item = Marshal.PtrToStructure<CounterItem>(buffer + n * step);
                var name = Marshal.PtrToStringUni(item.Name) ?? "";
                var at = name.IndexOf("luid_", StringComparison.Ordinal);
                if (item.Status > 1 || at < 0) continue; // 0 and 1 are good values
                var engine = name[at..]; // drops the process id in front
                engines[engine] = engines.GetValueOrDefault(engine) + item.Value;
            }
            return engines.Count == 0 ? null : Percent(engines.Values.Max());
        }
        finally { Marshal.FreeHGlobal(buffer); }
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MemoryStatus
    {
        public uint Length, Load;
        public ulong TotalPhys, AvailPhys, TotalPage, AvailPage, TotalVirtual, AvailVirtual, AvailExtended;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct CounterItem
    {
        public IntPtr Name;
        public uint Status;
        public double Value;
    }

    [DllImport("kernel32.dll")] private static extern bool GetSystemTimes(out long idle, out long kernel, out long user);
    [DllImport("kernel32.dll")] private static extern bool GlobalMemoryStatusEx(ref MemoryStatus status);
    [DllImport("pdh.dll", CharSet = CharSet.Unicode, EntryPoint = "PdhOpenQueryW")]
    private static extern uint PdhOpenQuery(string? source, IntPtr user, out IntPtr query);
    [DllImport("pdh.dll", CharSet = CharSet.Unicode, EntryPoint = "PdhAddEnglishCounterW")]
    private static extern uint PdhAddEnglishCounter(IntPtr query, string path, IntPtr user, out IntPtr counter);
    [DllImport("pdh.dll")] private static extern uint PdhCollectQueryData(IntPtr query);
    [DllImport("pdh.dll", EntryPoint = "PdhGetFormattedCounterArrayW")]
    private static extern uint PdhGetFormattedCounterArray(IntPtr counter, uint format, ref uint size, out uint count, IntPtr buffer);
}
