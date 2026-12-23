# Aureole Design System (`DESIGN.md`)

> Styled in the `awesome-design-md` convention (inspired by Spotify's content-first cinema darkness and Linear's hairline charcoal craft) and grounded in Aureole's real tokens (`aureole/src/styles/abstracts/_tokens.scss`, `android-tv/app/src/main/res/values/colors.xml`, and `AGENTS.md`).
> Applies to **Aureole Web** (desktop, tablet, mobile) and **Aureole TV** (10-foot Android TV D-pad).

---

## 1. Visual Theme & Atmosphere

Aureole is a private cinema and watch-party theater wrapped in deep obsidian darkness (`#0c0d12` canvas, `#07080b` theater void, `#14151c`–`#1e2230` stepped charcoal surfaces). The core philosophy is **artwork-first restraint**: chrome recedes into quiet dark surfaces with subtle hairlines so film posters, 16:9 stills, backdrops, and live video carry the emotional color of every screen.

Color is rationed with discipline:
- **Aureole Violet (`#9565f8`)** is the signature brand accent for primary actions, active selections, and focus elevation.
- **Cinema Cyan (`#55e6ff`)** is reserved for focus rings, live/playing indicators, and high-visibility highlights — never plastered decoratively over body text.
- **No decorative AI slop**: no purple-to-blue gradient hero blobs, no gradient body/heading text, no nested card-inside-card boxes, no bouncy/elastic animations, and no generic icon tiles stamped above every section title.

**Mode by Surface:**
- **Experience** (Home Hero, Movie/Show Detail, Player, Watch Rooms): Full-bleed artwork and video lead; gradients exist solely to guarantee caption legibility over bright imagery.
- **Operate** (Browse, Search, Explore filters, Activity/Queue, Settings, Admin): Scanability, density discipline, consistent 44px+ targets, and instant keyboard/D-pad legibility lead.

---

## 2. Color Palette & Roles

| Role | Web Token | Android TV Resource | Hex / Value | Usage & Contrast Rule |
|---|---|---|---|---|
| **Canvas** | `color("bg")` | `@color/bg_canvas` | `#0c0d12` | Primary app background |
| **Deep Void** | `color("bg-deep")` | `@color/bg_deep` | `#07080b` | Footer, letterbox, player surround |
| **Surface** | `color("surface")` | `@color/bg_surface` | `#14151c` | Cards, panels, dialogs |
| **Surface Raised** | `color("surface-raised")` | `@color/bg_surface_elevated` | `#171a22` | Secondary buttons, list rows, popovers |
| **Surface Hover / Focus** | `color("surface-hover")` | `@color/bg_surface_focused` | `#1e2230` | Hovered rows, focused TV containers |
| **Border Subtle** | `color("border")` | `@color/border_subtle` | `#232634` | Hairline 1px panel/card dividers |
| **Border Strong** | `color("border-strong")` | `@color/border_strong` | `#343845` | Input borders, outlined buttons |
| **Primary Accent** | `color("accent")` | `@color/accent` | `#9565f8` | Primary CTA, active tab, selection glow |
| **Accent Hover** | `color("accent-hover")` | `@color/accent_hover` | `#a77dff` | Hover/pressed state of accent |
| **Accent Soft** | `color("accent-soft")` | `@color/accent_soft` | `rgba(149,101,248,0.16)` | Tinted badges, active chips |
| **Focus / Live Glow** | `color("glow")` | `@color/glow` | `#55e6ff` | `:focus-visible` ring, TV focus border, live status |
| **Primary Ink** | `color("text")` | `@color/text_primary` | `#eaeaea` | Titles, body copy (~15.5:1 on bg) |
| **Muted Ink** | `color("text-muted")` | `@color/text_secondary` | `#8e8f99` | Metadata, subtitles, secondary labels (~6.0:1 on bg) |
| **Subtle Ink** | `color("text-subtle")` | `@color/text_muted` | `#7e8294` *(target ≥4.5:1; upgrade from `#5f6270`)* | Placeholders, timestamps, disabled labels |
| **Inverse Ink** | `color("text-inverse")` | `@color/text_inverse` | `#0c0d12` | Text on light/glow/accent-filled buttons |
| **Success** | `color("success")` | `@color/success` | `#3ddc97` | Watched, ready, connected, approved |
| **Warning** | `color("warning")` | — | `#f5b453` | Stalled transfers, rate-limit notices |
| **Danger** | `color("danger")` | `@color/danger` | `#ff6b7a` | Destructive actions, errors |
| **Artwork Scrim** | `color("scrim")` | `@drawable/scrim_*` | `rgba(7,8,11,0.72)` | Bottom/left gradient readability scrims |

**Strict Contrast Rules (WCAG AA minimum):**
- Normal text must achieve **≥ 4.5:1** contrast; large text (≥ 18px bold / ≥ 24px regular) and UI controls **≥ 3.0:1**.
- On `#9565f8` primary buttons, prefer `#0c0d12` inverse ink (`5.08:1`) or darken the filled CTA surface to `#7b45ec` for white ink (`5.60:1`). Never ship `#eaeaea` text on `#9565f8` (`3.18:1`).
- Never introduce raw hex colors in component SCSS/XML outside token files.

---

## 3. Typography Rules

