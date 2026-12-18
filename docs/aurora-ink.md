# AllFun - Aurora Ink, Margin Notes edition

Aurora Ink is the visual language introduced in 0.23.0. It replaces the Quiet Reading
Room look while keeping the same screen structure, five-tab dock and shared primitives.
0.24.0 (Margin Notes) turns the same palette toward something more printed and
hand-set: flat ink pages, editorial serif headings and varied shapes instead of one
uniform capsule everywhere.

## Idea

Artwork sits on deep ink, and cards lift off it in clear steps, so a grid of covers reads
as objects resting on a surface. After 0.23.0's lit look, 0.24.0 removed the glows: no
lamplight wash behind headers, no radial pools behind empty-state drawings, no gradient
fills or drop shadows on buttons, no accent tint over artwork. The interface reads as
printed matter - a serif display title, an accent eyebrow, small accent rules as marks
of place, and open space doing the work that glow used to do.

## What changed

- **Palette.** Deeper background and larger surface steps for every tone (Warm, Slate,
  Midnight, Forest), with AMOLED still true black. All eleven accent families were
  retuned: brighter in the dark, deeper in the light, with matching containers and
  on-accent text. `ThemePaletteTest` still pins contrast (primary >= 7:1, secondary and
  danger >= 4.5:1) and the surface ordering rules.
- **Type.** Display and heading roles (screen titles, sheet and dialog titles, empty-state
  headings, the spotlight title) are Newsreader serif at medium weight with neutral
  tracking, like a printed contents page. Lists, controls, labels and body copy stay in
  Hanken Grotesk sans; IBM Plex Mono remains for technical metadata.
- **Shape.** ROUNDED is deliberately mixed, not all-capsule: covers at 14 dp, badges and
  status pills at 5 dp (printed stickers), chips at 14 dp, buttons at 18 dp, fields at
  16 dp, groups at 20 dp, sheets at 28 dp, dock at 20 dp. The sharp < rounded < soft
  ordering and minimums are still pinned by `ShapeTest`.
- **Controls.** The primary button is a flat accent block with a single hairline of top
  light and no drop shadow; secondary buttons are a hairline outline on the page (tinted
  only when destructive); chips are 34 dp softly squared tabs with an outline when
  unselected; tabs are underlined text with a short accent rule under the active one;
  section overlines are quiet secondary ink, leaving the accent for the eyebrow and for
  actions.
- **Header.** Flat page header, no wash or glow. An accent small-caps eyebrow sits above
  the serif title; the collapsed title uses the serif title style.
- **Covers and cards.** Covers keep a cloth-like radius and a shorter, darker shadow with
  a hairline rim; a bottom scrim appears only under badges on loaded artwork. The
  fallback cover (a blind-tooled "hardback" panel with initials in serif) is unchanged.
- **Dock.** A floating bar with a short shadow and hairline. The selected tab is marked
  by a short accent rule above the icon (a bookmark tab) rather than a filled capsule;
  icon and label switch to the accent. All five destinations, the 68 dp floor, intrinsic
  height, haptics and reduce-motion handling are unchanged.
- **Browse.** The unfiltered shelf opens with one editorial Spotlight banner (the first
  result, full-width, title over a scrim), not a carousel; the "Spotlight" caption is a
  small rule and white small caps over the art rather than a filled pill.
- **Light theme.** The page colour is painted at the root so screens without their own
  Scaffold (Library) follow the chosen theme instead of showing the window background.
- **States and secondary surfaces.** The error screen is centred with a flat
  danger-tinted icon stamp; empty-state drawings sit directly on the page above a short
  accent rule; list-mode library rows are lifted cards; status pills use badge corners,
  icon badges are flat tinted tiles with a hairline, and skeletons use the cover radius.
  The first-run screens dropped their corner lamplight and rely on the flat page and
  serif colophon.

## Margin Notes additions (0.24.1)

- **Empty states have three compositions.** `EmptyStateLayout.FEATURE` is a centred title
  page (larger drawing, `headlineMedium` serif heading, italic standfirst, ornament,
  action) for the first empty screen of a section - no-source shelves, Extensions with
  nothing installed, Search before any source exists. `INLINE` is a compact text-led row
  with a small drawing beside the heading for search and filter misses. `SPOT` stays the
  left-aligned default for secondary screens.
- **Colour swatches in chips.** `AllFunChip` accepts an optional `leading` slot. Appearance
  uses it for a dot of each accent (`accentFamily`) and of each base tone (`toneSwatch`,
  which always shows the non-AMOLED card tone so the four tones stay distinguishable); the
  selected chip rings its dot.
- **Serif italic asides.** `AllFunFonts.SerifItalic` (Newsreader italic medium,
  `newsreader_italic_medium.ttf`, SIL OFL like the rest of Newsreader) and
  `AllFunType.aside` set the first-run standfirsts and footnote, the explanatory notes in
  Appearance, and dialog blurbs.
- **Ornament.** `PageOrnament` draws a small diamond between two rules in the accent; it
  appears on the welcome and ready pages and in the title-page empty state only.

## Margin Notes consistency pass (0.24.2)

- **The accent rule lives in `Overline`.** Every section label built on the shared
  `Overline` draws the short accent rule itself; the hand-drawn copies in
  `SectionHeader` and the per-screen accent label styles in Extensions are gone.
- **Index-style filters.** `CategoryScreen`'s Sort & filter sheet uses `AllFunTabs` for
  sort and for decade selection, and a local `IndexOption` - a plain word in accent or
  secondary ink with a short accent rule beneath when chosen, still a 48 dp target - for
  format, source, genre, author and year entries.
- **Extension bookplates.** `ExtensionAvatar` takes the extension's `ExtensionKind` and
  draws either its icon or a hairline square (the `badge` radius) carrying the serif
  italic initial in the kind's ink (`markManga`, `markBooks`, `markMovies`). Addon roles
  in the directory use `Overline`.
- **Byline asides.** Author/artist lines in `DetailScreen` and the film cast line use
  `AllFunType.aside` (the cast line reads "With ...").
- **Shared swatch chips.** `SwatchChoiceChips` and `ColorSwatchDot` live in `Design.kt`
  and are used by both Appearance and the first-run Appearance step, for paper tone and
  accent colour alike.
- **`AllFunSwitch`.** A hairline track with a squarer thumb, accent-filled when on,
  animated through `Motion.FAST` and snapped under `LocalReduceMotion`. It takes its own
  `Role.Switch` toggle semantics only when given a callback; rows that already own the
  semantics pass `null`.

## Accessibility and guardrails

Contrast, AMOLED, surface-step, radius-order and default enum-name tests are unchanged
and passing. All touch targets keep their minimum interactive size, animated surfaces
honour `LocalReduceMotion`, headings and labels scale with the system font size, and
the layout stays RTL-safe. Loading, empty, error and offline states still come from the
shared components.

## Verification

Checked on the API 35 x86_64 emulator (1080x2400, 420 dpi) in dark and light:

- First-run/Welcome (serif headline, flat page, rule under the monogram)
- Movies, Books and Manga shelves (serif titles, empty states)
- Library (chips, search field, empty state, overflow menu)
- Settings and Appearance (groups, theme and accent chips, light and dark)
- Extensions (underline tabs, category chips, focused search field, Install dialog in
  serif)
- Library updates screen

Network-backed shelves were unreachable from the test machine, so the Spotlight banner
and loaded-artwork scrims were verified by build and state logic, not by a live feed.
