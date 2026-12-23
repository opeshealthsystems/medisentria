import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, authFetch, getToken } from '../api';
import { Async, Field, Section, StatusBadge, Table, useAction, when, Notice, FilterBar } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { ChartCard, ChartRow, PageNote } from '../components/OpsBoard';
import { personText } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
import { reasonText } from '../codes';

export interface ImportColumn { key: string; labelEn: string; labelFr: string; type: string; required: boolean; allowed: string[]; formatEn: string; formatFr: string; example: string }
export interface ImportDataset { code: string; titleEn: string; titleFr: string; descriptionEn: string; descriptionFr: string; scope: string; columns: ImportColumn[] }
export interface ImportBatch {
  batchId: string; dataset: string; fileName: string; fileHash: string; rowCount: number; errorCount: number; state: string; reasonCode: string | null;
  uploadedBy: string; uploadedAt: string; decidedBy: string | null; decidedAt: string | null;
}
interface Detail { batch: ImportBatch; columns: string[]; problems: { rowNo: number; problems: string[] }[]; moreProblems: boolean }
interface BatchPage { items: ImportBatch[]; nextCursor: number | null }

const B = '/imports';
export const MAX_BYTES = 2_000_000;
const STATES = ['VALIDATED', 'INVALID', 'COMMITTED', 'REJECTED', 'COMMIT_FAILED'] as const;
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'COMMITTED' ? 'success' : s === 'VALIDATED' ? 'info' : s === 'REJECTED' ? 'neutral' : 'warning') as 'success' | 'info' | 'neutral' | 'warning';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`imps.${s}` as Key)} tone={tone(s)} />; }

/** "column:CODE" or "CODE" (or "FILE:field:CODE") made readable with the dataset's column label. */
export function problemText(p: string, columns: ImportColumn[], lang: 'en' | 'fr'): string {
  const parts = p.split(':');
  const code = parts[parts.length - 1];
  const col = parts.length > 1 ? columns.find((c) => c.key === parts[parts.length - 2]) : undefined;
  const label = col ? (lang === 'fr' ? col.labelFr : col.labelEn) : parts.length > 1 ? parts[parts.length - 2] : '';
  return label ? `${label}: ${reasonText(code, lang)}` : reasonText(code, lang);
}

