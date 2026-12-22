import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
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

function RecTable({ rows, caption }: { rows: Rec[]; caption: string }) {
  const { t } = useSession();
  return <Table caption={caption} head={[t('piName'), t('piBirth'), t('piSource'), t('piIdentifier'), t('status'), t('actions')]}
    rows={rows.map((x) => [name(x), x.birthDate, `${x.sourceNamespace} · ${x.sourcePatientRef}`, `${x.identifierIssuer} · ${x.identifierValue}`, <St key="s" s={x.status} />,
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
  const [sf, setSf] = useState({ identifierIssuer: '', identifierValue: '' });
  const [found, setFound] = useState<Rec[] | null>(null);
  const search = useAction(); const register = useAction();
  const [rf, setRf] = useState({ sourceNamespace: '', sourcePatientRef: '', identifierIssuer: '', identifierValue: '', familyName: '', givenName: '', birthDate: '', gender: 'unknown', phone: '' });
  const doSearch = async () => { const v = await search.run(() => api<{ items: Rec[] }>('POST', `${A}/search`, sf)); if (v) setFound(v.items); };
  const doRegister = async () => { const recordId = key.forContent(rf); const v = await register.run(() => api<Registration>('POST', `${A}/records`, { recordId, ...rf, phone: rf.phone || null })); if (v) { key.done(); nav(paths.record('identityPatients', v.record?.recordId)); } };
  const set = (k: keyof typeof rf) => (e: { target: { value: string } }) => setRf({ ...rf, [k]: e.target.value });
  return (
    <Page areaKey="identityPatients" kind="workspace" title={t('nav.identityPatients')} description={t('desc.identityPatients')}>
      <Notice kind="info" role="note">{t('piNote')}</Notice>
      <Section title={t('piSearch')}>
        <Form busy={search.busy} submitLabel={t('piSearchDo')} onSubmit={doSearch}>
          <Field label={t('piIssuer')}>{(id) => <input id={id} value={sf.identifierIssuer} onChange={(e) => setSf({ ...sf, identifierIssuer: e.target.value })} required pattern={CODE} />}</Field>
          <Field label={t('piValue')}>{(id) => <input id={id} value={sf.identifierValue} onChange={(e) => setSf({ ...sf, identifierValue: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
        </Form>{search.status}
        {found && (found.length === 0 ? <p className="muted">{t('piNoMatch')}</p> : <RecTable rows={found} caption={t('piSearchResults')} />)}
      </Section>
      {can('identity.patients.register') && (
        <Section title={t('piRegister')}>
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
        </Section>)}
      <Section title={t('piRecords')}>
        <div className="row-actions">
          <Field label={t('status')}>{(id) => <select id={id} value={filter.status} onChange={(e) => { setCursors([]); setFilter({ ...filter, status: e.target.value }); }}><option value="">{t('piAll')}</option>{['REVIEW', 'LINKED', 'UNMATCHED'].map((s) => <option key={s} value={s}>{t(`pis.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('piFrom')}>{(id) => <input id={id} type="date" value={filter.periodStart} onChange={(e) => { setCursors([]); setFilter({ ...filter, periodStart: e.target.value }); }} />}</Field>
          <Field label={t('piTo')}>{(id) => <input id={id} type="date" value={filter.periodEnd} onChange={(e) => { setCursors([]); setFilter({ ...filter, periodEnd: e.target.value }); }} />}</Field>
        </div>
        <Async load={list}>{(p) => (<>
          <p className="muted">{t('piFreshness', { when: when(p.asOf, lang), open: p.openCandidates })}</p>
          {(p.items ?? []).length === 0 ? <p className="muted">{t('piNone')}</p> : <RecTable rows={p.items} caption={t('piRecords')} />}
          <div className="row-actions">
            {cursors.length > 0 && <button className="btn small" onClick={() => setCursors(cursors.slice(0, -1))}>{t('piPrev')}</button>}
            {p.nextCursor && <button className="btn small" onClick={() => setCursors([...cursors, p.nextCursor as string])}>{t('piNext')}</button>}
          </div></>)}</Async>
      </Section>
    </Page>
  );
}

export function PatientIdentityRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const d = useLoad(() => api<Detail>('GET', `${A}/records/${encodeURIComponent(id ?? '')}`), [id]);
  const key = useRequestKey();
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
            <dl className="facts">
              <dt>{t('status')}</dt><dd><St s={r.status} /></dd><dt>{t('piBirth')}</dt><dd>{r.birthDate}</dd><dt>{t('piGender')}</dt><dd>{t(`pig.${r.gender}` as Key)}</dd>
              <dt>{t('piSource')}</dt><dd>{r.sourceNamespace} · {r.sourcePatientRef}</dd><dt>{t('piIdentifier')}</dt><dd>{r.identifierIssuer} · {r.identifierValue}</dd>
              <dt>{t('piVersion')}</dt><dd>{r.linkVersion}</dd><dt>{t('piNational')}</dt><dd>{r.nationalLinked ? t('piYes') : t('piNo')}</dd>
              <dt>{t('piRegistered')}</dt><dd>{when(r.createdAt, lang)}</dd><dt>{t('piAsOf')}</dt><dd>{when(x.asOf, lang)}</dd>
            </dl>
          </Section>
          {(can('identity.patients.review') || can('identity.patients.decide')) && (
            <Section title={t('piDecisionInputs')}>
              <Field label={t('piReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>
              <Field label={t('piEvidence')}>{(fid) => <input id={fid} value={evidence} onChange={(e) => setEvidence(e.target.value)} />}</Field>
            </Section>)}
          <Section title={t('piMembers')}>
            <Table caption={t('piMembers')} head={[t('piName'), t('piSource'), t('piIdentifier'), t('actions')]}
              rows={(x.linkMembers ?? []).map((m) => [name(m), `${m.sourceNamespace} · ${m.sourcePatientRef}`, `${m.identifierIssuer} · ${m.identifierValue}`,
                (x.linkMembers ?? []).length > 1 && can('identity.patients.review') ? <button key="u" className="btn small" disabled={!reason || !evidence || act.busy} onClick={() => unmerge(m)}>{t('piUnmerge')}</button> : ''])} />
          </Section>
          <Section title={t('piCandidates')}>
            {(x.candidates ?? []).length === 0 ? <p className="muted">{t('piNoCandidates')}</p> : (
              <Table caption={t('piCandidates')} head={[t('piOther'), t('piScore'), t('piClass'), t('piEvidenceCol'), t('status'), t('actions')]}
                rows={(x.candidates ?? []).map((k) => { const other = k.recordA === r.recordId ? k.recordB : k.recordA; return [
                  <Link key="o" to={paths.record('identityPatients', other)}>{t('openRecord')}</Link>, k.score.toFixed(3), t(`pic.${k.classification}` as Key), k.matchEvidence, <St key="s" s={k.state} />,
                  k.state === 'OPEN' && can('identity.patients.review') ? <span key="a" className="row-actions">
                    <button className="btn small" disabled={!reason || !evidence || act.busy} onClick={async () => { const o = await api<Detail>('GET', `${A}/records/${other}`); await merge(k, r, o.record.linkVersion); }}>{t('piMerge')}</button>
                    <button className="btn small" disabled={!reason || act.busy} onClick={() => dismiss(k)}>{t('piDismiss')}</button></span> : '']; })} />)}
          </Section>
          <Section title={t('piChanges')}>
            {(x.changes ?? []).length === 0 ? <p className="muted">{t('piNone')}</p> : (
              <Table caption={t('piChanges')} head={[t('piKind'), t('piReason'), t('piEvidence'), t('piProposedBy'), t('status'), t('actions')]}
                rows={(x.changes ?? []).map((c) => [t(`pik.${c.kind}` as Key), c.reasonCode, c.evidenceRef, c.proposedBy, <St key="s" s={c.state} />,
                  c.state === 'PROPOSED' && can('identity.patients.decide') ? <span key="a" className="row-actions">
                    <button className="btn small" disabled={!reason || act.busy} onClick={() => decide(c, 'APPROVED')}>{t('approve')}</button>
                    <button className="btn small" disabled={!reason || act.busy} onClick={() => decide(c, 'REJECTED')}>{t('reject')}</button></span> : ''])} />)}
          </Section>
          <Section title={t('piCorrections')}>
            {(x.corrections ?? []).length === 0 ? <p className="muted">{t('piNone')}</p> : (
              <Table caption={t('piCorrections')} head={[t('piRegistered'), t('status')]} rows={(x.corrections ?? []).map((c) => [when(c.createdAt, lang), t('piNotSent')])} />)}
          </Section>
          {can('identity.patients.decide') && !r.nationalLinked && (
            <Section title={t('piNationalLink')}>
              <p className="muted">{t('piNationalNote')}</p>
              <Field label={t('piPseudonym')}>{(fid) => <input id={fid} value={psn} onChange={(e) => setPsn(e.target.value)} pattern="psn:[A-Za-z0-9_.\-]{8,116}" />}</Field>
              <button className="btn small" disabled={!psn || act.busy} onClick={() => national(r)}>{t('piNationalDo')}</button>
            </Section>)}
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
          <p className="muted">{t('piFreshness', { when: when(x.asOf, lang), open: x.openCandidates })}</p>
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
        {can('identity.patients.permit') && (
          <Form busy={act.busy} submitLabel={t('piPermitDo')} onSubmit={doPermit}>
            <Field label={t('piNamespace')}>{(id) => <input id={id} value={pf.sourceNamespace} onChange={(e) => setPf({ ...pf, sourceNamespace: e.target.value })} required pattern="[a-z0-9][a-z0-9_.:\-]{1,79}" />}</Field>
            <Field label={t('piPermitRef')}>{(id) => <input id={id} value={pf.permitRef} onChange={(e) => setPf({ ...pf, permitRef: e.target.value })} required />}</Field>
          </Form>)}{act.status}
      </Section>
      {r.data && <ReportExport path={`${A}/report/export`} filename="identity-patients-report.csv" />}
    </Page>
  );
}
