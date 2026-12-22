import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmInline, useConfirmStep } from './ConfirmButton';
import { useCallback, useId, useRef, useState } from 'react';
import { explain, isStepUpRequired } from '../api';
import { StepUpPrompt } from './StepUpPrompt';
import { isEmpty } from './useLoad';
import { useSession } from '../session';
import { useUnsavedChanges } from '../hooks/useUnsavedChanges';
import { markSubmitting, settleSubmit } from '../hooks/unsavedRegistry';
import { Circle, CircleAlert, CircleCheck, Clock, Info, Inbox, TriangleAlert } from 'lucide-react';
import './components.css';
export function PageHeader({ title, description }) {
    return _jsxs("header", { className: "page-header", children: [_jsx("h1", { tabIndex: -1, id: "page-title", children: title }), description && _jsx("p", { className: "muted", children: description })] });
}
export function Section({ title, children }) {
    return _jsxs("section", { className: "card", "aria-label": title, children: [_jsx("h2", { children: title }), children] });
}
export function Field({ label, children, hint }) {
    const id = useId();
    return _jsxs("div", { className: "field", children: [_jsx("label", { htmlFor: id, children: label }), children(id), hint && _jsx("small", { className: "muted", children: hint })] });
}
/** Shared message box. Errors and dangers announce as alerts by default; pass role to override (e.g. "note" for static guidance). */
export function Notice({ kind, role, label, children }) {
    return _jsxs("div", { className: `notice ${kind}`, role: role ?? (kind === 'error' || kind === 'danger' ? 'alert' : 'status'), "aria-label": label, children: [_jsx(NoticeIcon, { kind: kind }), _jsx("div", { className: "notice-body", children: children })] });
}
const NOTICE_ICON = { error: CircleAlert, danger: TriangleAlert, warning: TriangleAlert, success: CircleCheck, info: Info };
/** Leading icon of a notice or banner: the word says the same thing, the icon and colour only support it. */
export function NoticeIcon({ kind }) {
    const I = NOTICE_ICON[kind];
    return _jsx("span", { className: "notice-icon", children: _jsx(I, { size: 20, strokeWidth: 2, "aria-hidden": "true", focusable: "false" }) });
}
/** Runs an async action and exposes busy/error/done state in the user's language. */
export function useAction() {
    const { lang, t } = useSession();
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState(null);
    const [done, setDone] = useState(false);
    const [stepUp, setStepUp] = useState(false);
    const run = useCallback(async (fn) => {
        setBusy(true);
        setError(null);
        setDone(false);
        setStepUp(false);
        try {
            const r = await fn();
            settleSubmit(true);
            setDone(true);
            return r;
        }
        catch (e) {
            settleSubmit(false);
            setError(explain(e, lang));
            setStepUp(isStepUpRequired(e));
            return undefined;
        }
        finally {
            setBusy(false);
        }
    }, [lang]);
    const status = _jsxs(_Fragment, { children: [error && _jsx(Notice, { kind: "error", children: error }), error && stepUp && _jsx(StepUpPrompt, {}), done && !error && _jsx(Notice, { kind: "success", children: t('done') })] });
    return { run, busy, status };
}
/**
 * A form with one submit button. With `confirm`, the submit is destructive: after the browser's own validation passes, the
 * button asks for confirmation inline, and only "Confirm" calls onSubmit; cancelling changes nothing and refocuses the button.
 */
