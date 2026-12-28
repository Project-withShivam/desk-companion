# Discover messages (protocol version 1)

Only after `hello` or `pair`.

Phone to PC:
- `{"t":"discover","id":n}`: send me the lists. The PC fetches only if its copy is old.
  With `"force":true` (the Refresh button) it fetches now, at most once a minute; arXiv keeps its own schedule.
- `{"t":"openItem","id":n,"cid":"<item id>"}`: open this item on the PC.

PC to phone:
- `{"t":"discover","id":n,"lists":[{"name":"india|ai|games","updated":<unix s>,"failed":false,"items":[{"id","title","source","time","link","ends"}]}]}`
- `{"t":"result","id":n,"ok":bool,"reason":"locked|gone|failed"}`

The phone sends an item ID only. The PC opens the https link it holds for that ID. The link is also
sent to the phone so that "Open on phone" works.

## Cricket
The `discover` reply also carries `"cricket":{"updated","needsKey","problem","matches":[...]}`.
Source: CricketData `cricScore`, with the user's own key, typed into the PC app and stored with DPAPI.
One request per Refresh (at most one in 30 s), 90 a day; by itself only every 6 hours and once when an
India match begins.

## Sources (terms read 24 December 2026)
| List | Source | Why it is allowed | Fetched at most every |
|---|---|---|---|
| India | Google News, India section feed | The feed's notice allows a personal feed reader, non-commercial | 20 min |
| AI | Google News search feed | Same notice | 30 min |
| AI, at most 2 of 10 | arXiv API | API terms allow personal use | 12 h (limit: 1 request per 3 s) |
| Free games | GamerPower API | Free with a credit and link to GamerPower.com | 1 h |

Google's general terms forbid automated access against robots.txt, and news.google.com's robots.txt
disallows the feed paths to crawlers. ORBIT relies on the feed's own personal-reader notice.

Left out: OpenAI, Google, DeepMind and Hugging Face blogs (their terms do not say this is allowed),
and Microsoft Research (its terms forbid copying and displaying).
