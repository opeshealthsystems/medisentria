import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
const C = '/logistics/cold-chain';
const REF = '[A-Za-z0-9_.:\\-]{1,255}';
const NOTE = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const tone = (s) => ((s ?? '').startsWith('ALERT_') || s === 'EXCURSION' || s === 'DISCARDED' || s === 'REJECTED' || s === 'DETECTED' || s === 'QUARANTINE_DECLINED' || s === 'UNKNOWN' ? 'danger'
    : s === 'OUT_OF_LIMITS_WITHIN_TOLERANCE' || s === 'NO_APPROVED_POLICY' || s === 'SILENT' || s === 'NO_DATA' || s === 'UNCALIBRATED' || s === 'RETEST_PENDING' || s === 'QUARANTINE_REQUESTED' || s === 'PROPOSED' ? 'warning'
        : s === 'WITHIN_LIMITS' || s === 'RELEASED' || s === 'RECONCILED' || s === 'APPROVED' || s === 'FRESH' || s === 'CALIBRATED' || s === 'QUARANTINED' ? 'success' : 'info');
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`ccs.${s}`), tone: tone(s) }); }
const limits = (min, max) => `${min ?? '—'} … ${max ?? '—'} °C`;
function Text({ label, value, set, pattern, type, required = true, max }) {
    return _jsx(Field, { label: label, children: (id) => _jsx("input", { id: id, type: type, value: value, onChange: (e) => set(e.target.value), required: required, pattern: pattern, maxLength: max, step: type === 'number' ? 'any' : undefined }) });
}
function IngestForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const [f, setF] = useState({ sensorRef: '', lotRef: '', reading: '', observedAt: '' });
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('ccIngestDo'), onSubmit: async () => {
            const body = { readingId: key.forContent(f), sensorRef: f.sensorRef, lotRef: f.lotRef, reading: Number(f.reading), unit: 'CEL', observedAt: new Date(f.observedAt).toISOString() };
            const r = await act.run(() => api('POST', `${C}/readings`, body));
            if (r) {
                key.done();
                setF({ sensorRef: '', lotRef: '', reading: '', observedAt: '' });
                onDone();
            }
        }, children: [_jsx(Text, { label: t('ccSensor'), value: f.sensorRef, set: (v) => setF({ ...f, sensorRef: v }), pattern: REF }), _jsx(Text, { label: t('ccLot'), value: f.lotRef, set: (v) => setF({ ...f, lotRef: v }), pattern: REF }), _jsx(Text, { label: t('ccReading'), value: f.reading, set: (v) => setF({ ...f, reading: v }), type: "number" }), _jsx(Text, { label: t('ccObservedAt'), value: f.observedAt, set: (v) => setF({ ...f, observedAt: v }), type: "datetime-local" }), act.status] }));
}
function SensorForm({ onDone }) {
    const { t } = useSession();
    const act = useAction();
    const calKey = useRequestKey();
    const [f, setF] = useState({ sensorRef: '', locationRef: '' });
    const [c, setC] = useState({ sensorRef: '', calibrationRef: '', validFrom: '', validUntil: '' });
    return (_jsxs(_Fragment, { children: [_jsxs(Form, { busy: act.busy, submitLabel: t('ccSensorDo'), onSubmit: async () => { if (await act.run(() => api('POST', `${C}/sensors`, f))) {
                    setF({ sensorRef: '', locationRef: '' });
                    onDone();
                } }, children: [_jsx(Text, { label: t('ccSensor'), value: f.sensorRef, set: (v) => setF({ ...f, sensorRef: v }), pattern: REF }), _jsx(Text, { label: t('ccLocation'), value: f.locationRef, set: (v) => setF({ ...f, locationRef: v }), pattern: REF })] }), _jsxs(Form, { busy: act.busy, submitLabel: t('ccCalDo'), onSubmit: async () => {
                    const r = await act.run(() => api('POST', `${C}/sensors/${encodeURIComponent(c.sensorRef)}/calibrations`, { calibrationId: calKey.forContent(c), calibrationRef: c.calibrationRef, validFrom: c.validFrom, validUntil: c.validUntil }));
                    if (r) {
                        calKey.done();
                        setC({ sensorRef: '', calibrationRef: '', validFrom: '', validUntil: '' });
                        onDone();
                    }
                }, children: [_jsx(Text, { label: t('ccCalSensor'), value: c.sensorRef, set: (v) => setC({ ...c, sensorRef: v }), pattern: REF }), _jsx(Text, { label: t('ccCalRef'), value: c.calibrationRef, set: (v) => setC({ ...c, calibrationRef: v }), pattern: NOTE }), _jsx(Text, { label: t('ccValidFrom'), value: c.validFrom, set: (v) => setC({ ...c, validFrom: v }), type: "date" }), _jsx(Text, { label: t('ccValidUntil'), value: c.validUntil, set: (v) => setC({ ...c, validUntil: v }), type: "date" })] }), act.status] }));
}
function LotForm({ onDone }) {
    const { t } = useSession();
    const act = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ lotRef: '', productRef: '', locationRef: '' });
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('ccLotDo'), onSubmit: async () => { const r = await act.run(() => api('POST', `${C}/lots`, { lotId: key.forContent(f), ...f })); if (r) {
            key.done();
            setF({ lotRef: '', productRef: '', locationRef: '' });
            onDone();
        } }, children: [_jsx(Text, { label: t('ccLot'), value: f.lotRef, set: (v) => setF({ ...f, lotRef: v }), pattern: REF }), _jsx(Text, { label: t('ccProduct'), value: f.productRef, set: (v) => setF({ ...f, productRef: v }), pattern: REF }), _jsx(Text, { label: t('ccLocation'), value: f.locationRef, set: (v) => setF({ ...f, locationRef: v }), pattern: REF }), act.status] }));
}
function PolicyForm({ onDone }) {
    const { t } = useSession();
    const act = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ productRef: '', versionLabel: '', minC: '', maxC: '', maxMinutesOutside: '0' });
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('ccPolicyDo'), onSubmit: async () => {
            const body = { policyId: key.forContent(f), productRef: f.productRef, versionLabel: f.versionLabel, minC: f.minC === '' ? null : Number(f.minC), maxC: f.maxC === '' ? null : Number(f.maxC), maxMinutesOutside: Number(f.maxMinutesOutside) };
            const r = await act.run(() => api('POST', `${C}/policies`, body));
            if (r) {
                key.done();
                setF({ productRef: '', versionLabel: '', minC: '', maxC: '', maxMinutesOutside: '0' });
                onDone();
            }
        }, children: [_jsx(Text, { label: t('ccProduct'), value: f.productRef, set: (v) => setF({ ...f, productRef: v }), pattern: REF }), _jsx(Text, { label: t('ccVersion'), value: f.versionLabel, set: (v) => setF({ ...f, versionLabel: v }), pattern: CODE }), _jsx(Text, { label: t('ccMin'), value: f.minC, set: (v) => setF({ ...f, minC: v }), type: "number", required: false }), _jsx(Text, { label: t('ccMax'), value: f.maxC, set: (v) => setF({ ...f, maxC: v }), type: "number", required: false }), _jsx(Text, { label: t('ccTolerance'), value: f.maxMinutesOutside, set: (v) => setF({ ...f, maxMinutesOutside: v }), type: "number" }), act.status] }));
}
const UUID_RE = '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}';
function LinkForm({ onDone }) {
    const { t } = useSession();
    const act = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ locationRef: '', facilityRef: '' });
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('ccLinkDo'), onSubmit: async () => {
            const r = await act.run(() => api('POST', `${C}/links`, { linkId: key.forContent(f), locationRef: f.locationRef, facilityRef: f.facilityRef.trim() === '' ? null : f.facilityRef.trim() }));
            if (r) {
                key.done();
                setF({ locationRef: '', facilityRef: '' });
                onDone();
            }
        }, children: [_jsx(Text, { label: t('ccLinkLocation'), value: f.locationRef, set: (v) => setF({ ...f, locationRef: v }), pattern: REF }), _jsx(Field, { label: t('ccLinkFacility'), hint: t('ccLinkFacilityHint'), children: (id) => _jsx("input", { id: id, value: f.facilityRef, onChange: (e) => setF({ ...f, facilityRef: e.target.value }), pattern: UUID_RE, maxLength: 36 }) }), act.status] }));
}
export function ColdChainWorkspace() {
    const { t, lang, can } = useSession();
    const alerts = useLoad(() => api('GET', `${C}/alerts`));
    const excursions = usePagedList(`${C}/excursions`);
    const sensors = usePagedList(`${C}/sensors`);
    const lots = usePagedList(`${C}/lots`);
    const policies = usePagedList(`${C}/policies`);
    const readings = usePagedList(`${C}/readings`);
    const links = usePagedList(`${C}/links`);
    const decide = useAction();
    const [approval, setApproval] = useState('');
    const [linkApproval, setLinkApproval] = useState('');
    const all = () => { alerts.reload(); excursions.reload(); sensors.reload(); lots.reload(); policies.reload(); readings.reload(); links.reload(); };
    const judgeLink = async (id, decision) => { if (await decide.run(() => api('POST', `${C}/links/${id}/decision`, { decision, approvalRef: linkApproval })))
        links.reload(); };
    const judge = async (id, decision) => { if (await decide.run(() => api('POST', `${C}/policies/${id}/decision`, { decision, approvalRef: approval })))
        policies.reload(); };
    return (_jsxs(Page, { areaKey: "logisticsColdChain", kind: "workspace", title: t('nav.logisticsColdChain'), description: t('desc.logisticsColdChain'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('ccNote') }), _jsx(Section, { title: t('ccAlerts'), children: _jsx(Async, { load: alerts, children: (rows) => (rows.length === 0 ? _jsx("p", { className: "muted", children: t('ccNoAlerts') }) : (_jsx(Table, { caption: t('ccAlerts'), head: [t('ccSensor'), t('ccStatus'), t('ccLastReading'), t('ccAlertReadings')], rows: rows.map((a) => [a.sensorRef, _jsx(State, { s: a.assessment }, "s"), when(a.lastObservedAt, lang), String(a.readings)]) }))) }) }), _jsxs(Section, { title: t('ccExcursions'), children: [_jsx(Async, { load: excursions, children: (rows) => (rows.length === 0 ? _jsx("p", { className: "muted", children: t('ccNoExcursions') }) : (_jsx(Table, { paged: true, caption: t('ccExcursions'), head: [t('ccLot'), t('ccProduct'), t('ccSensor'), t('ccDetected'), t('ccStatus'), t('actions')], rows: rows.map((e) => [e.lotRef, e.productRef, e.sensorRef, when(e.detectedAt, lang), _jsx(State, { s: e.state }, "s"), _jsx(Link, { className: "btn small", to: paths.record('logisticsColdChain', e.excursionId), children: t('openRecord') }, e.excursionId)]) }))) }), _jsx(Pager, { list: excursions, count: excursions.data?.length ?? 0 })] }), can('logistics.cold-chain.ingest') && _jsx(Section, { title: t('ccIngest'), children: _jsx(IngestForm, { onDone: all }) }), _jsxs(Section, { title: t('ccReadings'), children: [_jsx(Async, { load: readings, children: (rows) => (_jsx(Table, { paged: true, caption: t('ccReadings'), head: [t('ccSensor'), t('ccLot'), t('ccReading'), t('ccObservedAt'), t('ccAssessment')], rows: rows.map((r) => [r.sensorRef, r.lotRef, `${r.reading} °C`, when(r.observedAt, lang), _jsx(State, { s: r.assessment }, "s")]) })) }), _jsx(Pager, { list: readings, count: readings.data?.length ?? 0 })] }), _jsxs(Section, { title: t('ccPolicies'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('ccPolicyNote') }), _jsx(Async, { load: policies, children: (rows) => (_jsxs(_Fragment, { children: [_jsx(Table, { paged: true, caption: t('ccPolicies'), head: [t('ccProduct'), t('ccVersion'), t('ccLimits'), t('ccTolerance'), t('ccStatus'), t('actions')], rows: rows.map((p) => [p.productRef, p.versionLabel, limits(p.minC, p.maxC), String(p.maxMinutesOutside), _jsx(State, { s: p.state }, "s"), p.state === 'PROPOSED' && can('logistics.cold-chain.decide') ? (_jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => judge(p.policyId, 'APPROVE'), children: t('ccApprove') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => judge(p.policyId, 'REJECT'), children: t('ccReject') })] }, "a")) : p.approvalRef ?? '']) }), can('logistics.cold-chain.decide') && rows.some((p) => p.state === 'PROPOSED') && _jsx(Text, { label: t('ccApprovalRef'), value: approval, set: setApproval, pattern: NOTE, required: false }), decide.status] })) }), _jsx(Pager, { list: policies, count: policies.data?.length ?? 0 }), can('logistics.cold-chain.register') && _jsx(PolicyForm, { onDone: policies.reload })] }), _jsxs(Section, { title: t('ccSensors'), children: [_jsx(Async, { load: sensors, children: (rows) => (_jsx(Table, { paged: true, caption: t('ccSensors'), head: [t('ccSensor'), t('ccLocation'), t('ccCalibration'), t('ccStatus'), t('ccFreshness')], rows: rows.map((s) => [s.sensorRef, s.locationRef, s.calibrationRef ? `${s.calibrationRef} (${s.calibratedUntil})` : '—', _jsx(State, { s: s.calibrationState }, "c"), _jsx(State, { s: s.freshness }, "f")]) })) }), _jsx(Pager, { list: sensors, count: sensors.data?.length ?? 0 }), can('logistics.cold-chain.register') && _jsx(SensorForm, { onDone: all })] }), _jsxs(Section, { title: t('ccLinks'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('ccLinksNote') }), _jsx(Async, { load: links, children: (rows) => (rows.length === 0 ? _jsx("p", { className: "muted", children: t('ccLinkNone') }) : (_jsxs(_Fragment, { children: [_jsx(Table, { paged: true, caption: t('ccLinks'), head: [t('ccLocation'), t('ccLinkFacility'), t('ccStatus'), t('actions')], rows: rows.map((l) => [l.locationRef, l.facilityRef ?? t('ccLinkWithdrawn'), _jsx(State, { s: l.state }, "s"), l.state === 'PROPOSED' && can('logistics.cold-chain.decide') ? (_jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !linkApproval || decide.busy, onClick: () => judgeLink(l.linkId, 'APPROVE'), children: t('ccLinkApprove') }), _jsx("button", { className: "btn small", disabled: !linkApproval || decide.busy, onClick: () => judgeLink(l.linkId, 'REJECT'), children: t('ccLinkReject') })] }, "a")) : l.approvalRef ?? '']) }), can('logistics.cold-chain.decide') && rows.some((l) => l.state === 'PROPOSED') && _jsx(Text, { label: t('ccApprovalRef'), value: linkApproval, set: setLinkApproval, pattern: NOTE, required: false })] }))) }), _jsx(Pager, { list: links, count: links.data?.length ?? 0 }), can('logistics.cold-chain.register') && _jsx(LinkForm, { onDone: links.reload })] }), _jsxs(Section, { title: t('ccLots'), children: [_jsx(Async, { load: lots, children: (rows) => (_jsx(Table, { paged: true, caption: t('ccLots'), head: [t('ccLot'), t('ccProduct'), t('ccLocation'), t('ccOwner')], rows: rows.map((l) => [l.lotRef, l.productRef, l.locationRef, l.sourceOwner]) })) }), _jsx(Pager, { list: lots, count: lots.data?.length ?? 0 }), can('logistics.cold-chain.stock') && _jsx(LotForm, { onDone: lots.reload })] })] }));
}
export function ColdChainRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const eid = encodeURIComponent(id ?? '');
    const ex = useLoad(() => api('GET', `${C}/excursions/${eid}`), [id]);
    const step = useAction();
    const key = useRequestKey();
    const [cur, setCur] = useState(null);
    const [reason, setReason] = useState('');
    const [ref, setRef] = useState('');
    const [decline, setDecline] = useState('');
    const [basis, setBasis] = useState('');
    const [exec, setExec] = useState('');
    const v = cur ?? ex.data;
    const send = async (path, body, after) => { const r = await step.run(() => api('POST', `${C}/excursions/${eid}/${path}`, body)); if (r) {
        setCur(r);
        after?.();
    } };
    const last = v?.quarantines?.[(v.quarantines ?? []).length - 1];
    return (_jsxs(Page, { areaKey: "logisticsColdChain", kind: "record", title: t('recordTitle', { area: t('nav.logisticsColdChain') }), recordLabel: v ? `${v.lotRef} · ${v.sensorRef}` : undefined, children: [_jsx(Async, { load: ex, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.lotRef} · ${v.productRef}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('ccStatus') }), _jsx("dd", { children: _jsx(State, { s: v.state }) }), _jsx("dt", { children: t('ccSensor') }), _jsx("dd", { children: v.sensorRef }), _jsx("dt", { children: t('ccLocation') }), _jsx("dd", { children: v.locationRef }), _jsx("dt", { children: t('ccOwner') }), _jsx("dd", { children: v.sourceOwner }), _jsx("dt", { children: t('ccPolicyUsed') }), _jsxs("dd", { children: [v.policyVersion, " \u00B7 ", limits(v.minC, v.maxC), " \u00B7 ", t('ccTolerance'), " ", v.maxMinutesOutside] }), _jsx("dt", { children: t('ccDetected') }), _jsx("dd", { children: when(v.detectedAt, lang) }), _jsx("dt", { children: t('ccTimeToDisposition') }), _jsx("dd", { children: v.minutesToDisposition === null ? t('ccNotYet') : `${v.minutesToDisposition} min` }), _jsx("dt", { children: t('ccExecution') }), _jsx("dd", { children: v.executionRef ?? '—' })] }), step.status] }), _jsx(Section, { title: t('ccEvidence'), children: _jsx(Table, { caption: t('ccEvidence'), head: [t('ccObservedAt'), t('ccReading'), t('ccCalibration'), t('ccAssessment')], rows: (v.readings ?? []).map((r) => [when(r.observedAt, lang), `${r.reading} °C`, r.calibrationRef ?? '—', _jsx(State, { s: r.assessment }, "s")]) }) }), _jsxs(Section, { title: t('ccQuarantine'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('ccQuarantineNote') }), _jsx(Table, { caption: t('ccQuarantine'), head: [t('ccReason'), t('ccRequestedBy'), t('ccAddressedTo'), t('ccStatus'), t('ccReference')], rows: (v.quarantines ?? []).map((q) => [q.reasonCode, q.requestedBy, q.addressedTo, _jsx(State, { s: q.state }, "s"), q.ref ?? q.reasonOfDecline ?? '']) }), can('logistics.cold-chain.quarantine') && (v.state === 'DETECTED' || v.state === 'QUARANTINE_DECLINED') && (_jsx(Form, { busy: step.busy, submitLabel: t('ccRequestDo'), onSubmit: () => send('quarantine-requests', { requestId: key.forContent({ reason }), reasonCode: reason }, () => { key.done(); setReason(''); }), children: _jsx(Text, { label: t('ccReason'), value: reason, set: setReason, pattern: CODE }) })), can('logistics.cold-chain.stock') && last?.state === 'REQUESTED' && (_jsxs(_Fragment, { children: [_jsx(Text, { label: t('ccLocationHeld'), value: ref, set: setRef, pattern: NOTE, required: false }), _jsx(Text, { label: t('ccDeclineReason'), value: decline, set: setDecline, pattern: CODE, required: false }), _jsxs("div", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => send('quarantine-response', { decision: 'CONFIRM', ref }), children: t('ccConfirm') }), _jsx("button", { className: "btn small", disabled: !decline || step.busy, onClick: () => send('quarantine-response', { decision: 'DECLINE', reasonCode: decline }), children: t('ccDecline') })] })] }))] }), _jsxs(Section, { title: t('ccDisposition'), children: [_jsx(Table, { caption: t('ccDisposition'), head: [t('ccDecision'), t('ccBasis'), t('ccBy'), t('ccAt')], rows: (v.dispositions ?? []).map((d) => [t(`ccd.${d.decision}`), d.basisRef, d.actor, when(d.at, lang)]) }), can('logistics.cold-chain.dispose') && (v.state === 'QUARANTINED' || v.state === 'RETEST_PENDING') && (_jsxs(_Fragment, { children: [_jsx(Text, { label: t('ccBasisRef'), value: basis, set: setBasis, pattern: NOTE, required: false }), _jsx("div", { className: "row-actions", children: ['RELEASE', 'DISCARD', 'RETEST'].map((d) => _jsx("button", { className: "btn small", disabled: !basis || step.busy, onClick: () => send('disposition', { decision: d, basisRef: basis }, () => setBasis('')), children: t(`ccd.${d}`) }, d)) })] })), can('logistics.cold-chain.stock') && (v.state === 'RELEASED' || v.state === 'DISCARDED') && (_jsxs(_Fragment, { children: [_jsx(Text, { label: t('ccExecutionRef'), value: exec, set: setExec, pattern: NOTE, required: false }), _jsx("div", { className: "row-actions", children: _jsx("button", { className: "btn small", disabled: !exec || step.busy, onClick: () => send('reconcile', { executionRef: exec }), children: t('ccReconcile') }) })] }))] })] }))] }));
}
export function ColdChainReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${C}/report`));
    return (_jsx(Page, { areaKey: "logisticsColdChain", kind: "reports", title: t('reportsTitle', { area: t('nav.logisticsColdChain') }), children: _jsx(Async, { load: r, children: (x) => (_jsx(Section, { title: t('ccSummary'), children: _jsx(Table, { caption: t('ccSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                        [t('ccRepExcursions'), String(x.excursions)], [t('ccRepOpenExcursions'), String(x.openExcursions)], [t('ccRepAwaiting'), String(x.awaitingQuarantineRequest)], [t('ccRepOpenQuarantines'), String(x.openQuarantines)],
                        [t('ccRepReleased'), String(x.released)], [t('ccRepDiscarded'), String(x.discarded)], [t('ccRepRetest'), String(x.retestPending)], [t('ccRepReconciled'), String(x.reconciled)],
                        [t('ccRepUnknown'), String(x.unknownSensorAlerts)], [t('ccRepUncalibrated'), String(x.uncalibratedSensorAlerts)], [t('ccRepOpenAlerts'), String(x.sensorsWithOpenAlert)],
                        [t('ccRepSilent'), String(x.sensorsSilent)], [t('ccRepNever'), String(x.sensorsNeverReported)], [t('ccRepNotAssessed'), `${x.notAssessed} / ${x.readings}`],
                        [t('ccRepTime'), x.averageMinutesToDisposition === null ? t('ccNotYet') : `${x.averageMinutesToDisposition} min (${x.dispositioned})`]
                    ] }) })) }) }));
}
