import { useState } from 'react';
import { api } from '../api';
import { Field, Form, PageHeader, Section, Table, uuid, useAction } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { label, parseLines, STATE_LABELS } from '../labels';
import { useSession } from '../session';

interface Release { releaseId: string; systemUri: string; version: string; edition: string; status: string; conceptCount: number; contentSha256: string }
interface Impact { added: string[]; removed: string[]; displayChanged: string[]; unmappedCodes: string[] }
interface Concept { code: string; display: string; version: string }

const SYSTEMS: [string, string][] = [
  ['http://loinc.org', 'LOINC'], ['http://snomed.info/sct', 'SNOMED CT'], ['http://hl7.org/fhir/sid/icd-10', 'ICD-10 (WHO)'],
  ['http://hl7.org/fhir/sid/icd-10-cm', 'ICD-10-CM'], ['http://id.who.int/icd/release/11/mms', 'ICD-11'], ['http://www.nlm.nih.gov/research/umls/rxnorm', 'RxNorm'],
  ['http://www.whocc.no/atc', 'ATC'], ['http://hl7.org/fhir/sid/cvx', 'CVX'],
];
const editionOf = (system: string) => (system.endsWith('/icd-10') ? 'WHO_ICD10' : system.endsWith('/icd-10-cm') ? 'ICD10_CM' : 'STANDARD');

export function CodeSets() {
  const { t, lang } = useSession();
  const releases = useLoad(() => api<Release[]>('GET', '/terminology/releases'));
  const imp = useAction(); const act = useAction(); const look = useAction();
  const [f, setF] = useState({ system: SYSTEMS[0][0], version: '', licence: '', concepts: '' });
  const [approval, setApproval] = useState('');
  const [impact, setImpact] = useState<Impact | null>(null);
  const [lk, setLk] = useState({ system: SYSTEMS[0][0], code: '' });
  const [found, setFound] = useState<Concept[] | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });

  const doImport = async () => {
    await imp.run(() => api('POST', '/terminology/releases', {
      releaseId: uuid(), systemUri: f.system, version: f.version, edition: editionOf(f.system), sourceLicence: f.licence,
      concepts: parseLines(f.concepts).map(([code, display, language]) => ({ code, display, language: language || 'en' })), mappings: [],
    }));
    releases.reload();
  };

  return (
    <>
      <PageHeader title={t('nav.codeSets')} description={t('desc.codeSets')} />
      <Section title={t('csImport')}>
        <Form busy={imp.busy} submitLabel={t('csImport')} onSubmit={doImport}>
          <Field label={t('csSystem')}>{(id) => <select id={id} value={f.system} onChange={set('system')}>{SYSTEMS.map(([u, n]) => <option key={u} value={u}>{n}</option>)}</select>}</Field>
          <Field label={t('csVersion')}>{(id) => <input id={id} value={f.version} onChange={set('version')} required />}</Field>
          <Field label={t('csLicence')}>{(id) => <input id={id} value={f.licence} onChange={set('licence')} required />}</Field>
          <Field label={t('csConcepts')}>{(id) => <textarea id={id} rows={5} value={f.concepts} onChange={set('concepts')} required placeholder="B50.9, Plasmodium falciparum malaria, en" />}</Field>
        </Form>
        {imp.status}
      </Section>
      <Section title={t('csReleases')}>
        <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>
        {act.status}
        <Table caption={t('csReleases')} head={[t('csSystem'), t('csVersion'), t('csEdition'), t('status'), t('actions')]}
          rows={(releases.data ?? []).map((r) => [SYSTEMS.find(([u]) => u === r.systemUri)?.[1] ?? r.systemUri, r.version, r.edition, label(STATE_LABELS, r.status, lang),
            <span className="row-actions" key={r.releaseId}>
              <button className="btn small" onClick={async () => { const i = await act.run(() => api<Impact>('GET', `/terminology/releases/${r.releaseId}/impact`)); if (i) setImpact(i); }}>{t('csImpact')}</button>
              {r.status !== 'PUBLISHED' && <button className="btn small" disabled={!approval} onClick={async () => { await act.run(() => api('POST', `/terminology/releases/${r.releaseId}/publication`, { approvalRef: approval })); releases.reload(); }}>{t('csPublish')}</button>}
              <button className="btn small" disabled={!approval} onClick={async () => { await act.run(() => api('POST', '/terminology/rollbacks', { systemUri: r.systemUri, approvalRef: approval })); releases.reload(); }}>{t('csRollback')}</button>
            </span>])} />
        {impact && <div aria-live="polite"><p>{t('added')}: {impact.added.join(', ') || '–'}</p><p>{t('removed')}: {impact.removed.join(', ') || '–'}</p>
          <p>{t('displayChanged')}: {impact.displayChanged.join(', ') || '–'}</p><p>{t('unmappedCodes')}: {impact.unmappedCodes.join(', ') || '–'}</p></div>}
      </Section>
      <Section title={t('csLookup')}>
        <Form busy={look.busy} submitLabel={t('csLookup')} onSubmit={async () => { const c = await look.run(() => api<Concept[]>('GET', `/terminology/codes?system=${encodeURIComponent(lk.system)}&code=${encodeURIComponent(lk.code)}`)); if (c) setFound(c); }}>
          <Field label={t('csSystem')}>{(id) => <select id={id} value={lk.system} onChange={(e) => setLk({ ...lk, system: e.target.value })}>{SYSTEMS.map(([u, n]) => <option key={u} value={u}>{n}</option>)}</select>}</Field>
          <Field label={t('csCode')}>{(id) => <input id={id} value={lk.code} onChange={(e) => setLk({ ...lk, code: e.target.value })} required />}</Field>
        </Form>
        {look.status}
        {found && <Table caption={t('csLookup')} head={[t('csCode'), 'Display', t('csVersion')]} rows={found.map((c) => [c.code, c.display, c.version])} />}
      </Section>
    </>
  );
}
