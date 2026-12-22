import { useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { api, downloadCsv } from '../api';
import { Async, Field, Form, Pager, Section, StatusBadge, Table, toneOf, useAction, useRequestKey } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Facility { facilityRef: string; revision: number; officialCode: string; state: string; licenceExpiry: string; geographyCode: string; eligibleForOfficialReports: boolean; licenceRef?: string; representativeRef?: string }
interface QueuePage { items: Facility[]; nextCursor: string | null }
type Move = 'duplicate-resolution' | 'approval' | 'activation';

/** Review steps valid from a state; the server still enforces the transition and the reviewer's role. */
export function validMoves(state: string): Move[] {
  if (state === 'DUPLICATE_FLAGGED') return ['duplicate-resolution'];
  if (state === 'SUBMITTED') return ['approval'];
  if (state === 'APPROVED') return ['activation'];
  return [];
}

/** After registering: open the record only for someone who may read it; otherwise stay and confirm the reference. */
export function afterSubmitTarget(canRead: boolean, facilityRef: string): string | null { return canRead ? paths.record('facilities', facilityRef) : null; }

export function queuePath(state: string, cursor: string | null): string {
  const q = new URLSearchParams();
  if (state) q.set('state', state);
  if (cursor) q.set('cursor', cursor);
  q.set('limit', '50');
  return `/facilities/review-queue?${q.toString()}`;
}

/**
 * Cursor for "Show more": only from pages requested for the stage still selected. While the first page for a new stage is
 * still loading (the previous stage's page is on screen), there is no cursor, so an old cursor can never skip facilities.
 */
export function queueCursor(state: string, first: { state: string; page: QueuePage } | null, more: { state: string; next: string | null } | null): string | null {
  if (!first || first.state !== state) return null;
  if (more && more.state === state) return more.next;
  return first.page?.nextCursor ?? null;
}

function ReviewQueue() {
  const { t, lang } = useSession();
  const [state, setState] = useState('');
  const first = useLoad(() => api<QueuePage>('GET', queuePath(state, null)).then((page) => ({ state, page })), [state]);
  const [more, setMore] = useState<{ state: string; items: Facility[]; next: string | null } | null>(null);
  const page = useAction();
  const cur = more && more.state === state ? more : null;
  const next = queueCursor(state, first.data, more);
  const shown = first.data && first.data.state === state ? first.data.page : null;
  return (
    <Section title={t('facQueue')}>
      <Field label={t('facQueueState')}>{(id) => <select id={id} value={state} onChange={(e) => { setMore(null); setState(e.target.value); }}>
        <option value="">{t('facAllStates')}</option>
        {['SUBMITTED', 'DUPLICATE_FLAGGED', 'APPROVED'].map((x) => <option key={x} value={x}>{label(STATE_LABELS, x, lang)}</option>)}
      </select>}</Field>
      <Async load={first}>{() => { const rows = [...(shown?.items ?? []), ...(cur?.items ?? [])]; return rows.length === 0 ? <p className="muted">{t('none')}</p> : (
        <Table caption={t('facQueue')} head={[t('facCode'), t('status'), t('facArea'), t('facExpiry'), t('actions')]}
          rows={rows.map((v) => [v.officialCode, <StatusBadge key="s" text={label(STATE_LABELS, v.state, lang)} tone={toneOf(v.state)} />, v.geographyCode, v.licenceExpiry,
            <Link key={v.facilityRef} className="btn small" to={paths.record('facilities', v.facilityRef)}>{t('openRecord')}</Link>])} />); }}</Async>
      {next && <button className="btn" disabled={page.busy} onClick={async () => {
        const forState = state;
        const r = await page.run(() => api<QueuePage>('GET', queuePath(forState, next)));
        if (r) setMore((m) => forState !== state ? m : { state: forState, items: [...(m && m.state === forState ? m.items : []), ...r.items], next: r.nextCursor });
      }}>{t('facQueueMore')}</button>}
      {page.status}
    </Section>
  );
}
interface Report { verified: Facility[]; licenceExpiringWithin60Days: Facility[] }

export function FacilitiesWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const submit = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ code: '', licence: '', expiry: '', area: '', rep: '' });
  const [ref, setRef] = useState('');
  const [submitted, setSubmitted] = useState<Facility | null>(null);
  const report = useLoad(() => api<Report>('GET', '/facilities/report'));
  const [stateFilter, setStateFilter] = useState('');
  // The register is paged by number on the server (100 a page, by official code); a short page ends the list.
  const list = usePagedList<Facility>(`/facilities${stateFilter ? `?state=${encodeURIComponent(stateFilter)}` : ''}`, undefined, 100);
  const exp = useAction();
  const [exported, setExported] = useState(false);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const register = async () => {
    const facilityRef = key.forContent(f);
    const v = await submit.run(() => api<Facility>('POST', '/facilities', { facilityRef, revision: 1, officialCode: f.code, licenceRef: f.licence, licenceExpiry: f.expiry, geographyCode: f.area, representativeRef: f.rep }));
    if (v) { key.done(); const to = afterSubmitTarget(can('facilities.read'), v.facilityRef); if (to) nav(to); else { setSubmitted(v); setF({ code: '', licence: '', expiry: '', area: '', rep: '' }); } }
  };
  return (
    <Page areaKey="facilities" kind="workspace" title={t('nav.facilities')} description={t('desc.facilities')}>
      {can('facilities.submit') && (
        <Section title={t('facRegister')}>
          <Form busy={submit.busy} submitLabel={t('facRegister')} onSubmit={register}>
            <Field label={t('facCode')}>{(id) => <input id={id} value={f.code} onChange={set('code')} required />}</Field>
            <Field label={t('facLicence')}>{(id) => <input id={id} value={f.licence} onChange={set('licence')} required />}</Field>
            <Field label={t('facExpiry')}>{(id) => <input id={id} type="date" value={f.expiry} onChange={set('expiry')} required />}</Field>
            <Field label={t('facArea')}>{(id) => <input id={id} value={f.area} onChange={set('area')} required />}</Field>
            <Field label={t('facRep')}>{(id) => <input id={id} value={f.rep} onChange={set('rep')} required />}</Field>
          </Form>
          {submit.status}
          {submitted && <p role="status" className="ok">{t('facSubmitted', { ref: submitted.facilityRef })}</p>}
        </Section>
      )}
      {can('facilities.review') && <ReviewQueue />}
      {can('facilities.read') && <>
        <Section title={t('facSearch')}>
          <Form busy={false} submitLabel={t('open')} onSubmit={() => nav(paths.record('facilities', ref.trim()))}>
            <Field label={t('facReference')}>{(id) => <input id={id} value={ref} onChange={(e) => setRef(e.target.value)} required pattern="[A-Za-z0-9_\-]{1,64}" />}</Field>
          </Form>
        </Section>
        <Section title={t('facRegisterList')}>
          <Field label={t('facFilterState')}>{(id) => <select id={id} value={stateFilter} onChange={(e) => setStateFilter(e.target.value)}>
            <option value="">{t('facAllStates')}</option>
            {['SUBMITTED', 'DUPLICATE_FLAGGED', 'REJECTED', 'APPROVED', 'ACTIVATED', 'SUSPENDED'].map((x) => <option key={x} value={x}>{label(STATE_LABELS, x, lang)}</option>)}
          </select>}</Field>
          <Async load={list}>{(rows) => (
            <Table paged caption={t('facRegisterList')} head={[t('facCode'), t('status'), t('facArea'), t('facExpiry'), t('actions')]}
              rows={(Array.isArray(rows) ? rows : []).map((v) => [v.officialCode, <StatusBadge key="s" text={label(STATE_LABELS, v.state, lang)} tone={toneOf(v.state)} />, v.geographyCode, v.licenceExpiry,
                <Link key={v.facilityRef} className="btn small" to={paths.record('facilities', v.facilityRef)}>{t('openRecord')}</Link>])} />
          )}</Async>
          <Pager list={list} count={list.data?.length ?? 0} />
          <button className="btn small" disabled={exp.busy} onClick={async () => { if (await exp.run(() => downloadCsv('/facilities/export', 'facility-register.csv'))) setExported(true); }}>{t('downloadCsvLabel')}</button>
          {exp.status}{exported && <p role="status" className="muted">{t('exportDone')}</p>}
        </Section>
        <Section title={t('verified')}>
          <Async load={report}>{(r) => (
          <Table caption={t('verified')} head={[t('facCode'), t('status'), t('facExpiry'), t('actions')]}
            rows={(r.verified ?? []).map((v) => [v.officialCode, <StatusBadge key="s" text={label(STATE_LABELS, v.state, lang)} tone={toneOf(v.state)} />, v.licenceExpiry,
              <Link key={v.facilityRef} className="btn small" to={paths.record('facilities', v.facilityRef)}>{t('openRecord')}</Link>])} />
          )}</Async>
        </Section>
      </>}
    </Page>
  );
}