/** Authenticated CSV download: fetched with the bearer token, saved through a temporary object URL. */
async function download(path: string, name: string) {
  const r = await authFetch(`/api/v1${path}`, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
  if (!r.ok) throw new Error(String(r.status));
  const url = URL.createObjectURL(await r.blob());
  const a = document.createElement('a');
  a.href = url; a.download = name; a.click();
  URL.revokeObjectURL(url);
}

function Templates({ sets }: { sets: ImportDataset[] }) {
  const { t, lang } = useSession();
  const act = useAction();
  return (
    <Section title={t('impTemplates')}>
      <p className="muted">{t('impTemplatesHint')}</p>
      <Table caption={t('impTemplates')} head={[t('impDataset'), t('impColumns'), t('actions')]}
        rows={sets.map((d) => [
          <span key="n"><strong>{lang === 'fr' ? d.titleFr : d.titleEn}</strong><br /><span className="muted">{lang === 'fr' ? d.descriptionFr : d.descriptionEn}</span></span>,
          String((d.columns ?? []).length),
          <span key="a" className="actions">
            <button type="button" className="btn small" onClick={() => act.run(() => download(`${B}/datasets/${encodeURIComponent(d.code)}/template`, `${d.code}-template.csv`))}>{t('impDownloadTemplate')}</button>{' '}
            <button type="button" className="btn small secondary" onClick={() => act.run(() => download(`${B}/datasets/${encodeURIComponent(d.code)}/guide`, `${d.code}-guide.csv`))}>{t('impDownloadGuide')}</button>
          </span>])} />
      {act.status}
    </Section>
  );
}

function Upload({ sets, onDone }: { sets: ImportDataset[]; onDone: (id: string) => void }) {
  const { t, lang } = useSession();
  const act = useAction();
  const [dataset, setDataset] = useState(sets[0]?.code ?? '');
  const [file, setFile] = useState<File | null>(null);
  const [tooBig, setTooBig] = useState(false);
  const chosen = sets.find((d) => d.code === dataset);
  const go = async () => {
    if (!file || file.size > MAX_BYTES) { setTooBig(true); return; }
    const content = await file.text();
    const v = await act.run(() => api<ImportBatch>('POST', `${B}/batches`, { batchId: crypto.randomUUID(), dataset, fileName: file.name.slice(0, 200), content }));
    if (v) onDone(v.batchId);
  };
  return (
    <Entry title={t('impUpload')}>
      <form className="form" onSubmit={(e) => { e.preventDefault(); void go(); }}>
        <Field label={t('impDataset')}>{(id) => <select id={id} value={dataset} onChange={(e) => setDataset(e.target.value)}>{sets.map((d) => <option key={d.code} value={d.code}>{lang === 'fr' ? d.titleFr : d.titleEn}</option>)}</select>}</Field>
        <Field label={t('impFile')} hint={t('impFileHint')}>{(id) => <input id={id} type="file" accept=".csv,text/csv" required onChange={(e) => { const f = e.target.files?.[0] ?? null; setFile(f); setTooBig(!!f && f.size > MAX_BYTES); }} />}</Field>
        {chosen && <p className="muted">{t('impExpectedColumns')}: {(chosen.columns ?? []).map((c) => c.key).join(', ')}</p>}
        {tooBig && <Notice kind="error" role="alert">{reasonText('IMPORT_FILE_TOO_LARGE', lang)}</Notice>}
        {act.busy && <progress aria-label={t('impUploading')} />}
        <button type="submit" className="btn" disabled={act.busy || !file || tooBig}>{t('impUploadDo')}</button>
        {act.status}
      </form>
    </Entry>
  );
}

const FILTERS = { state: oneOf(STATES) };
export function ImportsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const [{ state }, setFilters] = useUrlFilters(FILTERS);
  const setState = (v: string) => setFilters({ state: v });
  const [cursor, setCursor] = useState<number | null>(null);
  const sets = useLoad(() => api<ImportDataset[]>('GET', `${B}/datasets`));
  const qs = new URLSearchParams({ ...(state ? { state } : {}), ...(cursor !== null ? { cursor: String(cursor) } : {}) }).toString();
  const list = useLoad(() => api<BatchPage>('GET', `${B}/batches${qs ? `?${qs}` : ''}`), [qs]);
  const title = (code: string) => { const d = sets.data?.find((x) => x.code === code); return d ? (lang === 'fr' ? d.titleFr : d.titleEn) : code; };
  return (
    <Page areaKey="administrationImports" kind="workspace" title={t('nav.administrationImports')} description={t('desc.administrationImports')}>
      {!state && cursor === null && (list.data?.items ?? []).length > 0 && <ChartRow>
        <ChartCard chart={{ title: t('opsImportsByState'), note: list.data?.nextCursor == null ? undefined : t('opsLoadedOnly', { n: list.data.items.length }), rows: STATES.map((x) => ({ label: t(`imps.${x}` as Key), value: (list.data?.items ?? []).filter((b) => b.state === x).length, tone: x === 'COMMITTED' ? 'ok' as const : x === 'VALIDATED' ? 'wait' as const : 'act' as const })) }} />
        <ChartCard chart={{ title: t('opsImportRows'), rows: (list.data?.items ?? []).slice(0, 5).map((b) => ({ label: b.fileName, value: b.rowCount, text: `${b.rowCount} · ${t('opsErrors', { n: b.errorCount })}`, tone: b.errorCount ? 'act' as const : undefined })) }} />
      </ChartRow>}
      <Section title={t('impBatches')}>
        <FilterBar>
          <Field label={t('impState')}>{(id) => <select id={id} value={state} onChange={(e) => { setState(e.target.value); setCursor(null); }}><option value="">{t('brAll')}</option>{STATES.map((s) => <option key={s} value={s}>{t(`imps.${s}` as Key)}</option>)}</select>}</Field>
        </FilterBar>
        <Async load={list}>{(p) => (p.items ?? []).length === 0 ? <p className="muted">{t('impNone')}</p> : (<>
          <Table caption={t('impBatches')} head={[t('impFileName'), t('impDataset'), t('impState'), t('impRows'), t('impErrors'), t('impUploadedAt'), t('actions')]}
            rows={(p.items ?? []).map((b) => [b.fileName, title(b.dataset), <State key="s" s={b.state} />, String(b.rowCount), String(b.errorCount), when(b.uploadedAt, lang),
              <Link key={b.batchId} className="btn small" to={paths.record('administrationImports', b.batchId)}>{t('openRecord')}</Link>])} />
          {p.nextCursor !== null && <button type="button" className="btn small secondary" onClick={() => setCursor(p.nextCursor)}>{t('impMore')}</button>}
        </>)}</Async>
      </Section>
      <Async load={sets}>{(ds) => (<>
        {can('administration.imports.upload') && <Upload sets={ds} onDone={(id) => nav(paths.record('administrationImports', id))} />}
        <Templates sets={ds} />
      </>)}</Async>
      <p className="muted">{t('impOtherImports')} <Link to={paths.area('regions')}>{t('nav.regions')}</Link> · <Link to={paths.area('codeSets')}>{t('nav.codeSets')}</Link></p>
      <PageNote>{t('impNote')}</PageNote>
    </Page>
  );
}

