import { PeriodBar, usePeriod } from '../components/ReportPeriod';
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, apiText } from '../api';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { DataExport } from '../components/DataExport';
import { Async, Field, Form, Notice, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { oneOf } from '../hooks/useUrlFilters';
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

interface Signature { mode: 'OFF' | 'PLATFORM' | 'EXTERNAL'; trustedKeyId: string | null; keyId: string | null; signature: string | null; signedBy: string | null; signedAt: string | null; result: 'VALID' | 'NOT_SIGNED' | 'INVALID' | 'CONTENT_CHANGED' | 'EARLIER_KEY' | null }
/** A signature file as base64 text: openssl writes bytes, some signing devices write base64 already. */
export function signatureText(bytes: Uint8Array): string {
  const plain = String.fromCharCode(...bytes);
  return /^[A-Za-z0-9+/=\s]+$/.test(plain) ? plain.replace(/\s+/g, '') : btoa(plain);
}

function ReleaseSignature({ release, sig, reload }: { release: Release; sig: Signature; reload: () => void }) {
  const { t, lang, can } = useSession(), check = useAction(), step = useAction();
  const [result, setResult] = useState<Signature['result']>(null), [file, setFile] = useState<File | null>(null);
  const path = `/terminology/releases/${encodeURIComponent(release.releaseId)}`, current = !!sig.keyId && sig.keyId === sig.trustedKeyId, publisher = can('code-sets.publish');
  const send = async (signature: string | null) => { if (await step.run(() => api<Signature>('POST', `${path}/signature`, { signature }))) { setResult(null); setFile(null); reload(); } };
  const download = async () => {
    const text = await step.run(() => apiText(`/foundation${path}/statement`)); if (text === undefined) return;
    const url = URL.createObjectURL(new Blob([text], { type: 'text/plain' })), a = document.createElement('a'); a.href = url; a.download = `code-set-${release.releaseId}.txt`; a.click(); URL.revokeObjectURL(url);
  };
  return (
    <Section title={t('csSig')}>
      <p className="muted">{t(sig.mode === 'PLATFORM' ? 'csSigPlatform' : sig.mode === 'EXTERNAL' ? 'csSigExternal' : 'csSigOff')}</p>
      <dl className="facts">
        <dt>{t('status')}</dt><dd><StatusBadge text={t(sig.keyId ? 'csSigYes' : 'csSigNone')} tone={sig.keyId ? 'info' : 'neutral'} /></dd>
        {sig.keyId && <><dt>{t('csSigKey')}</dt><dd className="mono">{sig.keyId}</dd><dt>{t('csSigWhen')}</dt><dd>{sig.signedAt && when(sig.signedAt, lang)}</dd><dt>{t('csSigBy')}</dt><dd>{sig.signedBy}</dd><dt>{t('csSigValue')}</dt><dd className="mono">{sig.signature}</dd></>}
        {sig.trustedKeyId && !current && <><dt>{t('csSigTrusted')}</dt><dd className="mono">{sig.trustedKeyId}</dd></>}
      </dl>
      {sig.keyId && sig.trustedKeyId && !current && <p>{t('csSigEarlier')}</p>}
      <div className="row-actions">
        {sig.keyId && <button type="button" className="btn" disabled={check.busy} onClick={async () => { setResult(null); const v = await check.run(() => api<Signature>('POST', `${path}/signature/verification`)); if (v) setResult(v.result); }}>{t('csSigVerify')}</button>}
        {(sig.keyId || sig.mode === 'EXTERNAL') && <button type="button" className="btn" disabled={step.busy} onClick={() => void download()}>{t('csSigFile')}</button>}
        {sig.mode === 'PLATFORM' && publisher && !current && release.status !== 'IMPORTED' && <button type="button" className="btn" disabled={step.busy} onClick={() => void send(null)}>{t('csSigNow')}</button>}
      </div>
      {result ? <Notice kind={result === 'VALID' ? 'success' : result === 'INVALID' || result === 'CONTENT_CHANGED' ? 'error' : 'warning'}>{t(`csSigRes.${result}`)}</Notice> : check.status}
      {sig.mode === 'EXTERNAL' && publisher && !current && (
        <Form busy={step.busy} submitLabel={t('csSigAdd')} onSubmit={async () => { if (file) await send(signatureText(new Uint8Array(await file.arrayBuffer()))); }}>
          <Field label={t('csSigUpload')} hint={t('csSigUploadHint')}>{(id) => <input id={id} type="file" required onChange={(e) => setFile(e.target.files?.[0] ?? null)} />}</Field>
        </Form>)}
      {step.status}
    </Section>
  );
}

const RELEASE_STATUSES = ['ACTIVE', 'IMPORTED', 'SUPERSEDED'] as const;
const SYSTEM_FILTER = { system: oneOf(SYSTEMS.map(([u]) => u)) };
export function CodeSetsWorkspace() {
  const { t, lang, can } = useSession();
  const filters = useListFilters(RELEASE_STATUSES, SYSTEM_FILTER);
  const releases = usePagedList<Release>(`/terminology/releases${filters.query}`);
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
        <ListFilters filters={filters} statusText={(x) => label(STATE_LABELS, x, lang)} searchLabel={t('lfSearchRelease')} dateHint={t('lfDateImported')}>
          <Field label={t('csSystem')}>{(id) => <select id={id} value={filters.v.system} onChange={(e) => filters.set({ system: e.target.value })}><option value="">{t('filterAll')}</option>{SYSTEMS.map(([u, n]) => <option key={u} value={u}>{n}</option>)}</select>}</Field>
        </ListFilters>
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
  const sig = useLoad(() => api<Signature>('GET', `/terminology/releases/${encodeURIComponent(id ?? '')}/signature`), [id]);
  const unsigned = sig.data?.mode === 'EXTERNAL' && (!sig.data.keyId || sig.data.keyId !== sig.data.trustedKeyId);
  const post = async (path: string, body: unknown) => { await act.run(() => api('POST', path, body)); rel.reload(); impact.reload(); history.reload(); sig.reload(); };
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
      {r && <Async load={sig}>{(s) => <ReleaseSignature release={r} sig={s} reload={sig.reload} />}</Async>}
      {r && <HeldRows<Concept> title={t('csHeld')} path={`/terminology/releases/${encodeURIComponent(r.releaseId)}/concepts`} head={[t('csHeldCode'), t('csHeldText'), t('csHeldLang')]} row={(c) => [c.code, c.display, c.language ?? '—']} />}
      <Section title={t('csImpact')}>
        <Async load={impact}>{(i) => <><p>{t('added')}: {(i.added ?? []).join(', ') || '–'}</p><p>{t('removed')}: {(i.removed ?? []).join(', ') || '–'}</p>
          <p>{t('displayChanged')}: {(i.displayChanged ?? []).join(', ') || '–'}</p><p>{t('unmappedCodes')}: {(i.unmappedCodes ?? []).join(', ') || '–'}</p></>}</Async>
        {can('code-sets.export') && can('code-sets.report.read') && <p><Link className="btn small" to={paths.reports('codeSets')}>{t('dxGo')}</Link></p>}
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
          {r.status === 'IMPORTED' && unsigned && <p>{t('csSigNeeded')}</p>}
          <div className="row-actions">
            {r.status === 'IMPORTED' && <button className="btn primary" disabled={!approval || unsigned || act.busy} onClick={() => post(`/terminology/releases/${encodeURIComponent(r.releaseId)}/publication`, { approvalRef: approval })}>{t('csPublish')}</button>}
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
