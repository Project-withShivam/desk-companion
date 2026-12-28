using System.Net;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using Orbit.Core;
using Orbit.Core.Claude;
using Orbit.Core.Deck;

namespace Orbit.Tests;

public sealed class ClaudeTests : IDisposable
{
    private sealed class Quiet : ILauncher, IScreen
    {
        public bool Locked { get; set; }
        public void Open(Key key) { }
        public void Screenshot() { }
    }

    private readonly string _dir = Directory.CreateTempSubdirectory("orbit-claude-").FullName;
    private readonly Log _log = new();
    private readonly Core.Claude.Monitor _monitor;

    public ClaudeTests()
    {
        var quiet = new Quiet();
        _monitor = new Core.Claude.Monitor(_dir, _log, quiet, quiet) { Watchers = () => 1 };
    }

    public void Dispose() => Directory.Delete(_dir, true);

    private static JsonElement Event(string name, object? extra = null)
    {
        var o = JsonSerializer.SerializeToNode(extra ?? new { })!.AsObject();
        (o["hook_event_name"], o["session_id"], o["cwd"]) = (name, "s1", @"C:\work\demo");
        return JsonDocument.Parse(o.ToJsonString()).RootElement.Clone();
    }

    private Task<string?> Send(string name, object? extra = null) => _monitor.Handle(Event(name, extra), default);

    private async Task<(Task<string?> Answer, Card Card)> Ask(string tool, object input)
    {
        var answer = Send("PermissionRequest", new { tool_name = tool, tool_input = input });
        await Task.Delay(20);
        return (answer, _monitor.Waiting().Single());
    }

    private static string Behavior(string? json) =>
        JsonNode.Parse(json!)!["hookSpecificOutput"]!["decision"]!["behavior"]!.GetValue<string>();

    [Theory]
    [InlineData("export API_KEY=abc123def456", "abc123def456")]
    [InlineData("curl -H \"Authorization: Bearer abcdefghijklmnop\" x", "abcdefghijklmnop")]
    [InlineData("git clone https://bob:hunter22@example.com/r.git", "hunter22")]
    [InlineData("{\"password\": \"correct-horse\"}", "correct-horse")]
    [InlineData("mysql --password s3cretpw", "s3cretpw")]
    public void Secrets_are_hidden(string text, string secret)
    {
        var (clean, hidden) = Secrets.Hide(text);
        Assert.True(hidden);
        Assert.DoesNotContain(secret, clean);
    }

    [Fact]
    public void Keys_that_announce_themselves_are_hidden()
    {
        // Built here so that no real-looking key sits in the source.
        foreach (var start in new[] { "sk-", "ghp_", "AIza" })
        {
            var made = start + new string('q', 36);
            Assert.DoesNotContain(made, Secrets.Hide($"echo {made}").Text);
        }
    }

    [Theory]
    [InlineData("npm run test:login")]
    [InlineData("var token = tokenizer.Next();")]
    [InlineData("echo $API_KEY")]
    public void Ordinary_text_is_left_alone(string text) => Assert.Equal((text, false), Secrets.Hide(text));

    [Fact]
    public async Task A_command_card_shows_Claudes_words_and_allows_only_when_told()
    {
        await Send("UserPromptSubmit", new { prompt = "run the tests" });
        await Send("MessageDisplay", new { message_id = "m1", delta = "I will run them.\n" });
        var (answer, card) = await Ask("Bash", new { command = "npm test" });
        Assert.Equal(("command", "npm test", "I will run them.\n", null, true), (card.Kind, card.Text, card.Message, card.Reason, card.Can));
        Assert.False(answer.IsCompleted);
        Assert.Null(_monitor.Answer(card.Id, "allow", null, null, null));
        Assert.Equal("allow", Behavior(await answer));
    }

    [Fact]
    public async Task Deny_carries_the_note()
    {
        var (answer, card) = await Ask("Bash", new { command = "rm x" });
        _monitor.Answer(card.Id, "deny", "keep that file", null, null);
        var output = await answer;
        Assert.Equal("deny", Behavior(output));
        Assert.Contains("keep that file", output);
    }

    [Fact]
    public async Task A_hidden_secret_must_be_approved_on_the_PC()
    {
        var (answer, card) = await Ask("Bash", new { command = "curl -u a https://x?api_key=abcdef123456" });
        Assert.False(card.Can);
        Assert.DoesNotContain("abcdef123456", card.Text);
        Assert.Equal("onpc", _monitor.Answer(card.Id, "allow", null, null, null));
        _monitor.Answer(card.Id, "pc", null, null, null);
        Assert.Null(await answer);
    }

    [Fact]
    public async Task Too_long_to_show_cannot_be_approved()
    {
        var (answer, card) = await Ask("Bash", new { command = new string('x', 40_000) });
        Assert.False(card.Can);
        _monitor.Release();
        Assert.Null(await answer);
    }

    [Fact]
    public async Task With_no_phone_nothing_waits()
    {
        _monitor.Watchers = () => 0;
        Assert.Null(await Send("PermissionRequest", new { tool_name = "Bash", tool_input = new { command = "ls" } }));
        Assert.Equal("pc", _monitor.Board().Sessions.Single().State);
    }

    [Fact]
    public async Task Answering_at_the_PC_clears_the_card()
    {
        var (answer, _) = await Ask("Bash", new { command = "ls" });
        await Send("PostToolUse", new { tool_name = "Bash", tool_input = new { command = "ls" }, tool_response = new { stdout = "a.txt" } });
        Assert.Null(await answer);
        Assert.Empty(_monitor.Waiting());
    }

