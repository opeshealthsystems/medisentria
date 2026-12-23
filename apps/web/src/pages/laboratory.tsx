import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, EmptyState, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Clip, Foot, ReportTop, Side, Step, type Chart, When } from '../components/SurvBoard';
import { codeText } from '../names';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { monthName } from '../components/Trend';
import type { Lang } from '../i18n';
import { ReportExport } from '../components/ReportExport';
import { loc } from '../format';

interface Result { resultId: string; specimenRef: string; testCode: string; systemUri: string; methodCode: string; resultValue: string; interpretation: string; resultKind: string; sourceVersion: number; state: string; reasonCode: string | null; effective: boolean; confirmsCase: boolean; supersededByVersion: number | null; episodeId: string | null; linkStillConfirms: boolean; receivedBy: string; verifiedBy: string | null; receivedAt: string; verifiedAt: string | null }
interface Denominator { denominatorId: string; testCode: string; period: string; testsPerformed: number; basisRef: string; state: string; proposedBy: string }
interface Row { testCode: string; period: string; verifiedEffective: number; positive: number; negative: number; indeterminate: number; pendingVerification: number; corrected: number; denominator: number | null; positivityPercent: number | null; note: string }
interface Rep { period: string; rows: Row[] }

const A = '/surveillance/laboratory';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const sTone = (s: string) => (s === 'VERIFIED' ? 'success' : s === 'REJECTED' || s === 'WITHDRAWN' ? 'danger' : s === 'SUPERSEDED' ? 'warning' : 'info') as 'success' | 'danger' | 'warning' | 'info';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`lbs.${s}` as Key)} tone={sTone(s)} />; }
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const thisMonth = () => new Date().toISOString().slice(0, 7);

