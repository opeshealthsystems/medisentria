import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
const M = '/programmes/maternal-health';
const OUTCOMES = {
    ANC_VISIT: ['ATTENDED'], DELIVERY: ['LIVE_BIRTH', 'STILLBIRTH'], POSTNATAL_MOTHER: ['SEEN', 'MATERNAL_DEATH'], POSTNATAL_NEWBORN: ['SEEN', 'NEONATAL_DEATH'],
};
const BASES = ['ULTRASOUND', 'LMP_REPORTED', 'CLINICAL_ESTIMATE'];
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const UUID_RE = '[0-9a-fA-F-]{36}';
function useCode() {
    const { t } = useSession();
    return (c) => (c ? t(`mns.${c}`) : '—');
}
function PersonForm({ title, gender, onDone }) {
    const { t, can } = useSession();
    const reg = useAction();
    const key = useRequestKey();
    const [p, setP] = useState({ familyName: '', givenName: '', birthDate: '', gender, phone: '' });
    const [reason, setReason] = useState('REVIEWED');
    const [matches, setMatches] = useState(null);
    const [matched, setMatched] = useState(false);
    const reviewer = can('programmes.maternal-health.review');
    // A possible duplicate is never silently created or merged: the candidates are shown and an authorised reviewer decides.
    const submit = async (decision) => {
        setMatched(false);
        const requestId = key.forContent({ p, decision: decision ?? null });
        const person = { ...p, requestId, phone: p.phone || null };
        const r = await reg.run(async () => {
            try {
                return await api('POST', `${M}/people`, { person, decision: decision ?? null });
            }
            catch (e) {
                if (e instanceof ApiError && ['POSSIBLE_DUPLICATE_PERSON', 'AMBIGUOUS_PERSON'].includes(e.reason ?? ''))
                    setMatches(await api('POST', `${M}/people/candidates`, person));
                throw e;
            }
        });
        if (r) {
            key.done();
            setMatches(null);
            setMatched(r.outcome === 'MATCHED');
            onDone(r);
        }
    };
    return (_jsxs(_Fragment, { children: [_jsxs(Form, { busy: reg.busy, submitLabel: title, onSubmit: () => submit(), children: [_jsx(Field, { label: t('mnFamily'), children: (id) => _jsx("input", { id: id, value: p.familyName, onChange: (e) => setP({ ...p, familyName: e.target.value }), required: true, maxLength: 120 }) }), _jsx(Field, { label: t('mnGiven'), children: (id) => _jsx("input", { id: id, value: p.givenName, onChange: (e) => setP({ ...p, givenName: e.target.value }), required: true, maxLength: 120 }) }), _jsx(Field, { label: t('mnBirth'), children: (id) => _jsx("input", { id: id, type: "date", value: p.birthDate, onChange: (e) => setP({ ...p, birthDate: e.target.value }), required: true }) }), _jsx(Field, { label: t('mnGender'), children: (id) => _jsx("select", { id: id, value: p.gender, onChange: (e) => setP({ ...p, gender: e.target.value }), children: ['female', 'male', 'other', 'unknown'].map((g) => _jsx("option", { value: g, children: g }, g)) }) }), _jsx(Field, { label: t('mnPhone'), children: (id) => _jsx("input", { id: id, value: p.phone, onChange: (e) => setP({ ...p, phone: e.target.value }), pattern: "[0-9+ ]{6,20}" }) })] }), reg.status, matched && _jsx("p", { role: "status", children: t('mnMatched') }), matches && (_jsxs("div", { "aria-live": "polite", children: [_jsx("h3", { children: t('mnMatches') }), matches.length === 0 ? _jsx("p", { className: "muted", children: t('mnNoMatches') }) : (_jsx(Table, { caption: t('mnMatches'), head: [t('mnFamily'), t('mnGiven'), t('mnBirth'), t('mnScore'), t('actions')], rows: matches.map((m) => [m.familyName, m.givenName, m.birthDate, m.score.toFixed(2),
                            reviewer ? _jsx("button", { type: "button", className: "btn small", disabled: reg.busy || !reason, onClick: () => submit({ type: 'SAME', targetPersonId: m.personId, reasonCode: reason }), children: t('mnSame') }, m.personId) : '']) })), reviewer ? _jsxs(_Fragment, { children: [_jsx(Field, { label: t('mnReason'), children: (id) => _jsx("input", { id: id, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), _jsx("button", { type: "button", className: "btn small", disabled: reg.busy || !reason, onClick: () => submit({ type: 'DIFFERENT', targetPersonId: null, reasonCode: reason }), children: t('mnDifferent') })] })
                        : _jsx("p", { className: "muted", children: t('mnNeedsReviewer') })] }))] }));
}
export function MaternalWorkspace() {
    const { t, can } = useSession();
    const code = useCode();
    const nav = useNavigate();
    const open = useAction();
    const key = useRequestKey();
    const [registered, setRegistered] = useState(null);
    const [e, setE] = useState({ motherId: '', episodeRef: '', expectedDelivery: '', expectedDeliveryBasis: '', facilityRef: '' });
    const records = usePagedList(`${M}/records`);
    const submit = async () => {
        const episodeId = key.forContent(e);
        const body = { episodeId, motherId: e.motherId, episodeRef: e.episodeRef, expectedDelivery: e.expectedDelivery || null, expectedDeliveryBasis: e.expectedDelivery ? e.expectedDeliveryBasis : null, facilityRef: e.facilityRef || null };
        const v = await open.run(() => api('POST', `${M}/records`, body));
        if (v) {
            key.done();
            nav(paths.record('programmesMaternal', v.episodeId));
        }
    };
    return (_jsxs(Page, { areaKey: "programmesMaternal", kind: "workspace", title: t('nav.programmesMaternal'), description: t('desc.programmesMaternal'), children: [can('programmes.maternal-health.register') && (_jsxs(Section, { title: t('mnRegister'), children: [_jsx(PersonForm, { title: t('mnRegister'), gender: "female", onDone: (r) => { setRegistered(r.personId); setE((x) => ({ ...x, motherId: r.personId })); } }), registered && _jsx("p", { role: "status", children: t('mnRegistered', { id: registered }) })] })), can('programmes.maternal-health.record') && (_jsxs(Section, { title: t('mnOpen'), children: [_jsx("p", { className: "muted", children: t('mnNoDates') }), _jsxs(Form, { busy: open.busy, submitLabel: t('mnOpen'), onSubmit: submit, children: [_jsx(Field, { label: t('mnMother'), children: (id) => _jsx("input", { id: id, value: e.motherId, onChange: (x) => setE({ ...e, motherId: x.target?.value }), required: true, pattern: UUID_RE }) }), _jsx(Field, { label: t('mnEpisodeRef'), children: (id) => _jsx("input", { id: id, value: e.episodeRef, onChange: (x) => setE({ ...e, episodeRef: x.target?.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('mnEdd'), children: (id) => _jsx("input", { id: id, type: "date", value: e.expectedDelivery, onChange: (x) => setE({ ...e, expectedDelivery: x.target?.value }) }) }), _jsx(Field, { label: t('mnEddBasis'), children: (id) => _jsxs("select", { id: id, value: e.expectedDeliveryBasis, onChange: (x) => setE({ ...e, expectedDeliveryBasis: x.target?.value }), required: !!e.expectedDelivery, children: [_jsx("option", { value: "", children: "\u2014" }), BASES.map((b) => _jsx("option", { value: b, children: code(b) }, b))] }) }), _jsx(Field, { label: t('mnFacility'), hint: t('mnFacilityHint'), children: (id) => _jsx("input", { id: id, value: e.facilityRef, onChange: (x) => setE({ ...e, facilityRef: x.target?.value }), pattern: "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}" }) })] }), open.status] })), _jsxs(Section, { title: t('mnList'), children: [_jsx(Async, { load: records, children: (rows) => (_jsx(Table, { paged: true, caption: t('mnList'), head: [t('mnEpisodeRef'), t('mnState'), t('mnExceptions'), t('actions')], rows: rows.map((r) => [r.episodeRef, _jsx(StatusBadge, { text: code(r.state), tone: toneOf(r.state) }, "s"), (r.exceptions ?? []).length === 0 ? t('mnNoExceptions') : (r.exceptions ?? []).map(code).join(', '), _jsx(Link, { className: "btn small", to: paths.record('programmesMaternal', r.episodeId), children: t('openRecord') }, r.episodeId)]) })) }), _jsx(Pager, { list: records, count: records.data?.length ?? 0 })] })] }));
}
export function MaternalRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const code = useCode();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${M}/records/${rid}`), [id]);
    const decide = useAction();
    const review = useAction();
    const link = useAction();
    const add = useAction();
    const refer = useAction();
    const linkKey = useRequestKey();
    const addKey = useRequestKey();
    const referKey = useRequestKey();
    const [current, setCurrent] = useState(null);
    const [reason, setReason] = useState('SOURCE_CHECKED');
    const [l, setL] = useState({ newbornId: '', evidenceRef: '' });
    const [f, setF] = useState({ serviceCode: 'ANC_VISIT', visitRef: '', newbornId: '', outcome: 'ATTENDED', eventTime: '' });
    const [r, setR] = useState({ reasonCode: 'DANGER_SIGN', destinationRef: '' });
    const v = current ?? rec.data;
    const review_ = can('programmes.maternal-health.review');
    const record_ = can('programmes.maternal-health.record');
    const post = async (act, path, body) => {
        const x = await act.run(() => api('POST', `${M}/records/${rid}${path}`, body));
        if (x)
            setCurrent(x);
        return x;
    };
    const submitLink = async () => { if (await post(link, '/newborn-links', { ...l, linkId: linkKey.forContent(l) }))
        linkKey.done(); };
    const submitEvent = async () => {
        const body = { ...f, eventId: addKey.forContent(f), newbornId: f.serviceCode === 'POSTNATAL_NEWBORN' ? f.newbornId : null, eventTime: new Date(f.eventTime).toISOString() };
        if (await post(add, '/events', body))
            addKey.done();
    };
    const submitReferral = async () => { if (await post(refer, '/referrals', { ...r, referralId: referKey.forContent(r) }))
        referKey.done(); };
    const verifiedNewborns = v ? (v.newbornLinks ?? []).filter((x) => x.review === 'VERIFIED') : [];
    return (_jsxs(Page, { areaKey: "programmesMaternal", kind: "record", title: t('recordTitle', { area: t('nav.programmesMaternal') }), recordLabel: v?.episodeRef, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.episodeRef, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('mnState') }), _jsx("dd", { children: _jsx(StatusBadge, { text: code(v.state), tone: toneOf(v.state) }) }), _jsx("dt", { children: t('mnMother') }), _jsx("dd", { children: v.motherName }), _jsx("dt", { children: t('mnEdd') }), _jsx("dd", { children: v.expectedDelivery ? `${v.expectedDelivery} (${code(v.expectedDeliveryBasis)})` : t('mnEddUnknown') }), _jsx("dt", { children: t('mnDefinition') }), _jsx("dd", { children: v.definitionVersion }), _jsx("dt", { children: t('mnProposedBy') }), _jsx("dd", { children: v.proposedBy }), _jsx("dt", { children: t('mnExceptions') }), _jsx("dd", { children: (v.exceptions ?? []).length === 0 ? t('mnNoExceptions') : (v.exceptions ?? []).map(code).join(', ') })] }), review_ && _jsx(Field, { label: t('mnReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), review_ && v.state === 'PROPOSED' && (_jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn", disabled: decide.busy, onClick: () => post(decide, '/decision', { decision: 'APPROVED', reasonCode: reason }), children: t('mnApprove') }), _jsx("button", { className: "btn", disabled: decide.busy, onClick: () => post(decide, '/decision', { decision: 'REJECTED', reasonCode: reason }), children: t('mnRejectEpisode') })] })), review_ && v.state === 'APPROVED' && _jsx(ConfirmButton, { className: "btn", label: t('mnClose'), disabled: decide.busy, onConfirm: () => post(decide, '/decision', { decision: 'CLOSED', reasonCode: reason }) }), decide.status] }), _jsxs(Section, { title: t('mnNewborns'), children: [_jsx("p", { className: "muted", children: t('mnNewbornNote') }), (v.newbornLinks ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('mnNoNewborns') }) : (_jsx(Table, { caption: t('mnNewborns'), head: [t('mnNewborn'), t('mnBirth'), t('mnEvidence'), t('mnReview')], rows: (v.newbornLinks ?? []).map((x) => [x.newbornName, x.newbornBirthDate, x.evidenceRef,
                                    x.review ? _jsx(StatusBadge, { text: code(x.review), tone: x.review === 'VERIFIED' ? 'success' : 'danger' }, "s")
                                        : review_ ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: review.busy, onClick: () => post(review, `/newborn-links/${encodeURIComponent(x.linkId)}/review`, { decision: 'VERIFIED', reasonCode: reason }), children: t('mnVerify') }), _jsx("button", { className: "btn small", disabled: review.busy, onClick: () => post(review, `/newborn-links/${encodeURIComponent(x.linkId)}/review`, { decision: 'REJECTED', reasonCode: reason }), children: t('mnReject') })] }, "a")
                                            : _jsx(StatusBadge, { text: t('mnPending'), tone: toneOf('PENDING') }, "p")]) })), review.status, record_ && v.state === 'APPROVED' && (_jsxs(_Fragment, { children: [_jsx(PersonForm, { title: t('mnRegisterNewborn'), gender: "unknown", onDone: (x) => setL((y) => ({ ...y, newbornId: x.personId })) }), _jsxs(Form, { busy: link.busy, submitLabel: t('mnLink'), onSubmit: submitLink, children: [_jsx(Field, { label: t('mnNewborn'), children: (fid) => _jsx("input", { id: fid, value: l.newbornId, onChange: (e) => setL({ ...l, newbornId: e.target.value }), required: true, pattern: UUID_RE }) }), _jsx(Field, { label: t('mnEvidence'), children: (fid) => _jsx("input", { id: fid, value: l.evidenceRef, onChange: (e) => setL({ ...l, evidenceRef: e.target.value }), required: true, pattern: REF }) })] }), link.status] }))] }), _jsxs(Section, { title: t('mnEvents'), children: [(v.events ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('mnNoEvents') }) : (_jsx(Table, { caption: t('mnEvents'), head: [t('mnService'), t('mnVisit'), t('mnOutcome'), t('mnTime'), t('mnReview')], rows: (v.events ?? []).map((x) => [code(x.serviceCode), x.visitRef, code(x.outcome), when(x.eventTime, lang),
                                    x.verification ? _jsx(StatusBadge, { text: code(x.verification), tone: x.verification === 'VERIFIED' ? 'success' : 'danger' }, "s")
                                        : review_ ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: review.busy, onClick: () => post(review, `/events/${encodeURIComponent(x.eventId)}/verification`, { decision: 'VERIFIED', reasonCode: reason }), children: t('mnVerify') }), _jsx("button", { className: "btn small", disabled: review.busy, onClick: () => post(review, `/events/${encodeURIComponent(x.eventId)}/verification`, { decision: 'REJECTED', reasonCode: reason }), children: t('mnReject') })] }, "a")
                                            : _jsx(StatusBadge, { text: t('mnPending'), tone: toneOf('PENDING') }, "p")]) })), record_ && v.state === 'APPROVED' && (_jsxs(Form, { busy: add.busy, submitLabel: t('mnRecord'), onSubmit: submitEvent, children: [_jsx(Field, { label: t('mnService'), children: (fid) => _jsx("select", { id: fid, value: f.serviceCode, onChange: (e) => setF({ ...f, serviceCode: e.target.value, outcome: OUTCOMES[e.target.value][0] }), children: Object.keys(OUTCOMES).map((k) => _jsx("option", { value: k, children: code(k) }, k)) }) }), f.serviceCode === 'POSTNATAL_NEWBORN' && _jsx(Field, { label: t('mnNewborn'), children: (fid) => _jsxs("select", { id: fid, value: f.newbornId, onChange: (e) => setF({ ...f, newbornId: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), verifiedNewborns.map((x) => _jsx("option", { value: x.newbornId, children: x.newbornName }, x.newbornId))] }) }), _jsx(Field, { label: t('mnVisit'), children: (fid) => _jsx("input", { id: fid, value: f.visitRef, onChange: (e) => setF({ ...f, visitRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('mnOutcome'), children: (fid) => _jsx("select", { id: fid, value: f.outcome, onChange: (e) => setF({ ...f, outcome: e.target.value }), children: OUTCOMES[f.serviceCode].map((x) => _jsx("option", { value: x, children: code(x) }, x)) }) }), _jsx(Field, { label: t('mnTime'), children: (fid) => _jsx("input", { id: fid, type: "datetime-local", value: f.eventTime, onChange: (e) => setF({ ...f, eventTime: e.target.value }), required: true }) })] })), add.status] }), _jsxs(Section, { title: t('mnReferrals'), children: [(v.referrals ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('mnNoReferrals') }) : (_jsx(Table, { caption: t('mnReferrals'), head: [t('mnReason'), t('mnDestination'), t('mnTime')], rows: (v.referrals ?? []).map((x) => [x.reasonCode, x.destinationRef, when(x.occurredAt, lang)]) })), v.state === 'APPROVED' && (_jsxs(Form, { busy: refer.busy, submitLabel: t('mnRefer'), onSubmit: submitReferral, children: [_jsx(Field, { label: t('mnReason'), children: (fid) => _jsx("input", { id: fid, value: r.reasonCode, onChange: (e) => setR({ ...r, reasonCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('mnDestination'), children: (fid) => _jsx("input", { id: fid, value: r.destinationRef, onChange: (e) => setR({ ...r, destinationRef: e.target.value }), required: true, pattern: REF }) })] })), refer.status] })] }))] }));
}
export function MaternalReports() {
    const { t, lang } = useSession();
    const report = useLoad(() => api('GET', `${M}/report`));
    return (_jsxs(Page, { areaKey: "programmesMaternal", kind: "reports", title: t('reportsTitle', { area: t('nav.programmesMaternal') }), children: [_jsx("p", { className: "muted", children: t('mnRepHelp') }), _jsx(ExportCsv, { path: `${M}/report/export`, filename: "maternal-health-report.csv" }), _jsx(Async, { load: report, children: (r) => (_jsx(Section, { title: t('mnRepTitle'), children: _jsx(Table, { caption: t('mnRepTitle'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                            ...(r.indicators ?? []).map((c) => [t(`mni.${c.indicator}`), c.suppressed ? t('mnRepWithheld') : String(c.value)]),
                            [t('mnRepUnverified'), String(r.unverifiedEvents)], [t('mnRepLinks'), String(r.unverifiedNewbornLinks)], [t('mnRepReferrals'), String(r.referrals)],
                            [t('mnRepEddUnknown'), String(r.expectedDeliveryUnknown)],
                            [t('mnRepVersion'), r.definitionVersion ?? t('repNoData')], [t('mnRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]
                        ] }) })) })] }));
}
