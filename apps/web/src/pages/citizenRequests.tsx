import { useState } from 'react';
import { api } from '../api';
import { Async, CheckboxField, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, uuid } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { useSession } from '../session';
import type { Centre, Conversation } from '../citizen/model';
import { vaccine, weekday, words as citizenWords, type Word } from '../citizen/words';
import type { Key } from '../i18n';
import { reasonText } from '../codes';

const R = '/community/citizen-requests', NS = 'community.citizen-requests';
type Message = Conversation['messages'][number];
interface Item { id: string; about: string; topic: string; centre: string | null; person: string; personId: string; lastBody: string; at: string; waiting: boolean; wanted: string | null; proof: string | null; state: string | null; messages: Message[] }
interface Concern { concernId: string; kind: string; regionCode: string; place: string; since: string; howMany: string; details: string | null; canAnswer: boolean; sentAt: string; steps: { state: string; at: string }[]; messages: Message[] }
interface NoticeItem { noticeId: string; titleEn: string; titleFr: string; bodyEn: string; bodyFr: string; regionCode: string | null; validUntil: string; proposedBy: string; state: string }
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}', rowsOf = <T,>(v: T[] | null): T[] => (Array.isArray(v) ? v : []);
const useBoth = () => { const { lang, t } = useSession(); return { w: citizenWords(lang), t, lang, when: (iso: string) => new Date(iso).toLocaleString(lang === 'fr' ? 'fr-FR' : 'en-GB', { dateStyle: 'medium', timeStyle: 'short' }) }; };

