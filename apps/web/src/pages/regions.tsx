import { PeriodBar, usePeriod } from '../components/ReportPeriod';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Pager, Section, StatusBadge, Table, toneOf, useAction, useRequestKey } from '../components/ui';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { usePagedList } from '../components/usePagedList';
import { DataExport } from '../components/DataExport';
import { HeldRows } from '../components/HeldRows';
import { Entry } from '../components/AreaBoard';
import { ReportBoard } from '../components/OpsBoard';
import { dayText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { today } from '../format';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { dictionaries, type Key, type Lang } from '../i18n';

interface Version { versionId: string; countryCode: string; authorityRef: string; effectiveFrom: string; status: string; unitCount: number }
interface Report { versions: Version[]; unmappedFacilities: number; unmappedFacilityRefs: string[] }
interface Unit { level: string; code: string; name: string; parentCode: string | null; validFrom?: string | null; validTo?: string | null }
interface Comparison { added: string[]; removed: string[]; changed: string[] }

const levelName = (level: string, lang: Lang): string => dictionaries[lang][`maplevel.${level}` as Key] ?? level;

const VERSION_STATUSES = ['DRAFT', 'PUBLISHED'] as const;

export function RegionsWorkspace() {
  const { t, lang, can, profile } = useSession();
  const filters = useListFilters(VERSION_STATUSES);
  const versions = usePagedList<Version>(`/geography/versions${filters.query}`, 15);
  const imp = useAction(); const look = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ country: '', authority: '', effective: '', units: '' });
  const [asOf, setAsOf] = useState('');
  const [units, setUnits] = useState<Unit[]>([]);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const doImport = async () => {
    const versionId = key.forContent(f);
    const ok = await imp.run(() => api('POST', '/geography/versions', {
      versionId, countryCode: f.country || profile.countryCode, authorityRef: f.authority, effectiveFrom: f.effective,
      units: parseLines(f.units).map(([level, code, name, parentCode, validFrom, validTo]) => ({ level, code, name, parentCode: parentCode || null, validFrom: validFrom || f.effective, validTo: validTo || null })),
    }));
    if (ok !== undefined) key.done();
    versions.reload();
  };
  return (
    <Page areaKey="regions" kind="workspace" title={t('nav.regions')} description={t('desc.regions')}>
      <ReportBoard<Report> areaKey="regions" charts={(r) => [{ title: t('opsUnitsByVersion'), rows: (r.versions ?? []).map((v) => ({ label: `${readable(v.authorityRef)} · ${dayText(v.effectiveFrom, lang)}`, value: v.unitCount, tone: v.status === 'PUBLISHED' ? 'ok' as const : undefined })) }]} />
      <Section title={t('versions')}>
        <ListFilters filters={filters} statusText={(x) => label(STATE_LABELS, x, lang)} searchLabel={t('regFilterSearch')} dateHint={t('lfDateEffective')} />
        <Async load={versions}>{(rows) => rows.length === 0 ? <p className="muted">{t(filters.active ? 'filterNoMatch' : 'none')}</p> : (
          <Table paged caption={t('versions')} head={[t('regAuthority'), t('regEffective'), t('status'), t('actions')]}
            rows={rows.map((v) => [<span key="a" title={v.authorityRef}>{readable(v.authorityRef)}</span>, dayText(v.effectiveFrom, lang), <StatusBadge key="s" text={label(STATE_LABELS, v.status, lang)} tone={toneOf(v.status)} />,
              <Link key={v.versionId} className="btn small" to={paths.record('regions', v.versionId)}>{t('openRecord')}</Link>])} />
        )}</Async>
        <Pager list={versions} count={versions.data?.length ?? 0} />
      </Section>
      <Section title={t('regAsOf')}>
        <Form busy={look.busy} submitLabel={t('regShow')} onSubmit={async () => { setUnits([]); const u = await look.run(() => api<Unit[]>('GET', `/geography/units?asOf=${encodeURIComponent(asOf)}`)); if (u) setUnits(u); }}>
          <Field label={t('regAsOf')}>{(id) => <input id={id} type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} required />}</Field>
        </Form>
        {look.status}
        {can('administrative-areas.report.read') && <p><Link className="btn small" to={paths.reports('regions')}>{t('dxGo')}</Link></p>}
        {units.length > 0 && <Table caption={t('regAsOf')} head={[t('colLevel'), t('csCode'), t('colName'), t('colParent')]} rows={units.map((u) => [levelName(u.level, lang), u.code, u.name, u.parentCode ?? ''])} />}
      </Section>
      {can('administrative-areas.import') && (
        <Entry title={t('opsNewVersion')} open={!can('administrative-areas.read')}>
          <Form busy={imp.busy} submitLabel={t('regImport')} onSubmit={doImport}>
            <Field label={t('regCountry')}>{(id) => <input id={id} value={f.country || profile.countryCode} onChange={set('country')} required maxLength={2} />}</Field>
            <Field label={t('regAuthority')}>{(id) => <input id={id} value={f.authority} onChange={set('authority')} required />}</Field>
            <Field label={t('regEffective')}>{(id) => <input id={id} type="date" value={f.effective} onChange={set('effective')} required />}</Field>
            <Field label={t('regUnits')}>{(id) => <textarea id={id} rows={6} value={f.units} onChange={set('units')} required placeholder={t('regUnitsExample')} />}</Field>
          </Form>
          {imp.status}
        </Entry>
      )}
    </Page>
  );
}