export function ImportsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<Detail>('GET', `${B}/batches/${rid}`), [id]);
  const sets = useLoad(() => api<ImportDataset[]>('GET', `${B}/datasets`));
  const step = useAction();
  const dl = useAction();
  const [cur, setCur] = useState<ImportBatch | null>(null);
  const [tab, setTab] = useState<'summary' | 'errors'>('summary');
  const [reason, setReason] = useState('incomplete_data');
  const v = cur ?? rec.data?.batch ?? null;
  const cols = sets.data?.find((d) => d.code === v?.dataset)?.columns ?? [];
  // A failed approval is itself recorded on the file ("could not be saved"), so read it again rather than show the old status.
  const send = async (path: string, body?: unknown) => { const r = await step.run(() => api<ImportBatch>('POST', `${B}/batches/${rid}/${path}`, body ?? {}));
    if (r) setCur(r); else { setCur(null); rec.reload(); } };
  return (
    <Page areaKey="administrationImports" kind="record" title={t('recordTitle', { area: t('nav.administrationImports') })} recordLabel={v ? v.fileName : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && rec.data && (<>
        <div role="tablist" className="tabs">
          <button type="button" role="tab" aria-selected={tab === 'summary'} className={tab === 'summary' ? 'btn small' : 'btn small secondary'} onClick={() => setTab('summary')}>{t('impSummary')}</button>{' '}
          <button type="button" role="tab" aria-selected={tab === 'errors'} className={tab === 'errors' ? 'btn small' : 'btn small secondary'} onClick={() => setTab('errors')}>{t('impErrorsTab')} ({v.errorCount})</button>
        </div>
        {tab === 'summary' && (
          <Section title={v.fileName}>
            {(v.state === 'COMMIT_FAILED' || v.state === 'REJECTED') && v.reasonCode && <Notice kind="warning" role="status">{v.reasonCode?.split(':').map((x) => (/^ROW_\d+$/.test(x) ? `${t('impRow')} ${x.slice(4)}` : reasonText(x, lang))).join(' — ')}</Notice>}
            <dl className="facts across">
              <div><dt>{t('impState')}</dt><dd><State s={v.state} /></dd></div>
              <div><dt>{t('impDataset')}</dt><dd>{sets.data?.find((d) => d.code === v.dataset)?.[lang === 'fr' ? 'titleFr' : 'titleEn'] ?? v.dataset}</dd></div>
              <div><dt>{t('impRows')}</dt><dd>{v.rowCount}</dd></div>
              <div><dt>{t('impErrors')}</dt><dd>{v.errorCount}</dd></div>
              <div><dt>{t('impUploadedBy')}</dt><dd>{personText(v.uploadedBy)}</dd></div>
              <div><dt>{t('impUploadedAt')}</dt><dd>{when(v.uploadedAt, lang)}</dd></div>
              <div><dt>{t('impDecidedBy')}</dt><dd>{personText(v.decidedBy)}</dd></div>
              <div><dt>{t('impFileHash')}</dt><dd className="mono">{v.fileHash?.slice(0, 16)}…</dd></div>
            </dl>
            {v.state === 'VALIDATED' && <p className="muted">{t('impReviewHint')}</p>}
            {can('administration.imports.review') && v.state === 'VALIDATED' && (
              <button type="button" className="btn" disabled={step.busy} onClick={() => send('approval')}>{t('impApprove')}</button>)}
            {can('administration.imports.review') && (v.state === 'VALIDATED' || v.state === 'INVALID') && (
              <form className="form" onSubmit={(e) => { e.preventDefault(); void send('rejection', { reasonCode: reason }); }}>
                <Field label={t('impRejectReason')}>{(fid) => <select id={fid} value={reason} onChange={(e) => setReason(e.target.value)}>{['incomplete_data', 'wrong_period', 'wrong_facility', 'fix_and_resubmit'].map((r) => <option key={r} value={r}>{t(`impr.${r}` as Key)}</option>)}</select>}</Field>
                <button type="submit" className="btn secondary" disabled={step.busy}>{t('impReject')}</button>
              </form>)}
            {step.status}
          </Section>)}
        {tab === 'errors' && (
          <Section title={t('impErrorsTab')}>
            {v.errorCount > 0 && <button type="button" className="btn small" onClick={() => dl.run(() => download(`${B}/batches/${rid}/errors`, `import-${v.batchId}-errors.csv`))}>{t('impDownloadErrors')}</button>}
            {dl.status}
            {(rec.data.problems ?? []).length === 0 ? <p className="muted">{t('impNoErrors')}</p> : (
              <Table caption={t('impErrorsTab')} head={[t('impLine'), t('impProblems')]}
                rows={(rec.data.problems ?? []).map((r) => [String(r.rowNo + 1), (r.problems ?? []).map((p) => problemText(p, cols, lang)).join('; ')])} />)}
            {rec.data.moreProblems && <p className="muted">{t('impMoreErrors')}</p>}
          </Section>)}
      </>)}
    </Page>
  );
}