export function LaboratoryWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey(); const dkey = useRequestKey();
  const results = usePagedList<Result>(`${A}/results`, 15);
  const dens = usePagedList<Denominator>(`${A}/denominators`);
  const recv = useAction(); const propose = useAction(); const decide = useAction();
  const [rf, setRf] = useState({ specimenRef: '', testCode: '', systemUri: 'https://synthetic.example/lab-tests', methodCode: '', resultValue: '', interpretation: 'POSITIVE', resultKind: 'FINAL', sourceVersion: '1' });
  const [df, setDf] = useState({ testCode: '', period: thisMonth(), testsPerformed: '', basisRef: '' });
  const [approval, setApproval] = useState('');
  const doReceive = async () => {
    const resultId = key.forContent(rf);
    const v = await recv.run(() => api<Result>('POST', `${A}/results`, { resultId, ...rf, sourceVersion: Number(rf.sourceVersion) }));
    if (v) { key.done(); nav(paths.record('surveillanceLaboratory', v.resultId)); }
  };
  const doPropose = async () => {
    const denominatorId = dkey.forContent(df);
    const v = await propose.run(() => api<Denominator>('POST', `${A}/denominators`, { denominatorId, ...df, testsPerformed: Number(df.testsPerformed) }));
    if (v) { dkey.done(); dens.reload(); }
  };
  const doDecide = async (id: string, decision: string) => { const v = await decide.run(() => api<Denominator>('POST', `${A}/denominators/${id}/decision`, { decision, approvalRef: approval })); if (v) dens.reload(); };
  return (
    <Page areaKey="surveillanceLaboratory" kind="workspace" title={t('nav.surveillanceLaboratory')} description={t('desc.surveillanceLaboratory')}>
      <ReportTop<Rep> areaKey="surveillanceLaboratory" charts={(r) => labCharts(r, t, lang)} />
      <Section title={t('lbResults')}>
        <Async load={results}>{(rows) => rows.length === 0 ? <EmptyState title={t('sv.emptyLab')}>{t('sv.emptyLabText')}</EmptyState> : (
          <Table paged caption={t('lbResults')} head={[t('lbSpecimen'), t('lbTest'), t('lbInterp'), t('status'), t('lbReceivedAt'), t('sv.next'), t('actions')]}
            rows={rows.map((x) => [<Clip key="p">{x.specimenRef}</Clip>, <Clip key="t">{codeText(x.testCode, lang)}</Clip>, <StatusBadge key="i" text={t(`lbi.${x.interpretation}` as Key)} tone={x.interpretation === 'POSITIVE' ? 'danger' : x.interpretation === 'NEGATIVE' ? 'neutral' : 'warning'} />, <State key="s" s={x.state} />, <When key="w8" at={x.receivedAt} />, <Step key="n" of={x.state === 'UNVERIFIED' ? 'VERIFY' : null} />, <Link key={x.resultId} className="btn small" to={paths.record('surveillanceLaboratory', x.resultId)}>{t('openRecord')}</Link>])} />
        )}</Async>
        <Pager list={results} count={results.data?.length ?? 0} />
      </Section>
      {can('surveillance.laboratory.receive') && <Entry title={t('lbReceive')}><Form busy={recv.busy} submitLabel={t('lbReceiveDo')} onSubmit={doReceive}>
            <Field label={t('lbSpecimen')}>{(id) => <input id={id} value={rf.specimenRef} onChange={(e) => setRf({ ...rf, specimenRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <Field label={t('lbTest')}>{(id) => <input id={id} value={rf.testCode} onChange={(e) => setRf({ ...rf, testCode: e.target.value })} required pattern={CODE} />}</Field>
            <Field label={t('lbSystem')}>{(id) => <input id={id} value={rf.systemUri} onChange={(e) => setRf({ ...rf, systemUri: e.target.value })} required />}</Field>
            <Field label={t('lbMethod')}>{(id) => <input id={id} value={rf.methodCode} onChange={(e) => setRf({ ...rf, methodCode: e.target.value })} required pattern={CODE} />}</Field>
            <Field label={t('lbValue')}>{(id) => <input id={id} value={rf.resultValue} onChange={(e) => setRf({ ...rf, resultValue: e.target.value })} required maxLength={200} />}</Field>
            <Field label={t('lbInterp')}>{(id) => <select id={id} value={rf.interpretation} onChange={(e) => setRf({ ...rf, interpretation: e.target.value })}>{['POSITIVE', 'NEGATIVE', 'INDETERMINATE'].map((x) => <option key={x} value={x}>{t(`lbi.${x}` as Key)}</option>)}</select>}</Field>
            <Field label={t('lbKind')}>{(id) => <select id={id} value={rf.resultKind} onChange={(e) => setRf({ ...rf, resultKind: e.target.value })}>{['FINAL', 'AMENDED'].map((x) => <option key={x} value={x}>{t(`lbk.${x}` as Key)}</option>)}</select>}</Field>
            <Field label={t('lbVersion')}>{(id) => <input id={id} type="number" min={1} value={rf.sourceVersion} onChange={(e) => setRf({ ...rf, sourceVersion: e.target.value })} required />}</Field>
          </Form>{recv.status}</Entry>}
      <Section title={t('lbDenominators')}>
        {can('surveillance.laboratory.denominators.decide') && (dens.data ?? []).some((x) => x.state === 'PROPOSED') && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
        <Async load={dens}>{(rows) => rows.length === 0 ? <p className="muted">{t('lbNone')}</p> : (
          <Table paged caption={t('lbDenominators')} head={[t('lbTest'), t('lbPeriod'), t('lbDenTests'), t('status'), ...(can('surveillance.laboratory.denominators.decide') ? [t('actions')] : [])]}
            rows={rows.map((x) => [<Clip key="t">{codeText(x.testCode, lang)}</Clip>, monthName(x.period, lang), x.testsPerformed.toLocaleString(loc(lang)), <StatusBadge key="s" text={t(`alts.${x.state}` as Key)} tone={x.state === 'APPROVED' ? 'success' : x.state === 'REJECTED' ? 'danger' : 'info'} />,
              x.state === 'PROPOSED' && can('surveillance.laboratory.denominators.decide') ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(x.denominatorId, 'APPROVE')}>{t('approve')}</button><button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(x.denominatorId, 'REJECT')}>{t('reject')}</button></span> : ''].slice(0, can('surveillance.laboratory.denominators.decide') ? undefined : -1))} />
        )}</Async>
        <Pager list={dens} count={dens.data?.length ?? 0} />{decide.status}
        <p className="muted">{t('lbDenHelp')}</p>
      </Section>
      {can('surveillance.laboratory.denominators.propose') && <Entry title={t('sv.newTests')}><Form busy={propose.busy} submitLabel={t('lbDenProposeDo')} onSubmit={doPropose}>
            <Field label={t('lbDenCode')}>{(id) => <input id={id} value={df.testCode} onChange={(e) => setDf({ ...df, testCode: e.target.value })} required pattern={CODE} />}</Field>
            <Field label={t('lbPeriod')}>{(id) => <input id={id} type="month" value={df.period} onChange={(e) => setDf({ ...df, period: e.target.value })} required />}</Field>
            <Field label={t('lbDenTests')}>{(id) => <input id={id} type="number" min={1} value={df.testsPerformed} onChange={(e) => setDf({ ...df, testsPerformed: e.target.value })} required />}</Field>
            <Field label={t('lbDenBasis')}>{(id) => <input id={id} value={df.basisRef} onChange={(e) => setDf({ ...df, basisRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          </Form>{propose.status}</Entry>}
      <Foot>{t('lbNote')}</Foot>
    </Page>
  );
}

/** Positives of the month by test, beside the positivity where an approved number of tests exists; without one the word is shown, never a rate. */
const labCharts = (r: Rep, t: ReturnType<typeof useSession>['t'], lang: Lang): Chart[] => {
  const rows = [...(r.rows ?? [])].sort((a, b) => b.verifiedEffective - a.verifiedEffective);
  return [
    { title: t('sv.labChart'), max: Math.max(1, ...rows.map((x) => x.verifiedEffective)), bars: rows.map((x) => ({ label: codeText(x.testCode, lang), value: x.positive, text: t('sv.labOf', { n: x.positive.toLocaleString(loc(lang)), all: x.verifiedEffective.toLocaleString(loc(lang)) }), tone: 'act' })) },
    { title: t('sv.labRate'), max: 100, bars: rows.map((x) => ({ label: codeText(x.testCode, lang), value: x.positivityPercent, text: x.positivityPercent === null ? t(`lbn.${x.note}` as Key) : `${x.positivityPercent.toLocaleString(loc(lang))} %` })) },
  ];
};

export function LaboratoryRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const res = useLoad(() => api<Result>('GET', `${A}/results/${rid}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Result | null>(null);
  const [reason, setReason] = useState('');
  const [episode, setEpisode] = useState('');
  const v = cur ?? res.data;
  const verify = async (decision: string) => { const r = await step.run(() => api<Result>('POST', `${A}/results/${rid}/verification`, { decision, reasonCode: decision === 'REJECT' ? reason : null })); if (r) setCur(r); };
  const withdraw = async () => { const r = await step.run(() => api<Result>('POST', `${A}/results/${rid}/withdrawal`, { reasonCode: reason })); if (r) setCur(r); };
  const link = async () => { const r = await step.run(() => api<Result>('POST', `${A}/results/${rid}/episode`, { episodeId: episode })); if (r) setCur(r); };
  return (
    <Page areaKey="surveillanceLaboratory" kind="record" title={t('recordTitle', { area: t('nav.surveillanceLaboratory') })} recordLabel={v ? `${v.specimenRef} v${v.sourceVersion}` : undefined}>
      <Async load={res}>{() => null}</Async>
      {v && (
        <Section title={`${codeText(v.testCode, lang)} · ${v.specimenRef} · v${v.sourceVersion}`}>
          {v.state === 'UNVERIFIED' && <Notice kind="warning" role="status">{t('lbUnverifiedNote')}</Notice>}
          {v.state === 'SUPERSEDED' && <Notice kind="warning" role="status">{t('lbSupersededNote', { version: String(v.supersededByVersion ?? '') })}</Notice>}
          {v.state === 'WITHDRAWN' && <Notice kind="warning" role="status">{t('lbWithdrawnNote')}</Notice>}
          {v.episodeId && !v.linkStillConfirms && <Notice kind="warning" role="status">{t('lbStaleLink')}</Notice>}
          <dl className="facts sb-facts">
            <div><dt>{t('status')}</dt><dd><State s={v.state} />{v.reasonCode ? ` (${v.reasonCode})` : ''}</dd></div>
            <div><dt>{t('lbTest')}</dt><dd>{codeText(v.testCode, lang)}</dd></div><div><dt>{t('lbSystem')}</dt><dd><Clip>{v.systemUri}</Clip></dd></div><div><dt>{t('lbSpecimen')}</dt><dd>{v.specimenRef}</dd></div><div><dt>{t('lbMethod')}</dt><dd>{codeText(v.methodCode, lang)}</dd></div>
            <div><dt>{t('lbValue')}</dt><dd>{v.resultValue}</dd></div><div><dt>{t('lbInterp')}</dt><dd>{t(`lbi.${v.interpretation}` as Key)}</dd></div>
            <div><dt>{t('lbKind')}</dt><dd>{t(`lbk.${v.resultKind}` as Key)}</dd></div><div><dt>{t('lbVersion')}</dt><dd>{v.sourceVersion}</dd></div>
            <div><dt>{t('lbEffective')}</dt><dd>{v.effective ? t('fmYes') : t('fmNo')}</dd></div><div><dt>{t('lbConfirms')}</dt><dd>{v.confirmsCase ? t('fmYes') : t('fmNo')}</dd></div>
            <div><dt>{t('lbReceivedAt')}</dt><dd>{when(v.receivedAt, lang)}</dd></div><div><dt>{t('lbVerifiedAt')}</dt><dd>{v.verifiedAt ? when(v.verifiedAt, lang) : '—'}</dd></div>
            <div><dt>{t('lbEpisode')}</dt><dd>{v.episodeId ? (can('surveillance.overview.read') ? <Link to={paths.record('surveillanceOverview', v.episodeId)}><Clip>{v.episodeId}</Clip></Link> : <Clip>{v.episodeId}</Clip>) : '—'}</dd></div>
          </dl>
          {v.state === 'UNVERIFIED' && can('surveillance.laboratory.verify') && (
            <div className="row-actions" aria-live="polite">
              <button className="btn small" disabled={step.busy} onClick={() => verify('VERIFY')}>{t('lbVerify')}</button>
              <Field label={t('lbRejectReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>
              <button className="btn small" disabled={!reason || step.busy} onClick={() => verify('REJECT')}>{t('lbRejectDo')}</button>
            </div>)}
          {v.state === 'VERIFIED' && !v.episodeId && can('surveillance.laboratory.link') && (
            <Form busy={step.busy} submitLabel={t('lbLinkDo')} onSubmit={link}>
              <Field label={t('lbEpisodeId')}>{(fid) => <input id={fid} value={episode} onChange={(e) => setEpisode(e.target.value)} required pattern="[0-9a-fA-F-]{36}" />}</Field>
            </Form>)}
          {step.status}
          {v.state === 'VERIFIED' && can('surveillance.laboratory.verify') && <Entry title={t('sv.withdraw')}><Form confirm busy={step.busy} submitLabel={t('lbWithdrawDo')} onSubmit={withdraw}>
              <Field label={t('lbWithdrawReason')} hint={t('evcWhyHint')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} required pattern={CODE} />}</Field>
            </Form></Entry>}
        </Section>)}
    </Page>
  );
}

export function LaboratoryReports() {
  const { t, lang } = useSession();
  const [period, setPeriod] = useState(thisMonth());
  const r = useLoad(() => api<Rep>('GET', `${A}/report?period=${encodeURIComponent(period)}`), [period]);
  const n = (v: number | null) => (v === null ? '—' : String(v));
  return (
    <Page areaKey="surveillanceLaboratory" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceLaboratory') })}>
      <Field label={t('lbPeriod')}>{(id) => <input id={id} type="month" value={period} onChange={(e) => setPeriod(e.target.value)} />}</Field>
      <Async load={r}>{(x) => (<>
        <Side>{labCharts(x, t, lang).map((c) => <BarChart key={c.title} chart={c} />)}</Side>
        <Section title={t('lbPositivity')}>
          {(x.rows ?? []).length === 0 ? <p className="muted">{t('lbNone')}</p> : (
            <Table caption={t('lbPositivity')} head={[t('lbTest'), t('lbVerifiedTotal'), t('lbPositive'), t('lbNegative'), t('lbIndeterminate'), t('lbPending'), t('lbCorrected'), t('lbDenominator'), t('lbPositivityPct'), t('lbBasis')]}
              numeric={[1, 2, 3, 4, 5, 6, 7, 8]}
              rows={(x.rows ?? []).map((w) => [<Clip key="t">{codeText(w.testCode, lang)}</Clip>, String(w.verifiedEffective), String(w.positive), String(w.negative), String(w.indeterminate), String(w.pendingVerification), String(w.corrected), n(w.denominator), w.positivityPercent === null ? '—' : `${w.positivityPercent} %`, t(`lbn.${w.note}` as Key)])} />)}
          <p className="muted">{t('lbReportHelp')}</p>
        </Section></>)}</Async>
      <Entry title={t('sv.export')}><ReportExport path={`${A}/report/export?period=${encodeURIComponent(period)}`} filename="laboratory-report.csv" /></Entry>
    </Page>
  );
}
