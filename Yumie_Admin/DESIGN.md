---
name: Yumie Admin
description: Culinary operations console synchronized with Yumie Android's warm coral-and-cream identity.
colors:
  yumie-coral: "#F97345"
  yumie-coral-hover: "#F06738"
  yumie-coral-active: "#E55B2C"
  yumie-coral-soft: "#FFF0E8"
  yumie-coral-border: "#F7CEBB"
  yumie-coral-text: "#B84218"
  herb-success: "#4A9568"
  herb-success-soft: "#EAF5EE"
  herb-success-text: "#2A6342"
  herb-success-border: "#C7E3D1"
  chili-danger: "#C94A3D"
  chili-danger-soft: "#FCECEB"
  chili-danger-text: "#9B2D22"
  chili-danger-border: "#F1C8C4"
  draft-stone: "#9B9188"
  draft-stone-soft: "#F3EFEA"
  draft-stone-text: "#59524B"
  draft-stone-border: "#E0D7CC"
  espresso-rail: "#292522"
  espresso-elevated: "#332E2A"
  on-coral-ink: "#1F1B18"
  warm-cream-bg: "#FFF9F3"
  porcelain-surface: "#FFFFFF"
  subtle-ledger-surface: "#FCF7F1"
  warm-stone-secondary: "#817971"
  muted-metadata-ink: "#665E57"
  hairline-border: "#E9DFD3"
  hairline-border-strong: "#D9CBB9"
  row-divider: "#F2EAE0"
typography:
  metric:
    fontFamily: "Be Vietnam Pro, -apple-system, BlinkMacSystemFont, Segoe UI, Roboto, sans-serif"
    fontSize: "2rem"
    fontWeight: 700
    lineHeight: 1.1
    letterSpacing: "-0.03em"
  headline:
    fontFamily: "Be Vietnam Pro, -apple-system, BlinkMacSystemFont, Segoe UI, Roboto, sans-serif"
    fontSize: "1.25rem"
    fontWeight: 700
    lineHeight: 1.25
    letterSpacing: "-0.02em"
  title:
    fontFamily: "Be Vietnam Pro, -apple-system, BlinkMacSystemFont, Segoe UI, Roboto, sans-serif"
    fontSize: "0.9375rem"
    fontWeight: 700
    lineHeight: 1.35
    letterSpacing: "-0.015em"
  body:
    fontFamily: "Be Vietnam Pro, -apple-system, BlinkMacSystemFont, Segoe UI, Roboto, sans-serif"
    fontSize: "0.875rem"
    fontWeight: 400
    lineHeight: 1.5
    letterSpacing: "0em"
  label:
    fontFamily: "Be Vietnam Pro, -apple-system, BlinkMacSystemFont, Segoe UI, Roboto, sans-serif"
    fontSize: "0.75rem"
    fontWeight: 600
    lineHeight: 1.25
    letterSpacing: "0em"
rounded:
  sm: "8px"
  md: "10px"
  lg: "14px"
  xl: "18px"
  pill: "999px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "16px"
  lg: "24px"
  xl: "32px"
components:
  button-primary:
    backgroundColor: "{colors.yumie-coral}"
    textColor: "{colors.on-coral-ink}"
    rounded: "{rounded.md}"
    padding: "0 16px"
    height: "38px"
  button-primary-hover:
    backgroundColor: "{colors.yumie-coral-hover}"
    textColor: "{colors.on-coral-ink}"
  button-secondary:
    backgroundColor: "{colors.porcelain-surface}"
    textColor: "{colors.espresso-rail}"
    rounded: "{rounded.md}"
    padding: "0 16px"
    height: "38px"
  action-delete-isolated:
    backgroundColor: "transparent"
    textColor: "{colors.chili-danger-text}"
    rounded: "{rounded.sm}"
    padding: "0 9px"
    height: "30px"
  badge-published:
    backgroundColor: "{colors.herb-success-soft}"
    textColor: "{colors.herb-success-text}"
    rounded: "{rounded.pill}"
    padding: "4px 10px"
  badge-pending:
    backgroundColor: "{colors.yumie-coral-soft}"
    textColor: "{colors.yumie-coral-text}"
    rounded: "{rounded.pill}"
    padding: "4px 10px"
  badge-draft:
    backgroundColor: "{colors.draft-stone-soft}"
    textColor: "{colors.draft-stone-text}"
    rounded: "{rounded.pill}"
    padding: "4px 10px"
  badge-rejected:
    backgroundColor: "{colors.chili-danger-soft}"
    textColor: "{colors.chili-danger-text}"
    rounded: "{rounded.pill}"
    padding: "4px 10px"
  input-field:
    backgroundColor: "{colors.porcelain-surface}"
    textColor: "{colors.espresso-rail}"
    rounded: "{rounded.md}"
    padding: "8px 12px"
    height: "40px"
  sidebar-item-active:
    backgroundColor: "{colors.yumie-coral}"
    textColor: "{colors.on-coral-ink}"
    rounded: "{rounded.md}"
    padding: "9px 10px"
