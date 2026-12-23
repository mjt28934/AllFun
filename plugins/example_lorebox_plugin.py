#!/usr/bin/env python3
"""Lorebox example plugin: a tiny, dependency-free demo of the Lorebox plugin protocol.

Run it on your computer, then add it in Lorebox under Explore > Add-ons:

    python plugins/example_lorebox_plugin.py                        # comics on port 8765
    python plugins/example_lorebox_plugin.py --kind novel --port 8766
    python plugins/example_lorebox_plugin.py --kind film  --port 8767

Addresses to enter in the app (one per running mode; each mode has its own plugin id):

    Android emulator : http://10.0.2.2:<port>
    Phone on Wi-Fi   : http://<your computer's Wi-Fi address>:<port>
    adb reverse      : http://127.0.0.1:<port>   (after `adb reverse tcp:<port> tcp:<port>`)

The plugin serves only its own demo content: PNG comic pages drawn procedurally by this
file, short original demo stories, and links to two public open-movie HLS test streams.
The full protocol is described in docs/PLUGINS.md. Copy this file and swap the COMICS /
NOVELS / FILMS tables for your own data to serve your own catalog.
"""

import argparse
import json
import math
import random
import struct
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, unquote, urlparse

VERSION = "1.0.0"
PAGE_SIZE = 12
# 2026-01-01T00:00:00Z in milliseconds; each chapter in a series is one day apart.
BASE_TIME_MS = 1767225600000

# --------------------------------------------------------------------------------------
# Demo content
# --------------------------------------------------------------------------------------

COMICS = [
    {
        "id": "starling",
        "title": "Starling & the Lantern",
        "author": "Demo Studio",
        "subtitle": "A night courier and a stubborn little light",
        "description": (
            "Starling carries letters across the rooftops of a city that never quite sleeps. "
            "One stormy evening a lantern starts following her home, and it has opinions."
        ),
        "status": "Ongoing",
        "year": "2026",
        "genres": ["Adventure", "Slice of life"],
        "accent": (255, 107, 74),
        "chapters": [
            {"id": "ch-1", "title": "The Rooftop Post", "number": "1", "group": "Demo Scan", "pages": 5},
            {"id": "ch-2", "title": "A Light That Follows", "number": "2", "group": "Demo Scan", "pages": 5},
            {"id": "ch-3", "title": "Rain on the Tiles", "number": "3", "group": "Demo Scan", "pages": 6},
        ],
    },
    {
        "id": "paper-moons",
        "title": "Paper Moons",
        "author": "Ivy Marlow",
        "subtitle": "Quiet short stories in four panels",
        "description": (
            "A nearly wordless anthology of small evenings: a bus stop at nine, a bakery "
            "window, and a cat that always knows when the kettle boils."
        ),
        "status": "Complete",
        "year": "2025",
        "genres": ["Slice of life"],
        "accent": (122, 176, 200),
        "chapters": [
            {"id": "ch-1", "title": "Bus Stop, 9 PM", "number": "1", "group": "Demo Scan", "pages": 4},
            {"id": "ch-2", "title": "The Bakery Window", "number": "2", "group": "Demo Scan", "pages": 4},
        ],
    },
]

