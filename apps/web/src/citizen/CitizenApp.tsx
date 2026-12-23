import { useEffect, useMemo, useState } from 'react';
import { Navigate, Route, Routes, useNavigate, useParams } from 'react-router-dom';
import { Baby, MessageCircle, ShieldCheck, Users } from 'lucide-react';
import { useLoad } from '../components/useLoad';
import { useSession } from '../session';
import { beginSignIn, oidcConfigured, RETURN_KEY, setCitizenSession } from '../oidc';
import { SIGN_IN_PATH } from '../routes';
import { CertificatePhone } from '../certificates/CertificateCard';
import { offerInstall, type InstallEvent } from './install';
import { ApiError, BASE, Citizen, get, isKeeping, keep, kept, list, post, type Overview } from './model';
import { Button, Field, Group, Icon, LinkButton, Loaded, Note, Row, Say, Screen, Sheet, useWords } from './kit';
import { day, nameVaccines } from './words';
import * as P from './pages';
import './citizen.css';

window.addEventListener('beforeinstallprompt', (e) => { e.preventDefault(); offerInstall(e as InstallEvent); });
/** Its own name, colour and icon when added to a home screen, and the pages without a connection. Only while the app is open: the staff platform stays as it is. */
function useHomeScreen() {
  useEffect(() => {
    const link = document.createElement('link'); link.rel = 'manifest'; link.href = '/my-health.webmanifest'; document.head.append(link);
    const view = document.querySelector('meta[name=viewport]'), before = view?.getAttribute('content') ?? ''; view?.setAttribute('content', 'width=device-width, initial-scale=1, viewport-fit=cover');
    if ('serviceWorker' in navigator && window.isSecureContext) void navigator.serviceWorker.register('/my-health-sw.js', { scope: BASE }).catch(() => undefined);
    return () => { link.remove(); view?.setAttribute('content', before); };
  }, []);
}

export function CitizenApp() {
  const { token, lang } = useSession(), w = useWords();
  useHomeScreen();
  return <div className="ca" lang={lang}><aside className="ca-demo" aria-label={w('app')}>{w('demo')}</aside>{token ? <Linked /> : <Outside />}</div>;
}

// ------------------------------------------------------------------ before sign-in
function Outside() {
  return <Routes><Route index element={<Welcome />} /><Route path="kept/:id" element={<Kept />} /><Route path="*" element={<Navigate to={BASE} replace />} /></Routes>;
}
function Welcome({ offline = false }: { offline?: boolean }) {
  const w = useWords(), { lang, setLang } = useSession(), go = useNavigate(), [help, setHelp] = useState(false), [bad, setBad] = useState(false), mine = useMemo(kept, []);
  const start = () => { sessionStorage.setItem(RETURN_KEY, BASE); if (oidcConfigured(true)) beginSignIn({ citizen: true }).catch(() => setBad(true)); else go(`${SIGN_IN_PATH}?returnTo=${BASE}`); };
  return (
    <Screen title={w('welcome')} big top={<div className="ca-hero"><img src="/mark.svg" alt="MEDISENTRIA" width="52" height="52" /><P.Lang2 lang={lang} set={setLang} short /></div>} foot={<><Button onClick={start}>{w('signIn')}</Button><Button kind="line" onClick={() => setHelp(true)}>{w('noCode')}</Button></>}>
      {(offline || bad) && <Note tone="bad" title={w('offline')} role="alert">{mine.length > 0 ? w('offlineSay') : undefined}</Note>}
      {mine.length > 0 && <Group title={w('kept')} plain>{mine.map((c) => <P.CertLink key={c.certificateId} c={c} to={`${BASE}/kept/${c.certificateId}`} />)}</Group>}
      <p className="ca-lead">{w('welcomeSay')}</p>
      <Group><Row icon={ShieldCheck} title={w('w1')} say={w('w1s')} /><Row icon={Users} title={w('w2')} say={w('w2s')} /><Row icon={MessageCircle} title={w('w3')} say={w('w3s')} /></Group>
      <Sheet open={help} title={w('noCode')} onClose={() => setHelp(false)}><Say>{w('noCodeSay')}</Say><Button onClick={() => setHelp(false)}>OK</Button></Sheet>
    </Screen>
  );
}
function Kept() {
  const w = useWords(), { lang } = useSession(), { id } = useParams(), c = kept().find((x) => x.certificateId === id);
  return c ? <Screen title={w('cert')} className="ca-main--cert"><CertificatePhone c={c} lang={lang} live /></Screen> : <Navigate to={BASE} replace />;
}