---

# Design System: Yumie Admin

## Overview

**Creative North Star: "The Culinary Board Ledger"**

Yumie Admin translates the warmth of Yumie's Vietnamese meal-recommendation brand into a disciplined, high-contrast operational console. A deep roasted-espresso navigation rail anchors the left edge while a luminous warm-cream canvas holds crisp white catalog sheets divided by `1px` warm-stone hairlines. Editors scan recipe counts, cooking times, dish photography, and Supabase lifecycle states in seconds without decorative clutter or cold generic-SaaS fog.

The system balances warmth with tabular rigor: authentic Vietnamese dish photography carries all culinary vibrancy, while every table column, status badge, metric, and form control obeys strict alignment, full WCAG AA contrast, and restrained state-only motion.

**Key Characteristics:**
- High-contrast roasted-espresso navigation rail (`#292522`) paired with warm-cream workspace (`#FFF9F3`) and porcelain-white sheets (`#FFFFFF`).
- Hairline-structured cards and tables (`1px` warm-stone borders) replacing heavy drop shadows and nested card clutter.
- Unified Vietnamese sans-serif typography (`Be Vietnam Pro`) with global `tabular-nums` alignment across every metric, duration, and pagination counter.
- Proportional Catalog Status Strip visualizing the four `public.recipes` lifecycle states (`published`, `pending`, `draft`, `rejected`) as direct one-click filter controls.
- Deliberate spatial and visual isolation of destructive delete actions from safe view/edit controls.

## Colors

The palette synchronizes directly with Yumie Android's warm culinary tokens while introducing high-contrast operational ink pairings so every button, badge, and caption clears WCAG AA.

### Primary
- **Yumie Coral** (`#F97345`): Primary action fills, active navigation rail pill, `pending` status bar segment, focus rings, and text input carets. Paired with deep **On-Coral Ink** (`#1F1B18`) for accessible bold button/nav text (≥ 5.4:1 contrast).
- **Yumie Coral Text** (`#B84218`): Small coral text links, Demo pills, and `pending` badge labels on light warm surfaces (`#FFF0E8` / `#FFFFFF`).

### Secondary
- **Herb Success** (`#4A9568`): `published` status bar segment and positive status indicators. Paired with **Herb Success Text** (`#2A6342`) on **Herb Success Soft** (`#EAF5EE`) for full-contrast badges and the sidebar avatar.
- **Chili Danger** (`#C94A3D`): `rejected` status bar segment, destructive confirmation button, and error border emphasis; paired with **Chili Danger Text** (`#9B2D22`) on **Chili Danger Soft** (`#FCECEB`).
- **Draft Stone** (`#9B9188`): `draft` status bar segment, paired with **Draft Stone Text** (`#59524B`) on **Draft Stone Soft** (`#F3EFEA`).

### Neutral
- **Espresso Rail** (`#292522`): Fixed left sidebar, Login desktop brand panel, active filter pill toggles, toast surfaces, and primary body text ink.
- **Warm Cream Background** (`#FFF9F3`): Global workspace ground behind all cards and login forms.
- **Porcelain Surface** (`#FFFFFF`): Elevated catalog cards, tables, top header, inputs, slide-over drawers, and confirmation dialogs.
- **Subtle Ledger Surface** (`#FCF7F1`): Table header fills, filter toolbar bands, and drawer metadata tiles.
- **Warm Stone Secondary** (`#817971`) & **Muted Metadata Ink** (`#665E57`): `#817971` serves leading input icons and brand indicators; `#665E57` carries all small body captions, table headers, and placeholders above 4.5:1 contrast.
- **Hairline Border** (`#E9DFD3`) & **Row Divider** (`#F2EAE0`): Structural card borders and table row separators.

### Named Rules
**The Dark-On-Coral Contrast Rule.** Never place white text on `#F97345` primary buttons or active navigation items; always set text and icons on `#F97345` in `#1F1B18` so Yumie's exact coral hue stays vibrant while clearing WCAG AA.

