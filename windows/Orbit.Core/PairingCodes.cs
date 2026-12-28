using System.Security.Cryptography;
using System.Text;

namespace Orbit.Core;

/// <summary>One short-lived, single-use pairing code at a time.</summary>
public sealed class PairingCodes(Func<DateTime>? clock = null)
{
    public static readonly TimeSpan Lifetime = TimeSpan.FromMinutes(2);
    public const int MaxFailures = 10;

    private readonly Func<DateTime> _now = clock ?? (() => DateTime.UtcNow);
    private readonly object _lock = new();
    private byte[]? _code;
    private DateTime _expires;
    private int _failures;

    public string Start()
    {
        var code = Store.Base64Url(RandomNumberGenerator.GetBytes(16));
        lock (_lock) { _code = Encoding.UTF8.GetBytes(code); _expires = _now() + Lifetime; _failures = 0; }
        return code;
    }

    public void Cancel() { lock (_lock) _code = null; }

    public bool Claim(string? code)
    {
        lock (_lock)
        {
            if (_code is null || string.IsNullOrEmpty(code)) return false;
            if (_now() > _expires) { _code = null; return false; }
            if (!CryptographicOperations.FixedTimeEquals(Encoding.UTF8.GetBytes(code), _code))
            {
                if (++_failures >= MaxFailures) _code = null;
                return false;
            }
            _code = null;
            return true;
        }
    }
}
