import { createContext, useCallback, useContext, useEffect, useRef, useState, type ComponentRef, type MutableRefObject, type ReactNode } from 'react';
import { Linking, Pressable, Text, type TextInput, View } from 'react-native';
import * as Crypto from 'expo-crypto';
import Activity from 'lucide-react-native/icons/activity';
import Bell from 'lucide-react-native/icons/bell';
import ExternalLink from 'lucide-react-native/icons/external-link';
import FilePlus from 'lucide-react-native/icons/file-plus';
import Globe from 'lucide-react-native/icons/globe';
import LogOut from 'lucide-react-native/icons/log-out';
import RefreshCw from 'lucide-react-native/icons/refresh-cw';
import Save from 'lucide-react-native/icons/save';
import Send from 'lucide-react-native/icons/send';
import Smartphone from 'lucide-react-native/icons/smartphone';
import Trash from 'lucide-react-native/icons/trash-2';
import { ApiError, type Me, type Notification, type Policy, type Report, type Signal } from './api';
import { SERVER, WEBSITE } from './config';
import { caseBody, checkCase, disease, localDate, localTime, PHONE, readDate, showDate, tidy, typeDate, typeTime, type CaseFields, type Trouble } from './logic';
import { store, type Draft } from './store';
import { label, say, type Key, type Lang } from './text';
import { color, font, radius, space, TARGET } from './theme';
import { Badge, Button, Card, Fact, Field, H1, H2, Note, P, Tile, s, toneOf, useText, type Question } from './ui';

export type Screen = { at: 'home' | 'cases' | 'notices' | 'account' } | { at: 'saved'; justSaved?: boolean } | { at: 'report'; draft?: Draft } | { at: 'case'; id: string; seen?: Signal; sent?: boolean };
export interface App { me: Me; person: string; call: <T>(method: 'GET' | 'POST', path: string, body?: unknown) => Promise<{ data: T; next: string | null }>; go: (to: Screen) => void; tab: (to: Screen) => void; drafts: Draft[]; reloadDrafts: () => Promise<void>; signOut: () => Promise<void>;
  ask: (q: Question) => void; toTop: () => void; guard: MutableRefObject<((goOn: () => void) => void) | null>; refresh: MutableRefObject<(() => Promise<void>) | null> }
export const AppContext = createContext<App | null>(null);
const useApp = (): App => useContext(AppContext) as App;
export const can = (me: Me, what: string): boolean => me.capabilities.includes(what);

export const when = (iso: string | number, lang: Lang, time = true): string => { const d = new Date(iso); return `${d.toLocaleDateString(lang === 'fr' ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'short', year: 'numeric' })}${time ? `, ${localTime(d)}` : ''}`; };
const trouble = (e: unknown): Trouble => (e instanceof ApiError ? { status: e.status, code: e.reason } : { status: PHONE, code: '' });

