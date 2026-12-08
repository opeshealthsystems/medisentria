import { useState } from 'react';
import { api } from '../api';
import { Field, Form, PageHeader, Section, Table, uuid, useAction } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { label, parseLines, STATE_LABELS } from '../labels';
import { useSession } from '../session';

interface Version { versionId: string; countryCode: string; authorityRef: string; effectiveFrom: string; status: string; unitCount: number }
interface Report { versions: Version[]; unmappedFacilities: number }
interface Unit { level: string; code: string; name: string; parentCode: string | null }
interface Comparison { added: string[]; removed: string[]; changed: string[] }

export function Regions() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<Report>('GET', '/geography/report'));
  const imp = useAction(); const pub = useAction(); const cmp = useAction(); const look = useAction();
  const [f, setF] = useState({ country: 'CM', authority: '', effective: '', units: '' });
  const [approval, setApproval] = useState('');
  const [asOf, setAsOf] = useState('');
  const [units, setUnits] = useState<Unit[]>([]);
  const [diff, setDiff] = useState<Comparison | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });

  const doImport = async () => {
    await imp.run(() => api('POST', '/geography/versions', {
      versionId: uuid(), countryCode: f.country, authorityRef: f.authority, effectiveFrom: f.effective,
      units: parseLines(f.units).map(([level, code, name, parentCode, validFrom, validTo]) => ({ level, code, name, parentCode: parentCode || null, validFrom: validFrom || f.effective, validTo: validTo || null })),
    }));
    report.reload();
  };

  return (
    <>
      <PageHeader title={t('nav.regions')} description={t('desc.regions')} />
      <Section title={t('regImport')}>
        <Form busy={imp.busy} submitLabel={t('regImport')} onSubmit={doImport}>
          <Field label={t('regCountry')}>{(id) => <input id={id} value={f.country} onChange={set('country')} required maxLength={2} />}</Field>
          <Field label={t('regAuthority')}>{(id) => <input id={id} value={f.authority} onChange={set('authority')} required />}</Field>
          <Field label={t('regEffective')}>{(id) => <input id={id} type="date" value={f.effective} onChange={set('effective')} required />}</Field>
          <Field label={t('regUnits')}>{(id) => <textarea id={id} rows={6} value={f.units} onChange={set('units')} required placeholder="REGION, CE, Centre, , 2020-01-01" />}</Field>
        </Form>
        {imp.status}
      </Section>
      <Section title={t('versions')}>
        <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>
        {pub.status}{cmp.status}
        <Table caption={t('versions')} head={[t('regAuthority'), t('regEffective'), t('status'), t('actions')]}
          rows={(report.data?.versions ?? []).map((v) => [v.authorityRef, v.effectiveFrom, label(STATE_LABELS, v.status, lang),
            <span className="row-actions" key={v.versionId}>
              <button className="btn small" onClick={async () => { const c = await cmp.run(() => api<Comparison>('GET', `/geography/versions/${v.versionId}/comparison`)); if (c) setDiff(c); }}>{t('regCompare')}</button>
              {v.status !== 'PUBLISHED' && <button className="btn small" disabled={!approval} onClick={async () => { await pub.run(() => api('POST', `/geography/versions/${v.versionId}/publication`, { approvalRef: approval })); report.reload(); }}>{t('regPublish')}</button>}
            </span>])} />
        {diff && <div aria-live="polite"><p>{t('added')}: {diff.added.join(', ') || '–'}</p><p>{t('removed')}: {diff.removed.join(', ') || '–'}</p><p>{t('changed')}: {diff.changed.join(', ') || '–'}</p></div>}
        {report.data && <p className="muted">{t('unmapped')}: {report.data.unmappedFacilities}</p>}
      </Section>
      <Section title={t('regAsOf')}>
        <Form busy={look.busy} submitLabel={t('regShow')} onSubmit={async () => { const u = await look.run(() => api<Unit[]>('GET', `/geography/units?asOf=${encodeURIComponent(asOf)}`)); if (u) setUnits(u); }}>
          <Field label={t('regAsOf')}>{(id) => <input id={id} type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} required />}</Field>
        </Form>
        {look.status}
        <Table caption={t('regAsOf')} head={['Level', t('csCode'), 'Name', 'Parent']} rows={units.map((u) => [u.level, u.code, u.name, u.parentCode ?? ''])} />
      </Section>
    </>
  );
}
