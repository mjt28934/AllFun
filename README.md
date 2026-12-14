# AllFun

One Android app for **manga, light novels, movies and series** — a single shelf, a single
progress bar, one library that doesn't care what kind of media it is.

Komikku/Mihon and LNReader each pick one medium. AllFun treats "what you're reading or
watching" as the unit, not "what app you opened".

```
Movies    ─ films, series, catalogues, compact toolbar, filters in a sheet
Books     ─ novels, light novels, authors, catalogues
Manga     ─ manga, manhwa, manhua, comics, chapters
Library   ─ All · Movies · Books · Manga
Settings  ─ Appearance · Library · Reading · Playback · Downloads (queue) ·
            Extensions · Storage · Network · App Updates · Backup · About
Detail    ─ metadata, stream providers, favourite, chapter/episode list, resume,
            per-chapter download controls
Reader    ─ manga and novels with scroll/paged layouts, progress, bookmarks and notes;
            offline chapters, network sources, imported EPUB books or CBZ/ZIP comics
Player    ─ Media3 with mpvEx-style Compose chrome: pill controls, custom seek bar,
            swipe-to-seek, volume/brightness gestures, hold for 2×, resume, subtitles,
            next episode, offline files, torrent streams with a stream picker, readable
            errors
Extensions─ full screen marketplace opened from a category toolbar:
            Discover · Installed · Updates · Repositories
```

There are exactly **five** destinations. Extensions, add-ons and providers feed the three
content categories in the background: a Stremio addon can only contribute to Movies &
Shows, a novel plugin to Books & Novels, a Komikku extension to Manhwa & Manga. None of
them ever becomes its own tab, and the marketplace opens scoped to the category whose
toolbar button was pressed.

## Install

