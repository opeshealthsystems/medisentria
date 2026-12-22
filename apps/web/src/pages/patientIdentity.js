import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const A = '/identity/patients';
const tone = (s) => (s === 'REVIEW' || s === 'OPEN' || s === 'PROPOSED' ? 'warning' : s === 'LINKED' || s === 'MERGED' || s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : 'info');
function St({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`pis.${s}`), tone: tone(s) }); }
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const name = (r) => (r ? `${r.familyName}, ${r.givenName}` : '—');
function RecTable({ rows, caption }) {
    const { t } = useSession();
    return _jsx(Table, { caption: caption, head: [t('piName'), t('piBirth'), t('piSource'), t('piIdentifier'), t('status'), t('actions')], rows: rows.map((x) => [name(x), x.birthDate, `${x.sourceNamespace} · ${x.sourcePatientRef}`, `${x.identifierIssuer} · ${x.identifierValue}`, _jsx(St, { s: x.status }, "s"), _jsx(Link, { className: "btn small", to: paths.record('identityPatients', x.recordId), children: t('openRecord') }, x.recordId)]) });
}
export function PatientIdentityWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const [filter, setFilter] = useState({ status: '', periodStart: '', periodEnd: '' });
    const [cursors, setCursors] = useState([]);
    const cursor = cursors[cursors.length - 1] ?? '';
    const q = new URLSearchParams(Object.entries({ ...filter, cursor }).filter(([, v]) => v)).toString();
    const list = useLoad(() => api('GET', `${A}/records${q ? `?${q}` : ''}`), [q]);
    const [sf, setSf] = useState({ identifierIssuer: '', identifierValue: '' });
    const [found, setFound] = useState(null);
    const search = useAction();
    const register = useAction();
    const [rf, setRf] = useState({ sourceNamespace: '', sourcePatientRef: '', identifierIssuer: '', identifierValue: '', familyName: '', givenName: '', birthDate: '', gender: 'unknown', phone: '' });
    const doSearch = async () => { const v = await search.run(() => api('POST', `${A}/search`, sf)); if (v)
        setFound(v.items); };
    const doRegister = async () => { const recordId = key.forContent(rf); const v = await register.run(() => api('POST', `${A}/records`, { recordId, ...rf, phone: rf.phone || null })); if (v) {
        key.done();
        nav(paths.record('identityPatients', v.record?.recordId));
    } };
    const set = (k) => (e) => setRf({ ...rf, [k]: e.target.value });
    return (_jsxs(Page, { areaKey: "identityPatients", kind: "workspace", title: t('nav.identityPatients'), description: t('desc.identityPatients'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('piNote') }), _jsxs(Section, { title: t('piSearch'), children: [_jsxs(Form, { busy: search.busy, submitLabel: t('piSearchDo'), onSubmit: doSearch, children: [_jsx(Field, { label: t('piIssuer'), children: (id) => _jsx("input", { id: id, value: sf.identifierIssuer, onChange: (e) => setSf({ ...sf, identifierIssuer: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('piValue'), children: (id) => _jsx("input", { id: id, value: sf.identifierValue, onChange: (e) => setSf({ ...sf, identifierValue: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) })] }), search.status, found && (found.length === 0 ? _jsx("p", { className: "muted", children: t('piNoMatch') }) : _jsx(RecTable, { rows: found, caption: t('piSearchResults') }))] }), can('identity.patients.register') && (_jsxs(Section, { title: t('piRegister'), children: [_jsxs(Form, { busy: register.busy, submitLabel: t('piRegisterDo'), onSubmit: doRegister, children: [_jsx(Field, { label: t('piNamespace'), children: (id) => _jsx("input", { id: id, value: rf.sourceNamespace, onChange: set('sourceNamespace'), required: true, pattern: "[a-z0-9][a-z0-9_.:\\-]{1,79}" }) }), _jsx(Field, { label: t('piSourceRef'), children: (id) => _jsx("input", { id: id, value: rf.sourcePatientRef, onChange: set('sourcePatientRef'), required: true }) }), _jsx(Field, { label: t('piIssuer'), children: (id) => _jsx("input", { id: id, value: rf.identifierIssuer, onChange: set('identifierIssuer'), required: true, pattern: CODE }) }), _jsx(Field, { label: t('piValue'), children: (id) => _jsx("input", { id: id, value: rf.identifierValue, onChange: set('identifierValue'), required: true }) }), _jsx(Field, { label: t('piFamily'), children: (id) => _jsx("input", { id: id, value: rf.familyName, onChange: set('familyName'), required: true, maxLength: 120 }) }), _jsx(Field, { label: t('piGiven'), children: (id) => _jsx("input", { id: id, value: rf.givenName, onChange: set('givenName'), required: true, maxLength: 120 }) }), _jsx(Field, { label: t('piBirth'), children: (id) => _jsx("input", { id: id, type: "date", value: rf.birthDate, onChange: set('birthDate'), required: true }) }), _jsx(Field, { label: t('piGender'), children: (id) => _jsx("select", { id: id, value: rf.gender, onChange: set('gender'), children: ['female', 'male', 'other', 'unknown'].map((g) => _jsx("option", { value: g, children: t(`pig.${g}`) }, g)) }) }), _jsx(Field, { label: t('piPhone'), children: (id) => _jsx("input", { id: id, value: rf.phone, onChange: set('phone'), pattern: "[0-9+ ]{6,20}" }) })] }), register.status] })), _jsxs(Section, { title: t('piRecords'), children: [_jsxs("div", { className: "row-actions", children: [_jsx(Field, { label: t('status'), children: (id) => _jsxs("select", { id: id, value: filter.status, onChange: (e) => { setCursors([]); setFilter({ ...filter, status: e.target.value }); }, children: [_jsx("option", { value: "", children: t('piAll') }), ['REVIEW', 'LINKED', 'UNMATCHED'].map((s) => _jsx("option", { value: s, children: t(`pis.${s}`) }, s))] }) }), _jsx(Field, { label: t('piFrom'), children: (id) => _jsx("input", { id: id, type: "date", value: filter.periodStart, onChange: (e) => { setCursors([]); setFilter({ ...filter, periodStart: e.target.value }); } }) }), _jsx(Field, { label: t('piTo'), children: (id) => _jsx("input", { id: id, type: "date", value: filter.periodEnd, onChange: (e) => { setCursors([]); setFilter({ ...filter, periodEnd: e.target.value }); } }) })] }), _jsx(Async, { load: list, children: (p) => (_jsxs(_Fragment, { children: [_jsx("p", { className: "muted", children: t('piFreshness', { when: when(p.asOf, lang), open: p.openCandidates }) }), (p.items ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('piNone') }) : _jsx(RecTable, { rows: p.items, caption: t('piRecords') }), _jsxs("div", { className: "row-actions", children: [cursors.length > 0 && _jsx("button", { className: "btn small", onClick: () => setCursors(cursors.slice(0, -1)), children: t('piPrev') }), p.nextCursor && _jsx("button", { className: "btn small", onClick: () => setCursors([...cursors, p.nextCursor]), children: t('piNext') })] })] })) })] })] }));
}
export function PatientIdentityRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const d = useLoad(() => api('GET', `${A}/records/${encodeURIComponent(id ?? '')}`), [id]);
    const key = useRequestKey();
    const act = useAction();
    const [reason, setReason] = useState('');
    const [evidence, setEvidence] = useState('');
    const [psn, setPsn] = useState('');
    const run = async (f) => { const v = await act.run(f); if (v) {
        key.done();
        d.reload();
    } };
    const merge = (k, rec, otherVersion) => run(() => api('POST', `${A}/merges`, { changeId: key.forContent({ k: k.candidateId, reason, evidence }), candidateId: k.candidateId, survivorRecordId: rec.recordId, targetVersion: rec.linkVersion, otherVersion, reasonCode: reason, evidenceRef: evidence }));
    const unmerge = (rec) => run(() => api('POST', `${A}/records/${rec.recordId}/unmerge`, { changeId: key.forContent({ u: rec.recordId, reason, evidence }), linkVersion: rec.linkVersion, reasonCode: reason, evidenceRef: evidence }));
    const dismiss = (k) => run(() => api('POST', `${A}/candidates/${k.candidateId}/dismiss`, { reasonCode: reason }));
    const decide = (c, decision) => run(() => api('POST', `${A}/changes/${c.changeId}/decision`, { decision, reasonCode: reason }));
    const national = (rec) => run(() => api('POST', `${A}/records/${rec.recordId}/national-link`, { nationalPseudonym: psn }));
    return (_jsx(Page, { areaKey: "identityPatients", kind: "record", title: t('recordTitle', { area: t('nav.identityPatients') }), recordLabel: d.data ? name(d.data.record) : undefined, children: _jsx(Async, { load: d, children: (x) => {
                const r = x.record;
                if (!r)
                    return _jsx("p", { className: "muted", role: "status", children: t('none') });
                return (_jsxs(_Fragment, { children: [_jsx(Section, { title: name(r), children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(St, { s: r.status }) }), _jsx("dt", { children: t('piBirth') }), _jsx("dd", { children: r.birthDate }), _jsx("dt", { children: t('piGender') }), _jsx("dd", { children: t(`pig.${r.gender}`) }), _jsx("dt", { children: t('piSource') }), _jsxs("dd", { children: [r.sourceNamespace, " \u00B7 ", r.sourcePatientRef] }), _jsx("dt", { children: t('piIdentifier') }), _jsxs("dd", { children: [r.identifierIssuer, " \u00B7 ", r.identifierValue] }), _jsx("dt", { children: t('piVersion') }), _jsx("dd", { children: r.linkVersion }), _jsx("dt", { children: t('piNational') }), _jsx("dd", { children: r.nationalLinked ? t('piYes') : t('piNo') }), _jsx("dt", { children: t('piRegistered') }), _jsx("dd", { children: when(r.createdAt, lang) }), _jsx("dt", { children: t('piAsOf') }), _jsx("dd", { children: when(x.asOf, lang) })] }) }), (can('identity.patients.review') || can('identity.patients.decide')) && (_jsxs(Section, { title: t('piDecisionInputs'), children: [_jsx(Field, { label: t('piReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), _jsx(Field, { label: t('piEvidence'), children: (fid) => _jsx("input", { id: fid, value: evidence, onChange: (e) => setEvidence(e.target.value) }) })] })), _jsx(Section, { title: t('piMembers'), children: _jsx(Table, { caption: t('piMembers'), head: [t('piName'), t('piSource'), t('piIdentifier'), t('actions')], rows: (x.linkMembers ?? []).map((m) => [name(m), `${m.sourceNamespace} · ${m.sourcePatientRef}`, `${m.identifierIssuer} · ${m.identifierValue}`,
                                    (x.linkMembers ?? []).length > 1 && can('identity.patients.review') ? _jsx("button", { className: "btn small", disabled: !reason || !evidence || act.busy, onClick: () => unmerge(m), children: t('piUnmerge') }, "u") : '']) }) }), _jsx(Section, { title: t('piCandidates'), children: (x.candidates ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('piNoCandidates') }) : (_jsx(Table, { caption: t('piCandidates'), head: [t('piOther'), t('piScore'), t('piClass'), t('piEvidenceCol'), t('status'), t('actions')], rows: (x.candidates ?? []).map((k) => {
                                    const other = k.recordA === r.recordId ? k.recordB : k.recordA;
                                    return [
                                        _jsx(Link, { to: paths.record('identityPatients', other), children: t('openRecord') }, "o"),
                                        k.score.toFixed(3), t(`pic.${k.classification}`), k.matchEvidence,
                                        _jsx(St, { s: k.state }, "s"),
                                        k.state === 'OPEN' && can('identity.patients.review') ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !reason || !evidence || act.busy, onClick: async () => { const o = await api('GET', `${A}/records/${other}`); await merge(k, r, o.record.linkVersion); }, children: t('piMerge') }), _jsx("button", { className: "btn small", disabled: !reason || act.busy, onClick: () => dismiss(k), children: t('piDismiss') })] }, "a") : ''
                                    ];
                                }) })) }), _jsx(Section, { title: t('piChanges'), children: (x.changes ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('piNone') }) : (_jsx(Table, { caption: t('piChanges'), head: [t('piKind'), t('piReason'), t('piEvidence'), t('piProposedBy'), t('status'), t('actions')], rows: (x.changes ?? []).map((c) => [t(`pik.${c.kind}`), c.reasonCode, c.evidenceRef, c.proposedBy, _jsx(St, { s: c.state }, "s"), c.state === 'PROPOSED' && can('identity.patients.decide') ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !reason || act.busy, onClick: () => decide(c, 'APPROVED'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !reason || act.busy, onClick: () => decide(c, 'REJECTED'), children: t('reject') })] }, "a") : '']) })) }), _jsx(Section, { title: t('piCorrections'), children: (x.corrections ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('piNone') }) : (_jsx(Table, { caption: t('piCorrections'), head: [t('piRegistered'), t('status')], rows: (x.corrections ?? []).map((c) => [when(c.createdAt, lang), t('piNotSent')]) })) }), can('identity.patients.decide') && !r.nationalLinked && (_jsxs(Section, { title: t('piNationalLink'), children: [_jsx("p", { className: "muted", children: t('piNationalNote') }), _jsx(Field, { label: t('piPseudonym'), children: (fid) => _jsx("input", { id: fid, value: psn, onChange: (e) => setPsn(e.target.value), pattern: "psn:[A-Za-z0-9_.\\-]{8,116}" }) }), _jsx("button", { className: "btn small", disabled: !psn || act.busy, onClick: () => national(r), children: t('piNationalDo') })] })), act.status] }));
            } }) }));
}
export function PatientIdentityReports() {
    const { t, lang, can } = useSession();
    const r = useLoad(() => api('GET', `${A}/report`));
    const permits = useLoad(() => api('GET', `${A}/permits`));
    const key = useRequestKey();
    const act = useAction();
    const [pf, setPf] = useState({ sourceNamespace: '', permitRef: '' });
    const doPermit = async () => { const permitId = key.forContent(pf); const v = await act.run(() => api('POST', `${A}/permits`, { permitId, ...pf })); if (v) {
        key.done();
        permits.reload();
        r.reload();
    } };
    const pct = (v) => (v === null ? '—' : `${v} %`);
    return (_jsxs(Page, { areaKey: "identityPatients", kind: "reports", title: t('reportsTitle', { area: t('nav.identityPatients') }), children: [_jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('piReportTitle'), children: [_jsx("p", { className: "muted", children: t('piFreshness', { when: when(x.asOf, lang), open: x.openCandidates }) }), _jsx(Table, { caption: t('piReportTitle'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('piRepRecords'), String(x.sourceRecords)], [t('piRepLinks'), String(x.links)], [t('piRepLinked'), String(x.linkedRecords)], [t('piRepUnmatched'), String(x.unmatchedSources)],
                                        [t('piRepOpen'), String(x.openCandidates)], [t('pic.AUTO_MATCH'), String(x.openAutoMatch)], [t('pic.PROBABLE_REVIEW'), String(x.openProbable)], [t('pic.IDENTIFIER_ONLY'), String(x.openIdentifierOnly)],
                                        [t('piRepDismissed'), String(x.dismissedCandidates)], [t('piRepMerges'), String(x.mergesApproved)], [t('piRepUnmerges'), String(x.unmergesApproved)], [t('piRepRejected'), String(x.changesRejected)],
                                        [t('piRepPending'), String(x.pendingChanges)], [t('piRepCorrections'), String(x.correctionsRecorded)], [t('piRepNational'), String(x.nationalLinks)], [t('piRepRate'), pct(x.duplicateCandidatePercent)]] })] }), _jsx(Section, { title: t('piBySource'), children: (x.byNamespace ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('piNone') }) : _jsx(Table, { caption: t('piBySource'), head: [t('piNamespace'), t('piRepRecords'), t('piRepUnmatched'), t('piPermitted')], rows: (x.byNamespace ?? []).map((n) => [n.sourceNamespace, String(n.records), String(n.unmatched), n.nationalPermit ? t('piYes') : t('piNo')]) }) })] })) }), _jsxs(Section, { title: t('piPermits'), children: [_jsx(Async, { load: permits, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('piNone') }) : _jsx(Table, { caption: t('piPermits'), head: [t('piNamespace'), t('piPermitRef'), t('piRegistered')], rows: rows.map((p) => [p.sourceNamespace, p.permitRef, when(p.createdAt, lang)]) }) }), can('identity.patients.permit') && (_jsxs(Form, { busy: act.busy, submitLabel: t('piPermitDo'), onSubmit: doPermit, children: [_jsx(Field, { label: t('piNamespace'), children: (id) => _jsx("input", { id: id, value: pf.sourceNamespace, onChange: (e) => setPf({ ...pf, sourceNamespace: e.target.value }), required: true, pattern: "[a-z0-9][a-z0-9_.:\\-]{1,79}" }) }), _jsx(Field, { label: t('piPermitRef'), children: (id) => _jsx("input", { id: id, value: pf.permitRef, onChange: (e) => setPf({ ...pf, permitRef: e.target.value }), required: true }) })] })), act.status] })] }));
}
