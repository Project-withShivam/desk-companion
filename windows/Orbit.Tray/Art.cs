namespace Orbit.Tray;

/// <summary>Puffy's face, as built into the program file.</summary>
internal static class Art
{
    public static readonly Icon Icon = Icon.ExtractAssociatedIcon(Environment.ProcessPath!) ?? SystemIcons.Application;
}
