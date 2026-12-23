import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, EmptyState, FilterBar } from '../components/ui';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, Clip, Facts, NextStep, Person, Two, useAreaReport, useDay } from '../components/Programme';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { reasonText } from '../codes';
import { paths } from '../routes';
import { useSession } from '../session';
import { codeText, loc } from '../format';
import { ReportExport } from '../components/ReportExport';

interface Rec { recordId: string; sourceNamespace: string; sourcePatientRef: string; identifierIssuer: string; identifierValue: string; familyName: string; givenName: string; birthDate: string; gender: string; linkId: string; linkVersion: number; status: string; nationalLinked: boolean; registeredBy: string; createdAt: string }
interface Cand { candidateId: string; recordA: string; recordB: string; score: number; classification: string; matchEvidence: string; matcherRef: string; state: string; createdAt: string }
interface Change { changeId: string; kind: string; candidateId: string | null; targetLink: string; otherLink: string; recordId: string | null; targetVersion: number; otherVersion: number | null; reasonCode: string; evidenceRef: string; proposedBy: string; state: string; decidedBy: string | null; createdAt: string }
interface Corr { correctionId: string; changeId: string; recordId: string; state: string; createdAt: string }
interface Detail { record: Rec; linkMembers: Rec[]; candidates: Cand[]; changes: Change[]; corrections: Corr[]; asOf: string }
interface PageOf { items: Rec[]; nextCursor: string | null; asOf: string; openCandidates: number }
interface Registration { record: Rec; outcome: string; candidates: Cand[] }
interface NsRow { sourceNamespace: string; records: number; unmatched: number; nationalPermit: boolean }
interface Rep { definitionVersion: string; asOf: string; sourceRecords: number; links: number; linkedRecords: number; unmatchedSources: number; openCandidates: number; openAutoMatch: number; openProbable: number; openIdentifierOnly: number; dismissedCandidates: number; mergesApproved: number; unmergesApproved: number; changesRejected: number; pendingChanges: number; correctionsRecorded: number; nationalLinks: number; duplicateCandidatePercent: number | null; byNamespace: NsRow[] }
interface Permit { permitId: string; sourceNamespace: string; permitRef: string; createdAt: string }

const A = '/identity/patients';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'REVIEW' || s === 'OPEN' || s === 'PROPOSED' ? 'warning' : s === 'LINKED' || s === 'MERGED' || s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : 'info') as 'warning' | 'success' | 'danger' | 'info';
function St({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`pis.${s}` as Key)} tone={tone(s)} />; }
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const name = (r: Rec | undefined) => (r ? `${r.familyName}, ${r.givenName}` : '—');

/** The next allowed step for a source record. */
const nextStep = (x: Rec): Key => (x.status === 'REVIEW' ? 'pgx.piCompare' : 'pgx.nothing');
function RecTable({ rows, caption }: { rows: Rec[]; caption: string }) {
  const { t } = useSession();
  const day = useDay();
  return <Table paged caption={caption} head={[t('piName'), t('piBirth'), t('piGender'), t('piSource'), t('piIdentifier'), t('status'), t('pgx.next'), t('actions')]}
    rows={rows.map((x) => [<strong key="n">{name(x)}</strong>, day(x.birthDate), t(`pig.${x.gender}` as Key), <Two key="o" main={codeText(x.sourceNamespace)} sub={x.sourcePatientRef} />, <Two key="i" main={x.identifierValue} sub={codeText(x.identifierIssuer)} />, <St key="s" s={x.status} />, t(nextStep(x)),
      <Link key={x.recordId} className="btn small" to={paths.record('identityPatients', x.recordId)}>{t('openRecord')}</Link>])} />;
}

