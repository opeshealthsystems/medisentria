# MEDISENTRIA UI/UX implementation contract

User instruction, 2026-12-08: friendly URLs, clean consistent colours, correct role-based sidebar, reusable components, complete workflows and documented route/permission checks. Implement this contract in the existing frontend; do not rebuild or change frameworks solely for this handoff.

## Read and implement

1. [Route catalogue](routes.md) and [machine-readable routes](routes.json): all 60 applicable modules, original specified pages/fields and applicable legacy-page inventory. Module IDs remain internal traceability only.
2. [Permissions and navigation](permissions.md): operation and scope checks, role personas, sidebar and session behaviour.
3. [Design system and components](design-system.md), with [CSS tokens](tokens.css).
4. [Acceptance checks](acceptance.md): automated and manual evidence required for implementation completion.

Baseline inspected: `build/claude-increment-1` at `c9b80823c19114dba2c45bec462f1351d05a516d`. Existing frontend: React/TypeScript, React Router, Vite, Vitest and Playwright under apps/web. Existing foundation routes are already readable. Extend apps/web/src/routes.ts, components/Layout.tsx, components/ui.tsx, styles.css, i18n.ts and their tests. Preserve working features and backend controls. Next.js migration is not required by this handoff.

The immutable master v3.14.0 remains the functional baseline. This user-directed contract supersedes coded route candidates in that master for presentation and navigation only; do not edit the master. Preserve all workflows, domain fields, reports and original acceptance scenarios. Per-increment limits remain: six foundation modules first, reviewed disease/programme/reporting slice next. Mapping a future route does not authorise activating an unfinished feature. MF modules remain outside this product.

## Deliverables Claude must implement

- Central typed route definitions, route builders, navigation groups, bilingual label keys, icon mapping, operation permission keys, scope requirements and activation flags. Keep module traceability in docs, not rendered strings or URLs. Do not generate routes from module/screen IDs.
- Server-provided effective capabilities, server-enforced permissions, scoped API queries and object checks. Shared frontend guards improve UX but are not a security boundary.
- Reusable shell, sidebar, components and tokens; migrate existing pages to them rather than maintaining competing styles.
- Working in-scope screens and transitions with all master fields, state feedback, receipts and revision history. Each legacy page must have its specific route/tab mapping recorded, not be silently replaced by a generic CRUD table.
- Updated OpenAPI/action mapping, route/permission tests, build/lint/type checks, real-backend integration checks, browser screenshots and explicit unresolved items. Document test commands, commit SHA and CI job links; do not mark mock UI tests as backend security proof.

## Adoption and coordination

This handoff is isolated from Claude's ongoing application branch. Read it directly or cherry-pick its documentation commit onto the current feature branch after checking overlap. Keep only one application implementation owner. No automatic merge, production deployment, force push, weakened tests or invented institutional approval. All eight release gates remain open.

This commit delivers requirements and token reference files, not a completed or tested UI implementation. Use acceptance.md to establish implementation evidence.