/** Reads from the server and keeps the answer; without a connection shows the last answer and says how old it is. */
function useKept<T>(name: string, path: string | null, main = false) {
  const app = useApp();
  const { t, lang } = useText();
  const [v, setV] = useState<{ data: T | null; next: string | null; stale: number | null; error: Trouble | null; moreError: Trouble | null; busy: boolean }>({ data: null, next: null, stale: null, error: null, moreError: null, busy: !!path });
  const live = useRef(true);
  useEffect(() => { live.current = true; return () => { live.current = false; }; }, []);
  const load = useCallback(async () => {
    if (!path) return;
    setV((x) => ({ ...x, busy: true, error: null, moreError: null }));
    try {
      const { data, next } = await app.call<T>('GET', path);
      if (live.current) setV({ data, next, stale: null, error: null, moreError: null, busy: false });
      await store.keep(app.person, name, data).catch(() => undefined); // the answer is already on screen
    } catch (e) {
      const old = e instanceof ApiError && e.status === 0 ? await store.kept<T>(app.person, name).catch(() => null) : null;
      if (live.current) setV({ data: old?.body ?? null, next: null, stale: old?.at ?? null, error: old ? null : trouble(e), moreError: null, busy: false });
    }
  }, [path, name, app.person, app.call]);
  useEffect(() => { void load(); }, [load]);
  const { refresh } = app;
  useEffect(() => { if (!main) return; refresh.current = load; return () => { if (refresh.current === load) refresh.current = null; }; }, [main, load, refresh]);
  const more = async () => {
    if (!path || !v.next) return;
    setV((x) => ({ ...x, busy: true, moreError: null }));
    try {
      const { data, next } = await app.call<T>('GET', `${path}${path.includes('?') ? '&' : '?'}cursor=${encodeURIComponent(v.next)}`);
      if (live.current) setV((x) => ({ ...x, data: [...(x.data as unknown[]), ...(data as unknown[])] as T, next, busy: false, error: null }));
    } catch (e) { if (live.current) setV((x) => ({ ...x, busy: false, moreError: trouble(e) })); }
  };
  const status: ReactNode = <>{v.stale ? <Note tone="warning">{t('stale', { when: when(v.stale, lang) })}</Note> : null}{v.error ? <Note tone="danger">{say(v.error, lang)}</Note> : null}{v.stale || v.error ? <Button icon={RefreshCw} busy={v.busy} onPress={() => { void load(); }}>{t('retry')}</Button> : null}{v.busy && !v.data ? <P>{t('loading')}</P> : null}</>;
  const moreButton: ReactNode = v.next ? <>{v.moreError ? <Note tone="danger">{say(v.moreError, lang)}</Note> : null}<Button busy={v.busy} onPress={() => { void more(); }}>{t(v.moreError ? 'retry' : 'loadMore')}</Button></> : null;
  return { ...v, load, status, moreButton };
}

export function Home() {
  const { me, go, tab, drafts, person } = useApp();
  const { t, lang } = useText();
  const report = useKept<Report>('report', can(me, 'surveillance.cases.report.read') ? '/surveillance/report' : null, true);
  const r = report.data;
  return (
    <>
      <H1>{t('welcome')}</H1><P>{t('welcomeLead')}</P>
      <View style={{ backgroundColor: color.selected, borderWidth: 1, borderColor: color.border, borderRadius: radius.card, padding: space[4], gap: 2 }}>
        <Text style={s.small}>{t('welcomeBack')}</Text>
        <Text style={{ fontFamily: font.semibold, fontSize: 20, lineHeight: 28, color: color.headingSoft }}>{person}</Text>
        <Text style={s.small}>{me.roles.map((x) => label(x, lang)).join(', ')} · {new Date().toLocaleDateString(lang === 'fr' ? 'fr-FR' : 'en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}</Text>
        <Text style={s.small}>{t('scope')}</Text>
      </View>
      {report.status}
      {r ? (
        <><H2>{t('today')}</H2>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space[3] }}>
            {([['overdue', r.notificationsOverdue], ['waiting', r.signalsPendingClassification], ['classified', r.classified], ['onTime', r.notificationsAcknowledgedOnTime]] as const).map(([k, n]) => (
              <View key={k} style={[s.card, { flexGrow: 1, flexBasis: '45%', gap: 0 }]} accessible accessibilityLabel={`${t(k)}: ${n}`}><Text style={{ fontFamily: font.semibold, fontSize: 28, lineHeight: 36, color: color.heading }}>{n}</Text><Text style={s.small}>{t(k)}</Text></View>
            ))}
          </View></>
      ) : null}
      <H2>{t('work')}</H2>
      {can(me, 'surveillance.cases.ingest') ? <Tile icon={FilePlus} title={t('reportTitle')} body={t('reportText')} onPress={() => go({ at: 'report' })} /> : null}
      {can(me, 'surveillance.cases.read') ? <Tile icon={Activity} title={t('cases')} body={t('casesText')} onPress={() => tab({ at: 'cases' })} /> : null}
      {can(me, 'surveillance.notifications.read') ? <Tile icon={Bell} title={t('notices')} body={t('noticesText')} onPress={() => tab({ at: 'notices' })} /> : null}
      {can(me, 'surveillance.cases.ingest') ? <Tile icon={Smartphone} title={t('saved')} body={t('savedText')} badge={drafts.length ? <Badge plain tone="warning">{String(drafts.length)}</Badge> : undefined} onPress={() => tab({ at: 'saved' })} /> : null}
      <Tile link icon={Globe} title={t('more')} body={t('moreText')} badge={<ExternalLink size={18} color={color.muted} />} onPress={() => { void Linking.openURL(SERVER); }} />
    </>
  );
}