**The Semantic Status Quartet Rule.** Recipe status colors strictly map 1-to-1 to the four `public.recipes` enum states (`published` green, `pending` coral, `draft` warm stone, `rejected` chili red) with full-opacity text (`opacity: 1`) on every schema code label.

## Typography

**Display & Body Font:** `Be Vietnam Pro` (fallback: `-apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif`)

**Character:** One unified Vietnamese-native geometric sans carries every heading, label, table row, and numeric readout with crisp diacritic clarity and zero display-font ornamentation.

### Hierarchy
- **Metric** (`700`, `2rem`, `line-height: 1.1`, `letter-spacing: -0.03em`): Primary KPI ledger totals (`190`, `142`, `18`, `4.280`).
- **Headline** (`700`, `1.25rem`, `line-height: 1.25`, `letter-spacing: -0.02em`): Top bar page headings and card headers (`22px` on Login card).
- **Title** (`700`, `0.9375rem`, `line-height: 1.35`): Section titles (`Phân bổ trạng thái kho công thức`, `Danh sách công thức mới nhất`).
- **Body** (`400` / `600`, `0.875rem`, `line-height: 1.5`): Dish titles, descriptions, inputs, and primary navigation items (`0.84375rem` inside the sidebar).
- **Label** (`600`, `0.75rem`, `line-height: 1.25`): Table column headers, status badges, Demo indicators, and metadata sublines.

### Named Rules
**The Universal Tabular Rule.** `font-variant-numeric: tabular-nums` is applied globally on `body` so every recipe count, cook duration, prep minute, date, and pagination index aligns down vertical columns without jitter.

**The No-Eyebrow Rule.** Section and page headings carry their own weight directly; never place decorative uppercase kicker labels above headings.

## Layout

Desktop-first CSS Grid application shell (`262px` sticky left sidebar + `minmax(0, 1fr)` right workspace, capped at `1440px` inner content width with `24px 32px 32px` padding and `24px` vertical section rhythm).

- **KPI Ledger Board:** Single unified 4-column surface card divided by `1px` internal hairlines (`repeat(4, 1fr)` on desktop, `2×2` at `<=1024px`, single vertical stack at `<=640px`).
- **Full-Width Tables:** Management and dashboard tables always occupy the full workspace width on desktop to prevent cell crowding and single-word orphan wrapping; secondary queues sit in a balanced equal-height 2-column grid (`1.35fr / 1fr`) beneath the table.
- **Tablet & Mobile Reflow:** At `<=1024px`, the fixed sidebar becomes an off-canvas slide-in drawer with backdrop and `Escape` dismissal, and the Login split collapses to a centered card with compact brand header. At `<=720px`, data tables transform into stacked mobile ledger cards with labeled 2-column metadata grids, natural-width status pills, and full touch-friendly action bars—eliminating horizontal table clipping. At `<=640px`, `.topbar` unsticks (`position: static`) so navigation chrome never consumes vertical reading space while scrolling.

## Elevation & Depth

Surfaces rely primarily on `1px` hairline warm-stone borders (`#E9DFD3`) and subtle tonal separation (`#FFF9F3` canvas vs `#FFFFFF` cards vs `#FCF7F1` headers) rather than drop shadows.

### Shadow Vocabulary
- **Subtle Surface Lift** (`box-shadow: 0 1px 2px rgba(41, 37, 34, 0.05)`): Resting card and KPI ledger framing.
- **Focused Card Elevation** (`box-shadow: 0 6px 20px rgba(41, 37, 34, 0.07)`): Standalone Login card.
- **Slide-Over Drawer Shadow** (`box-shadow: -12px 0 36px rgba(41, 37, 34, 0.14)`): Right-edge Quick-View Drawer separating detail inspection from dimmed table backdrop.
- **Overlay Dialog & Toast Shadow** (`box-shadow: 0 20px 50px rgba(41, 37, 34, 0.18)`): Native `<dialog>` delete confirmation modal, mobile drawer, and feedback toasts.

### Named Rules
**The Hairline-First Rule.** Flat `1px` borders divide every resting container and row; pronounced shadows appear strictly on floating overlays (drawers, dialogs, toasts) and the standalone authentication card.

## Shapes

Consistently soft architectural rounding stepped by element scale: `8px` for row actions, filter tags, and pagination buttons; `10px` for primary/secondary buttons, inputs, selects, dish thumbnails, and nav items; `14px` for KPI ledgers, tables, and surface cards; `18px` for Login card and confirmation `<dialog>`; and `999px` pill geometry exclusively for status badges, count chips, and the Catalog Status Strip bar.

