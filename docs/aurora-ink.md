# AllFun — Aurora Ink

Aurora Ink is the visual language introduced in 0.23.0. It replaces the Quiet Reading
Room look while keeping the same screen structure, five-tab dock and shared primitives.

## Idea

Artwork sits on deep ink, lit from one corner. Dark pages are darker and cards lift off
them in bigger steps, so a grid of covers reads as objects resting on a surface rather
than print on paper. A single soft pool of the accent colour warms the top-start corner
of each header and fades to nothing at the header's edge. Nothing glows across the page.

## What changed

- **Palette.** Deeper background and larger surface steps for every tone (Warm, Slate,
  Midnight, Forest), with AMOLED still true black. All eleven accent families were
  retuned: brighter in the dark, deeper in the light, with matching containers and
  on-accent text. `ThemePaletteTest` still pins contrast (primary ≥ 7:1, secondary and
  danger ≥ 4.5:1) and the surface ordering rules.
- **Type.** Screen titles and section headings are now tight, bold sans. The serif face
  is kept for long-form reading and for the cloth-bound cover stand-in.
- **Shape.** Buttons, fields, chips, tabs and the dock became near-capsules; groups,
  covers and sheets are rounder, with the same sharp < rounded < soft ordering pinned by
  `ShapeTest`.
- **Controls.** The primary button is a softly lit capsule with a restrained accent
  lift; secondary controls sit on a lifted surface with a hairline; chips are 36 dp
  capsules; tabs are accent-tinted pills; settings groups are `surface1` cards lifted
  above a `surface2` row.
- **Header.** A corner lamplight wash replaces the flat header background. Eyebrows are
  accent-coloured small caps rather than a filled pill.
- **Covers and cards.** Covers get a deeper cloth-like radius, a warm shadow and a
  top accent wash that only ever draws over loaded artwork — the fallback cover (a
  blind-tooled "hardback" panel with initials in serif) is left clean. Downloaded
  badges use the accent fill.
- **Dock.** A floating command bar: the selected tab fills its slot with an
  accent-tinted capsule while the rest stay quiet. All five destinations, the 68 dp
  floor, intrinsic height, haptics and reduce-motion handling are unchanged.
- **Browse.** The unfiltered shelf opens with one editorial Spotlight banner (the first
  result, full-width, title over a scrim), not a carousel; the same title still appears
  in the grid below.
- **Light theme.** The page colour is painted at the root so screens without their own
  Scaffold (Library) follow the chosen theme instead of showing the window background.
- **States and secondary surfaces (0.23.1).** The error screen is centred with a
  danger-tinted icon well and wrapping actions; empty-state drawings sit in a circular
  pool of the accent; list-mode library rows are lifted cards; status pills, icon badges
  and skeleton cards use the same capsule and cover radii as the rest of the app; the
  first-run screens carry the same corner lamplight; the cover stand-in scales its frame
  and initials to its width so a list thumbnail is never out of proportion.

## Accessibility and guardrails

Contrast, AMOLED, surface-step, radius-order and default enum-name tests are unchanged
and passing. All touch targets keep their minimum interactive size, animated surfaces
honour `LocalReduceMotion`, headings and labels scale with the system font size, and
the layout stays RTL-safe. Loading, empty, error and offline states still come from the
shared components.

## Verification

Checked on the API 35 x86_64 emulator (1080×2400, 420 dpi) in dark and light, with
Amber and Emerald accents: Movies, Books, Manga, Library (grid with a downloaded local
title), Detail (cover hero, chapter list, Resume reading), Settings and Appearance.
Network-backed shelves were unreachable from the test machine, so the Spotlight banner
and loaded-artwork washes were verified by build and state logic, not by a live feed.