export function Cases() {
  const { go } = useApp();
  const { t, lang } = useText();
  const list = useKept<Signal[]>('cases', '/surveillance/signals?limit=30', true);
  return (
    <>
      <H1>{t('cases')}</H1>{list.status}
      {list.data?.length === 0 ? <P>{t('nothing')}</P> : null}
      {list.data?.map((x) => (
        <Pressable key={x.signalId} onPress={() => go({ at: 'case', id: x.signalId, seen: x })} accessibilityRole="button" style={({ pressed }) => [s.card, pressed && { borderColor: color.primary, backgroundColor: color.selected }]}>
          <View style={{ flexDirection: 'row', gap: space[2], alignItems: 'center', flexWrap: 'wrap' }}><Text style={s.tile}>{disease(x.conditionCode, lang)}</Text><Badge tone={toneOf(x.classification ?? x.state)}>{label(x.classification ?? x.state, lang)}</Badge></View>
          <Text style={s.small}>{when(x.eventTime, lang)}</Text>
        </Pressable>
      ))}
      {list.moreButton}
    </>
  );
}

export function CaseDetail({ id, seen, sent }: { id: string; seen?: Signal; sent?: boolean }) {
  const { t, lang } = useText();
  const one = useKept<Signal>(`case ${id}`, `/surveillance/signals/${id}`, true);
  // What the list said is shown while waiting and without a connection, never after the server has refused.
  const away = one.error?.status === 0;
  const x = one.data ?? (one.error && !away ? undefined : seen);
  return (
    <>
      <H1>{x ? disease(x.conditionCode, lang) : t('details')}</H1>
      {sent ? <Note speak tone="success">{t('sent')}</Note> : null}
      {away && seen ? <><Note tone="warning">{t('fromList')}</Note><Button icon={RefreshCw} onPress={() => { void one.load(); }}>{t('retry')}</Button></> : one.busy && seen ? null : one.status}
      {x ? (
        <Card>
          <Fact name={t('state')}><Badge tone={toneOf(x.state)}>{label(x.state, lang)}</Badge></Fact>
          {x.classification ? <Fact name={t('classification')}><Badge tone={toneOf(x.classification)}>{label(x.classification, lang)}</Badge></Fact> : null}
          <Fact name={t('code')}>{`${x.conditionCode} (${x.codeSystem} ${x.codeVersion})`}</Fact>
          <Fact name={t('event')}>{when(x.eventTime, lang)}</Fact>
          {x.onsetDate ? <Fact name={t('onset')}>{when(`${x.onsetDate}T00:00:00`, lang, false)}</Fact> : null}
          <Fact name={t('reported')}>{`${when(x.ingestedAt, lang)} ${t('by')} ${x.ingestedBy}`}</Fact>
          <Fact name={t('evidence')}>{x.evidenceRef}</Fact>
          <Fact name={t('person')}>{x.patientLink}</Fact>
          <Fact name={t('notification')}>{x.notificationState ? <Badge tone={toneOf(x.notificationState)}>{label(x.notificationState, lang)}</Badge> : t('none')}</Fact>
        </Card>
      ) : null}
    </>
  );
}

export function Notices() {
  const { go, me } = useApp();
  const { t, lang } = useText();
  const list = useKept<Notification[]>('notices', '/surveillance/notifications?limit=30', true);
  // A notification does not say which disease it is about; the list of cases does, for the cases in it.
  const cases = useKept<Signal[]>('cases', can(me, 'surveillance.cases.read') ? '/surveillance/signals?limit=30' : null);
  const about = new Map(cases.data?.map((x) => [x.signalId, x.conditionCode]));
  return (
    <>
      <H1>{t('notices')}</H1>{list.status}
      {list.data?.length === 0 ? <P>{t('nothing')}</P> : null}
      {list.data?.map((n) => (
        <Pressable key={n.notificationId} onPress={() => go({ at: 'case', id: n.signalId })} accessibilityRole="button" accessibilityHint={t('opensCase')} style={({ pressed }) => [s.card, pressed && { borderColor: color.primary, backgroundColor: color.selected }]}>
          {about.has(n.signalId) ? <Text style={[s.tile, { flexGrow: 0, flexBasis: 'auto' }]}>{disease(about.get(n.signalId) ?? '', lang)}</Text> : null}
          <View style={{ flexDirection: 'row', gap: space[2], flexWrap: 'wrap' }}>{n.overdue ? <Badge tone="danger">{t('isOverdue')}</Badge> : null}<Badge tone={toneOf(n.state)}>{label(n.state, lang)}</Badge></View>
          <Fact name={t('deadline')}>{when(n.deadline, lang)}</Fact><Fact name={t('recipient')}>{n.recipientRef}</Fact>
          {n.receiptRef ? <Fact name={t('receipt')}>{n.receiptRef}</Fact> : null}
        </Pressable>
      ))}
      {list.moreButton}
    </>
  );
}

