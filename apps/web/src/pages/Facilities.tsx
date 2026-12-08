import { useState } from 'react';
import { api } from '../api';
import { Field, Form, PageHeader, Section, Table, uuid, useAction } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { label, STATE_LABELS } from '../labels';
import { useSession } from '../session';

interface Facility { facilityRef: string; revision: number; officialCode: string; state: string; licenceExpiry: string; geographyCode: string; eligibleForOfficialReports: boolean }
interface Report { verified: Facility[]; licenceExpiringWithin60Days: Facility[] }

export function Facilities() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<Report>('GET', '/facilities/report'));
  const submit = useAction(); const step = useAction(); const open = useAction();
  const [f, setF] = useState({ code: '', licence: '', expiry: '', area: '', rep: '' });
  const [ref, setRef] = useState('');
  const [current, setCurrent] = useState<Facility | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });

  const register = async () => {
    const v = await submit.run(() => api<Facility>('POST', '/facilities', {
      facilityRef: uuid(), revision: 1, officialCode: f.code, licenceRef: f.licence, licenceExpiry: f.expiry, geographyCode: f.area, representativeRef: f.rep,
    }));
    if (v) { setCurrent(v); setRef(v.facilityRef); } report.reload();
  };
  const find = async () => { const v = await open.run(() => api<Facility>('GET', `/facilities/${ref}`)); if (v) setCurrent(v); };
  const move = async (action: 'duplicate-resolution' | 'approval' | 'activation') => {
    const v = await step.run(() => api<Facility>('POST', `/facilities/${current!.facilityRef}/${action}`));
    if (v) setCurrent(v); report.reload();
  };

  return (
    <>
      <PageHeader title={t('nav.facilities')} description={t('desc.facilities')} />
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
      <Section title={t('facSearch')}>
        <Form busy={open.busy} submitLabel={t('open')} onSubmit={find}>
          <Field label={t('facReference')}>{(id) => <input id={id} value={ref} onChange={(e) => setRef(e.target.value)} required />}</Field>
        </Form>
        {open.status}
        {current && (
          <div aria-live="polite">
            <p><strong>{current.officialCode}</strong> · {label(STATE_LABELS, current.state, lang)} · {t('revision')} {current.revision} · {t('facArea')}: {current.geographyCode}</p>
            <p>{t('eligible')}: {current.eligibleForOfficialReports ? '✔' : '✖'}</p>
            <div className="row-actions">
              <button className="btn small" onClick={() => move('duplicate-resolution')}>{t('resolveDup')}</button>
              <button className="btn small" onClick={() => move('approval')}>{t('approve')}</button>
              <button className="btn small" onClick={() => move('activation')}>{t('activate')}</button>
            </div>
            {step.status}
          </div>
        )}
      </Section>
      {report.data && <>
        <Section title={t('verified')}><Table caption={t('verified')} head={[t('facCode'), t('status'), t('facExpiry')]} rows={report.data.verified.map((v) => [v.officialCode, label(STATE_LABELS, v.state, lang), v.licenceExpiry])} /></Section>
        <Section title={t('expiringLicences')}><Table caption={t('expiringLicences')} head={[t('facCode'), t('facExpiry')]} rows={report.data.licenceExpiringWithin60Days.map((v) => [v.officialCode, v.licenceExpiry])} /></Section>
      </>}
    </>
  );
}
