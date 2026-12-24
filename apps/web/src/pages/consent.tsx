import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, downloadCsv } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, FilterBar, CheckboxField, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote } from '../components/OpsBoard';
import { personText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';

interface Consent { consentId: string; subjectRef: string; evidenceKind: string; sourceRef: string; withdrawn: boolean; createdAt: string }
interface Notice { noticeId: string; consentId: string; recipientRef: string; acknowledged: boolean; receiptRef: string | null }
interface Rights { caseId: string; subjectRef: string; caseType: string; outcome: string | null; decisionRef: string | null; openedBy: string }
interface Policy { policyId: string; policyRef: string; version: number; purposeCode: string; controllerRef: string; legalBasis: string; statutoryRef: string | null; statutoryRequired: boolean;
  scopeRef: string; recipientRef: string; retentionPolicy: string; status: string; approvalRef: string | null; createdBy: string; createdAt: string; consents: Consent[]; notices: Notice[]; rightsCases: Rights[] }
interface Rep { policies: number; draft: number; active: number; suspended: number; retired: number; consents: number; withdrawn: number; noticesPending: number; rightsOpen: number; rightsDecided: number; erasureRestricted: number }

const R = '/governance/consent';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const BASES = ['STATUTE', 'LEGAL_MANDATE', 'PUBLIC_TASK', 'CONSENT'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'ACTIVE' ? 'success' : s === 'SUSPENDED' ? 'warning' : s === 'RETIRED' ? 'neutral' : 'info') as 'success' | 'warning' | 'neutral' | 'info';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`igstate.${s}` as Key)} tone={tone(s)} />; }