/** Reports on their way to the server. One of them must not be changed, deleted or sent again until its answer is known. */
const onTheirWay = new Set<string>();

export function ReportCase({ draft }: { draft?: Draft }) {
  const { call, person, me, go, reloadDrafts, tab, ask, guard, toTop } = useApp();
  const here = useRef(true);
  useEffect(() => { here.current = true; return () => { here.current = false; }; }, []);
  const { t, lang } = useText();
  const [id] = useState(() => draft?.signalId ?? Crypto.randomUUID());
  const [start] = useState<CaseFields>(() => draft?.fields ?? { evidenceRef: '', patientLink: '', conditionCode: '', codeSystem: 'ICD-10-WHO', codeVersion: '2019', date: localDate(new Date()), time: localTime(new Date()), onsetDate: '' });
  const [f, setF] = useState(start);
  /** What is safe already: the empty form, or what was last saved. Anything else is asked about before leaving. */
  const [safe, setSafe] = useState(start);
  const [shown, setShown] = useState({ date: showDate(start.date), onsetDate: showDate(start.onsetDate) });
  const [tried, setTried] = useState(false);
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState<{ tone: 'danger' | 'warning'; what: Key | Trouble } | null>(draft?.problem ? { tone: 'danger', what: draft.problem } : null);
  const rules = useKept<Policy[]>('diseases', '/surveillance/policies?limit=100');
  const choices = (rules.data ?? []).filter((p) => p.effective);
  const wrong = tried ? checkCase(tidy(f), new Date()) : {};
  const error = (k: keyof CaseFields) => (wrong[k] ? t(`e.${wrong[k]}`) : undefined);
  const set = (k: keyof CaseFields) => (v: string) => setF((x) => ({ ...x, [k]: v }));
  const setDay = (k: 'date' | 'onsetDate') => (v: string) => { const day = typeDate(shown[k], v); setShown((x) => ({ ...x, [k]: day })); setF((x) => ({ ...x, [k]: readDate(day) })); };
  const boxes = { date: useRef<ComponentRef<typeof TextInput>>(null), time: useRef<ComponentRef<typeof TextInput>>(null), onsetDate: useRef<ComponentRef<typeof TextInput>>(null), evidenceRef: useRef<ComponentRef<typeof TextInput>>(null), patientLink: useRef<ComponentRef<typeof TextInput>>(null) };
  const ready = (what: 'notSentFix' | 'notSavedFix') => {
    setTried(true);
    const bad = checkCase(tidy(f), new Date());
    if (!Object.keys(bad).length) return true;
    setNote({ tone: 'danger', what });
    // The first wrong box is brought into view; the note, spoken as well, says what happened.
    const first = (['date', 'time', 'onsetDate', 'evidenceRef', 'patientLink'] as const).find((k) => bad[k]);
    if (bad.conditionCode) toTop(); else if (first) boxes[first].current?.focus();
    return false;
  };
  const keep = async (problem: Trouble | null) => { await store.saveDraft(person, { signalId: id, fields: tidy(f), savedAt: Date.now(), problem }); setSafe(f); await reloadDrafts(); };

  const free = () => { if (!onTheirWay.has(id)) return true; setNote({ tone: 'warning', what: 'beingSent' }); return false; };
  const save = async (then = () => tab({ at: 'saved', justSaved: true })) => { if (!free() || !ready('notSavedFix')) return; try { await keep(null); guard.current = null; then(); } catch { setNote({ tone: 'danger', what: 'storeFail' }); } };
  useEffect(() => {
    guard.current = busy || JSON.stringify(f) === JSON.stringify(safe) ? null : (goOn) => ask({ text: t('leaveAsk'), choices: [{ label: t('save'), icon: Save, kind: 'primary', run: () => { void save(goOn); } }, { label: t('leave'), kind: 'danger', run: goOn }, { label: t('cancel') }] });
    return () => { guard.current = null; };
  });
  /** Only ever on the person's own tap: the app never sends a case by itself. Saved first, so a lost connection loses nothing. */
  const send = async () => {
    if (!free() || !ready('notSentFix')) return;
    onTheirWay.add(id); setBusy(true); setNote(null);
    let kept = true;
    try { await keep(null); } catch { kept = false; }
    try {
      const { data } = await call<Signal>('POST', '/surveillance/signals', caseBody(id, tidy(f)));
      if (kept) { await store.dropDraft(id).catch(() => undefined); await reloadDrafts(); }
      if (here.current) { guard.current = null; tab({ at: 'case', id: data.signalId, seen: data, sent: true }); } // the person may have moved on
    } catch (e) {
      const offline = e instanceof ApiError && e.status === 0;
      // An ended session says nothing about the report, so it is not noted on it.
      if (kept && !offline && !(e instanceof ApiError && e.status === 401)) await keep(trouble(e)).catch(() => undefined);
      setNote(offline && kept ? { tone: 'warning', what: 'noConnection' } : { tone: 'danger', what: trouble(e) });
      setBusy(false);
    } finally { onTheirWay.delete(id); }
  };
  /** The first version did arrive (its reply was lost) and the report was changed since: sending again can never succeed. */
  const arrived = typeof note?.what === 'object' && note.what.code === 'REQUEST_ID_REUSED';
  const quick = (d: Date) => { setShown((x) => ({ ...x, date: showDate(localDate(d)) })); setF((x) => ({ ...x, date: localDate(d), time: localTime(d) })); };
  return (
    <>
      <H1>{t('reportTitle')}</H1><P>{t('formLead')}</P>
      <Card>
        <Text style={{ fontFamily: font.semibold, fontSize: 16, color: color.text }}>{t('condition')}</Text>
        {rules.stale || (rules.busy && !choices.length) || (rules.error && rules.error.status !== 0) ? rules.status : null}
        {!rules.busy && !choices.length && !rules.stale && (!rules.error || rules.error.status === 0) ? <><Note tone="warning">{t(rules.error ? 'noDiseases' : 'noRules')}</Note><Button onPress={() => { void rules.load(); }}>{t('retry')}</Button></> : null}
        <View accessibilityRole="radiogroup" style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space[2] }}>
          {choices.map((p) => {
            const on = f.conditionCode === p.diseaseCode && f.codeSystem === p.codeSystem && f.codeVersion === p.codeVersion;
            return (
              <Pressable key={p.policyId} accessibilityRole="radio" accessibilityLabel={disease(p.diseaseCode, lang)} accessibilityState={{ checked: on }} aria-checked={on} onPress={() => setF((x) => ({ ...x, conditionCode: p.diseaseCode, codeSystem: p.codeSystem, codeVersion: p.codeVersion }))}
                style={{ minHeight: TARGET, justifyContent: 'center', paddingHorizontal: space[3], borderRadius: radius.control, borderWidth: on ? 2 : 1, borderColor: on ? color.link : color.control, backgroundColor: on ? color.selected : color.surface }}>
                <Text style={{ fontFamily: on ? font.bold : font.medium, fontSize: 16, color: on ? color.selectedText : color.text }}>{on ? '✓ ' : ''}{disease(p.diseaseCode, lang)}</Text>
              </Pressable>
            );
          })}
        </View>
        {wrong.conditionCode ? <Note tone="danger">{t('e.condition')}</Note> : null}
      </Card>
      <Card>
        <Field numeric input={boxes.date} label={t('dateLabel')} hint={t('dateHint')} value={shown.date} onChange={setDay('date')} error={error('date')} />
        <Field numeric input={boxes.time} label={t('timeLabel')} hint={t('timeHint')} value={f.time} onChange={(v) => setF((x) => ({ ...x, time: typeTime(x.time, v) }))} error={error('time')} />
        <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space[2] }}><Button onPress={() => quick(new Date())}>{t('now')}</Button><Button onPress={() => quick(new Date(Date.now() - 86400000))}>{t('yesterday')}</Button></View>
        <Field numeric input={boxes.onsetDate} label={t('onset')} hint={t('dateHint')} value={shown.onsetDate} onChange={setDay('onsetDate')} error={error('onsetDate')} />
      </Card>
      <Card>
        <Field input={boxes.evidenceRef} label={t('evidence')} hint={t('evidenceHint')} value={f.evidenceRef} onChange={set('evidenceRef')} error={error('evidenceRef')} />
        <Field input={boxes.patientLink} label={t('person')} hint={t('personHint')} value={f.patientLink} onChange={set('patientLink')} error={error('patientLink')} />
      </Card>
      {note ? <Note speak tone={note.tone}>{arrived ? t('arrived') : typeof note.what === 'string' ? t(note.what) : say(note.what, lang)}</Note> : null}
      {arrived && can(me, 'surveillance.cases.read') ? <Button onPress={() => go({ at: 'case', id })}>{t('openArrived')}</Button> : null}
      <Button kind="primary" icon={Send} busy={busy} onPress={() => { void send(); }}>{t(busy ? 'sending' : 'send')}</Button>
      <Button icon={Save} disabled={busy} onPress={() => { void save(); }}>{t('save')}</Button>
      {draft ? <Button kind="danger" icon={Trash} disabled={busy} onPress={() => free() && ask({ text: t('deleteAsk'), choices: [{ label: t('delete'), icon: Trash, kind: 'danger', run: () => { void store.dropDraft(id).then(reloadDrafts).then(() => { guard.current = null; tab({ at: 'saved' }); }).catch(() => setNote({ tone: 'danger', what: 'storeFail' })); } }, { label: t('cancel') }] })}>{t('delete')}</Button> : null}
    </>
  );
}

