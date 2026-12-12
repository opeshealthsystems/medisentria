import { useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { api, downloadCsv } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';

interface Facility { facilityRef: string; revision: number; officialCode: string; state: string; licenceExpiry: string; geographyCode: string; eligibleForOfficialReports: boolean }
interface Report { verified: Facility[]; licenceExpiringWithin60Days: Facility[] }

export function FacilitiesWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const submit = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ code: '', licence: '', expiry: '', area: '', rep: '' });
  const [ref, setRef] = useState('');
  const report = useLoad(() => api<Report>('GET', '/facilities/report'));
  const [stateFilter, setStateFilter] = useState('');
  const list = useLoad(() => api<Facility[]>('GET', `/facilities${stateFilter ? `?state=${encodeURIComponent(stateFilter)}` : ''}`), [stateFilter]);
  const exp = useAction();
  const [exported, setExported] = useState(false);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const register = async () => {
    const facilityRef = key.forContent(f);
    const v = await submit.run(() => api<Facility>('POST', '/facilities', { facilityRef, revision: 1, officialCode: f.code, licenceRef: f.licence, licenceExpiry: f.expiry, geographyCode: f.area, representativeRef: f.rep }));
    if (v) { key.done(); nav(paths.record('facilities', v.facilityRef)); }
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
        </Section>
      )}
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
            <Table caption={t('facRegisterList')} head={[t('facCode'), t('status'), t('facArea'), t('facExpiry'), t('actions')]}
              rows={(Array.isArray(rows) ? rows : []).map((v) => [v.officialCode, <StatusBadge key="s" text={label(STATE_LABELS, v.state, lang)} tone={toneOf(v.state)} />, v.geographyCode, v.licenceExpiry,
                <Link key={v.facilityRef} className="btn small" to={paths.record('facilities', v.facilityRef)}>{t('openRecord')}</Link>])} />
          )}</Async>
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
  const move = async (action: 'duplicate-resolution' | 'approval' | 'activation' | 'suspension') => {
    const r = await step.run(() => api<Facility>('POST', `/facilities/${encodeURIComponent(id ?? '')}/${action}`, action === 'suspension' ? { reasonCode: reason } : undefined));
    if (r) setCurrent(r);
  };
  return (
    <Page areaKey="facilities" kind="record" title={t('recordTitle', { area: t('nav.facilities') })} recordLabel={v?.officialCode}>
      {f.error && <div role="alert" className="notice error">{f.error} <button className="btn small" onClick={f.reload}>{t('retry')}</button></div>}
      {f.loading && <p className="muted" role="status">{t('loading')}</p>}
      {v && (
        <Section title={v.officialCode}>
          <dl className="facts">
            <dt>{t('facCode')}</dt><dd>{v.officialCode}</dd><dt>{t('status')}</dt><dd><StatusBadge text={label(STATE_LABELS, v.state, lang)} tone={toneOf(v.state)} /></dd>
            <dt>{t('revision')}</dt><dd>{v.revision}</dd><dt>{t('facArea')}</dt><dd>{v.geographyCode}</dd><dt>{t('facExpiry')}</dt><dd>{v.licenceExpiry}</dd>
            <dt>{t('eligible')}</dt><dd>{v.eligibleForOfficialReports ? '✔' : '✖'}</dd>
          </dl>
          {can('facilities.review') && (
            <div className="row-actions" aria-live="polite">
              <button className="btn small" disabled={step.busy} onClick={() => move('duplicate-resolution')}>{t('resolveDup')}</button>
              <button className="btn small" disabled={step.busy} onClick={() => move('approval')}>{t('approve')}</button>
              <button className="btn small" disabled={step.busy} onClick={() => move('activation')}>{t('activate')}</button>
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
    </Page>
  );
}