export function RegionsRecord({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const ver = useLoad(() => api<Version>('GET', `/geography/versions/${encodeURIComponent(id ?? '')}`), [id]);
  const diff = useLoad(() => api<Comparison>('GET', `/geography/versions/${encodeURIComponent(id ?? '')}/comparison`), [id]);
  const pub = useAction();
  const [approval, setApproval] = useState('');
  const v = ver.data;
  return (
    <Page areaKey="regions" kind="record" title={t('recordTitle', { area: t('nav.regions') })} recordLabel={v?.authorityRef}>
      <Async load={ver}>{() => null}</Async>
      {v && (
        <Section title={t('versions')}>
          <dl className="facts across">
            <div><dt>{t('regAuthority')}</dt><dd>{readable(v.authorityRef)}</dd></div><div><dt>{t('regCountry')}</dt><dd>{v.countryCode}</dd></div>
            <div><dt>{t('regEffective')}</dt><dd>{dayText(v.effectiveFrom, lang)}</dd></div><div><dt>{t('status')}</dt><dd><StatusBadge text={label(STATE_LABELS, v.status, lang)} tone={toneOf(v.status)} /></dd></div>
          </dl>
        </Section>
      )}
      {v && v.status !== 'PUBLISHED' && can('administrative-areas.publish') && (
        <Section title={t('regPublish')}>
          <Form busy={pub.busy} submitLabel={t('regPublish')} onSubmit={async () => { await pub.run(() => api('POST', `/geography/versions/${encodeURIComponent(v.versionId)}/publication`, { approvalRef: approval })); ver.reload(); }}>
            <Field label={t('grantApproval')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} required />}</Field>
          </Form>
          {pub.status}
        </Section>
      )}
      {v && <HeldRows<Unit> title={t('regHeld')} path={`/geography/versions/${encodeURIComponent(v.versionId)}/units`} head={[t('regUnitCode'), t('regUnitName'), t('regUnitLevel'), t('regUnitParent'), t('regUnitFrom'), t('regUnitTo')]}
        row={(u) => [u.code, u.name, levelName(u.level, lang), u.parentCode ?? '—', u.validFrom ?? '—', u.validTo ?? '—']} />}
      <Section title={t('regCompare')}>
        <Async load={diff}>{(d) => <><p>{t('added')}: {(d.added ?? []).join(', ') || '–'}</p><p>{t('removed')}: {(d.removed ?? []).join(', ') || '–'}</p><p>{t('changed')}: {(d.changed ?? []).join(', ') || '–'}</p></>}</Async>
      </Section>
    </Page>
  );
}

export function RegionsReports() {
  const { t, lang } = useSession();
  const period = usePeriod();
  const report = useLoad(() => api<Report>('GET', `/geography/report${period.query}`), [period.query]);
  return (
    <Page areaKey="regions" kind="reports" title={t('reportsTitle', { area: t('nav.regions') })}>
      <p className="muted">{t('sourceNote')}</p>
      <PeriodBar period={period} hint="repHintAreas" />
      <Async load={report}>{(r) => <>
        <Section title={t('versions')}><Table caption={t('versions')} head={[t('regAuthority'), t('regEffective'), t('status'), t('sumCount')]} numeric={[3]}
          rows={(r.versions ?? []).map((v) => [v.authorityRef, v.effectiveFrom, label(STATE_LABELS, v.status, lang), String(v.unitCount)])} /></Section>
        <Section title={t('unmapped')}><p><strong>{r.unmappedFacilities}</strong></p>
          {(r.unmappedFacilityRefs ?? []).length > 0 && <ul>{(r.unmappedFacilityRefs ?? []).map((f) => <li key={f}><Link to={paths.record('facilities', f)}>{f}</Link></li>)}</ul>}</Section>
      </>}</Async>
      <RegionsReportExport />
    </Page>
  );
}

function RegionsReportExport() {
  const { t, can } = useSession();
  const [asOf, setAsOf] = useState(today());
  return (
    <DataExport kind="ADMINISTRATIVE_AREAS" canRequest={can('administrative-areas.read')} canDecide={can('administrative-areas.publish')} selection={asOf ? { asOf } : null}>
      <Field label={t('regAsOf')}>{(id) => <input id={id} type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} required />}</Field>
    </DataExport>
  );
}