export function Saved({ justSaved }: { justSaved?: boolean }) {
  const { drafts, go } = useApp();
  const { t, lang } = useText();
  return (
    <>
      <H1>{t('saved')}</H1>
      {justSaved ? <Note speak tone="success">{t('savedNote')}</Note> : <P>{t('savedText')}</P>}
      {drafts.length === 0 ? <P>{t('nothing')}</P> : null}
      {drafts.map((d) => (
        <Pressable key={d.signalId} onPress={() => go({ at: 'report', draft: d })} accessibilityRole="button" style={({ pressed }) => [s.card, pressed && { borderColor: color.primary, backgroundColor: color.selected }]}>
          <View style={{ flexDirection: 'row', gap: space[2], alignItems: 'center', flexWrap: 'wrap' }}><Text style={s.tile}>{disease(d.fields.conditionCode, lang)}</Text><Badge tone="warning">{t('notSent')}</Badge></View>
          <Text style={s.small}>{`${showDate(d.fields.date)}, ${d.fields.time} · ${d.fields.evidenceRef}`}</Text>
          {d.problem ? <Note tone="danger">{say(d.problem, lang)}</Note> : null}
        </Pressable>
      ))}
      <Button kind="primary" icon={FilePlus} onPress={() => go({ at: 'report' })}>{t('reportTitle')}</Button>
    </>
  );
}

export function Account({ version }: { version: string }) {
  const { me, person, drafts, signOut, ask } = useApp();
  const { t, lang } = useText();
  return (
    <>
      <H1>{t('account')}</H1>
      <Card><Fact name={t('signedInAs')}>{person}</Fact><Fact name={t('roles')}>{me.roles.map((x) => label(x, lang)).join(', ')}</Fact><Fact name={t('version')}>{version}</Fact></Card>
      <Button link icon={ExternalLink} onPress={() => { void Linking.openURL(WEBSITE); }}>{t('website')}</Button>
      <Button kind="danger" icon={LogOut} onPress={() => ask({ text: drafts.length ? t('signOutAsk', { n: String(drafts.length) }) : t('signOutPlain'), choices: [{ label: t('signOut'), icon: LogOut, kind: 'danger', run: () => { void signOut(); } }, { label: t('cancel') }] })}>{t('signOut')}</Button>
    </>
  );
}
