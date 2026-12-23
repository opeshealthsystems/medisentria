import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { reasonText } from '../codes';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, Notice, Pager, FilterBar } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote } from '../components/OpsBoard';
import { personText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Label { key: string; locale: string; text: string; actor: string }
interface Day { day: string; nameEn: string; nameFr: string }
interface Ev { state: string; reasonCode: string | null; approvalRef: string | null; actor: string; at: string; atDouala: string }
interface Release { releaseId: string; policyRef: string; version: string; jurisdiction: string; locales: string; timezone: string; currency: string; currencyMinorUnits: number; calendarRef: string; status: string; current: boolean; draftedBy: string; approvalRef: string | null; labels: Label[]; calendar: Day[]; missingTranslations: string[]; events: Ev[]; createdAt: string; createdAtDouala: string }
interface Row { policyRef: string; version: string; status: string; current: boolean; labels: number; missingTranslations: number }
interface Rep { releases: number; active: number; awaitingReview: number; approvedNotActive: number; missingTranslations: number; policiesWithoutActive: number; policiesDrifted: number; rows: Row[] }

const A = '/administration/languages';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`lgs.${s}` as Key)} tone={s === 'RETURNED' ? 'warning' : toneOf(s)} />; }

export function LanguagesWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const [status, setStatus] = useState('');
  const [search, setSearch] = useState('');
  const [q, setQ] = useState({ status: '', search: '' });
  const list = usePagedList<Release>(`${A}/releases?status=${encodeURIComponent(q.status)}&search=${encodeURIComponent(q.search)}`, 15);
  const draft = useAction();
  const [f, setF] = useState({ policyRef: '', version: '', calendarRef: '' });
  const doDraft = async () => { const releaseId = key.forContent(f); const v = await draft.run(() => api<Release>('POST', `${A}/releases`, { releaseId, ...f })); if (v) { key.done(); nav(paths.record('administrationLanguages', v.releaseId)); } };
  return (
    <Page areaKey="administrationLanguages" kind="workspace" title={t('nav.administrationLanguages')} description={t('desc.administrationLanguages')}>
      <ReportBoard<Rep> areaKey="administrationLanguages" charts={(r) => [
        { title: t('opsLabelsByRelease'), empty: t('lgNone'), rows: (r.rows ?? []).map((x) => ({ label: `${readable(x.policyRef)} ${x.version}`, value: x.labels, tone: x.current ? 'ok' as const : undefined })) },
        { title: t('opsMissingByRelease'), empty: t('opsNothingMissing'), rows: (r.rows ?? []).filter((x) => x.missingTranslations > 0).map((x) => ({ label: `${readable(x.policyRef)} ${x.version}`, value: x.missingTranslations, tone: 'act' as const })) }]} />
      <Section title={t('lgReleases')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); setQ({ status, search }); }}>
          <Field label={t('status')}>{(id) => <select id={id} value={status} onChange={(e) => setStatus(e.target.value)}><option value="">{t('lgAny')}</option>{['DRAFT', 'SUBMITTED', 'RETURNED', 'APPROVED', 'ACTIVE'].map((s) => <option key={s} value={s}>{t(`lgs.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('lgSearch')}>{(id) => <input id={id} value={search} onChange={(e) => setSearch(e.target.value)} />}</Field>
          <div className="row-actions"><button type="submit" className="btn">{t('lgFilter')}</button></div>
        </FilterBar>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('lgNone')}</p> : (
          <Table paged caption={t('lgReleases')} head={[t('lgPolicy'), t('lgVersion'), t('status'), t('lgMissing'), t('actions')]}
            rows={rows.map((x) => [readable(x.policyRef), x.version + (x.current ? ` · ${t('lgCurrent')}` : ''), <State key="s" s={x.status} />, String((x.missingTranslations ?? []).length), <Link key={x.releaseId} className="btn small" to={paths.record('administrationLanguages', x.releaseId)}>{t('openRecord')}</Link>])} />)}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('administration.languages.draft') && (
        <Entry title={t('lgDraft')}>
          <Form busy={draft.busy} submitLabel={t('lgDraftDo')} onSubmit={doDraft}>
            <Field label={t('lgPolicy')}>{(id) => <input id={id} value={f.policyRef} onChange={(e) => setF({ ...f, policyRef: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('lgVersion')}>{(id) => <input id={id} value={f.version} onChange={(e) => setF({ ...f, version: e.target.value })} required pattern={CODE} />}</Field>
            <Field label={t('lgCalendar')}>{(id) => <input id={id} value={f.calendarRef} onChange={(e) => setF({ ...f, calendarRef: e.target.value })} required pattern={REF} />}</Field>
          </Form>{draft.status}
        </Entry>)}
      <PageNote>{t('lgNote')}</PageNote>
    </Page>
  );
}

export function LanguagesRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rel = useLoad(() => api<Release>('GET', `${A}/releases/${rid}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Release | null>(null);
  const { profile } = useSession();
  const [lf, setLf] = useState({ key: '', locale: '', text: '' });
  const [df, setDf] = useState({ day: '', nameEn: '', nameFr: '' });
  const [approval, setApproval] = useState('');
  const [reason, setReason] = useState('');
  const v = cur ?? rel.data;
  const post = async (path: string, body: unknown) => { const r = await step.run(() => api<Release>('POST', `${A}/releases/${rid}${path}`, body)); if (r) setCur(r); };
  const editable = v && (v.status === 'DRAFT' || v.status === 'RETURNED');
  return (
    <Page areaKey="administrationLanguages" kind="record" title={t('recordTitle', { area: t('nav.administrationLanguages') })} recordLabel={v ? `${v.policyRef} ${v.version}` : undefined}>
      <Async load={rel}>{() => null}</Async>
      {v && (<>
        <Section title={`${readable(v.policyRef)} · ${v.version}`}>
          <dl className="facts across">
            <div><dt>{t('status')}</dt><dd><State s={v.status} />{v.current ? ` ${t('lgCurrent')}` : ''}</dd></div>
            <div><dt>{t('lgLocales')}</dt><dd>{t('lgLocalesValue')}</dd></div>
            <div><dt>{t('lgTimezone')}</dt><dd>{v.timezone}</dd></div>
            <div><dt>{t('lgCurrency')}</dt><dd>{profile.currency === 'XAF' ? t('lgCurrencyValue') : profile.currency}</dd></div>
            <div><dt>{t('lgCalendar')}</dt><dd>{readable(v.calendarRef)}</dd></div>
            <div><dt>{t('lgDraftedBy')}</dt><dd>{personText(v.draftedBy)}</dd></div>
            <div><dt>{t('lgCreated')}</dt><dd>{v.createdAtDouala}</dd></div>
            <div><dt>{t('grantApproval')}</dt><dd>{v.approvalRef ?? '—'}</dd></div>
          </dl>
          {(v.missingTranslations ?? []).length > 0 && <Notice kind="warning" role="status">{t('lgMissingList', { keys: (v.missingTranslations ?? []).join(', ') })}</Notice>}
        </Section>
        <Section title={t('actions')}>
          <div className="row-actions" aria-live="polite">
            {editable && can('administration.languages.draft') && <button className="btn small" disabled={step.busy} onClick={() => post('/submission', {})}>{t('lgSubmit')}</button>}
            {v.status === 'SUBMITTED' && can('administration.languages.decide') && (<>
              <Field label={t('grantApproval')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REF} />}</Field>
              <button className="btn small" disabled={!approval || step.busy} onClick={() => post('/decision', { decision: 'APPROVE', approvalRef: approval })}>{t('approve')}</button>
              <Field label={t('lgReturnReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>
              <button className="btn small" disabled={!reason || step.busy} onClick={() => post('/decision', { decision: 'RETURN', reasonCode: reason })}>{t('lgReturn')}</button>
            </>)}
            {v.status === 'APPROVED' && can('administration.languages.activate') && <button className="btn small" disabled={step.busy} onClick={() => post('/activation', {})}>{t('lgActivate')}</button>}
          </div>
          {step.status}
        </Section>
        <Section title={t('lgLabels')}>
          {(v.labels ?? []).length === 0 ? <p className="muted">{t('lgNoLabels')}</p> : (
            <Table caption={t('lgLabels')} head={[t('lgKey'), t('lgLanguage'), t('lgText')]} rows={(v.labels ?? []).map((l) => [l.key, t(l.locale.startsWith('en-') ? 'lgEnglish' : 'lgFrench'), l.text])} />)}
          {editable && can('administration.languages.draft') && (
            <Form busy={step.busy} submitLabel={t('lgAddLabel')} onSubmit={() => post('/labels', { ...lf, locale: lf.locale || `en-${profile.countryCode}` })}>
              <Field label={t('lgKey')}>{(fid) => <input id={fid} value={lf.key} onChange={(e) => setLf({ ...lf, key: e.target.value })} required pattern={CODE} />}</Field>
              <Field label={t('lgLanguage')}>{(fid) => <select id={fid} value={lf.locale || `en-${profile.countryCode}`} onChange={(e) => setLf({ ...lf, locale: e.target.value })}><option value={`en-${profile.countryCode}`}>{t('lgEnglish')}</option><option value={`fr-${profile.countryCode}`}>{t('lgFrench')}</option></select>}</Field>
              <Field label={t('lgText')}>{(fid) => <input id={fid} value={lf.text} onChange={(e) => setLf({ ...lf, text: e.target.value })} required maxLength={500} />}</Field>
            </Form>)}
        </Section>
        <Section title={t('lgDays')}>
          {(v.calendar ?? []).length === 0 ? <p className="muted">{t('lgNoDays')}</p> : (
            <Table caption={t('lgDays')} head={[t('lgDay'), t('lgNameEn'), t('lgNameFr')]} rows={(v.calendar ?? []).map((d) => [d.day, d.nameEn, d.nameFr])} />)}
          {editable && can('administration.languages.draft') && (
            <Form busy={step.busy} submitLabel={t('lgAddDay')} onSubmit={() => post('/calendar', df)}>
              <Field label={t('lgDay')}>{(fid) => <input id={fid} type="date" value={df.day} onChange={(e) => setDf({ ...df, day: e.target.value })} required />}</Field>
              <Field label={t('lgNameEn')}>{(fid) => <input id={fid} value={df.nameEn} onChange={(e) => setDf({ ...df, nameEn: e.target.value })} required maxLength={200} />}</Field>
              <Field label={t('lgNameFr')}>{(fid) => <input id={fid} value={df.nameFr} onChange={(e) => setDf({ ...df, nameFr: e.target.value })} required maxLength={200} />}</Field>
            </Form>)}
        </Section>
        <Section title={t('lgHistory')}>
          {(v.events ?? []).length === 0 ? <p className="muted">{t('lgNoHistory')}</p> : (
            <Table caption={t('lgHistory')} head={[t('when'), t('who'), t('status'), t('lgDetail')]} rows={(v.events ?? []).map((e) => [e.atDouala, personText(e.actor), <State key="s" s={e.state} />, e.approvalRef ?? (e.reasonCode ? reasonText(e.reasonCode, lang) : '—')])} />)}
        </Section>
      </>)}
    </Page>
  );
}

export function LanguagesReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${A}/report`));
  return (
    <Page areaKey="administrationLanguages" kind="reports" title={t('reportsTitle', { area: t('nav.administrationLanguages') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('lgSummary')}>
          <Table caption={t('lgSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('lgRepReleases'), String(x.releases)], [t('lgRepActive'), String(x.active)], [t('lgRepAwaiting'), String(x.awaitingReview)], [t('lgRepApproved'), String(x.approvedNotActive)], [t('lgRepMissing'), String(x.missingTranslations)], [t('lgRepNoActive'), String(x.policiesWithoutActive)], [t('lgRepDrift'), String(x.policiesDrifted)]]} />
        </Section>
        <Section title={t('lgReleases')}>
          {(x.rows ?? []).length === 0 ? <p className="muted">{t('lgNone')}</p> : (
            <Table caption={t('lgReleases')} head={[t('lgPolicy'), t('lgVersion'), t('status'), t('lgLabels'), t('lgMissing')]} rows={(x.rows ?? []).map((w) => [w.policyRef, w.version + (w.current ? ` · ${t('lgCurrent')}` : ''), <State key="s" s={w.status} />, String(w.labels), String(w.missingTranslations)])} />)}
        </Section></>)}</Async>
      {r.data && <ReportExport path={`${A}/report/export`} filename="languages-report.csv" />}
    </Page>
  );
}
