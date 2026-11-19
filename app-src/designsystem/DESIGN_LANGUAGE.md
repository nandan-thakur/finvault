# FinMan design language (versioned code: `:designsystem`)

This document mirrors what the code in this module enforces. The code is
the source of truth; this file is the human-readable map. It replaces the
unversioned `~/workspace/DESIGN_LANGUAGE.md` referenced by the old
`Theme.kt` comment. Values below were extracted unchanged from the app
module during the Step 2 extraction — no visual change.

## 1. Color

- Three neutral schemes: **Light**, **Dark**, **Deep Black** (AMOLED,
  `#000000` surfaces). Theme modes: SYSTEM (light -> Light, dark ->
  Deep Black), LIGHT, DARK, DEEP_BLACK (`ThemeMode`).
- Surfaces, backgrounds, containers, outlines, secondary/tertiary are
  **neutral grey (R == G == B) in every scheme** and shared by all
  accents. No accent seeds them.
- 8 accents (`ThemeAccent`): GREEN (default), BLUE, PLUM, TEAL, AMBER,
  CORAL, VIOLET, PINK. An accent changes only the primary family
  (`primary`, `primaryContainer`, `onPrimaryContainer`,
  `inversePrimary`) — buttons, selected states, highlights, FAB. It
  never touches backgrounds or card tints.
- **Tonal elevation is 0.dp everywhere** (cards, nav bars, surfaces in
  `FinDesign.kt`). Do not "fix" tint with
  `surfaceTint = Color.Transparent`: M3 composites it over the color and
  it still greys the surface. Surfaces are separated by border/colour,
  not elevation. `surfaceTint` stays at its default; with tonalElevation
  0 it is never applied.

## 2. Typography

- **Inter** (OFL), bundled in `res/font`: Regular, Medium, SemiBold,
  Bold, ExtraBold.
- The type scale is the M3 default scale with the family swapped to
  Inter (see `FinTypography` in `Theme.kt`): display 57/45/36,
  headline 32/28/24, title 22/16/14, body 16/14/12, label 14/12/11,
  with M3 default line-heights and letter-spacing.

## 3. Shape, spacing, motion, shimmer

- Shapes (`FinShapes`): 6 / 10 / 12 / 16 / 24 dp corners
  (xs / sm / md / lg / xl).
- Spacing (`FinSpacing`): xs 4, sm 8, md 12, lg 16, xl 24 dp. Prefer
  these over literals in new code.
- Motion (`Motion.kt`): `PressSpring` (stiffness 400, damping 0.75) for
  press states; screen transitions fadeIn 300 ms (FastOutSlowInEasing) +
  fadeOut 200 ms; shared-element `SharedBoundsTransform`.
- Shimmer: one `SharedShimmerTheme` provided by `FinManTheme`; every
  `Modifier.shimmer()` under the theme uses it. `skeletonBaseColor()`
  derives from the active color scheme.

## 4. Components (`FinDesign.kt`)

- `SectionHeader`, `GroupedCard`, `GroupedDivider`: the grouped-list
  building blocks for settings-style screens.

## 5. State

- `ThemePrefs` persists mode + accent in SharedPreferences
  ("finman_theme") and exposes a `StateFlow<ThemeSettings>`. Behavior
  unchanged from the in-app version.