export function ConsentWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const create = useAction();
  const [status, setStatus] = useState('');
  const [search, setSearch] = useState('');
  const [asked, setAsked] = useState('');
  const qs = new URLSearchParams({ ...(status ? { status } : {}), ...(asked ? { search: asked } : {}) }).toString();
  const list = usePagedList<Policy>(`${R}/policies${qs ? `?${qs}` : ''}`, 15);
  const [f, setF] = useState({ policyRef: '', version: '1', purposeCode: '', controllerRef: '', legalBasis: 'STATUTE', statutoryRef: '', statutoryRequired: false, scopeRef: '', recipientRef: '', retentionPolicy: '' });
  const submit = async () => {
    const body = { ...f, version: Number(f.version), statutoryRef: f.statutoryRef || null };
    const policyId = key.forContent(body);
    const v = await create.run(() => api<Policy>('POST', `${R}/policies`, { policyId, ...body }));
    if (v) { key.done(); nav(paths.record('governanceConsent', v.policyId)); }
  };
  return (
    <Page areaKey="governanceConsent" kind="workspace" title={t('nav.governanceConsent')} description={t('desc.governanceConsent')}>
      <ReportBoard<Rep> areaKey="governanceConsent" charts={(r) => [
        { title: t('opsPoliciesByState'), rows: [{ label: t('igstate.DRAFT'), value: r.draft, tone: 'wait' }, { label: t('igstate.ACTIVE'), value: r.active, tone: 'ok' }, { label: t('igstate.SUSPENDED'), value: r.suspended, tone: 'act' }, { label: t('igstate.RETIRED'), value: r.retired }] },
        { title: t('opsPeople'), rows: [{ label: t('igRepConsents'), value: r.consents }, { label: t('igRepWithdrawn'), value: r.withdrawn, tone: 'wait' }, { label: t('igRepRightsOpen'), value: r.rightsOpen, tone: 'act' }, { label: t('igRepRightsDecided'), value: r.rightsDecided, tone: 'ok' }] }]} />
      <Section title={t('igList')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); setAsked(search.trim()); }}>
          <Field label={t('status')}>{(id) => <select id={id} value={status} onChange={(e) => setStatus(e.target.value)}><option value="">{t('igAny')}</option>{['DRAFT', 'ACTIVE', 'SUSPENDED', 'RETIRED'].map((s) => <option key={s} value={s}>{t(`igstate.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('igSearch')}>{(id) => <input id={id} type="search" value={search} maxLength={100} onChange={(e) => { setSearch(e.target.value); if (e.target.value === '') setAsked(''); }} />}</Field>
          <div className="row-actions"><button type="submit" className="btn">{t('lfSearchDo')}</button></div>
        </FilterBar>
        <Async load={list}>{(rows) => {
          return rows.length === 0 ? <p className="muted">{t('igNone')}</p> : (
            <Table paged caption={t('igList')} head={[t('igPolicyRef'), t('igVersion'), t('igPurpose'), t('igBasis'), t('status'), t('actions')]}
              rows={rows.map((x) => [readable(x.policyRef), String(x.version), readable(x.purposeCode), t(`igbasis.${x.legalBasis}` as Key), <State key="s" s={x.status} />, <Link key={x.policyId} className="btn small" to={paths.record('governanceConsent', x.policyId)}>{t('openRecord')}</Link>])} />);
        }}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('governance.consent.register') && (
        <Entry title={t('igRegister')}>
          <p className="muted">{t('igRegisterHelp')}</p>
          <Form busy={create.busy} submitLabel={t('igRegisterDo')} onSubmit={submit}>
            <Field label={t('igPolicyRef')}>{(id) => <input id={id} value={f.policyRef} pattern={CODE} onChange={(e) => setF({ ...f, policyRef: e.target.value })} required />}</Field>
            <Field label={t('igVersion')}>{(id) => <input id={id} type="number" min={1} value={f.version} onChange={(e) => setF({ ...f, version: e.target.value })} required />}</Field>
            <Field label={t('igPurpose')}>{(id) => <input id={id} value={f.purposeCode} pattern={CODE} onChange={(e) => setF({ ...f, purposeCode: e.target.value })} required />}</Field>
            <Field label={t('igController')}>{(id) => <input id={id} value={f.controllerRef} pattern={REF} onChange={(e) => setF({ ...f, controllerRef: e.target.value })} required />}</Field>
            <Field label={t('igBasis')}>{(id) => <select id={id} value={f.legalBasis} onChange={(e) => setF({ ...f, legalBasis: e.target.value })}>{BASES.map((b) => <option key={b} value={b}>{t(`igbasis.${b}` as Key)}</option>)}</select>}</Field>
            <Field label={t('igStatuteRef')} hint={t('igStatuteHint')}>{(id) => <input id={id} value={f.statutoryRef} pattern={REF} onChange={(e) => setF({ ...f, statutoryRef: e.target.value })} />}</Field>
            <CheckboxField label={t('igStatuteRequired')} checked={f.statutoryRequired} onChange={(v) => setF({ ...f, statutoryRequired: v })} />
            <Field label={t('igScope')}>{(id) => <input id={id} value={f.scopeRef} maxLength={200} onChange={(e) => setF({ ...f, scopeRef: e.target.value })} required />}</Field>
            <Field label={t('igRecipient')}>{(id) => <input id={id} value={f.recipientRef} pattern={REF} onChange={(e) => setF({ ...f, recipientRef: e.target.value })} required />}</Field>
            <Field label={t('igRetention')}>{(id) => <input id={id} value={f.retentionPolicy} pattern={CODE} onChange={(e) => setF({ ...f, retentionPolicy: e.target.value })} required />}</Field>
          </Form>{create.status}
        </Entry>)}
      <PageNote>{t('igSourceNote')}</PageNote>
    </Page>
  );
}

export function ConsentRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const base = `${R}/policies/${encodeURIComponent(id ?? '')}`;
  const load = useLoad(() => api<Policy>('GET', base), [id]);
  const act = useAction();
  const cKey = useRequestKey();
  const kKey = useRequestKey();
  const [cur, setCur] = useState<Policy | null>(null);
  const [ref, setRef] = useState('');
  const [c, setC] = useState({ subjectRef: '', evidenceKind: 'LEGAL_MANDATE', sourceRef: '' });
  const [k, setK] = useState({ subjectRef: '', caseType: 'ACCESS' });
  const v = cur ?? load.data;
  const run = async (path: string, body: unknown) => { const r = await act.run(() => api<Policy>('POST', `${base}/${path}`, body)); if (r) setCur(r); return r; };
  const record = async () => { const consentId = cKey.forContent({ id, ...c }); if (await run('consents', { consentId, ...c })) cKey.done(); };
  const openCase = async () => { const caseId = kKey.forContent({ id, ...k }); if (await run('rights-cases', { caseId, ...k })) kKey.done(); };
  const author = can('governance.consent.register'), reviewer = can('governance.consent.review');
  return (
    <Page areaKey="governanceConsent" kind="record" title={t('recordTitle', { area: t('nav.governanceConsent') })} recordLabel={v ? `${v.policyRef} v${v.version}` : undefined}>
      <Async load={load}>{() => null}</Async>
      {v && (<>
        <Section title={`${readable(v.policyRef)} · ${t('igVersion')} ${v.version}`}>
          <dl className="facts across">
            <div><dt>{t('status')}</dt><dd><State s={v.status} /></dd></div>
            <div><dt>{t('igPurpose')}</dt><dd>{readable(v.purposeCode)}</dd></div>
            <div><dt>{t('igController')}</dt><dd>{readable(v.controllerRef)}</dd></div>
            <div><dt>{t('igBasis')}</dt><dd>{t(`igbasis.${v.legalBasis}` as Key)}{v.statutoryRef ? ` · ${v.statutoryRef}` : ''}</dd></div>
            <div><dt>{t('igStatuteRequired')}</dt><dd>{v.statutoryRequired ? t('igYes') : t('igNo')}</dd></div>
            <div><dt>{t('igScope')}</dt><dd>{v.scopeRef}</dd></div>
            <div><dt>{t('igRecipient')}</dt><dd>{readable(v.recipientRef)}</dd></div>
            <div><dt>{t('igRetention')}</dt><dd>{v.retentionPolicy}</dd></div>
            <div><dt>{t('igApproval')}</dt><dd>{v.approvalRef ?? t('igNotYet')}</dd></div>
            <div><dt>{t('igCreatedBy')}</dt><dd>{personText(v.createdBy)} · {when(v.createdAt, lang)}</dd></div>
          </dl>
          {reviewer && v.status !== 'RETIRED' && (<>
            <Field label={t('igReference')} hint={t('igReviewHint')}>{(fid) => <input id={fid} value={ref} onChange={(e) => setRef(e.target.value)} pattern={REF} />}</Field>
            <div className="row-actions" aria-live="polite">
              {v.status !== 'ACTIVE' && <button className="btn small" disabled={!ref || act.busy} onClick={() => run('state', { state: 'ACTIVE', approvalRef: ref })}>{t('igActivate')}</button>}
              {v.status === 'ACTIVE' && <ConfirmButton label={t('igSuspend')} disabled={!ref || act.busy} onConfirm={() => run('state', { state: 'SUSPENDED', approvalRef: ref })} />}
              <ConfirmButton label={t('igRetire')} disabled={!ref || act.busy} onConfirm={() => run('state', { state: 'RETIRED', approvalRef: ref })} />
            </div></>)}
          <p className="muted">{t('igSourceNote')}</p>
          {act.status}
        </Section>
        <Section title={t('igConsents')}>
          <Table caption={t('igConsents')} head={[t('igSubject'), t('igEvidence'), t('igSource'), t('status'), t('actions')]}
            rows={(v.consents ?? []).map((x) => [x.subjectRef, t(`igev.${x.evidenceKind}` as Key), x.sourceRef, x.withdrawn ? t('igWithdrawn') : t('igCurrent'),
              author && !x.withdrawn && x.evidenceKind === 'CONSENT' ? <ConfirmButton key={x.consentId} className="btn small" label={t('igWithdraw')} disabled={!ref || act.busy} onConfirm={() => run(`consents/${x.consentId}/withdraw`, { sourceRef: ref })} /> : '—'])} />
          {author && v.status === 'ACTIVE' && (
            <Form busy={act.busy} submitLabel={t('igRecordDo')} onSubmit={record}>
              <Field label={t('igSubject')}>{(fid) => <input id={fid} value={c.subjectRef} pattern={REF} onChange={(e) => setC({ ...c, subjectRef: e.target.value })} required />}</Field>
              <Field label={t('igEvidence')}>{(fid) => <select id={fid} value={c.evidenceKind} onChange={(e) => setC({ ...c, evidenceKind: e.target.value })}>{['LEGAL_MANDATE', 'CONSENT'].map((x) => <option key={x} value={x}>{t(`igev.${x}` as Key)}</option>)}</select>}</Field>
              <Field label={t('igSource')} hint={t('igSourceHint')}>{(fid) => <input id={fid} value={c.sourceRef} pattern={REF} onChange={(e) => setC({ ...c, sourceRef: e.target.value })} required />}</Field>
            </Form>)}
          {author && <Field label={t('igReference')} hint={t('igWithdrawHint')}>{(fid) => <input id={fid} value={ref} onChange={(e) => setRef(e.target.value)} pattern={REF} />}</Field>}
        </Section>
        <Section title={t('igNotices')}>
          <p className="muted">{t('igNoticesHelp')}</p>
          <Table caption={t('igNotices')} head={[t('igRecipient'), t('status'), t('actions')]}
            rows={(v.notices ?? []).map((n) => [n.recipientRef, n.acknowledged ? `${t('igAcknowledged')} · ${n.receiptRef}` : t('igPending'),
              author && !n.acknowledged ? <button key={n.noticeId} className="btn small" disabled={!ref || act.busy} onClick={() => run(`notices/${n.noticeId}/acknowledge`, { receiptRef: ref })}>{t('igAck')}</button> : '—'])} />
        </Section>
        <Section title={t('igRights')}>
          <Table caption={t('igRights')} head={[t('igSubject'), t('igCaseType'), t('status'), t('actions')]}
            rows={(v.rightsCases ?? []).map((x) => [x.subjectRef, t(`igcase.${x.caseType}` as Key), x.outcome ? t(`igout.${x.outcome}` as Key) : t('igPending'),
              reviewer && !x.outcome ? <span key={x.caseId} className="row-actions">{['FULFILLED', 'RESTRICTED', 'REFUSED_LAWFUL_EVIDENCE'].map((o) => <button key={o} className="btn small" disabled={!ref || act.busy} onClick={() => run(`rights-cases/${x.caseId}/decision`, { outcome: o, decisionRef: ref })}>{t(`igout.${o}` as Key)}</button>)}</span> : '—'])} />
          {reviewer && !author && v.status === 'RETIRED' && (v.rightsCases ?? []).some((x) => !x.outcome) && <Field label={t('igReference')} hint={t('igReviewHint')}>{(fid) => <input id={fid} value={ref} onChange={(e) => setRef(e.target.value)} pattern={REF} />}</Field>}
          <p className="muted">{t('igErasureNote')}</p>
          {author && (
            <Form busy={act.busy} submitLabel={t('igCaseDo')} onSubmit={openCase}>
              <Field label={t('igSubject')}>{(fid) => <input id={fid} value={k.subjectRef} pattern={REF} onChange={(e) => setK({ ...k, subjectRef: e.target.value })} required />}</Field>
              <Field label={t('igCaseType')}>{(fid) => <select id={fid} value={k.caseType} onChange={(e) => setK({ ...k, caseType: e.target.value })}>{['ACCESS', 'ERASURE', 'RESTRICTION', 'OBJECTION'].map((x) => <option key={x} value={x}>{t(`igcase.${x}` as Key)}</option>)}</select>}</Field>
            </Form>)}
        </Section>
      </>)}
    </Page>
  );
}

export function ConsentReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${R}/report`));
  const exp = useAction();
  return (
    <Page areaKey="governanceConsent" kind="reports" title={t('reportsTitle', { area: t('nav.governanceConsent') })}>
      <Async load={r}>{(x) => (
        <Section title={t('igSummary')}>
          <Table caption={t('igSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('igRepPolicies'), String(x.policies)], [t('igstate.DRAFT'), String(x.draft)], [t('igstate.ACTIVE'), String(x.active)], [t('igstate.SUSPENDED'), String(x.suspended)], [t('igstate.RETIRED'), String(x.retired)],
            [t('igRepConsents'), String(x.consents)], [t('igRepWithdrawn'), String(x.withdrawn)], [t('igRepNoticesPending'), String(x.noticesPending)],
            [t('igRepRightsOpen'), String(x.rightsOpen)], [t('igRepRightsDecided'), String(x.rightsDecided)], [t('igRepErasureRestricted'), String(x.erasureRestricted)]]} />
          <p className="muted">{t('igExportNote')}</p>
          <button className="btn small" disabled={exp.busy} onClick={() => exp.run(() => downloadCsv(`${R}/export`, 'consent-policies.csv'))}>{t('downloadCsvLabel')}</button>
          {exp.status}
        </Section>)}</Async>
    </Page>
  );
}