// ------------------------------------------------------------------ after sign-in
function Linked() {
  const w = useWords(), [wrongDoor, setWrongDoor] = useState(false), { signOut } = useSession();
  const load = useLoad(() => get<Overview>().catch((e) => { if (e instanceof ApiError && e.status === 403) { setCitizenSession(false); setWrongDoor(true); }; throw e; }), [], { keepPrevious: true }), [mine, setMine] = useState<Overview | null>(null);
  useEffect(() => { if (load.data) { setMine(load.data); if (load.data.linked && isKeeping()) keep(list(load.data.certificates).filter((c) => c.state !== 'CANCELLED')); } }, [load.data]);
  const data = mine ?? load.data;
  useMemo(() => nameVaccines(data?.vaccineNames), [data]); // before any page writes a vaccine's name
  const value = useMemo(() => (data && data.linked && data.me ? { data: { ...data, children: list(data.children), certificates: list(data.certificates) }, reload: load.reload, set: setMine } : null), [data]); // eslint-disable-line react-hooks/exhaustive-deps
  if (wrongDoor) return <Screen title={w('staff')} foot={<><LinkButton to="/overview">{w('toStaff')}</LinkButton><Button kind="line" onClick={signOut}>{w('out')}</Button></>}><Say>{w('staffSay')}</Say></Screen>;
  if (!data) return load.error && kept().length > 0 ? <Outside2 /> : <Screen title={w('app')} big><Loaded of={load}>{() => null}</Loaded></Screen>;
  if (!value) return <Activate done={setMine} />;
  return (
    <Citizen.Provider value={value}>
      <Routes>
        <Route index element={<P.Home />} />
        <Route path="vaccines" element={<P.Vaccines />} /><Route path="certificates/:id" element={<P.CertificateShow />} /><Route path="certificates/:id/details" element={<P.CertificateDetails />} /><Route path="certificates/:id/print" element={<P.CertificatePrint />} /><Route path="record/:id" element={<P.Record />} />
        <Route path="family" element={<P.Family />} /><Route path="family/:id" element={<P.Child />} /><Route path="centres" element={<P.Centres />} /><Route path="centres/:id" element={<P.CentrePage />} />
        <Route path="reports" element={<P.Reports />} /><Route path="reports/new" element={<P.NewReport />} /><Route path="messages" element={<P.Messages />} /><Route path="messages/new" element={<P.NewMessage />} /><Route path="messages/:id" element={<P.Talk />} />
        <Route path="area" element={<P.Area />} /><Route path="area/notices/:id" element={<P.NoticePage />} /><Route path="area/diseases/:code" element={<P.DiseasePage />} />
        <Route path="me" element={<P.Me />} /><Route path="me/access" element={<P.WhoLooked />} /><Route path="me/correction" element={<P.CorrectionPage />} /><Route path="me/block" element={<P.Block />} /><Route path="me/reminders" element={<P.Reminders />} /><Route path="me/texts" element={<P.TextMessages />} />
        <Route path="*" element={<P.Missing />} />
      </Routes>
    </Citizen.Provider>
  );
}
const Outside2 = () => <Routes><Route path="kept/:id" element={<Kept />} /><Route path="*" element={<Welcome offline />} /></Routes>;

interface Preview { givenName: string; familyName: string; birthDate: string; children: { givenName: string; familyName: string; birthDate: string }[] }
function Activate({ done }: { done: (o: Overview) => void }) {
  const w = useWords(), { lang, signOut } = useSession(), send = P.useSend(), [f, setF] = useState({ code: '', birthDate: '' }), [who, setWho] = useState<Preview | null>(null), [no, setNo] = useState(false);
  const shown = f.code.length > 4 ? `${f.code.slice(0, 4)}-${f.code.slice(4)}` : f.code;
  if (who) return (
    <Screen key="who" title={w('isYou')} foot={no ? <Button kind="line" onClick={signOut}>{w('out')}</Button> : <><Button disabled={send.busy} onClick={() => void send.run(() => post<Overview>('/link', f)).then((o) => o && done(o))}>{w('yesMe')}</Button><Button kind="line" onClick={() => setNo(true)}>{w('notMe')}</Button></>}>
      <div className="ca-box"><b>{who.givenName} {who.familyName}</b><p>{w('born')} {day(who.birthDate, lang)}</p></div>
      {list(who.children).length > 0 && <Group title={w('kids')}>{who.children.map((c) => <Row key={c.givenName + c.birthDate} icon={Baby} title={`${c.givenName} ${c.familyName}`} say={`${w('born')} ${day(c.birthDate, lang)}`} />)}</Group>}{no && <Note tone="bad" role="alert">{w('notMeSay')}</Note>}{send.note}
    </Screen>);
  return (
    <Screen key="code" title={w('codeTitle')} big top={<div className="ca-hero"><Icon of={ShieldCheck} size={40} /></div>} foot={<><Button disabled={f.code.length !== 8 || !f.birthDate || send.busy} onClick={() => void send.run(() => post<Preview>('/link/preview', f)).then((p) => p && setWho(p))}>{w('next')}</Button><Button kind="line" onClick={signOut}>{w('out')}</Button></>}>
      <p className="ca-lead">{w('codeSay')}</p>
      <Field label={w('code')}>{(p) => <input {...p} className="ca-code" value={shown} maxLength={12} autoComplete="one-time-code" autoCapitalize="characters" spellCheck={false} onChange={(e) => setF({ ...f, code: e.target.value.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 8) })} />}</Field>
      <Field label={w('birth')}>{(p) => <input {...p} type="date" autoComplete="bday" value={f.birthDate} onChange={(e) => setF({ ...f, birthDate: e.target.value })} />}</Field><Note>{w('codeCare')}</Note>{send.note}
    </Screen>);
}
