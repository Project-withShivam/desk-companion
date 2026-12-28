using System.Net;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Text.Json;

namespace Orbit.Core;

public sealed record Device(string Id, string Name, string KeyHash, DateTime PairedAt);

/// <summary>Certificate and paired devices, kept in one DPAPI-protected file for the current Windows user.</summary>
public sealed class Store
{
    private sealed class State
    {
        public string PcId { get; set; } = "";
        public byte[] Pfx { get; set; } = [];
        public List<Device> Devices { get; set; } = [];
    }

    private readonly object _lock = new();
    private readonly string _path;
    private readonly State _state;

    public X509Certificate2 Certificate { get; }
    public string Fingerprint { get; }
    public string PcId => _state.PcId;

    public Store(string dir)
    {
        Directory.CreateDirectory(dir);
        _path = Path.Combine(dir, "state.bin");
        // A damaged file throws on purpose: silently making a new certificate would unpair every phone.
        _state = File.Exists(_path)
            ? JsonSerializer.Deserialize<State>(ProtectedData.Unprotect(File.ReadAllBytes(_path), null, DataProtectionScope.CurrentUser))!
            : Create();
        Certificate = X509CertificateLoader.LoadPkcs12(_state.Pfx, null, X509KeyStorageFlags.UserKeySet);
        Fingerprint = Convert.ToHexString(SHA256.HashData(Certificate.RawData)).ToLowerInvariant();
        Save();
    }

    private static State Create()
    {
        using var key = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        var request = new CertificateRequest("CN=ORBIT PC", key, HashAlgorithmName.SHA256);
        request.CertificateExtensions.Add(new X509KeyUsageExtension(X509KeyUsageFlags.DigitalSignature, false));
        request.CertificateExtensions.Add(new X509EnhancedKeyUsageExtension([new Oid("1.3.6.1.5.5.7.3.1")], false));
        using var cert = request.CreateSelfSigned(DateTimeOffset.UtcNow.AddDays(-2), DateTimeOffset.UtcNow.AddYears(20));
        return new State
        {
            PcId = Convert.ToHexString(RandomNumberGenerator.GetBytes(8)).ToLowerInvariant(),
            Pfx = cert.Export(X509ContentType.Pfx),
        };
    }

    private void Save()
    {
        var bytes = ProtectedData.Protect(JsonSerializer.SerializeToUtf8Bytes(_state), null, DataProtectionScope.CurrentUser);
        File.WriteAllBytes(_path + ".tmp", bytes);
        File.Move(_path + ".tmp", _path, true);
    }

    public Device[] Devices { get { lock (_lock) return [.. _state.Devices]; } }

    /// <summary>Adds a phone and returns its key. Only the hash of the key is stored.</summary>
    public (Device Device, string Key) AddDevice(string name)
    {
        var key = Base64Url(RandomNumberGenerator.GetBytes(32));
        var device = new Device(Base64Url(RandomNumberGenerator.GetBytes(9)), name, Hash(key), DateTime.Now);
        lock (_lock) { _state.Devices.Add(device); Save(); }
        return (device, key);
    }

    public Device? Authenticate(string? id, string? key)
    {
        if (id is null || key is null) return null;
        var hash = Encoding.ASCII.GetBytes(Hash(key));
        lock (_lock)
            return _state.Devices.FirstOrDefault(d => d.Id == id
                && CryptographicOperations.FixedTimeEquals(Encoding.ASCII.GetBytes(d.KeyHash), hash));
    }

    public void Remove(string id) { lock (_lock) { _state.Devices.RemoveAll(d => d.Id == id); Save(); } }

    private static string Hash(string key) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(key)));

    public static string Base64Url(byte[] bytes) => Convert.ToBase64String(bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');

    /// <summary>The text shown as a QR code.</summary>
    public string PairingText(IEnumerable<IPAddress> hosts, string code, string pcName, int tcp, int udp) =>
        $"orbit://pair?v={Protocol.Version}&h={string.Join(",", hosts)}&p={tcp}&u={udp}&fp={Fingerprint}&c={code}&id={PcId}&n={Uri.EscapeDataString(pcName)}";
}