export function Form({ onSubmit, busy, submitLabel, children, confirm = false }) {
    // Any edit marks the form dirty (warns before leaving). It stays dirty while the save is pending and after a failed save;
    // only a successful action (useAction) clears it, before the page navigates away.
    const dirty = useRef(false);
    useUnsavedChanges(dirty);
    const step = useConfirmStep(busy);
    const formRef = useRef(null);
    const send = () => { markSubmitting(dirty); onSubmit(); };
    const handle = (e) => { e.preventDefault(); if (confirm)
        step.ask();
    else
        send(); };
    return (_jsxs("form", { ref: formRef, onSubmit: handle, onInput: () => { dirty.current = true; }, onChange: () => { dirty.current = true; }, className: "form", children: [children, confirm && step.asking
                ? _jsx("div", { className: "form-actions", children: _jsx(ConfirmInline, { label: submitLabel, disabled: busy, onCancel: step.cancel, onConfirm: () => {
                            // Fields may have changed while the prompt was open: re-run the browser's validation before sending.
                            const valid = formRef.current?.reportValidity() ?? true;
                            step.done();
                            if (valid)
                                send();
                        } }) })
                : _jsx("div", { className: "form-actions", children: _jsx("button", { ref: step.opener, type: "submit", className: "btn primary", disabled: busy, children: submitLabel }) })] }));
}
/** numeric lists the column indexes holding numbers; those columns are right-aligned. */
/** The server loads lists up to a fixed size (newest first). A list of exactly that size may have older entries that are not shown. */
export const LIST_LIMITS = [100, 200, 300, 500, 1000];
export const mayBeCapped = (n) => LIST_LIMITS.includes(n);
/** paged: the list is keyset-paged (see Pager), so a full page is not a cut-off and the cut-off notice is not shown. */
export function Table({ caption, head, rows, numeric = [], paged = false }) {
    const num = (j) => (numeric.includes(j) ? 'num' : undefined);
    const { t } = useSession();
    if (rows.length === 0)
        return _jsx("p", { className: "muted", children: t('none') });
    return (_jsxs(_Fragment, { children: [_jsx("div", { className: "table-wrap", tabIndex: 0, role: "region", "aria-label": caption, children: _jsxs("table", { children: [_jsx("caption", { className: "sr-only", children: caption }), _jsx("thead", { children: _jsx("tr", { children: head.map((h) => _jsx("th", { scope: "col", className: num(head.indexOf(h)), children: h }, h)) }) }), _jsx("tbody", { children: rows.map((r, i) => _jsx("tr", { children: r.map((c, j) => _jsx("td", { "data-label": head[j], className: num(j), children: c }, j)) }, i)) })] }) }), !paged && mayBeCapped(rows.length) && _jsx("p", { className: "muted", role: "note", children: t('listCapNote', { n: rows.length }) })] }));
}
/** Load more / count line under a paged list. A real button (keyboard and touch), a polite status for assistive technology, and a retry that keeps the rows already shown. */
export function Pager({ list, count }) {
    const { t } = useSession();
    if (count === 0 && !list.hasMore)
        return null;
    return (_jsxs("div", { className: "pager", children: [_jsx("p", { className: "muted", role: "status", "aria-live": "polite", children: list.hasMore ? t('pagerShown', { n: count }) : t('pagerEnd', { n: count }) }), list.moreError && _jsx("div", { role: "alert", className: "notice error", children: list.moreError }), list.hasMore && _jsx("button", { type: "button", className: "btn", disabled: list.loadingMore || list.refreshing, "aria-busy": list.loadingMore || list.refreshing, onClick: list.loadMore, children: list.loadingMore ? t('loading') : t(list.moreError ? 'retry' : 'cmdMore') })] }));
}
export const uuid = () => crypto.randomUUID();
export const when = (iso, lang) => (iso ? new Date(iso).toLocaleString(lang) : '');
const BADGE_ICON = { neutral: Circle, info: Info, warning: Clock, success: CircleCheck, danger: CircleAlert };
export function StatusBadge({ text, tone }) {
    const I = BADGE_ICON[tone];
    return _jsxs("span", { className: `badge ${tone}`, children: [_jsx(I, { size: 16, strokeWidth: 2, "aria-hidden": "true", focusable: "false" }), " ", text] });
}
export const toneOf = (state) => ['APPROVED', 'ACTIVE', 'VERIFIED', 'PUBLISHED'].includes(state) ? 'success' : ['REJECTED', 'REVOKED', 'EXPIRED'].includes(state) ? 'danger'
    : ['REQUESTED', 'SUBMITTED', 'IMPORTED'].includes(state) ? 'info'
        : ['SUSPENDED', 'DUPLICATE_FLAGGED', 'PENDING', 'PENDING_REVIEW', 'OVERDUE'].includes(state) ? 'warning' : 'neutral';
/** Shows loading, a failure with a retry button, or the data. A failed or pending request is never displayed as "no records". */
export function Async({ load, children }) {
    const { t } = useSession();
    if (load.error)
        return _jsxs("div", { role: "alert", className: "notice error", children: [_jsx(NoticeIcon, { kind: "error" }), _jsxs("div", { className: "notice-body", children: [load.error, " ", _jsx("button", { className: "btn small", onClick: load.reload, children: t('retry') })] })] });
    if (load.loading)
        return _jsxs("div", { className: "state state-loading muted", role: "status", children: [_jsxs("span", { className: "skeleton-rows", "aria-hidden": "true", children: [_jsx("i", {}), _jsx("i", {}), _jsx("i", {})] }), _jsx("span", { children: t('loading') })] });
    // undefined (a 204 or empty body) is treated exactly like null: nothing to show, never passed to the page.
    if (isEmpty(load.data))
        return _jsxs("div", { className: "state state-empty muted", role: "status", children: [_jsx(Inbox, { size: 20, strokeWidth: 2, "aria-hidden": "true", focusable: "false" }), _jsx("span", { children: t('none') })] });
    return _jsx(_Fragment, { children: children(load.data) });
}
/**
 * Stable idempotency key per submission. The same form content reuses the same key, so a retry after a lost response is the same
 * request; changing the content, or a confirmed success, starts a new one.
 */
