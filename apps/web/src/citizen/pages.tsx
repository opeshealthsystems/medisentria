import { Fragment, useEffect, useRef, useState, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { Baby, Ban, Bell, CalendarDays, CircleCheck, CircleHelp, Eye, FileText, Flag, IdCard, LogOut, MapPin, MessageCircle, Pencil, Phone, Printer, ScanLine, SendHorizontal, ShieldCheck, Smartphone, Syringe, Users, ChevronRight } from 'lucide-react';
import { explain } from '../api';
import { useLoad } from '../components/useLoad';
import { uuid } from '../components/ui';
import { CertificatePage, CertificatePhone, Germ } from '../certificates/CertificateCard';
import { design } from '../certificates/designs';
import { useSession } from '../session';
import { PUBLIC_PATHS } from '../routes';
import { BASE, dueNow, get, isKeeping, keep, list, post, soon, useCitizen, type Access, type AreaData, type Card, type Centre, type Certificate, type Concern, type Conversation, type Correction, type Overview, type Preferences, type Texts } from './model';
import { Button, Choices, Fact, Field, Group, Icon, LinkButton, Loaded, Note, Row, Say, Screen, Sheet, Switch, useWords } from './kit';
import { install, installed } from './install';
import { act, age, clock, day, disease, job, vaccine, weekday, type Word } from './words';

/** Sends something once: says so while it is under way, keeps the words on screen when it fails. */
export function useSend() {
  const { lang } = useSession(), [busy, setBusy] = useState(false), [error, setError] = useState<string | null>(null);
  const run = async <T,>(fn: () => Promise<T>): Promise<T | null> => { setBusy(true); setError(null); try { return await fn(); } catch (e) { setError(explain(e, lang)); return null; } finally { setBusy(false); } };
  return { busy, run, note: error && <Note tone="bad" role="alert">{error}</Note> };
}
/** One request keeps one number, so sending it again after a lost connection never makes a second one. */
const useOnce = () => { const r = useRef(uuid()); return { id: r.current, next: () => { r.current = uuid(); } }; };
const full = (c: Card) => `${c.givenName} ${c.familyName}`;
const today = () => { const d = new Date(); return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10); };

function useState4() { const w = useWords(), { lang } = useSession(); return (c: Certificate) => (c.state === 'CANCELLED' ? w('sCancelled') : c.state === 'EXPIRED' ? w('sOld') : c.state === 'NOT_YET_VALID' ? w('sFrom', { d: day(c.validFrom, lang) }) : c.validTo ? w('until', { d: day(c.validTo, lang) }) : w('life')); }
/** A certificate as a card in its own colours. */
export function CertLink({ c, say, to }: { c: Certificate; say?: string; to?: string }) {
  const { lang } = useSession(), d = design(c.diseaseCode), state = useState4();
  return <Link className="ca-cert" to={to ?? `${BASE}/certificates/${c.certificateId}`} style={{ '--c': d.ink, '--b': d.paper } as React.CSSProperties}><Germ k={d.key} ink={d.ink} size={72} /><span><b>{lang === 'fr' ? d.fr : d.en}</b><span>{say ?? state(c)}</span></span><Icon of={ChevronRight} size={22} /></Link>;
}
function Due({ who, c, to }: { who: string; c: Card; to: string }) {
  const w = useWords(), { lang } = useSession();
  return <>{dueNow(c).slice(0, 2).map((f) => { const v = w('dose', { v: vaccine(f.vaccineCode, lang), n: f.doseNumber }); return <Link key={f.vaccineCode + f.doseNumber} className="ca-notelink" to={to}><Note title={w(f.status === 'OVERDUE' ? 'dueLate' : 'dueNow', { n: who, v })}>{w('comeNow')}</Note></Link>; })}</>;
}

// ------------------------------------------------------------------ home
export function Home() {
  const w = useWords(), { lang } = useSession(), { data } = useCitizen(), me = data.me!, valid = data.certificates.filter((c) => c.personId === me.personId && c.state === 'VALID'), all = [me, ...data.children], due = data.preferences?.due !== false && all.some((c) => dueNow(c).length > 0);
  const area = useLoad(() => (data.preferences?.notices === false ? Promise.resolve(null) : get<AreaData>('/area')), [data.preferences?.regionCode]), notice = list(area.data?.notices)[0];
  return (
    <Screen title={w('hello', { n: me.givenName })} big tabs unread={data.preferences?.answers === false ? 0 : data.unread}>
      {valid[0] && <CertLink c={valid[0]} say={w('ready')} />}
      {due ? <>{all.map((c) => <Due key={c.personId} who={c.givenName} c={c} to={c === me ? `${BASE}/centres` : `${BASE}/family/${c.personId}`} />)}</> : data.preferences?.due !== false && <Note tone="good" title={w('allGood')} />}
      <Group title={w('todo')}>
        <Row icon={Users} title={w('family')} say={data.children.length === 0 ? w('kid0') : data.children.length === 1 ? w('kid1') : w('kidsN', { n: data.children.length })} to={`${BASE}/family`} />
        <Row icon={MapPin} title={w('find')} to={`${BASE}/centres`} />
        <Row icon={Flag} title={w('report')} to={`${BASE}/reports/new`} />
        <Row icon={FileText} title={w('reports')} to={`${BASE}/reports`} />
      </Group>
      {notice && <Group title={w('notices')}><Row icon={Bell} title={lang === 'fr' ? notice.titleFr : notice.titleEn} say={w('noticeOf', { d: day(notice.publishedOn, lang, false) })} to={`${BASE}/area/notices/${notice.noticeId}`} /></Group>}
    </Screen>
  );
}