NOVELS = [
    {
        "id": "lantern-keeper",
        "title": "The Lantern Keeper",
        "author": "Demo Press",
        "subtitle": "A short story in three chapters",
        "description": (
            "Every evening old Brann walks the harbour wall lighting the lamps. "
            "When the town votes to switch to electric light, he has one week left "
            "to decide what the lamps were really for."
        ),
        "status": "Complete",
        "year": "2026",
        "genres": ["Literary", "Short story"],
        "chapters": [
            {
                "id": "ch-1",
                "title": "Chapter One - Low Tide",
                "number": "1",
                "text": """
The lamps along the harbour wall were older than the town's name for them. Brann had
stopped asking who built them the year his knees started predicting rain.

Every evening at half past seven he unlocked the shed, filled the copper can, and walked
the wall from the north gate to the breakwater. Seventeen lamps. Each one took a match, a
moment of shelter from the wind, and a quiet word he would not have admitted to anyone.

"Still here," he told the sixteenth, which was the one that always argued.

The sea below was the colour of a closed book. Somewhere out past the breakwater a
fishing boat blinked twice and turned for home, and Brann watched it in, the way he had
watched a thousand others.
""",
            },
            {
                "id": "ch-2",
                "title": "Chapter Two - The Vote",
                "number": "2",
                "text": """
The notice went up on a Tuesday, between the baker's prices and a poster for a missing
bicycle. Electric light for the harbour wall, it said. Brighter. Cheaper. Safer. Work to
begin at the end of the month.

"Progress," said the mayor, who had been kind about it, which somehow made it worse.

On Saturday three children arrived at the shed with a jam jar of coins and asked whether
it was true the lamps would be taken away. Brann said the lamps would go to a museum, or
to the council yard, or to wherever old things went.

"Then who will say goodnight to them?" asked the smallest one.

He lit the sixteenth lamp first that evening, and for once it did not argue back.
""",
            },
            {
                "id": "ch-3",
                "title": "Chapter Three - First Light",
                "number": "3",
                "text": """
On the last night he walked the wall as usual and lit every lamp, one through seventeen,
and then sat on the breakwater with his back against the warm iron and did not go home.

At midnight the first fishing boat came in and slowed, the way boats always did, to pass
the row of small gold windows floating on the dark water. The skipper raised a hand.

The next evening there was no copper can to fill, so Brann walked the wall anyway. At the
north gate he found the smallest of the children from the shed, holding a jam jar with a
candle in it, waiting for him to begin.

Seventeen was a lot, for one small candle. They decided between them that it was a start.
""",
            },
        ],
    },
    {
        "id": "salt-and-starlight",
        "title": "Salt & Starlight",
        "author": "Mara Ellison",
        "subtitle": "Two chapters from a longer voyage",
        "description": (
            "A lighthouse engineer takes a last posting on a rock in the outer islands "
            "and discovers that the charts of the place are missing most of what matters."
        ),
        "status": "Ongoing",
        "year": "2026",
        "genres": ["Adventure", "Literary"],
        "chapters": [
            {
                "id": "ch-1",
                "title": "Chapter One - The Outer Rock",
                "number": "1",
                "text": """
The supply boat left me on the jetty with two crates, a tool roll, and a note from the
previous engineer that said only: trust the tide tables, not the gate.

The lighthouse on the outer rock was shorter than I had pictured and wider, like a
grandmother standing firm in bad weather. Paint had peeled from the lantern room in long
curls the colour of old paper.

I climbed the hundred and four steps, opened the hatch, and found the lamp already clean.
""",
            },
            {
                "id": "ch-2",
                "title": "Chapter Two - Trust the Tide Tables",
                "number": "2",
                "text": """
On my first night the sea went out further than any tide table promised, leaving the rock
joined to a second, smaller island I had taken for a reef.

I walked across the wet stone with a storm lantern and found steps cut into the island's
one hill, and at the top a ring of standing stones catching the last of the light.

The gate, I understood, had not been closed in a very long time.

I went back the next evening with a notebook, and the evening after that the lamp stayed
lit while I was away, because the outer rock had been waiting for someone who would trust
the tide tables and still cross.
""",
            },
        ],
    },
]