function Talk({ messages }: { messages: Message[] }) {
  const { t, when } = useBoth();
  return <Table caption={t('crTalk')} head={[t('crFrom'), t('crMessage'), t('crWhen')]} rows={rowsOf(messages).map((m) => [t(m.fromStaff ? 'crUs' : 'crCitizen'), m.body, when(m.at)])} />;
}
export function CitizenRequestsWorkspace() {
  const { can } = useSession(), { t } = useBoth();
  return (
    <Page areaKey="communityCitizenRequests" kind="workspace" title={t('nav.communityCitizenRequests')} description={t('desc.communityCitizenRequests')}>
      {can(`${NS}.read`) && <Inbox />}{can(`${NS}.concerns`) && <Concerns />}{can(`${NS}.read`) && <Centres />}{can(`${NS}.read`) && <Texts />}{(can(`${NS}.notices.propose`) || can(`${NS}.notices.decide`)) && <><Notices /><HealthTexts /></>}
    </Page>
  );
}
function Inbox() {
  const { t, w, when } = useBoth(), list = useLoad(() => api<Item[]>('GET', `${R}/inbox`)), [open, setOpen] = useState<Item | null>(null), [text, setText] = useState(''), step = useAction(), key = useRequestKey();
  const show = async (id: string) => { const r = await step.run(() => api<Item>('GET', `${R}/inbox/${encodeURIComponent(id)}`)); if (r) { setOpen(r); setText(''); } };
  const send = async (state?: string) => { if (!open) return; const body = { messageId: key.forContent({ open: open.id, text, state }), body: text, ...(state ? { state } : {}) }; const r = await step.run(() => api<Item>('POST', `${R}/inbox/${encodeURIComponent(open.id)}${state ? '/decision' : ''}`, body)); if (r) { key.done(); setOpen(r); setText(''); list.reload(); } };
  return (
    <Section title={t('crInbox')}><p className="muted">{t('crInboxSay')}</p>
      <Async load={list}>{(d) => (rowsOf(d).length === 0 ? <p className="muted">{t('crNone')}</p> : <Table paged caption={t('crInbox')} head={[t('crCitizen'), t('crAbout'), t('crWhen'), t('status'), t('actions')]} rows={rowsOf(d).map((x) => [x.person, `${x.about === 'CORRECTION' ? `${w('corr')}: ` : ''}${w(x.topic as Word)}${x.centre ? `, ${x.centre}` : ''}`, when(x.at), <StatusBadge key="s" text={x.state && x.state !== 'SENT' ? w(`r${x.state}` as Word) : t(x.waiting ? 'crWaiting' : 'crAnswered')} tone={x.waiting ? 'warning' : 'neutral'} />, <button key="o" type="button" className="btn small" onClick={() => void show(x.id)}>{t('crOpen')}</button>])} />)}</Async>
      {open && <div className="subsection"><h3>{open.person}</h3>{open.wanted && <p>{w('should')}: <b>{open.wanted}</b><br />{w('proof')}: {open.proof}</p>}{open.about === 'CORRECTION' && <p className="muted">{t('crCorrectSay')}</p>}<Talk messages={open.messages} />
        <Form busy={step.busy} submitLabel={t('crAnswer')} onSubmit={() => void send()}><Field label={t('crYourAnswer')} hint={t('crNoName')}>{(id) => <textarea id={id} rows={3} maxLength={1000} required value={text} onChange={(e) => setText(e.target.value)} />}</Field></Form>
        {open.about === 'CORRECTION' && open.state === 'SENT' && <div className="row-actions"><button type="button" className="btn" disabled={!text.trim() || step.busy} onClick={() => void send('DONE')}>{t('crDone')}</button><button type="button" className="btn" disabled={!text.trim() || step.busy} onClick={() => void send('REFUSED')}>{t('crRefuse')}</button></div>}</div>}
      {step.status}</Section>
  );
}
function Concerns() {
  const { t, w, when } = useBoth(), list = useLoad(() => api<Concern[]>('GET', `${R}/concerns`)), [open, setOpen] = useState<Concern | null>(null), [text, setText] = useState(''), [ref, setRef] = useState(''), step = useAction(), key = useRequestKey();
  const last = (c: Concern) => rowsOf(c.steps).at(-1)?.state ?? 'SENT';
  const show = async (id: string) => { const r = await step.run(() => api<Concern>('GET', `${R}/concerns/${encodeURIComponent(id)}`)); if (r) { setOpen(r); setText(''); list.reload(); } };
  const act = async (state: string) => { if (!open) return; const r = await step.run(() => api<Concern>('POST', `${R}/concerns/${encodeURIComponent(open.concernId)}`, { state, reference: ref || null, messageId: key.forContent({ open: open.concernId, text, state }), body: text || null })); if (r) { key.done(); setOpen(r); setText(''); list.reload(); } };
  return (
    <Section title={t('crConcerns')}><p className="muted">{t('crConcernsSay')}</p>
      <Async load={list}>{(d) => (rowsOf(d).length === 0 ? <p className="muted">{t('crNone')}</p> : <Table paged caption={t('crConcerns')} head={[t('crAbout'), w('where'), w('many'), t('crWhen'), t('status'), t('actions')]} rows={rowsOf(d).map((c) => [w(c.kind as Word), `${c.place} (${c.regionCode})`, w(c.howMany as Word), when(c.sentAt), <StatusBadge key="s" text={w(`st${last(c)}` as Word)} tone={last(c) === 'SENT' ? 'warning' : last(c) === 'CLOSED' ? 'neutral' : 'info'} />, <button key="o" type="button" className="btn small" onClick={() => void show(c.concernId)}>{t('crOpen')}</button>])} />)}</Async>
      {open && <div className="subsection"><h3>{w(open.kind as Word)}, {open.place}</h3><p>{w('since')} {open.since}. {w('many')} {w(open.howMany as Word)}.</p>{open.details && <p>{open.details}</p>}{open.canAnswer ? <Talk messages={open.messages} /> : <p className="muted">{t('crUnnamed')}</p>}
        {open.canAnswer && <Field label={t('crYourAnswer')} hint={t('crNoName')}>{(id) => <textarea id={id} rows={3} maxLength={1000} value={text} onChange={(e) => setText(e.target.value)} />}</Field>}
        {!['REFERRED', 'CLOSED'].includes(last(open)) && <Field label={t('crReference')} hint={t('crReferenceHint')}>{(id) => <input id={id} value={ref} pattern={REF} onChange={(e) => setRef(e.target.value)} />}</Field>}
        <div className="row-actions">{open.canAnswer && <button type="button" className="btn" disabled={!text.trim() || step.busy} onClick={() => void act('READ')}>{t('crAnswer')}</button>}{!['REFERRED', 'CLOSED'].includes(last(open)) && <button type="button" className="btn" disabled={!ref || step.busy} onClick={() => void act('REFERRED')}>{t('crRefer')}</button>}{last(open) !== 'CLOSED' && <button type="button" className="btn" disabled={step.busy} onClick={() => void act('CLOSED')}>{t('crClose')}</button>}</div></div>}
      {step.status}</Section>
  );
}
const DAYS = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'];
function Centres() {
  const { t, w, lang } = useBoth(), list = useLoad(() => api<Centre[]>('GET', `${R}/centres`)), step = useAction(), [f, setF] = useState({ facilityId: '', name: '', place: '', days: ['MON'] as string[], opens: '08:00', closes: '13:00', vaccines: '', listed: true });
  const save = async () => { if (await step.run(() => api<Centre[]>('POST', `${R}/centres`, { ...f, opens: f.opens.slice(0, 5), closes: f.closes.slice(0, 5), vaccines: f.vaccines.split(/[\s,]+/).filter(Boolean) }))) list.reload(); };
  return (
    <Section title={t('crCentres')}><p className="muted">{t('crCentresSay')}</p>
      <Async load={list}>{(d) => (rowsOf(d).length === 0 ? <p className="muted">{t('crNone')}</p> : <Table paged caption={t('crCentres')} head={[t('crCentreName'), t('crPlace'), w('days'), w('given2'), t('actions')]} rows={rowsOf(d).map((c) => [c.name, c.place, `${c.days.map((x) => weekday(x, lang)).join(', ')}, ${w('hours', { a: c.opens, b: c.closes })}`, c.vaccines.map((v) => vaccine(v, lang)).join(', '), <button key="e" type="button" className="btn small" onClick={() => setF({ facilityId: c.centreId, name: c.name, place: c.place, days: c.days, opens: c.opens, closes: c.closes, vaccines: c.vaccines.join(', '), listed: true })}>{t('crChange')}</button>])} />)}</Async>
      <Form busy={step.busy} submitLabel={t('crSaveCentre')} onSubmit={() => void save()}>
        <Field label={t('crFacility')} hint={t('crFacilityHint')}>{(id) => <input id={id} required pattern="[0-9a-fA-F\\-]{36}" value={f.facilityId} onChange={(e) => setF({ ...f, facilityId: e.target.value.trim() })} />}</Field><Field label={t('crCentreName')}>{(id) => <input id={id} required maxLength={120} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />}</Field><Field label={t('crPlace')}>{(id) => <input id={id} required maxLength={120} value={f.place} onChange={(e) => setF({ ...f, place: e.target.value })} />}</Field>
        <fieldset><legend>{w('days')}</legend>{DAYS.map((d) => <CheckboxField key={d} label={weekday(d, lang)} checked={f.days.includes(d)} onChange={(on) => setF({ ...f, days: on ? [...f.days, d] : f.days.filter((x) => x !== d) })} />)}</fieldset>
        <Field label={t('crOpens')}>{(id) => <input id={id} type="time" required value={f.opens} onChange={(e) => setF({ ...f, opens: e.target.value })} />}</Field><Field label={t('crCloses')}>{(id) => <input id={id} type="time" required value={f.closes} onChange={(e) => setF({ ...f, closes: e.target.value })} />}</Field>
        <Field label={t('crVaccineCodes')} hint={t('crVaccineHint')}>{(id) => <input id={id} required value={f.vaccines} onChange={(e) => setF({ ...f, vaccines: e.target.value })} />}</Field><CheckboxField label={t('crListed')} checked={f.listed} onChange={(listed) => setF({ ...f, listed })} />
      </Form>{step.status}</Section>
  );
}
function Notices() {
  const { t, lang } = useBoth(), { can, subject } = useSession(), list = useLoad(() => api<NoticeItem[]>('GET', `${R}/notices`)), step = useAction(), key = useRequestKey(), empty = { titleEn: '', titleFr: '', bodyEn: '', bodyFr: '', regionCode: '', validUntil: '' }, [f, setF] = useState(empty), [ref, setRef] = useState('');
  const save = async () => { if (await step.run(() => api<NoticeItem[]>('POST', `${R}/notices`, { noticeId: key.forContent(f), ...f, regionCode: f.regionCode || null }))) { key.done(); setF(empty); list.reload(); } };
  const act = async (id: string, state: string) => { if (await step.run(() => api<NoticeItem[]>('POST', `${R}/notices/${encodeURIComponent(id)}/decision`, { state, approvalRef: ref }))) list.reload(); }, text = (k: keyof typeof empty, label: Key, area = false) => <Field label={t(label)}>{(id) => (area ? <textarea id={id} rows={4} required maxLength={2000} value={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.value })} /> : <input id={id} required maxLength={120} value={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.value })} />)}</Field>;
  const decide = can(`${NS}.notices.decide`);
  return (
    <Section title={t('crNotices')}><p className="muted">{t('crNoticesSay')}</p>
      {decide && <Field label={t('grantApproval')}>{(id) => <input id={id} value={ref} pattern={REF} onChange={(e) => setRef(e.target.value)} />}</Field>}
      <Async load={list}>{(d) => (rowsOf(d).length === 0 ? <p className="muted">{t('crNone')}</p> : <Table paged caption={t('crNotices')} head={[t('crTitle'), t('crText'), t('crUntil'), t('status'), t('actions')]} rows={rowsOf(d).map((n) => [lang === 'fr' ? n.titleFr : n.titleEn, lang === 'fr' ? n.bodyFr : n.bodyEn, n.validUntil, <StatusBadge key="s" text={t(`crN${n.state}` as Key)} tone={n.state === 'APPROVED' ? 'success' : n.state === 'PROPOSED' ? 'info' : 'neutral'} />, decide ? <span key="a" className="row-actions">{n.state === 'PROPOSED' && n.proposedBy !== subject && <><button type="button" className="btn small" disabled={!ref || step.busy} onClick={() => void act(n.noticeId, 'APPROVED')}>{t('approve')}</button><button type="button" className="btn small" disabled={!ref || step.busy} onClick={() => void act(n.noticeId, 'REJECTED')}>{t('reject')}</button></>}{n.state === 'APPROVED' && <button type="button" className="btn small" disabled={!ref || step.busy} onClick={() => void act(n.noticeId, 'WITHDRAWN')}>{t('crWithdraw')}</button>}</span> : ''])} />)}</Async>
      {can(`${NS}.notices.propose`) && <Form busy={step.busy} submitLabel={t('crProposeNotice')} onSubmit={() => void save()}>{text('titleEn', 'crTitleEn')}{text('titleFr', 'crTitleFr')}{text('bodyEn', 'crBodyEn', true)}{text('bodyFr', 'crBodyFr', true)}<Field label={t('crRegion')} hint={t('crRegionHint')}>{(id) => <input id={id} value={f.regionCode} onChange={(e) => setF({ ...f, regionCode: e.target.value })} />}</Field><Field label={t('crUntil')}>{(id) => <input id={id} type="date" required value={f.validUntil} onChange={(e) => setF({ ...f, validUntil: e.target.value })} />}</Field></Form>}
      {step.status}</Section>
  );
}
interface HealthText { textId: string; kind: 'DISEASE' | 'VACCINE'; code: string; version: number; nameEn: string; nameFr: string; tipsEn: string[]; tipsFr: string[]; specimen: boolean; proposedBy: string; proposedAt: string; state: string }
const HT_TONE: Record<string, 'success' | 'info' | 'neutral'> = { IN_FORCE: 'success', PROPOSED: 'info' }, linesOf = (s: string) => s.split('\n').map((x) => x.trim()).filter(Boolean);
/** Health advice and the names of diseases and vaccines, as citizens read them. */
function HealthTexts() {
  const { t, lang } = useBoth(), { can, subject } = useSession(), list = useLoad(() => api<HealthText[]>('GET', `${R}/advice`)), step = useAction(), key = useRequestKey(), empty = { kind: 'DISEASE' as HealthText['kind'], code: '', nameEn: '', nameFr: '', tipsEn: '', tipsFr: '' }, [f, setF] = useState(empty), [ref, setRef] = useState(''), fr = lang === 'fr', decide = can(`${NS}.notices.decide`), sick = f.kind === 'DISEASE';
  const body = { ...f, tipsEn: sick ? linesOf(f.tipsEn) : [], tipsFr: sick ? linesOf(f.tipsFr) : [] }, uneven = body.tipsEn.length !== body.tipsFr.length;
  const save = async () => { if (await step.run(() => api<HealthText[]>('POST', `${R}/advice`, { textId: key.forContent(f), ...body }))) { key.done(); setF(empty); list.reload(); } };
  const act = async (id: string, state: string) => { if (await step.run(() => api<HealthText[]>('POST', `${R}/advice/${encodeURIComponent(id)}/decision`, { state, approvalRef: ref }))) list.reload(); };
  const text = (k: 'code' | 'nameEn' | 'nameFr', label: Key, hint?: Key) => <Field label={t(label)} hint={hint && t(hint)}>{(id) => <input id={id} required maxLength={k === 'code' ? 60 : 80} pattern={k === 'code' ? '[A-Za-z0-9][A-Za-z0-9_.\\-]*' : undefined} value={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.value })} />}</Field>, tips = (k: 'tipsEn' | 'tipsFr', label: Key) => <Field label={t(label)} hint={t('crTipsHint')}>{(id) => <textarea id={id} rows={4} maxLength={1000} value={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.value })} />}</Field>;
  return (
    <Section title={t('crAdvice')}><p className="muted">{t('crAdviceSay')}</p>
      {decide && <Field label={t('crAdviceApproval')}>{(id) => <input id={id} value={ref} pattern={REF} onChange={(e) => setRef(e.target.value)} />}</Field>}
      <Async load={list}>{(d) => (rowsOf(d).length === 0 ? <p className="muted">{t('crNone')}</p> : <Table paged caption={t('crAdviceList')} head={[t('crCode2'), t('crShownName'), t('crTips'), t('status'), t('actions')]} rows={rowsOf(d).map((h) => [`${h.code} (${t(`crK${h.kind}` as Key)}, ${t('crVersion', { n: h.version })})`, fr ? h.nameFr : h.nameEn, <>{(fr ? h.tipsFr : h.tipsEn).map((x) => <div key={x}>{x}</div>)}{h.specimen && <b>{t('crSpecimen')}</b>}</>, <StatusBadge key="s" text={t(`crH${h.state}` as Key)} tone={HT_TONE[h.state] ?? 'neutral'} />,
        <span key="a" className="row-actions">{decide && h.state === 'PROPOSED' && h.proposedBy !== subject && <><button type="button" className="btn small" disabled={!ref || step.busy} onClick={() => void act(h.textId, 'APPROVED')}>{t('approve')}</button><button type="button" className="btn small" disabled={!ref || step.busy} onClick={() => void act(h.textId, 'REJECTED')}>{t('reject')}</button></>}{decide && h.state === 'IN_FORCE' && <button type="button" className="btn small" disabled={!ref || step.busy} onClick={() => void act(h.textId, 'WITHDRAWN')}>{t('crWithdraw')}</button>}
          {can(`${NS}.notices.propose`) && <button type="button" className="btn small" onClick={() => setF({ kind: h.kind, code: h.code, nameEn: h.nameEn, nameFr: h.nameFr, tipsEn: h.tipsEn.join('\n'), tipsFr: h.tipsFr.join('\n') })}>{t('crChange')}</button>}</span>])} />)}</Async>
      {can(`${NS}.notices.propose`) && <Form busy={step.busy || uneven} submitLabel={t('crProposeText')} onSubmit={() => void save()}><Field label={t('crKind')}>{(id) => <select id={id} value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value as HealthText['kind'] })}>{(['DISEASE', 'VACCINE'] as const).map((k) => <option key={k} value={k}>{t(`crK${k}` as Key)}</option>)}</select>}</Field>{text('code', 'crCode2', 'crCodeHint')}{text('nameEn', 'crNameEn')}{text('nameFr', 'crNameFr')}{sick && <>{tips('tipsEn', 'crTipsEn')}{tips('tipsFr', 'crTipsFr')}{uneven && <p role="status">{t('crUneven')}</p>}</>}</Form>}
      {step.status}</Section>
  );
}
interface Delivery { available: boolean; sent: number; waiting: number; failures: { textId: string; at: string; reason: string; httpStatus: number | null }[] }
/** Is the sending of text messages working? Counts and failures only: no number and no person. */
function Texts() {
  const { t, lang, when } = useBoth(), list = useLoad(() => api<Delivery>('GET', `${R}/texts`)), step = useAction();
  const again = async (id: string) => { if (await step.run(() => api<Delivery>('POST', `${R}/texts/${encodeURIComponent(id)}/retry`, {}))) list.reload(); };
  return (
    <Section title={t('crTexts')}>
      <Async load={list}>{(d) => <>{d.available ? <p>{t('crTextsCount', { sent: d.sent, waiting: d.waiting })}</p> : <p className="muted">{t('crTextsOff')}</p>}
        {rowsOf(d.failures).length > 0 && <Table paged caption={t('crTextsFailed')} head={[t('crWhen'), t('crReason'), t('actions')]} rows={rowsOf(d.failures).map((x) => [when(x.at), `${reasonText(x.reason, lang)}${x.httpStatus ? ` (${x.httpStatus})` : ''}`, d.available ? <button key="a" type="button" className="btn small" disabled={step.busy} onClick={() => void again(x.textId)}>{t('crTryAgain')}</button> : ''])} />}</>}</Async>
      {step.status}</Section>
  );
}

