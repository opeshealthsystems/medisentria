import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { api, downloadCsv } from '../api';
import { Async, Field, Form, Pager, Section, StatusBadge, Table, toneOf, useAction, useRequestKey } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
/** Review steps valid from a state; the server still enforces the transition and the reviewer's role. */
export function validMoves(state) {
    if (state === 'DUPLICATE_FLAGGED')
        return ['duplicate-resolution'];
    if (state === 'SUBMITTED')
        return ['approval'];
    if (state === 'APPROVED')
        return ['activation'];
    return [];
}
/** After registering: open the record only for someone who may read it; otherwise stay and confirm the reference. */
export function afterSubmitTarget(canRead, facilityRef) { return canRead ? paths.record('facilities', facilityRef) : null; }
export function queuePath(state, cursor) {
    const q = new URLSearchParams();
    if (state)
        q.set('state', state);
    if (cursor)
        q.set('cursor', cursor);
    q.set('limit', '50');
    return `/facilities/review-queue?${q.toString()}`;
}
/**
 * Cursor for "Show more": only from pages requested for the stage still selected. While the first page for a new stage is
 * still loading (the previous stage's page is on screen), there is no cursor, so an old cursor can never skip facilities.
 */
export function queueCursor(state, first, more) {
    if (!first || first.state !== state)
        return null;
    if (more && more.state === state)
        return more.next;
    return first.page?.nextCursor ?? null;
}
function ReviewQueue() {
    const { t, lang } = useSession();
    const [state, setState] = useState('');
    const first = useLoad(() => api('GET', queuePath(state, null)).then((page) => ({ state, page })), [state]);
    const [more, setMore] = useState(null);
    const page = useAction();
    const cur = more && more.state === state ? more : null;
    const next = queueCursor(state, first.data, more);
    const shown = first.data && first.data.state === state ? first.data.page : null;
    return (_jsxs(Section, { title: t('facQueue'), children: [_jsx(Field, { label: t('facQueueState'), children: (id) => _jsxs("select", { id: id, value: state, onChange: (e) => { setMore(null); setState(e.target.value); }, children: [_jsx("option", { value: "", children: t('facAllStates') }), ['SUBMITTED', 'DUPLICATE_FLAGGED', 'APPROVED'].map((x) => _jsx("option", { value: x, children: label(STATE_LABELS, x, lang) }, x))] }) }), _jsx(Async, { load: first, children: () => {
                    const rows = [...(shown?.items ?? []), ...(cur?.items ?? [])];
                    return rows.length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('facQueue'), head: [t('facCode'), t('status'), t('facArea'), t('facExpiry'), t('actions')], rows: rows.map((v) => [v.officialCode, _jsx(StatusBadge, { text: label(STATE_LABELS, v.state, lang), tone: toneOf(v.state) }, "s"), v.geographyCode, v.licenceExpiry, _jsx(Link, { className: "btn small", to: paths.record('facilities', v.facilityRef), children: t('openRecord') }, v.facilityRef)]) }));
                } }), next && _jsx("button", { className: "btn", disabled: page.busy, onClick: async () => {
                    const forState = state;
                    const r = await page.run(() => api('GET', queuePath(forState, next)));
                    if (r)
                        setMore((m) => forState !== state ? m : { state: forState, items: [...(m && m.state === forState ? m.items : []), ...r.items], next: r.nextCursor });
                }, children: t('facQueueMore') }), page.status] }));
}
export function FacilitiesWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const submit = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ code: '', licence: '', expiry: '', area: '', rep: '' });
    const [ref, setRef] = useState('');
    const [submitted, setSubmitted] = useState(null);
    const report = useLoad(() => api('GET', '/facilities/report'));
    const [stateFilter, setStateFilter] = useState('');
    // The register is paged by number on the server (100 a page, by official code); a short page ends the list.
    const list = usePagedList(`/facilities${stateFilter ? `?state=${encodeURIComponent(stateFilter)}` : ''}`, undefined, 100);
    const exp = useAction();
    const [exported, setExported] = useState(false);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const register = async () => {
        const facilityRef = key.forContent(f);
        const v = await submit.run(() => api('POST', '/facilities', { facilityRef, revision: 1, officialCode: f.code, licenceRef: f.licence, licenceExpiry: f.expiry, geographyCode: f.area, representativeRef: f.rep }));
        if (v) {
            key.done();
            const to = afterSubmitTarget(can('facilities.read'), v.facilityRef);
            if (to)
                nav(to);
            else {
                setSubmitted(v);
                setF({ code: '', licence: '', expiry: '', area: '', rep: '' });
            }
        }
    };
    return (_jsxs(Page, { areaKey: "facilities", kind: "workspace", title: t('nav.facilities'), description: t('desc.facilities'), children: [can('facilities.submit') && (_jsxs(Section, { title: t('facRegister'), children: [_jsxs(Form, { busy: submit.busy, submitLabel: t('facRegister'), onSubmit: register, children: [_jsx(Field, { label: t('facCode'), children: (id) => _jsx("input", { id: id, value: f.code, onChange: set('code'), required: true }) }), _jsx(Field, { label: t('facLicence'), children: (id) => _jsx("input", { id: id, value: f.licence, onChange: set('licence'), required: true }) }), _jsx(Field, { label: t('facExpiry'), children: (id) => _jsx("input", { id: id, type: "date", value: f.expiry, onChange: set('expiry'), required: true }) }), _jsx(Field, { label: t('facArea'), children: (id) => _jsx("input", { id: id, value: f.area, onChange: set('area'), required: true }) }), _jsx(Field, { label: t('facRep'), children: (id) => _jsx("input", { id: id, value: f.rep, onChange: set('rep'), required: true }) })] }), submit.status, submitted && _jsx("p", { role: "status", className: "ok", children: t('facSubmitted', { ref: submitted.facilityRef }) })] })), can('facilities.review') && _jsx(ReviewQueue, {}), can('facilities.read') && _jsxs(_Fragment, { children: [_jsx(Section, { title: t('facSearch'), children: _jsx(Form, { busy: false, submitLabel: t('open'), onSubmit: () => nav(paths.record('facilities', ref.trim())), children: _jsx(Field, { label: t('facReference'), children: (id) => _jsx("input", { id: id, value: ref, onChange: (e) => setRef(e.target.value), required: true, pattern: "[A-Za-z0-9_\\-]{1,64}" }) }) }) }), _jsxs(Section, { title: t('facRegisterList'), children: [_jsx(Field, { label: t('facFilterState'), children: (id) => _jsxs("select", { id: id, value: stateFilter, onChange: (e) => setStateFilter(e.target.value), children: [_jsx("option", { value: "", children: t('facAllStates') }), ['SUBMITTED', 'DUPLICATE_FLAGGED', 'REJECTED', 'APPROVED', 'ACTIVATED', 'SUSPENDED'].map((x) => _jsx("option", { value: x, children: label(STATE_LABELS, x, lang) }, x))] }) }), _jsx(Async, { load: list, children: (rows) => (_jsx(Table, { paged: true, caption: t('facRegisterList'), head: [t('facCode'), t('status'), t('facArea'), t('facExpiry'), t('actions')], rows: (Array.isArray(rows) ? rows : []).map((v) => [v.officialCode, _jsx(StatusBadge, { text: label(STATE_LABELS, v.state, lang), tone: toneOf(v.state) }, "s"), v.geographyCode, v.licenceExpiry, _jsx(Link, { className: "btn small", to: paths.record('facilities', v.facilityRef), children: t('openRecord') }, v.facilityRef)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 }), _jsx("button", { className: "btn small", disabled: exp.busy, onClick: async () => { if (await exp.run(() => downloadCsv('/facilities/export', 'facility-register.csv')))
                                    setExported(true); }, children: t('downloadCsvLabel') }), exp.status, exported && _jsx("p", { role: "status", className: "muted", children: t('exportDone') })] }), _jsx(Section, { title: t('verified'), children: _jsx(Async, { load: report, children: (r) => (_jsx(Table, { caption: t('verified'), head: [t('facCode'), t('status'), t('facExpiry'), t('actions')], rows: (r.verified ?? []).map((v) => [v.officialCode, _jsx(StatusBadge, { text: label(STATE_LABELS, v.state, lang), tone: toneOf(v.state) }, "s"), v.licenceExpiry, _jsx(Link, { className: "btn small", to: paths.record('facilities', v.facilityRef), children: t('openRecord') }, v.facilityRef)]) })) }) })] })] }));
}
export function FacilitiesRecord({ id }) {
    const { t, lang, can } = useSession();
    const f = useLoad(() => api('GET', `/facilities/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const [current, setCurrent] = useState(null);
    const v = current ?? f.data;
    const [reason, setReason] = useState('LICENCE_UNDER_REVIEW');
    const move = async (action) => {
        const r = await step.run(() => api('POST', `/facilities/${encodeURIComponent(id ?? '')}/${action}`, action === 'suspension' ? { reasonCode: reason } : undefined));
        if (r)
            setCurrent(r);
    };
    return (_jsxs(Page, { areaKey: "facilities", kind: "record", title: t('recordTitle', { area: t('nav.facilities') }), recordLabel: v?.officialCode, children: [!current && _jsx(Async, { load: f, children: () => null }), v && (_jsxs(Section, { title: v.officialCode, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('facCode') }), _jsx("dd", { children: v.officialCode }), _jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(StatusBadge, { text: label(STATE_LABELS, v.state, lang), tone: toneOf(v.state) }) }), _jsx("dt", { children: t('revision') }), _jsx("dd", { children: v.revision }), _jsx("dt", { children: t('facArea') }), _jsx("dd", { children: v.geographyCode }), _jsx("dt", { children: t('facExpiry') }), _jsx("dd", { children: v.licenceExpiry }), v.licenceRef && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('facLicence') }), _jsx("dd", { children: v.licenceRef })] }), v.representativeRef && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('facRep') }), _jsx("dd", { children: v.representativeRef })] }), _jsx("dt", { children: t('eligible') }), _jsx("dd", { children: v.eligibleForOfficialReports ? '✔' : '✖' })] }), can('facilities.review') && validMoves(v.state).length > 0 && (_jsx("div", { className: "row-actions", "aria-live": "polite", children: validMoves(v.state).map((m) => _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => move(m), children: t(m === 'duplicate-resolution' ? 'resolveDup' : m === 'approval' ? 'approve' : 'activate') }, m)) })), can('facilities.review') && v.state === 'ACTIVATED' && (_jsx(Form, { busy: step.busy, confirm: true, submitLabel: t('facSuspend'), onSubmit: () => move('suspension'), children: _jsx(Field, { label: t('facSuspendReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), required: true, pattern: "[A-Z][A-Z0-9_]{2,59}" }) }) })), step.status] }))] }));
}
export function FacilitiesReports() {
    const { t, lang } = useSession();
    const report = useLoad(() => api('GET', '/facilities/report'));
    return (_jsxs(Page, { areaKey: "facilities", kind: "reports", title: t('reportsTitle', { area: t('nav.facilities') }), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), _jsx(Async, { load: report, children: (r) => _jsxs(_Fragment, { children: [_jsx(Section, { title: t('verified'), children: _jsx(Table, { caption: t('verified'), head: [t('facCode'), t('status'), t('facExpiry')], rows: (r.verified ?? []).map((v) => [v.officialCode, label(STATE_LABELS, v.state, lang), v.licenceExpiry]) }) }), _jsx(Section, { title: t('expiringLicences'), children: _jsx(Table, { caption: t('expiringLicences'), head: [t('facCode'), t('facExpiry')], rows: (r.licenceExpiringWithin60Days ?? []).map((v) => [v.officialCode, v.licenceExpiry]) }) })] }) })] }));
}
