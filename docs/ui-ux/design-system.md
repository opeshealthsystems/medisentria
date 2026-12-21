# Visual system and shared components

**Owner decision 2026-12-21: the signed-in app uses the Medicuria drawing pattern app-wide** (see [medicuria-pattern.md](medicuria-pattern.md)). Its colours, radii, type scale and sizes replace the earlier blue/neutral palette; they live once in `apps/web/src/styles.css` (`:root`) and are mirrored in tokens.css. Public pages (landing, about, what we monitor, who it is for, request access, sign-in) keep their separate 'atlas' design under `.public`/`.auth`.

Use tokens.css as the semantic colour/size reference. Import or translate tokens once into the existing styling layer; avoid per-page palettes, literal hex values, arbitrary utility values or a new UI framework. Light theme first; no unsupported dark theme toggle. No glow, gradients, glass effects, heavy shadows, neon colours or coloured dashboard tiles competing for attention. The only permitted shadow is `--shadow-floating` on menus and popovers.

Frame: white 64px top bar (logo, scope and role, global search, language, help, notifications, user menu), navy `#073656` sidebar 272px with grouped, capability-filtered menus (drawer below 1024px), warm canvas `#F7F5F0`, white cards. Colour meanings: red critical/urgent, amber waiting/late, green finished, blue information/routine, grey not live, navy actions and selection; never colour alone.

## Layout and typography

Inter (self-hosted) with a system fallback stack, base 16px and line-height 1.5. Page heading 28px/1.25 desktop and 24px mobile; section 20px/1.35; card heading 18px; table/body 14–16px; secondary text 14px; metadata minimum 12px only when nonessential. Weights 400/500/600/700. Tabular numerals for counts, no all-caps paragraphs. Long French text wraps without clipping; avoid fixed text heights.

Spacing scale 4/8/12/16/24/32/48px. Page padding 24px desktop, 16px tablet/mobile. Form/table gaps 16px; major sections 24px. Content max-width 1440px; form reading width 960px; prose 72ch. Shell columns use minmax(0,1fr), children min-width:0. Tables scroll only within labelled regions when truly needed; page itself must not overflow at 360px. Cards have 1px subtle borders, 8px radius, 16–24px padding and natural height. Buttons and fields use 6px radius; status pills 4px. Top bar minimum 64px; sidebar 272px. Sticky layers must not obscure focus, content or notifications.

Desktop >=1024px permanent sidebar; 768–1023px drawer/compact layout; <768px drawer plus single-column forms. Field workflows may add at most four permission-filtered bottom destinations using the same route registry and safe-area padding; no duplicated competing navigation. Dashboard grid 1/2/3–4 columns by available width; never shrink cards below readable content. Quick actions precede KPIs. Show scope, reporting period, freshness and completeness alongside every aggregate; missing data is not zero.

## Colour and interaction

Warm neutral canvas, white surfaces, dark text and one navy action family. Use semantic status colours only with text/icon: neutral draft, blue in progress/submitted, amber pending review/stale, green verified/accepted/completed, red rejected/critical/error. Domain status meanings must be verified: transport delivered is not officially accepted; recorded confirmed is not verified laboratory evidence. Connection state is separate from clinical/workflow status. Disabled states use explicit styling and text; no blanket opacity that makes essential labels unreadable.

Body text contrast >=4.5:1; large text and required UI boundaries/focus >=3:1. Validate actual token pairs, hover, active and focus on light and dark surfaces. 44px minimum interactive targets for touch; 36px desktop compact controls only with a 44px hit area. Primary buttons use white on primary blue; hover darkens, not glows. Focus is a visible 3px outline with 2px offset. Reduced motion honoured; optional transitions 120–160ms only. Never convey meaning by colour alone.

## Shared component inventory

| Component | Required behaviour |
|---|---|
| AppShell, Sidebar, MobileDrawer, Topbar | Shared route registry, capabilities, current scope, language, keyboard/focus support |
| PageHeader, Breadcrumbs, ActionBar | One h1, readable title/description, permitted primary action and secondary actions above statistics |
| Button, IconButton, LinkButton | Primary/secondary/quiet/destructive, loading with stable width, disabled reason, accessible names |
| Card, StatCard, Section | Consistent sizing; label/value/unit/scope/freshness; unavailable and zero distinguished |
| Field, Input, Select, Combobox, Textarea | Persistent labels, required indicator, descriptions, error IDs, server errors; no placeholder-only labels |
| DateRange, CodePicker, ScopePicker | Valid ranges/timezone, safe authorised options, terminology system+version retained, no fabricated catalogue |
| FormSection, ValidationSummary | Logical grouping, dirty-state handling, focus first error, preserve entered values after failure |
| DataTable, MobileRecordCard | Server paging/filter/sort, total/unknown total, accessible headers, stable row keys, scoped selection and permission-filtered row actions |
| FilterBar, Pagination | Clear filters, empty vs filtered-empty, request cancellation; no client-only filtering of unbounded sensitive datasets |
| StatusBadge, ConnectionIndicator | Translated text plus icon, consistent semantic variants, distinct clinical/transport/review states |
| Tabs | Real button/link semantics, keyboard arrows when tab widget, authorised panels; readable stable query values if deep-linking tabs |
| Dialog, ConfirmDialog, Drawer | Accessible name/description, focus trap/restore, Escape, reason/impact for irreversible actions; avoid nested modal stacks |
| LoadingState, Skeleton, EmptyState, ErrorState | No false zero, useful permitted next action, retry preserves scope; no endless spinner |
| Banner, InlineAlert, Toast | Persistent blocking errors inline, aria-live for meaningful updates, no sensitive toast content; success only after receipt |
| EvidenceTimeline, RevisionHistory, ReceiptPanel | Source/effective version/actor/time, amendments and rejection; no overwriting historical evidence |
| ExportDialog, ExportJob, PrintView | Independent grants, scope/period/policy/recipient, completeness warnings and audit; downloads reauthorised |

Implement components required by active increments now; record later ones as deferred. Do not create decorative placeholders and claim completion. Shared components contain no hard-coded business roles; consume capabilities and explicit props. All destructive/mutating actions require server validation and duplicate-submit protection. Preserve optimistic concurrency versions; a conflict offers reload/reconcile without silently overwriting.

## Forms, reports and accessibility

Use every applicable master domain/page/legacy field; show/hide fields by workflow and permissions, not arbitrary visual simplification. Server is authoritative for validation. Required lookup failure blocks unsafe submission and explains why. Show units, locale-aware dates/numbers and timezone; use Africa/Douala for Cameroon display where configured, retain UTC storage and correct date-only semantics. Prevent duplicate requests, retain draft on recoverable failures, warn about unsaved edits. Do not cache sensitive drafts offline unless approved encrypted offline capability exists.

Reports support authorised aggregate scope, definition version, source watermark, missing/zero distinction, revision, approval and receipt state. Print styles remove navigation and interactive controls, repeat table headings, prevent clipped rows, include scope/period/generated time/page numbering where supported and watermark synthetic/unapproved output. CSV exports must neutralise formula injection; download authorisation cannot rely on possessing a URL. Charts include text/table equivalents, labelled units and non-colour distinctions.

Support keyboard-only operation, semantic landmarks, screen readers, browser zoom 200% and reflow 400%, reduced motion, loading announcements and error summaries. Test both EN and FR at 360/390/768/1024/1280/1440px with long values and empty/error states. Do not label WCAG conformance as proven from a colour check alone.
