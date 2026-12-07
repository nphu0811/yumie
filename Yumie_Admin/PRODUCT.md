# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Stack

Plain static HTML5, CSS3, and Vanilla JavaScript (separate files, no React/Vue/Next.js, no Node.js server required, runs directly locally). Project files live directly in the workspace root (`index.html`, `login.html`, `pages/`, `css/`, `js/`, `assets/`).

## Users

Internal Yumie administrators and culinary content editors operating the Yumie ecosystem ("Không biết nấu gì? Để Yumie chọn giúp!"). Primary usage happens on desktop/laptop screens in daytime office or home-office settings when reviewing, curating, and managing Vietnamese recipes, with occasional quick checks on tablet and mobile devices.

## Product Purpose

Provide a clean, minimal, responsive Admin Dashboard web interface for managing Yumie's shared recipe catalog—covering authentication entry, operational overview, recipe cataloging, recipe editing, ingredient management, recipe approval moderation, and read-only user profile inspection.

Current phase goal: complete and validate the UI layer first—prioritizing **Login**, **Dashboard**, and **Recipe Management** in phase 1 for visual sign-off, followed by **Recipe Editor**, **Ingredient Management**, **Recipe Approvals**, and **User Management** in phase 2—before any Supabase JavaScript SDK or CRUD/auth logic is wired.

## Positioning

A culinary operations console built specifically for Yumie's meal-recommendation catalog, synchronizing directly with the Yumie Android consumer app's warm food-first visual identity and 7-table Supabase PostgreSQL schema (`public.profiles`, `public.recipes`, `public.ingredients`, `public.recipe_ingredients`, `public.recipe_steps`, `public.favorites`, `private.admin_users`).

## Operating Context

- Shared backend ecosystem: Yumie Android App (Java + XML) and Yumie Admin Web share one Supabase PostgreSQL database.
- Recipe lifecycle statuses strictly follow the database enum: `draft`, `pending`, `published`, `rejected` (displayed in Vietnamese as Nháp, Chờ duyệt, Đã xuất bản, Từ chối alongside schema codes for filters and clarity).
- No public admin registration exists; access is strictly internal (`private.admin_users`).
- Demo/illustrative Vietnamese culinary data and local dish imagery in `assets/images/` are used while no API is connected, clearly labeled as `Demo`.

## Capabilities and Constraints

- **UI-only phase:** No real CRUD persistence, no live Supabase calls, no API keys, service-role keys, or hardcoded passwords, and no fake authentication claiming real security.
- **Schema alignment:** UI fields map strictly to the existing 7 Supabase tables; never alter tables, columns, relationships, or RLS assumptions.
- **No external backend or build step:** Must open and work smoothly locally as plain HTML/CSS/JS; clean DOM hooks and modular JS structure prepared for future Supabase JS SDK integration.
- **Do not touch Android project:** Scope is strictly `Yumie_Admin`.
- **Phased delivery:** Phase 1 builds Login (`login.html`), Dashboard (`index.html`), and Recipe Management (`pages/recipes.html`); Phase 2 builds Recipe Editor, Ingredient Management, Recipe Approvals, and User Management after Phase 1 UI approval.
- **Motion restraint:** Minimal, purposeful transitions only; avoid heavy/complex animations.

## Brand Commitments

- **Name:** Yumie (Admin portal: Yumie Admin)
- **Slogan:** "Không biết nấu gì? Để Yumie chọn giúp!"
- **Synchronized Yumie Android color palette (binding):**
  - Primary: `#F97345`
  - Background: `#FFF9F3`
  - Surface: `#FFFFFF`
  - Text: `#292522`
  - Secondary: `#817971`
  - Success: `#4A9568`
- **Style & layout commitment:** Modern SaaS Dashboard, Minimal, Clean; desktop-first responsive layout with fixed left sidebar on desktop, top header, right main content, rounded cards, management tables with search & filters, and unmistakable status indicators.

## Evidence on Hand

- Confirmed Vietnamese culinary domain, brand tokens, 7-table schema structure, and 7-screen functional specifications from the project brief.
- No live Supabase connection or real database metrics yet; all metrics, recipe rows, and images are explicitly labeled Demo data and local sample imagery to be replaced once Supabase JS SDK is connected.

## Product Principles

1. **Clarity over ornament:** Editors triage recipes and statuses in seconds; every table cell, badge, and action must scan cleanly at a glance.
2. **Schema honesty:** Every input, filter, badge, and state mirrors the actual 7-table Supabase model and explicitly marks Demo data until live queries exist.
3. **Brand continuity without consumer fluff:** Carry Yumie's warm coral-and-cream culinary warmth into a disciplined, high-trust operational console.
4. **Integration-ready simplicity:** Keep HTML semantic, CSS tokenized, and JS cleanly separated so wiring Supabase JS SDK later requires minimal refactoring.

## Accessibility & Inclusion

- High contrast Vietnamese typography (full diacritic support) meeting WCAG AA (≥4.5:1 body contrast, ≥3:1 large text).
- Full keyboard navigation, visible focus states, semantic table/form markup, and responsive mobile drawer navigation.
