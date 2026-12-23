import { useState } from 'react';
import { api } from '../api';
import { Async, Field, Form, Notice, Pager, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { useLoad } from '../components/useLoad';
import { ReportExport } from '../components/ReportExport';
import { reasonText } from '../codes';
import type { Key } from '../i18n';
import { label, STATE_LABELS } from '../labels';
import { useSession } from '../session';
import { MAX_BYTES } from './imports';
import { isOwnRequest } from './myApprovals';

export interface RouteInfo { recipientRef: string; test: boolean; requiresOrgUnitMap: boolean }
interface Change { kind: string; code: string; from: string | null; to: string }
interface FileCheck { rows: number; blank: number; unchanged: number; changeCount: number; changes: Change[]; problemCount: number; problems: { row: number; problem: string }[] }
interface Batch { batchId: string; recipientRef: string; fileName: string; basisRef: string; changes: number; unchanged: number; blank: number; state: string; proposedBy: string; proposedAt: string; decidedBy: string | null }
interface Coverage { recipientRef: string; codesRequired: boolean; blocks: boolean; facilities: number; mapped: number; unmappedCount: number; unmapped: { code: string; area: string }[]; areasMapped: number; wholeOrganisationMapped: boolean; waiting: number;
  duplicateCount: number; duplicates: { externalOrgUnit: string; units: string[] }[]; closedCount: number; closed: { kind: string; code: string; externalOrgUnit: string; reason: string }[] }
const O = '/reports/government/org-units';

const RecipientField = ({ routes, value, onChange }: { routes: RouteInfo[]; value: string; onChange: (v: string) => void }) => {
  const { t } = useSession();
  return <Field label={t('grcRecipient')}>{(id) => <select id={id} value={value} onChange={(e) => onChange(e.target.value)} required>{routes.map((r) => <option key={r.recipientRef} value={r.recipientRef}>{r.recipientRef}</option>)}</select>}</Field>;
};
function Changes({ rows, caption, paged }: { rows: Change[]; caption: string; paged?: boolean }) {
  const { t } = useSession();
  return <Table paged={paged} caption={caption} head={[t('grOuKind'), t('grcCode'), t('grcBefore'), t('grcAfter')]} rows={rows.map((c) => [t(`grcKind.${c.kind}` as Key), c.code, c.from ?? t('grcNew'), c.to])} />;
}
/** A long list that the server stopped at 200: says how many there really are. */
const More = ({ shown, all }: { shown: number; all: number }) => { const { t } = useSession(); return all > shown ? <p className="muted">{t('grcMore', { n: String(shown), all: String(all) })}</p> : null; };

/** Which facilities a recipient cannot place, which codes clash, and which belong to something that has closed. */
export function CoverageSection({ routes }: { routes: RouteInfo[] }) {
  const { t } = useSession();
  const [pick, setPick] = useState('');
  const recipient = pick || routes[0]?.recipientRef || '';
  const cover = useLoad(() => (recipient ? api<Coverage>('GET', `${O}/coverage?recipientRef=${encodeURIComponent(recipient)}`) : Promise.resolve(null)), [recipient]);
  if (!recipient) return null;
  return (
    <Section title={t('grcCoverage')}>
      <RecipientField routes={routes} value={recipient} onChange={setPick} />
      <Async load={cover}>{(c) => typeof c.facilities !== 'number' ? null : (<>
        <Notice kind={c.codesRequired && c.unmappedCount > 0 ? 'warning' : 'info'} role="note">{t(!c.codesRequired ? 'grcNotNeeded' : c.unmappedCount === 0 ? 'grcAllMapped' : c.blocks ? 'grcBlocks' : 'grcLeftOut')}</Notice>
        <dl className="facts">
          <dt>{t('grcFacilities')}</dt><dd>{t('grcOf', { n: String(c.mapped), all: String(c.facilities) })}</dd>
          <dt>{t('grcAreas')}</dt><dd>{c.areasMapped}</dd>
          <dt>{t('grWhole')}</dt><dd>{t(c.wholeOrganisationMapped ? 'grcHas' : 'grcHasNot')}</dd>
          <dt>{t('grcWaiting')}</dt><dd>{c.waiting}</dd>
        </dl>
        {c.unmappedCount > 0 && <details open={c.unmappedCount <= 20}><summary>{t('grcUnmapped', { n: String(c.unmappedCount) })}</summary><Table paged caption={t('grcUnmappedCap')} head={[t('grOuCode'), t('grOuAreaCode')]} rows={c.unmapped.map((f) => [f.code, f.area])} /><More shown={c.unmapped.length} all={c.unmappedCount} /></details>}
        {c.duplicateCount > 0 && <><h3>{t('grcDuplicates')}</h3><p className="muted">{t('grcDuplicatesHelp')}</p><Table paged caption={t('grcDuplicates')} head={[t('grOuExternal'), t('grcUsedBy')]} rows={c.duplicates.map((d) => [d.externalOrgUnit, d.units.join(', ')])} /><More shown={c.duplicates.length} all={c.duplicateCount} /></>}
        {c.closedCount > 0 && <><h3>{t('grcClosed')}</h3><p className="muted">{t('grcClosedHelp')}</p><Table paged caption={t('grcClosed')} head={[t('grOuKind'), t('grcCode'), t('grOuExternal'), t('grcWhy')]} rows={c.closed.map((x) => [t(`grcKind.${x.kind}` as Key), x.code, x.externalOrgUnit, t(`grcWhy.${x.reason}` as Key) ?? x.reason])} /><More shown={c.closed.length} all={c.closedCount} /></>}
        <ReportExport path={`${O}/export?recipientRef=${encodeURIComponent(recipient)}`} filename="recipient-unit-codes.csv" label="grcExport" help="grcExportHelp" />
      </>)}</Async>
    </Section>
  );
}

/** Codes from a spreadsheet: checked first, then proposed as one, then approved or rejected as one by someone else. */
export function FilesSection({ routes, onChange }: { routes: RouteInfo[]; onChange: () => void }) {
  const { t, lang, can } = useSession();
  const batches = usePagedList<Batch>(`${O}/files`);
  const act = useAction();
  const key = useRequestKey();
  const [pick, setPick] = useState('');
  const [basisRef, setBasis] = useState('');
  const [file, setFile] = useState<{ name: string; content: string } | null>(null);
  const [check, setCheck] = useState<FileCheck | null>(null);
  const [problem, setProblem] = useState('');
  const [input, setInput] = useState(0);
  const recipientRef = pick || routes[0]?.recipientRef || '';
  const body = () => ({ recipientRef, fileName: file!.name, basisRef: basisRef.trim(), content: file!.content });
  const choose = async (f: File | undefined) => {
    setCheck(null); setProblem(''); setFile(null);
    if (!f) return;
    if (f.size === 0 || f.size > MAX_BYTES) { setProblem(reasonText('IMPORT_FILE_TOO_LARGE', lang)); return; }
    setFile({ name: f.name.slice(0, 200), content: await f.text() });
  };
  const verify = async () => { const c = await act.run(() => api<FileCheck>('POST', `${O}/files/check`, body())); setCheck(c ?? null); };
  const propose = async () => {
    const b = body();
    if (await act.run(() => api<Batch>('POST', `${O}/files`, { batchId: key.forContent(b), ...b }))) { key.done(); setFile(null); setCheck(null); setInput(input + 1); batches.reload(); onChange(); }
  };
  return (
    <Section title={t('grcFiles')}>
      <p className="muted">{t('grcFilesHelp')}</p>
      {can('reports.facility.mappings.propose') && (<>
        <Form busy={act.busy} submitLabel={t('grcCheck')} onSubmit={() => { if (file) void verify(); }}>
          <RecipientField routes={routes} value={recipientRef} onChange={(v) => { setPick(v); setCheck(null); }} />
          <Field label={t('grcFile')} hint={t('grcFileHint')}>{(id) => <input key={input} id={id} type="file" accept=".csv,text/csv" required onChange={(e) => void choose(e.target.files?.[0])} />}</Field>
          <Field label={t('grcBasis')}>{(id) => <input id={id} value={basisRef} onChange={(e) => setBasis(e.target.value)} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
        </Form>
        {problem && <Notice kind="error">{problem}</Notice>}
        {act.status}
        {check && (<div role="group" aria-label={t('grcResult')}>
          <h3>{t('grcResult')}</h3>
          <p>{t('grcCounts', { rows: String(check.rows), changes: String(check.changeCount), same: String(check.unchanged), blank: String(check.blank) })}</p>
          {check.problemCount > 0 ? (<><Notice kind="error">{t('grcProblems', { n: String(check.problemCount) })}</Notice>
            <Table paged caption={t('grcProblemsCap')} head={[t('grcRow'), t('grcProblem')]} numeric={[0]} rows={check.problems.map((x) => [String(x.row), reasonText(x.problem, lang)])} /><More shown={check.problems.length} all={check.problemCount} /></>)
            : check.changeCount === 0 ? <Notice kind="info">{t('grcNothing')}</Notice>
              : (<><Changes paged rows={check.changes} caption={t('grcChanges')} /><More shown={check.changes.length} all={check.changeCount} /><div className="row-actions"><button type="button" className="btn small primary" disabled={act.busy} onClick={propose}>{t('grcPropose')}</button></div></>)}
        </div>)}
      </>)}
      <Async load={batches}>{(rows) => rows.length === 0 ? <p className="muted">{t('grcNoFiles')}</p> : <>{rows.map((b) => <BatchRow key={b.batchId} b={b} onChange={() => { batches.reload(); onChange(); }} />)}</>}</Async>
      <Pager list={batches} count={batches.data?.length ?? 0} />
    </Section>
  );
}

function BatchRow({ b, onChange }: { b: Batch; onChange: () => void }) {
  const { t, lang, can, subject } = useSession();
  const [open, setOpen] = useState(false);
  const [approval, setApproval] = useState('');
  const changes = usePagedList<Change>(open ? `${O}/files/${b.batchId}/changes` : null);
  const act = useAction();
  const decide = async (decision: string) => { if (await act.run(() => api<Batch>('POST', `${O}/files/${b.batchId}/decision`, { decision, approvalRef: approval.trim() }))) onChange(); };
  const mine = isOwnRequest(b.proposedBy, subject);
  return (
    <details onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary>{b.fileName} · {b.recipientRef} · {t('grcChangeN', { n: String(b.changes) })} <StatusBadge text={label(STATE_LABELS, b.state, lang)} tone={b.state === 'PROPOSED' ? 'info' : toneOf(b.state)} /></summary>
      <p className="muted">{t('grcBy', { who: b.proposedBy, when: when(b.proposedAt, lang), basis: b.basisRef })}</p>
      {open && <Async load={changes}>{(rows) => <Changes paged rows={rows} caption={t('grcChanges')} />}</Async>}
      {open && <Pager list={changes} count={changes.data?.length ?? 0} />}
      {b.state === 'PROPOSED' && can('reports.facility.mappings.decide') && (mine ? <p className="muted">{t('grcOwn')}</p> : (<>
        <Field label={t('grOuApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
        <div className="row-actions"><button type="button" className="btn small primary" disabled={!approval.trim() || act.busy} onClick={() => decide('APPROVE')}>{t('grcApproveAll')}</button>
          <button type="button" className="btn small" disabled={!approval.trim() || act.busy} onClick={() => decide('REJECT')}>{t('grcRejectAll')}</button></div></>))}
      {act.status}
    </details>
  );
}
