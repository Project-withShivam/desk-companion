using System.Text.Json;
using System.Text.Json.Serialization;

namespace Orbit.Core;

public static class Protocol
{
    public const int Version = 1;
    public const int TcpPort = 47821;
    public const int UdpPort = 47822;
    public const int MaxLine = 4096;

    public static readonly JsonSerializerOptions Json = new()
    {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull,
    };
}

/// <summary>Every field a message can carry (see protocol/PROTOCOL.md). Never log a whole message.</summary>
public sealed class Message
{
    public int V { get; set; } = Protocol.Version;
    public string T { get; set; } = "";
    public long? Id { get; set; }
    public string? Code { get; set; }
    public string? Name { get; set; }
    public string? DeviceId { get; set; }
    public string? Key { get; set; }
    public string? PcName { get; set; }
    public string? PcId { get; set; }
    public string? Action { get; set; }
    public bool? Ok { get; set; }
    public string? Reason { get; set; }
    public int? Port { get; set; }
    public string? KeyId { get; set; }
    public string? Op { get; set; }
    public string? Color { get; set; }
    public int? Index { get; set; }
    public string? Page { get; set; }
    public string? Cid { get; set; }
    public string? Token { get; set; }
    public string? Art { get; set; }
    public List<Deck.Step>? Steps { get; set; }
    public string? Data { get; set; }
    public int? Volume { get; set; }
    public bool? Muted { get; set; }
    public bool? Locked { get; set; }
    public bool? CanUndo { get; set; }
    public bool? Playing { get; set; }
    public PcStats? Stats { get; set; }
    public Deck.PhoneKey[]? Keys { get; set; }
    public Deck.CatalogEntry[]? Items { get; set; }
    public Discover.StoryList[]? Lists { get; set; }
    public bool? Force { get; set; }
    public Discover.CricketBoard? Cricket { get; set; }
    // Claude Code
    public string? Session { get; set; }
    public long? Item { get; set; }
    public string? Card { get; set; }
    public string? Choice { get; set; }
    public string? Note { get; set; }
    public string? Pin { get; set; }
    public string? Folder { get; set; }
    public string? Text { get; set; }
    public Dictionary<string, string>? Answers { get; set; }
    public Claude.Board? Board { get; set; }
    public Claude.Card? Ask { get; set; }
    public Claude.FeedItem[]? Feed { get; set; }

    public static Message? Parse(string text)
    {
        try { return JsonSerializer.Deserialize<Message>(text, Protocol.Json); }
        catch (JsonException) { return null; }
    }

    public string ToJson() => JsonSerializer.Serialize(this, Protocol.Json);
}