FILMS = [
    {
        "id": "big-buck-bunny",
        "title": "Big Buck Bunny",
        "author": "Blender Foundation",
        "subtitle": "2008 - Animation - CC BY 3.0",
        "description": (
            "A gentle giant of a rabbit loses his patience with three bullying rodents in "
            "this open movie from the Blender Institute's Peach project. Streamed here "
            "from a public HLS test stream."
        ),
        "status": "Film",
        "year": "2008",
        "genres": ["Animation", "Comedy"],
        "chapters": [
            {
                "id": "watch",
                "title": "Watch the film",
                "number": "",
                "group": "Film",
                "durationSec": 596,
                "streams": [
                    {
                        "url": "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
                        "label": "HLS stream",
                        "detail": "Adaptive quality test stream (Mux)",
                    },
                    {
                        "externalUrl": "https://peach.blender.org/",
                        "label": "Official page",
                        "detail": "peach.blender.org",
                    },
                ],
            },
        ],
    },
    {
        "id": "tears-of-steel",
        "title": "Tears of Steel",
        "author": "Blender Foundation",
        "subtitle": "2012 - Sci-fi short - CC BY 3.0",
        "description": (
            "A group of warriors and scientists gather in an old Amsterdam harbour to "
            "stage a last chance to save the world from the destructive robot forces of "
            "the future. A Blender Institute Mango project film."
        ),
        "status": "Film",
        "year": "2012",
        "genres": ["Science fiction", "Short"],
        "chapters": [
            {
                "id": "watch",
                "title": "Watch the film",
                "number": "",
                "group": "Film",
                "durationSec": 734,
                "streams": [
                    {
                        "url": "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8",
                        "label": "HLS stream",
                        "detail": "Adaptive demo stream (Unified Streaming)",
                    },
                    {
                        "externalUrl": "https://mango.blender.org/",
                        "label": "Official page",
                        "detail": "mango.blender.org",
                    },
                    {
                        "label": "Download (not supported)",
                        "detail": "Shown only to demonstrate an unsupported row",
                        "unsupportedReason": "Streaming-only demo: this plugin never serves the file directly",
                    },
                ],
            },
        ],
    },
]

SECTIONS = [
    {"id": "popular", "label": "Popular"},
    {"id": "latest", "label": "Latest"},
]

MANIFESTS = {
    "comic": {
        "id": "demo-comics",
        "name": "Lorebox Demo Comics",
        "kind": "comic",
        "description": "Two demo series whose pages are drawn on the fly by the example plugin.",
        "capabilities": ["browse", "search", "comic"],
    },
    "novel": {
        "id": "demo-novels",
        "name": "Lorebox Demo Novels",
        "kind": "novel",
        "description": "Two short original demo stories served as text chapters.",
        "capabilities": ["browse", "search", "novel"],
    },
    "film": {
        "id": "demo-films",
        "name": "Lorebox Demo Films",
        "kind": "film",
        "description": "Two open movies streamed from public HLS test URLs, plus browser links.",
        "capabilities": ["browse", "search", "stream"],
    },
}


def build_state(kind):
    """Collects everything one running mode needs. `kind` is comic, novel or film."""
    series = {"comic": COMICS, "novel": NOVELS, "film": FILMS}[kind]
    manifest = dict(MANIFESTS[kind], version=VERSION, sections=SECTIONS)
    return {"kind": kind, "series": series, "by_id": {s["id"]: s for s in series}, "manifest": manifest}


# --------------------------------------------------------------------------------------
# Protocol responses (see docs/PLUGINS.md)
# --------------------------------------------------------------------------------------

def _param(query, name, default=""):
    values = query.get(name)
    return values[0] if values else default


def _cover_path(series_id):
    return "/art/%s/cover.png" % series_id


def _summary(state, s):
    out = {
        "id": s["id"],
        "title": s["title"],
        "author": s["author"],
        "subtitle": s["subtitle"],
        "description": s["description"],
    }
    if state["kind"] == "comic":
        out["cover"] = _cover_path(s["id"])
    return out


def _paged(state, items, query):
    try:
        page = max(1, int(_param(query, "page", "1")))
    except ValueError:
        page = 1
    start = (page - 1) * PAGE_SIZE
    chunk = items[start:start + PAGE_SIZE]
    return {"items": [_summary(state, s) for s in chunk], "hasMore": start + PAGE_SIZE < len(items)}


def browse(state, query):
    items = list(state["series"])
    if _param(query, "section", "popular") == "latest":
        items.reverse()
    return _paged(state, items, query)


