using Windows.Media.Control;

namespace Orbit.Core;

/// <summary>Whether Windows says something is playing. Titles, artists and app names are never read.</summary>
public sealed class MediaStatus
{
    private readonly Task<GlobalSystemMediaTransportControlsSessionManager> _manager =
        GlobalSystemMediaTransportControlsSessionManager.RequestAsync().AsTask();

    public bool Playing()
    {
        try
        {
            return _manager.IsCompletedSuccessfully && _manager.Result.GetSessions()
                .Any(s => s.GetPlaybackInfo().PlaybackStatus == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing);
        }
        // A player that closes while it is being asked throws; that only means it is not playing.
        catch (Exception) { return false; }
    }
}
