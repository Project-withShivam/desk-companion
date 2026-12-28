# Claude Code monitor

## Hooks (PC only)
`Install hooks` in the PC app adds command hooks to `~/.claude/settings.json` (a copy is kept as `.orbit-backup`):
UserPromptSubmit, PreToolUse, PostToolUse, PostToolUseFailure, PermissionRequest (130 s), MessageDisplay, Stop,
StopFailure, Interrupt, SessionEnd. Each runs `Orbit.exe --orbit-hook <app port> <data folder>`, which posts the event
to 127.0.0.1:<app port + 2> with a secret from the data folder. If ORBIT is closed it exits silently. (HTTP hooks were
tried: with ORBIT closed, Claude Code printed connection errors and waited about 2 s for each.)
The terminal shows its normal prompt while the phone is asked; the first answer wins. After 2 minutes, "Answer on PC",
or no connected phone, the hook returns nothing. No answer never means Allow.

## Phone to PC
| Phone sends | PC answers |
|---|---|
| `claude` | `claudeCard` {ask} for each waiting card, then `claude` {board}; both again on every change |
| `claudeWatch` {session} | `claudeFeed` {session, feed}, again on every change |
| `claudeFull` {session, item} | `claudeText` {text}; item 0 is the final summary |
| `claudeAnswer` {card, choice, note?, answers?, pin?} | `result`; choice: allow, deny, approve, changes, answer, pc |
| `claudeNew` {folder} | `result`; only a folder added in the PC window, by ID |

The feed and cards are held in memory only, never logged or saved. Keys, passwords and tokens are hidden by pattern
(not every secret can be recognised); a card with a hidden part, or too long to show in full, cannot be approved
from the phone. The optional PIN is set on the PC and checked there.
