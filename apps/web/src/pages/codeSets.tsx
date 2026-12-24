import { PeriodBar, usePeriod } from '../components/ReportPeriod';
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { DataExport } from '../components/DataExport';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { oneOf } from '../hooks/useUrlFilters';
import { HeldRows } from '../components/HeldRows';
import { Entry } from '../components/AreaBoard';
import { ChartCard, ChartRow, Mono } from '../components/OpsBoard';
import { personText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { dictionaries, type Key, type Lang } from '../i18n';

interface Release { releaseId: string; systemUri: string; version: string; edition: string; status: string; conceptCount: number; mappingCount: number; sourceLicence: string; contentSha256: string }
interface Impact { added: string[]; removed: string[]; displayChanged: string[]; unmappedCodes: string[] }
interface Concept { code: string; display: string; version: string; language?: string }

export const SYSTEMS: [string, string][] = [
  ['http://loinc.org', 'LOINC'], ['http://snomed.info/sct', 'SNOMED CT'], ['http://hl7.org/fhir/sid/icd-10', 'ICD-10 (WHO)'],
  ['http://hl7.org/fhir/sid/icd-10-cm', 'ICD-10-CM'], ['http://id.who.int/icd/release/11/mms', 'ICD-11'], ['http://www.nlm.nih.gov/research/umls/rxnorm', 'RxNorm'],
  ['http://www.whocc.no/atc', 'ATC'], ['http://hl7.org/fhir/sid/cvx', 'CVX'],
];
const systemName = (uri: string) => SYSTEMS.find(([u]) => u === uri)?.[1] ?? uri;
const editionName = (edition: string, lang: Lang): string => dictionaries[lang][`csed.${edition}` as Key] ?? edition;
const editionOf = (system: string) => (system.endsWith('/icd-10') ? 'WHO_ICD10' : system.endsWith('/icd-10-cm') ? 'ICD10_CM' : 'STANDARD');

interface Pointer { seq: number; action: string; releaseId: string; previousReleaseId: string | null; approvalRef: string; actor: string; occurredAt: string }

const RELEASE_STATUSES = ['ACTIVE', 'IMPORTED', 'SUPERSEDED'] as const;
const SYSTEM_FILTER = { system: oneOf(SYSTEMS.map(([u]) => u)) };
export function CodeSetsWorkspace() {
  const { t, lang, can } = useSession();
  const filters = useListFilters(RELEASE_STATUSES, SYSTEM_FILTER);
  const releases = usePagedList<Release>(`/terminology/releases${filters.query}`, 25);
  const imp = useAction(); const look = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ system: SYSTEMS[0][0], version: '', licence: '', concepts: '' });
  const [lk, setLk] = useState({ system: SYSTEMS[0][0], code: '' });
  const [found, setFound] = useState<Concept[] | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const doImport = async () => {
    const releaseId = key.forContent(f);
    const ok = await imp.run(() => api('POST', '/terminology/releases', {
      releaseId, systemUri: f.system, version: f.version, edition: editionOf(f.system), sourceLicence: f.licence,
      concepts: parseLines(f.concepts).map(([code, display, language]) => ({ code, display, language: language || 'en' })), mappings: [],
    }));
    if (ok !== undefined) key.done();
    releases.reload();
  };
  return (
    <Page areaKey="codeSets" kind="workspace" title={t('nav.codeSets')} description={t('desc.codeSets')}>
      {(releases.data?.length ?? 0) > 0 && <ChartRow>
        <ChartCard chart={{ title: t('opsCodesHeld'), rows: [...(releases.data ?? [])].sort((a, b) => b.conceptCount - a.conceptCount).map((r) => ({ label: `${systemName(r.systemUri)} ${r.version}`, value: r.conceptCount, tone: r.status === 'ACTIVE' ? 'ok' as const : undefined })) }} />
        <ChartCard chart={{ title: t('opsReleasesByState'), rows: RELEASE_STATUSES.map((x) => ({ label: label(STATE_LABELS, x, lang), value: (releases.data ?? []).filter((r) => r.status === x).length, tone: x === 'ACTIVE' ? 'ok' as const : x === 'IMPORTED' ? 'wait' as const : undefined })), note: releases.hasMore ? t('opsLoadedOnly', { n: releases.data?.length ?? 0 }) : undefined }} />
      </ChartRow>}
      <Section title={t('csReleases')}>
        <ListFilters filters={filters} statusText={(x) => label(STATE_LABELS, x, lang)} searchLabel={t('lfSearchRelease')} dateHint={t('lfDateImported')}>
          <Field label={t('csSystem')}>{(id) => <select id={id} value={filters.v.system} onChange={(e) => filters.set({ system: e.target.value })}><option value="">{t('filterAll')}</option>{SYSTEMS.map(([u, n]) => <option key={u} value={u}>{n}</option>)}</select>}</Field>
        </ListFilters>
        <Async load={releases}>{(list) => list.length === 0 ? <p className="muted">{t('filterNoMatch')}</p> : (
        <Table paged caption={t('csReleases')} head={[t('csSystem'), t('csVersion'), t('csEdition'), t('sumCount'), t('status'), t('actions')]} numeric={[3]}
          rows={list.map((r) => [systemName(r.systemUri), r.version, editionName(r.edition, lang), String(r.conceptCount), <StatusBadge key="s" text={label(STATE_LABELS, r.status, lang)} tone={toneOf(r.status)} />,
            <Link key={r.releaseId} className="btn small" to={paths.record('codeSets', r.releaseId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={releases} count={releases.data?.length ?? 0} />
      </Section>
      <Entry title={t('opsFindCode')}>
        <Form busy={look.busy} submitLabel={t('csLookup')} onSubmit={async () => { setFound(null); const c = await look.run(() => api<Concept[]>('GET', `/terminology/codes?system=${encodeURIComponent(lk.system)}&code=${encodeURIComponent(lk.code)}`)); if (c) setFound(c); }}>
          <Field label={t('csSystem')}>{(id) => <select id={id} value={lk.system} onChange={(e) => setLk({ ...lk, system: e.target.value })}>{SYSTEMS.map(([u, n]) => <option key={u} value={u}>{n}</option>)}</select>}</Field>
          <Field label={t('csCode')}>{(id) => <input id={id} value={lk.code} onChange={(e) => setLk({ ...lk, code: e.target.value })} required />}</Field>
        </Form>
        {look.status}
        {found && <Table caption={t('csLookup')} head={[t('csCode'), t('colDisplay'), t('csVersion')]} rows={found.map((c) => [c.code, c.display, c.version])} />}
      </Entry>
      {can('code-sets.import') && (
        <Entry title={t('opsNewRelease')} open={!can('code-sets.read')}>
          <Form busy={imp.busy} submitLabel={t('csImport')} onSubmit={doImport}>
            <Field label={t('csSystem')}>{(id) => <select id={id} value={f.system} onChange={set('system')}>{SYSTEMS.map(([u, n]) => <option key={u} value={u}>{n}</option>)}</select>}</Field>
            <Field label={t('csVersion')}>{(id) => <input id={id} value={f.version} onChange={set('version')} required />}</Field>
            <Field label={t('csLicence')}>{(id) => <input id={id} value={f.licence} onChange={set('licence')} required />}</Field>
            <Field label={t('csConcepts')}>{(id) => <textarea id={id} rows={5} value={f.concepts} onChange={set('concepts')} required placeholder={t('csConceptsExample')} />}</Field>
          </Form>
          {imp.status}
        </Entry>
      )}
    </Page>
  );
}

export function CodeSetsRecord({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rel = useLoad(() => api<Release>('GET', `/terminology/releases/${encodeURIComponent(id ?? '')}`), [id]);
  const impact = useLoad(() => api<Impact>('GET', `/terminology/releases/${encodeURIComponent(id ?? '')}/impact`), [id]);
  const act = useAction();
  const [approval, setApproval] = useState('');
  const r = rel.data;
  const history = useLoad(() => (r ? api<Pointer[]>('GET', `/terminology/history?system=${encodeURIComponent(r.systemUri)}`) : Promise.resolve([] as Pointer[])), [r?.systemUri]);
  const post = async (path: string, body: unknown) => { await act.run(() => api('POST', path, body)); rel.reload(); impact.reload(); history.reload(); };
  return (
    <Page areaKey="codeSets" kind="record" title={t('recordTitle', { area: t('nav.codeSets') })} recordLabel={r ? `${systemName(r.systemUri)} ${r.version}` : undefined}>
      <Async load={rel}>{() => null}</Async>
      {r && (
        <Section title={`${systemName(r.systemUri)} ${r.version}`}>
          <dl className="facts across">
            <div><dt>{t('csSystem')}</dt><dd>{systemName(r.systemUri)}</dd></div><div><dt>{t('csEdition')}</dt><dd>{editionName(r.edition, lang)}</dd></div><div><dt>{t('csLicence')}</dt><dd>{readable(r.sourceLicence)}</dd></div>
            <div><dt>{t('status')}</dt><dd><StatusBadge text={label(STATE_LABELS, r.status, lang)} tone={toneOf(r.status)} /></dd></div>
            <div><dt>{t('integrityDigest')}</dt><dd><Mono>{r.contentSha256}</Mono></dd></div>
          </dl>
        </Section>
      )}
      {r && can('code-sets.publish') && (
        <Section title={t('csPublish')}>
          <Field label={t('grantApproval')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>
          {!approval && <p className="muted">{t('decisionNeedsRef')}</p>}
          <div className="row-actions">
            {r.status === 'IMPORTED' && <button className="btn primary" disabled={!approval || act.busy} onClick={() => post(`/terminology/releases/${encodeURIComponent(r.releaseId)}/publication`, { approvalRef: approval })}>{t('csPublish')}</button>}
            {r.status === 'ACTIVE' && <ConfirmButton className="btn" label={t('csRollback')} disabled={!approval || act.busy} onConfirm={() => post('/terminology/rollbacks', { systemUri: r.systemUri, approvalRef: approval })} />}
          </div>
          {act.status}
        </Section>
      )}
      {r && <HeldRows<Concept> title={t('csHeld')} path={`/terminology/releases/${encodeURIComponent(r.releaseId)}/concepts`} head={[t('csHeldCode'), t('csHeldText'), t('csHeldLang')]} row={(c) => [c.code, c.display, c.language ?? '—']} />}
      <Section title={t('csImpact')}>
        <Async load={impact}>{(i) => <><p>{t('added')}: {(i.added ?? []).join(', ') || '–'}</p><p>{t('removed')}: {(i.removed ?? []).join(', ') || '–'}</p>
          <p>{t('displayChanged')}: {(i.displayChanged ?? []).join(', ') || '–'}</p><p>{t('unmappedCodes')}: {(i.unmappedCodes ?? []).join(', ') || '–'}</p></>}</Async>
        {can('code-sets.export') && can('code-sets.report.read') && <p><Link className="btn small" to={paths.reports('codeSets')}>{t('dxGo')}</Link></p>}
      </Section>
      {r && history.data && (history.data ?? []).length > 0 && (
        <Section title={t('csHistory')}>
          <Table caption={t('csHistory')} head={[t('when'), t('what'), t('grantApproval'), t('requestedBy')]}
            rows={(history.data ?? []).map((h) => [when(h.occurredAt, lang), h.action === 'ROLLBACK' ? t('csRollback') : t('csPublish'), h.approvalRef, personText(h.actor)])} />
        </Section>
      )}
    </Page>
  );
}

export function CodeSetsReports() {
  const { t, lang, can } = useSession();
  const period = usePeriod();
  const releases = usePagedList<Release>(`/terminology/releases${period.query}`);
  const [release, setRelease] = useState('');
  const named = (r: Release) => `${systemName(r.systemUri)} ${r.version}`;
  return (
    <Page areaKey="codeSets" kind="reports" title={t('reportsTitle', { area: t('nav.codeSets') })}>
      <p className="muted">{t('sourceNote')}</p>
      <PeriodBar period={period} hint="repHintCodes" />
      <Section title={t('csReleases')}>
        <Async load={releases}>{(list) => (
        <Table paged caption={t('csReleases')} head={[t('csSystem'), t('csVersion'), t('csEdition'), t('status'), t('sumCount'), t('integrityDigest')]} numeric={[4]}
          rows={list.map((r) => [systemName(r.systemUri), r.version, editionName(r.edition, lang), label(STATE_LABELS, r.status, lang), String(r.conceptCount), <span className="mono" key="d">{r.contentSha256?.slice(0, 12)}…</span>])} />
        )}</Async><Pager list={releases} count={releases.data?.length ?? 0} />
      </Section>
      <DataExport kind="CODE_SETS" canRequest={can('code-sets.export')} canDecide={can('code-sets.publish')} selection={release ? { releaseId: release } : null}
        named={(ref) => { const r = (releases.data ?? []).find((x) => x.releaseId === ref); return r && named(r); }}>
        <Field label={t('dxRelease')}>{(id) => <select id={id} value={release} onChange={(e) => setRelease(e.target.value)} required><option value="">–</option>{(releases.data ?? []).map((r) => <option key={r.releaseId} value={r.releaseId}>{named(r)}</option>)}</select>}</Field>
      </DataExport>
    </Page>
  );
}
