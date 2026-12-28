# Deck messages (added in step 2; protocol version stays 1)

Old phones and old PCs ignore these. Phone to PC lines stay under 4096 bytes; PC to phone lines under 256 KB.
The phone sends key IDs and catalog IDs only, never a command or a path.

| Phone sends | PC answers |
|---|---|
| `getDeck` | `deck` {keys, volume, muted, locked, canUndo}; also pushed when the key list changes |
| `press` {id, keyId} | `result` {ok, reason?, token?}; reason `confirm` for shut down and restart |
| `confirm` {id, token} | `result`; the token works once, for 10 s, on the connection that asked |
| `cancelPower` {id} | `result` |
| `control` {id, action: volUp, volDown, mute, playPause} | `result` {volume, muted} |
| `edit` {id, op: rename, recolor, move, remove, undo, keyId, name?, color?, index?} | `result` |
| `catalog` {id} | `catalog` {id, items: cid, name, kind} |
| `add` {id, cid, page} | `result` after Allow or Deny on the PC |
| `web` {id, page} | `result` after the website is chosen and allowed on the PC |
| `setSteps` {id, keyId, steps: keyId, volume or top="games"} | `result` after Allow or Deny on the PC; at most 8 steps |
| `editMacro` {id, keyId} | `result`; the steps are edited on the PC |

While `getDeck` is active, each `pong` also carries volume, muted and locked.
When the PC is locked, nothing is opened (reason `locked`); volume and play/pause still work.

## Logos
Each key may carry `art`, a 16-digit hash. The phone sends `art` {art} and gets `art` {art, data: base64 PNG}.
`setArt` {id, keyId, data} sets a logo chosen on the phone (PNG, at most 256 x 256 and 96 KB); empty data goes back to the normal logo.
A signed-in phone may send lines up to 140 KB for this; before signing in the limit stays 4 KB.
The Home keys are Deck keys chosen on the phone; the phone keeps only their IDs.
The PC takes logos from the installed app or game, and website icons from that website only.

`closetabs` keys: `press` answers `confirm` with a token, as shut down does; `confirm` then asks every open window on the PC to close, as its X button would (not the desktop, the taskbar or ORBIT). Unsaved work may still be asked about. Refused while the PC is locked. Debug builds only log it.