// ------------------------------------------------------------------ vaccines and certificates
function Doses({ c }: { c: Card }) {
  const w = useWords(), { lang } = useSession();
  return c.doses.length === 0 ? <Say>{w('noDoses')}</Say> : <ul className="ca-list">{[...c.doses].sort((a, b) => b.givenAt.localeCompare(a.givenAt)).map((d) => <Row key={d.vaccineCode + d.doseNumber} icon={Syringe} title={w('dose', { v: vaccine(d.vaccineCode, lang), n: d.doseNumber })} say={<>{day(d.givenAt, lang)}{d.centre && <><br />{d.centre}</>}</>} />)}</ul>;
}
export function Vaccines() {
  const w = useWords(), { data } = useCitizen(), me = data.me!, mine = data.certificates.filter((c) => c.personId === me.personId);
  return (
    <Screen title={w('myVaccines')} big tabs unread={data.unread}>
      <Group title={w('certs')} plain>{mine.length === 0 ? <Say>{w('noCerts')}</Say> : mine.map((c) => <CertLink key={c.certificateId} c={c} />)}</Group>
      <Group title={w('doses')} plain><Doses c={me} /></Group>
      <LinkButton to={`${BASE}/record/${me.personId}`} kind="line">{w('rec')}</LinkButton>
    </Screen>
  );
}
const useCert = () => { const { id } = useParams(), { data } = useCitizen(); return data.certificates.find((c) => c.certificateId === id) ?? null; };
export function CertificateShow() {
  const w = useWords(), { lang } = useSession(), c = useCert();
  if (!c) return <Missing />;
  return <Screen title={w('cert')} up={`${BASE}/vaccines`} className="ca-main--cert" foot={<div className="ca-foot--two" style={{ display: 'grid', gap: 8 }}><LinkButton to={`${BASE}/certificates/${c.certificateId}/details`} kind="line">{w('details')}</LinkButton><LinkButton to={`${BASE}/certificates/${c.certificateId}/print`}>{w('print')}</LinkButton></div>}>
    {c.state !== 'VALID' && <div style={{ padding: 16 }}><StateNote c={c} /></div>}<CertificatePhone c={c} lang={lang} live={c.state !== 'CANCELLED'} /></Screen>;
}
function StateNote({ c }: { c: Certificate }) { const state = useState4(); return <Note tone={c.state === 'CANCELLED' ? 'bad' : 'wait'} title={state(c)} />; }
export function CertificateDetails() {
  const w = useWords(), { lang } = useSession(), c = useCert(), state = useState4();
  if (!c) return <Missing />;
  return <Screen title={w('details')} up={`${BASE}/certificates/${c.certificateId}`} foot={<LinkButton to={`${BASE}/me/correction?person=${c.personId}&field=DOSE`} kind="line">{w('wrong')}</LinkButton>}>
    <dl className="ca-facts"><Fact k={w('fVaccine')} v={c.productName} /><Fact k={w('fMaker')} v={c.manufacturer} /><Fact k={w('fBatch')} v={c.batchRef} /><Fact k={w('fGiven')} v={day(c.givenOn, lang)} /><Fact k={w('fBy')} v={<>{c.institutionName}<br />{c.institutionCode}</>} /><Fact k={w('fFrom')} v={<>{day(c.validFrom, lang)}<br />{state(c)}</>} /><Fact k={w('fNumber')} v={c.number} /><Fact k={w('fIssued')} v={day(c.issuedOn, lang)} /></dl><Say>{w('ownPattern')}</Say></Screen>;
}
/** Paper only: hidden on the screen, alone on the page when printing. */
const Paper = ({ size, children }: { size: 'landscape' | 'portrait'; children: ReactNode }) => createPortal(<div className="cert-print" aria-hidden="true"><style>{`@page { size: A4 ${size}; margin: 0; }`}</style>{children}</div>, document.body);
export function CertificatePrint() {
  const w = useWords(), { lang } = useSession(), { data } = useCitizen(), c = useCert(), [on, setOn] = useState(isKeeping);
  if (!c) return <Missing />;
  return (
    <Screen title={w('print')} up={`${BASE}/certificates/${c.certificateId}`}>
      {c.state === 'CANCELLED' ? <StateNote c={c} /> : <><Group><Row icon={Printer} title={w('a4')} say={w('a4s')} onClick={() => window.print()} /><Row icon={FileText} title={w('rec')} say={w('recs')} to={`${BASE}/record/${c.personId}`} /></Group>
        <Switch label={w('keep')} say={w('keeps')} on={on} onChange={(v) => { keep(v ? data.certificates.filter((x) => x.state !== 'CANCELLED') : null); setOn(v); }} /><Say>{w('same')}</Say><Paper size="landscape"><CertificatePage c={c} lang={lang} /></Paper></>}
    </Screen>
  );
}
export function Record() {
  const w = useWords(), { lang } = useSession(), { id } = useParams(), { data } = useCitizen(), c = [data.me!, ...data.children].find((x) => x.personId === id);
  if (!c) return <Missing />;
  return (
    <Screen title={w('rec')} up={`${BASE}/vaccines`} foot={<Button onClick={() => window.print()}><Icon of={Printer} />{w('print')}</Button>}>
      <Who c={c} /><Group title={w('given')} plain><Doses c={c} /></Group>
      <Paper size="portrait"><div className="ca-record"><p><strong>{w('recTest')}</strong></p><h1>{w('rec')}</h1><p>{full(c)}<br />{w('born')} {day(c.birthDate, lang)}</p>
        <table><thead><tr><th>{w('fVaccine')}</th><th>{w('fGiven')}</th><th>{w('fBatch')}</th><th>{w('fBy')}</th></tr></thead><tbody>{[...c.doses].sort((a, b) => a.givenAt.localeCompare(b.givenAt)).map((d) => <tr key={d.vaccineCode + d.doseNumber}><td>{w('dose', { v: vaccine(d.vaccineCode, lang), n: d.doseNumber })}</td><td>{day(d.givenAt, lang)}</td><td>{d.batch}</td><td>{d.centre}</td></tr>)}</tbody></table><p>MEDISENTRIA, {day(today(), lang)}</p></div></Paper>
    </Screen>
  );
}

