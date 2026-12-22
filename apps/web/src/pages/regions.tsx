import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, downloadCsv } from '../api';
import { Async, Field, FilterBar, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey } from '../components/ui';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { HeldRows } from '../components/HeldRows';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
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
const REGION_FILTERS = { status: oneOf(VERSION_STATUSES) };

/** Version list filter: status (kept in the address bar) and a free-text authority match (never in the address bar). */
export function filterVersions<V extends { status: string; authorityRef: string; countryCode: string }>(rows: V[], status: string, search: string): V[] {
  const q = search.trim().toLowerCase();
  return rows.filter((v) => (!status || v.status === status) && (!q || v.authorityRef.toLowerCase().includes(q) || v.countryCode.toLowerCase().includes(q)));
}

export function RegionsWorkspace() {
  const { t, lang, can, profile } = useSession();
  const [{ status }, setFilters] = useUrlFilters(REGION_FILTERS);
  const [search, setSearch] = useState('');
  const report = useLoad(() => api<Report>('GET', '/geography/report'));
  const imp = useAction(); const look = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ country: '', authority: '', effective: '', units: '' });
  const [asOf, setAsOf] = useState('');
  const exp = useAction();
  const [units, setUnits] = useState<Unit[]>([]);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const doImport = async () => {
    const versionId = key.forContent(f);
    const ok = await imp.run(() => api('POST', '/geography/versions', {
      versionId, countryCode: f.country || profile.countryCode, authorityRef: f.authority, effectiveFrom: f.effective,
      units: parseLines(f.units).map(([level, code, name, parentCode, validFrom, validTo]) => ({ level, code, name, parentCode: parentCode || null, validFrom: validFrom || f.effective, validTo: validTo || null })),
    }));
    if (ok !== undefined) key.done();
    report.reload();
  };
  return (
    <Page areaKey="regions" kind="workspace" title={t('nav.regions')} description={t('desc.regions')}>
      {can('administrative-areas.import') && (
        <Section title={t('regImport')}>
          <Form busy={imp.busy} submitLabel={t('regImport')} onSubmit={doImport}>
            <Field label={t('regCountry')}>{(id) => <input id={id} value={f.country || profile.countryCode} onChange={set('country')} required maxLength={2} />}</Field>
            <Field label={t('regAuthority')}>{(id) => <input id={id} value={f.authority} onChange={set('authority')} required />}</Field>
            <Field label={t('regEffective')}>{(id) => <input id={id} type="date" value={f.effective} onChange={set('effective')} required />}</Field>
            <Field label={t('regUnits')}>{(id) => <textarea id={id} rows={6} value={f.units} onChange={set('units')} required placeholder={t('regUnitsExample')} />}</Field>
          </Form>
          {imp.status}
        </Section>
      )}
      <Section title={t('versions')}>
        <FilterBar>
          <Field label={t('status')}>{(id) => <select id={id} value={status} onChange={(e) => setFilters({ status: e.target.value })}><option value="">{t('filterAll')}</option>{VERSION_STATUSES.map((s) => <option key={s} value={s}>{label(STATE_LABELS, s, lang)}</option>)}</select>}</Field>
          <Field label={t('regFilterSearch')}>{(id) => <input id={id} type="search" value={search} onChange={(e) => setSearch(e.target.value)} maxLength={120} />}</Field>
        </FilterBar>
        <Async load={report}>{(r) => filterVersions(r.versions ?? [], status, search).length === 0 ? <p className="muted">{t('filterNoMatch')}</p> : (
        <Table caption={t('versions')} head={[t('regAuthority'), t('regEffective'), t('status'), t('actions')]}
          rows={filterVersions(r.versions ?? [], status, search).map((v) => [v.authorityRef, v.effectiveFrom, <StatusBadge key="s" text={label(STATE_LABELS, v.status, lang)} tone={toneOf(v.status)} />,
            <Link key={v.versionId} className="btn small" to={paths.record('regions', v.versionId)}>{t('openRecord')}</Link>])} />
        )}</Async>
      </Section>
      <Section title={t('regAsOf')}>
        <Form busy={look.busy} submitLabel={t('regShow')} onSubmit={async () => { setUnits([]); const u = await look.run(() => api<Unit[]>('GET', `/geography/units?asOf=${encodeURIComponent(asOf)}`)); if (u) setUnits(u); }}>
          <Field label={t('regAsOf')}>{(id) => <input id={id} type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} required />}</Field>
        </Form>
        {look.status}
        {asOf && <button className="btn small" disabled={exp.busy} onClick={() => exp.run(() => downloadCsv(`/geography/units/export?asOf=${encodeURIComponent(asOf)}`, `geography-units-${asOf}.csv`))}>{t('downloadCsvLabel')}</button>}
        {exp.status}
        <Table caption={t('regAsOf')} head={[t('colLevel'), t('csCode'), t('colName'), t('colParent')]} rows={units.map((u) => [levelName(u.level, lang), u.code, u.name, u.parentCode ?? ''])} />
      </Section>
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
          <dl className="facts">
            <dt>{t('regAuthority')}</dt><dd>{v.authorityRef}</dd><dt>{t('regCountry')}</dt><dd>{v.countryCode}</dd>
            <dt>{t('regEffective')}</dt><dd>{v.effectiveFrom}</dd><dt>{t('status')}</dt><dd><StatusBadge text={label(STATE_LABELS, v.status, lang)} tone={toneOf(v.status)} /></dd>
          </dl>
        </Section>
      )}
      {v && <HeldRows<Unit> title={t('regHeld')} path={`/geography/versions/${encodeURIComponent(v.versionId)}/units`} head={[t('regUnitCode'), t('regUnitName'), t('regUnitLevel'), t('regUnitParent'), t('regUnitFrom'), t('regUnitTo')]}
        row={(u) => [u.code, u.name, levelName(u.level, lang), u.parentCode ?? '—', u.validFrom ?? '—', u.validTo ?? '—']} />}
      <Section title={t('regCompare')}>
        <Async load={diff}>{(d) => <><p>{t('added')}: {(d.added ?? []).join(', ') || '–'}</p><p>{t('removed')}: {(d.removed ?? []).join(', ') || '–'}</p><p>{t('changed')}: {(d.changed ?? []).join(', ') || '–'}</p></>}</Async>
      </Section>
      {v && v.status !== 'PUBLISHED' && can('administrative-areas.publish') && (
        <Section title={t('regPublish')}>
          <Form busy={pub.busy} submitLabel={t('regPublish')} onSubmit={async () => { await pub.run(() => api('POST', `/geography/versions/${encodeURIComponent(v.versionId)}/publication`, { approvalRef: approval })); ver.reload(); }}>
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
      <p className="muted">{t('sourceNote')}</p>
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

/** Governed export from the reports page: the audited CSV of the areas in force on a chosen date (the server gates and records it). */
function RegionsReportExport() {
  const { t } = useSession();
  const exp = useAction();
  const [asOf, setAsOf] = useState(new Date().toISOString().slice(0, 10));
  return (
    <Section title={t('repExportTitle')}>
      <p className="muted">{t('repExportHelp')}</p>
      <Form busy={exp.busy} submitLabel={t('downloadCsvLabel')} onSubmit={() => exp.run(() => downloadCsv(`/geography/units/export?asOf=${encodeURIComponent(asOf)}`, `geography-units-${asOf}.csv`))}>
        <Field label={t('regAsOf')}>{(id) => <input id={id} type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} required />}</Field>
      </Form>
      {exp.status}
    </Section>
  );
}