### Web Font Stack
- **Display & Headings**: `"Outfit Variable", "Outfit", system-ui, sans-serif` (weights 600–700, `line-height: 1.15`, `text-wrap: balance`, tight tracking on large hero titles).
- **Body & Controls**: `"Inter Variable", "Inter", system-ui, sans-serif` (weights 400–600, `line-height: 1.5`, `text-wrap: pretty`, `font-variant-numeric: tabular-nums` on durations, progress %, counts, and timestamps).
- **Vietnamese diacritics**: Both Outfit Variable and Inter Variable ship full Vietnamese subsets; never use a font that lacks stacked Vietnamese tone marks.

### Web Type Scale
| Role | Token | Size | Weight | Usage |
|---|---|---|---|---|
| Hero Display | `font-size("display")` | `clamp(2.5rem, 7vw, 4.75rem)` | 700 | Featured film/show title (when no TMDB logo) |
| Page Title | `font-size("3xl")` | `clamp(2rem, 4vw, 2.75rem)` | 700 | Detail/landing headings |
| Section Header | `font-size("xl")`–`font-size("2xl")` | `22px`–`28px` | 600–700 | Rail & page section titles |
| Card Title | `font-size("md")`–`font-size("lg")` | `15px`–`18px` | 600 | Poster & room card titles |
| Body | `font-size("md")` | `15px` | 400 | Overviews, dialogs, settings |
| Supporting / Meta | `font-size("sm")` | `13px` | 400–500 | Year, runtime, host name, badges |
| Micro Badge | `font-size("xs")` | `12px` | 600 | Quality pills, episode codes (avoid `<12px` for readable prose) |

### Android TV 10-Foot Type Scale (960×540dp baseline)
- Calibrated for **2.5–3m viewing distance** (couch legibility beats desktop density):
  - **Hero Title**: `26–30sp` bold (`text_primary`)
  - **Row / Section Title**: `16–18sp` bold (`text_primary`)
  - **Card Title / Button**: `13–14sp` bold (`text_primary`)
  - **Metadata / Subtitle**: `12–13sp` regular (`text_secondary`)
  - **Badge / Pill Floor**: **minimum `11–12sp` bold** — never `9sp` or `10sp` on TV.
- Consolidate all sizes into `res/values/dimens.xml` and named `TextAppearance.Aureole.*` styles.

---

## 4. Layout, Spacing & Card Architecture

- **Spacing rhythm**: 4px base grid (`4, 8, 12, 16, 20, 24, 32, 40, 48, 64, 80`). Keep outer section gaps generous (`32–48px`) and inner card density disciplined (`12–16px`).
- **Radii**: `sm: 4px`, `md: 6px` (buttons/inputs), `lg: 10px` (cards/rows), `xl: 16px` (panels/modals), `pill: 999px` (chips/badges).
- **Watch Rooms Reference Card (Canonical Pattern from `AGENTS.md`)**:
  - Responsive grid with `360px` preferred minimum card width and **16:9 artwork**.
  - Upper-left: visibility + host/approval icons; upper-right: viewer count.
  - Lower-left over subtle dark scrim: current title or `"Đang chọn phim"`.
  - Below artwork: room name first, quieter host name underneath, host avatar aligned right.
  - Whole card is a single keyboard-accessible link. No Close/Leave/Enter buttons, no three-dot menus, and no footer action bars on discovery cards; put management/destructive controls inside the destination.
- **Discovery & Media Cards**:
  - Give artwork and title the most space; truncate long titles cleanly before they crowd controls.
  - Put frequent actions directly beside the content they affect; prefer a clear icon over a three-dot menu for 1–2 actions, and keep visible labels for unfamiliar states (e.g. waiting for approval).
- **Android TV Safe Zone & D-pad Navigation**:
  - Respect TV overscan margins: **≥ 40–48dp horizontal** and **≥ 24–27dp vertical** on top-level screen containers.
  - Every focusable item must show an unmistakable D-pad focus ring (`2dp` `#55e6ff` / `#b58bff` border + gentle `1.04x` scale lift) and clear `nextFocus*` traversal with zero dead-ends or traps.
  - System Back always unwinds cleanly (overlays/drawers first, then screen exit).

---

## 5. Interaction, Motion & Accessibility

- **Touch & Pointer Targets**: Every icon button and interactive control on Web must have a **≥ 44×44px** touch target (`@include touch`), visible `:focus-visible` (`2px solid color("glow")`, `outline-offset: 2px`), and localized Vietnamese + English accessible names (`aria-label` / tooltip).
- **Motion Craft**:
  - Use crisp exponential deceleration (`cubic-bezier(0.22, 1, 0.36, 1)`, `140ms` fast / `220ms` base / `420ms` slow) for panels, hovers, and transitions.
  - Avoid tacky overshoot/bounce easings (`cubic-bezier(0.34, 1.56, 0.64, 1)`).
  - Honor `prefers-reduced-motion: reduce` (Web) and Animator Duration Scale (Android) by cross-fading or settling instantly without removing state clarity.
- **Scrollbars**: Hide scrollbars only on horizontal rails and tab strips; preserve subtle thin dark scrollbars on main scrollable documents, dialogs, and logs so desktop users retain scroll feedback.
- **UX Copy & Localization**:
  - Full parity between **Vietnamese (`vi`, default)** and **English (`en`)** on every user-facing label, empty state, confirmation dialog, and error notice.
  - Keep status text brief. In confirmation dialogs, let the question and buttons speak for themselves; add a second sentence only for a non-obvious consequence (e.g. needing an invite to rejoin, or permanent disk deletion).
  - Never expose raw developer stack traces to regular viewers — recover calmly via `RouteError` and report silently to `/api/client-errors`.
