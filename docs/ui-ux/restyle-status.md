R1 FOUNDATION READY

# App-wide restyle status (Medicuria pattern)

- Tokens: apps/web/src/styles.css `:root` now holds the pack values (single source; docs/ui-ux/tokens.css mirrors it). Existing token names are kept; new names: --color-heading, --color-link, --color-subtle, --color-hover, --color-pressed, --color-border-strong, --color-*-border (status), --color-neutral-*, --color-nav-*, --shadow-floating, --radius-tag, --layer-*, --font-weight-title.
- Shell: every signed-in route renders components/pattern/PatternShell.tsx (Layout.tsx re-exports it). The old .shell/.topbar/.sidebar rules are gone.
- Shared rules already restyled in styles.css: h1-h3, .card, .btn (+ .primary/.small/.active/.danger), .badge (squared pill), .notice, tables (bold navy headings), inputs, .tile, .facts, .filter-bar. Component work (ui.tsx markup, tabs, chips) is R2's; page sweeps are R3/R4.
- Rule for everyone: use tokens only; no literal hex values; no box-shadow, glow, blur, gradient or pulsing anywhere, menus and popovers included (owner, 2026-12-23).

## R1 verification (2026-12-21)
- tsc clean; vitest 93/93; `python3 docs/ui-ux/check_contract.py` passes with 28 contrast pairs (incl. navy sidebar pairs).
- shell.spec.ts (all 14) and navigation.spec.ts pass; two layout tests (360/768) failed once under machine load (preview server HTTP errors) and pass alone.
- Fixed in the shell: Sign out / My account were scrolled out of view on 900px-high desktops. The sidebar is now sticky, the menu scrolls inside it and the account block is pinned (verified at 1440x900, 1280x700 and in the 390px drawer).
- Fixed: navigation.spec expects the nav element itself to be position:sticky on desktop; it was an inner wrapper.
