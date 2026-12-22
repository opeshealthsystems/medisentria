import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Async, Pager, Field, Form, Notice, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
const I = '/programmes/immunisation';
const tone = (s) => (['APPROVED', 'GIVEN'].includes(s) ? 'success' : ['REJECTED', 'OVERDUE'].includes(s) ? 'danger' : ['PROPOSED', 'DUE', 'UNKNOWN_HISTORY'].includes(s) ? 'info' : toneOf(s));
const Badge = ({ state }) => { const { lang } = useSession(); return _jsx(StatusBadge, { text: label(STATE_LABELS, state, lang), tone: tone(state) }); };
export function ImmunisationWorkspace() {
    const { t, can } = useSession();
    const reg = useAction();
    const check = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ familyName: '', givenName: '', birthDate: '', gender: 'female', phone: '' });
    const [reason, setReason] = useState('REVIEWED');
    const [matches, setMatches] = useState(null);
    const [result, setResult] = useState(null);
    const people = usePagedList(`${I}/people`);
    const schedules = usePagedList(`${I}/schedules`);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const body = (decision) => ({ ...f, phone: f.phone || null, requestId: key.forContent({ f, decision }), decision: decision ?? null });
    const lookup = async () => { const r = await check.run(() => api('POST', `${I}/person-matches`, body())); if (r)
        setMatches(r); };
    const submit = async (decision) => {
        setResult(null);
        const r = await reg.run(async () => {
            try {
                return await api('POST', `${I}/people`, body(decision));
            }
            catch (e) {
                if (e instanceof ApiError && ['POSSIBLE_DUPLICATE_PERSON', 'AMBIGUOUS_PERSON'].includes(e.reason ?? ''))
                    setMatches(await api('POST', `${I}/person-matches`, body()));
                throw e;
            }
        });
        if (r) {
            key.done();
            setResult(r);
            setMatches(null);
            people.reload();
        }
    };
    return (_jsxs(Page, { areaKey: "programmesImmunisation", kind: "workspace", title: t('nav.programmesImmunisation'), description: t('desc.programmesImmunisation'), children: [can('programmes.immunisation.register') && (_jsxs(Section, { title: t('imRegister'), children: [_jsxs(Form, { busy: reg.busy, submitLabel: t('imRegisterDo'), onSubmit: () => submit(), children: [_jsx(Field, { label: t('imFamily'), children: (id) => _jsx("input", { id: id, value: f.familyName, onChange: set('familyName'), required: true, maxLength: 120 }) }), _jsx(Field, { label: t('imGiven'), children: (id) => _jsx("input", { id: id, value: f.givenName, onChange: set('givenName'), required: true, maxLength: 120 }) }), _jsx(Field, { label: t('imBirth'), children: (id) => _jsx("input", { id: id, type: "date", value: f.birthDate, onChange: set('birthDate'), required: true }) }), _jsx(Field, { label: t('imGender'), children: (id) => _jsx("select", { id: id, value: f.gender, onChange: set('gender'), children: ['female', 'male', 'other', 'unknown'].map((g) => _jsx("option", { value: g, children: g }, g)) }) }), _jsx(Field, { label: t('imPhone'), children: (id) => _jsx("input", { id: id, value: f.phone, onChange: set('phone'), pattern: "[0-9+ ]{6,20}" }) })] }), _jsx("p", { children: _jsx("button", { className: "btn small", type: "button", disabled: check.busy || !f.familyName || !f.givenName || !f.birthDate, onClick: lookup, children: t('imCheck') }) }), reg.status, check.status, result && _jsxs(Notice, { kind: "success", children: [result.outcome === 'MATCHED' ? t('imMatched') : t('imCreated'), " ", _jsx(Link, { to: paths.record('programmesImmunisation', result.personId), children: t('openRecord') })] }), matches && (_jsxs("div", { "aria-live": "polite", children: [_jsx("h3", { children: t('imMatches') }), matches.length === 0 ? _jsx("p", { className: "muted", children: t('imNoMatches') }) : (_jsx(Table, { caption: t('imMatches'), head: [t('imFamily'), t('imGiven'), t('imBirth'), t('imScore'), t('actions')], rows: matches.map((m) => [m.familyName, m.givenName, m.birthDate, `${m.score.toFixed(2)} · ${m.classification === 'AUTO_MATCH' ? '≥ 0.88' : '≥ 0.68'}`,
                                    can('programmes.immunisation.review') ? _jsx("button", { className: "btn small", disabled: reg.busy, onClick: () => submit({ type: 'SAME', targetPersonId: m.personId, reasonCode: reason }), children: t('imSame') }, m.personId) : '']) })), can('programmes.immunisation.review') && _jsxs(_Fragment, { children: [_jsx(Field, { label: t('imReason'), children: (id) => _jsx("input", { id: id, value: reason, onChange: (e) => setReason(e.target.value), pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx("button", { className: "btn small", disabled: reg.busy || !reason, onClick: () => submit({ type: 'DIFFERENT', targetPersonId: null, reasonCode: reason }), children: t('imDifferent') })] })] }))] })), _jsxs(Section, { title: t('imList'), children: [_jsx(Async, { load: people, children: (rows) => (_jsx(Table, { paged: true, caption: t('imList'), head: [t('imFamily'), t('imGiven'), t('imBirth'), t('actions')], rows: rows.map((p) => [p.familyName, p.givenName, p.birthDate, _jsx(Link, { className: "btn small", to: paths.record('programmesImmunisation', p.personId), children: t('openRecord') }, p.personId)]) })) }), _jsx(Pager, { list: people, count: people.data?.length ?? 0 })] }), _jsx(ScheduleSection, { schedules: schedules })] }));
}
function ScheduleSection({ schedules }) {
    const { t, can } = useSession();
    const propose = useAction();
    const decide = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ name: '', versionLabel: '', lines: '' });
    const [approval, setApproval] = useState('');
    const submit = async () => {
        const doses = parseLines(f.lines).map(([vaccineCode, n, minAge, minInt, due, grace]) => ({ vaccineCode, doseNumber: Number(n), minAgeDays: Number(minAge), minIntervalDays: minInt ? Number(minInt) : null, dueDays: Number(due), overdueGraceDays: Number(grace) }));
        const scheduleId = key.forContent(f);
        const v = await propose.run(() => api('POST', `${I}/schedules`, { scheduleId, name: f.name, versionLabel: f.versionLabel, doses }));
        if (v) {
            key.done();
            schedules.reload();
        }
    };
    const act = async (id, decision) => { const r = await decide.run(() => api('POST', `${I}/schedules/${id}/decision`, { decision, approvalRef: approval })); if (r)
        schedules.reload(); };
    return (_jsxs(Section, { title: t('imSchedule'), children: [_jsx("p", { className: "muted", children: t('imScheduleHelp') }), schedules.data && !schedules.hasMore && !(schedules.data ?? []).some((s) => s.state === 'APPROVED') && _jsx(Notice, { kind: "info", role: "status", children: t('imNoSchedule') }), can('programmes.immunisation.schedules.propose') && (_jsxs(Form, { busy: propose.busy, submitLabel: t('imPropose'), onSubmit: submit, children: [_jsx(Field, { label: t('imScheduleName'), children: (id) => _jsx("input", { id: id, value: f.name, onChange: (e) => setF({ ...f, name: e.target.value }), required: true, maxLength: 200 }) }), _jsx(Field, { label: t('imScheduleVersion'), children: (id) => _jsx("input", { id: id, value: f.versionLabel, onChange: (e) => setF({ ...f, versionLabel: e.target.value }), required: true, maxLength: 80 }) }), _jsx(Field, { label: t('imScheduleLines'), children: (id) => _jsx("textarea", { id: id, rows: 4, value: f.lines, onChange: (e) => setF({ ...f, lines: e.target.value }), required: true }) })] })), propose.status, can('programmes.immunisation.schedules.decide') && _jsx(Field, { label: t('grantApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: schedules, children: (rows) => (_jsx(Table, { paged: true, caption: t('imSchedule'), head: [t('imScheduleName'), t('imScheduleVersion'), t('imScheduleLines'), t('status'), t('actions')], rows: rows.map((s) => [s.name, s.versionLabel, String((s.doses ?? []).length), _jsx(Badge, { state: s.state }, "b"), s.state === 'PROPOSED' && can('programmes.immunisation.schedules.decide')
                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(s.scheduleId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(s.scheduleId, 'REJECT'), children: t('reject') })] }, "a") : '']) })) }), _jsx(Pager, { list: schedules, count: schedules.data?.length ?? 0 }), decide.status] }));
}
export function ImmunisationRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rec = useLoad(() => api('GET', `${I}/people/${encodeURIComponent(id ?? '')}`), [id]);
    const add = useAction();
    const voidAct = useAction();
    const unk = useAction();
    const addKey = useRequestKey();
    const unkKey = useRequestKey();
    const [current, setCurrent] = useState(null);
    const [f, setF] = useState({ vaccineCode: '', doseNumber: '1', administeredAt: '', batchRef: '', facilityRef: '', source: 'ADMINISTERED', evidenceRef: '' });
    const [voidReason, setVoidReason] = useState('WRONG_DOSE');
    const [u, setU] = useState({ vaccineCode: '', reasonCode: 'CARD_LOST' });
    const v = current ?? rec.data;
    const submit = async () => {
        const doseId = addKey.forContent(f);
        const x = await add.run(() => api('POST', `${I}/people/${encodeURIComponent(id ?? '')}/doses`, { ...f, doseId, doseNumber: Number(f.doseNumber), batchRef: f.batchRef || null, administeredAt: new Date(f.administeredAt).toISOString() }));
        if (x) {
            addKey.done();
            setCurrent(x);
        }
    };
    const withdraw = async (doseId) => { const x = await voidAct.run(() => api('POST', `${I}/doses/${doseId}/void`, { reasonCode: voidReason })); if (x)
        setCurrent(x); };
    const declare = async () => {
        const eventId = unkKey.forContent(u);
        const x = await unk.run(() => api('POST', `${I}/people/${encodeURIComponent(id ?? '')}/unknown-history`, { ...u, eventId }));
        if (x) {
            unkKey.done();
            setCurrent(x);
        }
    };
    return (_jsxs(Page, { areaKey: "programmesImmunisation", kind: "record", title: t('recordTitle', { area: t('nav.programmesImmunisation') }), recordLabel: v ? `${v.givenName} ${v.familyName}` : undefined, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.givenName} ${v.familyName}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('imBirth') }), _jsx("dd", { children: v.birthDate }), _jsx("dt", { children: t('imGender') }), _jsx("dd", { children: v.gender }), _jsx("dt", { children: t('imInForce') }), _jsx("dd", { children: v.scheduleVersion ?? t('imNoSchedule') })] }), (v.unknownHistory ?? []).length > 0 && _jsxs(Notice, { kind: "info", role: "status", children: [t('imUnknownNote'), " (", (v.unknownHistory ?? []).join(', '), ")"] })] }), _jsx(Section, { title: t('imFollow'), children: _jsx(Table, { caption: t('imFollow'), head: [t('imVaccine'), t('imDose'), t('status'), t('imDue')], rows: (v.followUp ?? []).map((x) => [x.vaccineCode, String(x.doseNumber), _jsx(Badge, { state: x.status }, "b"), x.dueOn ? when(x.dueOn, lang) : '—']) }) }), _jsxs(Section, { title: t('imDoses'), children: [(v.doses ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('imNoDoses') }) : _jsxs(_Fragment, { children: [can('programmes.immunisation.review') && _jsx(Field, { label: t('imReason'), children: (fid) => _jsx("input", { id: fid, value: voidReason, onChange: (e) => setVoidReason(e.target.value), pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Table, { caption: t('imDoses'), head: [t('imVaccine'), t('imDose'), t('imWhen'), t('imSource'), t('imEvidence'), t('actions')], rows: (v.doses ?? []).map((d) => [d.vaccineCode, String(d.doseNumber), when(d.administeredAt, lang), label(STATE_LABELS, d.source, lang), d.evidenceRef,
                                            d.voided ? _jsx("span", { className: "muted", children: t('imVoided') }, "v")
                                                : can('programmes.immunisation.review') ? _jsx(ConfirmButton, { label: t('imVoid'), disabled: voidAct.busy || !voidReason, onConfirm: () => withdraw(d.doseId) }, d.doseId) : '']) }), voidAct.status] }), can('programmes.immunisation.record') && (_jsxs(Form, { busy: add.busy, submitLabel: t('imRecord'), onSubmit: submit, children: [_jsx(Field, { label: t('imVaccine'), children: (fid) => _jsx("input", { id: fid, value: f.vaccineCode, onChange: (e) => setF({ ...f, vaccineCode: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('imDose'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 1, max: 20, value: f.doseNumber, onChange: (e) => setF({ ...f, doseNumber: e.target.value }), required: true }) }), _jsx(Field, { label: t('imWhen'), children: (fid) => _jsx("input", { id: fid, type: "datetime-local", value: f.administeredAt, onChange: (e) => setF({ ...f, administeredAt: e.target.value }), required: true }) }), _jsx(Field, { label: t('imBatch'), children: (fid) => _jsx("input", { id: fid, value: f.batchRef, onChange: (e) => setF({ ...f, batchRef: e.target.value }), pattern: "[A-Za-z0-9_.:/#\\-]{1,120}" }) }), _jsx(Field, { label: t('imFacility'), children: (fid) => _jsx("input", { id: fid, value: f.facilityRef, onChange: (e) => setF({ ...f, facilityRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,120}" }) }), _jsx(Field, { label: t('imSource'), children: (fid) => _jsx("select", { id: fid, value: f.source, onChange: (e) => setF({ ...f, source: e.target.value }), children: ['ADMINISTERED', 'SOURCE_EVIDENCE'].map((s) => _jsx("option", { value: s, children: label(STATE_LABELS, s, lang) }, s)) }) }), _jsx(Field, { label: t('imEvidence'), children: (fid) => _jsx("input", { id: fid, value: f.evidenceRef, onChange: (e) => setF({ ...f, evidenceRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) })] })), add.status] }), can('programmes.immunisation.register') && (_jsxs(Section, { title: t('imUnknown'), children: [_jsxs(Form, { busy: unk.busy, submitLabel: t('imUnknown'), onSubmit: declare, children: [_jsx(Field, { label: t('imVaccine'), children: (fid) => _jsx("input", { id: fid, value: u.vaccineCode, onChange: (e) => setU({ ...u, vaccineCode: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('imReason'), children: (fid) => _jsx("input", { id: fid, value: u.reasonCode, onChange: (e) => setU({ ...u, reasonCode: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) })] }), unk.status] }))] }))] }));
}
export function ImmunisationReports() {
    const { t } = useSession();
    const report = useLoad(() => api('GET', `${I}/report`));
    return (_jsxs(Page, { areaKey: "programmesImmunisation", kind: "reports", title: t('reportsTitle', { area: t('nav.programmesImmunisation') }), children: [_jsx(ExportCsv, { path: `${I}/report/export`, filename: "immunisation-report.csv" }), _jsx(Async, { load: report, children: (r) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('imRepTitle'), children: [_jsx("p", { className: "muted", children: r.scheduleVersion ? `${t('imInForce')}: ${r.scheduleVersion}` : t('imNoSchedule') }), _jsx(Table, { caption: t('imRepTitle'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                                        [t('imRepPeople'), String(r.people)], [t('imRepDoses'), String(r.activeDoses)], [t('imRepVoided'), String(r.voidedDoses)], [t('imRepAbsorbed'), String(r.duplicateRegistrationsAbsorbed)],
                                        [t('imRepOverdue'), String(r.peopleWithOverdueDoses)], [t('imRepUnknown'), String(r.peopleWithUnknownHistory)]
                                    ] })] }), _jsxs(Section, { title: t('imRepCoverage'), children: [_jsx(Table, { caption: t('imRepCoverage'), head: [t('imVaccine'), t('imDose'), t('imRepGiven'), t('imRepOf'), t('imRepPct')], rows: (r.coverage ?? []).map((c) => [c.vaccineCode, String(c.doseNumber), String(c.given), String(c.registered), c.coveragePercent ?? t('imRepNone')]) }), _jsx(Table, { caption: t('imRepDropout'), head: [t('imVaccine'), t('imRepDropout')], rows: Object.entries(r.dropoutPercentByVaccine ?? {}).map(([k, v]) => [k, v === '' ? t('imRepNone') : v]) })] })] })) })] }));
}