export function PatientIdentityWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const [filter, setFilter] = useState({ status: '', periodStart: '', periodEnd: '' });
  const [cursors, setCursors] = useState<string[]>([]);
  const cursor = cursors[cursors.length - 1] ?? '';
  const q = new URLSearchParams(Object.entries({ ...filter, cursor }).filter(([, v]) => v)).toString();
  const list = useLoad(() => api<PageOf>('GET', `${A}/records${q ? `?${q}` : ''}`), [q]);
  const report = useAreaReport<Rep>('identityPatients');
  const [sf, setSf] = useState({ identifierIssuer: '', identifierValue: '' });
  const [found, setFound] = useState<Rec[] | null>(null);
  const search = useAction(); const register = useAction();
  const [rf, setRf] = useState({ sourceNamespace: '', sourcePatientRef: '', identifierIssuer: '', identifierValue: '', familyName: '', givenName: '', birthDate: '', gender: 'unknown', phone: '' });
  const doSearch = async () => { const v = await search.run(() => api<{ items: Rec[] }>('POST', `${A}/search`, sf)); if (v) setFound(v.items); };
  const doRegister = async () => { const recordId = key.forContent(rf); const v = await register.run(() => api<Registration>('POST', `${A}/records`, { recordId, ...rf, phone: rf.phone || null })); if (v) { key.done(); nav(paths.record('identityPatients', v.record?.recordId)); } };
  const set = (k: keyof typeof rf) => (e: { target: { value: string } }) => setRf({ ...rf, [k]: e.target.value });
  return (
    <Page areaKey="identityPatients" kind="workspace" title={t('nav.identityPatients')} description={t('desc.identityPatients')}>
      <AreaStrip areaKey="identityPatients" />
      {report && (report.byNamespace ?? []).length > 0 && <div className="pg-cols">
        <Section title={t('pgx.piQuality')}><Bars label={t('pgx.piQuality')} bars={[{ name: t('piRepLinked'), value: report.linkedRecords }, { name: t('piRepUnmatched'), value: report.unmatchedSources }, { name: t('piRepOpen'), value: report.openCandidates, act: true }, { name: t('piRepDismissed'), value: report.dismissedCandidates }]} /></Section>
        <Section title={t('piBySource')}><Bars label={t('piBySource')} bars={report.byNamespace.slice(0, 8).map((n) => ({ name: codeText(n.sourceNamespace), value: n.records, text: `${n.records.toLocaleString(loc(lang))} (${t('piRepUnmatched').toLowerCase()}: ${n.unmatched.toLocaleString(loc(lang))})` }))} /></Section>
      </div>}
      <Section title={t('piRecords')}>
        <FilterBar>
          <Field label={t('status')}>{(id) => <select id={id} value={filter.status} onChange={(e) => { setCursors([]); setFilter({ ...filter, status: e.target.value }); }}><option value="">{t('piAll')}</option>{['REVIEW', 'LINKED', 'UNMATCHED'].map((s) => <option key={s} value={s}>{t(`pis.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('piFrom')}>{(id) => <input id={id} type="date" value={filter.periodStart} onChange={(e) => { setCursors([]); setFilter({ ...filter, periodStart: e.target.value }); }} />}</Field>
          <Field label={t('piTo')}>{(id) => <input id={id} type="date" value={filter.periodEnd} onChange={(e) => { setCursors([]); setFilter({ ...filter, periodEnd: e.target.value }); }} />}</Field>
        </FilterBar>
        <Async load={list}>{(p) => (<>
          {(p.items ?? []).length === 0 ? (q ? <p className="muted">{t('filterNoMatch')}</p> : <EmptyState title={t('pgx.piNone')}>{t('pgx.piNoneSay')}</EmptyState>) : <RecTable rows={p.items} caption={t('piRecords')} />}
          <div className="row-actions">
            {cursors.length > 0 && <button className="btn small" onClick={() => setCursors(cursors.slice(0, -1))}>{t('piPrev')}</button>}
            {p.nextCursor && <button className="btn small" onClick={() => setCursors([...cursors, p.nextCursor as string])}>{t('piNext')}</button>}
          </div>
          <p className="muted pg-note">{t('piFreshness', { when: when(p.asOf, lang), open: p.openCandidates })} {t('piNote')}</p></>)}</Async>
      </Section>
      <Entry title={t('piSearch')}>
        <Form busy={search.busy} submitLabel={t('piSearchDo')} onSubmit={doSearch}>
          <Field label={t('piIssuer')}>{(id) => <input id={id} value={sf.identifierIssuer} onChange={(e) => setSf({ ...sf, identifierIssuer: e.target.value })} required pattern={CODE} />}</Field>
          <Field label={t('piValue')}>{(id) => <input id={id} value={sf.identifierValue} onChange={(e) => setSf({ ...sf, identifierValue: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
        </Form>{search.status}
        {found && (found.length === 0 ? <p className="muted">{t('piNoMatch')}</p> : <RecTable rows={found} caption={t('piSearchResults')} />)}
      </Entry>
      {can('identity.patients.register') && <Entry title={t('piRegister')}>
          <Form busy={register.busy} submitLabel={t('piRegisterDo')} onSubmit={doRegister}>
            <Field label={t('piNamespace')}>{(id) => <input id={id} value={rf.sourceNamespace} onChange={set('sourceNamespace')} required pattern="[a-z0-9][a-z0-9_.:\-]{1,79}" />}</Field>
            <Field label={t('piSourceRef')}>{(id) => <input id={id} value={rf.sourcePatientRef} onChange={set('sourcePatientRef')} required />}</Field>
            <Field label={t('piIssuer')}>{(id) => <input id={id} value={rf.identifierIssuer} onChange={set('identifierIssuer')} required pattern={CODE} />}</Field>
            <Field label={t('piValue')}>{(id) => <input id={id} value={rf.identifierValue} onChange={set('identifierValue')} required />}</Field>
            <Field label={t('piFamily')}>{(id) => <input id={id} value={rf.familyName} onChange={set('familyName')} required maxLength={120} />}</Field>
            <Field label={t('piGiven')}>{(id) => <input id={id} value={rf.givenName} onChange={set('givenName')} required maxLength={120} />}</Field>
            <Field label={t('piBirth')}>{(id) => <input id={id} type="date" value={rf.birthDate} onChange={set('birthDate')} required />}</Field>
            <Field label={t('piGender')}>{(id) => <select id={id} value={rf.gender} onChange={set('gender')}>{['female', 'male', 'other', 'unknown'].map((g) => <option key={g} value={g}>{t(`pig.${g}` as Key)}</option>)}</select>}</Field>
            <Field label={t('piPhone')}>{(id) => <input id={id} value={rf.phone} onChange={set('phone')} pattern="[0-9+ ]{6,20}" />}</Field>
          </Form>{register.status}
      </Entry>}
    </Page>
  );
}

export function PatientIdentityRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const d = useLoad(() => api<Detail>('GET', `${A}/records/${encodeURIComponent(id ?? '')}`), [id]);
  const key = useRequestKey();
  const day = useDay();
  const act = useAction();
  const [reason, setReason] = useState('');
  const [evidence, setEvidence] = useState('');
  const [psn, setPsn] = useState('');
  const run = async (f: () => Promise<unknown>) => { const v = await act.run(f); if (v) { key.done(); d.reload(); } };
  const merge = (k: Cand, rec: Rec, otherVersion: number) => run(() => api('POST', `${A}/merges`, { changeId: key.forContent({ k: k.candidateId, reason, evidence }), candidateId: k.candidateId, survivorRecordId: rec.recordId, targetVersion: rec.linkVersion, otherVersion, reasonCode: reason, evidenceRef: evidence }));
  const unmerge = (rec: Rec) => run(() => api('POST', `${A}/records/${rec.recordId}/unmerge`, { changeId: key.forContent({ u: rec.recordId, reason, evidence }), linkVersion: rec.linkVersion, reasonCode: reason, evidenceRef: evidence }));
  const dismiss = (k: Cand) => run(() => api('POST', `${A}/candidates/${k.candidateId}/dismiss`, { reasonCode: reason }));
  const decide = (c: Change, decision: string) => run(() => api('POST', `${A}/changes/${c.changeId}/decision`, { decision, reasonCode: reason }));
  const national = (rec: Rec) => run(() => api('POST', `${A}/records/${rec.recordId}/national-link`, { nationalPseudonym: psn }));
  return (
    <Page areaKey="identityPatients" kind="record" title={t('recordTitle', { area: t('nav.identityPatients') })} recordLabel={d.data ? name(d.data.record) : undefined}>
      <Async load={d}>{(x) => {
        const r = x.record;
        if (!r) return <p className="muted" role="status">{t('none')}</p>;
        return (<>
          <Section title={name(r)}>
            <Facts items={[[t('status'), <St key="s" s={r.status} />], [t('piBirth'), day(r.birthDate)], [t('piGender'), t(`pig.${r.gender}` as Key)], [t('piSource'), <Two key="o" main={codeText(r.sourceNamespace)} sub={r.sourcePatientRef} />], [t('piIdentifier'), <Two key="i" main={r.identifierValue} sub={codeText(r.identifierIssuer)} />],
              [t('piNational'), r.nationalLinked ? t('piYes') : t('piNo')], [t('piVersion'), String(r.linkVersion)], [t('piRegistered'), when(r.createdAt, lang)], [t('piAsOf'), when(x.asOf, lang)]]} />
            <NextStep>{t((x.changes ?? []).some((c) => c.state === 'PROPOSED') ? 'pgx.piDecide' : (x.candidates ?? []).some((c) => c.state === 'OPEN') ? 'pgx.piCompare' : 'pgx.nothing')}</NextStep>
          </Section>
          {(can('identity.patients.review') || can('identity.patients.decide')) && (
            <Section title={t('piDecisionInputs')}>
              <div className="pg-two">
              <Field label={t('piReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>
              <Field label={t('piEvidence')}>{(fid) => <input id={fid} value={evidence} onChange={(e) => setEvidence(e.target.value)} />}</Field>
              </div>
            </Section>)}
          {(x.changes ?? []).length > 0 && <Section title={t('piChanges')}>
            {(
              <Table caption={t('piChanges')} head={[t('piKind'), t('piReason'), t('piEvidence'), t('piProposedBy'), t('status'), t('actions')]}
                rows={(x.changes ?? []).map((c) => [t(`pik.${c.kind}` as Key), reasonText(c.reasonCode, lang), <Clip key="e">{c.evidenceRef}</Clip>, <Person key="p">{c.proposedBy}</Person>, <St key="s" s={c.state} />,
                  c.state === 'PROPOSED' && can('identity.patients.decide') ? <span key="a" className="row-actions">
                    <button className="btn small" disabled={!reason || act.busy} onClick={() => decide(c, 'APPROVED')}>{t('approve')}</button>
                    <button className="btn small" disabled={!reason || act.busy} onClick={() => decide(c, 'REJECTED')}>{t('reject')}</button></span> : ''])} />)}
          </Section>}
          <Section title={t('piCandidates')}>
            {(x.candidates ?? []).length === 0 ? <p className="muted">{t('piNoCandidates')}</p> : (
              <Table caption={t('piCandidates')} head={[t('piOther'), t('piScore'), t('piClass'), t('piEvidenceCol'), t('status'), t('actions')]}
                rows={(x.candidates ?? []).map((k) => { const other = k.recordA === r.recordId ? k.recordB : k.recordA; return [
                  <Link key="o" to={paths.record('identityPatients', other)}>{t('openRecord')}</Link>, `${Math.round(k.score * 100)} %`, t(`pic.${k.classification}` as Key), <Clip key="m">{k.matchEvidence}</Clip>, <St key="s" s={k.state} />,
                  k.state === 'OPEN' && can('identity.patients.review') ? <span key="a" className="row-actions">
                    <button className="btn small" disabled={!reason || !evidence || act.busy} onClick={async () => { const o = await api<Detail>('GET', `${A}/records/${other}`); await merge(k, r, o.record.linkVersion); }}>{t('piMerge')}</button>
                    <button className="btn small" disabled={!reason || act.busy} onClick={() => dismiss(k)}>{t('piDismiss')}</button></span> : '']; })} />)}
          </Section>
          <Section title={t('piMembers')}>
            <Table caption={t('piMembers')} head={[t('piName'), t('piSource'), t('piIdentifier'), t('actions')]}
              rows={(x.linkMembers ?? []).map((m) => [name(m), <Two key="o" main={codeText(m.sourceNamespace)} sub={m.sourcePatientRef} />, <Two key="i" main={m.identifierValue} sub={codeText(m.identifierIssuer)} />,
                (x.linkMembers ?? []).length > 1 && can('identity.patients.review') ? <button key="u" className="btn small" disabled={!reason || !evidence || act.busy} onClick={() => unmerge(m)}>{t('piUnmerge')}</button> : ''])} />
          </Section>
          {(x.corrections ?? []).length > 0 && <Section title={t('piCorrections')}>
            {(
              <Table caption={t('piCorrections')} head={[t('piRegistered'), t('status')]} rows={(x.corrections ?? []).map((c) => [when(c.createdAt, lang), t('piNotSent')])} />)}
          </Section>}
          {can('identity.patients.decide') && !r.nationalLinked && (
            <Entry title={t('piNationalLink')}>
              <p className="muted">{t('piNationalNote')}</p>
              <Field label={t('piPseudonym')}>{(fid) => <input id={fid} value={psn} onChange={(e) => setPsn(e.target.value)} pattern="psn:[A-Za-z0-9_.\-]{8,116}" />}</Field>
              <button className="btn small" disabled={!psn || act.busy} onClick={() => national(r)}>{t('piNationalDo')}</button>
            </Entry>)}
          {act.status}
        </>);
      }}</Async>
    </Page>
  );
}

export function PatientIdentityReports() {
  const { t, lang, can } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${A}/report`));
  const permits = useLoad(() => api<Permit[]>('GET', `${A}/permits`));
  const key = useRequestKey();
  const act = useAction();
  const [pf, setPf] = useState({ sourceNamespace: '', permitRef: '' });
  const doPermit = async () => { const permitId = key.forContent(pf); const v = await act.run(() => api('POST', `${A}/permits`, { permitId, ...pf })); if (v) { key.done(); permits.reload(); r.reload(); } };
  const pct = (v: number | null) => (v === null ? '—' : `${v} %`);
  return (
    <Page areaKey="identityPatients" kind="reports" title={t('reportsTitle', { area: t('nav.identityPatients') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('piReportTitle')}>
          <p className="muted pg-note">{t('piFreshness', { when: when(x.asOf, lang), open: x.openCandidates })}</p>
          <div className="pg-report-chart"><Bars label={t('piReportTitle')} bars={[{ name: t('piRepLinked'), value: x.linkedRecords }, { name: t('piRepUnmatched'), value: x.unmatchedSources }, { name: t('piRepOpen'), value: x.openCandidates, act: true }, { name: t('piRepDismissed'), value: x.dismissedCandidates }]} /></div>
          <Table caption={t('piReportTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('piRepRecords'), String(x.sourceRecords)], [t('piRepLinks'), String(x.links)], [t('piRepLinked'), String(x.linkedRecords)], [t('piRepUnmatched'), String(x.unmatchedSources)],
            [t('piRepOpen'), String(x.openCandidates)], [t('pic.AUTO_MATCH'), String(x.openAutoMatch)], [t('pic.PROBABLE_REVIEW'), String(x.openProbable)], [t('pic.IDENTIFIER_ONLY'), String(x.openIdentifierOnly)],
            [t('piRepDismissed'), String(x.dismissedCandidates)], [t('piRepMerges'), String(x.mergesApproved)], [t('piRepUnmerges'), String(x.unmergesApproved)], [t('piRepRejected'), String(x.changesRejected)],
            [t('piRepPending'), String(x.pendingChanges)], [t('piRepCorrections'), String(x.correctionsRecorded)], [t('piRepNational'), String(x.nationalLinks)], [t('piRepRate'), pct(x.duplicateCandidatePercent)]]} />
        </Section>
        <Section title={t('piBySource')}>
          {(x.byNamespace ?? []).length === 0 ? <p className="muted">{t('piNone')}</p> : <Table caption={t('piBySource')} head={[t('piNamespace'), t('piRepRecords'), t('piRepUnmatched'), t('piPermitted')]}
            rows={(x.byNamespace ?? []).map((n) => [n.sourceNamespace, String(n.records), String(n.unmatched), n.nationalPermit ? t('piYes') : t('piNo')])} />}
        </Section></>)}</Async>
      <Section title={t('piPermits')}>
        <Async load={permits}>{(rows) => rows.length === 0 ? <p className="muted">{t('piNone')}</p> : <Table caption={t('piPermits')} head={[t('piNamespace'), t('piPermitRef'), t('piRegistered')]} rows={rows.map((p) => [p.sourceNamespace, p.permitRef, when(p.createdAt, lang)])} />}</Async>
      </Section>
      {can('identity.patients.permit') && <Entry title={t('piPermitDo')}>
          <Form busy={act.busy} submitLabel={t('piPermitDo')} onSubmit={doPermit}>
            <Field label={t('piNamespace')}>{(id) => <input id={id} value={pf.sourceNamespace} onChange={(e) => setPf({ ...pf, sourceNamespace: e.target.value })} required pattern="[a-z0-9][a-z0-9_.:\-]{1,79}" />}</Field>
            <Field label={t('piPermitRef')}>{(id) => <input id={id} value={pf.permitRef} onChange={(e) => setPf({ ...pf, permitRef: e.target.value })} required />}</Field>
          </Form>{act.status}
      </Entry>}
      {r.data && <ReportExport path={`${A}/report/export`} filename="identity-patients-report.csv" />}
    </Page>
  );
}
