import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, authFetch, getToken } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, FilterBar } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote, Mono, barsOf } from '../components/OpsBoard';
import { dayText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Doc { docId: string; ownerRef: string; subjectRef: string; classification: string; contentType: string; retentionUntil: string; state: string; legalHold: boolean; latestVersion: number; sha256: string; sizeBytes: number; createdAt: string }
interface Rep { byState: Record<string, number>; quarantined: number; infected: number; heldPastRetention: number; retentionExpiredNotDisposed: number }

const D = '/documents';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'CLEAN' ? 'success' : s === 'INFECTED' ? 'danger' : s === 'DISPOSED' ? 'neutral' : 'warning') as 'success' | 'danger' | 'neutral' | 'warning';
function State({ d }: { d: Doc }) { const { t } = useSession(); return <span><StatusBadge text={t(`docs.${d.state}` as Key)} tone={tone(d.state)} />{d.legalHold ? <> <StatusBadge text={t('docHold')} tone="warning" /></> : null}</span>; }
const toBase64 = (f: File) => new Promise<string>((res, rej) => { const r = new FileReader(); r.onload = () => res(String(r.result).split(',')[1] ?? ''); r.onerror = () => rej(r.error); r.readAsDataURL(f); });

export function DocumentsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const [subject, setSubject] = useState('');
  const list = usePagedList<Doc>(`${D}${subject ? `?subjectRef=${encodeURIComponent(subject)}` : ''}`, 15);
  const up = useAction();
  const [f, setF] = useState({ subjectRef: '', classification: 'RESTRICTED', contentType: 'application/pdf', retentionUntil: '' });
  const [file, setFile] = useState<File | null>(null);
  const submit = async () => {
    if (!file) return;
    const contentBase64 = await toBase64(file);
    const docId = key.forContent({ ...f, contentBase64: contentBase64.slice(0, 64), n: contentBase64.length });
    const v = await up.run(() => api<Doc>('POST', D, { docId, ...f, contentBase64 }));
    if (v) { key.done(); nav(paths.record('documents', v.docId)); }
  };
  return (
    <Page areaKey="documents" kind="workspace" title={t('nav.documents')} description={t('desc.documents')}>
      <ReportBoard<Rep> areaKey="documents" charts={(r) => [
        { title: t('opsDocsByState'), empty: t('docNone'), rows: barsOf(r.byState, (k) => t(`docs.${k}` as Key), (k) => (k === 'CLEAN' ? 'ok' : k === 'INFECTED' ? 'act' : k === 'QUARANTINED' ? 'wait' : undefined)) },
        { title: t('opsRetention'), rows: [{ label: t('docHeldPast'), value: r.heldPastRetention, tone: 'wait' }, { label: t('docExpired'), value: r.retentionExpiredNotDisposed, tone: 'act' }] }]} />
      <Section title={t('docList')}>
        <FilterBar><Field label={t('docFilter')}>{(id) => <input id={id} type="search" value={subject} onChange={(e) => setSubject(e.target.value)} />}</Field></FilterBar>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('docNone')}</p> : (
          <Table caption={t('docList')} head={[t('docSubject'), t('docClass'), t('docUploaded'), t('docRetention'), t('status'), t('actions')]}
            rows={rows.map((d) => [<span key="r" title={d.subjectRef}>{readable(d.subjectRef)}</span>, t(`docc.${d.classification}` as Key), when(d.createdAt, lang), dayText(d.retentionUntil, lang), <State key="s" d={d} />, <Link key={d.docId} className="btn small" to={paths.record('documents', d.docId)}>{t('openRecord')}</Link>])} paged />
        )}</Async>
        <Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('documents.upload') && (
        <Entry title={t('docUpload')}>
          <p className="muted">{t('docUploadHelp')}</p>
          <Form busy={up.busy} submitLabel={t('docUploadDo')} onSubmit={submit}>
            <Field label={t('docSubject')}>{(id) => <input id={id} value={f.subjectRef} onChange={(e) => setF({ ...f, subjectRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <Field label={t('docClass')}>{(id) => <select id={id} value={f.classification} onChange={(e) => setF({ ...f, classification: e.target.value })}>{['INTERNAL', 'RESTRICTED', 'CONFIDENTIAL'].map((c) => <option key={c} value={c}>{t(`docc.${c}` as Key)}</option>)}</select>}</Field>
            <Field label={t('docType')}>{(id) => <select id={id} value={f.contentType} onChange={(e) => setF({ ...f, contentType: e.target.value })}>{['application/pdf', 'image/png', 'image/jpeg', 'text/plain'].map((c) => <option key={c} value={c}>{c}</option>)}</select>}</Field>
            <Field label={t('docRetention')}>{(id) => <input id={id} type="date" value={f.retentionUntil} onChange={(e) => setF({ ...f, retentionUntil: e.target.value })} required />}</Field>
            <Field label={t('docFile')}>{(id) => <input id={id} type="file" onChange={(e) => setFile(e.target.files?.[0] ?? null)} required />}</Field>
          </Form>{up.status}
        </Entry>)}
      <PageNote>{t('docTestScanner')}</PageNote>
    </Page>
  );
}

export function DocumentsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const doc = useLoad(() => api<Doc>('GET', `${D}/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Doc | null>(null);
  const [text, setText] = useState('');
  const v = cur ?? doc.data;
  const base = `${D}/${encodeURIComponent(id ?? '')}`;
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Doc>('POST', `${base}/${path}`, body)); if (r) setCur(r); };
  const download = async () => {
    const r = await authFetch(`/api/v1${base}/content`, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
    if (!r.ok) { await step.run(() => api('GET', `${base}/content`)); return; }
    const url = URL.createObjectURL(await r.blob()); const a = document.createElement('a'); a.href = url; a.download = 'document'; a.click(); URL.revokeObjectURL(url);
  };
  return (
    <Page areaKey="documents" kind="record" title={t('recordTitle', { area: t('nav.documents') })} recordLabel={v?.subjectRef}>
      <Async load={doc}>{() => null}</Async>
      {v && (
        <Section title={readable(v.subjectRef)}>
          <dl className="facts across">
            <div><dt>{t('status')}</dt><dd><State d={v} /></dd></div><div><dt>{t('docClass')}</dt><dd>{t(`docc.${v.classification}` as Key)}</dd></div><div><dt>{t('docType')}</dt><dd>{v.contentType}</dd></div>
            <div><dt>{t('docRetention')}</dt><dd>{dayText(v.retentionUntil, lang)}</dd></div><div><dt>{t('docSize')}</dt><dd>{v.sizeBytes >= 1024 ? `${Math.round(v.sizeBytes / 1024)} KB` : `${v.sizeBytes} B`}</dd></div><div><dt>{t('docHash')}</dt><dd><Mono>{v.sha256 ?? '—'}</Mono></dd></div><div><dt>{t('docUploaded')}</dt><dd>{when(v.createdAt, lang)}</dd></div>
          </dl>
          {v.state === 'QUARANTINED' && <Notice kind="warning" role="status">{t('docQuarantineNote')}</Notice>}
          {v.state === 'INFECTED' && <Notice kind="danger" role="alert">{t('docInfectedNote')}</Notice>}
          <Field label={t('docReference')}>{(fid) => <input id={fid} value={text} onChange={(e) => setText(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <div className="row-actions" aria-live="polite">
            {v.state === 'QUARANTINED' && can('documents.upload') && <button className="btn small" disabled={step.busy} onClick={() => run('scan', {})}>{t('docScan')}</button>}
            {v.state === 'CLEAN' && can('documents.read') && <button className="btn small" disabled={step.busy} onClick={download}>{t('docDownload')}</button>}
            {v.state !== 'DISPOSED' && can('documents.privacy') && <button className="btn small" disabled={!text || step.busy} onClick={() => run('hold', { place: !v.legalHold, reference: text })}>{v.legalHold ? t('docReleaseHold') : t('docPlaceHold')}</button>}
            {v.state !== 'DISPOSED' && can('documents.dispose') && <ConfirmButton label={t('docDispose')} disabled={!text || step.busy} onConfirm={() => run('disposal', { approvalRef: text })} />}
          </div>
          {step.status}
        </Section>)}
    </Page>
  );
}

export function DocumentsReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${D}/report`));
  return (
    <Page areaKey="documents" kind="reports" title={t('reportsTitle', { area: t('nav.documents') })}>
      <Async load={r}>{(x) => (
        <Section title={t('docExceptions')}>
          <Table caption={t('docExceptions')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('docQuarantined'), String(x.quarantined)], [t('docInfected'), String(x.infected)], [t('docHeldPast'), String(x.heldPastRetention)], [t('docExpired'), String(x.retentionExpiredNotDisposed)],
            ...Object.entries(x.byState ?? {}).map(([k, n]) => [t(`docs.${k}` as Key), String(n)])]} />
        </Section>)}</Async>
      {r.data && <ReportExport path={`${D}/report/export`} filename="documents-report.csv" />}
    </Page>
  );
}
