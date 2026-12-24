import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { reasonText } from '../codes';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { today } from '../format';

interface EventView { kind: string; ref: string | null; actor: string; at: string }
interface Worker { workerId: string; practitionerRef: string; facilityRef: string; cadreCode: string; status: string; licenceRef: string | null; licenceExpiry: string | null; licenceStatus: string;
  appointmentRef: string | null; verifiedBy: string | null; scopeRef: string | null; assignmentStart: string | null; assignmentEnd: string | null; revokeReason: string | null; invitedBy: string; createdAt: string; timeline: EventView[] }
interface Authority { actionClass: string; allowed: boolean; reasonCode: string }
interface Rep { workers: number; invited: number; verified: number; active: number; revoked: number; licenceExpired: number; licenceRevoked: number; licenceExpiringSoon: number;
  activeWithInvalidLicence: number; assignmentsExpiringSoon: number; assignmentsLapsed: number; expiringDays: number; sourceWatermark: string | null }

const A = '/administration/health-workers';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const sTone = (s: string) => (s === 'ACTIVE' ? 'success' : s === 'REVOKED' ? 'danger' : 'info') as 'success' | 'danger' | 'info';
const lTone = (s: string) => (s === 'VALID' ? 'success' : s === 'UNVERIFIED' ? 'info' : 'danger') as 'success' | 'danger' | 'info';
function WStatus({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`hws.${s}` as Key)} tone={sTone(s)} />; }
function LStatus({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`hwl.${s}` as Key)} tone={lTone(s)} />; }

