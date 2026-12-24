# Lorebox

A native Android app for reading comics, books and novels, and for watching films, shows and animation — in one library. Built with Kotlin and Jetpack Compose. Everything on your device stays on your device: no account, no sync, no telemetry.

Material You (dynamic colour from the wallpaper on Android 12+):

| Home — light | Home — dark | Add-ons | Library |
| --- | --- | --- | --- |
| ![Home in light mode with dynamic Material You colours](artifacts/shots/my_home_light.png) | ![Home in dark mode with dynamic Material You colours](artifacts/shots/my_home_dark.png) | ![Add-ons tab with store search, segmented filter and extension cards](artifacts/shots/my_addons_light.png) | ![Library with Material 3 tabs and cover cards](artifacts/shots/my_library_light.png) |

Older screenshots from earlier builds, kept to show features (title shelves, readers, novel plugins); their theme predates the Material You refresh:

| Home — title shelves | Home — Movies & shows | Home — Comics & manhwa | Home — Books & novels |
| --- | --- | --- | --- |
| ![Home shelves with covers from Cinemeta, MangaDex and Project Gutenberg in one feed](artifacts/shots/v6_paper_for_you_shelves.png) | ![Home Movies & shows tab with Cinemeta movie and series shelves](artifacts/shots/v6_paper_movies.png) | ![Home Comics & manhwa tab with MangaDex Popular and Latest shelves](artifacts/shots/v6_paper_comics.png) | ![Home Books & novels tab with Project Gutenberg shelves](artifacts/shots/v6_paper_books.png) |

| All sources | Book details | Novel plugins in Add-ons | Novel source on Home |
| --- | --- | --- | --- |
| ![All sources list with kind filter chips](artifacts/shots/v6_paper_all_sources.png) | ![Book details with kind overline](artifacts/shots/v4_paper_detail.png) | ![LNReader plugins section in the Add-ons tab with installed-first cards and Install buttons](artifacts/shots/v8_paper_addons_store_more.png) | ![Home with a Royal Road Popular shelf of novel covers](artifacts/shots/v7_paper_royalroad_shelf.png) |

| Comic reader | Book reader | Video player | Search |
| --- | --- | --- | --- |
| ![Comic reader with dark chrome](artifacts/shots/v4_paper_comic.png) | ![Book reader in Paper reading theme](artifacts/shots/v4_paper_book.png) | ![Video player with always-dark controls](artifacts/shots/v4_paper_player.png) | ![Search results across sources](artifacts/shots/v4_paper_search.png) |

| Novel details with chapters | Chapter text in the book reader |
| --- | --- |
| ![Mother of Learning details from the Royal Road plugin with genres, summary and 109 chapters](artifacts/shots/v7_paper_royalroad_detail.png) | ![Mother of Learning chapter one in the book reader](artifacts/shots/v7_paper_royalroad_reader.png) |

## What it does

**One Home for everything** — the main screen has a search bar and four tabs: **For you**, **Movies**, **Comics** and **Books** (short labels for movies & shows, comics & manhwa and books & novels). Home shows **titles, not sources**: every tab is a feed of cover rows pulled from the catalogs of each installed add-on (Stremio add-ons, Komikku extensions, LNReader plugins, Lorebox plugins) and the built-in sources, each row labelled with the source it came from. *For you* mixes one row from every add-on across all kinds, after your Continue hero, updates and files on device; each kind tab shows up to two rows per source of that kind. A tap on a cover opens the title, and **See all** on a row opens that source straight at that section. One add-on can't flood the feed: a Komikku extension contributes only one shelf however many language sources it exposes, and the rest of its sources stay under **All sources** at the bottom of the tab. A source that doesn't answer keeps its row with a **Try again** button while the other rows load normally. The bottom dock has three tabs: **Home**, **Add-ons** and **Library**.

**Read comics** — vertical webtoon-style scroll, or paged left-to-right / right-to-left. Progress is tracked per page; a chapter counts as read when you reach its last page, and "Next chapter" appears at the end of each one.

**Read books and novels** — EPUB (chapters, headings, inline formatting, images), PDF and TXT on device, and serialised web novels from online sources. Adjustable type size and reading theme (Paper, Sepia, Night); chapter-to-chapter flow; chapter list.

**Watch films and shows** — direct HTTP(S) and HLS streams play in-app with ExoPlayer. Episodes, durations, resume position and watched state are tracked like chapters. A stream picker lists every link a source offers and says plainly when a link can't be played.

