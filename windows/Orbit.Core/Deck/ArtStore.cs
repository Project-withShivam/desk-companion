using System.Buffers.Binary;
using System.Security.Cryptography;

namespace Orbit.Core.Deck;

/// <summary>Key logos: small PNG files named by their own hash.</summary>
public sealed class ArtStore(string dir)
{
    public const int MaxBytes = 96 * 1024, MaxSide = 256;
    private readonly string _dir = Path.Combine(dir, "art");

    public static bool IsSmallPng(byte[] data) =>
        data.Length is > 24 and <= MaxBytes && data.AsSpan(0, 8).SequenceEqual<byte>([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])
        && BinaryPrimitives.ReadUInt32BigEndian(data.AsSpan(16)) is >= 1 and <= MaxSide
        && BinaryPrimitives.ReadUInt32BigEndian(data.AsSpan(20)) is >= 1 and <= MaxSide;

    public string? Save(byte[]? data)
    {
        if (data is null || !IsSmallPng(data)) return null;
        var hash = Convert.ToHexString(SHA256.HashData(data))[..16].ToLowerInvariant();
        Directory.CreateDirectory(_dir);
        File.WriteAllBytes(Path.Combine(_dir, hash + ".png"), data);
        return hash;
    }

    public byte[]? Read(string? hash)
    {
        if (hash is not { Length: 16 } || !hash.All(char.IsAsciiHexDigitLower)) return null;
        var path = Path.Combine(_dir, hash + ".png");
        return File.Exists(path) ? File.ReadAllBytes(path) : null;
    }
}
