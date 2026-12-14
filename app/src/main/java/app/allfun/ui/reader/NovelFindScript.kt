package app.allfun.ui.reader

/**
 * The in-page half of chapter search, read-aloud highlighting, footnotes and links.
 *
 * All of it works on ranges over the chapter's own text nodes and paints them with the
 * CSS Custom Highlight API, so the document is never rewritten. Wrapping matches in
 * `<mark>` elements would have been the obvious way, and it breaks this reader three
 * times over: the injected paragraph styles and the drop cap are written against
 * `body > p`, `::selection` and `text-indent`, the scroll position is a fraction of the
 * document, and the reader's saved position is measured from that same layout. A
 * highlight pseudo-element changes none of it.
 *
 * `::highlight()` colours live in the injected stylesheet, not here, because they follow
 * the reader's theme.
 */
internal object NovelFindScript {

    fun install(): String = """
        (function () {
          if (window.allfunToolkitInstalled) return;
          window.allfunToolkitInstalled = true;

          // One flat string for the chapter's text, plus the node each character came
          // from. Built once per document: nothing in this reader edits the text after
          // load, and highlights are painted, not inserted.
          function walk() {
            var nodes = [], starts = [], text = '', n;
            var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, {
              acceptNode: function (node) {
                var p = node.parentNode;
                while (p && p.nodeType === 1) {
                  var tag = p.tagName;
                  if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT') {
                    return NodeFilter.FILTER_REJECT;
                  }
                  p = p.parentNode;
                }
                return NodeFilter.FILTER_ACCEPT;
              }
            });
            while ((n = walker.nextNode())) {
              nodes.push(n);
              starts.push(text.length);
              text += n.nodeValue;
            }
            return { nodes: nodes, starts: starts, text: text, lower: text.toLowerCase() };
          }

          function index() {
            if (!window.allfunTextIndex) window.allfunTextIndex = walk();
            return window.allfunTextIndex;
          }

          // Character offset -> the text node and offset inside it.
          function pointAt(at) {
            var i = index();
            var last = i.starts.length - 1;
            if (last < 0) return null;
            var lo = 0, hi = last;
            while (lo < hi) {
              var mid = (lo + hi + 1) >> 1;
              if (i.starts[mid] <= at) lo = mid; else hi = mid - 1;
            }
            var node = i.nodes[lo];
            return {
              node: node,
              offset: Math.max(0, Math.min(at - i.starts[lo], node.nodeValue.length))
            };
          }

          // A range for [start, end). The end point is inclusive in Range terms, so one
          // character is added back to the offset of the last character.
          function rangeFor(start, end) {
            if (!isFinite(start) || !isFinite(end) || end <= start) return null;
            var a = pointAt(start), b = pointAt(end - 1);
            if (!a || !b) return null;
            var range = document.createRange();
            try {
              range.setStart(a.node, a.offset);
              range.setEnd(b.node, b.offset + 1);
            } catch (e) {
              return null;
            }
            return range;
          }

          function canPaint() {
            return !!(window.CSS && window.CSS.highlights && window.Highlight);
          }

          function put(name, ranges) {
            if (!canPaint()) return;
            try {
              if (ranges && ranges.length) CSS.highlights.set(name, new Highlight(ranges));
              else CSS.highlights.delete(name);
            } catch (e) {}
          }

          // A match, or the sentence being read, is brought into view a third of the way
          // down the page rather than at its top edge: the reader's bars and the search
          // field float over the document, and a match aligned to the top sat behind them.
          // Paged mode moves by columns, so the target column is computed from the range's
          // own left edge rather than by scrolling the window vertically.
          function scrollToRect(rect, soft) {
            if (window.allfunPaged) {
              var w = window.innerWidth || 1;
              var maxX = Math.max(0, document.documentElement.scrollWidth - w);
              var target = window.scrollX + rect.left - Math.max(0, (w - rect.width) / 2);
              window.scrollTo({
                left: Math.max(0, Math.min(target, maxX)),
                top: 0,
                behavior: soft ? 'smooth' : 'auto'
              });
              return;
            }
            var margin = (window.innerHeight || 0) * (soft ? 0.3 : 0.32);
            var top = window.scrollY + rect.top - margin;
            window.scrollTo({ top: Math.max(0, top), left: 0, behavior: 'smooth' });
          }

          function reportFind() {
            if (!(window.AllFun && window.AllFun.onFind)) return;
            var total = (window.allfunMatches || []).length;
            var at = window.allfunMatchIndex >= 0 ? window.allfunMatchIndex + 1 : 0;
            window.AllFun.onFind(String(total), String(at));
          }

          function paintFind() {
            var all = (window.allfunMatches || []).slice(0, 1500);
            put('allfun-find', all);
            var current = all[window.allfunMatchIndex];
            put('allfun-find-current', current ? [current] : []);
          }

          window.allfunFind = function (query) {
            window.allfunMatches = [];
            window.allfunMatchIndex = -1;
            var needle = String(query || '').toLowerCase();
            // A single letter matches a third of a book and is never what the reader
            // meant; the field still shows what was typed.
            if (needle.length < 2) {
              paintFind();
              reportFind();
              return 0;
            }
            var text = index().lower;
            var from = 0, at, guard = 0;
            while (guard < 2000) {
              at = text.indexOf(needle, from);
              if (at < 0) break;
              var range = rangeFor(at, at + needle.length);
              if (range) window.allfunMatches.push(range);
              from = at + needle.length;
              guard++;
            }
            if (window.allfunMatches.length) {
              window.allfunMatchIndex = 0;
              scrollToRect(window.allfunMatches[0].getBoundingClientRect(), false);
            }
            paintFind();
            reportFind();
            return window.allfunMatches.length;
          };

          window.allfunFindStep = function (delta) {
            var all = window.allfunMatches || [];
            if (!all.length) return;
            var next = window.allfunMatchIndex + (delta < 0 ? -1 : 1);
            if (next < 0) next = all.length - 1;
            if (next >= all.length) next = 0;
            window.allfunMatchIndex = next;
            paintFind();
            reportFind();
            scrollToRect(all[next].getBoundingClientRect(), false);
          };

          window.allfunClearFind = function () {
            window.allfunMatches = [];
            window.allfunMatchIndex = -1;
            paintFind();
            reportFind();
          };

          /** The chapter's plain text, in the same order the highlights are measured in. */
          window.allfunChapterText = function () {
            return index().text;
          };

          /** Paints the sentence read-aloud is on, and keeps it on screen. */
          window.allfunSpeak = function (start, end) {
            var range = rangeFor(Number(start), Number(end));
            if (!range) return false;
            put('allfun-speak', [range]);
            scrollToRect(range.getBoundingClientRect(), true);
            return true;
          };

          window.allfunSpeakClear = function () {
            put('allfun-speak', []);
          };

          // A link inside a chapter used to replace the chapter: the WebView followed it.
          // Footnotes are resolved in the page, and a real web link is handed to the app,
          // which opens it outside the reader instead of losing the reader's place.
          document.addEventListener('click', function (event) {
            var anchor = event.target && event.target.closest
              ? event.target.closest('a[href]')
              : null;
            if (!anchor) return;
            var raw = anchor.getAttribute('href') || '';
            if (raw.charAt(0) === '#') {
              event.preventDefault();
              var id = raw.slice(1);
              var spot = null;
              try {
                spot = document.getElementById(id) || document.getElementsByName(id)[0] || null;
              } catch (e) {
                spot = null;
              }
              if (!spot) return;
              scrollToRect(spot.getBoundingClientRect(), false);
              spot.classList.add('allfun-footnote-hit');
              setTimeout(function () { spot.classList.remove('allfun-footnote-hit'); }, 2600);
              return;
            }
            if (!(window.AllFun && window.AllFun.onLink)) return;
            event.preventDefault();
            var absolute = raw;
            if (!/^https?:/i.test(raw)) {
              try {
                absolute = new URL(raw, document.baseURI).href;
              } catch (e) {
                absolute = raw;
              }
            }
            window.AllFun.onLink(String(absolute));
          }, true);
        })();
    """.trimIndent()

    /** Colours for the highlight pseudo-elements, in the current theme's stylesheet. */
    fun highlightCss(): String =
        // A highlighter pen reads the same on paper, sepia and a dark page, which is why
        // these are not taken from the palette like the rest of the reader's colours.
        "::highlight(allfun-find){background:rgba(255,197,61,.38) !important;" +
            "color:inherit !important;}" +
            "::highlight(allfun-find-current){background:rgba(255,158,11,.85) !important;" +
            "color:#1A1206 !important;}" +
            "::highlight(allfun-speak){background:rgba(120,180,255,.34) !important;" +
            "color:inherit !important;}" +
            // The passage a footnote link jumped to is marked for a moment, so the
            // reader can see what the note was attached to.
            ".allfun-footnote-hit{background:rgba(255,197,61,.38) !important;" +
            "border-radius:2px !important;}"
}
