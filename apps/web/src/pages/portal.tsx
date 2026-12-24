import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, barsOf } from '../components/OpsBoard';
import { dayText } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Client { clientId: string; name: string; environment: string; contractVersion: string; certFingerprint: string | null; rateLimitPerMinute: number; scopes: string[]; state: string; requestedBy: string; activeCredentials: number; agreementRef?: string | null; agreementEnds?: string | null; facilityCode?: string | null; facilityActive?: boolean | null; conformancePassed: boolean }
interface Rep { clientsByState: Record<string, number>; liveReadiness: Record<string, number>; usageByOutcome: Record<string, number> }

const P = '/integrations/developer-portal';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (['APPROVED', 'SANDBOX_ACTIVE'].includes(s) ? 'success' : ['REVOKED', 'REJECTED'].includes(s) ? 'danger' : 'info') as 'success' | 'danger' | 'info';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`ptst.${s}` as Key)} tone={tone(s)} />; }
/** The report counts by environment and state together ("LIVE PENDING"). */
const clientState = (t: ReturnType<typeof useSession>['t'], k: string) => { const [env, st] = k.split(' '); return st ? `${t(`ptenv.${env}` as Key)} · ${t(`ptst.${st}` as Key)}` : t(`ptst.${env}` as Key); };
const SANDBOX = ['sandbox.read', 'sandbox.write'];
const LIVE = ['exchange.send', 'exchange.receive', 'report.read'];