export function useRequestKey() {
    const ref = useRef(null);
    return {
        forContent: (content) => {
            const fp = JSON.stringify(content);
            if (!ref.current || ref.current.fp !== fp)
                ref.current = { fp, id: uuid() };
            return ref.current.id;
        },
        done: () => { ref.current = null; },
    };
}
/** Filter controls above a list: a responsive grid that collapses to one column on small screens. Pass onSubmit to render a form. */
export function FilterBar({ children, onSubmit }) {
    return onSubmit ? _jsx("form", { className: "filter-bar", onSubmit: onSubmit, children: children }) : _jsx("div", { className: "filter-bar", children: children });
}
/** A single checkbox with its label correctly associated by id. */
export function CheckboxField({ label, checked, onChange, hint }) {
    const id = useId();
    return _jsxs("div", { className: "field checkbox-field", children: [_jsxs("span", { className: "checkbox-row", children: [_jsx("input", { id: id, type: "checkbox", checked: checked, onChange: (e) => onChange(e.target.checked) }), _jsx("label", { htmlFor: id, children: label })] }), hint && _jsx("small", { className: "muted", children: hint })] });
}
/** A titled group inside a card. Use instead of nesting a Section (card) inside another card. */
export function SubSection({ title, children }) {
    return _jsxs("section", { className: "subsection", "aria-label": title, children: [_jsx("h3", { children: title }), children] });
}
/** Filter chips with counts: a toggle group (aria-pressed). Unselected white with dark text, selected solid navy. */
export function Chips({ label, value, onChange, options }) {
    return (_jsx("div", { className: "chips", role: "group", "aria-label": label, children: options.map((o) => (_jsxs("button", { type: "button", className: "chip", "aria-pressed": o.value === value, onClick: () => onChange(o.value), children: [o.label, o.count !== undefined && _jsx("span", { className: "chip-count", children: o.count })] }, o.value))) }));
}
/** One figure: small label, large tabular number, optional status dot and link. A missing figure is "Not available", never 0. */
export function KpiCard({ label, value, tone = 'neutral', unavailable, icon, hint }) {
    return (_jsxs("div", { className: `kpi ${tone}`, children: [_jsx("span", { className: "kpi-dot", "aria-hidden": "true", children: icon }), _jsxs("div", { className: "kpi-body", children: [_jsx("span", { className: "kpi-label", children: label }), unavailable ? _jsx("span", { className: "kpi-value kpi-na", children: unavailable }) : _jsx("span", { className: "kpi-value", children: value }), hint && _jsx("small", { className: "muted", children: hint })] })] }));
}
/** A full-width banner with one action, for something that needs attention now (red for critical, amber for late). */
export function AlertBanner({ kind, title, children, action }) {
    return (_jsxs("div", { className: `banner ${kind}`, role: kind === 'danger' ? 'alert' : 'status', children: [_jsx(NoticeIcon, { kind: kind }), _jsxs("div", { className: "banner-text", children: [_jsx("strong", { children: title }), children && _jsxs("span", { children: [" ", children] })] }), action && _jsx("div", { className: "banner-action", children: action })] }));
}
/** Nothing to show yet: says why and offers the next permitted action. */
export function EmptyState({ title, children, action }) {
    return (_jsxs("div", { className: "empty-state", children: [_jsx(Inbox, { size: 24, strokeWidth: 2, "aria-hidden": "true", focusable: "false" }), _jsx("strong", { children: title }), children && _jsx("p", { className: "muted", children: children }), action] }));
}
/** Placeholder bars while data loads (decorative; pair with a status text for screen readers). */
export function SkeletonRows({ rows = 3 }) {
    return _jsx("span", { className: "skeleton-rows", "aria-hidden": "true", children: Array.from({ length: rows }, (_, i) => _jsx("i", {}, i)) });
}