def search(state, query):
    q = _param(query, "q").strip().lower()
    if not q:
        return {"items": [], "hasMore": False}
    hits = [
        s for s in state["series"]
        if q in s["title"].lower()
        or q in s["author"].lower()
        or any(q in genre.lower() for genre in s["genres"])
    ]
    return _paged(state, hits, query)


def series_detail(state, series_id):
    s = state["by_id"][series_id]  # KeyError -> 404
    chapters = []
    for index, ch in enumerate(s["chapters"]):
        entry = {
            "id": ch["id"],
            "title": ch["title"],
            "number": ch.get("number", ""),
            "group": ch.get("group", ""),
            "publishedAt": BASE_TIME_MS + index * 86400000,
        }
        if state["kind"] == "comic":
            entry["pages"] = ch["pages"]
        elif state["kind"] == "film":
            entry["durationSec"] = ch.get("durationSec", 0)
        chapters.append(entry)

    series = {"id": s["id"], "title": s["title"], "description": s["description"]}
    if state["kind"] == "comic":
        series["cover"] = _cover_path(s["id"])
    return {
        "series": series,
        "description": s["description"],
        "author": s["author"],
        "artist": s.get("artist", s["author"]),
        "status": s["status"],
        "year": s["year"],
        "genres": s["genres"],
        "chapters": chapters,
    }


def chapter(state, query):
    s = state["by_id"][_param(query, "series")]  # KeyError -> 404
    chapter_id = _param(query, "chapter")
    ch = next((c for c in s["chapters"] if c["id"] == chapter_id), None)
    if ch is None:
        raise KeyError("chapter")

    kind = state["kind"]
    if kind == "comic":
        return {
            "type": "comic",
            "pages": ["/art/%s/%s/%d.png" % (s["id"], ch["id"], n) for n in range(1, ch["pages"] + 1)],
        }
    if kind == "novel":
        return {"type": "novel", "chapters": [{"title": ch["title"], "text": ch["text"].strip()}]}
    return {"type": "stream", "streams": ch["streams"]}


# --------------------------------------------------------------------------------------
# Procedural comic art: a tiny PNG painter (truecolor, no dependencies)
# --------------------------------------------------------------------------------------

PAGE_W, PAGE_H = 600, 840
INK = (20, 17, 22)
PAPER = (244, 235, 221)
SEVEN_SEGMENT = {
    "0": "abcdef", "1": "bc", "2": "abdeg", "3": "abcdg", "4": "bcfg",
    "5": "acdfg", "6": "acdefg", "7": "abc", "8": "abcdefg", "9": "abcdfg",
}
_ART_CACHE = {}


def _mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def _rect(canvas, x0, y0, x1, y1, color):
    x0, x1 = max(0, min(PAGE_W, int(x0))), max(0, min(PAGE_W, int(x1)))
    y0, y1 = max(0, min(PAGE_H, int(y0))), max(0, min(PAGE_H, int(y1)))
    if x1 <= x0 or y1 <= y0:
        return
    span = bytes(color) * (x1 - x0)
    for y in range(y0, y1):
        canvas[y][x0 * 3:x1 * 3] = span


def _circle(canvas, cx, cy, radius, color):
    r2 = radius * radius
    for y in range(max(0, cy - radius), min(PAGE_H, cy + radius + 1)):
        dy = y - cy
        half = math.isqrt(max(0, r2 - dy * dy))
        x0, x1 = max(0, cx - half), min(PAGE_W, cx + half + 1)
        if x1 > x0:
            canvas[y][x0 * 3:x1 * 3] = bytes(color) * (x1 - x0)