## Components

### Buttons
- **Shape:** Gently rounded rectangle (`10px` radius, `38px` default height, `44px` large, `32px` small).
- **Primary:** `#F97345` fill with `#1F1B18` bold text (`600`), `#F06738` hover, `#E55B2C` active, and inline dark spinner during loading state.
- **Secondary / Ghost:** `#FFFFFF` surface with `1px solid #E9DFD3` border shifting to `#FCF7F1` on hover; ghost buttons stay transparent until hovered.
- **Isolated Delete Action:** Outline button (`30px` height, `8px` radius) styled with `#F1C8C4` warm-crimson border and `#9B2D22` ink, separated from `Xem`/`Sửa` by `14px` whitespace and a `1px × 18px` vertical hairline divider on desktop (and pushed far-right via `margin-left: auto` on mobile).

### Status Badges & Demo Pills
- **Style:** Pill containers (`999px`) carrying a `6px` currentColor leading dot, Vietnamese status label (`600`), and parenthesized Supabase enum code (`400`, full opacity) with `1px` semantic border.
- **Demo Pill:** `#FFF0E8` tint, `#F7CEBB` border, `#B84218` text explicitly labeling illustrative UI-only data wherever live Supabase queries are not yet wired.

### Cards & Ledger Containers
- **Corner Style:** `14px` radius (`18px` for standalone auth card).
- **Background & Border:** `#FFFFFF` over `#FFF9F3` ground, framed with `1px solid #E9DFD3` and subtle `0 1px 2px` shadow; table headers and toolbars use `#FCF7F1`.

### Inputs & Selects
- **Style:** `40px` height, `10px` radius, `#FFFFFF` ground, `1px solid #E9DFD3`, `1.75px` stroke leading SVG icons, and custom `appearance: none` SVG chevrons on `<select>` filters.
- **States:** `#F97345` border with `3px rgba(249, 115, 69, 0.16)` focus ring; error fields shift to `#C94A3D` border with `#FFFBFB` tint and explicit inline Vietnamese recovery text.

### Navigation Rail
- **Style:** Sticky `262px` `#292522` rail with uppercase section labels (`#A1978E`), single-line `13.5px` links with consistent `1.75px` stroke SVGs, `rgba(255, 249, 243, 0.08)` hover state, and solid `#F97345` active state with `#1F1B18` bold text and `#292522` counter pill.

### Signature Components: Catalog Status Strip & Quick-View Drawer
- **Catalog Status Strip:** Full-width `12px` pill-rounded proportional bar split into 4 clickable lifecycle segments (`published`, `pending`, `draft`, `rejected`) paired with interactive legend chips that deep-link straight into filtered views on `pages/recipes.html`.
- **Quick-View Slide-Over Drawer:** `460px` right-anchored panel (`visibility: hidden` and `inert` while closed) revealing high-res dish photography, prep/cook/servings tiles, `recipe_ingredients`, `recipe_steps`, cooking tips, and rejection notes without losing table scroll context.

## Do's and Don'ts

### Do:
- **Do** keep `#292522` sidebar navigation counts synchronized across every admin page (`190` catalog / `18` pending in Demo mode) and state sample subset scope explicitly in table headers.
- **Do** use authentic, square-cropped (`44px × 44px`, `object-fit: cover`) dish photography with consistent `1px` borders in recipe lists and `16:10` framing inside the Quick-View Drawer.
- **Do** transform dense tables into stacked mobile ledger rows below `720px` so every status badge and row action remains immediately readable and tappable without horizontal clipping.
- **Do** keep all motion restrained to `150–220ms` state/drawer transitions and honor `@media (prefers-reduced-motion: reduce)`.
- **Do** preserve `1.75px` stroke SVG icon consistency across sidebar navigation, search/form fields, and custom select chevrons.

### Don't:
- **Don't** place white text on `#F97345` primary buttons or active sidebar items (fails WCAG AA at 2.78:1); always pair `#F97345` fills with `#1F1B18` ink.
- **Don't** dilute badge or label opacity below `1.0` for secondary hierarchy; differentiate schema codes by font weight instead.
- **Don't** nest bordered cards inside other bordered cards or add decorative `border-left` accent strips above `1px`.
- **Don't** squeeze multi-column tables beside narrow fixed right sidebars on desktop; let tables breathe at full workspace width.
- **Don't** render public registration links on `login.html` or imply live Supabase authentication/persistence while in Demo UI mode.
