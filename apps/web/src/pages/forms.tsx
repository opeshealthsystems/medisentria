import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, barsOf } from '../components/OpsBoard';
import { personText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { parseLines } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface FieldDef { id: string; type: string; required: boolean; labelEn: string; labelFr: string; choices: string[] | null; min: number | null; max: number | null; showIfField: string | null; showIfValue: string | null; justificationRef: string | null }
interface FormDef { formId: string; formKey: string; version: number; state: string; proposedBy: string; fields: FieldDef[]; responses: number }
interface Resp { responseId: string; formId: string; formKey: string; version: number; submittedBy: string; answers: Record<string, string>; createdAt: string }
interface Rep { formsByState: Record<string, number>; responsesByVersion: Record<string, number>; proposedNotPublished: string[] }

const F = '/administration/forms';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : s === 'RETIRED' ? 'neutral' : 'info') as 'success' | 'danger' | 'neutral' | 'info';
const num = (v: string | undefined) => (v ? Number(v) : null);

/** Lines: id, type, required (yes/no), English label, French label, then optional options (a|b) or range (min|max) or justification reference, then optional branch (field=value). */
function parseFields(text: string): Omit<FieldDef, never>[] {
  return parseLines(text).map(([id, type, req, en, fr, extra, branch]) => {
    const [bf, bv] = (branch ?? '').split('=');
    return { id, type, required: req === 'yes', labelEn: en, labelFr: fr, choices: type === 'CHOICE' && extra ? extra.split('|') : null,
      min: type === 'NUMBER' ? num(extra?.split('|')[0]) : null, max: type === 'NUMBER' ? num(extra?.split('|')[1]) : null,
      showIfField: bf || null, showIfValue: bv || null, justificationRef: type === 'IDENTIFIER' && extra ? extra : null };
  });
}