def _digit(canvas, ch, x, y, w, h, t, color):
    """Draws one digit as a seven-segment figure whose top-left corner is (x, y)."""
    half = h // 2
    bars = {
        "a": (x + t, y, x + w - t, y + t),
        "b": (x + w - t, y + t, x + w, y + half - t // 2),
        "c": (x + w - t, y + half + t // 2, x + w, y + h - t),
        "d": (x + t, y + h - t, x + w - t, y + h),
        "e": (x, y + half + t // 2, x + t, y + h - t),
        "f": (x, y + t, x + t, y + half - t // 2),
        "g": (x + t, y + half - t // 2, x + w - t, y + half + t // 2),
    }
    for name in SEVEN_SEGMENT[ch]:
        _rect(canvas, *bars[name], color)


def _number(canvas, text, right_x, top_y, w, h, t, color, gap=None):
    """Draws a right-aligned number made of seven-segment digits."""
    gap = w // 3 if gap is None else gap
    x = right_x - len(text) * w - (len(text) - 1) * gap
    for ch in text:
        _digit(canvas, ch, x, top_y, w, h, t, color)
        x += w + gap


def _png(width, height, canvas):
    raw = bytearray()
    for row in canvas:
        raw.append(0)  # filter type 0 (none)
        raw.extend(row)

    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(bytes(raw), 6)) + chunk(b"IEND", b"")


def _draw_page(series, chapter_no, page_no, total, cover=False):
    rnd = random.Random("%s:%s:%s" % (series["id"], chapter_no, page_no))
    accent = series["accent"]
    glow = _mix(accent, PAPER, 0.45)
    deep = _mix(accent, INK, 0.55)
    canvas = [bytearray(bytes(INK) * PAGE_W) for _ in range(PAGE_H)]

    # Paper border around a night-sky panel.
    _rect(canvas, 24, 24, PAGE_W - 24, PAGE_H - 24, PAPER)
    _rect(canvas, 34, 34, PAGE_W - 34, PAGE_H - 34, INK)

    horizon = PAGE_H - 250 - rnd.randint(0, 60)
    _rect(canvas, 34, horizon, PAGE_W - 34, PAGE_H - 34, _mix(deep, INK, 0.35))

    # Stars above the water.
    for _ in range(46):
        sx, sy = rnd.randint(48, PAGE_W - 52), rnd.randint(48, horizon - 30)
        size = rnd.choice((3, 3, 4, 6))
        _rect(canvas, sx, sy, sx + size, sy + size, glow if rnd.random() < 0.35 else PAPER)

    # A lantern moon with a soft halo.
    radius = rnd.randint(70, 110)
    cx = rnd.randint(150, PAGE_W - 150)
    cy = rnd.randint(150, max(170, horizon - radius - 40))
    _circle(canvas, cx, cy, radius + 26, deep)
    _circle(canvas, cx, cy, radius, accent if cover else glow)
    _circle(canvas, cx - radius // 4, cy - radius // 4, radius // 5, PAPER)

    # Harbour rooftops along the bottom.
    x = 34
    while x < PAGE_W - 60:
        bw = rnd.randint(46, 110)
        bh = rnd.randint(40, 150)
        top = PAGE_H - 34 - bh
        _rect(canvas, x, top, min(x + bw, PAGE_W - 34), PAGE_H - 34, _mix(INK, accent, 0.12))
        if rnd.random() < 0.5:
            wx, wy = x + bw // 2 - 8, top + 18
            _rect(canvas, wx, wy, wx + 16, wy + 22, glow)
        x += bw + rnd.randint(4, 22)

    # Page number bottom-right; chapter number top-left and a progress bar (not on covers).
    _number(canvas, "%02d" % page_no, PAGE_W - 60, PAGE_H - 190, 74, 130, 20, PAPER)
    if not cover:
        _number(canvas, str(chapter_no), 62, 54, 20, 36, 7, glow, gap=4)
        bar_w = PAGE_W - 120
        _rect(canvas, 60, PAGE_H - 52, 60 + bar_w, PAGE_H - 46, deep)
        _rect(canvas, 60, PAGE_H - 52, 60 + int(bar_w * page_no / max(1, total)), PAGE_H - 46, accent)

    return _png(PAGE_W, PAGE_H, canvas)


def art_png(state, path):
    """Serves /art/<series>/cover.png and /art/<series>/<chapter>/<page>.png."""
    if path in _ART_CACHE:
        return _ART_CACHE[path]
    if state["kind"] != "comic":
        return None
    parts = path[len("/art/"):].split("/")
    series = state["by_id"].get(parts[0] if parts else "")
    if series is None:
        return None
    if len(parts) == 2 and parts[1] == "cover.png":
        png = _draw_page(series, 0, 1, 1, cover=True)
    elif len(parts) == 3 and parts[2].endswith(".png") and parts[2][:-4].isdigit():
        ch = next((c for c in series["chapters"] if c["id"] == parts[1]), None)
        page_no = int(parts[2][:-4])
        if ch is None or not 1 <= page_no <= ch["pages"]:
            return None
        chapter_no = series["chapters"].index(ch) + 1
        png = _draw_page(series, chapter_no, page_no, ch["pages"])
    else:
        return None
    _ART_CACHE[path] = png
    return png


# --------------------------------------------------------------------------------------
# HTTP plumbing
# --------------------------------------------------------------------------------------

class Handler(BaseHTTPRequestHandler):
    server_version = "LoreboxExamplePlugin/" + VERSION
    state = None
    verbose = False

    def log_message(self, fmt, *args):
        if self.verbose:
            super().log_message(fmt, *args)

    def do_GET(self):
        parsed = urlparse(self.path)
        query = parse_qs(parsed.query, keep_blank_values=True)
        path = unquote(parsed.path)
        state = self.state
        try:
            if path == "/manifest.json":
                return self._send_json(state["manifest"])
            if path == "/browse":
                return self._send_json(browse(state, query))
            if path == "/search":
                return self._send_json(search(state, query))
            if path.startswith("/series/"):
                return self._send_json(series_detail(state, path[len("/series/"):]))
            if path == "/chapter":
                return self._send_json(chapter(state, query))
            if path.startswith("/art/"):
                png = art_png(state, path)
                if png is None:
                    return self._send_json({"error": "No such image"}, status=404)
                return self._send_bytes(png, "image/png")
            return self._send_json({"error": "Not found"}, status=404)
        except KeyError as exc:
            return self._send_json({"error": "Not found: %s" % (exc.args[0] if exc.args else "")}, status=404)
        except Exception as exc:  # keep the server alive and tell the app what went wrong
            return self._send_json({"error": "%s: %s" % (type(exc).__name__, exc)}, status=500)

    def _send_json(self, payload, status=200):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self._send_bytes(body, "application/json; charset=utf-8", status)

    def _send_bytes(self, body, content_type, status=200):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "max-age=3600")
        self.end_headers()
        self.wfile.write(body)


def main():
    parser = argparse.ArgumentParser(description="Example Lorebox plugin (see docs/PLUGINS.md).")
    parser.add_argument("--kind", choices=["comic", "novel", "film"], default="comic", help="which demo catalog to serve (default: comic)")
    parser.add_argument("--port", type=int, default=8765, help="port to listen on (default: 8765)")
    parser.add_argument("--host", default="0.0.0.0", help="interface to bind (default: all, so phones on your Wi-Fi can reach it)")
    parser.add_argument("--verbose", action="store_true", help="log every request to the console")
    args = parser.parse_args()

    state = build_state(args.kind)
    Handler.state = state
    Handler.verbose = args.verbose
    server = ThreadingHTTPServer((args.host, args.port), Handler)
    print("Lorebox example plugin (%s): %s" % (args.kind, state["manifest"]["name"]))
    print("  Manifest : http://127.0.0.1:%d/manifest.json" % args.port)
    print("  Emulator : add http://10.0.2.2:%d under Explore > Add-ons" % args.port)
    print("  Phone    : add http://<this computer's Wi-Fi address>:%d (same Wi-Fi)" % args.port)
    print("Press Ctrl+C to stop.")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopped.")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
