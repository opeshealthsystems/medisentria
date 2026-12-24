import { ConfirmButton } from '../components/ConfirmButton';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, ApiError } from '../api';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { DataExport } from '../components/DataExport';
import type { Key } from '../i18n';
import { ACCOUNT_STATUSES, accountRecordId, accountsPath, parseRecordId, periodQuery, periodValid } from './accountSecurityQuery';
import { Async, Field, Form, Pager, Section, StatusBadge, Table, useAction, when } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, barsOf } from '../components/OpsBoard';
import { personText } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { eventText, reasonText } from '../codes';
import { paths } from '../routes';
import { useSession } from '../session';

interface Ev { seq: number; eventType: string; subject: string | null; sessionRef: string | null; deviceRef: string | null; purpose: string; occurredAt: string; actor: string }
interface Account { subject: string; status: string; mfaStatus: string; sessionExpiry: string | null; deviceRef: string | null; lastEventAt: string }
interface AccountPage { items: Account[]; nextCursor: string | null }
interface AccountDetail { account: Account; timeline: Ev[] }
interface Report { revocationsAndSuspensions: Ev[]; deniedByReason: Record<string, number>; registeredSessions: number }

export function AccountSecurityWorkspace() {
  const { t, lang, can } = useSession();
  const [refresh, setRefresh] = useState(0);
  const bump = (r: unknown) => { if (r !== undefined) setRefresh((n) => n + 1); };
  const invite = useAction(); const mfa = useAction(); const end = useAction(); const susp = useAction();
  const [inv, setInv] = useState({ subject: '', ref: '' });
  const [rev, setRev] = useState({ kind: 'SESSION', target: '' });
  const [sub, setSub] = useState('');
  return (
    <Page areaKey="accountSecurity" kind="workspace" title={t('nav.accountSecurity')} description={t('desc.accountSecurity')}>
      <ReportBoard<Report> areaKey="accountSecurity" charts={(r) => [{ title: t('opsDeniedByReason'), empty: t('opsNoRefusals'), rows: barsOf(r.deniedByReason, (k) => reasonText(k, lang), () => 'act') }]} />
      {can('account-security.read') && <AccountRegister refresh={refresh} />}
      {can('account-security.read') && <SecurityEvents refresh={refresh} />}
      {can('account-security.invite') && (
        <Entry title={t('opsNewInvite')}>
          <Form busy={invite.busy} submitLabel={t('invite')} onSubmit={async () => { bump(await invite.run(() => api('POST', '/identity/invitations', { subject: inv.subject, invitationRef: inv.ref }))); }}>
            <Field label={t('grantSubject')}>{(id) => <input id={id} value={inv.subject} onChange={(e) => setInv({ ...inv, subject: e.target.value })} required />}</Field>
            <Field label={t('inviteRef')}>{(id) => <input id={id} value={inv.ref} onChange={(e) => setInv({ ...inv, ref: e.target.value })} required />}</Field>
          </Form>{invite.status}
        </Entry>
      )}
      <Entry title={t('opsEnrol')}>
        <button className="btn primary" disabled={mfa.busy} onClick={() => mfa.run(() => api('POST', '/identity/mfa-enrollments'))}>{t('enrol')}</button>{mfa.status}
      </Entry>
      {can('account-security.contain') && <>
        <Entry title={t('opsEndSession')}>
          <Form busy={end.busy} confirm submitLabel={t('endSession')} onSubmit={async () => { bump(await end.run(() => api('POST', '/identity/revocations', rev))); }}>
            <Field label={t('kind')}>{(id) => <select id={id} value={rev.kind} onChange={(e) => setRev({ ...rev, kind: e.target.value })}>
              <option value="SESSION">{t('kindSession')}</option><option value="DEVICE">{t('kindDevice')}</option><option value="SUBJECT">{t('kindSubject')}</option></select>}</Field>
            <Field label={t('target')}>{(id) => <input id={id} value={rev.target} onChange={(e) => setRev({ ...rev, target: e.target.value })} required />}</Field>
          </Form>{end.status}
        </Entry>
        <Entry title={t('opsSuspend')}>
          <Field label={t('grantSubject')}>{(id) => <input id={id} value={sub} onChange={(e) => setSub(e.target.value)} />}</Field>
          <div className="row-actions">
            <ConfirmButton label={t('suspend')} disabled={!sub || susp.busy} onConfirm={async () => { bump(await susp.run(() => api('POST', '/identity/suspensions', { subject: sub, suspended: true }))); }} />
            <button className="btn" disabled={!sub || susp.busy} onClick={async () => { bump(await susp.run(() => api('POST', '/identity/suspensions', { subject: sub, suspended: false }))); }}>{t('reactivate')}</button>
          </div>{susp.status}
        </Entry>
      </>}
    </Page>
  );
}