AllFun requires Android 8.0 (API 26) or newer. Grab the latest signed APK from
[GitHub Releases](https://github.com/mjt28934/AllFun/releases/latest):

```bash
AllFun-<version>-release.apk        # the app
AllFun-<version>-release.apk.sha256 # its SHA-256, published next to it
```

Verify the checksum, then open the APK. Releases are signed with one fixed certificate, so
each version installs over the previous one and keeps the library:

```powershell
(Get-FileHash .\AllFun-0.21.4-release.apk -Algorithm SHA256).Hash.ToLower()
Get-Content .\AllFun-0.21.4-release.apk.sha256
```

From inside the app, **Settings → About → App Updates** does the same work without a
browser: check, download, verify, install.

## Status

Built and verified locally with JDK 17 + Android SDK 35:

| Check | Result |
|---|---|
| `:app:assembleDebug` | **BUILD SUCCESSFUL** |
| `:app:assembleRelease` | **BUILD SUCCESSFUL** — signed, R8 + resource shrinking |
| `:app:testDebugUnitTest` | **577 tests pass** - includes network policy and extension-client guarding, streaming extension installs with the size ceiling enforced on received bytes, credential sealing, EPUB path isolation, CBZ page ordering and archive filtering, page-list cache expiry, shared TTL+LRU eviction and per-source invalidation, catalogue paging where the provider's own `hasMore` ends the list and a fixed page size decides the end for one that cannot tell, validated-network reachability so a captive portal parks the download queue instead of failing rows, the Wi-Fi-only data rule where any connection downloads while the setting is off and only an unmetered link does while it is on, SHA-256 source ids for URL-keyed servers, per-field reader resets where `Edit.Clear` drops one override and keeps the other two, webtoon placeholder aspect learning, pluralised page-count labels, next-chapter preload trigger pages, backup validation, storage cleanup including the exact `file://` paths rows store and the `.part-download` fragment a paused film owns, shared download folder layout and naming including dot-only names that could escape the downloads root, picker-folder document handling and folder listings, queue filters and saved-size totals, the four-chapter manga queue width, gallery-hiding `.nomedia` markers and picked-folder path mapping, single-flight detail fetches so two screens opening one title share a request, torrent metadata cache keys and pruning, torrent scratch-directory sweep, torrent staging keyed by the row and the refusal to delete a title folder as one download, torrent file naming with a single extension, the buffering line's stall wording, launcher icon geometry, migration chain including the v9 library-update columns and the v10 download season, quote anchoring, stream ranking, connection-aware release ordering where a fast link leads with high resolution and a well-seeded torrent, metered and slow links lead with small releases and a direct file, seeds then file size settle ties, and the auto-start release always matches the first entry the picker would show, subtitle parsing and sidecars, torrent trackers and metadata reuse, theme contrast including the destructive action colour, paged chapter-end and whole-queue pause tests, preferred-source encoding and restore, per-title reader overrides, chapter identity across sources and seasons, chapter-number recognition and skip rules, source-migration matching, scoped download selection, resume decisions per HTTP status, the new-chapter rule with its renumbering guard, the badge label, tall-page slicing that tiles an image with no gap or overlap, the webtoon genre rule, the novel opening-versus-reload restore, the duplicate promotion rule where the source with the most chapters leads and an unknown count never outranks a known one, the reader typeface stacks where every stack ends in a generic family and Publisher writes no rule at all, the queue's remaining-bytes floor for rows that hide their length, the network-drop rule that parks a row instead of failing it, and backup appearance round-trips |
| APK metadata | `app.allfun`, `versionCode 2104`, `versionName 0.21.4`, v2 signature, `CN=AllFun` |
| Runtime, Android 15 / API 35 (emulator) | 0.9.2 baseline: signed builds installed over the previous release on the same signer with the library, extensions and settings kept → five destinations, the Library without a scope row, Settings as a hub with working sub-screens and search, three-column search results; empty and error states; no crash |
| 0.10.0 verification | `:app:compileDebugKotlin`, `:app:testDebugUnitTest` (65 tests), `:app:lintDebug` and `:app:assembleRelease` pass locally; the release workflow repeated the unit tests, built and verified the signed APK before publishing |
| 0.11.0 verification | `:app:compileDebugKotlin`, `:app:testDebugUnitTest` (66 tests), `:app:lintDebug` and `:app:assembleRelease` pass locally; the release workflow repeats the unit tests and verifies the signed APK before publishing |
| 0.12.0 verification | `:app:compileDebugKotlin`, `:app:testDebugUnitTest` (66 tests), `:app:lintDebug`, `:app:assembleDebug` and `:app:assembleRelease` pass locally; the release workflow repeats the unit tests and verifies the signed APK before publishing |
| 0.12.1 verification | `:app:testDebugUnitTest` (66 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally; APK metadata and v2 signer verified |
| 0.12.2 verification | `:app:testDebugUnitTest` (66 tests), `:app:lintDebug`, signed `:app:assembleRelease`, APK metadata and v2 signer verification pass locally |
| 0.12.3 verification | `:app:testDebugUnitTest` (70 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally; emulator runtime verification was not available |
| 0.12.4 verification | `:app:testDebugUnitTest` (104 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata and v2 signer verified; the release workflow repeated the unit tests, verified the signed APK and published it; emulator runtime verification was not available |
| 0.12.5 verification | `:app:testDebugUnitTest` (104 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata and v2 signer verified; the release workflow repeated the unit tests, verified the signed APK and published it; emulator runtime verification was not available |
| 0.12.6 verification | `:app:testDebugUnitTest` (109 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata and v2 signer verified; the release workflow repeated the unit tests, verified the signed APK and published it; emulator runtime verification was not available |
| 0.13.0 verification | `:app:testDebugUnitTest` (113 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata and v2 signer verified; the release workflow repeated the unit tests, verified the signed APK and published it; emulator runtime verification was not available |
| 0.13.1 verification | `:app:testDebugUnitTest` (115 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata and v2 signer verified; emulator runtime verification was not available |
| 0.13.2 verification | `:app:testDebugUnitTest` (117 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata and v2 signer verified; the release workflow repeated the unit tests and published the signed APK; emulator runtime verification was not available |
| 0.13.5 verification | `:app:testDebugUnitTest` (118 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata and v2 signer verified; the release workflow repeated the unit tests and published the signed APK; emulator runtime verification was not available |
| 0.13.6 verification | `:app:testDebugUnitTest` (121 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata (1306/0.13.6) and v2 signer verified; the release workflow repeated the unit tests and published the signed APK; emulator runtime verification was not available |
| 0.14.0 verification | `:app:testDebugUnitTest` (121 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata (1400/0.14.0) and v2 signer verified; the release workflow repeated the unit tests and published the signed APK; emulator runtime verification was not available |
| 0.14.1 verification | `:app:testDebugUnitTest` (138 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata (1401/0.14.1) and v2 signer verified; the release workflow repeated the unit tests and published the signed APK; emulator runtime verification was not available |
| 0.14.2 verification | `:app:testDebugUnitTest` (138 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata (1402/0.14.2) and v2 signer verified; the release workflow repeats the unit tests and publishes the signed APK; emulator runtime verification was not available |
| 0.15.0 verification | `:app:testDebugUnitTest` (169 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata (1500/0.15.0) and v2 signer verified; the release workflow repeats the unit tests and publishes the signed APK; emulator runtime verification was not available |
| 0.15.1 verification | `:app:testDebugUnitTest` (175 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; the compiled launcher, themed, notification and splash layers were read back out of the built APK; APK metadata (1501/0.15.1) and v2 signer verified; the release workflow repeats the unit tests and publishes the signed APK; emulator runtime verification was not available |
| 0.16.0 verification | `:app:testDebugUnitTest` (184 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally with lint unchanged at 47 issues and no errors; APK metadata (1600/0.16.0) and v2 signer verified; the orphan-cleanup and queue-filter fixes are pinned by unit tests; notification-tap and Android 15 service-timeout paths need a device and were not run; the release workflow repeats the unit tests and publishes the signed APK |
| 0.16.1 verification | `:app:testDebugUnitTest` (185 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally with lint unchanged at 47 issues and no errors; APK metadata (1601/0.16.1) and v2 signer verified; the rebuilt screen is UI-only, so the download paths it displays are the same ones 0.16.0 tested; the release workflow repeats the unit tests and publishes the signed APK |
| 0.17.0 verification | `:app:testDebugUnitTest` (232 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata (1700/0.17.0) and v2 signer verified; the visual pass is UI-only apart from the download and gallery commits it ships with, which carry their own unit tests; the release workflow repeats the unit tests and publishes the signed APK; the interface changes were not re-checked on a device because no emulator was running |
| 0.17.1 verification | `:app:testDebugUnitTest` (237 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally; APK metadata (1701/0.17.1) and v2 signer verified; the fetch changes were measured on the emulator against a real extension - cold title 4.4 s to 2.4-3.3 s, five cold titles matching header count to stored chapters with no empty state, reader pages and saved chapters still opening; the release workflow repeats the unit tests and publishes the signed APK |
| 0.17.3 verification | `:app:testDebugUnitTest` (299 tests), `:app:lintDebug`, `:app:assembleDebug` and signed `:app:assembleRelease` pass locally with 0 lint errors; APK metadata (1703/0.17.3) and v2 signer verified; the v8-to-v9 migration ran on the emulator over real data with every row kept, a live check set `lastCheckedAt` on all three library titles, badges rendered and cleared on open, the download scope sheet reported 10/371/371, a bookmark saved with its note listed and deleted, both new-chapter toggles persisted, and a per-title reader override was written for that title only; source switching needs a second provider for the same title and film resume needs a long download, so both were covered by unit tests rather than on the device |
| 0.17.5 verification | `:app:testDebugUnitTest` (304 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally with 0 lint errors; APK metadata (1705/0.17.5) and v2 signer verified, and the published asset re-downloaded and matched against its `.sha256`; the torrent changes are covered by unit tests for the staging key, the refusal to delete a title folder as one row, and the single-extension naming rule - the fixes themselves need a live swarm, and no emulator was used, so they are not claimed as device-verified |
| 0.18.0 verification | `:app:testDebugUnitTest` (372 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally with 0 lint errors; APK metadata (1800/0.18.0) and v2 signer verified; the chapter-number rule, skip rules, source-migration plan, CBZ page ordering, page-list cache and preload trigger are covered by unit tests; no emulator was used, so the reader retry tap, the preload timing and a live provider migration are not claimed as device-verified |
| 0.18.2 verification | `:app:testDebugUnitTest` (412 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally with 0 lint errors (63 warnings, all pre-existing); APK metadata (1802/0.18.2) and v2 signer verified; connection-aware ranking carries unit coverage from `ConnectionAwareRankingTest` and `ConnectionClassTest`, and this release adds coverage for the streaming install's ceiling and temp-file cleanup, the shared TTL+LRU eviction, the page-aspect clamp and learning rule, and the page-count labels; no emulator was used, so the webtoon placeholder's scroll behaviour, a live 96 MB APK install and the picker's choice on a real mobile link are not claimed as device-verified |
| 0.18.3 verification | `:app:testDebugUnitTest` (432 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally with 0 lint errors (63 warnings, the same set the previous release had - the batch was stashed and lint re-run on `0ef27a4` to compare warning for warning); APK metadata (1803/0.18.3) and v2 signer verified, signed with `CN=AllFun` rather than the debug key; the six review fixes carry new unit coverage in `CatalogPageTest`, `ReachabilityTest`, `SourceIdTest`, `ReaderPreferencesTest` and `DownloadStorageTest`; no emulator was used, so the reader chip turning an override back into an app setting, the absence of the saved-chapter listing pause, and a download waiting out a real captive portal are not claimed as device-verified |
| 0.19.0 verification | `:app:testDebugUnitTest` (469 tests), `:app:lintDebug` and signed `:app:assembleRelease` will be run by the release workflow; locally the suite passes with 0 failures and lint is unchanged at 63 issues and 0 errors; APK metadata (1900/0.19.0) and v2 signer verified; the slice arithmetic, the genre rule, the opening-versus-reload restore and the episode naming carry new unit coverage in `PageSlicerTest`, `LongStripTest`, `PageSourceTest`, `NovelRestoreTest` and `DownloadLayoutTest`, and the v9-to-v10 season column is covered by both migration tests; no emulator was used, so band joins on a tall page, pinch feel, page clearance at a large font size and offline subtitles are not claimed as device-verified |
| 0.20.0 verification | `:app:testDebugUnitTest` (556 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally with 0 lint errors (59 warnings, the pre-existing set); APK metadata (2000/0.20.0) and v2 signer verified (`CN=AllFun`); the redesign was walked on the emulator across Library grid and list, Movies, Books, Manga, Settings, a title detail page and Extensions, and the list-mode title wrap and format mark were fixed after the first build; the poster shadow depth and the dock's weight were judged from screenshots only, and the light palette is contrast-tested but was not inspected on the device |
| 0.20.1 verification | `:app:testDebugUnitTest` (556 tests), `:app:lintDebug` and signed `:app:assembleRelease` pass locally with 0 lint errors (59 warnings, unchanged); APK metadata (2001/0.20.1) and v2 signer verified (`CN=AllFun`); the dock fix was checked on the emulator in a visible window at default and 130 percent text scale, where Settings scrolls under the dock and the last row still clears it, and the gradient fade was added after a translucent dock let row labels ghost into the bar; the light palette and a very long library grid were not inspected on the device |
| 0.21.2 verification | `:app:testDebugUnitTest` (560 tests), `:app:lintDebug` and `:app:assembleDebug` pass locally with 0 lint errors (59 warnings, unchanged); duplicate promotion was installed on a headless emulator with two manga test sources serving one identical title at two and five chapters, and the card named the five-chapter source with its `+1` badge while the detail sheet still listed both providers and their real chapter counts; search for the same title deduplicated the same way, and Books and Movies were unchanged; the release build and its signature are verified by the release workflow, and a duplicate group deeper than the first screenful was not exercised on the device |
| 0.21.3 verification | `:app:testDebugUnitTest` (563 tests), `:app:lintDebug` and `:app:assembleDebug` pass locally with 0 lint errors (59 warnings, unchanged); the new `WifiOnlyTest` covers the data rule as a three-case matrix; on a headless emulator (in-guest GPU, since the host backend produced blank screencaps) the switch was driven through the real Settings page against a Wi-Fi network marked metered by the platform: with it on, tapping download parked the row as "Waiting for Wi-Fi" in the database and the test server logged no chapter or page request; turning the switch off on that same unchanged metered network released the row and it completed within seconds, which is the defect the `kick()` fixes; with Wi-Fi disabled and cellular validated a chapter downloaded and completed, and in airplane mode a new row parked as "Waiting for network" and finished by itself once the connection returned; a saved chapter also opened in the reader while offline; the release build and its signature are verified by the release workflow, and parking is not claimed for a Wi-Fi link the emulator cannot mark metered through the system UI |
| 0.21.4 verification | `:app:testDebugUnitTest` (577 tests), `:app:lintDebug` and `:app:assembleDebug` pass locally with 0 lint errors; on a headless emulator the novel reader's search bar found 8 matches in a chapter (`1 / 8`, highlights drawn over the existing text, no injected elements) and re-ran after a chapter change, the typeface chips in Settings - Reading and in the reader's sheet switched the page between a humanist sans and a serif visibly and the choice survived leaving and returning to the page, and the settings sub-page scroll fix was confirmed by scrolling the new chips clear of the floating dock; a saved novel chapter and a saved comic chapter both opened from Downloads - Saved straight into the right reader, and airplane-mode parking of an interrupted run is covered by unit tests only because the sandbox cannot drop the emulator's link mid-download |
| Interface | Redesigned shared layer: 36/28/24 sp serif headings with small-caps eyebrows, 10/14/20/28 dp radii, a warmer palette with real surface depth, posters with shadow and scrim, and a floating navigation dock; four base tones (Warm, Slate, Midnight, Forest) and eleven accents, bundled Newsreader/Hanken Grotesk/IBM Plex Mono, grouped settings, distinct empty states, compact cover grid, quiet fade-and-lift motion | 36/28/24 sp serif headings with small-caps eyebrows, 10/14/20/28 dp radii, a warmer palette with real surface depth, posters with shadow and scrim, and a floating navigation dock; four base tones (Warm, Slate, Midnight, Forest) and eleven accents, bundled Newsreader/Hanken Grotesk/IBM Plex Mono, grouped settings, distinct empty states, compact cover grid, quiet fade-and-lift motion |
| Movie playback fallback | A Cinemeta catalogue card with no `meta` answer still opens with one playable unit built from the card's own id, so stream addons are usable; series and books never receive a synthetic unit |
| Download queue | Up to ten queued chapters keep starting as earlier workers finish, without cancelling and re-tapping; a completed worker re-pumps the queue itself |
| Catalogue-only addons | An addon declaring `resources: ["catalog"]` (Streaming Catalogs shape) renders its shelf, and its titles open with metadata from Cinemeta instead of failing with "returned a web page"; no `meta` request is sent to an addon that does not declare it |
| Category screens | Movies, Books and Manga render one vertical adaptive grid (no horizontal shelves or separate "see all" screen); a provider identity row and provider issues sit above the grid; the chip row offers Popular, Latest, A-Z and By source; the header shows title/source/issue counts; filters, favorites and load-more stay in place |
| Reader chrome | Manga vertical mode keeps the bars hidden while scrolling and toggles them only on a real tap (180 ms grace after a scroll); the novel reader reports taps from inside the document and ignores taps that stop a scroll; paged novels snap to whole pages and report Page X of Y |
| Immersive screens | The player and both readers hide the status and navigation bars; a swipe from an edge reveals them for a moment, and leaving restores them |
| App icon | Warm cloth-bound adaptive icon with a gold-foil serif colophon and imprint rule, drawn as solid quads so it still reads at 48dp, fitted to the 72dp adaptive mask and 66dp safe circle; matching monochrome layer for themed icons; a 24dp status-bar silhouette generated from the same geometry; the splash uses the same warm page-black |
| Detail pages | Open on the tap frame from a catalogue stub and enrich metadata, sources and episodes in the background; no blocking spinner, and a title with no `meta` provider keeps its stub |
| Download queue order | Persisted `queueOrder` survives restart; newest chapter first on enqueue; move item/title to top or bottom and the sort menu rewrite the same order |
| Unified content layer | Three categories are built from every enabled source of the matching kind: staged arrival, round-robin shelves, title dedupe with provider merging, per-request timeouts and a feed budget, provider state reporting with Retry and diagnostics, pagination, global search grouped by category, and a remembered preferred source per title |
| Manga category, end to end | Weeb Central (real Keiyoushi extension installed from Discover) → Popular shelf with real covers → One Piece detail (1198 chapters, author, genres) → reader loads real page images → progress on the shelf |
| Offline downloads | Manga pages, novel chapters, direct HTTP video and torrent video files, kept out of the device gallery with the same empty `.nomedia` marker Komikku uses (chapter, title and kind folders); torrent pieces survive pause/restart and transfers use a foreground notification |
| Download manager | Destination folder chosen once during first-run setup; **Active / Saved / Failed** tabs with counts, opened straight from Settings, with sort order, per-title and per-item menus, real progress, pause/resume, retries with backoff, cancel/remove, storage use; ten active downloads, four of them manga chapters at a time, cancel-safe writes and a network callback that wakes a parked queue |
| Library | All / Movies / Books / Manga with download count, size and completion date on the cards, remove-download with confirmation; a Reading activity entry in the top bar opens recent chapters across the library, saved passages and notes |
| Search | Opens as an animated overlay inside the category: the grid blurs behind a translucent panel, results stay in place, and Back returns to the same scroll position; a full cross-category search is one tap away |
| Extension marketplace | Real Keiyoushi and LNReader indexes; category scopes All / Movies / Books / Manga; Discover / Installed / Updates / Repositories; install, update, update all, enable, disable, uninstall, permissions |
| Source states | Working, Loading, No content, Temporarily unavailable, Auth required, Invalid response, Disabled and Unsupported, each with Retry and a separate technical-details disclosure; one failing provider does not block the rest |
| Cross-source search | "Lantern" returns 3 grouped results across Movies & Shows, Books & Novels and Manhwa & Manga with provider chips and source filters; "one piece" returns real manga results from the installed extension |
| Extension ecosystem, end to end | Real APK installed from storage → catalogue → details → chapters → page images in the reader → progress on the shelf; real LNReader plugin → catalogue → details → chapter text |
| Modern extension compatibility | Keiyoushi extensions built with Kotlin 2.4 / kotlinx-serialization 1.13 load and browse without `AbstractMethodError`: Asura Scans (feed, search, details, 2 chapters, 16-page reader), MangaFire, Vortex Scans, Flame Comics and Drake Scans (feed, 190 titles), plus an in-app repository install; Comick fails only on the site's Cloudflare 403 and is reported per source |
| Stremio addon, end to end | Manifest → catalogue → details → direct HTTP stream with proxy headers → sidecar subtitles → season/episode mapping |
| Torrent addons, end to end | Torrent-only addon installs and answers: metadata → file selection → sequential download → playback (Big Buck Bunny, 43 seeds, ~1.5 MB/s) with seeking and progress saving; a stale infohash fails with a readable message and the picker offers the remaining releases |
| Backup and restore | User-created JSON export includes settings, library, progress, reading marks and collections; Android cloud backup and device transfer exclude private app data |
| Settings maintenance | Hub of Appearance, Library, Reading, Playback, Downloads, Extensions, Storage, Network, Backup, App updates and About with live subtitles and a settings search; Downloads opens the queue directly and the destination folder is picked during first-run setup; Appearance has base tone, accent colour, corner style and app text size; Library, Reading and Playback pages apply immediately; Playback adds default speed, video fit and keep-screen-awake; Library can stop or clear recent searches; Storage stats, clear cached files without touching the library, repository connection test (1,710 extensions in 1,194 ms) |
| Release (R8) runtime | All paths above re-verified on a signed release build |
| In-app updates | GitHub Releases API → cached release → parallel ranged download with single-stream fallback → cached APK reuse after SHA-256 verification → package + signer verification → `PackageInstaller` confirmation |
| Previous release | [v0.17.3](https://github.com/mjt28934/AllFun/releases/tag/v0.17.3) - `AllFun-0.17.3-release.apk`, 62,475,930 bytes, SHA-256 `d666dfa715d642cfb42b3f011a5a41661d5ce0e653e47beb97a44b38acf7920e` |
| Current release | [v0.17.5](https://github.com/mjt28934/AllFun/releases/tag/v0.17.5) - `AllFun-0.17.5-release.apk`, 62,475,930 bytes, SHA-256 `614fd0f9d3b638a7b70579a50a4eba1718df67dc0622011d565c872ccadf43d9` |
| Version | `0.17.5` (versionCode 1705) |
| Min SDK | 26 (Android 8.0) |
| Target SDK | 35 |

There is no bundled sample content: a fresh install has an empty shelf and no sources at
all until you add a provider or install an extension. Nothing is seeded, pre-filled or
recommended behind your back. Builds up to 0.2 shipped demo content. Local EPUB import was
removed in 0.7 and returns in 0.12.3 as an explicit file-picker action. Nothing is imported
without the user's choice.

Screenshots from the emulator run live in `docs/screenshots/`:

| | |
|---|---|
| `library.png` | empty first run — no bundled demo content |
| `category-books.png` | Books & Novels: reading history from a real plugin |
| `search-global.png` | "Lantern" grouped across Movies & Shows, Books & Novels and Manhwa & Manga |
| `search-manga.png` | Manga search results with real covers and provider labels |
| `reader-manga.png` | a real extension's chapter pages in the manga reader |
| `browse-stremio.png`, `detail-stremio.png` | a Stremio addon's catalogue and a movie |
| `detail-series-stremio.png` | season/episode grouping from addon metadata |
| `extensions-installed.png` | installed extensions with version, developer and status |
| `extensions-repositories.png` | the real Keiyoushi/LNReader indexes, add and retry |
| `settings.png` | About on 0.5.0 after an in-app update, with the App Updates row |
| `updates.png` | App Updates after installing 0.5.0: versions, and the system installer's result |
| `settings-playback.png` | novel typography and playback settings |
| `player-subtitles.png` | a direct stream playing with its subtitle track |
| `reader-novel-plugin.png` | chapter text from an LNReader plugin |

## Sources

The source layer is what makes the app more than a player. Every source implements the
same small contract, and the UI never knows which kind it is talking to.

| Source | Type | What it does |
|---|---|---|
| **Jellyfin** | video | Username/password login, catalogue, show episodes, direct-play stream with token header, and a server-side re-encode as a second option when the device cannot decode the file. |
| **Stremio addon** | video | Manifest/catalog/meta/stream/subtitles protocol. Catalog `extra` capabilities are honoured (search only where declared, `skip` as an item offset), `proxyHeaders` become player headers, and every subtitle entry becomes a selectable track with its language. Direct HTTP results play immediately; `infoHash`/magnet results play through a libtorrent session. Stream-only addons (Torrentio and similar) are installed, queried for every title, and kept out of the catalogue feeds. |
| **Manga extension (.apk)** | manga | A real Tachiyomi/Mihon/Komikku extension APK. Its `CatalogueSource` is driven through AllFun's own `eu.kanade.tachiyomi.*` host classes: browse, search, details, chapter list and page images. |
| **Novel plugin (.js)** | novel | A real LNReader plugin. It runs in an offscreen `WebView` with bundled `cheerio`/`dayjs`/`htmlparser2`, a CommonJS `require` shim for `@libs/*`, an OkHttp-backed `fetch` bridge and a synchronous `storage` that mirrors to SharedPreferences. Chapter HTML is sanitised (scripts, inline handlers and `javascript:` links removed, relative links made absolute) before rendering. |

Stremio addons are installed from the one-tap directory in Discover → Video (Cinemeta,
Torrentio, Comet, MediaFusion, OpenSubtitles v3, WatchHub) or by pasting any manifest URL;
Jellyfin by URL + credentials; extensions either by picking a test-signed APK/plugin file or
from a repository index inside **Extensions**.
Nothing executable is downloaded behind the user's back: a repository install is a file the
user explicitly chose, is validated first, and is copied into private storage and made
read-only (Android 14+ refuses to map a writable dex file). Manga APKs from a repository are
signature-checked against the index's `signingKey` before they are installed.

### How the extension hosts work

Komikku/Mihon extensions are compiled against `extensions-lib`, which on Maven Central is a
stub ABI. AllFun **implements** the real `eu.kanade.tachiyomi.*` classes the extensions link
against (`source.CatalogueSource`, `source.Source`, `network.Requests`, `network.Headers`,
`source.model.*`, …) and loads extension APKs with a `PathClassLoader` whose parent is the app
class loader. That is why no `extensions-lib` runtime is needed and why an unmodified
extension APK works.

Because the extension resolves those classes by name at runtime, the release build must not
rename or strip them. `app/proguard-rules.pro` keeps the host ABI **and** the libraries
extensions call directly (Kotlin stdlib, coroutines, serialization, OkHttp, Okio, Jsoup).
Without that, a release build installs an extension and then dies on
`Failed resolution of: Lkotlin/collections/SetsKt;` — a failure that never appears in debug,
because debug does not shrink.

## Extensions in the app

The marketplace is one screen for every installable kind. It is opened from the extension
button at the top right of Movies & Shows, Books & Novels or Manhwa & Manga — already scoped
to that category, with the search field focused — or from Settings. There are four sections:

- **Discover** — the repository catalogue for the current scope (All, Movies, Books, Manga),
  searchable, with All / Available / Installed / Updates / Compatible filters. The Install
  button becomes Update when that key is already installed.
- **Installed** — real installed files with name, icon, description, kind, version,
  developer, source count, install/update status and repository. Tapping one opens details:
  permissions declared by the APK, compatibility, and enable/disable or uninstall.
- **Updates** — installed extensions whose repository version is newer. Each row updates on
  its own, or **Update all** runs them sequentially and reports each result.
- **Repositories** — the built-in Keiyoushi (manga) and LNReader (novel) indexes plus any
  the user adds. Each row shows the entry count, last error and a Retry action; repositories
  can be removed. Adding a URL validates it and parses the index before saving.

Connected providers are managed from the Extensions screen, including Jellyfin and Stremio
addons, and never become a tab.

The two built-in indexes are the real public ones:

| Kind | Index | Shape |
|---|---|---|
| Manga | `raw.githubusercontent.com/keiyoushi/extensions/repo/index.json` | `extensionList.extensions[]`, top-level `signingKey` |
| Novel | `lnreader-plugins/.../.dist/plugins.min.json` | array of plugin descriptors |

Both the modern Keiyoushi object and the older bare-array index are parsed; LNReader entries
carry the plugin id, script URL and metadata. Version comparison decides whether to show
Update, so a repository re-listing the same version does not produce a phantom update.

Before anything becomes usable it has to prove it is what it says: a manga APK's signature
must match the repository's `signingKey`, and its classes must load; a novel plugin must
load successfully in the plugin host. A failed validation is a real error with the reason,
not a disabled placeholder row. Downloads and installs run off the main thread with a visible
busy label, and failures leave the previous installation untouched.

## Reading and playback

- **Manga reader** — vertical scroll or paged mode, left-to-right or right-to-left paging,
  fit width / fit height / whole page, pinch-to-zoom and pan, a page slider, and a searchable
  chapter picker. Errors show a readable sentence and a separate technical-details disclosure.
- **Novel reader** — downloaded chapters and network chapters share one WebView. Font size,
  line spacing, Dark/Sepia/Light themes and vertical or paged layout apply in the reader.
  Save chapter positions, selected passages and private notes; reopen or delete them later.
  The chapter picker is searchable.
- **Player** — Media3/ExoPlayer, resume where you stopped, a subtitle language picker with
  Off, an audio track picker, next
  episode, periodic progress saves and guidance buttons on failure. Direct HTTP playback
  runs in a media session service, so it continues when the app is backgrounded; the
  notification, lock screen and Bluetooth controls work, audio focus and headphone unplug
  are handled by the platform, and Back or the home gesture while playing enters
  picture-in-picture where the device supports it. Torrent playback ends when you leave
  the player. A downloaded direct-HTTP file plays from app storage without a network.
  Torrent releases play in the same player through libtorrent: AllFun starts the best
  720p release automatically, the quality row switches to another resolution and
  **All sources** lists every release the installed addons returned, while buffering
  shows peers and speed until playback starts. A release played once keeps its file list,
  so the next play skips the metadata exchange, and a killed session's scratch pieces are
  swept at the next start instead of being left in the cache. The buffering line separates
  the two ways a torrent can stall: before the file list it reports the trackers and DHT
  nodes the swarm was reached through, and after it reports peers, calling out
  "peers, no seeds" rather than showing a percentage that will never move. It is refreshed
  once a second whether or not any pieces are arriving, so a magnet that reaches four
  trackers and nobody reads "Waiting for peers · 4 trackers" instead of sitting on its
  first sentence for the whole two-minute timeout. A source error
  and a playback error are different states: each has a readable message, Retry, and the raw `ERROR_CODE_…`
  behind **Technical details**. While the error column is shown, the player's own controller
  and buffering spinner are hidden so nothing is drawn over it.

## Downloads

Downloads are real files owned by AllFun, not bookmarks:

- **Manga** — every page is saved as a numbered image plus a `pages.json` manifest in
  `Manga/<title>/<chapter>/` inside the folder chosen in first-run setup, or in app storage.
  A page is written to a temporary file and renamed into place, so an interrupted chapter
  never leaves a half-written page that looks whole.
- **Novels** — the chapter HTML is saved and rendered by the same sanitiser as the live text.
- **Video** — direct HTTP files are streamed to disk with byte progress, and the stream is
  chosen by resolution rather than first-come. HLS and DASH
  manifests (`.m3u8`, `.mpd`) are refused with a plain explanation instead of a fake entry.
  Torrent-only releases download through a dedicated libtorrent session, select one video
  file, retain pieces when paused, and resume from those pieces. The file list is cached the
  first time it arrives, so a retry or a resume re-checks what is already on disk instead of
  asking the swarm for metadata again. Removing the queue item deletes its partial data.
- **Queue** — `Settings → Downloads` is a **Download queue** with an explicit order that is
  saved in the database. **Active**, **Saved** and **Failed** are pinned tabs with their own
  counts, so a long history of finished chapters cannot bury what is still moving, and the
  control stays on screen while the list scrolls. Under each tab a title is one heading line
  (name, then its percent or total size) and its rows, with no repeated numbers: the tab
  counts what is visible, the heading says what the title is doing, and the row says what
  that one file is doing. Rows are two lines of text, a status glyph and a menu, with one
  progress bar only while a row is running. Per title: sort by newest/oldest/chapter, move to
  top or bottom, pause all / resume all / cancel all. Per item: move, pause or resume, cancel,
  retry, and delete files, and the confirmation says which of the two things it is about to
  do. The header carries the bytes stored on the device and one **Pause** / **Resume** for the
  whole engine. Pausing is remembered; resuming continues from the same bytes, and failed
  transfers are retried three times with backoff before they are reported. Downloads use
  whichever network is available. Manga runs four chapters at a time and each chapter
  keeps several pages in flight, so a batch finishes in the time one chapter used to take;
  films and books share a wider queue. A saved chapter opens from one folder listing
  instead of a storage query per page.
- **Notifications** — the progress notification opens the app, and a finished chapter posts
  one line per title that opens that title when tapped. A 50-chapter batch therefore
  refreshes one notification instead of posting fifty.
- **Library** — custom collections, multi-select, add/remove from a collection, and bulk
  shelf removal. A completed download appears under **Downloaded** with its size, completion
  date and a badge on the card. Rows and files survive a restart; missing files are reported.

## Settings, backup and storage

Settings has eleven sections, and every control writes a real preference that the app reads:

| Section | What it changes |
|---|---|
| Appearance | System/Dark/Light, Material You colours, library grid/list and sort |
| Accessibility | Reduce motion (all non-essential animation), plus a statement of the app's font-scaling and touch-target behaviour |
| Reading | Manga layout, fit, page order, novel text size, line spacing and theme |
| Playback | Resume position, subtitle language and turning subtitles off, both remembered for the next episode |
| Extensions | Links to the Extensions screen and a summary of how providers feed the categories |
| Downloads | The **Active / Saved / Failed** queue with persisted order, sort, move, per-title and per-item actions, progress, global pause/resume, retries with backoff, cancel/remove and storage use; any network, ten at a time |
| Storage | Cache/extension/database sizes, per-title download usage including folder-picked downloads, orphan and stale-partial cleanup with confirmation, refresh || Network | Timeouts, a real repository connection test, the default-deny HTTPS policy for sources, redirects and extension traffic, and a list of hosts the user allowed over plain HTTP with a Block action for each |
| App Updates | GitHub Releases check, download and install |
| Backup | JSON export/restore through the system file picker |
| About | Version, what the source layer runs, built-in repositories, unsupported features |

**Backup** contains settings, repository URLs, the library, chapters/episodes, progress,
novel reading marks and collections. It excludes extension code and credentials. Android
Auto Backup and device-to-device transfer are disabled for AllFun's private app data because
credentials live in the source database; use the explicit JSON backup for user data. Import
parses the whole file before writing, refuses a newer schema, and is additive. Export and
import use SAF, so the file can live in Downloads or cloud storage.

## In-app updates

`Settings → About → App Updates` is a real client for this repository's GitHub Releases,
not a link to a browser tab.

**Checking.** `UpdateApi` calls
`https://api.github.com/repos/mjt28934/AllFun/releases/latest`. GitHub only returns a
published, non-draft, non-prerelease release there, so a commit or a bare tag can never be
mistaken for an update. The response supplies the tag, notes, publication date, APK asset
and URL, size, and the checksum — either the asset's `digest` (`sha256:…`) or the release's
`.sha256` asset, which is downloaded and parsed when present. Missing values are shown as
not published rather than invented.

**Versions.** Tags are compared numerically, component by component
(`1.0.10 > 1.0.9`), treating missing components as zero. The installed side comes from
`BuildConfig.VERSION_NAME`; `versionCode` is read from the installed package and from the
downloaded APK. The release workflow derives `versionCode` from the tag with the documented
scheme, so both values always agree.

**Automatic checks.**
- On launch, at most once per 12 hours (`UpdateRepository.CHECK_INTERVAL_MS`).
- A periodic WorkManager job every 12 hours, constrained to `NetworkType.CONNECTED`.
- The result is cached in a dedicated `updates` DataStore together with the last check
  time, so the screen opens instantly and repeated launches do not hammer the API.
- Both behaviours are user switches. Turning automatic checks off cancels the unique
  work; notification permission (Android 13+) is requested before promising a
  notification, and one low-priority notification is posted per published version.

**Downloading.** The APK is streamed from the release asset into the app cache, hashed with
SHA-256 in the same pass, and only renamed into place when the digest matches the published
one. Progress is real bytes over the HTTP body, the action can be cancelled (the partial
file is deleted), and a failed or mismatched download can be retried. Without a published
checksum the updater refuses to install instead of trusting the file.

**Installing.** Before the installer sees the file, `ApkInspector` checks:
- the package name is `app.allfun`;
- the APK's `versionCode` is greater than the installed one;
- the signing certificate is the same as the running app's (SHA-256 of the signer);
- the APK's `versionName` matches the release.

Then `PackageInstaller` copies it through a session and commits with an intent sender. The
system shows its own confirmation dialog; AllFun never installs silently and never turns
off Android's install protections. The result comes back through `InstallResultReceiver` and
is shown as "Last installation" the next time the screen opens. If "install unknown apps"
is not granted yet, the screen offers the system setting instead of failing with an opaque
error.

**Verified end to end.** A signed 0.4.0 build (versionCode 400, same keystore) was installed
with a restored library: a movie with saved progress, a novel and a manga. Inside the app,
App Updates found 0.5.0 through the real API, downloaded the published asset (11,039,153
bytes), verified its size, SHA-256, package name and signing key, opened the system's "Do
you want to update this app?" dialog, and installed it. Afterwards the package reports
`0.5.0` / `500`, the same library and progress are in the library, and the installer reported
`INSTALL_SUCCEEDED: Session installed`. The installed `base.apk` hashes to
`d2a16106…900df`, the same SHA-256 as the GitHub asset, so the running app is byte-for-byte
the published file, not a local rebuild.

## Design and motion

The visual system is Material 3-inspired and dark-first: ink surfaces (`Ink`, `InkRaised`,
`InkCard`), an amber accent, a 32/25/21 sp display-to-section scale, 16 and 22 dp shapes,
and one 20 dp content gutter on every screen. Posters carry their title and metadata below
the cover instead of over it; cards show format, the number of alternate providers and saved
progress.

One consequence worth knowing when adding a screen: a bar that sits over scrolling content
must be fully opaque. A 95–97 % bar looks like glass at rest, but as soon as a title or a
poster slides under it the letterforms show through as a ghost.

Motion is centralised in `ui/theme/Motion.kt` (140 / 220 / 320 ms with shared easing):
tab switches cross-fade while pushed screens slide in, the bottom bar's pill glides to the
selected destination, cards scale slightly on press, shelves fade/slide in as real content
arrives, progress bars animate, and descriptions expand smoothly. Shimmer skeletons appear
only while a request is genuinely running. `Settings → Accessibility → Reduce motion`
(or Android's animator duration scale) turns all of it off; code checks
`LocalReduceMotion` before every non-essential animation.

## Accessibility

The UI follows the system font scale (text wraps rather than clipping), keeps interactive
targets at 48 dp or larger, gives icons spoken labels, uses logical focus order, and never
encodes status in colour alone. Errors are sentences with optional raw details. Reduce motion
turns off non-essential animation, including navigation cross-fades. Portrait and landscape
both lay out; the library switches between grid and list.

## Adding a source in code

```kotlin
class MySource(private val http: Http) : MediaSource() {
    override val id = "my-source"
    override val name = "My Source"
    override val type = SourceType.MANGA

    override suspend fun browse(catalog: String?, page: Int): List<MediaStub> = ...
    override suspend fun search(query: String, page: Int): List<MediaStub> = ...
    override suspend fun details(key: String): MediaDetails = ...
    override suspend fun units(key: String): List<UnitStub> = ...
    override suspend fun pages(key: String, unitId: String): List<String> = ...   // manga only
    override suspend fun chapterText(key: String, unitId: String): String? = null // text sources
    override suspend fun chapterBody(key: String, unitId: String): String? = null // HTML sources
    override val chaptersAreRemote: Boolean get() = false                         // network text
    override suspend fun stream(key: String, unitId: String, payload: String?): StreamInfo? = null
}
```

Register it in `SourceHub.instance()` and add a `SourceEntity` row. Optional hooks are
ignored by kinds that don't need them, which is why one interface covers a manga scraper,
an EPUB library and a video addon.

## Architecture

```
app/src/main/java/app/allfun/
├── AllFunApp.kt              Application + AppContainer bootstrap
├── MainActivity.kt           edge-to-edge Compose host
├── data/
│   ├── AppContainer.kt       manual DI graph (swap for Hilt later)
│   ├── db/                   Room: media, episodes, progress, sources (schema v8)
│   ├── model/                MediaKind, sources DTOs
│   ├── content/              ContentRepository + ContentModels: the three categories,
│   │                         aggregation, dedupe, caching, pagination, unified search
│   ├── source/               MediaSource + local/Jellyfin/Stremio + SourceHub
│   ├── extension/            ExtensionManager (APKs), ExtensionRepository (indexes),
│   │                         NovelPluginHost (LNReader JS)
│   ├── backup/               JSON export/import of settings, library and progress
│   ├── epub/                 dependency-free EPUB parser (OPF spine, nav/NCX titles, cover)
│   ├── importer/             EPUB and CBZ/ZIP import, SAF video tree import
│   ├── repo/                 LibraryRepository (single write path), progress, sources
│   ├── net/                  OkHttp + kotlinx.serialization helpers, UserError mapping
│   ├── update/               GitHub Releases API, version compare, download + SHA-256,
│   │                         APK inspector, PackageInstaller session, notifier, worker
│   └── settings/             DataStore preferences (including preferred sources)
├── ui/
│   ├── AllFunRoot.kt         routes + five-tab bottom bar (sliding pill) + transitions
│   ├── category/ search/ detail/ library/ extensions/ settings/
│   ├── update/               App Updates screen and its ViewModel
│   ├── reader/               manga (vertical/paged/zoom) and novel (WebView) readers
│   ├── player/               Media3 ExoPlayer
│   └── theme/ components/
└── (top level)               eu/kanade/tachiyomi/** — the host ABI extension APKs link to

app/src/test/java/app/allfun/data/content/   category, dedupe and format unit tests
app/src/test/java/app/allfun/data/source/    Tachiyomi page-conversion unit tests
app/src/test/java/app/allfun/data/update/    version and release-parsing unit tests
app/src/main/assets/lnreader/                offscreen plugin runtime + bundled JS libraries
```

**Unified data model.** One `media` table with a `MediaKind`, an `episodes` table used for
manga chapters, novel chapters *and* TV episodes, and one `progress` row per title.
`position`/`total` mean pages for manga, a 0..1000 scroll fraction for novels and
milliseconds for video — the Continue row only needs the ratio.

**Stable ids.** Media ids are UUIDv3 hashes of `sourceId|sourceKey`, episode ids of
`mediaId|sourceUnitId`, so re-fetching a source never orphans progress.

**Source writes go one way.** A card from a category or from search →
`LibraryRepository.savePreview()` → a `media` row (+episodes) → navigate by media id.
Detail and readers only read the database, so a source disappearing never orphans progress.

**Categories are a view, providers are the storage.** `ContentRepository` turns enabled
`SourceEntity` rows into the three category feeds. It fetches the matching sources in
parallel (bounded to six requests, 15 s per request, 45 s per feed), publishes partial
feeds as answers arrive, merges duplicate titles while keeping every confirmed provider,
and labels failures per provider instead of failing the category. A merged title is led by
the provider holding the most chapters or episodes, compared only for the duplicate groups
on the first screenful and bounded to 32 provider lookups per pass, so a browse grid never
becomes one chapter request per card; the `+N` badge and the detail page's source selector
keep listing every provider. Search fans out to every
compatible source and groups the same way, with a 30 s budget so an unreachable provider
cannot stall the screen. Source confirmation on the detail page uses the same rule: only an
exact title match marks a provider available, and the preferred provider is stored per
title in DataStore.

## Build

Requirements: JDK 17, Android SDK 35.

```powershell
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

`local.properties` must point at your SDK (`sdk.dir=...`); Android Studio writes it for you.
The project is a single `:app` module on purpose for milestone 1 — packages are already
split so `core/data/feature` modules can be extracted without moving logic.

The build on the machine that produced this used a Google Maven mirror because
`dl.google.com` was unreachable; `settings.gradle.kts` lists it as a fallback *after*
`google()`, so normal networks are unaffected. GitHub-hosted runners use the normal
`google()` repository.

### Versioning

Versions are semantic, and the tag is the single source of truth:

| Tag | `versionName` | `versionCode` |
|---|---|---|
| `v0.4.0` | `0.4.0` | `400` |
| `v0.5.0` | `0.5.0` | `500` |
| `v0.5.1` | `0.5.1` | `501` |
| `v0.6.0` | `0.6.0` | `600` |
| `v0.7.0` | `0.7.0` | `700` |
| `v0.7.1` | `0.7.1` | `701` |
| `v1.0.0` | `1.0.0` | `10000` |
| `v0.12.0` | `0.12.0` | `1200` |
| `v0.12.1` | `0.12.1` | `1201` |
| `v0.12.2` | `0.12.2` | `1202` |
| `v0.12.3` | `0.12.3` | `1203` |
| `v0.12.4` | `0.12.4` | `1204` |
| `v0.12.5` | `0.12.5` | `1205` |
| `v0.12.6` | `0.12.6` | `1206` |
| `v0.13.0` | `0.13.0` | `1300` |
| `v0.13.1` | `0.13.1` | `1301` |
| `v0.13.2` | `0.13.2` | `1302` |
| `v0.13.5` | `0.13.5` | `1305` |
| `v0.13.6` | `0.13.6` | `1306` |
| `v0.14.0` | `0.14.0` | `1400` |
| `v0.14.1` | `0.14.1` | `1401` |
| `v0.14.2` | `0.14.2` | `1402` |
| `v0.15.0` | `0.15.0` | `1500` |
| `v0.15.1` | `0.15.1` | `1501` |
| v0.16.0 | `0.16.0` | `1600` |
| v0.16.1 | `0.16.1` | `1601` |
| v0.17.0 | `0.17.0` | `1700` |
| v0.17.1 | `0.17.1` | `1701` |
| v0.17.3 | `0.17.3` | `1703` |
| v0.17.5 | `0.17.5` | `1705` |
| v0.18.0 | `0.18.0` | `1800` |
| v0.18.2 | `0.18.2` | `1802` |
| v0.18.3 | `0.18.3` | `1803` |
| v0.19.0 | `0.19.0` | `1900` |
| v0.19.1 | `0.19.1` | `1901` |
| v0.19.2 | `0.19.2` | `1902` |
| v0.19.3 | `0.19.3` | `1903` |
| v0.19.4 | `0.19.4` | `1904` |
| v0.20.0 | `0.20.0` | `2000` |
| v0.20.1 | `0.20.1` | `2001` |
| v0.21.2 | `0.21.2` | `2102` |
| v0.21.3 | `0.21.3` | `2103` |
| v0.21.4 | `0.21.4` | `2104` |

`versionCode = major * 10000 + minor * 100 + patch`. The release workflow computes both
from the tag and passes `-PappVersionName` / `-PappVersionCode` to Gradle, so the APK can
never disagree with its release. Local builds fall back to `0.21.4` / `2104`.

The first published build was numbered 1.0.0; it has been renumbered and re-published as
0.4.0, the three-category redesign is 0.5.0, the UI/motion redesign is 0.6.0, and the
navigation, library and download rebuild is 0.7.0, and 0.7.1 polishes the bottom bar. The
numbering is now monotonic again (0.4.0 → 0.5.0 → 0.6.0 → 0.7.0 → 0.7.1 → …), so installs upgrade in place.

### Release process

Publishing a version takes one push of a tag; no APK is uploaded by hand.

```bash
git tag -a v0.7.1 -m "AllFun 0.7.1"
git push origin v0.7.1
```

What `.github/workflows/release.yml` does with that push:

1. Validates the tag against `vMAJOR.MINOR.PATCH` and rejects anything else.
2. Runs the unit tests.
3. Builds and signs the release APK with the tag's version.
4. Verifies the artifact with `aapt2` (package `app.allfun`, matching `versionName` and
   `versionCode`) and `apksigner` (a real v2 signature, not the debug key).
5. Writes `AllFun-<version>-release.apk.sha256` in `sha256sum` format.
6. Creates a **draft** GitHub Release. Notes come from `docs/releases/<tag>.md` when that
   file exists; otherwise they are generated from the commits since the previous tag.
7. Uploads the APK and the checksum to the draft, then verifies both assets and re-downloads
   the published checksum to compare it with the freshly built APK.
8. Publishes the release as **latest** and confirms GitHub agrees before finishing.
9. Attaches the signed APK and checksum to the workflow run for 90 days.

A failure before publishing leaves the release as a draft, or creates nothing at all if it
happens earlier — either way nothing becomes public, and the app's `releases/latest`
endpoint keeps pointing at the previous version. Fix the cause, move the tag (or delete it
and tag the fixed commit), and push again; the workflow replaces its own draft. A version
that has already been published is never overwritten: bump the patch number instead.

Optional curated notes live in `docs/releases/<tag>.md` (`docs/releases/v0.17.5.md` is
this release). If that file has no install heading, the workflow appends a short install
block with the asset names and the in-app path.

### Signing

Release builds are signed with one fixed keystore, which is what allows an installed AllFun
to be updated instead of replaced. Certificate SHA-256:

```
77def786ae61b45f030689aa8d41835033aa6d668ef00f00f2f749b5e68868c2   CN=AllFun
```

The identity has been used since the first signed builds (0.2 onward), so APKs from
GitHub update an existing install in place.

Locally, signing reads `keystore.properties` and `keystore/allfun-release.jks` from the
project root. Both are git-ignored and must never be committed. `keystore.properties`
contains:

```properties
storeFile=keystore/allfun-release.jks
storePassword=…
keyAlias=allfun
keyPassword=…
```

CI gets them from repository secrets; no key material is stored in the repository:

| Secret | Contents |
|---|---|
| `KEYSTORE_BASE64` | base64 of `allfun-release.jks` |
| `KEYSTORE_PASSWORD` | the keystore password |
| `KEY_ALIAS` | `allfun` |
| `KEY_PASSWORD` | the key password |

Set them from the project root without printing the values:

```powershell
# base64 the keystore, copy the clipboard value into the secret
$b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes("keystore\allfun-release.jks"))
$b64 | gh secret set KEYSTORE_BASE64
gh secret set KEYSTORE_PASSWORD
gh secret set KEY_ALIAS
gh secret set KEY_PASSWORD
```

The release workflow fails with a named error if any secret is missing, and never echoes
their contents.

**Owner action:** back up `allfun-release.jks` and both passwords somewhere durable (a
password manager plus offline copy). Losing the key means future APKs cannot be installed
as updates over existing ones; recovering would require a new application id or an
uninstall, which erases the library.

### GitHub Actions

`.github/workflows/ci.yml` runs on every push to `main`, on pull requests and on demand:
JDK 17 (Temurin), Android SDK with `platforms;android-35` and `build-tools;35.0.0`,
Gradle with dependency caching, `:app:testDebugUnitTest`, `:app:assembleDebug`, the debug
APK as an artifact, and on failure a job summary plus the test reports. Concurrent runs for
the same ref are cancelled.

`.github/workflows/release.yml` runs on `v*.*.*` tags with `contents: write`. It is never
cancelled mid-run, because a half-published release is worse than a slow one. It uses the
same JDK/SDK/caching setup, computes the version, restores the keystore, tests, builds,
verifies, checksums, drafts, verifies the draft, publishes, and confirms the result.

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| Release run fails: `Repository secret KEYSTORE_BASE64 is not set` | One of the four signing secrets is missing. Set them as shown under [Signing](#signing). |
| Release run fails at **Verify the APK** with `CN=Android Debug` | The signed build did not receive the keystore; check `KEYSTORE_*` and that the workflow's `keystore.properties` step ran. |
| Tag pushed but no workflow ran | The tag must match `vMAJOR.MINOR.PATCH` exactly (`v0.5.0`, not `0.5.0` or `v0.5`). Tags also have to be pushed explicitly: `git push origin <tag>`. |
| App says "No stable release has been published yet" | The release is still a draft or marked prerelease, or only commits/tags exist. GitHub's `releases/latest` endpoint returns neither. Publish the release. |
| Update check fails with a 403 or rate-limit message | GitHub allows 60 unauthenticated API requests per hour per IP. Checks are cached for 12 hours; try again later or from another network. |
| "Allow Installs" instead of "Install Update" | Android has not granted AllFun the *install unknown apps* app-op. The button opens the system screen; return and install. The confirmation dialog still appears. |
| "That APK is signed by a different key…" | The installed copy came from a debug build or a different keystore. Uninstall once (this erases local data) and install the GitHub release. |
| Download is discarded with a SHA-256 mismatch | The asset did not match its published checksum. Retry; if it repeats, the release itself is wrong — do not bypass the check. |
| Download progress stays at 0% | The asset host is unreachable or the release asset is missing. The error text names the HTTP status. |
| Build prints `R8: An error occurred when parsing kotlin metadata` | R8 in AGP 8.7 is older than Kotlin 2.2. It is a warning, not a failure; the build continues. |
| A source answers with `Content-Encoding: zstd` and the app stops | Fixed in 0.5.0 by keeping `com.squareup.zstd.**` in `proguard-rules.pro`; R8 had stripped the JNI compressor that OkHttp 5 needs. |
| Local build cannot reach `dl.google.com` | The Aliyun Google mirror in `settings.gradle.kts` is already a fallback after `google()`. |
| A chapter or film download fails with "the downloads folder refused" | The picked folder rejected the write. Choose it again in Settings → Downloads, or switch to app storage. Before 0.15.0 the same failure was reported as a network problem and every manga page in a picked folder failed. |
| A torrent stays at `Buffering torrent 0%` and then fails | The infohash has no reachable peers, or the addon returned a stale hash. The buffering line says whether anything answered: "no trackers and no DHT nodes" means the magnet could not reach a swarm at all, while "peers, no seeds" means it did and none of them hold the file. "Waiting for peers" with a tracker count means the announce URLs are known but nobody answered them. Use **Choose another stream** to pick another release; the message and **Technical details** name the libtorrent error. |
| A torrent download is slow or stays queued | Torrent downloads need reachable peers and enough free storage. The queue keeps partial pieces when paused; try another release if the torrent has no peers. |

## Not built yet

Honest list, roughly in priority order:

1. **Cross-device tracking** — AniList/MAL for manga and novels and Trakt for video, with
   explicit per-provider and per-action sync controls. No tracker account is connected today.
2. **Declarative sources** — a JSON extension format (`{ "search": "/s?q={query}",
   "selectors": … }`) for sites that need no code, since `MediaSource` is already the
   boundary.
3. **UI and instrumentation tests** — JVM unit tests cover version comparison, release
   parsing, category/dedupe/format mapping, Tachiyomi page conversion, the torrent helpers,
   Stremio resource support, download queue rules, EPUB parsing, CBZ page order and archive
   filtering, backup compatibility, chapter-number and skip-rule logic, source-migration
   matching and Room migration SQL.
   Compose/UI and on-device instrumentation tests are not written yet.
4. **Immersive player** — fullscreen gesture controls (double-tap seek, brightness and
   volume swipes) and a custom track menu are not implemented; playback itself runs in a
   media session service and enters picture-in-picture.

## Legal note

AllFun is a client. It ships no catalogue and no sample media: there are no bundled books,
manga or demo library rows, and every title on the shelf came from a source the user added.
Jellyfin and local files are your own media. Stremio addons and extensions are supplied by
the user; the app only follows their protocols, including the torrent results those addons
return, and ships no catalogue of its own.

Demo screenshots for the video path were taken against a **local mock addon** in
[`tools/stremio-mock/`](tools/stremio-mock/): generated posters, one demo film and one demo
series, and a real MP4 test clip (*Big Buck Bunny*, CC BY 3.0, Blender Foundation) with a
WebVTT subtitle — not against a real catalogue.
