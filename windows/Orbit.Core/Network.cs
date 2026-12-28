using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;

namespace Orbit.Core;

public static class Network
{
    /// <summary>IPv4 addresses of adapters that have a gateway (so virtual adapters are left out).</summary>
    public static IPAddress[] LocalAddresses() => NetworkInterface.GetAllNetworkInterfaces()
        .Where(n => n.OperationalStatus == OperationalStatus.Up)
        .Select(n => n.GetIPProperties())
        .Where(p => p.GatewayAddresses.Any(g => g.Address.AddressFamily == AddressFamily.InterNetwork
            && !g.Address.Equals(IPAddress.Any)))
        .SelectMany(p => p.UnicastAddresses)
        .Select(a => a.Address)
        .Where(a => a.AddressFamily == AddressFamily.InterNetwork)
        .Distinct()
        .ToArray();
}
