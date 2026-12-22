import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const I = '/analytics/indicators';
// Governed figure keys an indicator may use; the server refuses anything else.
const FIGURES = ['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE_NOTIFICATIONS_ON_TIME', 'SURVEILLANCE_NOTIFICATIONS_OVERDUE', 'MALARIA_CONFIRMED_CASES', 'MALARIA_TESTED', 'MALARIA_TESTED_POSITIVE', 'MALARIA_DEATHS', 'IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'];
const tone = (s) => (s === 'PUBLISHED' ? 'success' : s === 'REJECTED' ? 'danger' : s === 'RETIRED' ? 'warning' : 'neutral');
const resTone = (s) => (s === 'VALUE' ? 'success' : s === 'UNDEFINED' ? 'warning' : 'info');
const num = (s) => (s.trim() === '' ? null : Number(s));
function State({ x }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`indistate.${x.state}`), tone: tone(x.state) }); }
function Result({ s }) {
    const { t } = useSession();
    // UNDEFINED and SUPPRESSED are never shown as a number.
    return _jsxs("span", { children: [_jsx(StatusBadge, { text: t(`indires.${s.status}`), tone: resTone(s.status) }), s.status === 'VALUE' && s.value !== null ? _jsxs(_Fragment, { children: [" ", _jsx("strong", { children: s.value }), " ", s.unit] }) : null] });
}
export function IndicatorsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const list = usePagedList(I);
    const create = useAction();
    const [f, setF] = useState({ key: '', version: '1', name: '', numeratorKey: FIGURES[8], denominatorKey: FIGURES[7], exclusionKeys: [], scale: 'PERCENT', unit: '', provenance: '' });
    const toggle = (k) => setF({ ...f, exclusionKeys: f.exclusionKeys.includes(k) ? (f.exclusionKeys ?? []).filter((x) => x !== k) : [...f.exclusionKeys, k] });
    const submit = async () => { const indicatorId = key.forContent(f); const v = await create.run(() => api('POST', I, { indicatorId, ...f, version: Number(f.version) })); if (v) {
        key.done();
        nav(paths.record('analyticsIndicators', v.indicatorId));
    } };
    return (_jsxs(Page, { areaKey: "analyticsIndicators", kind: "workspace", title: t('nav.analyticsIndicators'), description: t('desc.analyticsIndicators'), children: [can('analytics.indicators.define') && (_jsxs(Section, { title: t('indiCreate'), children: [_jsx("p", { className: "muted", children: t('indiCreateHelp') }), _jsxs(Form, { busy: create.busy, submitLabel: t('indiCreateDo'), onSubmit: submit, children: [_jsx(Field, { label: t('indiKey'), hint: t('indiKeyHint'), children: (id) => _jsx("input", { id: id, value: f.key, pattern: "[a-z][a-z0-9_\\-]{1,59}", onChange: (e) => setF({ ...f, key: e.target.value }), required: true }) }), _jsx(Field, { label: t('indiVersion'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, value: f.version, onChange: (e) => setF({ ...f, version: e.target.value }), required: true }) }), _jsx(Field, { label: t('indiName'), children: (id) => _jsx("input", { id: id, value: f.name, maxLength: 200, onChange: (e) => setF({ ...f, name: e.target.value }), required: true }) }), _jsx(Field, { label: t('indiNumerator'), children: (id) => _jsx("select", { id: id, value: f.numeratorKey, onChange: (e) => setF({ ...f, numeratorKey: e.target.value }), children: FIGURES.map((k) => _jsx("option", { value: k, children: t(`gri.${k}`) }, k)) }) }), _jsx(Field, { label: t('indiDenominator'), children: (id) => _jsx("select", { id: id, value: f.denominatorKey, onChange: (e) => setF({ ...f, denominatorKey: e.target.value }), children: FIGURES.map((k) => _jsx("option", { value: k, children: t(`gri.${k}`) }, k)) }) }), _jsxs("fieldset", { children: [_jsx("legend", { children: t('indiExclusions') }), FIGURES.filter((k) => k !== f.numeratorKey && k !== f.denominatorKey).map((k) => _jsxs("label", { children: [_jsx("input", { type: "checkbox", checked: f.exclusionKeys.includes(k), onChange: () => toggle(k) }), " ", t(`gri.${k}`)] }, k))] }), _jsx(Field, { label: t('indiScale'), children: (id) => _jsx("select", { id: id, value: f.scale, onChange: (e) => setF({ ...f, scale: e.target.value }), children: ['PERCENT', 'PER_1000'].map((k) => _jsx("option", { value: k, children: t(`indiscale.${k}`) }, k)) }) }), _jsx(Field, { label: t('indiUnit'), children: (id) => _jsx("input", { id: id, value: f.unit, maxLength: 60, onChange: (e) => setF({ ...f, unit: e.target.value }), required: true }) }), _jsx(Field, { label: t('indiProvenance'), children: (id) => _jsx("textarea", { id: id, value: f.provenance, maxLength: 500, onChange: (e) => setF({ ...f, provenance: e.target.value }), required: true }) })] }), create.status] })), _jsxs(Section, { title: t('indiList'), children: [_jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('indiNone') }) : (_jsx(Table, { paged: true, caption: t('indiList'), head: [t('indiName'), t('indiVersion'), t('status'), t('actions')], rows: rows.map((x) => [x.name, `v${x.version}`, _jsx(State, { x: x }, "s"), _jsx(Link, { className: "btn small", to: paths.record('analyticsIndicators', x.indicatorId), children: t('openRecord') }, x.indicatorId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function IndicatorsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const base = `${I}/${encodeURIComponent(id ?? '')}`;
    const ind = useLoad(() => api('GET', base), [id]);
    const snaps = usePagedList(`${base}/snapshots`);
    const step = useAction();
    const fxStep = useAction();
    const gen = useAction();
    const key = useRequestKey();
    const [cur, setCur] = useState(null);
    const [ref, setRef] = useState('');
    const [period, setPeriod] = useState('');
    const [fx, setFx] = useState({ label: '', numerator: '', denominator: '', exclusions: '0', expectedStatus: 'VALUE', expectedValue: '' });
    const v = cur ?? ind.data;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body)); if (r)
        setCur(r); };
    const addFixture = async () => {
        const body = { fixtureId: key.forContent({ id, fx }), label: fx.label, numerator: num(fx.numerator), denominator: num(fx.denominator), exclusions: num(fx.exclusions) ?? 0, expectedStatus: fx.expectedStatus, expectedValue: fx.expectedStatus === 'VALUE' ? num(fx.expectedValue) : null };
        const r = await fxStep.run(() => api('POST', `${base}/fixtures`, body));
        if (r) {
            setCur(r);
            key.done();
            setFx({ label: '', numerator: '', denominator: '', exclusions: '0', expectedStatus: 'VALUE', expectedValue: '' });
        }
    };
    const generate = async () => { const r = await gen.run(() => api('POST', `${base}/snapshots`, { snapshotId: key.forContent({ id, period }), period })); if (r) {
        key.done();
        snaps.reload();
        setPeriod('');
    } };
    const show = (n) => (n === null ? t('indiMissing') : String(n));
    return (_jsxs(Page, { areaKey: "analyticsIndicators", kind: "record", title: t('recordTitle', { area: t('nav.analyticsIndicators') }), recordLabel: v ? `${v.name} v${v.version}` : undefined, children: [_jsx(Async, { load: ind, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.name} · v${v.version}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(State, { x: v }) }), _jsx("dt", { children: t('indiNumerator') }), _jsx("dd", { children: t(`gri.${v.numeratorKey}`) }), _jsx("dt", { children: t('indiDenominator') }), _jsx("dd", { children: t(`gri.${v.denominatorKey}`) }), _jsx("dt", { children: t('indiExclusions') }), _jsx("dd", { children: (v.exclusionKeys ?? []).length === 0 ? t('indiNoExclusions') : (v.exclusionKeys ?? []).map((k) => t(`gri.${k}`)).join(', ') }), _jsx("dt", { children: t('indiScale') }), _jsxs("dd", { children: [t(`indiscale.${v.scale}`), " \u00B7 ", v.unit] }), _jsx("dt", { children: t('indiProvenance') }), _jsx("dd", { children: v.provenance }), _jsx("dt", { children: t('indiHash') }), _jsx("dd", { children: _jsx("code", { children: v.formulaHash }) })] }), _jsx("p", { className: "muted", children: t('indiVersionNote') }), _jsx(Field, { label: t('indiReference'), children: (fid) => _jsx("input", { id: fid, value: ref, onChange: (e) => setRef(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [v.state === 'DRAFT' && can('analytics.indicators.decide') && (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => run('decision', { decision: 'PUBLISH', approvalRef: ref }), children: t('indiPublish') }), _jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => run('decision', { decision: 'REJECT', approvalRef: ref }), children: t('reject') })] })), v.state === 'PUBLISHED' && can('analytics.indicators.decide') && _jsx(ConfirmButton, { label: t('indiRetire'), disabled: !ref || step.busy, onConfirm: () => run('retirement', { approvalRef: ref }) })] }), step.status] }), _jsxs(Section, { title: t('indiFixtures'), children: [_jsx("p", { className: "muted", children: t('indiFixturesHelp') }), (v.fixtures ?? []).length === 0 && _jsx(Notice, { kind: "info", role: "note", children: t('indiNoFixtures') }), _jsx(Table, { caption: t('indiFixtures'), head: [t('indiFixtureLabel'), t('indiSampleNum'), t('indiSampleDen'), t('indiSampleEx'), t('indiExpected'), t('indiActual'), t('status')], rows: (v.fixtures ?? []).map((x) => [x.label, show(x.numerator), show(x.denominator), String(x.exclusions), x.expectedStatus === 'VALUE' ? String(x.expectedValue) : t('indires.UNDEFINED'), x.actualStatus === 'VALUE' ? String(x.actualValue) : t('indires.UNDEFINED'), _jsx(StatusBadge, { text: x.passed ? t('indiPassed') : t('indiFailed'), tone: x.passed ? 'success' : 'danger' }, "p")]) }), v.state === 'DRAFT' && can('analytics.indicators.define') && (_jsxs(Form, { busy: fxStep.busy, submitLabel: t('indiFixtureDo'), onSubmit: addFixture, children: [_jsx(Field, { label: t('indiFixtureLabel'), children: (fid) => _jsx("input", { id: fid, value: fx.label, maxLength: 200, onChange: (e) => setFx({ ...fx, label: e.target.value }), required: true }) }), _jsx(Field, { label: t('indiSampleNum'), hint: t('indiBlankMissing'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 0, value: fx.numerator, onChange: (e) => setFx({ ...fx, numerator: e.target.value }) }) }), _jsx(Field, { label: t('indiSampleDen'), hint: t('indiBlankMissing'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 0, value: fx.denominator, onChange: (e) => setFx({ ...fx, denominator: e.target.value }) }) }), _jsx(Field, { label: t('indiSampleEx'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 0, value: fx.exclusions, onChange: (e) => setFx({ ...fx, exclusions: e.target.value }) }) }), _jsx(Field, { label: t('indiExpected'), children: (fid) => _jsx("select", { id: fid, value: fx.expectedStatus, onChange: (e) => setFx({ ...fx, expectedStatus: e.target.value }), children: ['VALUE', 'UNDEFINED'].map((k) => _jsx("option", { value: k, children: t(`indires.${k}`) }, k)) }) }), fx.expectedStatus === 'VALUE' && _jsx(Field, { label: t('indiExpectedValue'), children: (fid) => _jsx("input", { id: fid, type: "number", step: "0.1", value: fx.expectedValue, onChange: (e) => setFx({ ...fx, expectedValue: e.target.value }), required: true }) })] })), fxStep.status] }), v.state === 'PUBLISHED' && can('analytics.indicators.generate') && (_jsxs(Section, { title: t('indiGenerate'), children: [_jsx("p", { className: "muted", children: t('indiGenerateHelp') }), _jsx(Form, { busy: gen.busy, submitLabel: t('indiGenerateDo'), onSubmit: generate, children: _jsx(Field, { label: t('indiPeriod'), children: (fid) => _jsx("input", { id: fid, type: "month", value: period, onChange: (e) => setPeriod(e.target.value), required: true }) }) }), gen.status] })), _jsxs(Section, { title: t('indiSnapshots'), children: [_jsx(Async, { load: snaps, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('indiSnapshotNone') }) : (_jsx(Table, { paged: true, caption: t('indiSnapshots'), head: [t('indiPeriod'), t('indiResult'), t('indiSampleNum'), t('indiSampleDen'), t('dashFreshness')], rows: rows.map((s) => [s.period, _jsx(Result, { s: s }, "r"), s.status === 'VALUE' ? String(s.numerator) : '—', s.status === 'VALUE' ? String(s.denominator) : '—',
                                        (s.feeds ?? []).map((x) => `${t(`dashsrc.${x.source}`)}: ${x.lastReceived ? when(x.lastReceived, lang) : t('dashNever')}`).join('; ')]) })) }), _jsx(Pager, { list: snaps, count: snaps.data?.length ?? 0 }), snaps.data?.some((s) => s.status === 'UNDEFINED') && _jsx(Notice, { kind: "info", role: "note", children: t('indiUndefinedNote') }), snaps.data?.some((s) => s.status === 'SUPPRESSED') && _jsx(Notice, { kind: "info", role: "note", children: t('indiSuppressedNote') })] })] }))] }));
}
export function IndicatorsReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${I}/report`));
    return (_jsx(Page, { areaKey: "analyticsIndicators", kind: "reports", title: t('reportsTitle', { area: t('nav.analyticsIndicators') }), children: _jsx(Async, { load: r, children: (x) => (_jsx(Section, { title: t('indiSummary'), children: _jsx(Table, { caption: t('indiSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('indistate.DRAFT'), String(x.drafts)], [t('indistate.PUBLISHED'), String(x.published)], [t('indistate.RETIRED'), String(x.retired)], [t('indistate.REJECTED'), String(x.rejected)],
                        [t('indiSnapshots'), String(x.snapshots)], [t('indires.UNDEFINED'), String(x.undefined)], [t('indires.SUPPRESSED'), String(x.suppressed)]] }) })) }) }));
}