export function FacilitiesRecord({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const f = useLoad(() => api<Facility>('GET', `/facilities/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const [current, setCurrent] = useState<Facility | null>(null);
  const v = current ?? f.data;
  const [reason, setReason] = useState('LICENCE_UNDER_REVIEW');
  const move = async (action: Move | 'suspension') => {
    const r = await step.run(() => api<Facility>('POST', `/facilities/${encodeURIComponent(id ?? '')}/${action}`, action === 'suspension' ? { reasonCode: reason } : undefined));
    if (r) setCurrent(r);
  };
  return (
    <Page areaKey="facilities" kind="record" title={t('recordTitle', { area: t('nav.facilities') })} recordLabel={v?.officialCode}>
      {!current && <Async load={f}>{() => null}</Async>}
      {v && (
        <Section title={v.officialCode}>
          <dl className="facts">
            <dt>{t('facCode')}</dt><dd>{v.officialCode}</dd><dt>{t('status')}</dt><dd><StatusBadge text={label(STATE_LABELS, v.state, lang)} tone={toneOf(v.state)} /></dd>
            <dt>{t('revision')}</dt><dd>{v.revision}</dd><dt>{t('facArea')}</dt><dd>{v.geographyCode}</dd><dt>{t('facExpiry')}</dt><dd>{v.licenceExpiry}</dd>
            {v.licenceRef && <><dt>{t('facLicence')}</dt><dd>{v.licenceRef}</dd></>}
            {v.representativeRef && <><dt>{t('facRep')}</dt><dd>{v.representativeRef}</dd></>}
            <dt>{t('eligible')}</dt><dd>{v.eligibleForOfficialReports ? '✔' : '✖'}</dd>
          </dl>
          {can('facilities.review') && validMoves(v.state).length > 0 && (
            <div className="row-actions" aria-live="polite">
              {validMoves(v.state).map((m) => <button key={m} className="btn small" disabled={step.busy} onClick={() => move(m)}>{t(m === 'duplicate-resolution' ? 'resolveDup' : m === 'approval' ? 'approve' : 'activate')}</button>)}
            </div>
          )}
          {can('facilities.review') && v.state === 'ACTIVATED' && (
            <Form busy={step.busy} confirm submitLabel={t('facSuspend')} onSubmit={() => move('suspension')}>
              <Field label={t('facSuspendReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} required pattern="[A-Z][A-Z0-9_]{2,59}" />}</Field>
            </Form>
          )}
          {step.status}
        </Section>
      )}
    </Page>
  );
}

export function FacilitiesReports() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<Report>('GET', '/facilities/report'));
  return (
    <Page areaKey="facilities" kind="reports" title={t('reportsTitle', { area: t('nav.facilities') })}>
      <p className="muted">{t('sourceNote')}</p>
      <Async load={report}>{(r) => <>
        <Section title={t('verified')}><Table caption={t('verified')} head={[t('facCode'), t('status'), t('facExpiry')]} rows={(r.verified ?? []).map((v) => [v.officialCode, label(STATE_LABELS, v.state, lang), v.licenceExpiry])} /></Section>
        <Section title={t('expiringLicences')}><Table caption={t('expiringLicences')} head={[t('facCode'), t('facExpiry')]} rows={(r.licenceExpiringWithin60Days ?? []).map((v) => [v.officialCode, v.licenceExpiry])} /></Section>
      </>}</Async>
      {report.data && <ReportExport path="/foundation/facilities/report/export" filename="facilities-report.csv" />}
    </Page>
  );
}