// ------------------------------------------------------------------ family
const Who = ({ c, more }: { c: Card; more?: ReactNode }) => { const w = useWords(), { lang } = useSession(); return <div className="ca-box"><b>{full(c)}</b><p>{w('born')} {day(c.birthDate, lang)}</p>{more}</div>; };
export function Family() {
  const w = useWords(), { lang } = useSession(), { data } = useCitizen();
  return (
    <Screen title={w('family')}>
      {data.children.length > 0 && <Group>{data.children.map((c) => { const n = dueNow(c), late = n.some((f) => f.status === 'OVERDUE'); return <Row key={c.personId} icon={Baby} title={full(c)} say={age(c.birthDate, lang)} tag={w(late ? 'late1' : n.length ? 'due1' : 'upToDate')} tone={n.length ? 'wait' : 'good'} to={`${BASE}/family/${c.personId}`} />; })}</Group>}
      {data.children.length === 0 && <Empty icon={Baby} title={w('kid0')} />}<Say>{w('famSay')}</Say>
    </Screen>
  );
}
export function Child() {
  const w = useWords(), { lang } = useSession(), { id } = useParams(), { data } = useCitizen(), c = data.children.find((x) => x.personId === id);
  if (!c) return <Missing />;
  const later = soon(c), certs = data.certificates.filter((x) => x.personId === id);
  return (
    <Screen title={c.givenName} up={`${BASE}/family`} foot={<LinkButton to={`${BASE}/record/${c.personId}`} kind="line">{w('rec')}</LinkButton>}>
      <Who c={c} more={<p>{age(c.birthDate, lang)}</p>} /><Due who={c.givenName} c={c} to={`${BASE}/centres`} />
      {certs.map((x) => <CertLink key={x.certificateId} c={x} />)}
      {later.length > 0 && <Group title={w('nextOnes')}>{later.map((f) => <Row key={f.vaccineCode + f.doseNumber} icon={CalendarDays} title={w('dose', { v: vaccine(f.vaccineCode, lang), n: f.doseNumber })} say={f.dueOn ? w('dueOn', { d: day(f.dueOn, lang) }) : w('first')} />)}</Group>}
      <Group title={w('given')} plain><Doses c={c} /></Group>
      {c.notKnown.length > 0 && <Group title={w('notKnown')}>{c.notKnown.map((v) => <Row key={v} icon={CircleHelp} title={vaccine(v, lang)} say={w('bring')} />)}</Group>}
    </Screen>
  );
}

// ------------------------------------------------------------------ centres
const plain = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
export function Centres() {
  const w = useWords(), { lang } = useSession(), load = useLoad(() => get<Centre[]>('/centres')), [q, setQ] = useState('');
  return <Screen title={w('centres')}><Field label={w('search')}>{(p) => <input {...p} type="search" value={q} onChange={(e) => setQ(e.target.value)} />}</Field>
    <Loaded of={load}>{(d) => { const found = list(d).filter((c) => plain(`${c.name} ${c.place}`).includes(plain(q.trim()))); return found.length === 0 ? <Empty icon={MapPin} title={w('noCentre')} /> : <Group>{found.map((c) => <Row key={c.centreId} icon={MapPin} title={c.name} say={<>{c.place}<br />{c.vaccines.map((v) => vaccine(v, lang)).join(', ')}</>} to={`${BASE}/centres/${c.centreId}`} />)}</Group>; }}</Loaded></Screen>;
}
export function CentrePage() {
  const w = useWords(), { lang } = useSession(), { id } = useParams(), load = useLoad(() => get<Centre[]>('/centres')), c = list(load.data).find((x) => x.centreId === id);
  if (load.data && !c) return <Missing />;
  return <Screen title={c?.place ?? w('centres')} up={`${BASE}/centres`} foot={c && <LinkButton to={`${BASE}/messages/new?to=${c.centreId}`}>{w('write')}</LinkButton>}><Loaded of={load}>{() => c && <><div className="ca-box"><b>{c.name}</b><p>{c.place}</p><p>{w('reg', { c: c.code })}</p></div>
    <Group><Row icon={CalendarDays} title={w('days')} say={<>{c.days.map((x) => weekday(x, lang)).join(', ')}<br />{w('hours', { a: c.opens, b: c.closes })}</>} /><Row icon={Syringe} title={w('given2')} say={c.vaccines.map((v) => vaccine(v, lang)).join(', ')} /><Row icon={IdCard} title={w('take')} say={w('takes')} /></Group></>}</Loaded></Screen>;
}

