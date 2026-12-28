using System.Security.Cryptography;

namespace Orbit.Core.Claude;

/// <summary>Optional PIN for approvals, typed on the PC and checked on the PC. Only a salted hash is kept.</summary>
public sealed class Pin(string dir, Func<DateTimeOffset>? now = null)
{
    private readonly string _file = Path.Combine(dir, "claude.pin");
    private readonly Func<DateTimeOffset> _now = now ?? (() => DateTimeOffset.Now);
    private int _wrong;
    private DateTimeOffset _until;

    public bool Set => File.Exists(_file);

    public void Save(string pin)
    {
        if (pin.Length == 0) { File.Delete(_file); return; }
        var salt = RandomNumberGenerator.GetBytes(16);
        File.WriteAllBytes(_file, [.. salt, .. Hash(pin, salt)]);
        (_wrong, _until) = (0, default);
    }

    /// <summary>Null if the PIN is right or none is set, otherwise "pin" or "pinlocked".</summary>
    public string? Check(string? pin)
    {
        lock (_file)
        {
            if (!Set) return null;
            if (_now() < _until) return "pinlocked";
            var saved = File.ReadAllBytes(_file);
            if (pin is { Length: > 0 and < 32 } && CryptographicOperations.FixedTimeEquals(Hash(pin, saved[..16]), saved[16..]))
            {
                _wrong = 0;
                return null;
            }
            if (++_wrong < 5) return "pin";
            (_wrong, _until) = (0, _now().AddMinutes(5));
            return "pinlocked";
        }
    }

    private static byte[] Hash(string pin, byte[] salt) => Rfc2898DeriveBytes.Pbkdf2(pin, salt, 200_000, HashAlgorithmName.SHA256, 32);
}
