import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiPage } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { AreaStrip, Charts, Entry, Facts } from '../components/AreaBoard';
import { Trend, type TrendPoint } from '../components/Trend';
import { monthText } from '../format';

interface Fixture { fixtureId: string; label: string; numerator: number | null; denominator: number | null; exclusions: number; expectedStatus: string; expectedValue: number | null; actualStatus: string; actualValue: number | null; passed: boolean }
interface Ind { indicatorId: string; key: string; version: number; name: string; numeratorKey: string; denominatorKey: string; exclusionKeys: string[]; scale: string; unit: string; provenance: string; formulaHash: string; state: string; createdBy: string; fixtures: Fixture[]; snapshots: number }
interface Feed { source: string; lastReceived: string | null; freshness: string }
interface Snap { snapshotId: string; indicatorId: string; key: string; version: number; period: string; status: string; numerator: number | null; denominator: number | null; excluded: number | null; value: number | null; scale: string; unit: string; definitionHash: string; smallCellThreshold: number; generatedBy: string; feeds: Feed[] }
interface Rep { drafts: number; published: number; retired: number; rejected: number; snapshots: number; undefined: number; suppressed: number; byKey: Record<string, number> }

const I = '/analytics/indicators';
// Governed figure keys an indicator may use; the server refuses anything else.
const FIGURES = ['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE_NOTIFICATIONS_ON_TIME', 'SURVEILLANCE_NOTIFICATIONS_OVERDUE', 'MALARIA_CONFIRMED_CASES', 'MALARIA_TESTED', 'MALARIA_TESTED_POSITIVE', 'MALARIA_DEATHS', 'IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'PUBLISHED' ? 'success' : s === 'REJECTED' ? 'danger' : s === 'RETIRED' ? 'warning' : 'neutral') as 'success' | 'danger' | 'warning' | 'neutral';
const resTone = (s: string) => (s === 'VALUE' ? 'success' : s === 'UNDEFINED' ? 'warning' : 'info') as 'success' | 'warning' | 'info';
const unitOf = (x: { scale: string; unit: string }) => (x.scale === 'PERCENT' && x.unit.startsWith('%') ? ' %' : ` ${x.unit}`);
const num = (s: string): number | null => (s.trim() === '' ? null : Number(s));
function State({ x }: { x: Ind }) { const { t } = useSession(); return <StatusBadge text={t(`indistate.${x.state}` as Key)} tone={tone(x.state)} />; }
function Result({ s }: { s: Snap }) {
  const { t } = useSession();
  // UNDEFINED and SUPPRESSED are never shown as a number.
  return <span><StatusBadge text={t(`indires.${s.status}` as Key)} tone={resTone(s.status)} />{s.status === 'VALUE' && s.value !== null ? <> <strong>{s.value}</strong> {s.unit}</> : null}</span>;
}

/** The last twelve values of one published indicator. A value that could not be worked out or is withheld is a word, never a number. */
function IndicatorTrend({ x }: { x: Ind }) {
  const { t } = useSession();
  const load = useLoad(() => apiPage<Snap>(`${I}/${x.indicatorId}/snapshots?limit=24`), [x.indicatorId]);
  if (load.error) return <p className="muted">{x.name}: {load.error}</p>;
  if (!load.data) return <p className="muted" role="status">{t('loading')}</p>;
  const trend: TrendPoint[] = [...load.data.items].sort((a, b) => a.period.localeCompare(b.period)).slice(-12).map((s) => ({ month: s.period, value: s.status === 'VALUE' ? s.value : null, status: s.status === 'VALUE' ? 'OK' : s.status === 'SUPPRESSED' ? 'SUPPRESSED' : 'NO_DATA' }));
  return <Trend name={x.name} trend={trend} unit={unitOf(x)} />;
}

export function IndicatorsWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const list = usePagedList<Ind>(I, 25);
  const published = (list.data ?? []).filter((x) => x.state === 'PUBLISHED' && x.snapshots > 0).slice(0, 6);
  const create = useAction();
  const [f, setF] = useState({ key: '', version: '1', name: '', numeratorKey: FIGURES[8], denominatorKey: FIGURES[7], exclusionKeys: [] as string[], scale: 'PERCENT', unit: '', provenance: '' });
  const toggle = (k: string) => setF({ ...f, exclusionKeys: f.exclusionKeys.includes(k) ? (f.exclusionKeys ?? []).filter((x) => x !== k) : [...f.exclusionKeys, k] });
  const submit = async () => { const indicatorId = key.forContent(f); const v = await create.run(() => api<Ind>('POST', I, { indicatorId, ...f, version: Number(f.version) })); if (v) { key.done(); nav(paths.record('analyticsIndicators', v.indicatorId)); } };
  return (
    <Page areaKey="analyticsIndicators" kind="workspace" title={t('nav.analyticsIndicators')} description={t('desc.analyticsIndicators')}>
      <AreaStrip areaKey="analyticsIndicators" />
      {published.length > 0 && <Section title={t('vizIndicatorValues')}><div className="trend-grid">{published.map((x) => <IndicatorTrend key={x.indicatorId} x={x} />)}</div></Section>}
      <Section title={t('indiList')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('indiNone')}</p> : (
          <Table paged caption={t('indiList')} head={[t('indiName'), t('vizFormula'), t('indiVersion'), t('indiSnapshots'), t('status'), t('actions')]}
            rows={rows.map((x) => [<strong key="n">{x.name}</strong>, `${t(`gri.${x.numeratorKey}` as Key)} / ${t(`gri.${x.denominatorKey}` as Key)}`, String(x.version), String(x.snapshots), <State key="s" x={x} />, <Link key={x.indicatorId} className="btn small" to={paths.record('analyticsIndicators', x.indicatorId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('analytics.indicators.define') && (
        <Entry title={t('indiCreate')}>
          <p className="muted">{t('indiCreateHelp')}</p>
          <Form busy={create.busy} submitLabel={t('indiCreateDo')} onSubmit={submit}>
            <Field label={t('indiKey')} hint={t('indiKeyHint')}>{(id) => <input id={id} value={f.key} pattern="[a-z][a-z0-9_\-]{1,59}" onChange={(e) => setF({ ...f, key: e.target.value })} required />}</Field>
            <Field label={t('indiVersion')}>{(id) => <input id={id} type="number" min={1} value={f.version} onChange={(e) => setF({ ...f, version: e.target.value })} required />}</Field>
            <Field label={t('indiName')}>{(id) => <input id={id} value={f.name} maxLength={200} onChange={(e) => setF({ ...f, name: e.target.value })} required />}</Field>
            <Field label={t('indiNumerator')}>{(id) => <select id={id} value={f.numeratorKey} onChange={(e) => setF({ ...f, numeratorKey: e.target.value })}>{FIGURES.map((k) => <option key={k} value={k}>{t(`gri.${k}` as Key)}</option>)}</select>}</Field>
            <Field label={t('indiDenominator')}>{(id) => <select id={id} value={f.denominatorKey} onChange={(e) => setF({ ...f, denominatorKey: e.target.value })}>{FIGURES.map((k) => <option key={k} value={k}>{t(`gri.${k}` as Key)}</option>)}</select>}</Field>
            <fieldset><legend>{t('indiExclusions')}</legend>
              {FIGURES.filter((k) => k !== f.numeratorKey && k !== f.denominatorKey).map((k) => <label key={k}><input type="checkbox" checked={f.exclusionKeys.includes(k)} onChange={() => toggle(k)} /> {t(`gri.${k}` as Key)}</label>)}
            </fieldset>
            <Field label={t('indiScale')}>{(id) => <select id={id} value={f.scale} onChange={(e) => setF({ ...f, scale: e.target.value })}>{['PERCENT', 'PER_1000'].map((k) => <option key={k} value={k}>{t(`indiscale.${k}` as Key)}</option>)}</select>}</Field>
            <Field label={t('indiUnit')}>{(id) => <input id={id} value={f.unit} maxLength={60} onChange={(e) => setF({ ...f, unit: e.target.value })} required />}</Field>
            <Field label={t('indiProvenance')}>{(id) => <textarea id={id} value={f.provenance} maxLength={500} onChange={(e) => setF({ ...f, provenance: e.target.value })} required />}</Field>
          </Form>{create.status}
        </Entry>)}
    </Page>
  );
}

export function IndicatorsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const base = `${I}/${encodeURIComponent(id ?? '')}`;
  const ind = useLoad(() => api<Ind>('GET', base), [id]);
  const snaps = usePagedList<Snap>(`${base}/snapshots`, 25);
  const step = useAction();
  const fxStep = useAction();
  const gen = useAction();
  const key = useRequestKey();
  const [cur, setCur] = useState<Ind | null>(null);
  const [ref, setRef] = useState('');
  const [period, setPeriod] = useState('');
  const [fx, setFx] = useState({ label: '', numerator: '', denominator: '', exclusions: '0', expectedStatus: 'VALUE', expectedValue: '' });
  const v = cur ?? ind.data;
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Ind>('POST', `${base}/${path}`, body)); if (r) setCur(r); };
  const addFixture = async () => {
    const body = { fixtureId: key.forContent({ id, fx }), label: fx.label, numerator: num(fx.numerator), denominator: num(fx.denominator), exclusions: num(fx.exclusions) ?? 0, expectedStatus: fx.expectedStatus, expectedValue: fx.expectedStatus === 'VALUE' ? num(fx.expectedValue) : null };
    const r = await fxStep.run(() => api<Ind>('POST', `${base}/fixtures`, body));
    if (r) { setCur(r); key.done(); setFx({ label: '', numerator: '', denominator: '', exclusions: '0', expectedStatus: 'VALUE', expectedValue: '' }); }
  };
  const generate = async () => { const r = await gen.run(() => api<Snap>('POST', `${base}/snapshots`, { snapshotId: key.forContent({ id, period }), period })); if (r) { key.done(); snaps.reload(); setPeriod(''); } };
  const show = (n: number | null) => (n === null ? t('indiMissing') : String(n));
  return (
    <Page areaKey="analyticsIndicators" kind="record" title={t('recordTitle', { area: t('nav.analyticsIndicators') })} recordLabel={v ? `${v.name} v${v.version}` : undefined}>
      <Async load={ind}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.name} · v${v.version}`}>
          <Facts items={[{ label: t('status'), value: <State x={v} /> }, { label: t('indiNumerator'), value: t(`gri.${v.numeratorKey}` as Key) }, { label: t('indiDenominator'), value: t(`gri.${v.denominatorKey}` as Key) }, { label: t('indiScale'), value: `${t(`indiscale.${v.scale}` as Key)} · ${v.unit}` },
            { label: t('indiExclusions'), value: (v.exclusionKeys ?? []).length === 0 ? t('indiNoExclusions') : v.exclusionKeys.map((k) => t(`gri.${k}` as Key)).join(', ') }, { label: t('indiProvenance'), value: v.provenance, wide: true }]} />
          {['DRAFT', 'PUBLISHED'].includes(v.state) && can('analytics.indicators.decide') && <div className="next-step">
            <Field label={t('indiReference')}>{(fid) => <input id={fid} value={ref} onChange={(e) => setRef(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <div className="row-actions" aria-live="polite">
              {v.state === 'DRAFT' && (<>
                <button className="btn small" disabled={!ref || step.busy} onClick={() => run('decision', { decision: 'PUBLISH', approvalRef: ref })}>{t('indiPublish')}</button>
                <button className="btn small" disabled={!ref || step.busy} onClick={() => run('decision', { decision: 'REJECT', approvalRef: ref })}>{t('reject')}</button></>)}
              {v.state === 'PUBLISHED' && <ConfirmButton label={t('indiRetire')} disabled={!ref || step.busy} onConfirm={() => run('retirement', { approvalRef: ref })} />}
            </div>
          </div>}
          {step.status}
          <p className="muted">{t('indiVersionNote')}</p>
          <details><summary>{t('vizTechnical')}</summary><p>{t('indiHash')}: <code>{v.formulaHash}</code></p></details>
        </Section>
        {v.snapshots > 0 && <Charts><IndicatorTrend x={v} /></Charts>}
        {v.state === 'PUBLISHED' && can('analytics.indicators.generate') && (
          <Section title={t('indiGenerate')}>
            <p className="muted">{t('indiGenerateHelp')}</p>
            <Form busy={gen.busy} submitLabel={t('indiGenerateDo')} onSubmit={generate}>
              <Field label={t('indiPeriod')}>{(fid) => <input id={fid} type="month" value={period} onChange={(e) => setPeriod(e.target.value)} required />}</Field>
            </Form>{gen.status}
          </Section>)}
        <Section title={t('indiSnapshots')}>
          <Async load={snaps}>{(rows) => rows.length === 0 ? <p className="muted">{t('indiSnapshotNone')}</p> : (
            <Table paged caption={t('indiSnapshots')} head={[t('indiPeriod'), t('indiResult'), t('indiSampleNum'), t('indiSampleDen'), t('dashFreshness')]}
              rows={rows.map((s) => [monthText(s.period, lang), <Result key="r" s={s} />, s.status === 'VALUE' ? String(s.numerator) : '—', s.status === 'VALUE' ? String(s.denominator) : '—',
                (s.feeds ?? []).map((x) => `${t(`dashsrc.${x.source}` as Key)}: ${x.lastReceived ? when(x.lastReceived, lang) : t('dashNever')}`).join('; ')])} />
          )}</Async><Pager list={snaps} count={snaps.data?.length ?? 0} />
          {snaps.data?.some((s) => s.status === 'UNDEFINED') && <Notice kind="info" role="note">{t('indiUndefinedNote')}</Notice>}
          {snaps.data?.some((s) => s.status === 'SUPPRESSED') && <Notice kind="info" role="note">{t('indiSuppressedNote')}</Notice>}
        </Section>
        <Section title={t('indiFixtures')}>
          <p className="muted">{t('indiFixturesHelp')}</p>
          {(v.fixtures ?? []).length === 0 && <Notice kind="info" role="note">{t('indiNoFixtures')}</Notice>}
          <Table caption={t('indiFixtures')} head={[t('indiFixtureLabel'), t('indiSampleNum'), t('indiSampleDen'), t('indiSampleEx'), t('indiExpected'), t('indiActual'), t('status')]}
            rows={(v.fixtures ?? []).map((x) => [x.label, show(x.numerator), show(x.denominator), String(x.exclusions), x.expectedStatus === 'VALUE' ? String(x.expectedValue) : t('indires.UNDEFINED'), x.actualStatus === 'VALUE' ? String(x.actualValue) : t('indires.UNDEFINED'),
              <StatusBadge key="p" text={x.passed ? t('indiPassed') : t('indiFailed')} tone={x.passed ? 'success' : 'danger'} />])} />
          {v.state === 'DRAFT' && can('analytics.indicators.define') && (
            <Form busy={fxStep.busy} submitLabel={t('indiFixtureDo')} onSubmit={addFixture}>
              <Field label={t('indiFixtureLabel')}>{(fid) => <input id={fid} value={fx.label} maxLength={200} onChange={(e) => setFx({ ...fx, label: e.target.value })} required />}</Field>
              <Field label={t('indiSampleNum')} hint={t('indiBlankMissing')}>{(fid) => <input id={fid} type="number" min={0} value={fx.numerator} onChange={(e) => setFx({ ...fx, numerator: e.target.value })} />}</Field>
              <Field label={t('indiSampleDen')} hint={t('indiBlankMissing')}>{(fid) => <input id={fid} type="number" min={0} value={fx.denominator} onChange={(e) => setFx({ ...fx, denominator: e.target.value })} />}</Field>
              <Field label={t('indiSampleEx')}>{(fid) => <input id={fid} type="number" min={0} value={fx.exclusions} onChange={(e) => setFx({ ...fx, exclusions: e.target.value })} />}</Field>
              <Field label={t('indiExpected')}>{(fid) => <select id={fid} value={fx.expectedStatus} onChange={(e) => setFx({ ...fx, expectedStatus: e.target.value })}>{['VALUE', 'UNDEFINED'].map((k) => <option key={k} value={k}>{t(`indires.${k}` as Key)}</option>)}</select>}</Field>
              {fx.expectedStatus === 'VALUE' && <Field label={t('indiExpectedValue')}>{(fid) => <input id={fid} type="number" step="0.1" value={fx.expectedValue} onChange={(e) => setFx({ ...fx, expectedValue: e.target.value })} required />}</Field>}
            </Form>)}
          {fxStep.status}
        </Section>
      </>)}
    </Page>
  );
}

export function IndicatorsReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${I}/report`));
  return (
    <Page areaKey="analyticsIndicators" kind="reports" title={t('reportsTitle', { area: t('nav.analyticsIndicators') })}>
      <Async load={r}>{(x) => (
        <Section title={t('indiSummary')}>
          <Table caption={t('indiSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('indistate.DRAFT'), String(x.drafts)], [t('indistate.PUBLISHED'), String(x.published)], [t('indistate.RETIRED'), String(x.retired)], [t('indistate.REJECTED'), String(x.rejected)],
            [t('indiSnapshots'), String(x.snapshots)], [t('indires.UNDEFINED'), String(x.undefined)], [t('indires.SUPPRESSED'), String(x.suppressed)]]} />
        </Section>)}</Async>
      {r.data && <ReportExport path={`${I}/report/export`} filename="indicators-report.csv" />}
    </Page>
  );
}
