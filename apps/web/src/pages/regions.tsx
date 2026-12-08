import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Field, Form, Section, StatusBadge, Table, toneOf, uuid, useAction } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';

interface Version { versionId: string; countryCode: string; authorityRef: string; effectiveFrom: string; status: string; unitCount: number }
interface Report { versions: Version[]; unmappedFacilities: number; unmappedFacilityRefs: string[] }
interface Unit { level: string; code: string; name: string; parentCode: string | null }
interface Comparison { added: string[]; removed: string[]; changed: string[] }

export function RegionsWorkspace() {
  const { t, lang, can } = useSession();
  const report = useLoad(() => api<Report>('GET', '/geography/report'));
  const imp = useAction(); const look = useAction();
  const [f, setF] = useState({ country: 'CM', authority: '', effective: '', units: '' });
  const [asOf, setAsOf] = useState('');
  const [units, setUnits] = useState<Unit[]>([]);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const doImport = async () => {
    await imp.run(() => api('POST', '/geography/versions', {
      versionId: uuid(), countryCode: f.country, authorityRef: f.authority, effectiveFrom: f.effective,
      units: parseLines(f.units).map(([level, code, name, parentCode, validFrom, validTo]) => ({ level, code, name, parentCode: parentCode || null, validFrom: validFrom || f.effective, validTo: validTo || null })),
    }));
    report.reload();
  };
  return (
    <Page areaKey="regions" kind="workspace" title={t('nav.regions')} description={t('desc.regions')}>
      {can('administrative-areas.import') && (
        <Section title={t('regImport')}>
          <Form busy={imp.busy} submitLabel={t('regImport')} onSubmit={doImport}>
            <Field label={t('regCountry')}>{(id) => <input id={id} value={f.country} onChange={set('country')} required maxLength={2} />}</Field>
            <Field label={t('regAuthority')}>{(id) => <input id={id} value={f.authority} onChange={set('authority')} required />}</Field>
            <Field label={t('regEffective')}>{(id) => <input id={id} type="date" value={f.effective} onChange={set('effective')} required />}</Field>
            <Field label={t('regUnits')}>{(id) => <textarea id={id} rows={6} value={f.units} onChange={set('units')} required placeholder="REGION, CE, Centre, , 2020-01-01" />}</Field>
          </Form>
          {imp.status}
        </Section>
      )}
      <Section title={t('versions')}>
        {report.error && <p role="alert">{report.error}</p>}
        <Table caption={t('versions')} head={[t('regAuthority'), t('regEffective'), t('status'), t('actions')]}
          rows={(report.data?.versions ?? []).map((v) => [v.authorityRef, v.effectiveFrom, <StatusBadge key="s" text={label(STATE_LABELS, v.status, lang)} tone={toneOf(v.status)} />,
            <Link key={v.versionId} className="btn small" to={paths.record('regions', v.versionId)}>{t('openRecord')}</Link>])} />
      </Section>
      <Section title={t('regAsOf')}>
        <Form busy={look.busy} submitLabel={t('regShow')} onSubmit={async () => { const u = await look.run(() => api<Unit[]>('GET', `/geography/units?asOf=${encodeURIComponent(asOf)}`)); if (u) setUnits(u); }}>
          <Field label={t('regAsOf')}>{(id) => <input id={id} type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} required />}</Field>
        </Form>
        {look.status}
        <Table caption={t('regAsOf')} head={['Level', t('csCode'), 'Name', 'Parent']} rows={units.map((u) => [u.level, u.code, u.name, u.parentCode ?? ''])} />
      </Section>
    </Page>
  );
}

export function RegionsRecord({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const report = useLoad(() => api<Report>('GET', '/geography/report'));
  const diff = useLoad(() => api<Comparison>('GET', `/geography/versions/${encodeURIComponent(id ?? '')}/comparison`), [id]);
  const pub = useAction();
  const [approval, setApproval] = useState('');
  const v = report.data?.versions.find((x) => x.versionId === id);
  return (
    <Page areaKey="regions" kind="record" title={t('recordTitle', { area: t('nav.regions') })} recordLabel={v?.authorityRef}>
      {report.data && !v && <p role="alert">{t('recordMissing')}</p>}
      {v && (
        <Section title={t('versions')}>
          <dl className="facts">
            <dt>{t('regAuthority')}</dt><dd>{v.authorityRef}</dd><dt>{t('regCountry')}</dt><dd>{v.countryCode}</dd>
            <dt>{t('regEffective')}</dt><dd>{v.effectiveFrom}</dd><dt>{t('status')}</dt><dd><StatusBadge text={label(STATE_LABELS, v.status, lang)} tone={toneOf(v.status)} /></dd>
          </dl>
        </Section>
      )}
      <Section title={t('regCompare')}>
        {diff.error ? <p role="alert">{diff.error}</p> : diff.data && <><p>{t('added')}: {diff.data.added.join(', ') || '–'}</p><p>{t('removed')}: {diff.data.removed.join(', ') || '–'}</p><p>{t('changed')}: {diff.data.changed.join(', ') || '–'}</p></>}
      </Section>
      {v && v.status !== 'PUBLISHED' && can('administrative-areas.publish') && (
        <Section title={t('regPublish')}>
          <Form busy={pub.busy} submitLabel={t('regPublish')} onSubmit={async () => { await pub.run(() => api('POST', `/geography/versions/${encodeURIComponent(v.versionId)}/publication`, { approvalRef: approval })); report.reload(); }}>
            <Field label={t('grantApproval')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} required />}</Field>
          </Form>
          {pub.status}
        </Section>
      )}
    </Page>
  );
}

export function RegionsReports() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<Report>('GET', '/geography/report'));
  return (
    <Page areaKey="regions" kind="reports" title={t('reportsTitle', { area: t('nav.regions') })}>
      {report.error && <p role="alert">{report.error}</p>}
      <p className="muted">{t('sourceNote')}</p>
      {report.data && <>
        <Section title={t('versions')}><Table caption={t('versions')} head={[t('regAuthority'), t('regEffective'), t('status'), '#']}
          rows={report.data.versions.map((v) => [v.authorityRef, v.effectiveFrom, label(STATE_LABELS, v.status, lang), String(v.unitCount)])} /></Section>
        <Section title={t('unmapped')}><p><strong>{report.data.unmappedFacilities}</strong></p></Section>
      </>}
    </Page>
  );
}