export function HealthWorkersWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const [filter, setFilter] = useState({ status: '', search: '' });
  const [applied, setApplied] = useState(filter);
  const list = usePagedList<Worker>(`${A}/workers?status=${encodeURIComponent(applied.status)}&search=${encodeURIComponent(applied.search)}`);
  const invite = useAction();
  const [f, setF] = useState({ practitionerRef: '', facilityRef: '', cadreCode: '' });
  const doInvite = async () => { const workerId = key.forContent(f); const v = await invite.run(() => api<Worker>('POST', `${A}/workers`, { workerId, ...f })); if (v) { key.done(); nav(paths.record('healthWorkers', v.workerId)); } };
  return (
    <Page areaKey="healthWorkers" kind="workspace" title={t('nav.healthWorkers')} description={t('desc.healthWorkers')}>
      <Notice kind="info" role="note">{t('hwNote')}</Notice>
      {can('administration.health-workers.invite') && (
        <Section title={t('hwInvite')}>
          <Form busy={invite.busy} submitLabel={t('hwInviteDo')} onSubmit={doInvite}>
            <Field label={t('hwPractitioner')}>{(id) => <input id={id} value={f.practitionerRef} onChange={(e) => setF({ ...f, practitionerRef: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
            <Field label={t('hwFacility')}>{(id) => <input id={id} value={f.facilityRef} onChange={(e) => setF({ ...f, facilityRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <Field label={t('hwCadre')}>{(id) => <input id={id} value={f.cadreCode} onChange={(e) => setF({ ...f, cadreCode: e.target.value })} required pattern={CODE} />}</Field>
          </Form>{invite.status}
        </Section>)}
      <Section title={t('hwList')}>
        <Form busy={false} submitLabel={t('hwFilterDo')} onSubmit={async () => setApplied(filter)}>
          <Field label={t('status')}>{(id) => <select id={id} value={filter.status} onChange={(e) => setFilter({ ...filter, status: e.target.value })}><option value="">{t('hwAny')}</option>{['INVITED', 'VERIFIED', 'ACTIVE', 'REVOKED'].map((s) => <option key={s} value={s}>{t(`hws.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('hwSearch')}>{(id) => <input id={id} value={filter.search} maxLength={100} onChange={(e) => setFilter({ ...filter, search: e.target.value })} />}</Field>
        </Form>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('hwNone')}</p> : (
          <Table paged caption={t('hwList')} head={[t('hwPractitioner'), t('hwFacility'), t('hwCadre'), t('status'), t('hwLicence'), t('actions')]}
            rows={rows.map((x) => [x.practitionerRef, x.facilityRef, x.cadreCode, <WStatus key="s" s={x.status} />, <LStatus key="l" s={x.licenceStatus} />, <Link key={x.workerId} className="btn small" to={paths.record('healthWorkers', x.workerId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
    </Page>
  );
}

export function HealthWorkersRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const enc = encodeURIComponent(id ?? '');
  const w = useLoad(() => api<Worker>('GET', `${A}/workers/${enc}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Worker | null>(null);
  const [auth, setAuth] = useState<Authority[]>([]);
  const [vf, setVf] = useState({ licenceRef: '', licenceExpiry: '', appointmentRef: '' });
  const [gf, setGf] = useState({ scopeRef: '', assignmentStart: today(), assignmentEnd: '' });
  const [reason, setReason] = useState('');
  const v = cur ?? w.data;
  const post = async (path: string, body: object) => { const r = await step.run(() => api<Worker>('POST', `${A}/workers/${enc}/${path}`, body)); if (r) { setCur(r); setAuth([]); } };
  const check = async () => { const r = await Promise.all(['RESTRICTED_SIGNATURE', 'EMERGENCY_ESCALATION'].map((c) => api<Authority>('GET', `${A}/workers/${enc}/authority?actionClass=${c}`))); setAuth(r); };
  const admin = can('administration.health-workers.invite'), steward = can('administration.health-workers.verify');
  return (
    <Page areaKey="healthWorkers" kind="record" title={t('recordTitle', { area: t('nav.healthWorkers') })} recordLabel={v ? v.practitionerRef : undefined}>
      <Async load={w}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.practitionerRef} · ${v.facilityRef}`}>
          {v.status === 'INVITED' && <Notice kind="warning" role="status">{t('hwInvitedNote')}</Notice>}
          <dl className="facts">
            <dt>{t('status')}</dt><dd><WStatus s={v.status} /></dd>
            <dt>{t('hwCadre')}</dt><dd>{v.cadreCode}</dd>
            <dt>{t('hwLicence')}</dt><dd><LStatus s={v.licenceStatus} />{v.licenceRef ? ` ${v.licenceRef}` : ''}</dd>
            <dt>{t('hwLicenceExpiry')}</dt><dd>{v.licenceExpiry ?? '—'}</dd>
            <dt>{t('hwAppointment')}</dt><dd>{v.appointmentRef ?? '—'}</dd>
            <dt>{t('hwScope')}</dt><dd>{v.scopeRef ?? '—'}</dd>
            <dt>{t('hwAssignment')}</dt><dd>{v.assignmentStart ? `${v.assignmentStart} – ${v.assignmentEnd}` : '—'}</dd>
            {v.revokeReason && <><dt>{t('hwRevokeReason')}</dt><dd>{v.revokeReason}</dd></>}
          </dl>
          <button className="btn small" onClick={check}>{t('hwCheckAuthority')}</button>
          {auth.length > 0 && (
            <Table caption={t('hwAuthority')} head={[t('what'), t('status')]}
              rows={auth.map((a) => [t(`hwac.${a.actionClass}` as Key), <StatusBadge key="a" text={a.allowed ? t('hwAllowed') : reasonText(a.reasonCode, lang)} tone={a.allowed ? 'success' : 'danger'} />])} />)}
        </Section>
        {v.status !== 'REVOKED' && steward && (
          <Section title={t('hwVerify')}>
            <p className="muted">{t('hwVerifyHelp')}</p>
            <Form busy={step.busy} submitLabel={t('hwVerifyDo')} onSubmit={() => post('verify', vf)}>
              <Field label={t('hwLicenceRef')}>{(fid) => <input id={fid} value={vf.licenceRef} onChange={(e) => setVf({ ...vf, licenceRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <Field label={t('hwLicenceExpiry')}>{(fid) => <input id={fid} type="date" value={vf.licenceExpiry} onChange={(e) => setVf({ ...vf, licenceExpiry: e.target.value })} required />}</Field>
              <Field label={t('hwAppointment')}>{(fid) => <input id={fid} value={vf.appointmentRef} onChange={(e) => setVf({ ...vf, appointmentRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form>
          </Section>)}
        {(v.status === 'VERIFIED' || v.status === 'ACTIVE') && admin && (
          <Section title={t('hwGrant')}>
            <Form busy={step.busy} submitLabel={t('hwGrantDo')} onSubmit={() => post('grant', gf)}>
              <Field label={t('hwScope')}>{(fid) => <input id={fid} value={gf.scopeRef} onChange={(e) => setGf({ ...gf, scopeRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <Field label={t('hwStart')}>{(fid) => <input id={fid} type="date" value={gf.assignmentStart} onChange={(e) => setGf({ ...gf, assignmentStart: e.target.value })} required />}</Field>
              <Field label={t('hwEnd')}>{(fid) => <input id={fid} type="date" value={gf.assignmentEnd} onChange={(e) => setGf({ ...gf, assignmentEnd: e.target.value })} required />}</Field>
            </Form>
          </Section>)}
        {v.status !== 'REVOKED' && (admin || (steward && v.licenceStatus !== 'UNVERIFIED' && v.licenceStatus !== 'REVOKED')) && (
          <Section title={t('hwEnd2')}>
            <Field label={t('hwReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>
            <div className="row-actions">
              {steward && v.licenceStatus !== 'UNVERIFIED' && v.licenceStatus !== 'REVOKED' && <ConfirmButton label={t('hwRevokeLicence')} disabled={!reason || step.busy} onConfirm={() => post('licence-revocation', { reasonCode: reason })} />}
              {admin && <ConfirmButton label={t('hwRevoke')} disabled={!reason || step.busy} onConfirm={() => post('revoke', { reasonCode: reason })} />}
            </div>
          </Section>)}
        {step.status}
        <Section title={t('hwTimeline')}>
          <Table caption={t('hwTimeline')} head={[t('what'), t('hwRef'), t('hwBy'), t('hwWhen')]}
            rows={(v.timeline ?? []).map((e) => [t(`hwe.${e.kind}` as Key), e.ref ?? '—', e.actor, when(e.at, lang)])} />
        </Section>
      </>)}
    </Page>
  );
}

export function HealthWorkersReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${A}/report`));
  return (
    <Page areaKey="healthWorkers" kind="reports" title={t('reportsTitle', { area: t('nav.healthWorkers') })}>
      <Async load={r}>{(x) => (
        <Section title={t('hwSummary')}>
          <p className="muted">{t('hwWatermark')}: {x.sourceWatermark ? when(x.sourceWatermark, lang) : t('hwNoData')}</p>
          <Table caption={t('hwSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('hwrWorkers'), String(x.workers)], [t('hws.INVITED'), String(x.invited)], [t('hws.VERIFIED'), String(x.verified)], [t('hws.ACTIVE'), String(x.active)], [t('hws.REVOKED'), String(x.revoked)],
            [t('hwrExpired'), String(x.licenceExpired)], [t('hwrLicRevoked'), String(x.licenceRevoked)], [t('hwrExpiring', { n: x.expiringDays }), String(x.licenceExpiringSoon)], [t('hwrActiveInvalid'), String(x.activeWithInvalidLicence)],
            [t('hwrAsgExpiring', { n: x.expiringDays }), String(x.assignmentsExpiringSoon)], [t('hwrAsgLapsed'), String(x.assignmentsLapsed)]]} />
        </Section>)}</Async>
      {r.data && <ReportExport path={`${A}/report/export`} filename="health-workers-report.csv" />}
    </Page>
  );
}
