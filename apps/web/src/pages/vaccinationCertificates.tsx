import { useState, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, CheckboxField, Field, Form, Notice, Pager, Section, StatusBadge, Table, useAction, useRequestKey } from '../components/ui';
import { ConfirmButton } from '../components/ConfirmButton';
import { Entry } from '../components/AreaBoard';
import { Facts, NextStep, useDay, vaccineText, WorkList, type Chip } from '../components/Programme';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { reasonText } from '../codes';
import { useSession } from '../session';
import { CertificatePage, CertificatePhone, FittedPage } from '../certificates/CertificateCard';
import { design, DISEASES, type CertificateData } from '../certificates/designs';
import { certText, type CertKey } from '../certificates/text';

const V = '/programmes/vaccination-certificates', NS = 'programmes.vaccination-certificates';
interface Product { productId: string; name: string; manufacturer: string }
interface Rule { ruleId: string; diseaseCode: string; vaccineCode: string; dosesRequired: number; validAfterDays: number; validDays: number | null; international: boolean; basisRef: string; products: Product[]; proposedBy: string; state: string; inForce: boolean }
interface Certificate extends CertificateData { certificateId: string; doseId: string; cancelReason: string | null }
interface Dose { doseId: string; vaccineCode: string; doseNumber: number; administeredAt: string; voided: boolean }
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}', REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const TONE: Record<string, 'success' | 'warning' | 'danger' | 'neutral'> = { VALID: 'success', NOT_YET_VALID: 'warning', EXPIRED: 'neutral', CANCELLED: 'danger' };

function useCert() { const { lang } = useSession(); return (k: CertKey) => certText(lang, k); }
function State({ state }: { state: string }) { const t = useCert(); return <StatusBadge text={t(`state.${state}` as CertKey)} tone={TONE[state] ?? 'neutral'} />; }
const row = (c: Certificate, lang: 'en' | 'fr', t: (k: CertKey) => string, day: (d: string) => string): ReactNode[] => [c.number, c.holderName, lang === 'fr' ? design(c.diseaseCode).fr : design(c.diseaseCode).en, day(c.givenOn), <State key="s" state={c.state} />, <Link key="o" className="btn small" to={paths.record('programmesCertificates', c.certificateId)}>{t('s.open')}</Link>];
function List({ rows, caption }: { rows: Certificate[]; caption: string }) {
  const t = useCert(), day = useDay(), { lang } = useSession();
  return <Table paged caption={caption} head={[t('number'), t('name'), t('vaccination'), t('given'), t('s.state'), t('s.open')]} rows={rows.map((c) => row(c, lang, t, day))} />;
}

export function CertificatesWorkspace() {
  const { t: g } = useSession(), t = useCert();
  const list = usePagedList<Certificate>(V, 100);
  const chips: Chip<Certificate>[] = ['VALID', 'NOT_YET_VALID', 'EXPIRED', 'CANCELLED'].map((s) => ({ value: s, label: t(`state.${s}` as CertKey), test: (c) => c.state === s }));
  const day = useDay(), { lang } = useSession();
  return (
    <Page areaKey="programmesCertificates" kind="workspace" title={g('nav.programmesCertificates')} description={g('desc.programmesCertificates')}>
      <Section title={t('s.list')}>
        <WorkList list={list} caption={t('s.list')} chips={chips} text={(c) => `${c.number} ${c.holderName}`} searchLabel={g('pgx.certSearch')} emptyTitle={t('s.none')} emptyText={g('pgx.certNoneSay')}
          head={[t('number'), t('name'), t('vaccination'), t('given'), t('s.state'), t('s.open')]} row={(c) => row(c, lang, t, day)} />
      </Section>
      <Rules />
    </Page>
  );
}