function SecurityEvents({ refresh }: { refresh: number }) {
  const { t, lang } = useSession();
  const events = usePagedList<Report['revocationsAndSuspensions'][number]>('/identity/report/events', 10);
  const reload = events.reload;
  useEffect(() => { if (refresh > 0) reload(); }, [refresh]); // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <Section title={t('securityEvents')}>
      <Async load={events}>{(rows) => (
        <Table paged caption={t('securityEvents')} head={[t('when'), t('who'), t('what'), t('actions')]}
          rows={rows.map((e) => [when(e.occurredAt, lang), e.subject ? personText(e.subject) : '', eventText(e.eventType, lang),
            <Link key={e.seq} className="btn small" to={paths.record('accountSecurity', e.seq)}>{t('openRecord')}</Link>])} />
      )}</Async>
      <Pager list={events} count={events.data?.length ?? 0} />
    </Section>
  );
}

function AccountRegister({ refresh }: { refresh: number }) {
  const { t, lang } = useSession();
  const filters = useListFilters(ACCOUNT_STATUSES);
  const { query } = filters;
  const [at, setAt] = useState<{ query: string; cursor: string | null }>({ query, cursor: null });
  const cursor = at.query === query ? at.cursor : null; // a new filter starts again from the first page
  const setCursor = (c: string | null) => setAt({ query, cursor: c });
  const page = useLoad(() => api<AccountPage>('GET', accountsPath(query, cursor)), [query, cursor, refresh]);
  return (
    <Section title={t('acctRegister')}>
      <ListFilters filters={filters} statusText={(x) => t(`acctStatus_${x}` as Key)} searchLabel={t('acctSearch')} dateHint={t('lfDateLastEvent')} />
      <Async load={page}>{(r) => <>
        <Table caption={t('acctRegister')} head={[t('grantSubject'), t('status'), t('acctMfa'), t('acctSessionExpiry'), t('acctLastEvent'), t('actions')]}
          rows={(r.items ?? []).map((a) => [<span key="p" title={a.subject}>{personText(a.subject)}</span>, <StatusBadge key="s" text={t(`acctStatus_${a.status}` as Key)} tone={a.status === 'ACTIVE' ? 'success' : a.status === 'SUSPENDED' ? 'danger' : 'info'} />, t(`acctMfa_${a.mfaStatus}` as Key), when(a.sessionExpiry ?? undefined, lang), when(a.lastEventAt, lang),
            <Link key={a.subject} className="btn small" to={paths.record('accountSecurity', accountRecordId(a.subject))}>{t('openRecord')}</Link>])} />
        <div className="row-actions">
          {cursor && <button className="btn small" onClick={() => setCursor(null)}>{t('acctFirstPage')}</button>}
          {r.nextCursor && <button className="btn small" onClick={() => setCursor(r.nextCursor)}>{t('acctNextPage')}</button>}
        </div>
      </>}</Async>
    </Section>
  );
}

/** Record route: "account-<id>" opens the account and its history; any other id is a security event number. */
export function AccountSecurityRecord({ id }: { id?: string }) {
  const target = parseRecordId(id);
  return target.kind === 'account' ? <AccountRecord id={target.subject} /> : <EventRecord id={target.seq} />;
}

function EventRecord({ id }: { id: string }) {
  const { t, lang } = useSession();
  const report = useLoad(() => api<Report['revocationsAndSuspensions'][number]>('GET', `/identity/report/events/${encodeURIComponent(id)}`).catch((e) => { if (e instanceof ApiError && e.status === 404) return null; throw e; }), [id]);
  if (report.loading && !report.data && !report.error) return <Page areaKey="accountSecurity" kind="record" title={t('recordTitle', { area: t('nav.accountSecurity') })}><p className="muted" role="status">{t('loading')}</p></Page>;
  const e = report.data;
  if (!e) return <Page areaKey="accountSecurity" kind="record" title={t('recordTitle', { area: t('nav.accountSecurity') })}><p role="alert">{t('recordMissing')}</p></Page>;
  return (
    <Page areaKey="accountSecurity" kind="record" title={t('recordTitle', { area: t('nav.accountSecurity') })} recordLabel={`#${e.seq}`}>
      <Section title={eventText(e.eventType, lang)}>
        <dl className="facts across">
          <div><dt>{t('eventNo')}</dt><dd>{e.seq}</dd></div><div><dt>{t('what')}</dt><dd>{eventText(e.eventType, lang)}</dd></div><div><dt>{t('who')}</dt><dd>{e.subject ? <Link to={paths.record('accountSecurity', accountRecordId(e.subject))}>{e.subject}</Link> : '–'}</dd></div>
          <div><dt>{t('requestedBy')}</dt><dd>{e.actor}</dd></div><div><dt>{t('when')}</dt><dd>{when(e.occurredAt, lang)}</dd></div>
        </dl>
      </Section>
    </Page>
  );
}

