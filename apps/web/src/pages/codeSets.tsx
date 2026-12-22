import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, downloadCsv } from '../api';
import { Async, Field, FilterBar, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { HeldRows } from '../components/HeldRows';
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
const CODE_SET_FILTERS = { system: oneOf(SYSTEMS.map(([u]) => u)), status: oneOf(RELEASE_STATUSES) };
/** Server-side release filter query (system and status are filtered in SQL before the limit). */
export function releaseQuery(system: string, status: string): string {
  const qs = new URLSearchParams({ ...(system ? { system } : {}), ...(status ? { status } : {}) }).toString();
  return `/terminology/releases${qs ? `?${qs}` : ''}`;
}

export function CodeSetsWorkspace() {
  const { t, lang, can } = useSession();
  const [{ system, status }, setFilters] = useUrlFilters(CODE_SET_FILTERS);
  const releases = usePagedList<Release>(releaseQuery(system, status));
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
      {can('code-sets.import') && (
        <Section title={t('csImport')}>
          <Form busy={imp.busy} submitLabel={t('csImport')} onSubmit={doImport}>
            <Field label={t('csSystem')}>{(id) => <select id={id} value={f.system} onChange={set('system')}>{SYSTEMS.map(([u, n]) => <option key={u} value={u}>{n}</option>)}</select>}</Field>
            <Field label={t('csVersion')}>{(id) => <input id={id} value={f.version} onChange={set('version')} required />}</Field>
            <Field label={t('csLicence')}>{(id) => <input id={id} value={f.licence} onChange={set('licence')} required />}</Field>
            <Field label={t('csConcepts')}>{(id) => <textarea id={id} rows={5} value={f.concepts} onChange={set('concepts')} required placeholder={t('csConceptsExample')} />}</Field>
          </Form>
          {imp.status}
        </Section>
      )}
      <Section title={t('csReleases')}>
        <FilterBar>
          <Field label={t('csSystem')}>{(id) => <select id={id} value={system} onChange={(e) => setFilters({ system: e.target.value })}><option value="">{t('filterAll')}</option>{SYSTEMS.map(([u, n]) => <option key={u} value={u}>{n}</option>)}</select>}</Field>
          <Field label={t('status')}>{(id) => <select id={id} value={status} onChange={(e) => setFilters({ status: e.target.value })}><option value="">{t('filterAll')}</option>{RELEASE_STATUSES.map((s) => <option key={s} value={s}>{label(STATE_LABELS, s, lang)}</option>)}</select>}</Field>
        </FilterBar>
        <Async load={releases}>{(list) => list.length === 0 ? <p className="muted">{t('filterNoMatch')}</p> : (
        <Table paged caption={t('csReleases')} head={[t('csSystem'), t('csVersion'), t('csEdition'), t('status'), t('actions')]}
          rows={list.map((r) => [systemName(r.systemUri), r.version, editionName(r.edition, lang), <StatusBadge key="s" text={label(STATE_LABELS, r.status, lang)} tone={toneOf(r.status)} />,
            <Link key={r.releaseId} className="btn small" to={paths.record('codeSets', r.releaseId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={releases} count={releases.data?.length ?? 0} />
      </Section>
      <Section title={t('csLookup')}>
        <Form busy={look.busy} submitLabel={t('csLookup')} onSubmit={async () => { setFound(null); const c = await look.run(() => api<Concept[]>('GET', `/terminology/codes?system=${encodeURIComponent(lk.system)}&code=${encodeURIComponent(lk.code)}`)); if (c) setFound(c); }}>
          <Field label={t('csSystem')}>{(id) => <select id={id} value={lk.system} onChange={(e) => setLk({ ...lk, system: e.target.value })}>{SYSTEMS.map(([u, n]) => <option key={u} value={u}>{n}</option>)}</select>}</Field>
          <Field label={t('csCode')}>{(id) => <input id={id} value={lk.code} onChange={(e) => setLk({ ...lk, code: e.target.value })} required />}</Field>
        </Form>
        {look.status}
        {found && <Table caption={t('csLookup')} head={[t('csCode'), t('colDisplay'), t('csVersion')]} rows={found.map((c) => [c.code, c.display, c.version])} />}
      </Section>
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
  const exp = useAction();
  const post = async (path: string, body: unknown) => { await act.run(() => api('POST', path, body)); rel.reload(); impact.reload(); history.reload(); };
  return (
    <Page areaKey="codeSets" kind="record" title={t('recordTitle', { area: t('nav.codeSets') })} recordLabel={r ? `${systemName(r.systemUri)} ${r.version}` : undefined}>
      <Async load={rel}>{() => null}</Async>
      {r && (
        <Section title={`${systemName(r.systemUri)} ${r.version}`}>
          <dl className="facts">
            <dt>{t('csSystem')}</dt><dd>{systemName(r.systemUri)}</dd><dt>{t('csEdition')}</dt><dd>{editionName(r.edition, lang)}</dd><dt>{t('csLicence')}</dt><dd>{r.sourceLicence}</dd>
            <dt>{t('status')}</dt><dd><StatusBadge text={label(STATE_LABELS, r.status, lang)} tone={toneOf(r.status)} /></dd>
            <dt>{t('integrityDigest')}</dt><dd className="mono">{r.contentSha256}</dd>
          </dl>
        </Section>
      )}
      {r && <HeldRows<Concept> title={t('csHeld')} path={`/terminology/releases/${encodeURIComponent(r.releaseId)}/concepts`} head={[t('csHeldCode'), t('csHeldText'), t('csHeldLang')]} row={(c) => [c.code, c.display, c.language ?? '—']} />}
      <Section title={t('csImpact')}>
        <Async load={impact}>{(i) => <><p>{t('added')}: {(i.added ?? []).join(', ') || '–'}</p><p>{t('removed')}: {(i.removed ?? []).join(', ') || '–'}</p>
          <p>{t('displayChanged')}: {(i.displayChanged ?? []).join(', ') || '–'}</p><p>{t('unmappedCodes')}: {(i.unmappedCodes ?? []).join(', ') || '–'}</p></>}</Async>
        {can('code-sets.export') && <p>
          <button className="btn small" disabled={exp.busy} onClick={() => exp.run(() => downloadCsv(`/terminology/releases/${encodeURIComponent(id ?? '')}/impact/export`, 'code-set-release-impact.csv'))}>{t('downloadCsvLabel')}</button>
          {exp.status}
        </p>}
      </Section>
      {r && history.data && (history.data ?? []).length > 0 && (
        <Section title={t('csHistory')}>
          <Table caption={t('csHistory')} head={[t('when'), t('what'), t('grantApproval'), t('requestedBy')]}
            rows={(history.data ?? []).map((h) => [when(h.occurredAt, lang), h.action === 'ROLLBACK' ? t('csRollback') : t('csPublish'), h.approvalRef, h.actor])} />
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
    </Page>
  );
}

export function CodeSetsReports() {
  const { t, lang, can } = useSession();
  const releases = usePagedList<Release>('/terminology/releases');
  const exp = useAction();
  const canExport = can('code-sets.export');
  return (
    <Page areaKey="codeSets" kind="reports" title={t('reportsTitle', { area: t('nav.codeSets') })}>
      <p className="muted">{t('sourceNote')}</p>
      <Section title={t('csReleases')}>
        <Async load={releases}>{(list) => (
        <Table paged caption={t('csReleases')} head={[t('csSystem'), t('csVersion'), t('csEdition'), t('status'), t('sumCount'), t('integrityDigest'), ...(canExport ? [t('actions')] : [])]} numeric={[4]}
          rows={list.map((r) => [systemName(r.systemUri), r.version, editionName(r.edition, lang), label(STATE_LABELS, r.status, lang), String(r.conceptCount), <span className="mono" key="d">{r.contentSha256?.slice(0, 12)}…</span>,
            ...(canExport ? [<button key="x" type="button" className="btn small" disabled={exp.busy} aria-label={`${t('downloadCsvLabel')} ${systemName(r.systemUri)} ${r.version}`}
              onClick={() => exp.run(() => downloadCsv(`/terminology/releases/${encodeURIComponent(r.releaseId)}/impact/export`, `code-set-release-impact-${r.version}.csv`))}>{t('downloadCsvLabel')}</button>] : [])])} />
        )}</Async><Pager list={releases} count={releases.data?.length ?? 0} />
        {canExport && <p className="muted">{t('repExportHelp')}</p>}
        {exp.status}
      </Section>
    </Page>
  );
}
