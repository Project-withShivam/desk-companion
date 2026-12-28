using System.Text.RegularExpressions;

namespace Orbit.Core.Claude;

/// <summary>
/// Hides things that look like keys, passwords and tokens before text leaves the PC. It works from patterns, so it
/// catches the common shapes and cannot promise to catch every secret.
/// </summary>
public static partial class Secrets
{
    public const string Mark = "[hidden]";

    public static (string Text, bool Hidden) Hide(string text)
    {
        var hidden = false;
        string Cut(Match m)
        {
            hidden = true;
            var secret = m.Groups["s"];
            return secret.Success ? m.Value[..(secret.Index - m.Index)] + Mark + m.Value[(secret.Index - m.Index + secret.Length)..] : Mark;
        }
        foreach (var pattern in new[] { PrivateKey(), KnownShape(), Bearer(), UrlPassword(), Assigned(), Flag() })
            text = pattern.Replace(text, Cut);
        return (text, hidden);
    }

    [GeneratedRegex(@"-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]*?(-----END [A-Z ]*PRIVATE KEY-----|\z)")]
    private static partial Regex PrivateKey();

    // Keys that announce themselves: AI services, GitHub, AWS, Google, Slack, Stripe, npm, and JSON web tokens.
    [GeneratedRegex(@"\b(sk-[A-Za-z0-9_\-]{16,}|gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_\-]{30,}|xox[abprs]-[A-Za-z0-9\-]{10,}|[rs]k_(live|test)_[A-Za-z0-9]{16,}|npm_[A-Za-z0-9]{30,}|hf_[A-Za-z0-9]{30,}|gsk_[A-Za-z0-9]{30,}|eyJ[A-Za-z0-9_\-]{8,}\.[A-Za-z0-9_\-]{8,}\.[A-Za-z0-9_\-]{8,})")]
    private static partial Regex KnownShape();

    [GeneratedRegex(@"(?i)\b(bearer|basic)\s+(?<s>[A-Za-z0-9._\-+/=]{12,})")]
    private static partial Regex Bearer();

    [GeneratedRegex(@"://[^/\s:@'""]+:(?<s>[^/\s@'""]+)@")]
    private static partial Regex UrlPassword();

    // password=..., API_KEY: ..., "client_secret": "...". Values that are clearly code or a variable are left alone.
    [GeneratedRegex(@"(?i)(password|passwd|pwd|secret|token|api[_\-]?key|access[_\-]?key|private[_\-]?key|authorization)[A-Za-z0-9_\-]*[""']?\s*(=|:)\s*[""']?(?<s>(?!bearer\b|basic\b|\[hidden\])[^\s""'$<{()\[,;&]{6,})(?![^\s""';,&}\]])")]
    private static partial Regex Assigned();

    [GeneratedRegex(@"(?i)--(password|token|secret|api[_\-]?key)[ =][""']?(?<s>(?!\[hidden\])[^\s""'$<{]{4,})")]
    private static partial Regex Flag();
}