function AccountRecord({ id }: { id?: string }) {
  const { t, lang } = useSession();
  const detail = useLoad(() => api<AccountDetail>('GET', `/identity/accounts/${encodeURIComponent(id ?? '')}`), [id]);
  const d = detail.data;
  return (
    <Page areaKey="accountSecurity" kind="record" title={t('recordTitle', { area: t('nav.accountSecurity') })} recordLabel={d?.account.subject}>
      {detail.error && <p role="alert">{t('recordMissing')}</p>}
      {!d && !detail.error && <p className="muted" role="status">{t('loading')}</p>}
      {d && <>
        <Section title={d.account?.subject}>
          <dl className="facts across">
            <div><dt>{t('status')}</dt><dd>{t(`acctStatus_${d.account?.status}` as Key)}</dd></div>
            <div><dt>{t('acctMfa')}</dt><dd>{t(`acctMfa_${d.account?.mfaStatus}` as Key)}</dd></div>
            <div><dt>{t('acctSessionExpiry')}</dt><dd>{when(d.account?.sessionExpiry ?? undefined, lang) || '–'}</dd></div>
            <div><dt>{t('acctDevice')}</dt><dd>{d.account?.deviceRef ?? '–'}</dd></div>
            <div><dt>{t('acctLastEvent')}</dt><dd>{when(d.account?.lastEventAt, lang)}</dd></div>
          </dl>
        </Section>
        <Section title={t('acctTimeline')}>
          <Table caption={t('acctTimeline')} head={[t('eventNo'), t('when'), t('what'), t('requestedBy')]}
            rows={(d.timeline ?? []).map((e) => [String(e.seq), when(e.occurredAt, lang), eventText(e.eventType, lang), e.actor])} />
        </Section>
      </>}
    </Page>
  );
}

export function AccountSecurityReports() {
  const { t, lang, can } = useSession();
  const [draft, setDraft] = useState({ from: '', to: '' });
  const [period, setPeriod] = useState('');
  const report = usePagedList<Report['revocationsAndSuspensions'][number], Omit<Report, 'revocationsAndSuspensions'>>(`/identity/report${period}`, undefined, undefined,
    (b) => { const { revocationsAndSuspensions, ...head } = b as Report; return { items: revocationsAndSuspensions ?? [], head }; });
  const valid = periodValid(draft.from, draft.to);
  return (
    <Page areaKey="accountSecurity" kind="reports" title={t('reportsTitle', { area: t('nav.accountSecurity') })}>
      <p className="muted">{t('sourceNote')}</p>
      <div className="filter-bar">
        <Field label={t('acctPeriodFrom')}>{(id) => <input id={id} type="date" value={draft.from} onChange={(e) => setDraft({ ...draft, from: e.target.value })} />}</Field>
        <Field label={t('acctPeriodTo')}>{(id) => <input id={id} type="date" value={draft.to} onChange={(e) => setDraft({ ...draft, to: e.target.value })} />}</Field>
        <button className="btn" disabled={!valid} onClick={() => setPeriod(periodQuery(draft.from, draft.to))}>{t('acctApply')}</button>
      </div>
      {!valid && <p role="alert">{t('acctPeriodInvalid')}</p>}

      {report.error && <div role="alert" className="notice error">{report.error} <button className="btn small" onClick={report.reload}>{t('retry')}</button></div>}
      {report.loading && <p className="muted" role="status">{t('loading')}</p>}
      {report.head && <>
        <Section title={t('sessionsRegistered')}><p><strong>{report.head.registeredSessions}</strong></p></Section>
        <Section title={t('deniedByReason')}><Table caption={t('deniedByReason')} head={[t('result'), t('sumCount')]} numeric={[1]} rows={Object.entries(report.head.deniedByReason ?? {}).map(([k, v]) => [reasonText(k, lang), String(v)])} /></Section>
        <Section title={t('securityEvents')}><Table paged caption={t('securityEvents')} head={[t('when'), t('who'), t('what')]}
          rows={(report.data ?? []).map((e) => [when(e.occurredAt, lang), e.subject ?? '', eventText(e.eventType, lang)])} />
          <Pager list={report} count={report.data?.length ?? 0} /></Section>
      </>}
      <DataExport kind="ACCOUNT_SECURITY" canRequest={can('account-security.export')} canDecide={can('account-security.export')}
        selection={valid ? { ...(draft.from ? { from: draft.from } : {}), ...(draft.to ? { to: draft.to } : {}) } : null}><p className="muted">{t('acctExportPeriod')}</p></DataExport>
    </Page>
  );
}