// ------------------------------------------------------------------ concerns
const KINDS = ['PEOPLE_SICK', 'ANIMALS', 'BIRDS', 'CROPS', 'WATER', 'OTHER'] as const, MANY = ['1_TO_4', '5_TO_10', 'OVER_10', 'UNKNOWN'] as const;
export function NewReport() {
  const w = useWords(), { data } = useCitizen(), go = useNavigate(), send = useSend(), once = useOnce(), area = useLoad(() => get<AreaData>('/area')), top = useRef<HTMLDivElement>(null);
  const [step, setStep] = useState(1), [f, setF] = useState({ kind: null as string | null, regionCode: data.preferences?.regionCode ?? '', place: '', since: today(), howMany: 'UNKNOWN', details: '', name: 'yes' as 'yes' | 'no' });
  useEffect(() => { top.current?.parentElement?.parentElement?.scrollTo(0, 0); }, [step]);
  const ok = step === 1 ? f.kind !== null : step === 2 ? f.regionCode && f.place.trim() && f.since && f.since <= today() : true;
  const next = async () => {
    if (step < 3) { setStep(step + 1); return; }
    if (await send.run(() => post<Concern[]>('/concerns', { concernId: once.id, kind: f.kind, regionCode: f.regionCode, place: f.place, since: f.since, howMany: f.howMany, details: f.details || null, withMyName: f.name === 'yes' }))) go(`${BASE}/reports?sent=1`, { replace: true });
  };
  return (
    <Screen title={w('report')} foot={<div className={step > 1 ? 'ca-foot--two' : undefined} style={{ display: 'grid', gap: 8 }}>{step > 1 && <Button kind="line" onClick={() => setStep(step - 1)}>{w('back')}</Button>}<Button disabled={!ok || send.busy} onClick={() => void next()}>{w(step === 3 ? 'sendReport' : 'next')}</Button></div>}>
      <div ref={top} className="ca-steps">{[1, 2, 3].map((n) => <i key={n} data-on={n <= step} />)}<p role="status">{w('step', { n: step })}</p></div>
      {step === 1 && <Choices legend={w('what')} name="kind" value={f.kind} options={KINDS.map((k) => [k as string, w(k)])} onChange={(kind) => setF({ ...f, kind })} />}
      {step === 2 && <><Field label={w('region')}>{(p) => <select {...p} value={f.regionCode} onChange={(e) => setF({ ...f, regionCode: e.target.value })}><option value="">{w('choose')}</option>{list(area.data?.regions).map((r) => <option key={r.code} value={r.code}>{r.name}</option>)}</select>}</Field>
        <Field label={w('where')} hint={w('whereHint')}>{(p) => <input {...p} value={f.place} maxLength={200} onChange={(e) => setF({ ...f, place: e.target.value })} />}</Field><Field label={w('since')}>{(p) => <input {...p} type="date" max={today()} value={f.since} onChange={(e) => setF({ ...f, since: e.target.value })} />}</Field>
        <Field label={w('many')}>{(p) => <select {...p} value={f.howMany} onChange={(e) => setF({ ...f, howMany: e.target.value })}>{MANY.map((m) => <option key={m} value={m}>{w(m)}</option>)}</select>}</Field><Field label={`${w('tell')} (${w('optional')})`} hint={w('tellHint')}>{(p) => <textarea {...p} maxLength={1000} value={f.details} onChange={(e) => setF({ ...f, details: e.target.value })} />}</Field></>}
      {step === 3 && <><Choices legend={w('contact')} name="name" value={f.name} options={[['yes', w('withName')], ['no', w('noName')]]} onChange={(name) => setF({ ...f, name })} />{f.name === 'no' && <Say>{w('noNameSay')}</Say>}<Note title={w('danger')}>{w('dangerSay')}</Note></>}
      {send.note}
    </Screen>
  );
}
export function Reports() {
  const w = useWords(), { lang } = useSession(), load = useLoad(() => get<Concern[]>('/concerns')), [q] = useSearchParams();
  return (
    <Screen title={w('reports')} foot={<LinkButton to={`${BASE}/reports/new`}>{w('report')}</LinkButton>}>
      {q.get('sent') && <Note tone="good" title={w('sent')} role="status" />}
      <Loaded of={load}>{(d) => (list(d).length === 0 ? <Empty icon={Flag} title={w('noReports')} /> : <>{list(d).map((c) => <Group key={c.concernId} title={w(c.kind as Word)} plain><div className="ca-list"><ol className="ca-line"><li>{w('stSENT')}<span>{day(c.sentAt, lang)}, {c.place}</span></li>{c.steps.map((s) => <li key={s.state}>{w(`st${s.state}` as Word)}<span>{day(s.at, lang)}</span></li>)}</ol><ul><Row icon={MessageCircle} title={w('openTalk')} to={`${BASE}/messages/${c.concernId}`} /></ul></div></Group>)}<Say>{w('notCase')}</Say></>)}</Loaded>
    </Screen>
  );
}