**One library** — Follow series, keep a reading/watching history, jump back in, and pick up exactly where you left off from the Continue hero on Home. Comic and book chapters from online sources can be saved for offline reading.

**On device** — your own files: CBZ/ZIP/images, PDF, EPUB, TXT, and video in MP4, M4V, MKV, WEBM, MOV, TS, M2TS and FLV. Added files appear in Library → On device.

### Appearance

Lorebox follows **Material You**. On Android 12 and later it takes its colours from your wallpaper (dynamic colour); on older versions it uses the Material 3 baseline palette. It opens in dark mode by default, and the theme button at the top right of Home switches between light and dark; the gear button next to it opens **Settings**, where you can pick **Paper** (light), **Midnight** (dark) or **System** (follow the device's light/dark setting). The choice is remembered on your device. Screens use stock Material 3 components — tabs, segmented buttons, tonal cards, list items, outlined fields, dialogs and snackbars — with Material 3 typography and a rounder Material You shape scale (cards and sheets with large corners, softly rounded small pieces) and sentence-case labels instead of tracked capitals. The bottom dock floats over the page as a rounded pill, with a spring-animated Material 3 selection pill, and slides away on pages outside the three tabs. Movement follows Material 3 motion: switching tabs crossfades with a slight scale (fade through), opening a title or source slides the new page a short distance from the right (shared axis) and back reverses it, and covers fade in as they load.

The video player and comic reader always use the dark colour scheme so artwork, frames and controls stay legible on black, whichever app theme is on. The book reader keeps its own reading themes (Paper, Sepia, Night) independent of the app theme.

### Settings and updates

The gear button at the top right of Home (left of the light/dark toggle) opens **Settings**:

- **Appearance** — Paper, Midnight or System, as above. System follows the phone's light/dark setting live, so the app switches with the device.
- **Updates** — the app checks [AllFun on GitHub Releases](https://github.com/mjt28934/AllFun/releases) for the newest published build (drafts and pre-releases are ignored). When a newer version exists, a snackbar on launch says so with an **Update** button that opens Settings; nothing downloads until you tap **Download update** there. The download shows its progress, then **Install update** hands the APK to Android's own package installer, which asks you to confirm. The first time, Android asks you to allow installs from Lorebox (Settings → Install unknown apps); the app opens that screen for you and says what to do when you come back. Your library, follows, progress and add-ons stay as they are. The automatic check on launch can be turned off with **Check automatically on launch**; **Check again** and **Check for updates** check on demand. Updates only install over a copy signed with the same key, so release builds update release builds and debug builds update debug builds — a debug build can't update a release-signed copy, or the other way round. Releases from 0.3.1 on are signed with a release key; if you installed the debug build of 0.2 or 0.3, uninstall it once before installing 0.3.1.
- **Storage & privacy** — shows how much space cached covers and artwork take, with a **Clear** button that empties the image cache, plus a plain note that your library, follows, progress, downloads and add-ons stay on the device.

### Where content comes from

Lorebox is a reader and player; it does not bundle content. You choose the sources:

| Source | What it offers |
| --- | --- |
| **MangaDex** (built in) | Public manga/comic catalog — browse, search, chapter pages |
| **Project Gutenberg** (built in) | Over 75,000 public-domain ebooks — EPUB and plain text |
| **Internet Archive Films** (built in) | Public-domain feature films and classic TV from archive.org |
| **Komikku extensions** (install right from the Add-ons tab) | Community Komikku/Tachiyomi-format extensions from the public Keiyoushi and Yuzono repositories — browse, search, details, chapter lists and pages |
| **LNReader plugins** (install right from the Add-ons tab) | Community JavaScript novel plugins from the public [LNReader plugin repository](https://github.com/LNReader/lnreader-plugins) — browse, search, novel details, chapter lists and chapter text |
| **Stremio add-ons** (you install) | Browse catalogs and play streams served as direct HTTP(S)/HLS links |
| **Lorebox plugins** (you install) | Any HTTP server speaking the small JSON protocol in [docs/PLUGINS.md](docs/PLUGINS.md) |

### What Lorebox does not do

- It ships **no scrapers for pirate or aggregator sites**, and none are provided separately. Add-ons and extensions are ones you choose to install; the built-in sources are public catalogs only. Extensions are third-party code written for the sites they scrape — install ones you trust, and respect the terms and laws that apply where you are.
- **Not every LNReader plugin works.** Lorebox runs LNReader-format plugins in an embedded JavaScript engine (QuickJS) with a small host layer for `fetch`, `cheerio`/`htmlparser2`, `dayjs` and persistent storage, so catalogs, search, novel details, chapter lists and chapter text work for plugins built on those. Plugins that need something the host doesn't provide fail with a readable message instead of silently returning nothing: AES-GCM chapter decryption (`@libs/aes`), the plugin's protobuf/gRPC helpers (`fetchProto`), in-app browser checks (`fetchViaWebview`), and Cloudflare/captcha-protected sites. Custom CSS is ignored. Only the plugins listed in the repository at install time can be installed, and they are third-party code — install ones you trust.
- **Not every Komikku extension feature runs.** Browsing, search, title details, chapter lists and page images are wired up. Custom per-source settings screens, filter sheets and interactive captcha solving are skipped, and some sites may block the app or need an extension update. Extensions built against the newest extension-lib (1.7+) may also need changes Lorebox doesn't have yet; the installer says so when that happens.
- **Torrent streams are not supported.** A Stremio stream that only offers an `infoHash` is listed with an explanation instead of being played. The same goes for YouTube (`ytId`) streams.
- `externalUrl` streams aren't played in-app; they open in your browser.
- **DRM-protected books and videos aren't handled** — fit for public-domain, DRM-free and Creative Commons works.
- Plugins must be running somewhere Lorebox can reach (your computer, a LAN device, or a server you control). Nothing is bundled or auto-installed.

## Trying it

A ready-to-install signed release build is attached to [AllFun 0.3.1 on GitHub Releases](https://github.com/mjt28934/AllFun/releases/tag/v0.3.1) as `Lorebox.apk` (Android 8.0+, API 26+); the same file is in the repo's working tree at `artifacts/Lorebox.apk` (not tracked in git). Install it with `adb install Lorebox.apk` or by copying it to your phone. If a debug build of 0.2 or 0.3 is installed, uninstall it first (the signatures differ).

1. **Start from Home** — open **For you** or a kind tab and tap any cover: the rows are the catalogs of the built-in sources (MangaDex, Project Gutenberg, Internet Archive Films) and of whatever add-ons you've installed. **See all** on a row opens that source at that section so you can browse further or search inside it; **All sources** near the bottom lists every source in one place, filtered by kind.
2. **Add a Stremio add-on** from the **Add-ons** tab on the bottom dock by pasting its `manifest.json` address, e.g. `https://v3-cinemeta.strem.io/manifest.json` for movie and series catalogs (Cinemeta is a catalog add-on: it lists titles and episodes, but doesn't serve streams — a streaming add-on that returns direct links does). Its catalogs show up as title rows under **For you** and **Movies & shows** as soon as it's installed, and its titles are searchable too. Catalogs that can't be requested without an extra Lorebox doesn't have (Cinemeta's by-year and last-videos lists, for example) are left out instead of failing.
3. **Add your own files** from Library → On device, or the + button next to On device on Home.

### Installing from the Add-ons tab

The **Add-ons** tab (bottom dock) is the store. There is no separate store page to open: the two catalogs load right on the tab and each entry has its own **Install** button.

- At the top is one search box that covers both catalogs at once — type an extension, source or plugin name (e.g. `MangaDex`, `Madara`, `Royal Road`, `wuxia`). While a search runs, every match is shown under its catalog heading, and a catalog with no matches steps aside when the other one has some.
- A segmented control underneath narrows the list to **All**, **Extensions** (Komikku) or **Plugins** (LNReader), and a **Language** dropdown picks one language. Installed entries are always listed first. Extensions marked mixed or adult are hidden until you turn on **Show adult & mixed content**.
- With no search running, **All** shows the first ten cards of each catalog followed by a **Show all …** pill that opens that catalog's full list.
- Below the lists are **Add by address** (paste a Stremio addon's `manifest.json` link or a Lorebox plugin's base address), the **Installed** list for everything you've added, and **How add-ons work**.

**Komikku extensions.** The extension catalog loads the live indexes of the [Keiyoushi](https://github.com/keiyoushi/extensions) and [Yuzono](https://github.com/komikku-app/extensions) repositories and merges them by package name.

- Tap **Install** to download that extension's APK from its repository's GitHub release. The APK is kept in the app's private storage and loaded directly, never installed as a system package. Its titles appear on Home as a shelf (one per extension, even when it has many language sources), and all of its sources are listed in Search and under **All sources**, tagged **Komikku**.
- Installing **MangaDex** adds 62 language sources; browsing Popular or Latest, searching, opening a series and reading its chapters all run through the extension.
- Remove it again from the **Remove** button on its card (in the list or under Installed); the APK is deleted and its sources disappear from Home and Search. Series you already follow from it stay in your library.

**LNReader plugins.** The plugin catalog reads the index that the [LNReader plugin repository](https://github.com/LNReader/lnreader-plugins) publishes (the `plugins` branch) and lists the plugins in it — several hundred, in many languages.

- Tap **Install** to download that plugin's single JavaScript file into the app's private storage. Lorebox starts it once to check that it runs, then it becomes a novel source: its *Popular* (or *Latest*) shelf appears on Home under **For you** and **Books & novels**, and the source is listed in Search and under **All sources**, tagged **LNReader**. Browse, search inside the source, open a novel (cover, author, status, genres, summary, chapter list) and read chapters in the book reader.
- Plugins are started lazily on the device when a source is used and talk to their website through Lorebox's own network stack — one plugin never sees another plugin's data.
- When a plugin can't do something (a chapter is encrypted with AES, the site only serves a protobuf/gRPC API, or asks for a browser check or captcha), the source shows a readable message saying so. **How add-ons work** at the bottom of the tab repeats this before you install.
- Remove a plugin with **Remove** on its card; its script and saved data are deleted. Novels you already follow stay in your library.

Nothing comes preinstalled: the catalogs are fetched only when you open the Add-ons tab, an extension or plugin is downloaded only when you tap Install, and no store file ships inside the APK.

### Trying the example plugin

The repository includes a dependency-free demo plugin that serves original content in all three kinds — comic, novel and film:

```bash
python plugins/example_lorebox_plugin.py                        # comics  on port 8765
python plugins/example_lorebox_plugin.py --kind novel --port 8766
python plugins/example_lorebox_plugin.py --kind film  --port 8767
```

Then enter the address under **Add-ons** (bottom dock):

| Where the plugin runs | Address to enter |
| --- | --- |
| Android emulator, plugin on the same computer | `http://10.0.2.2:8765` (and `:8766`, `:8767`) |
| Phone on the same Wi-Fi, plugin on your computer | `http://<computer's LAN IP>:8765` |
| Any device, after `adb reverse tcp:8765 tcp:8765` | `http://127.0.0.1:8765` |

Lorebox fetches the manifest as soon as you tap Install, so a wrong address or bad manifest fails right away with a readable message. Remove an add-on from the same screen; your follows and history are kept.

## Building from source

Requirements: JDK 17+ and the Android SDK with platform 35. `local.properties` (or `ANDROID_HOME`) must point at your SDK.

```bash
# debug APK → app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleDebug

# release APK → app/build/outputs/apk/release/app-release.apk
./gradlew :app:assembleRelease

# install on a connected device or emulator
./gradlew :app:installDebug

# unit tests (94 tests, JVM only, no device needed)
./gradlew :app:testDebugUnitTest
```

On Windows use `gradlew.bat`. Release builds are signed with a keystore of your own: put `keystore.properties` in the repo root with `storeFile`, `storePassword`, `keyAlias` and `keyPassword` (gitignored; keep the keystore itself outside the repo). Without that file, `assembleRelease` produces an unsigned APK. Releases built here are signed with the release key of the AllFun project; keep the keystore and its passwords safe, because future updates must be signed with the same key. The unit tests cover the source models, the extension-store and LNReader plugin-store catalog parsing, filters and language labels, the Stremio addon client (including skipping catalogs that need extras Lorebox can't send), Home's shelf selection rules and shelf cache, the plugin client, EPUB/TXT/HTML parsing and text formatting against a loopback HTTP server, the chapter-HTML-to-text cleanup used for LNReader chapters, and the updater's version comparison and GitHub release parsing. Loading an extension APK or running a plugin script needs an Android device or emulator, so that part is not in the JVM tests.

## Project layout

```
app/src/main/java/com/lorebox/app/
  data/            models, local file parsers (EPUB, PDF, TXT, CBZ), HTTP, library repository
  data/source/     built-in catalogs, Stremio addon client, Lorebox plugin client, Home shelf selection and cache
  data/source/komikku/  extension store, DexClassLoader runtime and source adapter
  data/source/lnreader/ LNReader plugin store, QuickJS plugin runtime (host.js + bundled libs in assets/lnreader/) and source adapter
  data/update/     in-app updater: GitHub Releases check, APK download and hand-off to Android's installer
  ui/              Compose screens: home (tabs of title shelves + For you), all sources, add-ons (inline Komikku extension and LNReader plugin catalogs, by-address install, installed list), library, series detail, readers, player, search, settings (appearance, updates, image cache)
app/src/main/java/eu/kanade/tachiyomi/   host implementation of the extension API (network, models, HttpSource)
app/src/main/java/uy/kohesive/injekt/    small Injekt shim used by extension bases
app/src/main/java/androidx/preference/   in-memory PreferenceScreen stubs
app/src/test/      JVM unit tests
docs/PLUGINS.md    Lorebox plugin protocol (v1)
plugins/           example plugin (Python stdlib only)
artifacts/         release APK and device screenshots
```

### Komikku extension support

Komikku/Tachiyomi extensions are ordinary Android APKs whose classes target the `eu.kanade.tachiyomi.*` API. Lorebox includes a host implementation of that API (Apache-2.0, based on the Mihon/Tachiyomi extensions-lib and Komikku's extension-lib work) so those APKs can run without being installed: the app downloads the APK, loads its `SourceFactory` through a `DexClassLoader`, and adapts each source to Lorebox's own `Source` interface. The host provides the default OkHttp client and interceptors the Keiyoushi extension bases look for, a shared JSON instance via the Injekt shim, and the `HttpSource` surface (catalogues, search, details, chapters, pages, image requests).

Extensions come in two shapes: some register a `SourceFactory` that builds their sources, others register a ready-made `Source` directly; the runtime accepts both. Newer extensions keep per-chapter data (such as the URL or memo the site needs) on the chapter object itself, so the adapter keeps the exact chapter objects an extension returned and hands them back when it asks for that chapter's pages, refreshing them through the extension if the app was restarted in between.

Known gaps: extension settings screens, filter sheets, WebView-based challenges/captcha and some extension-lib 1.7 features are not implemented; extensions that rely on them can still browse if they have fallbacks, and otherwise show a readable error. Extension code is third-party and unsigned from Lorebox's point of view — the store verifies only that the download is an APK with the expected package name, and runs it in-app with the app's own permissions.

## Privacy

- Follows, reading/watching progress, history, downloads and local-file references are stored only in the app's private storage on your device (`allowBackup="false"`, so they aren't included in Android cloud backups). Nothing is sent anywhere else.
- The app talks only to the catalogs and add-ons you open: MangaDex, Project Gutenberg, archive.org, the Keiyoushi/Yuzono repository catalog and the extension APK you choose to install (from that repository's GitHub releases), the LNReader plugin repository index and the plugin script you choose to install, and whatever add-on addresses you install.
- Installed extension APKs live only in the app's private storage (`files/extensions/`) and are deleted when you remove the extension. Installed LNReader plugin scripts live in `files/lnreader/<plugin>/plugin.js`, each with its own small preferences file, and are deleted together with that file when you remove the plugin.
- The updater's only network call is an unauthenticated request to `api.github.com` for the latest AllFun release; a downloaded update APK is kept in the app's own external files folder (`Android/data/com.lorebox.app/files/updates/`) and removed when you update or when the app clears old update files. You can turn the launch check off in Settings.
- No analytics, no crash reporting, no accounts.

## Notes

- Lorebox is a personal project and not affiliated with MangaDex, Project Gutenberg, the Internet Archive, Stremio, Keiyoushi, Yuzono/Komikku, Mihon/Tachiyomi, LNReader, or any add-on, extension or plugin author. Respect the terms and laws that apply where you are.
- The Komikku extension runtime is built on the Mihon/Tachiyomi extensions-lib API (Apache License 2.0) and Komikku's extension-lib fork; extension catalogs come from the Keiyoushi and Yuzono repositories and remain the property of their authors.
- LNReader plugins run in [QuickJS for Android](https://github.com/taoweiji/quickjs-android) (`io.github.taoweiji.quickjs:quickjs-android`, Apache License 2.0) with a small host layer and bundled copies of cheerio/htmlparser2 and dayjs (MIT) in `assets/lnreader/`; the plugins themselves are downloaded on demand from the LNReader plugin repository and remain the property of their authors.
- Package id `com.lorebox.app`; version 0.3.1 (release build signed with the AllFun release key). The project is published on GitHub as [AllFun](https://github.com/mjt28934/AllFun); the app itself is still named Lorebox.