interface Link { appLinked: boolean; linkedAt: string | null; children: { personId: string; givenName: string; familyName: string; birthDate: string }[] }
/** On the immunisation record: the code that links the citizen's phone, and the children they may see. */
export function CitizenLink({ personId }: { personId: string }) {
  const { can } = useSession(), { t, when } = useBoth(), may = can(`${NS}.link`), load = useLoad(() => (may ? api<Link>('GET', `${R}/people/${encodeURIComponent(personId)}`) : Promise.resolve(null)), [personId]), [now, setNow] = useState<Link | null>(null), step = useAction(), [code, setCode] = useState<{ code: string; expiresAt: string } | null>(null), [seen, setSeen] = useState(''), [kid, setKid] = useState({ childId: '', evidenceRef: '' });
  if (!may) return null;
  const link = now ?? load.data, child = async (childId: string, evidenceRef: string, end: boolean) => { const r = await step.run(() => api<Link>('POST', `${R}/people/${encodeURIComponent(personId)}/children`, { childId, evidenceRef, end })); if (r) { setNow(r); setKid({ childId: '', evidenceRef: '' }); } };
  return (
    <Section title={t('crLink')}><p className="muted">{t('crLinkSay')}</p>{link?.linkedAt && <p>{t('crLinked', { when: when(link.linkedAt) })}</p>}
      <Form busy={step.busy} submitLabel={t('crGiveCode')} onSubmit={() => void step.run(() => api<{ code: string; expiresAt: string }>('POST', `${R}/people/${encodeURIComponent(personId)}/code`, { identityRef: seen })).then((r) => r && setCode(r))}><Field label={t('crIdentity')} hint={t('crIdentityHint')}>{(id) => <input id={id} required pattern={REF} value={seen} onChange={(e) => setSeen(e.target.value)} />}</Field></Form>
      {code && <p role="status">{t('crCode')} <b style={{ fontSize: '1.5rem', letterSpacing: '.08em' }}>{code.code}</b><br />{t('crCodeOnce', { when: when(code.expiresAt) })}</p>}
      {rowsOf(link?.children ?? null).length > 0 && <Table caption={t('crChildren')} head={[t('crChildren'), t('crBorn'), t('actions')]} rows={rowsOf(link!.children).map((c) => [`${c.givenName} ${c.familyName}`, c.birthDate, <button key="e" type="button" className="btn small" disabled={step.busy} onClick={() => void child(c.personId, `end:${uuid()}`, true)}>{t('crEndLink')}</button>])} />}
      <Form busy={step.busy} submitLabel={t('crAddChild')} onSubmit={() => void child(kid.childId, kid.evidenceRef, false)}><Field label={t('crChildId')} hint={t('crChildHint')}>{(id) => <input id={id} required pattern="[0-9a-fA-F\\-]{36}" value={kid.childId} onChange={(e) => setKid({ ...kid, childId: e.target.value.trim() })} />}</Field><Field label={t('crProofSeen')} hint={t('crProofHint')}>{(id) => <input id={id} required pattern={REF} value={kid.evidenceRef} onChange={(e) => setKid({ ...kid, evidenceRef: e.target.value })} />}</Field></Form>
      {step.status}</Section>
  );
}
