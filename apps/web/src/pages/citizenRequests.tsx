import { useState } from 'react';
import { api } from '../api';
import { Async, CheckboxField, EmptyState, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, uuid } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { Figures, useDay, WorkList } from '../components/Programme';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { useSession } from '../session';
import { loc } from '../format';
import type { Centre, Conversation } from '../citizen/model';
import { vaccine, weekday, words as citizenWords, type Word } from '../citizen/words';
import type { Key } from '../i18n';

const R = '/community/citizen-requests', NS = 'community.citizen-requests';
type Message = Conversation['messages'][number];
interface Item { id: string; about: string; topic: string; centre: string | null; person: string; personId: string; lastBody: string; at: string; waiting: boolean; wanted: string | null; proof: string | null; state: string | null; messages: Message[] }
interface Concern { concernId: string; kind: string; regionCode: string; place: string; since: string; howMany: string; details: string | null; canAnswer: boolean; sentAt: string; steps: { state: string; at: string }[]; messages: Message[] }
interface NoticeItem { noticeId: string; titleEn: string; titleFr: string; bodyEn: string; bodyFr: string; regionCode: string | null; validUntil: string; proposedBy: string; state: string }
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}', rowsOf = <T,>(v: T[] | null): T[] => (Array.isArray(v) ? v : []);
const useBoth = () => { const { lang, t } = useSession(); return { w: citizenWords(lang), t, lang, when: (iso: string) => new Date(iso).toLocaleString(loc(lang), { dateStyle: 'medium', timeStyle: 'short' }) }; };

