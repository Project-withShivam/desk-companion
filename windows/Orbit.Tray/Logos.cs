using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;
using Orbit.Core.Deck;

namespace Orbit.Tray;

/// <summary>Finds a key's real logo: from the installed app or game, or from the website itself.</summary>
internal static partial class Logos
{
    private const int Side = 128;

    public static byte[]? Find(Key key)
    {
        try
        {
            using var image = key.Kind switch
            {
                Kind.App => ShellIcon(key.Target!),
                Kind.Game => GameIcon(key.Target!),
                Kind.Url => SiteIcon(new Uri(key.Target!)),
                _ => null,
            };
            return image is null ? null : Png(image);
        }
        catch (Exception e) when (e is IOException or COMException or ArgumentException or ExternalException
            or UnauthorizedAccessException or HttpRequestException or TaskCanceledException or UriFormatException or InvalidOperationException)
        {
            return null;
        }
    }

    private static byte[] Png(Image source)
    {
        using var square = new Bitmap(Side, Side, PixelFormat.Format32bppArgb);
        using (var g = Graphics.FromImage(square))
        {
            g.InterpolationMode = InterpolationMode.HighQualityBicubic;
            var scale = Math.Min((float)Side / source.Width, (float)Side / source.Height);
            var (w, h) = (source.Width * scale, source.Height * scale);
            g.DrawImage(source, (Side - w) / 2, (Side - h) / 2, w, h);
        }
        using var stream = new MemoryStream();
        square.Save(stream, ImageFormat.Png);
        return stream.ToArray();
    }

    /// <summary>Steam puts a shortcut in the Start menu or on the desktop that names the game's own icon file.</summary>
    private static Bitmap? GameIcon(string url)
    {
        var roots = new[] { Environment.SpecialFolder.Programs, Environment.SpecialFolder.CommonPrograms, Environment.SpecialFolder.DesktopDirectory }
            .Select(Environment.GetFolderPath).Where(Directory.Exists);
        var options = new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true, MaxRecursionDepth = 3 };
        foreach (var shortcut in roots.SelectMany(r => Directory.EnumerateFiles(r, "*.url", options)))
        {
            var lines = File.ReadAllLines(shortcut);
            if (!lines.Any(l => l.Equals("URL=" + url, StringComparison.OrdinalIgnoreCase))) continue;
            var file = lines.FirstOrDefault(l => l.StartsWith("IconFile=", StringComparison.OrdinalIgnoreCase))?["IconFile=".Length..];
            if (file is null || !File.Exists(file) || !file.EndsWith(".ico", StringComparison.OrdinalIgnoreCase)) continue;
            using var icon = new Icon(file, 256, 256);
            return icon.ToBitmap();
        }
        return null;
    }

    [StructLayout(LayoutKind.Sequential)] private struct Size2 { public int Width, Height; }

    [StructLayout(LayoutKind.Sequential)]
    private struct Dib
    {
        public int Type, Width, Height, WidthBytes; public short Planes, BitsPixel; public IntPtr Bits;
    }

    [ComImport, Guid("bcc18b79-ba16-442f-80c4-8a59c30c463b"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IShellItemImageFactory { [PreserveSig] int GetImage(Size2 size, int flags, out IntPtr bitmap); }

    [DllImport("shell32.dll", CharSet = CharSet.Unicode, PreserveSig = false)]
    private static extern void SHCreateItemFromParsingName(string path, IntPtr context, [In] ref Guid id, out IShellItemImageFactory item);

    [DllImport("gdi32.dll")] private static extern int GetObject(IntPtr handle, int size, out Dib dib);
    [DllImport("gdi32.dll")] private static extern bool DeleteObject(IntPtr handle);

    /// <summary>The icon Windows itself shows, for programs, shortcuts and Store apps.</summary>
    private static Bitmap? ShellIcon(string target)
    {
        const int biggerSizeOk = 0x1, iconOnly = 0x4;
        var id = typeof(IShellItemImageFactory).GUID;
        SHCreateItemFromParsingName(target, IntPtr.Zero, ref id, out var factory);
        if (factory.GetImage(new Size2 { Width = 256, Height = 256 }, iconOnly | biggerSizeOk, out var handle) != 0) return null;
        try
        {
            if (GetObject(handle, Marshal.SizeOf<Dib>(), out var dib) == 0 || dib.BitsPixel != 32 || dib.Bits == IntPtr.Zero) return null;
            using var view = new Bitmap(dib.Width, dib.Height, dib.WidthBytes, PixelFormat.Format32bppPArgb, dib.Bits);
            var copy = new Bitmap(view);
            copy.RotateFlip(RotateFlipType.RotateNoneFlipY); // the shell stores these bottom row first
            return copy;
        }
        finally { DeleteObject(handle); Marshal.ReleaseComObject(factory); }
    }

    [GeneratedRegex("<link\\b[^>]*>", RegexOptions.IgnoreCase)] private static partial Regex LinkTag();
    [GeneratedRegex("\\b(rel|href)\\s*=\\s*[\"']([^\"']*)[\"']", RegexOptions.IgnoreCase)] private static partial Regex Attribute();

    /// <summary>Asks only the website itself, never a third-party icon service.</summary>
    private static Bitmap? SiteIcon(Uri page)
    {
        using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(8), MaxResponseContentBufferSize = 3_000_000 };
        http.DefaultRequestHeaders.UserAgent.ParseAdd("Mozilla/5.0 (Windows NT 10.0; Win64; x64) ORBIT");
        var candidates = new List<Uri> { new(page, "/apple-touch-icon.png"), new(page, "/favicon.ico") };
        try
        {
            foreach (Match tag in LinkTag().Matches(http.GetStringAsync(page).GetAwaiter().GetResult()))
            {
                var parts = Attribute().Matches(tag.Value).ToDictionary(m => m.Groups[1].Value.ToLowerInvariant(), m => m.Groups[2].Value);
                if (parts.GetValueOrDefault("rel")?.Contains("icon", StringComparison.OrdinalIgnoreCase) == true && parts.TryGetValue("href", out var href)
                    && Uri.TryCreate(page, System.Net.WebUtility.HtmlDecode(href), out var found) && found.Scheme is "http" or "https")
                    candidates.Insert(0, found);
            }
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException) { }

        Bitmap? best = null;
        foreach (var address in candidates.Distinct().Take(8))
        {
            try
            {
                var data = http.GetByteArrayAsync(address).GetAwaiter().GetResult();
                using var stream = new MemoryStream(data);
                Bitmap image;
                if (data is [0, 0, 1, 0, ..])
                {
                    using var icon = new Icon(stream, 256, 256);
                    image = icon.ToBitmap();
                }
                else { using var loaded = new Bitmap(stream); image = new Bitmap(loaded); }
                if (image.Width > (best?.Width ?? 0)) { best?.Dispose(); best = image; }
                else image.Dispose();
                if (best.Width >= Side) break;
            }
            catch (Exception e) when (e is HttpRequestException or TaskCanceledException or ArgumentException or ExternalException) { }
        }
        return best;
    }
}
