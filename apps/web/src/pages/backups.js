import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, FilterBar, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { oneOf, isoDate, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
import { reasonText } from '../codes';
const B = '/operations/backups';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const STATUSES = ['SCHEDULED', 'VALIDATED', 'QUARANTINED', 'RESTORED', 'PASSED', 'FAILED'];
const REGIONS = ['cm-yaounde-1', 'cm-douala-1'];
const tone = (s) => (s === 'PASSED' ? 'success' : s === 'QUARANTINED' || s === 'FAILED' ? 'warning' : 'info');
function Stage({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`brs.${s}`), tone: tone(s) }); }
const iso = (local) => (local ? new Date(local).toISOString() : null);
const mins = (m, none) => (m === null ? none : `${m} min`);
function ScheduleForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const [f, setF] = useState({ backupRef: '', serviceRef: '', storageRegion: REGIONS[0], encryptionKeyRef: '', watermark: '', expectedChecksum: '', inventoryCount: '' });
    const go = async () => {
        const body = { ...f, watermark: iso(f.watermark), inventoryCount: Number(f.inventoryCount) };
        const v = await act.run(() => api('POST', `${B}/records`, { backupId: key.forContent(body), ...body }));
        if (v) {
            key.done();
            onDone(v.backupId);
        }
    };
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('brScheduleDo'), onSubmit: go, children: [_jsx(Field, { label: t('brBackupRef'), children: (id) => _jsx("input", { id: id, value: f.backupRef, onChange: (e) => setF({ ...f, backupRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('brService'), children: (id) => _jsx("input", { id: id, value: f.serviceRef, onChange: (e) => setF({ ...f, serviceRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('brStorage'), children: (id) => _jsx("select", { id: id, value: f.storageRegion, onChange: (e) => setF({ ...f, storageRegion: e.target.value }), children: REGIONS.map((r) => _jsx("option", { value: r, children: r }, r)) }) }), _jsx(Field, { label: t('brKey'), children: (id) => _jsx("input", { id: id, value: f.encryptionKeyRef, onChange: (e) => setF({ ...f, encryptionKeyRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('brWatermark'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.watermark, onChange: (e) => setF({ ...f, watermark: e.target.value }), required: true }) }), _jsx(Field, { label: t('brChecksum'), children: (id) => _jsx("input", { id: id, value: f.expectedChecksum, onChange: (e) => setF({ ...f, expectedChecksum: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('brInventory'), children: (id) => _jsx("input", { id: id, type: "number", min: 0, value: f.inventoryCount, onChange: (e) => setF({ ...f, inventoryCount: e.target.value }), required: true }) }), act.status] }));
}
const FILTERS = { status: oneOf(STATUSES), from: isoDate, to: isoDate };
export function BackupsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    // Status and period live in the address bar (validated); the free-text search never does.
    const [{ status, from, to }, setFilters] = useUrlFilters(FILTERS);
    const setStatus = (v) => setFilters({ status: v });
    const setFrom = (v) => setFilters({ from: v });
    const setTo = (v) => setFilters({ to: v });
    const [search, setSearch] = useState('');
    const qs = new URLSearchParams({ ...(status ? { status } : {}), ...(search ? { search } : {}), ...(from ? { periodStart: new Date(from).toISOString() } : {}), ...(to ? { periodEnd: new Date(to).toISOString() } : {}) }).toString();
    const list = usePagedList(`${B}/records${qs ? `?${qs}` : ''}`);
    return (_jsxs(Page, { areaKey: "operationsBackups", kind: "workspace", title: t('nav.operationsBackups'), description: t('desc.operationsBackups'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('brNote') }), can('operations.backups.schedule') && _jsx(Section, { title: t('brScheduleTitle'), children: _jsx(ScheduleForm, { onDone: (id) => nav(paths.record('operationsBackups', id)) }) }), _jsxs(Section, { title: t('brList'), children: [_jsxs(FilterBar, { children: [_jsx(Field, { label: t('brStatus'), children: (id) => _jsxs("select", { id: id, value: status, onChange: (e) => setStatus(e.target.value), children: [_jsx("option", { value: "", children: t('brAll') }), STATUSES.map((s) => _jsx("option", { value: s, children: t(`brs.${s}`) }, s))] }) }), _jsx(Field, { label: t('brSearch'), children: (id) => _jsx("input", { id: id, type: "search", value: search, onChange: (e) => setSearch(e.target.value), maxLength: 200 }) }), _jsx(Field, { label: t('brPeriodStart'), children: (id) => _jsx("input", { id: id, type: "date", value: from, onChange: (e) => setFrom(e.target.value) }) }), _jsx(Field, { label: t('brPeriodEnd'), children: (id) => _jsx("input", { id: id, type: "date", value: to, onChange: (e) => setTo(e.target.value) }) })] }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('brNone') }) : (_jsx(Table, { paged: true, caption: t('brList'), head: [t('brBackupRef'), t('brService'), t('brStatus'), t('brStorage'), t('actions')], rows: rows.map((x) => [x.backupRef, x.serviceRef, _jsx(Stage, { s: x.status }, "s"), x.storageRegion, _jsx(Link, { className: "btn small", to: paths.record('operationsBackups', x.backupId), children: t('openRecord') }, x.backupId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function BackupsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${B}/records/${rid}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [val, setVal] = useState({ observedChecksum: '', observedCount: '', evidenceRef: '' });
    const [res, setRes] = useState({ targetRef: '', startedAt: '', completedAt: '', evidenceRef: '' });
    const [ex, setEx] = useState({ sourceEvents: '', replayedEvents: '', ledgerConsistent: false, evidenceRef: '' });
    const v = cur ?? rec.data;
    const send = async (path, body) => { const r = await step.run(() => api('POST', `${B}/records/${rid}/${path}`, body)); if (r)
        setCur(r); };
    return (_jsxs(Page, { areaKey: "operationsBackups", kind: "record", title: t('recordTitle', { area: t('nav.operationsBackups') }), recordLabel: v ? v.backupRef : undefined, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.backupRef, children: [v.status === 'QUARANTINED' && _jsxs(Notice, { kind: "warning", role: "status", children: [t('brQuarantined'), " ", reasonText(v.reasonCode, lang)] }), v.status === 'FAILED' && _jsx(Notice, { kind: "warning", role: "status", children: reasonText(v.reasonCode, lang) }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('brStatus') }), _jsx("dd", { children: _jsx(Stage, { s: v.status }) }), _jsx("dt", { children: t('brService') }), _jsx("dd", { children: v.serviceRef }), _jsx("dt", { children: t('brStorage') }), _jsx("dd", { children: v.storageRegion }), _jsx("dt", { children: t('brKey') }), _jsx("dd", { children: v.encryptionKeyRef }), _jsx("dt", { children: t('brWatermark') }), _jsx("dd", { children: when(v.watermark, lang) }), _jsx("dt", { children: t('brChecksum') }), _jsx("dd", { children: v.expectedChecksum }), _jsx("dt", { children: t('brInventory') }), _jsx("dd", { children: v.inventoryCount }), _jsx("dt", { children: t('brScheduledBy') }), _jsx("dd", { children: v.scheduledBy }), _jsx("dt", { children: t('brRpo') }), _jsx("dd", { children: mins(v.rpoMinutes, t('brNotYet')) }), _jsx("dt", { children: t('brTarget') }), _jsx("dd", { children: v.restoreTarget ?? '—' }), _jsx("dt", { children: t('brRto') }), _jsx("dd", { children: mins(v.rtoMinutes, t('brNotYet')) })] }), step.status] }), can('operations.backups.validate') && v.status === 'SCHEDULED' && (_jsx(Section, { title: t('brValidateTitle'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('brValidateDo'), onSubmit: () => send('validate', { ...val, observedCount: Number(val.observedCount) }), children: [_jsx(Field, { label: t('brObservedChecksum'), children: (fid) => _jsx("input", { id: fid, value: val.observedChecksum, onChange: (e) => setVal({ ...val, observedChecksum: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('brObservedCount'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 0, value: val.observedCount, onChange: (e) => setVal({ ...val, observedCount: e.target.value }), required: true }) }), _jsx(Field, { label: t('brEvidence'), children: (fid) => _jsx("input", { id: fid, value: val.evidenceRef, onChange: (e) => setVal({ ...val, evidenceRef: e.target.value }), required: true, pattern: REF }) })] }) })), can('operations.backups.restore') && v.status === 'VALIDATED' && (_jsx(Section, { title: t('brRestoreTitle'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('brRestoreDo'), onSubmit: () => send('restore', { targetRef: res.targetRef, startedAt: iso(res.startedAt), completedAt: iso(res.completedAt), evidenceRef: res.evidenceRef }), children: [_jsx(Field, { label: t('brTarget'), hint: t('brTargetHint'), children: (fid) => _jsx("input", { id: fid, value: res.targetRef, onChange: (e) => setRes({ ...res, targetRef: e.target.value }), required: true, pattern: "isolated:[A-Za-z0-9_.:/#\\-]{1,190}" }) }), _jsx(Field, { label: t('brStarted'), children: (fid) => _jsx("input", { id: fid, type: "datetime-local", value: res.startedAt, onChange: (e) => setRes({ ...res, startedAt: e.target.value }), required: true }) }), _jsx(Field, { label: t('brCompleted'), children: (fid) => _jsx("input", { id: fid, type: "datetime-local", value: res.completedAt, onChange: (e) => setRes({ ...res, completedAt: e.target.value }), required: true }) }), _jsx(Field, { label: t('brEvidence'), children: (fid) => _jsx("input", { id: fid, value: res.evidenceRef, onChange: (e) => setRes({ ...res, evidenceRef: e.target.value }), required: true, pattern: REF }) })] }) })), can('operations.backups.exercise') && v.status === 'RESTORED' && (_jsx(Section, { title: t('brExerciseTitle'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('brExerciseDo'), onSubmit: () => send('exercise', { sourceEvents: Number(ex.sourceEvents), replayedEvents: Number(ex.replayedEvents), ledgerConsistent: ex.ledgerConsistent, evidenceRef: ex.evidenceRef }), children: [_jsx(Field, { label: t('brSourceEvents'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 0, value: ex.sourceEvents, onChange: (e) => setEx({ ...ex, sourceEvents: e.target.value }), required: true }) }), _jsx(Field, { label: t('brReplayedEvents'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 0, value: ex.replayedEvents, onChange: (e) => setEx({ ...ex, replayedEvents: e.target.value }), required: true }) }), _jsx(Field, { label: t('brLedger'), children: (fid) => _jsx("input", { id: fid, type: "checkbox", checked: ex.ledgerConsistent, onChange: (e) => setEx({ ...ex, ledgerConsistent: e.target.checked }) }) }), _jsx(Field, { label: t('brEvidence'), children: (fid) => _jsx("input", { id: fid, value: ex.evidenceRef, onChange: (e) => setEx({ ...ex, evidenceRef: e.target.value }), required: true, pattern: REF }) })] }) })), _jsx(Section, { title: t('brTimeline'), children: (v.timeline ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('brTimeline'), head: [t('brStatus'), t('brBy'), t('brWhen'), t('brEvidence'), t('brReason')], rows: (v.timeline ?? []).map((e, i) => [_jsx(Stage, { s: e.state }, `s${i}`), e.actor, when(e.at, lang), [e.evidenceRef, e.detailRef].filter(Boolean).join(' · '), e.reasonCode ? reasonText(e.reasonCode, lang) : '—']) })) })] }))] }));
}
export function BackupsReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${B}/report`));
    const none = t('brNotYet');
    return (_jsx(Page, { areaKey: "operationsBackups", kind: "reports", title: t('reportsTitle', { area: t('nav.operationsBackups') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(Section, { title: t('brSummary'), children: [_jsxs("p", { className: "muted", children: [t('brWatermarkRep'), ": ", x.sourceWatermark ? when(x.sourceWatermark, lang) : '—'] }), _jsx(Table, { caption: t('brSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('brRepAll'), String(x.backups)], [t('brRepExceptions'), String(x.unresolvedExceptions)],
                            [t('brs.SCHEDULED'), String(x.scheduled)], [t('brs.VALIDATED'), String(x.validated)], [t('brs.QUARANTINED'), String(x.quarantined)], [t('brs.RESTORED'), String(x.restored)],
                            [t('brs.PASSED'), String(x.passed)], [t('brs.FAILED'), String(x.failed)],
                            [t('brRepRate'), x.restoreSuccessRate === null ? none : `${x.restoreSuccessRate} %`], [t('brRepRpo'), mins(x.meanRpoMinutes, none)], [t('brRepRto'), mins(x.meanRtoMinutes, none)], [t('brRepRtoMax'), mins(x.maxRtoMinutes, none)]] })] })) }) }));
}