function Rules() {
  const { t: g, can, lang, subject } = useSession(), t = useCert();
  const rules = useLoad(() => api<Rule[]>('GET', `${V}/rules`)), propose = useAction(), decide = useAction(), key = useRequestKey();
  const [f, setF] = useState({ diseaseCode: DISEASES[0], vaccineCode: '', doses: '1', after: '', days: '', international: false, basisRef: '', products: '' }), [approval, setApproval] = useState('');
  const submit = async () => {
    const products = f.products.split('\n').map((l) => l.split(';').map((x) => x.trim())).filter((x) => x[0]).map(([productId, name, manufacturer]) => ({ productId, name, manufacturer }));
    if (await propose.run(() => api<Rule>('POST', `${V}/rules`, { ruleId: key.forContent(f), diseaseCode: f.diseaseCode, vaccineCode: f.vaccineCode, dosesRequired: Number(f.doses), validAfterDays: Number(f.after), validDays: f.days ? Number(f.days) : null, international: f.international, basisRef: f.basisRef, products }))) { key.done(); rules.reload(); }
  };
  const act = async (id: string, decision: string) => { if (await decide.run(() => api<Rule>('POST', `${V}/rules/${encodeURIComponent(id)}/decision`, { decision, approvalRef: approval }))) rules.reload(); };
  const name = (c: string) => (lang === 'fr' ? design(c).fr : design(c).en), mayDecide = can(`${NS}.rules.decide`);
  return (<>
    <Section title={t('s.rules')}>
      {mayDecide && (rules.data ?? []).some?.((r) => r.state === 'PROPOSED') && <div className="pg-reason"><Field label={g('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REF} />}</Field></div>}
      <Async load={rules}>{(rows) => (!Array.isArray(rows) || rows.length === 0 ? <p className="muted">{t('s.noRules')}</p> : (
        <Table caption={t('s.rules')} head={[t('s.disease'), t('vaccine'), t('s.doses'), t('s.after'), t('s.for'), g('status'), g('actions')]} rows={rows.map((r) => [name(r.diseaseCode), (r.products ?? []).map((p) => p.name).join(', ') || r.vaccineCode, r.dosesRequired, r.validAfterDays, r.validDays ?? t('life'),
          <StatusBadge key="s" text={r.inForce ? t('s.inForce') : t(r.state === 'PROPOSED' ? 's.proposed' : r.state === 'REJECTED' ? 's.rejected' : 's.replaced')} tone={r.inForce ? 'success' : r.state === 'PROPOSED' ? 'info' : 'neutral'} />,
          r.state === 'PROPOSED' && mayDecide && r.proposedBy !== subject ? <span key="a" className="row-actions"><button type="button" className="btn small" disabled={!approval || decide.busy} onClick={() => act(r.ruleId, 'APPROVE')}>{g('approve')}</button><button type="button" className="btn small" disabled={!approval || decide.busy} onClick={() => act(r.ruleId, 'REJECT')}>{g('reject')}</button></span> : ''])} />))}</Async>
      {decide.status}
      <p className="muted pg-note">{t('s.rulesHelp')}</p>
    </Section>
    {can(`${NS}.rules.propose`) && <Entry title={t('s.propose')}>
        <Form busy={propose.busy} submitLabel={t('s.propose')} onSubmit={submit}>
          <Field label={t('s.disease')}>{(id) => <select id={id} value={f.diseaseCode} onChange={(e) => setF({ ...f, diseaseCode: e.target.value })}>{DISEASES.map((d) => <option key={d} value={d}>{name(d)}</option>)}</select>}</Field>
          <Field label={t('s.vaccineCode')}>{(id) => <input id={id} value={f.vaccineCode} onChange={(e) => setF({ ...f, vaccineCode: e.target.value })} required pattern={CODE} />}</Field>
          <Field label={t('s.doses')}>{(id) => <input id={id} type="number" min={1} max={10} value={f.doses} onChange={(e) => setF({ ...f, doses: e.target.value })} required />}</Field>
          <Field label={t('s.after')}>{(id) => <input id={id} type="number" min={0} max={365} value={f.after} onChange={(e) => setF({ ...f, after: e.target.value })} required />}</Field>
          <Field label={t('s.for')} hint={t('s.forHint')}>{(id) => <input id={id} type="number" min={1} max={36500} value={f.days} onChange={(e) => setF({ ...f, days: e.target.value })} />}</Field>
          <CheckboxField label={t('s.isIntl')} checked={f.international} onChange={(international) => setF({ ...f, international })} />
          <Field label={t('s.basis')}>{(id) => <input id={id} value={f.basisRef} onChange={(e) => setF({ ...f, basisRef: e.target.value })} required pattern={REF} />}</Field>
          <Field label={t('s.products')}>{(id) => <textarea id={id} rows={3} value={f.products} onChange={(e) => setF({ ...f, products: e.target.value })} required />}</Field>
        </Form>
      {propose.status}
    </Entry>}
  </>);
}

export function CertificateRecordPage({ id }: { id?: string }) {
  const { t: g, can, lang } = useSession(), t = useCert();
  const load = useLoad(() => api<Certificate>('GET', `${V}/${encodeURIComponent(id ?? '')}`), [id]), step = useAction();
  const [changed, setChanged] = useState<Certificate | null>(null), [why, setWhy] = useState(''), [view, setView] = useState<'page' | 'phone'>(() => (window.innerWidth < 900 ? 'phone' : 'page'));
  const day = useDay();
  const c = changed ?? load.data, ready = c && typeof c.signedText === 'string' && typeof c.fingerprint === 'string' ? c : null;
  return (
    <Page areaKey="programmesCertificates" kind="record" title={g('recordTitle', { area: g('nav.programmesCertificates') })} recordLabel={ready?.number}>
      <Async load={load}>{() => null}</Async>
      {ready && (<>
        <Section title={ready.number}>
          <Facts items={[[t('s.state'), <State key="s" state={ready.state} />], [t('name'), ready.holderName], [t('vaccination'), lang === 'fr' ? design(ready.diseaseCode).fr : design(ready.diseaseCode).en], [t('given'), day(ready.givenOn)]]} />
          {ready.state === 'VALID' && <NextStep>{g('pgx.certHand')}</NextStep>}
          {ready.state === 'CANCELLED' && <Notice kind="warning">{t('s.cancelled')} {ready.cancelReason && reasonText(ready.cancelReason, lang)}</Notice>}
          <div className="row-actions" role="group" aria-label={t('s.view')}><button type="button" className="btn small" aria-pressed={view === 'page'} onClick={() => setView('page')}>{t('s.desktop')}</button><button type="button" className="btn small" aria-pressed={view === 'phone'} onClick={() => setView('phone')}>{t('s.phone')}</button>
            {ready.state !== 'CANCELLED' && <button type="button" className="btn small primary" onClick={() => window.print()}>{t('s.print')}</button>}</div>
          {view === 'page' ? <FittedPage c={ready} lang={lang} /> : <CertificatePhone c={ready} lang={lang} live={ready.state !== 'CANCELLED'} />}
        </Section>
        {ready.state !== 'CANCELLED' && createPortal(<div className="cert-print" aria-hidden="true"><style>{'@page { size: A4 landscape; margin: 0; }'}</style><CertificatePage c={ready} lang={lang} /></div>, document.body)}
        {ready.state !== 'CANCELLED' && can(`${NS}.issue`) && <Entry title={t('s.cancel')}><div className="pg-reason"><Field label={t('s.cancelWhy')} hint={g('cmWhyHint')}>{(fid) => <input id={fid} value={why} onChange={(e) => setWhy(e.target.value)} pattern={CODE} />}</Field></div><ConfirmButton label={t('s.cancel')} disabled={!why || step.busy} onConfirm={async () => { const r = await step.run(() => api<Certificate>('POST', `${V}/${encodeURIComponent(ready.certificateId)}/cancellation`, { reasonCode: why })); if (r) setChanged(r); }} />{step.status}</Entry>}
      </>)}
    </Page>
  );
}

/** On a person's immunisation record: their certificates, and issuing one for a recorded dose. */
export function PersonCertificates({ personId, doses }: { personId: string; doses: Dose[] }) {
  const { can, lang } = useSession(), t = useCert(), issue = `${NS}.issue`;
  const list = usePagedList<Certificate>(can(`${NS}.read`) ? `${V}?personId=${encodeURIComponent(personId)}` : null), rules = useLoad(() => (can(issue) ? api<Rule[]>('GET', `${V}/rules`) : Promise.resolve([] as Rule[]))), step = useAction(), key = useRequestKey();
  const [f, setF] = useState({ doseId: '', productId: '', institutionName: '', clinicianName: '', nationality: '', documentType: '', documentNumber: '', guardianName: '' });
  if (!can(`${NS}.read`)) return null;
  const day = useDay();
  const inForce = (Array.isArray(rules.data) ? rules.data : []).filter((r) => r.inForce), rows = Array.isArray(list.data) ? list.data : [];
  const open = doses.filter((d) => !d.voided && inForce.some((r) => r.vaccineCode === d.vaccineCode && d.doseNumber >= r.dosesRequired) && !rows.some((c) => c.doseId === d.doseId && c.state !== 'CANCELLED'));
  const dose = open.find((d) => d.doseId === f.doseId) ?? open[0], products = inForce.find((r) => r.vaccineCode === dose?.vaccineCode)?.products ?? [], productId = products.some((p) => p.productId === f.productId) ? f.productId : products[0]?.productId ?? '';
  const submit = async () => {
    const body = { doseId: dose?.doseId, productId, institutionName: f.institutionName, clinicianName: f.clinicianName, nationality: f.nationality.toUpperCase() || null, documentType: f.documentType || null, documentNumber: f.documentType ? f.documentNumber : null, guardianName: f.guardianName || null };
    if (await step.run(() => api<Certificate>('POST', V, { certificateId: key.forContent(body), ...body }))) { key.done(); list.reload(); }
  };
  return (<>
    <Section title={t('s.section')}>
      <Async load={list}>{() => (rows.length === 0 ? <p className="muted">{t('s.none')}</p> : <List rows={rows} caption={t('s.section')} />)}</Async><Pager list={list} count={rows.length} />
      {can(issue) && open.length === 0 && <p className="muted pg-note">{t('s.noDoses')}</p>}
    </Section>
    {can(issue) && open.length > 0 && <Entry title={t('s.issue')}>
        <Form busy={step.busy} submitLabel={t('s.issue')} onSubmit={submit}>
          <Field label={t('s.issueFor')}>{(id) => <select id={id} value={dose?.doseId ?? ''} onChange={(e) => setF({ ...f, doseId: e.target.value })}>{open.map((d) => <option key={d.doseId} value={d.doseId}>{vaccineText(d.vaccineCode, lang)} {d.doseNumber}, {day(d.administeredAt)}</option>)}</select>}</Field>
          <Field label={t('vaccine')}>{(id) => <select id={id} value={productId} onChange={(e) => setF({ ...f, productId: e.target.value })}>{products.map((p) => <option key={p.productId} value={p.productId}>{p.name}, {p.manufacturer}</option>)}</select>}</Field>
          <Field label={t('s.instName')}>{(id) => <input id={id} value={f.institutionName} onChange={(e) => setF({ ...f, institutionName: e.target.value })} required maxLength={120} />}</Field>
          <Field label={t('clinician')}>{(id) => <input id={id} value={f.clinicianName} onChange={(e) => setF({ ...f, clinicianName: e.target.value })} required maxLength={160} />}</Field>
          <Field label={t('s.nat')}>{(id) => <input id={id} value={f.nationality} onChange={(e) => setF({ ...f, nationality: e.target.value })} pattern="[A-Za-z]{3}" />}</Field>
          <Field label={t('s.docType')}>{(id) => <select id={id} value={f.documentType} onChange={(e) => setF({ ...f, documentType: e.target.value })}><option value="">{t('s.noDoc')}</option>{(['PASSPORT', 'NATIONAL_ID', 'OTHER'] as const).map((x) => <option key={x} value={x}>{t(`s.${x}`)}</option>)}</select>}</Field>
          {f.documentType && <Field label={t('s.docNumber')}>{(id) => <input id={id} value={f.documentNumber} onChange={(e) => setF({ ...f, documentNumber: e.target.value })} required pattern="[A-Za-z0-9 ./\-]{3,40}" />}</Field>}
          <Field label={t('guardian')}>{(id) => <input id={id} value={f.guardianName} onChange={(e) => setF({ ...f, guardianName: e.target.value })} maxLength={160} lang={lang} />}</Field>
        </Form>
    </Entry>}
    {step.status}
  </>);
}
