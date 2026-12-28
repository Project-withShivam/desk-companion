# ORBIT protocol, version 1

## Transport
- TCP port 47821, TLS 1.2 or newer. The PC uses a self-signed certificate.
  The phone accepts only the certificate whose SHA-256 (hex, of the DER bytes) equals the one in the pairing text.
- One JSON object per line (UTF-8, `\n`). Maximum line length 4096 bytes. One long-lived connection.
- Every message has `v` (protocol version, 1) and `t` (type).

## Pairing text (the QR code)
`orbit://pair?v=1&h=<ip>[,<ip>]&p=<tcp port>&u=<udp port>&fp=<sha256 hex>&c=<code>&id=<pc id>&n=<pc name>`

`c` is 128 random bits, works once and expires after 2 minutes. Ten wrong tries drop it.

## Messages
| Phone sends | PC answers |
|---|---|
| `pair` {code, name} | `paired` {deviceId, key, pcName} or `error` {reason: `bad_code`} |
| `hello` {deviceId, key} | `welcome` {pcName} or `error` {reason: `unpaired`} |
| `ping` {id} | `pong` {id, playing} |
| `pcStats` (only while Cockpit is in front, every 2 s) | `pcStats` {stats: numbers only; a missing one could not be read} |
| `action` {id, action} | `result` {id, ok, reason?} |

The first message must be `pair` or `hello`, within 10 seconds. After `paired` the same connection is signed in.
The PC closes a connection that is silent for 20 seconds. The phone pings every second while ORBIT is on screen.

Actions are fixed IDs: `test`, `open.vscode`, `open.chrome`, `open.steam`. The phone never sends commands or paths.

## Finding the PC again
UDP port 47822. The phone sends `find` {pcId} to the broadcast address; the PC with that ID answers
`here` {pcId, port}. The answer is only a hint: the TLS certificate check decides whether it is the right PC.
If broadcast gets no answer, the phone tries TCP port 47821 across its /24 subnet and the PC's last /24.

`playing` is true or false: whether Windows says any media is playing. No title, artist or app name is read or sent.