// ------------------------------------------------------------------ messages
const useTitle = () => { const w = useWords(); return (c: Conversation) => (c.about === 'CENTRE' ? c.centre ?? w('centres') : c.about === 'CONCERN' ? w('officer') : w('office')); };
const useTopic = () => { const w = useWords(); return (c: Conversation) => (c.about === 'CORRECTION' ? `${w('corr')}: ${w(c.topic as Word)}` : w(c.topic as Word)); };
export function Messages() {
  const w = useWords(), { data } = useCitizen(), { lang } = useSession(), load = useLoad(() => get<Conversation[]>('/messages')), title = useTitle(), topic = useTopic();
  return (
    <Screen title={w('messages')} big tabs unread={data.unread} foot={<LinkButton to={`${BASE}/messages/new`}>{w('newMsg')}</LinkButton>}>
      <Loaded of={load}>{(d) => (list(d).length === 0 ? <Empty icon={MessageCircle} title={w('noMsgs')}>{w('noMsgsSay')}</Empty> : <Group>{list(d).map((c) => <Row key={c.threadId} icon={MessageCircle} title={title(c)} say={<>{topic(c)}<br />{day(c.lastAt, lang, false)}</>} tag={c.unread ? w('isNew') : undefined} tone="new" to={`${BASE}/messages/${c.threadId}`} />)}</Group>)}</Loaded>
    </Screen>
  );
}
export function Talk() {
  const w = useWords(), { lang } = useSession(), { id } = useParams(), { reload } = useCitizen(), load = useLoad(() => get<Conversation>(`/messages/${encodeURIComponent(id ?? '')}`), [id]), [newer, setNewer] = useState<Conversation | null>(null), [text, setText] = useState(''), send = useSend(), once = useOnce(), end = useRef<HTMLLIElement>(null), title = useTitle(), topic = useTopic();
  const c = newer ?? load.data, count = list(c?.messages).length;
  useEffect(() => { end.current?.scrollIntoView({ block: 'end' }); }, [count]);
  useEffect(() => { if (load.data) reload(); /* the badge on the tab */ // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [load.data]);
  useEffect(() => { const h = window.setInterval(() => { if (!document.hidden) get<Conversation>(`/messages/${encodeURIComponent(id ?? '')}`).then(setNewer).catch(() => undefined); }, 20_000); return () => window.clearInterval(h); }, [id]);
  const go = async () => { if (!text.trim() || send.busy) return; const r = await send.run(() => post<Conversation>(`/messages/${encodeURIComponent(id ?? '')}`, { messageId: once.id, body: text })); if (r) { once.next(); setText(''); setNewer(r); } };
  return (
    <Screen title={c ? title(c) : w('messages')} up={`${BASE}/messages`} foot={c && <form className="ca-write" onSubmit={(e) => { e.preventDefault(); void go(); }}><textarea rows={1} aria-label={w('writeHere')} placeholder={w('writeHere')} maxLength={1000} value={text} onChange={(e) => setText(e.target.value)} /><button type="submit" disabled={!text.trim() || send.busy}><Icon of={SendHorizontal} /><span className="sr-only">{w('send')}</span></button></form>}>
      <Loaded of={load}>{() => c && <><Say>{topic(c)}. {w('notUrgent')}</Say><ol className="ca-chat" aria-live="polite">{list(c.messages).map((m, i, all) => <Fragment key={m.messageId}>{day(m.at, lang) !== (i ? day(all[i - 1].at, lang) : '') && <li className="ca-day">{day(m.at, lang)}</li>}<li data-mine={!m.fromStaff} ref={i === all.length - 1 ? end : undefined}><small>{m.fromStaff ? title(c) : w('you')}, {clock(m.at, lang)}</small>{m.body}</li></Fragment>)}</ol></>}</Loaded>{send.note}
    </Screen>
  );
}
export function NewMessage() {
  const w = useWords(), [q] = useSearchParams(), go = useNavigate(), send = useSend(), once = useOnce(), load = useLoad(() => get<Centre[]>('/centres')), [f, setF] = useState({ to: q.get('to') ?? '', topic: 'VACCINE_CHILD', body: '' });
  const submit = async () => { const r = await send.run(() => post<Conversation>('/messages', { threadId: once.id, centreId: f.to, topic: f.topic, body: f.body })); if (r) go(`${BASE}/messages/${r.threadId}`, { replace: true }); };
  return (
    <Screen title={w('newMsg')} up={`${BASE}/messages`} foot={<Button disabled={!f.to || !f.body.trim() || send.busy} onClick={() => void submit()}>{w('send')}</Button>}>
      <Loaded of={load}>{(d) => <><Field label={w('to')}>{(p) => <select {...p} value={f.to} onChange={(e) => setF({ ...f, to: e.target.value })}><option value="">{w('choose')}</option>{list(d).map((c) => <option key={c.centreId} value={c.centreId}>{c.name}</option>)}</select>}</Field>
        <Field label={w('about')}>{(p) => <select {...p} value={f.topic} onChange={(e) => setF({ ...f, topic: e.target.value })}>{(['VACCINE_CHILD', 'VACCINE_ADULT', 'CERTIFICATE', 'OTHER'] as const).map((k) => <option key={k} value={k}>{w(k)}</option>)}</select>}</Field><Field label={w('text')}>{(p) => <textarea {...p} maxLength={1000} value={f.body} onChange={(e) => setF({ ...f, body: e.target.value })} />}</Field></>}</Loaded>
      <Note title={w('notUrgent')}>{w('notUrgentSay')}</Note>{send.note}
    </Screen>
  );
}

// ------------------------------------------------------------------ my area
export function Area() {
  const w = useWords(), { lang } = useSession(), { data, set } = useCitizen(), send = useSend(), load = useLoad(() => get<AreaData>('/area'), [data.preferences?.regionCode]);
  const choose = async (regionCode: string) => { const r = await send.run(() => post<Preferences>('/preferences', { ...(data.preferences ?? { due: true, notices: true, answers: true }), regionCode: regionCode || null })); if (r) set({ ...data, preferences: r }); };
  return (
    <Screen title={load.data?.region?.name ?? w('area')} big tabs unread={data.unread}>
      <Loaded of={load}>{(d) => <>
        {list(d.notices).slice(0, 1).map((n) => <Link key={n.noticeId} to={`${BASE}/area/notices/${n.noticeId}`} className="ca-notelink"><Note title={lang === 'fr' ? n.titleFr : n.titleEn}>{w('noticeOf', { d: day(n.publishedOn, lang) })}</Note></Link>)}
        <Field label={w('chooseRegion')}>{(p) => <select {...p} disabled={send.busy} value={d.region?.code ?? ''} onChange={(e) => void choose(e.target.value)}><option value="">{w('choose')}</option>{list(d.regions).map((r) => <option key={r.code} value={r.code}>{r.name}</option>)}</select>}</Field>{send.note}
        {d.region && <><Group title={w('thisMonth')}>{list(d.trends).map((t) => <Row key={t.conditionCode} title={disease(t.conditionCode, lang, d.advice).name} tag={w(t.level as Word)} tone={t.level === 'HIGHER' ? 'wait' : t.level === 'LOWER' ? 'good' : 'plain'} to={`${BASE}/area/diseases/${encodeURIComponent(t.conditionCode)}`} />)}</Group><Say>{w('hidden')}</Say></>}
        <Group title={w('notices')} plain>{list(d.notices).length === 0 ? <Say>{w('noNotices')}</Say> : <ul className="ca-list">{list(d.notices).map((n) => <Row key={n.noticeId} icon={Bell} title={lang === 'fr' ? n.titleFr : n.titleEn} say={day(n.publishedOn, lang)} to={`${BASE}/area/notices/${n.noticeId}`} />)}</ul>}</Group>
      </>}</Loaded>
    </Screen>
  );
}
export function DiseasePage() {
  const w = useWords(), { lang } = useSession(), { code = '' } = useParams(), load = useLoad(() => get<AreaData>('/area')), t = list(load.data?.trends).find((x) => x.conditionCode === code), d = disease(code, lang, load.data?.advice);
  if (load.data && !t) return <Missing />;
  return <Screen title={d.name} up={`${BASE}/area`} foot={<LinkButton to={`${BASE}/reports/new`} kind="line">{w('report')}</LinkButton>}><Loaded of={load}>{(a) => t && <><div className="ca-box"><b>{w(`h${t.level}` as Word)}</b><p>{a.region?.name}. {w('thisMonth')}</p></div>{d.tips.length > 0 && <><Group title={w('protect')}>{d.tips.map((x) => <Row key={x} icon={CircleCheck} title={x} />)}</Group><Say>{d.from!.specimen ? w('adviceSay') : w('adviceOf', { d: day(d.from!.approvedOn, lang) })}</Say></>}{d.tips.length === 0 && <Say>{w('noAdvice')}</Say>}<Say>{w('hidden')}</Say></>}</Loaded></Screen>;
}
export function NoticePage() {
  const w = useWords(), { lang } = useSession(), { id } = useParams(), load = useLoad(() => get<AreaData>('/area')), n = list(load.data?.notices).find((x) => x.noticeId === id);
  if (load.data && !n) return <Missing />;
  return <Screen title={w('notices')} up={`${BASE}/area`} foot={<LinkButton to={`${BASE}/reports/new`} kind="line">{w('report')}</LinkButton>}><Loaded of={load}>{() => n && <><div className="ca-box"><b>{lang === 'fr' ? n.titleFr : n.titleEn}</b><p>{w('noticeOf', { d: day(n.publishedOn, lang) })}</p></div><p className="ca-notice">{lang === 'fr' ? n.bodyFr : n.bodyEn}</p></>}</Loaded></Screen>;
}

// ------------------------------------------------------------------ me
export function Me() {
  const w = useWords(), { lang, setLang, signOut } = useSession(), { data } = useCitizen(), me = data.me!, [how, setHow] = useState(false);
  return (
    <Screen title={w('me')} big tabs unread={data.unread}>
      <Who c={me} more={data.linkedAt && <p>{w('confirmed', { d: day(data.linkedAt, lang) })}</p>} />
      <Group><Row icon={Eye} title={w('who')} to={`${BASE}/me/access`} /><Row icon={Pencil} title={w('ask')} to={`${BASE}/me/correction`} /><Row icon={Ban} title={w('block')} to={`${BASE}/me/block`} /><Row icon={Bell} title={w('remind')} to={`${BASE}/me/reminders`} /><Row icon={FileText} title={w('reports')} to={`${BASE}/reports`} /><Row icon={ScanLine} title={w('check')} to={PUBLIC_PATHS.verify} />{!installed() && <Row icon={Smartphone} title={w('install')} onClick={() => void install().then((asked) => setHow(!asked))} />}</Group>
      <Sheet open={how} title={w('install')} onClose={() => setHow(false)}><img src="/app-icon-192.png" alt="" width="72" height="72" style={{ borderRadius: 16 }} /><Say>{w('installSay')}</Say><Say>{w('installIphone')}</Say><Say>{w('installAndroid')}</Say><Button onClick={() => setHow(false)}>{w('ok')}</Button></Sheet>
      <Group title={w('language')} plain><Lang2 lang={lang} set={setLang} /></Group>
      <Group><Row icon={LogOut} title={w('out')} onClick={() => { keep(null); signOut(); }} /></Group>
    </Screen>
  );
}
export const Lang2 = ({ lang, set, short = false }: { lang: 'en' | 'fr'; set: (l: 'en' | 'fr') => void; short?: boolean }) => <div className="ca-lang" role="group" aria-label={lang === 'fr' ? 'Langue' : 'Language'}>{(['en', 'fr'] as const).map((l) => <button key={l} type="button" lang={l} aria-pressed={lang === l} onClick={() => set(l)}>{short ? l.toUpperCase() : l === 'en' ? 'English' : 'Français'}</button>)}</div>;
export function WhoLooked() {
  const w = useWords(), { lang } = useSession(), load = useLoad(() => get<Access[]>('/access'));
  return <Screen title={w('who')} up={`${BASE}/me`} foot={<LinkButton to={`${BASE}/me/correction?field=ACCESS`} kind="line">{w('unknownThis')}</LinkButton>}><Say>{w('whoSay')}</Say><Loaded of={load}>{(d) => (list(d).length === 0 ? <Empty icon={Eye} title={w('whoNone')} /> : <Group>{list(d).map((x, i) => <Row key={i} icon={Eye} title={job(x.role, lang)} say={<>{act(x.action, lang)}<br />{day(x.at, lang)}, {clock(x.at, lang)}</>} />)}</Group>)}</Loaded></Screen>;
}
const FIELDS = ['NAME', 'BIRTH_DATE', 'SEX', 'DOSE', 'ACCESS', 'OTHER'] as const;
export function CorrectionPage() {
  const w = useWords(), { lang } = useSession(), [q] = useSearchParams(), { data } = useCitizen(), people = [data.me!, ...data.children], send = useSend(), once = useOnce(), load = useLoad(() => get<Correction[]>('/corrections')), [newer, setNewer] = useState<Correction[] | null>(null);
  const [f, setF] = useState({ personId: people.find((c) => c.personId === q.get('person'))?.personId ?? data.me!.personId, field: FIELDS.find((x) => x === q.get('field')) ?? 'NAME', wanted: '', proof: '' }), rows = newer ?? list(load.data);
  const submit = async () => { const r = await send.run(() => post<Correction[]>('/corrections', { correctionId: once.id, ...f })); if (r) { once.next(); setNewer(r); setF({ ...f, wanted: '', proof: '' }); } };
  return (
    <Screen title={w('ask')} up={`${BASE}/me`} foot={<Button disabled={!f.wanted.trim() || !f.proof.trim() || send.busy} onClick={() => void submit()}>{w('sendReq')}</Button>}>
      {newer && <Note tone="good" title={w('saved')} role="status" />}
      {rows.length > 0 && <Group title={w('myReqs')}>{rows.map((c) => <Row key={c.correctionId} icon={Pencil} title={w(c.field as Word)} say={day(c.sentAt, lang)} tag={w(`r${c.state}` as Word)} tone={c.state === 'DONE' ? 'good' : 'wait'} to={`${BASE}/messages/${c.correctionId}`} />)}</Group>}
      {people.length > 1 && <Field label={w('forWhom')}>{(p) => <select {...p} value={f.personId} onChange={(e) => setF({ ...f, personId: e.target.value })}>{people.map((c) => <option key={c.personId} value={c.personId}>{full(c)}</option>)}</select>}</Field>}
      <Field label={w('whatWrong')}>{(p) => <select {...p} value={f.field} onChange={(e) => setF({ ...f, field: e.target.value as typeof f.field })}>{FIELDS.map((k) => <option key={k} value={k}>{w(k)}</option>)}</select>}</Field><Field label={w('should')}>{(p) => <textarea {...p} maxLength={500} value={f.wanted} onChange={(e) => setF({ ...f, wanted: e.target.value })} />}</Field><Field label={w('proof')} hint={w('proofHint')}>{(p) => <input {...p} maxLength={200} value={f.proof} onChange={(e) => setF({ ...f, proof: e.target.value })} />}</Field>
      <Note>{w('corrSay')}</Note>{send.note}
    </Screen>
  );
}
const REASONS = ['HOLDER_LOST_IT', 'HOLDER_REPORTS_MISUSE', 'HOLDER_REPORTS_WRONG_DETAILS'] as const;
export function Block() {
  const w = useWords(), { lang } = useSession(), { data, reload } = useCitizen(), open = data.certificates.filter((c) => c.state !== 'CANCELLED'), send = useSend(), [id, setId] = useState<string | null>(open.length === 1 ? open[0].certificateId : null), [why, setWhy] = useState<(typeof REASONS)[number] | null>(null), [ask, setAsk] = useState(false), [done, setDone] = useState(false);
  const go = async () => { const r = await send.run(() => post<Certificate>(`/certificates/${encodeURIComponent(id ?? '')}/block`, { reasonCode: why })); setAsk(false); if (r) { if (isKeeping()) keep(open.filter((c) => c.certificateId !== id)); setDone(true); reload(); } };
  return (
    <Screen title={w('block')} up={`${BASE}/me`} foot={!done && open.length > 0 && <Button kind="red" disabled={!id || !why || send.busy} onClick={() => setAsk(true)}>{w('blockIt')}</Button>}>
      {done ? <Note tone="good" title={w('blocked')} role="status" /> : open.length === 0 ? <Empty icon={ShieldCheck} title={w('noBlock')} /> : <>
        <Choices legend={w('which')} name="which" value={id} onChange={setId} options={open.map((c) => [c.certificateId, `${lang === 'fr' ? design(c.diseaseCode).fr : design(c.diseaseCode).en}, ${c.holderName}, ${c.number.replace(/-/g, '\u2011')}`])} />
        <Choices legend={w('why')} name="why" value={why} onChange={setWhy} options={REASONS.map((r) => [r, w(r)])} /><Note>{w('blockSay')}</Note></>}
      {send.note}
      <Sheet open={ask} title={w('sure')} onClose={() => setAsk(false)}><Say>{w('blockSay')}</Say><Button kind="red" disabled={send.busy} onClick={() => void go()}>{w('blockIt')}</Button><Button kind="line" onClick={() => setAsk(false)}>{w('cancel')}</Button></Sheet>
    </Screen>
  );
}
export function Reminders() {
  const w = useWords(), { data, set } = useCitizen(), p = data.preferences ?? { regionCode: null, due: true, notices: true, answers: true }, [f, setF] = useState(p), [done, setDone] = useState(false), send = useSend(), texts = useLoad(() => get<Texts>('/texts'));
  const save = async () => { const r = await send.run(() => post<Preferences>('/preferences', f)); if (r) { set({ ...data, preferences: r } as Overview); setDone(true); } }, put = (x: Partial<Preferences>) => { setDone(false); setF({ ...f, ...x }); };
  return <Screen title={w('remind')} up={`${BASE}/me`} foot={<Button disabled={send.busy} onClick={() => void save()}>{w('save')}</Button>}><Switch label={w('rDue')} on={f.due} onChange={(due) => put({ due })} /><Switch label={w('rNotices')} on={f.notices} onChange={(notices) => put({ notices })} /><Switch label={w('rAnswers')} on={f.answers} onChange={(answers) => put({ answers })} />{texts.data?.available || texts.data?.state === 'ON' ? <><Group><Row icon={Phone} title={w('txTitle')} tag={w(texts.data.state === 'ON' ? 'txOn' : 'txOff')} tone={texts.data.state === 'ON' ? 'good' : 'plain'} to={`${BASE}/me/texts`} /></Group><Say>{w('remindOn')}</Say></> : <Say>{w('remindSay')}</Say>}{done && <Note tone="good" title={w('saved')} role="status" />}{send.note}</Screen>;
}
/** Text messages: the number counts only after the code sent to it was typed here. */
export function TextMessages() {
  const w = useWords(), load = useLoad(() => get<Texts>('/texts')), [newer, setNewer] = useState<Texts | null>(null), send = useSend(), [typed, setTyped] = useState<string | null>(null), [code, setCode] = useState(''), [stopped, setStopped] = useState(false);
  const x = newer ?? load.data, number = typed ?? `${x?.prefix ?? '+'} `, end = (x?.number ?? '').slice(-3), { lang } = useSession();
  const go = async (path: string, body: unknown) => { const r = await send.run(() => post<Texts>(path, body)); if (r) { setNewer(r); setCode(''); setStopped(path === '/texts/stop' && x?.state === 'ON'); } };
  const foot = !x ? undefined : x.state === 'ON' ? <Button kind="line" disabled={send.busy} onClick={() => void go('/texts/stop', {})}>{w('txStop')}</Button> : !x.available ? undefined
    : x.state === 'WAITING' ? <><Button disabled={code.length !== 6 || send.busy} onClick={() => void go('/texts/confirm', { code })}>{w('txConfirm')}</Button><Button kind="line" disabled={send.busy} onClick={() => void go('/texts/stop', {})}>{w('txOther')}</Button></>
    : <Button disabled={number.replace(/\D/g, '').length < 8 || send.busy} onClick={() => void go('/texts', { number, language: lang })}>{w('txSend')}</Button>;
  return (
    <Screen title={w('txTitle')} up={`${BASE}/me/reminders`} foot={foot}>
      <Loaded of={load}>{() => x && (x.state === 'ON' ? <Note tone="good" title={w('txIsOn')} role="status">{w('txTo', { n: end })}</Note> : !x.available ? <Note title={w('txNone')} />
        : x.state === 'WAITING' ? <><Say>{w('txSent', { n: end })}</Say><Field label={w('txCode')}>{(p) => <input {...p} className="ca-code" inputMode="numeric" autoComplete="one-time-code" maxLength={6} value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))} />}</Field></>
        : <>{stopped && <Note tone="good" title={w('txStopped')} role="status" />}<Say>{w('txLead')}</Say><Field label={w('txNumber')} hint={w('txNumberHint', { p: x.prefix })}>{(p) => <input {...p} type="tel" autoComplete="tel" maxLength={24} value={number} onChange={(e) => setTyped(e.target.value)} />}</Field></>)}</Loaded>{send.note}
    </Screen>
  );
}

export const Empty = ({ icon, title, children }: { icon: typeof Eye; title: string; children?: ReactNode }) => <div className="ca-empty"><Icon of={icon} size={40} /><b>{title}</b>{children && <p>{children}</p>}</div>;
export function Missing() { const w = useWords(); return <Screen title={w('missing')} foot={<LinkButton to={BASE}>{w('home')}</LinkButton>}><Empty icon={Smartphone} title={w('missing')} /></Screen>; }