    [Fact]
    public async Task Questions_need_every_answer_and_mark_only_Claudes_recommendation()
    {
        var input = new
        {
            questions = new[]
            {
                new { question = "Which?", header = "Pick", multiSelect = false, options = new[] { new { label = "A (Recommended)", description = "first" }, new { label = "B", description = "" } } },
                new { question = "Extras?", header = "More", multiSelect = true, options = new[] { new { label = "C", description = "" }, new { label = "D", description = "" } } },
            },
        };
        var (answer, card) = await Ask("AskUserQuestion", input);
        Assert.Equal([true, false], card.Questions![0].Options.Select(o => o.Recommended));
        Assert.Equal("answerall", _monitor.Answer(card.Id, "answer", null, new() { ["Which?"] = "B" }, null));
        Assert.Null(_monitor.Answer(card.Id, "answer", null, new() { ["Which?"] = "my own idea", ["Extras?"] = "C, D" }, null));
        var updated = JsonNode.Parse((await answer)!)!["hookSpecificOutput"]!["decision"]!["updatedInput"]!;
        Assert.Equal("my own idea", updated["answers"]!["Which?"]!.GetValue<string>());
        Assert.Equal(2, updated["questions"]!.AsArray().Count);
    }

    [Fact]
    public async Task A_plan_can_be_sent_back_with_changes()
    {
        var (answer, card) = await Ask("ExitPlanMode", new { plan = "1. Do it" });
        Assert.Equal(("plan", "1. Do it"), (card.Kind, card.Text));
        _monitor.Answer(card.Id, "changes", "add tests", null, null);
        var output = await answer;
        Assert.Equal("deny", Behavior(output));
        Assert.Contains("add tests", output);
    }

    [Fact]
    public void An_edit_shows_lines_added_and_removed()
    {
        var diff = Cards.Make("a.txt", "", "one\ntwo\nthree", "one\n2\nthree\nfour")!;
        Assert.Equal((2, 1), (diff.Added, diff.Removed));
        Assert.Equal(["  one", "- two", "+ 2", "  three", "+ four"], diff.Lines.Select(l => $"{l.Sign} {l.Text}"));
    }

    [Fact]
    public async Task The_PIN_is_checked_on_the_PC()
    {
        _monitor.Pin.Save("4321");
        var (answer, card) = await Ask("Bash", new { command = "ls" });
        Assert.Equal("pin", _monitor.Answer(card.Id, "allow", null, null, "0000"));
        Assert.False(answer.IsCompleted);
        Assert.Null(_monitor.Answer(card.Id, "allow", null, null, "4321"));
        Assert.Equal("allow", Behavior(await answer));
    }

    [Fact]
    public async Task The_feed_stays_out_of_files_and_the_log()
    {
        await Send("UserPromptSubmit", new { prompt = "my-private-request" });
        await Send("PreToolUse", new { tool_name = "Bash", tool_input = new { command = "echo my-private-command" } });
        var (answer, _) = await Ask("Bash", new { command = "echo my-private-command" });
        _monitor.Release();
        await answer;
        Assert.Equal(2, _monitor.Feed("s1").Length);
        Assert.DoesNotContain("my-private", string.Join('\n', _log.Lines()));
        Assert.All(Directory.GetFiles(_dir), f => Assert.DoesNotContain("my-private", File.ReadAllText(f)));
    }

    [Fact]
    public async Task The_hook_server_wants_the_secret()
    {
        using var server = new HookServer(_monitor, "right-key", 0);
        using var http = new HttpClient();
        async Task<HttpStatusCode> Post(string key)
        {
            var request = new HttpRequestMessage(HttpMethod.Post, $"http://127.0.0.1:{server.Port}{HookServer.Route}")
            { Content = new StringContent(Event("Stop").GetRawText(), Encoding.UTF8, "application/json") };
            request.Headers.Add(HookServer.Header, key);
            return (await http.SendAsync(request)).StatusCode;
        }
        Assert.Equal(HttpStatusCode.Forbidden, await Post("wrong"));
        Assert.Empty(_monitor.Board().Sessions);
        Assert.Equal(HttpStatusCode.OK, await Post("right-key"));
        Assert.Equal("done", _monitor.Board().Sessions.Single().State);
    }

    [Fact]
    public async Task With_ORBIT_closed_the_hook_says_nothing()
    {
        var output = new MemoryStream();
        await HookForwarder.Run(1, _dir, new MemoryStream("{}"u8.ToArray()), output);
        Assert.Equal(0, output.Length);
    }

    [Fact]
    public void Installing_keeps_other_settings_and_removing_puts_them_back()
    {
        var file = Path.Combine(_dir, "settings.json");
        const string original = """{"model":"x","hooks":{"PreToolUse":[{"matcher":"Bash","hooks":[{"type":"command","command":"rtk hook"}]}]}}""";
        File.WriteAllText(file, original);
        var setup = new HookSetup(file, @"C:\x\Orbit.exe", 47821, _dir);
        setup.Install();
        setup.Install();
        var json = JsonNode.Parse(File.ReadAllText(file))!;
        Assert.Equal(2, json["hooks"]!["PreToolUse"]!.AsArray().Count);
        Assert.Single(json["hooks"]!["PermissionRequest"]!.AsArray());
        Assert.True(setup.Installed);
        setup.Remove();
        Assert.True(JsonNode.DeepEquals(JsonNode.Parse(original), JsonNode.Parse(File.ReadAllText(file))));
    }
}