function Talk({ messages }: { messages: Message[] }) {
  const { t, when } = useBoth();
  return <Table caption={t('crTalk')} head={[t('crFrom'), t('crMessage'), t('crWhen')]} rows={rowsOf(messages).map((m) => [t(m.fromStaff ? 'crUs' : 'crCitizen'), m.body, when(m.at)])} />;
}
export function CitizenRequestsWorkspace() {
  const { can } = useSession(), { t } = useBoth(), read = can(`${NS}.read`), hear = can(`${NS}.concerns`);
  // Without the permission nothing is asked for and nothing is counted.
  const inbox = useLoad<Item[] | null>(() => (read ? api<Item[]>('GET', `${R}/inbox`) : Promise.resolve(null)), [read]), concerns = useLoad<Concern[] | null>(() => (hear ? api<Concern[]>('GET', `${R}/concerns`) : Promise.resolve(null)), [hear]);
  return (
    <Page areaKey="communityCitizenRequests" kind="workspace" title={t('nav.communityCitizenRequests')} description={t('desc.communityCitizenRequests')}>
      <Counts inbox={inbox} concerns={concerns} />
      {can(`${NS}.read`) && <Inbox list={inbox} />}{can(`${NS}.concerns`) && <Concerns list={concerns} />}{can(`${NS}.read`) && <Centres />}{(can(`${NS}.notices.propose`) || can(`${NS}.notices.decide`)) && <Notices />}
    </Page>
  );
}
type Loaded<T> = ReturnType<typeof useLoad<T[] | null>>;
/** The server gives at most this many rows of each list; a full list is "that many or more", never an exact count. */
const CAP = 200;
/** A list read whole, in the shape a working list needs. */
const whole = <T,>(l: Loaded<T>) => ({ data: Array.isArray(l.data) ? l.data : null, error: l.error, loading: l.loading, reload: l.reload, denied: false, hasMore: false, loadMore: () => undefined, loadingMore: false, refreshing: false, moreError: null });
function Counts({ inbox, concerns }: { inbox: Loaded<Item>; concerns: Loaded<Concern> }) {
  const { t } = useBoth(), n = <T,>(l: Loaded<T>, f: (x: T) => boolean) => (Array.isArray(l.data) && l.data.length < CAP ? l.data.filter(f).length : null);
  const items: { label: string; value: number | null; tone: 'info' | 'warning' | 'danger' }[] = [Array.isArray(inbox.data) && [{ label: t('crWaiting'), value: n(inbox, (x) => x.waiting), tone: 'warning' as const }, { label: t('pgx.crOpenCorr'), value: n(inbox, (x) => x.about === 'CORRECTION' && x.state === 'SENT'), tone: 'warning' as const }, { label: t('crInbox'), value: n(inbox, () => true), tone: 'info' as const }],
    Array.isArray(concerns.data) && [{ label: t('pgx.crNew'), value: n(concerns, (c) => (rowsOf(c.steps).at(-1)?.state ?? 'SENT') === 'SENT'), tone: 'danger' as const }]].flatMap((x): { label: string; value: number | null; tone: 'info' | 'warning' | 'danger' }[] => x || []);
  return items.length === 0 ? null : <Figures items={items.map((x) => (x.value === null ? { ...x, word: t('pgx.crMany', { n: CAP }) } : x))} />;
}
function Inbox({ list }: { list: Loaded<Item> }) {
  const { t, w, when } = useBoth(), [open, setOpen] = useState<Item | null>(null), [text, setText] = useState(''), step = useAction(), key = useRequestKey();
  const show = async (id: string) => { const r = await step.run(() => api<Item>('GET', `${R}/inbox/${encodeURIComponent(id)}`)); if (r) { setOpen(r); setText(''); } };
  const send = async (state?: string) => { if (!open) return; const body = { messageId: key.forContent({ open: open.id, text, state }), body: text, ...(state ? { state } : {}) }; const r = await step.run(() => api<Item>('POST', `${R}/inbox/${encodeURIComponent(open.id)}${state ? '/decision' : ''}`, body)); if (r) { key.done(); setOpen(r); setText(''); list.reload(); } };
  return (
    <Section title={t('crInbox')}>
      <WorkList list={whole(list)} caption={t('crInbox')} text={(x) => `${x.person} ${x.centre ?? ''}`} searchLabel={t('pgx.crSearch')} emptyTitle={t('crNone')} emptyText={t('pgx.crNoneSay')}
        chips={[{ value: 'WAIT', label: t('crWaiting'), test: (x) => x.waiting }, { value: 'CORR', label: w('corr'), test: (x) => x.about === 'CORRECTION' }, { value: 'DONE', label: t('crAnswered'), test: (x) => !x.waiting }]}
        head={[t('crCitizen'), t('crAbout'), t('crMessage'), t('crWhen'), t('status'), t('actions')]}
        row={(x) => [<strong key="p">{x.person}</strong>, `${x.about === 'CORRECTION' ? `${w('corr')}: ` : ''}${w(x.topic as Word)}${x.centre ? `, ${x.centre}` : ''}`, <span key="m" className="pg-clip" title={x.lastBody}>{x.lastBody}</span>, when(x.at), <StatusBadge key="s" text={x.state && x.state !== 'SENT' ? w(`r${x.state}` as Word) : t(x.waiting ? 'crWaiting' : 'crAnswered')} tone={x.waiting ? 'warning' : 'neutral'} />, <button key="o" type="button" className="btn small" onClick={() => void show(x.id)}>{t('crOpen')}</button>]} />
      {open && <div className="subsection"><h3>{open.person}</h3>{open.wanted && <p>{w('should')}: <b>{open.wanted}</b><br />{w('proof')}: {open.proof}</p>}{open.about === 'CORRECTION' && <p className="muted">{t('crCorrectSay')}</p>}<Talk messages={open.messages} />
        <Form busy={step.busy} submitLabel={t('crAnswer')} onSubmit={() => void send()}><Field label={t('crYourAnswer')} hint={t('crNoName')}>{(id) => <textarea id={id} rows={3} maxLength={1000} required value={text} onChange={(e) => setText(e.target.value)} />}</Field></Form>
        {open.about === 'CORRECTION' && open.state === 'SENT' && <div className="row-actions"><button type="button" className="btn" disabled={!text.trim() || step.busy} onClick={() => void send('DONE')}>{t('crDone')}</button><button type="button" className="btn" disabled={!text.trim() || step.busy} onClick={() => void send('REFUSED')}>{t('crRefuse')}</button></div>}</div>}
      {step.status}<p className="muted pg-note">{t('crInboxSay')}</p></Section>
  );
}
function Concerns({ list }: { list: Loaded<Concern> }) {
  const { t, w, when } = useBoth(), day = useDay(), [open, setOpen] = useState<Concern | null>(null), [text, setText] = useState(''), [ref, setRef] = useState(''), step = useAction(), key = useRequestKey();
  const last = (c: Concern) => rowsOf(c.steps).at(-1)?.state ?? 'SENT';
  const show = async (id: string) => { const r = await step.run(() => api<Concern>('GET', `${R}/concerns/${encodeURIComponent(id)}`)); if (r) { setOpen(r); setText(''); list.reload(); } };
  const act = async (state: string) => { if (!open) return; const r = await step.run(() => api<Concern>('POST', `${R}/concerns/${encodeURIComponent(open.concernId)}`, { state, reference: ref || null, messageId: key.forContent({ open: open.concernId, text, state }), body: text || null })); if (r) { key.done(); setOpen(r); setText(''); list.reload(); } };
  return (
    <Section title={t('crConcerns')}>
      <WorkList list={whole(list)} caption={t('crConcerns')} text={(c) => c.place} searchLabel={t('crPlace')} emptyTitle={t('crNone')} emptyText={t('pgx.crConcernNone')}
        chips={['SENT', 'READ', 'REFERRED', 'CLOSED'].map((x) => ({ value: x, label: w(`st${x}` as Word), test: (c: Concern) => last(c) === x }))}
        head={[t('crAbout'), w('where'), w('many'), t('crWhen'), t('status'), t('actions')]}
        row={(c) => [<strong key="k">{w(c.kind as Word)}</strong>, c.place, w(c.howMany as Word), when(c.sentAt), <StatusBadge key="s" text={w(`st${last(c)}` as Word)} tone={last(c) === 'SENT' ? 'warning' : last(c) === 'CLOSED' ? 'neutral' : 'info'} />, <button key="o" type="button" className="btn small" onClick={() => void show(c.concernId)}>{t('crOpen')}</button>]} />
      {open && <div className="subsection"><h3>{w(open.kind as Word)}, {open.place}</h3><p>{w('since')} {day(open.since)}. {w('many')} {w(open.howMany as Word)}.</p>{open.details && <p>{open.details}</p>}{open.canAnswer ? <Talk messages={open.messages} /> : <p className="muted">{t('crUnnamed')}</p>}
        {open.canAnswer && <Field label={t('crYourAnswer')} hint={t('crNoName')}>{(id) => <textarea id={id} rows={3} maxLength={1000} value={text} onChange={(e) => setText(e.target.value)} />}</Field>}
        {!['REFERRED', 'CLOSED'].includes(last(open)) && <Field label={t('crReference')} hint={t('crReferenceHint')}>{(id) => <input id={id} value={ref} pattern={REF} onChange={(e) => setRef(e.target.value)} />}</Field>}
        <div className="row-actions">{open.canAnswer && <button type="button" className="btn" disabled={!text.trim() || step.busy} onClick={() => void act('READ')}>{t('crAnswer')}</button>}{!['REFERRED', 'CLOSED'].includes(last(open)) && <button type="button" className="btn" disabled={!ref || step.busy} onClick={() => void act('REFERRED')}>{t('crRefer')}</button>}{last(open) !== 'CLOSED' && <button type="button" className="btn" disabled={step.busy} onClick={() => void act('CLOSED')}>{t('crClose')}</button>}</div></div>}
      {step.status}<p className="muted pg-note">{t('crConcernsSay')}</p></Section>
  );
}
const DAYS = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'];
function Centres() {
  const { t, w, lang } = useBoth(), list = useLoad(() => api<Centre[]>('GET', `${R}/centres`)), step = useAction(), [edits, setEdits] = useState(0), [f, setF] = useState({ facilityId: '', name: '', place: '', days: ['MON'] as string[], opens: '08:00', closes: '13:00', vaccines: '', listed: true });
  const save = async () => { if (await step.run(() => api<Centre[]>('POST', `${R}/centres`, { ...f, opens: f.opens.slice(0, 5), closes: f.closes.slice(0, 5), vaccines: f.vaccines.split(/[\s,]+/).filter(Boolean) }))) list.reload(); };
  return (
    <><Section title={t('crCentres')}>
      <Async load={list}>{(d) => (rowsOf(d).length === 0 ? <EmptyState title={t('crNone')}>{t('pgx.crCentreNone')}</EmptyState> : <Table paged caption={t('crCentres')} head={[t('crCentreName'), t('crPlace'), w('days'), w('given2'), t('actions')]} rows={rowsOf(d).map((c) => [c.name, c.place, `${c.days.map((x) => weekday(x, lang)).join(', ')}, ${w('hours', { a: c.opens, b: c.closes })}`, c.vaccines.map((v) => vaccine(v, lang)).join(', '), <button key="e" type="button" className="btn small" onClick={() => { setEdits(edits + 1); setF({ facilityId: c.centreId, name: c.name, place: c.place, days: c.days, opens: c.opens, closes: c.closes, vaccines: c.vaccines.join(', '), listed: true }); }}>{t('crChange')}</button>])} />)}</Async>
      <p className="muted pg-note">{t('crCentresSay')}</p></Section>
      <Entry key={edits} title={t('pgx.crCentreForm')} open={edits > 0}><Form busy={step.busy} submitLabel={t('crSaveCentre')} onSubmit={() => void save()}>
        <Field label={t('crFacility')} hint={t('crFacilityHint')}>{(id) => <input id={id} required pattern="[0-9a-fA-F\\-]{36}" value={f.facilityId} onChange={(e) => setF({ ...f, facilityId: e.target.value.trim() })} />}</Field><Field label={t('crCentreName')}>{(id) => <input id={id} required maxLength={120} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />}</Field><Field label={t('crPlace')}>{(id) => <input id={id} required maxLength={120} value={f.place} onChange={(e) => setF({ ...f, place: e.target.value })} />}</Field>
        <fieldset><legend>{w('days')}</legend>{DAYS.map((d) => <CheckboxField key={d} label={weekday(d, lang)} checked={f.days.includes(d)} onChange={(on) => setF({ ...f, days: on ? [...f.days, d] : f.days.filter((x) => x !== d) })} />)}</fieldset>
        <Field label={t('crOpens')}>{(id) => <input id={id} type="time" required value={f.opens} onChange={(e) => setF({ ...f, opens: e.target.value })} />}</Field><Field label={t('crCloses')}>{(id) => <input id={id} type="time" required value={f.closes} onChange={(e) => setF({ ...f, closes: e.target.value })} />}</Field>
        <Field label={t('crVaccineCodes')} hint={t('crVaccineHint')}>{(id) => <input id={id} required value={f.vaccines} onChange={(e) => setF({ ...f, vaccines: e.target.value })} />}</Field><CheckboxField label={t('crListed')} checked={f.listed} onChange={(listed) => setF({ ...f, listed })} />
      </Form>{step.status}</Entry></>
  );
}
function Notices() {
  const { t, lang } = useBoth(), day = useDay(), { can, subject } = useSession(), list = useLoad(() => api<NoticeItem[]>('GET', `${R}/notices`)), step = useAction(), key = useRequestKey(), empty = { titleEn: '', titleFr: '', bodyEn: '', bodyFr: '', regionCode: '', validUntil: '' }, [f, setF] = useState(empty), [ref, setRef] = useState('');
  const save = async () => { if (await step.run(() => api<NoticeItem[]>('POST', `${R}/notices`, { noticeId: key.forContent(f), ...f, regionCode: f.regionCode || null }))) { key.done(); setF(empty); list.reload(); } };
  const act = async (id: string, state: string) => { if (await step.run(() => api<NoticeItem[]>('POST', `${R}/notices/${encodeURIComponent(id)}/decision`, { state, approvalRef: ref }))) list.reload(); }, text = (k: keyof typeof empty, label: Key, area = false) => <Field label={t(label)}>{(id) => (area ? <textarea id={id} rows={4} required maxLength={2000} value={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.value })} /> : <input id={id} required maxLength={120} value={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.value })} />)}</Field>;
  const decide = can(`${NS}.notices.decide`);
  return (
    <><Section title={t('crNotices')}>
      {decide && rowsOf(list.data).some((n) => ['PROPOSED', 'APPROVED'].includes(n.state)) && <div className="pg-reason"><Field label={t('grantApproval')}>{(id) => <input id={id} value={ref} pattern={REF} onChange={(e) => setRef(e.target.value)} />}</Field></div>}
      <Async load={list}>{(d) => (rowsOf(d).length === 0 ? <p className="muted">{t('crNone')}</p> : <Table paged caption={t('crNotices')} head={[t('crTitle'), t('crText'), t('crUntil'), t('status'), t('actions')]} rows={rowsOf(d).map((n) => [<strong key="t">{lang === 'fr' ? n.titleFr : n.titleEn}</strong>, <span key="b" className="pg-clip" title={lang === 'fr' ? n.bodyFr : n.bodyEn}>{lang === 'fr' ? n.bodyFr : n.bodyEn}</span>, day(n.validUntil), <StatusBadge key="s" text={t(`crN${n.state}` as Key)} tone={n.state === 'APPROVED' ? 'success' : n.state === 'PROPOSED' ? 'info' : 'neutral'} />, decide ? <span key="a" className="row-actions">{n.state === 'PROPOSED' && n.proposedBy !== subject && <><button type="button" className="btn small" disabled={!ref || step.busy} onClick={() => void act(n.noticeId, 'APPROVED')}>{t('approve')}</button><button type="button" className="btn small" disabled={!ref || step.busy} onClick={() => void act(n.noticeId, 'REJECTED')}>{t('reject')}</button></>}{n.state === 'APPROVED' && <button type="button" className="btn small" disabled={!ref || step.busy} onClick={() => void act(n.noticeId, 'WITHDRAWN')}>{t('crWithdraw')}</button>}</span> : ''])} />)}</Async>
      <p className="muted pg-note">{t('crNoticesSay')}</p></Section>
      {can(`${NS}.notices.propose`) && <Entry title={t('crProposeNotice')}><Form busy={step.busy} submitLabel={t('crProposeNotice')} onSubmit={() => void save()}>{text('titleEn', 'crTitleEn')}{text('titleFr', 'crTitleFr')}{text('bodyEn', 'crBodyEn', true)}{text('bodyFr', 'crBodyFr', true)}<Field label={t('crRegion')} hint={t('crRegionHint')}>{(id) => <input id={id} value={f.regionCode} onChange={(e) => setF({ ...f, regionCode: e.target.value })} />}</Field><Field label={t('crUntil')}>{(id) => <input id={id} type="date" required value={f.validUntil} onChange={(e) => setF({ ...f, validUntil: e.target.value })} />}</Field></Form></Entry>}
      {step.status}</>
  );
}

