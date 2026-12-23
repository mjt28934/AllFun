# Lorebox plugins

A **Lorebox plugin** is any small HTTP server that speaks the JSON protocol on this page.
Install one by pasting its address in Lorebox under **Add-ons** on the bottom dock. Once installed, its titles show up on Home as a shelf, and the plugin is a source under All sources with its own sections, search, series pages, chapters and
readers — exactly like the built-in catalogs.

Lorebox does not ship scrapers for manga aggregators or streaming sites and does not
include any third-party ones. A plugin is something *you* choose to run: your own server,
a Raspberry Pi on your LAN, a service you have an account with, or anything whose API you
are allowed to use. Please respect the sites and laws that apply to you.

- Protocol version: 1 (Lorebox 2.0)
- Reference implementation: [`plugins/example_lorebox_plugin.py`](../plugins/example_lorebox_plugin.py) — Python standard library only, no dependencies

---

## 1. Installing a plugin

Tap **Add-ons** on the bottom dock and enter the plugin's address, for example:

| Where the plugin runs | Address to enter |
| --- | --- |
| Android emulator, plugin on the same computer | `http://10.0.2.2:8765` |
| Phone on the same Wi-Fi, plugin on your computer | `http://<computer's LAN IP>:8765` |
| Any device, with `adb reverse tcp:8765 tcp:8765` | `http://127.0.0.1:8765` |
| Server on the internet | `https://plugins.example.com/my-plugin` |

A full manifest URL (`…/manifest.json`) is also accepted and trimmed to the base address.
Lorebox fetches `manifest.json` immediately, so a wrong address or a bad manifest shows an
error right away. `http://` (plain, unencrypted) is allowed so LAN servers work without
certificates.

The source id inside Lorebox is `plugin:<manifest id>`. Installing a plugin with an id that
is already present replaces it. Removing an add-on keeps your follows and history; reading
offline downloads still works, but the plugin's pages can't be fetched.

> **How add-ons are recognised.** Lorebox fetches `{address}/manifest.json`. If it has a
> `kind` of `comic`, `novel` or `film` it is treated as a Lorebox plugin (this document).
> Otherwise, if it has `types`, `catalogs` or `resources`, it is treated as a Stremio
> add-on. Anything else is rejected with an explanation.

---

## 2. Manifest — `GET {base}/manifest.json`

```json
{
  "id": "demo-comics",
  "name": "Lorebox Demo Comics",
  "kind": "comic",
  "version": "1.0.0",
  "description": "A tiny example catalog served by the example plugin.",
  "sections": [
    { "id": "popular", "label": "Popular" },
    { "id": "latest", "label": "Latest" }
  ],
  "capabilities": ["browse", "search", "comic"]
}
```

| Field | Required | Notes |
| --- | --- | --- |
| `id` | yes | Short slug, unique per plugin. Used as the source id `plugin:<id>`. |
| `kind` | yes | `comic`, `novel` or `film` (case-insensitive). Decides which shelf and reader the source uses. **A plugin serves one kind.** |
| `name` | no | Shown in the UI. Defaults to the `id`. Max 600 characters of description are kept. |
| `version` | no | Free-form string, e.g. `1.0.0`. Shown in Add-ons. |
| `description` | no | One or two sentences shown in Add-ons and All sources. HTML tags are stripped. |
| `sections` | no | `[{ "id": "…", "label": "…" }]` — the browse tabs for this source. `label` defaults to the id. When omitted, Lorebox offers *Popular* (`popular`) and *Latest* (`latest`). |
| `capabilities` | no | List of strings for documentation; not enforced. |

A manifest without an `id`, or with a `kind` other than comic/novel/film, is rejected.

---

## 3. The Series object

Used by lists and inside series detail.

```json
{
  "id": "starling",
  "title": "Starling & the Lantern",
  "cover": "/art/starling/cover.png",
  "author": "Demo Studio",
  "subtitle": "A night courier and a stubborn little light",
  "description": "Starling carries letters across the rooftops…"
}
```

| Field | Required | Notes |
| --- | --- | --- |
| `id` | yes | Unique within the plugin. Sent back to you URL-encoded in later requests. Items with a blank id are skipped in lists. |
| `title` | no | Defaults to `Untitled`. |
| `cover` / `coverUrl` | no | `cover` wins. An absolute `http(s)://` URL, a root-relative `/path`, a path relative to the plugin base, or a `data:` URI. Covers are loaded by the app's image loader **without custom headers**, so they must be reachable as-is. Omit to let Lorebox draw its own cover. |
| `author` | no | Shown on cards and the series page. |
| `subtitle` | no | Short card line, e.g. a status or year. HTML stripped, max 120 characters. |
| `description` | no | Plain text. HTML stripped; max 400 characters in lists, 1400 on the series page. |

---

## 4. Endpoints