export function FormsWorkspace() {
  const { t, can } = useSession();
  const key = useRequestKey();
  const forms = usePagedList<FormDef>(`${F}/definitions`, 15);
  const propose = useAction(); const decide = useAction();
  const [df, setDf] = useState({ formKey: '', version: '1', fields: '' });
  const [approval, setApproval] = useState('');
  const doPropose = async () => { const formId = key.forContent(df); const v = await propose.run(() => api<FormDef>('POST', `${F}/definitions`, { formId, formKey: df.formKey, version: Number(df.version), fields: parseFields(df.fields) })); if (v) { key.done(); forms.reload(); } };
  const doDecide = async (id: string, decision: string) => { const v = await decide.run(() => api<FormDef>('POST', `${F}/definitions/${id}/decision`, { decision, approvalRef: approval })); if (v) forms.reload(); };
  return (
    <Page areaKey="forms" kind="workspace" title={t('nav.forms')} description={t('desc.forms')}>
      <ReportBoard<Rep> areaKey="forms" charts={(r) => [
        { title: t('fmByState'), empty: t('fmNone'), rows: barsOf(r.formsByState, (k) => t(`fms.${k}` as Key), (k) => (k === 'APPROVED' ? 'ok' : k === 'PROPOSED' ? 'wait' : undefined)) },
        { title: t('fmUse'), empty: t('opsNoAnswers'), rows: barsOf(r.responsesByVersion, readable) }]} />
      <Section title={t('fmForms')}>
        {can('administration.forms.decide') && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
        <Async load={forms}>{(rows) => rows.length === 0 ? <p className="muted">{t('fmNone')}</p> : (
          <Table caption={t('fmForms')} head={[t('fmKey'), t('fmResponses'), t('status'), t('actions')]}
            rows={rows.map((d) => [`${readable(d.formKey)} v${d.version}`, String(d.responses), <StatusBadge key="s" text={t(`fms.${d.state}` as Key)} tone={tone(d.state)} />,
              <span key="a" className="row-actions"><Link className="btn small" to={paths.record('forms', d.formId)}>{t('openRecord')}</Link>
                {d.state === 'PROPOSED' && can('administration.forms.decide') && (<><button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(d.formId, 'APPROVE')}>{t('fmPublish')}</button>
                  <button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(d.formId, 'REJECT')}>{t('reject')}</button></>)}
                {d.state === 'APPROVED' && can('administration.forms.decide') && <ConfirmButton label={t('fmRetire')} disabled={!approval || decide.busy} onConfirm={() => doDecide(d.formId, 'RETIRE')} />}</span>])} paged />
        )}</Async>
        <Pager list={forms} count={forms.data?.length ?? 0} />{decide.status}
      </Section>
      {can('administration.forms.design') && (
        <Entry title={t('fmDesign')}>
          <p className="muted">{t('fmDesignHelp')}</p>
          <Form busy={propose.busy} submitLabel={t('fmProposeDo')} onSubmit={doPropose}>
            <Field label={t('fmKey')}>{(id) => <input id={id} value={df.formKey} onChange={(e) => setDf({ ...df, formKey: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            <Field label={t('fmVersion')}>{(id) => <input id={id} type="number" min={1} value={df.version} onChange={(e) => setDf({ ...df, version: e.target.value })} required />}</Field>
            <Field label={t('fmFields')}>{(id) => <textarea id={id} rows={6} value={df.fields} onChange={(e) => setDf({ ...df, fields: e.target.value })} required />}</Field>
          </Form>{propose.status}
        </Entry>)}
    </Page>
  );
}

function visible(f: FieldDef, answers: Record<string, string>, all: FieldDef[]): boolean {
  if (!f.showIfField) return true;
  const src = all.find((x) => x.id === f.showIfField);
  return !!src && visible(src, answers, all) && answers[src.id] === f.showIfValue;
}

export function FormsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const form = useLoad(() => api<FormDef>('GET', `${F}/definitions/${encodeURIComponent(id ?? '')}`), [id]);
  const resps = usePagedList<Resp>(`${F}/definitions/${encodeURIComponent(id ?? '')}/responses`, 15);
  const submit = useAction();
  const key = useRequestKey();
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [done, setDone] = useState<string | null>(null);
  const v = form.data;
  const label = (f: FieldDef) => (lang === 'fr' ? f.labelFr : f.labelEn);
  const go = async () => {
    const shown = Object.fromEntries(Object.entries(answers).filter(([k, val]) => val !== '' && visible(v!.fields.find((f) => f.id === k)!, answers, v!.fields)));
    const r = await submit.run(() => api<Resp>('POST', `${F}/definitions/${encodeURIComponent(id ?? '')}/responses`, { responseId: key.forContent({ id, shown }), answers: shown }));
    if (r) { key.done(); setAnswers({}); setDone(t('fmSaved', { v: String(r.version) })); resps.reload(); form.reload(); }
  };
  return (
    <Page areaKey="forms" kind="record" title={t('recordTitle', { area: t('nav.forms') })} recordLabel={v ? `${v.formKey} v${v.version}` : undefined}>
      <Async load={form}>{() => null}</Async>
      {v && (<>
        <Section title={`${readable(v.formKey)} v${v.version}`}>
          <dl className="facts across"><div><dt>{t('status')}</dt><dd><StatusBadge text={t(`fms.${v.state}` as Key)} tone={tone(v.state)} /></dd></div><div><dt>{t('fmResponses')}</dt><dd>{v.responses}</dd></div></dl>
          <Table caption={t('fmFields')} head={[t('fmLabel'), t('fmType'), t('fmRequired'), t('fmFieldId'), t('fmBranch')]}
            rows={(v.fields ?? []).map((f) => [label(f), t(`fmt.${f.type}` as Key), f.required ? t('fmYes') : t('fmNo'), f.id, f.showIfField ? `${f.showIfField} = ${f.showIfValue}` : '—'])} />
        </Section>
        {v.state === 'RETIRED' && <Notice kind="warning" role="status">{t('fmRetiredNote')}</Notice>}
        {v.state === 'APPROVED' && can('administration.forms.submit') && (
          <Section title={t('fmFill')}>
            <Form busy={submit.busy} submitLabel={t('fmSubmit')} onSubmit={go}>
              {(v.fields ?? []).filter((f) => visible(f, answers, v.fields)).map((f) => (
                <Field key={f.id} label={label(f)}>{(fid) => f.type === 'CHOICE'
                  ? <select id={fid} value={answers[f.id] ?? ''} onChange={(e) => setAnswers({ ...answers, [f.id]: e.target.value })} required={f.required}><option value="">—</option>{f.choices!.map((c) => <option key={c} value={c}>{c}</option>)}</select>
                  : f.type === 'BOOLEAN'
                    ? <select id={fid} value={answers[f.id] ?? ''} onChange={(e) => setAnswers({ ...answers, [f.id]: e.target.value })} required={f.required}><option value="">—</option><option value="true">{t('fmYes')}</option><option value="false">{t('fmNo')}</option></select>
                    : <input id={fid} type={f.type === 'NUMBER' ? 'number' : f.type === 'DATE' ? 'date' : 'text'} min={f.min ?? undefined} max={f.max ?? undefined} value={answers[f.id] ?? ''} onChange={(e) => setAnswers({ ...answers, [f.id]: e.target.value })} required={f.required} />}</Field>))}
            </Form>{done && <p role="status">{done}</p>}{submit.status}
          </Section>)}
        {can('administration.forms.read') && (
          <Section title={t('fmResponses')}>
            <Async load={resps}>{(rows) => rows.length === 0 ? <p className="muted">{t('fmNone')}</p> : (
              <Table caption={t('fmResponses')} head={[t('fmVersionUsed'), t('fmBy'), t('ntWhen')]} rows={rows.map((r) => [`v${r.version}`, personText(r.submittedBy), when(r.createdAt, lang)])} paged />)}</Async>
            <Pager list={resps} count={resps.data?.length ?? 0} />
          </Section>)}
      </>)}
    </Page>
  );
}

export function FormsReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${F}/report`));
  return (
    <Page areaKey="forms" kind="reports" title={t('reportsTitle', { area: t('nav.forms') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('fmByState')}><Table caption={t('fmByState')} head={[t('status'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.formsByState ?? {}).map(([k, n]) => [t(`fms.${k}` as Key), String(n)])} /></Section>
        <Section title={t('fmUse')}><Table caption={t('fmUse')} head={[t('fmKey'), t('fmResponses')]} rows={Object.entries(x.responsesByVersion ?? {}).map(([k, n]) => [k, String(n)])} /></Section>
        <Section title={t('fmPending')}>{(x.proposedNotPublished ?? []).length === 0 ? <p className="muted">{t('fmNone')}</p> : <ul>{(x.proposedNotPublished ?? []).map((k) => <li key={k}>{k}</li>)}</ul>}</Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${F}/report/export`} filename="forms-report.csv" />}
    </Page>
  );
}