export function PortalWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const list = usePagedList<Client>(`${P}/clients`, 15);
  const reg = useAction();
  const [f, setF] = useState({ name: '', environment: 'SANDBOX', certFingerprint: '', facilityCode: '', rateLimitPerMinute: '60', scopes: [] as string[] });
  const doReg = async () => {
    const clientId = key.forContent(f);
    const v = await reg.run(() => api<Client>('POST', `${P}/clients`, { clientId, name: f.name, environment: f.environment, contractVersion: 'v1', certFingerprint: f.environment === 'LIVE' ? f.certFingerprint : null, rateLimitPerMinute: Number(f.rateLimitPerMinute), scopes: f.scopes, ...(f.facilityCode.trim() ? { facilityCode: f.facilityCode.trim() } : {}) }));
    if (v) { key.done(); nav(paths.record('integrationsPortal', v.clientId)); }
  };
  const options = f.environment === 'SANDBOX' ? SANDBOX : LIVE;
  return (
    <Page areaKey="integrationsPortal" kind="workspace" title={t('nav.integrationsPortal')} description={t('desc.integrationsPortal')}>
      <ReportBoard<Rep> areaKey="integrationsPortal" charts={(r) => [
        { title: t('opsClientsByState'), empty: t('ptNone'), rows: barsOf(r.clientsByState, (k) => clientState(t, k), (k) => (k.endsWith('PENDING') ? 'wait' : /REVOKED|REJECTED/.test(k) ? 'act' : 'ok')) },
        { title: t('ptUsage'), empty: t('opsNoCalls'), rows: barsOf(r.usageByOutcome, (k) => t(`ptu.${k}` as Key), (k) => (k === 'ALLOWED' ? 'ok' : 'act')) },
        { title: t('ptReadiness'), rows: barsOf(r.liveReadiness, (k) => t(`ptr.${k}` as Key)) }]} />
      <Section title={t('ptClients')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('ptNone')}</p> : (
          <Table paged caption={t('ptClients')} head={[t('ptName'), t('ptEnv'), t('ptScopes'), t('status'), t('actions')]}
            rows={rows.map((c) => [c.name, t(`ptenv.${c.environment}` as Key), (c.scopes ?? []).join(', '), <State key="s" s={c.state} />, <Link key={c.clientId} className="btn small" to={paths.record('integrationsPortal', c.clientId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('integrations.developer-portal.register') && (
        <Entry title={t('ptRegister')}>
          <p className="muted">{t('ptRegisterHelp')}</p>
          <Form busy={reg.busy} submitLabel={t('ptRegisterDo')} onSubmit={doReg}>
            <Field label={t('ptName')}>{(id) => <input id={id} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} required maxLength={120} />}</Field>
            <Field label={t('ptEnv')}>{(id) => <select id={id} value={f.environment} onChange={(e) => setF({ ...f, environment: e.target.value, scopes: [] })}><option value="SANDBOX">{t('ptenv.SANDBOX')}</option><option value="LIVE">{t('ptenv.LIVE')}</option></select>}</Field>
            {f.environment === 'LIVE' && <Field label={t('ptFingerprint')}>{(id) => <input id={id} value={f.certFingerprint} onChange={(e) => setF({ ...f, certFingerprint: e.target.value })} required pattern="[0-9a-f]{64}" />}</Field>}
            <Field label={t('ptFacility')} hint={t('ptFacilityHint')}>{(id) => <input id={id} value={f.facilityCode} onChange={(e) => setF({ ...f, facilityCode: e.target.value })} maxLength={80} />}</Field>
            <Field label={t('ptRate')}>{(id) => <input id={id} type="number" min={1} max={6000} value={f.rateLimitPerMinute} onChange={(e) => setF({ ...f, rateLimitPerMinute: e.target.value })} required />}</Field>
            <fieldset><legend>{t('ptScopes')}</legend>{options.map((s) => <label key={s}><input type="checkbox" checked={f.scopes.includes(s)} onChange={(e) => setF({ ...f, scopes: e.target.checked ? [...f.scopes, s] : (f.scopes ?? []).filter((x) => x !== s) })} /> {s} </label>)}</fieldset>
          </Form>{reg.status}
        </Entry>)}
    </Page>
  );
}

export function PortalRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const client = useLoad(() => api<Client>('GET', `${P}/clients/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const key = useRequestKey();
  const [cur, setCur] = useState<Client | null>(null);
  const [secret, setSecret] = useState<string | null>(null);
  const [text, setText] = useState('');
  const [agreement, setAgreement] = useState({ ref: '', ends: '' });
  const v = cur ?? client.data;
  const base = `${P}/clients/${encodeURIComponent(id ?? '')}`;
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Client>('POST', `${base}/${path}`, body)); if (r) setCur(r); };
  const issue = async () => { const r = await step.run(() => api<{ secret: string | null }>('POST', `${base}/credentials`, { credentialId: key.forContent({ id, n: v?.activeCredentials ?? 0 }) })); if (r) { key.done(); setSecret(r.secret); client.reload(); setCur(null); } };
  return (
    <Page areaKey="integrationsPortal" kind="record" title={t('recordTitle', { area: t('nav.integrationsPortal') })} recordLabel={v?.name}>
      <Async load={client}>{() => null}</Async>
      {v && (
        <Section title={v.name}>
          <dl className="facts across">
            <div><dt>{t('status')}</dt><dd><State s={v.state} /></dd></div><div><dt>{t('ptEnv')}</dt><dd>{t(`ptenv.${v.environment}` as Key)}</dd></div><div><dt>{t('ptScopes')}</dt><dd>{(v.scopes ?? []).join(', ')}</dd></div>
            <div><dt>{t('ptRate')}</dt><dd>{v.rateLimitPerMinute}</dd></div><div><dt>{t('ptCredentials')}</dt><dd>{v.activeCredentials}</dd></div><div><dt>{t('ptConformance')}</dt><dd>{v.conformancePassed ? t('ptPassed') : t('ptNotPassed')}</dd></div>
            {v.facilityCode && <><div><dt>{t('ptFacility')}</dt><dd>{v.facilityCode} {v.facilityActive === false && <StatusBadge text={t('ptFacilityClosed')} tone="danger" />}</dd></div></>}
            {v.environment === 'LIVE' && <><div><dt>{t('ptAgreement')}</dt><dd>{v.agreementRef ? `${v.agreementRef} · ${t('ptAgreementEnds')} ${dayText(v.agreementEnds, lang)}` : t('ptNoAgreement')}</dd></div></>}
          </dl>
          {secret && <Notice kind="warning" role="alert">{t('ptSecretOnce')} <code>{secret}</code></Notice>}
          <Field label={t('ptReference')}>{(fid) => <input id={fid} value={text} onChange={(e) => setText(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          {can('integrations.developer-portal.decide') && v.environment === 'LIVE' && ['PENDING', 'APPROVED'].includes(v.state) && (
            <div className="row-actions">
              <Field label={t('ptAgreementRef')} hint={t('ptAgreementHint')}>{(fid) => <input id={fid} value={agreement.ref} onChange={(e) => setAgreement({ ...agreement, ref: e.target.value })} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <Field label={t('ptAgreementLast')}>{(fid) => <input id={fid} type="date" value={agreement.ends} onChange={(e) => setAgreement({ ...agreement, ends: e.target.value })} />}</Field>
              {v.state === 'APPROVED' && <button className="btn small" disabled={!agreement.ref || !agreement.ends || step.busy} onClick={() => run('agreement', { agreementRef: agreement.ref, agreementEnds: agreement.ends })}>{t('ptRenew')}</button>}
            </div>)}
          <div className="row-actions" aria-live="polite">
            {can('integrations.developer-portal.register') && ['SANDBOX_ACTIVE', 'APPROVED'].includes(v.state) && <button className="btn small" disabled={step.busy} onClick={issue}>{t('ptIssue')}</button>}
            {can('integrations.developer-portal.decide') && v.environment === 'LIVE' && v.state === 'PENDING' && (<>
              <button className="btn small" disabled={!text || step.busy} onClick={() => run('conformance', { passed: true, suiteRef: text })}>{t('ptRecordPass')}</button>
              <button className="btn small" disabled={!text || step.busy} onClick={() => run('decision', { decision: 'APPROVE', approvalRef: text, agreementRef: agreement.ref || null, agreementEnds: agreement.ends || null })}>{t('approve')}</button>
              <button className="btn small" disabled={!text || step.busy} onClick={() => run('decision', { decision: 'REJECT', approvalRef: text })}>{t('reject')}</button></>)}
            {can('integrations.developer-portal.decide') && ['SANDBOX_ACTIVE', 'APPROVED'].includes(v.state) && <ConfirmButton label={t('ptRevoke')} disabled={!text || step.busy} onConfirm={() => run('decision', { decision: 'REVOKE', approvalRef: text })} />}
          </div>
          {step.status}
        </Section>)}
    </Page>
  );
}

export function PortalReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${P}/report`));
  return (
    <Page areaKey="integrationsPortal" kind="reports" title={t('reportsTitle', { area: t('nav.integrationsPortal') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('ptReadiness')}><Table caption={t('ptReadiness')} head={[t('status'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.liveReadiness ?? {}).map(([k, n]) => [t(`ptr.${k}` as Key), String(n)])} /></Section>
        <Section title={t('ptClients')}><Table caption={t('ptClients')} head={[t('status'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.clientsByState ?? {}).map(([k, n]) => [clientState(t, k), String(n)])} /></Section>
        <Section title={t('ptUsage')}><Table caption={t('ptUsage')} head={[t('ptOutcome'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.usageByOutcome ?? {}).map(([k, n]) => [t(`ptu.${k}` as Key), String(n)])} /></Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${P}/report/export`} filename="developer-portal-report.csv" />}
    </Page>
  );
}
