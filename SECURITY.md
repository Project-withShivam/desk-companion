# Security

## What a paired phone can do
Press the deck keys (open apps, sites, folders), control volume and media, lock, restart or shut down
the PC, and, if you install the hooks, answer Claude Code's permission questions.
**Treat a paired phone like a key to your PC.** Keep a screen lock on it. If it is lost, open Puffy on
the PC and press **Remove selected phone**. An **Approval PIN** can be set for Claude answers.

## How it is protected
- The connection is TLS; the phone accepts only the certificate from your own QR code.
- A pairing code works once and lasts 2 minutes. The PC stores only a hash of each phone's key.
- The phone sends IDs, never commands or paths. New keys must be approved on the PC.
- Claude Code hooks talk to the PC app on 127.0.0.1 only.
- Keys and tokens that look like secrets are hidden before text goes to the phone. This works by
  pattern and cannot catch every secret.

## What leaves your devices
Your city's position goes to Open-Meteo for weather. The PC fetches Google News, arXiv, GamerPower and,
with your key, CricketData. Nothing is sent to the authors of Puffy.

## Limits
Made for a trusted home network. Do not forward its ports to the internet.

## Reporting a problem
Use GitHub's private vulnerability reporting (the Security tab) rather than a public issue.