All responses are JSON, UTF-8 (`Content-Type: application/json`). Lorebox URL-encodes every
query value and path segment it sends, so ids may contain spaces, `:` or non-ASCII characters.
`page` always starts at **1**.

Error handling is automatic: a non-2xx status becomes a readable message for the user (404
"not found", 403 "refused access", 429 "rate limit", 5xx "having trouble", and so on), and a
body that isn't valid JSON becomes "The server sent a response Lorebox couldn't read."

### 4.1 Browse — `GET {base}/browse?section={sectionId}&page={n}`

Returns one page of a section from the manifest.

```json
{
  "items": [
    { "id": "starling", "title": "Starling & the Lantern", "cover": "/art/starling/cover.png" },
    { "id": "paper-moons", "title": "Paper Moons" }
  ],
  "hasMore": false
}
```

- `items` (or the alias `results`): array of [Series](#3-the-series-object).
- `hasMore`: `true` when another page may exist. The app loads the next page as the user
  nears the bottom. `hasMore` is ignored (treated as `false`) when a page has no items, so
  you can't cause an endless scroll.

### 4.2 Search — `GET {base}/search?q={query}&page={n}`

Same response shape as browse. Lorebox trims the query and **never calls this endpoint with
a blank query**, and its global search only starts once two characters are typed.
Global search asks every installed source at once: if one source fails the others still
list their results, and the failures are counted in a small note under the results.

### 4.3 Series detail — `GET {base}/series/{seriesId}`

```json
{
  "series": {
    "id": "starling",
    "title": "Starling & the Lantern",
    "cover": "/art/starling/cover.png",
    "description": "Starling carries letters across the rooftops of a city…"
  },
  "description": "Starling carries letters across the rooftops of a city…",
  "author": "Demo Studio",
  "artist": "Demo Studio",
  "status": "Ongoing",
  "year": "2026",
  "genres": ["Adventure", "Slice of life"],
  "chapters": [
    { "id": "ch-1", "title": "The Rooftop Post", "number": "1", "group": "Demo Scan", "pages": 5, "publishedAt": 1767225600000 },
    { "id": "ch-2", "title": "A Light That Follows", "number": "2", "group": "Demo Scan", "pages": 5, "publishedAt": 1767312000000 }
  ]
}
```

**Two accepted shapes.** The example above is *nested*: series fields inside `series`, and
series-level metadata (`author`, `artist`, `status`, `year`, `genres`, `description`) at the
top level. A *flat* response is also fine — put every series field at the top level and skip
the `series` object. Lorebox reads each metadata field from the top level first and falls
back to the `series` object. If the series object has no `id`, the id from the request is used.

| Field | Notes |
| --- | --- |
| `description` | HTML stripped, up to 1400 characters. |
| `author`, `artist` | Display strings. |
| `status` | Free text, e.g. `Ongoing`, `Complete`, `Film`. |
| `year` | Four-digit year as a string. |
| `genres` | Array of strings, or a comma-separated string. Trimmed, blanks dropped. |
| `chapters` | Array of chapter objects, in **reading/watching order**. |

Each chapter object:

| Field | Required | Notes |
| --- | --- | --- |
| `id` | yes | Sent back as `chapter=` when the chapter is opened. Entries without an id are skipped. |
| `title` | no | Defaults to `Chapter N` (1-based position). |
| `number` | no | Short label such as `12` or `S1E3`, shown beside the title. |
| `group` | no | Scan group, season, or air date. Shown as a small tag. |
| `pages` | no | Page count for comics (informational). |
| `publishedAt` | no | Epoch **milliseconds**. Drives "Updates" ordering for followed series. |
| `durationSec` | no | Video length in **seconds**, for films/shows. |

---

### 4.4 Chapter content — `GET {base}/chapter?series={seriesId}&chapter={chapterId}`

Returns what to open for one chapter. The `type` field chooses one of three shapes.

#### Comic — `type: "comic"`

```json
{
  "type": "comic",
  "pages": [
    "/art/starling/ch-1/1.png",
    { "url": "https://cdn.example/page-2.jpg", "headers": { "Referer": "https://example.com/" } },
    { "url": "/art/starling/ch-1/3.png" }
  ]
}
```

- Each entry is either a URL string or `{ "url": "…", "headers": { … } }`.
- Relative URLs are resolved against the plugin base (`/art/x.png` → `{base}/art/x.png`,
  `art/x.png` → `{base}/art/x.png`); absolute `http(s)://` URLs are used as-is (so pages may
  live on a CDN).
- `headers` (optional) are sent when the page image is fetched — useful for `Referer` or an
  auth token. Covers do **not** get these headers; page images do.
- Blank or non-string/non-object entries and objects without a `url` are skipped.
- No usable pages → the user sees "This chapter has no pages."

#### Novel — `type: "novel"`

```json
{
  "type": "novel",
  "chapters": [
    { "title": "Chapter One — Low Tide", "text": "First paragraph.\n\nSecond paragraph." },
    { "title": "Chapter One — Part Two", "text": "More text…" }
  ]
}
```

Or a single part without the array:

```json
{ "type": "novel", "title": "Chapter One", "text": "First paragraph.\n\nSecond paragraph." }
```

- `chapters` is an array of parts shown inside the novel reader (use it for a chapter split
  into multiple parts or a whole book). Each part needs non-blank `text`; `title` defaults
  to `Chapter N` (or `Chapter` in the single-part form).
- Text is used as-is (HTML is **not** stripped), with CRLF normalised. If the text already
  contains blank lines those are the paragraph breaks. If it contains **no blank lines**,
  every single newline is turned into a paragraph break, so plain "one line per paragraph"
  text also reads well.
- No readable text → "This chapter has no readable text."

#### Stream — `type: "stream"` (aliases: `film`, `video`)

```json
{
  "type": "stream",
  "streams": [
    {
      "url": "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
      "label": "HLS stream",
      "detail": "Adaptive quality test stream",
      "headers": { "Referer": "https://example.com/" }
    },
    { "url": "https://cdn.example/movie-1080.mp4", "label": "1080p" },
    { "externalUrl": "https://example.com/watch/123", "label": "Official page", "detail": "Opens on the web" },
    { "url": "https://cdn.example/locked.mp4", "label": "Members only", "unsupportedReason": "Needs a subscription" }
  ]
}
```

A single top-level stream object works too: `{ "type": "film", "url": "…", "label": "…" }`.
A `streams` array with at least one object takes precedence over top-level fields.

| Field | Notes |
| --- | --- |
| `url` | A direct video file (MP4/MKV/WebM…) or an HLS playlist (`.m3u8`). Absolute, or relative to the plugin base. This is what the built-in player plays. |
| `headers` | Optional headers sent with the video request (e.g. `Referer`, `Authorization`). |
| `label` | Title of the row in the stream picker. Defaults to `Stream`. |
| `detail` | One short line of context (quality, size, language), max 160 characters. |
| `externalUrl` | A web page that plays the video itself. Shown as a row with **Open**, which hands the link to the browser. Used when there is no `url`. |
| `unsupportedReason` | Shown as a greyed-out row explaining why it can't play (e.g. DRM, login required). |

Row behaviour, in order:

1. `url` present and no `unsupportedReason` → **playable** row, played in the app's player.
2. otherwise `externalUrl` present → **Open** row (browser). If no `unsupportedReason` was
   given it reads "Opens in your browser".
3. otherwise → greyed-out unsupported row.

If no streams survive at all → "This source returned no stream for that video." Lorebox
plays direct HTTP(S) and HLS links only; it never handles torrents or DRM, and it does not
proxy or bypass anything — the request goes straight from the device to the URL you return.

---

## 5. Reading the example plugin

[`plugins/example_lorebox_plugin.py`](../plugins/example_lorebox_plugin.py) implements every
endpoint above in one file with no dependencies. Start it and add it as an add-on:

```powershell
python plugins/example_lorebox_plugin.py                         # comics on port 8765
python plugins/example_lorebox_plugin.py --kind novel --port 8766
python plugins/example_lorebox_plugin.py --kind film  --port 8767
```

Each mode has its own manifest id (`demo-comics`, `demo-novels`, `demo-films`), so you can
run all three at once and install all three:

| Kind | Address from the Android emulator | What it serves |
| --- | --- | --- |
| comic | `http://10.0.2.2:8765` | Two demo series; pages are PNGs drawn on the fly by the plugin (`/art/…`). |
| novel | `http://10.0.2.2:8766` | Two short original stories with multi-paragraph chapters. |
| film | `http://10.0.2.2:8767` | Two Blender open movies as public HLS test streams, plus an "official page" browser link. |

From a physical phone use `http://<your computer's Wi-Fi address>:<port>` (allow Python
through the firewall the first time), or run `adb reverse tcp:8765 tcp:8765` (one per port)
and use `http://127.0.0.1:8765`.

The example's demo comic art, story text and public stream links are placeholders — copy
the file and replace the `COMICS` / `NOVELS` / `FILMS` tables (and the handler functions if
you need paging or live fetching) to serve your own content.

---

## 6. Checklist for a new plugin

1. `GET /manifest.json` returns an object with `id` and `kind` (`comic`, `novel` or `film`).
2. `GET /browse?section=&page=` and `GET /search?q=&page=` return `{"items": [...], "hasMore": bool}`.
3. `GET /series/{id}` returns the series fields and an ordered `chapters` array, each with an `id`.
4. `GET /chapter?series=&chapter=` returns `type` plus `pages` / `chapters` / `streams` as above.
5. Every URL the plugin hands out is reachable from the **device**, not just from the computer the plugin runs on.
6. `/art/...` style sub-resources answer fast and are cacheable — the app re-requests pages when a chapter is reopened unless it was downloaded.
7. Respond with proper status codes (404 for unknown ids) so users get clear messages.