interface Link { appLinked: boolean; linkedAt: string | null; children: { personId: string; givenName: string; familyName: string; birthDate: string }[] }
/** On the immunisation record: the code that links the citizen's phone, and the children they may see. */
export function CitizenLink({ personId }: { personId: string }) {
  const { can } = useSession(), { t, when } = useBoth(), day = useDay(), may = can(`${NS}.link`), load = useLoad(() => (may ? api<Link>('GET', `${R}/people/${encodeURIComponent(personId)}`) : Promise.resolve(null)), [personId]), [now, setNow] = useState<Link | null>(null), step = useAction(), [code, setCode] = useState<{ code: string; expiresAt: string } | null>(null), [seen, setSeen] = useState(''), [kid, setKid] = useState({ childId: '', evidenceRef: '' });
  if (!may) return null;
  const link = now ?? load.data, child = async (childId: string, evidenceRef: string, end: boolean) => { const r = await step.run(() => api<Link>('POST', `${R}/people/${encodeURIComponent(personId)}/children`, { childId, evidenceRef, end })); if (r) { setNow(r); setKid({ childId: '', evidenceRef: '' }); } };
  return (
    <Entry title={t('crLink')}>{link?.linkedAt && <p>{t('crLinked', { when: when(link.linkedAt) })}</p>}
      <Form busy={step.busy} submitLabel={t('crGiveCode')} onSubmit={() => void step.run(() => api<{ code: string; expiresAt: string }>('POST', `${R}/people/${encodeURIComponent(personId)}/code`, { identityRef: seen })).then((r) => r && setCode(r))}><Field label={t('crIdentity')} hint={t('crIdentityHint')}>{(id) => <input id={id} required pattern={REF} value={seen} onChange={(e) => setSeen(e.target.value)} />}</Field></Form>
      {code && <p role="status">{t('crCode')} <b style={{ fontSize: '1.5rem', letterSpacing: '.08em' }}>{code.code}</b><br />{t('crCodeOnce', { when: when(code.expiresAt) })}</p>}
      {rowsOf(link?.children ?? null).length > 0 && <Table caption={t('crChildren')} head={[t('crChildren'), t('crBorn'), t('actions')]} rows={rowsOf(link!.children).map((c) => [`${c.givenName} ${c.familyName}`, day(c.birthDate), <button key="e" type="button" className="btn small" disabled={step.busy} onClick={() => void child(c.personId, `end:${uuid()}`, true)}>{t('crEndLink')}</button>])} />}
      <Form busy={step.busy} submitLabel={t('crAddChild')} onSubmit={() => void child(kid.childId, kid.evidenceRef, false)}><Field label={t('crChildId')} hint={t('crChildHint')}>{(id) => <input id={id} required pattern="[0-9a-fA-F\\-]{36}" value={kid.childId} onChange={(e) => setKid({ ...kid, childId: e.target.value.trim() })} />}</Field><Field label={t('crProofSeen')} hint={t('crProofHint')}>{(id) => <input id={id} required pattern={REF} value={kid.evidenceRef} onChange={(e) => setKid({ ...kid, evidenceRef: e.target.value })} />}</Field></Form>
      {step.status}<p className="muted pg-note">{t('crLinkSay')}</p></Entry>
  );
}
