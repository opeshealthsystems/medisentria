import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, authFetch, getToken } from '../api';
import { Async, Field, Section, StatusBadge, Table, useAction, when, Notice, FilterBar } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
import { reasonText } from '../codes';
const B = '/imports';
export const MAX_BYTES = 2_000_000;
const STATES = ['VALIDATED', 'INVALID', 'COMMITTED', 'REJECTED', 'COMMIT_FAILED'];
const tone = (s) => (s === 'COMMITTED' ? 'success' : s === 'VALIDATED' ? 'info' : s === 'REJECTED' ? 'neutral' : 'warning');
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`imps.${s}`), tone: tone(s) }); }
/** "column:CODE" or "CODE" (or "FILE:field:CODE") made readable with the dataset's column label. */
export function problemText(p, columns, lang) {
    const parts = p.split(':');
    const code = parts[parts.length - 1];
    const col = parts.length > 1 ? columns.find((c) => c.key === parts[parts.length - 2]) : undefined;
    const label = col ? (lang === 'fr' ? col.labelFr : col.labelEn) : parts.length > 1 ? parts[parts.length - 2] : '';
    return label ? `${label}: ${reasonText(code, lang)}` : reasonText(code, lang);
}
/** Authenticated CSV download: fetched with the bearer token, saved through a temporary object URL. */
async function download(path, name) {
    const r = await authFetch(`/api/v1${path}`, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
    if (!r.ok)
        throw new Error(String(r.status));
    const url = URL.createObjectURL(await r.blob());
    const a = document.createElement('a');
    a.href = url;
    a.download = name;
    a.click();
    URL.revokeObjectURL(url);
}
function Templates({ sets }) {
    const { t, lang } = useSession();
    const act = useAction();
    return (_jsxs(Section, { title: t('impTemplates'), children: [_jsx("p", { className: "muted", children: t('impTemplatesHint') }), _jsx(Table, { caption: t('impTemplates'), head: [t('impDataset'), t('impColumns'), t('actions')], rows: sets.map((d) => [
                    _jsxs("span", { children: [_jsx("strong", { children: lang === 'fr' ? d.titleFr : d.titleEn }), _jsx("br", {}), _jsx("span", { className: "muted", children: lang === 'fr' ? d.descriptionFr : d.descriptionEn })] }, "n"),
                    String((d.columns ?? []).length),
                    _jsxs("span", { className: "actions", children: [_jsx("button", { type: "button", className: "btn small", onClick: () => act.run(() => download(`${B}/datasets/${encodeURIComponent(d.code)}/template`, `${d.code}-template.csv`)), children: t('impDownloadTemplate') }), ' ', _jsx("button", { type: "button", className: "btn small secondary", onClick: () => act.run(() => download(`${B}/datasets/${encodeURIComponent(d.code)}/guide`, `${d.code}-guide.csv`)), children: t('impDownloadGuide') })] }, "a")
                ]) }), act.status] }));
}
function Upload({ sets, onDone }) {
    const { t, lang } = useSession();
    const act = useAction();
    const [dataset, setDataset] = useState(sets[0]?.code ?? '');
    const [file, setFile] = useState(null);
    const [tooBig, setTooBig] = useState(false);
    const chosen = sets.find((d) => d.code === dataset);
    const go = async () => {
        if (!file || file.size > MAX_BYTES) {
            setTooBig(true);
            return;
        }
        const content = await file.text();
        const v = await act.run(() => api('POST', `${B}/batches`, { batchId: crypto.randomUUID(), dataset, fileName: file.name.slice(0, 200), content }));
        if (v)
            onDone(v.batchId);
    };
    return (_jsx(Section, { title: t('impUpload'), children: _jsxs("form", { className: "form", onSubmit: (e) => { e.preventDefault(); void go(); }, children: [_jsx(Field, { label: t('impDataset'), children: (id) => _jsx("select", { id: id, value: dataset, onChange: (e) => setDataset(e.target.value), children: sets.map((d) => _jsx("option", { value: d.code, children: lang === 'fr' ? d.titleFr : d.titleEn }, d.code)) }) }), _jsx(Field, { label: t('impFile'), hint: t('impFileHint'), children: (id) => _jsx("input", { id: id, type: "file", accept: ".csv,text/csv", required: true, onChange: (e) => { const f = e.target.files?.[0] ?? null; setFile(f); setTooBig(!!f && f.size > MAX_BYTES); } }) }), chosen && _jsxs("p", { className: "muted", children: [t('impExpectedColumns'), ": ", (chosen.columns ?? []).map((c) => c.key).join(', ')] }), tooBig && _jsx(Notice, { kind: "error", role: "alert", children: reasonText('IMPORT_FILE_TOO_LARGE', lang) }), act.busy && _jsx("progress", { "aria-label": t('impUploading') }), _jsx("button", { type: "submit", className: "btn", disabled: act.busy || !file || tooBig, children: t('impUploadDo') }), act.status] }) }));
}
const FILTERS = { state: oneOf(STATES) };
export function ImportsWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const [{ state }, setFilters] = useUrlFilters(FILTERS);
    const setState = (v) => setFilters({ state: v });
    const [cursor, setCursor] = useState(null);
    const sets = useLoad(() => api('GET', `${B}/datasets`));
    const qs = new URLSearchParams({ ...(state ? { state } : {}), ...(cursor !== null ? { cursor: String(cursor) } : {}) }).toString();
    const list = useLoad(() => api('GET', `${B}/batches${qs ? `?${qs}` : ''}`), [qs]);
    const title = (code) => { const d = sets.data?.find((x) => x.code === code); return d ? (lang === 'fr' ? d.titleFr : d.titleEn) : code; };
    return (_jsxs(Page, { areaKey: "administrationImports", kind: "workspace", title: t('nav.administrationImports'), description: t('desc.administrationImports'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('impNote') }), _jsxs("p", { className: "muted", children: [t('impOtherImports'), " ", _jsx(Link, { to: paths.area('regions'), children: t('nav.regions') }), " \u00B7 ", _jsx(Link, { to: paths.area('codeSets'), children: t('nav.codeSets') })] }), _jsx(Async, { load: sets, children: (ds) => (_jsxs(_Fragment, { children: [_jsx(Templates, { sets: ds }), can('administration.imports.upload') && _jsx(Upload, { sets: ds, onDone: (id) => nav(paths.record('administrationImports', id)) })] })) }), _jsxs(Section, { title: t('impBatches'), children: [_jsx(FilterBar, { children: _jsx(Field, { label: t('impState'), children: (id) => _jsxs("select", { id: id, value: state, onChange: (e) => { setState(e.target.value); setCursor(null); }, children: [_jsx("option", { value: "", children: t('brAll') }), STATES.map((s) => _jsx("option", { value: s, children: t(`imps.${s}`) }, s))] }) }) }), _jsx(Async, { load: list, children: (p) => (p.items ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('impNone') }) : (_jsxs(_Fragment, { children: [_jsx(Table, { caption: t('impBatches'), head: [t('impFileName'), t('impDataset'), t('impState'), t('impRows'), t('impErrors'), t('impUploadedAt'), t('actions')], rows: (p.items ?? []).map((b) => [b.fileName, title(b.dataset), _jsx(State, { s: b.state }, "s"), String(b.rowCount), String(b.errorCount), when(b.uploadedAt, lang), _jsx(Link, { className: "btn small", to: paths.record('administrationImports', b.batchId), children: t('openRecord') }, b.batchId)]) }), p.nextCursor !== null && _jsx("button", { type: "button", className: "btn small secondary", onClick: () => setCursor(p.nextCursor), children: t('impMore') })] })) })] })] }));
}
export function ImportsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${B}/batches/${rid}`), [id]);
    const sets = useLoad(() => api('GET', `${B}/datasets`));
    const step = useAction();
    const dl = useAction();
    const [cur, setCur] = useState(null);
    const [tab, setTab] = useState('summary');
    const [reason, setReason] = useState('incomplete_data');
    const v = cur ?? rec.data?.batch ?? null;
    const cols = sets.data?.find((d) => d.code === v?.dataset)?.columns ?? [];
    const send = async (path, body) => { const r = await step.run(() => api('POST', `${B}/batches/${rid}/${path}`, body ?? {})); if (r)
        setCur(r); };
    return (_jsxs(Page, { areaKey: "administrationImports", kind: "record", title: t('recordTitle', { area: t('nav.administrationImports') }), recordLabel: v ? v.fileName : undefined, children: [_jsx(Async, { load: rec, children: () => null }), v && rec.data && (_jsxs(_Fragment, { children: [_jsxs("div", { role: "tablist", className: "tabs", children: [_jsx("button", { type: "button", role: "tab", "aria-selected": tab === 'summary', className: tab === 'summary' ? 'btn small' : 'btn small secondary', onClick: () => setTab('summary'), children: t('impSummary') }), ' ', _jsxs("button", { type: "button", role: "tab", "aria-selected": tab === 'errors', className: tab === 'errors' ? 'btn small' : 'btn small secondary', onClick: () => setTab('errors'), children: [t('impErrorsTab'), " (", v.errorCount, ")"] })] }), tab === 'summary' && (_jsxs(Section, { title: v.fileName, children: [(v.state === 'COMMIT_FAILED' || v.state === 'REJECTED') && v.reasonCode && _jsx(Notice, { kind: "warning", role: "status", children: v.reasonCode?.split(':').map((x) => (/^ROW_\d+$/.test(x) ? `${t('impRow')} ${x.slice(4)}` : reasonText(x, lang))).join(' — ') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('impState') }), _jsx("dd", { children: _jsx(State, { s: v.state }) }), _jsx("dt", { children: t('impDataset') }), _jsx("dd", { children: sets.data?.find((d) => d.code === v.dataset)?.[lang === 'fr' ? 'titleFr' : 'titleEn'] ?? v.dataset }), _jsx("dt", { children: t('impRows') }), _jsx("dd", { children: v.rowCount }), _jsx("dt", { children: t('impErrors') }), _jsx("dd", { children: v.errorCount }), _jsx("dt", { children: t('impUploadedBy') }), _jsx("dd", { children: v.uploadedBy }), _jsx("dt", { children: t('impUploadedAt') }), _jsx("dd", { children: when(v.uploadedAt, lang) }), _jsx("dt", { children: t('impDecidedBy') }), _jsx("dd", { children: v.decidedBy ?? '—' }), _jsx("dt", { children: t('impFileHash') }), _jsxs("dd", { className: "mono", children: [v.fileHash?.slice(0, 16), "\u2026"] })] }), v.state === 'VALIDATED' && _jsx("p", { className: "muted", children: t('impReviewHint') }), can('administration.imports.review') && v.state === 'VALIDATED' && (_jsx("button", { type: "button", className: "btn", disabled: step.busy, onClick: () => send('approval'), children: t('impApprove') })), can('administration.imports.review') && (v.state === 'VALIDATED' || v.state === 'INVALID') && (_jsxs("form", { className: "form", onSubmit: (e) => { e.preventDefault(); void send('rejection', { reasonCode: reason }); }, children: [_jsx(Field, { label: t('impRejectReason'), children: (fid) => _jsx("select", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), children: ['incomplete_data', 'wrong_period', 'wrong_facility', 'fix_and_resubmit'].map((r) => _jsx("option", { value: r, children: t(`impr.${r}`) }, r)) }) }), _jsx("button", { type: "submit", className: "btn secondary", disabled: step.busy, children: t('impReject') })] })), step.status] })), tab === 'errors' && (_jsxs(Section, { title: t('impErrorsTab'), children: [v.errorCount > 0 && _jsx("button", { type: "button", className: "btn small", onClick: () => dl.run(() => download(`${B}/batches/${rid}/errors`, `import-${v.batchId}-errors.csv`)), children: t('impDownloadErrors') }), dl.status, (rec.data.problems ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('impNoErrors') }) : (_jsx(Table, { caption: t('impErrorsTab'), head: [t('impLine'), t('impProblems')], rows: (rec.data.problems ?? []).map((r) => [String(r.rowNo + 1), (r.problems ?? []).map((p) => problemText(p, cols, lang)).join('; ')]) })), rec.data.moreProblems && _jsx("p", { className: "muted", children: t('impMoreErrors') })] }))] }))] }));
}
