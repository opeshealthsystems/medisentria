import { useCallback, useEffect, useMemo, useRef, useState, type ComponentRef } from 'react';
import { BackHandler, Keyboard, KeyboardAvoidingView, Platform, Pressable, RefreshControl, ScrollView, Text, useWindowDimensions, View } from 'react-native';
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';
import { StatusBar } from 'expo-status-bar';
import * as SplashScreen from 'expo-splash-screen';
import { useFonts } from 'expo-font';
import { Inter_400Regular } from '@expo-google-fonts/inter/400Regular';
import { Inter_500Medium } from '@expo-google-fonts/inter/500Medium';
import { Inter_600SemiBold } from '@expo-google-fonts/inter/600SemiBold';
import { Inter_700Bold } from '@expo-google-fonts/inter/700Bold';
import { Newsreader_400Regular } from '@expo-google-fonts/newsreader/400Regular';
import { Newsreader_600SemiBold } from '@expo-google-fonts/newsreader/600SemiBold';
import { JetBrainsMono_500Medium } from '@expo-google-fonts/jetbrains-mono/500Medium';
import Activity from 'lucide-react-native/icons/activity';
import ArrowLeft from 'lucide-react-native/icons/arrow-left';
import Bell from 'lucide-react-native/icons/bell';
import House from 'lucide-react-native/icons/house';
import Smartphone from 'lucide-react-native/icons/smartphone';
import User from 'lucide-react-native/icons/user';
import app from './app.json';
import { api, ApiError, signIn, type Me } from './src/api';
import { Account, AppContext, can, CaseDetail, Cases, Home, Notices, ReportCase, Saved, type App as AppState, type Screen } from './src/screens';
import { SignIn } from './src/SignIn';
import { store, type Draft, type Session } from './src/store';
import type { Key, Lang } from './src/text';
import { banner, color, font, radius, space, TARGET } from './src/theme';
import { Ask, Button, LangContext, LanguageSwitch, Note, PoweredBy, SealMark, useText, type IconType, type Question } from './src/ui';

void SplashScreen.preventAutoHideAsync();
const deviceLang = (): Lang => { try { return Intl.DateTimeFormat().resolvedOptions().locale.toLowerCase().startsWith('fr') ? 'fr' : 'en'; } catch { return 'en'; } };

export default function App() {
  const [fonts, fontError] = useFonts({ Inter_400Regular, Inter_500Medium, Inter_600SemiBold, Inter_700Bold, Newsreader_400Regular, Newsreader_600SemiBold, JetBrainsMono_500Medium });
  const [lang, setLangState] = useState<Lang>(deviceLang);
  const [session, setSession] = useState<(Session & { me: Me }) | null>(null);
  const [notice, setNotice] = useState<'ended' | 'signedOut' | 'notRemoved' | 'unreachable' | null>(null);
  const [ready, setReady] = useState(false);
  const current = useRef<string | null>(null);
  const finish = useCallback(async (token: string, person: string, why: 'ended' | 'signedOut') => {
    // A late "session ended" from an earlier sign-in must not end the session of the next person.
    if (current.current !== token) return;
    current.current = null;
    let removed = true;
    if (why === 'signedOut') await store.forget(person).catch(() => { removed = false; });
    await store.setSession(null).catch(() => { removed = false; });
    setNotice(removed ? why : 'notRemoved'); setSession(null);
  }, []);
  const setLang = useCallback((l: Lang) => { setLangState(l); void store.setLang(l).catch(() => undefined); }, []);

  useEffect(() => { void (async () => {
    try {
      const l = await store.lang();
      if (l === 'en' || l === 'fr') setLangState(l);
      const s = await store.session();
      if (s && s.expiresAt > Date.now()) {
        // Who this is and what they may do was kept (encrypted) from the last time, so a slow network does not hold up the start.
        // The server decides all the same: it is asked at once, and its refusal ends the session.
        const kept = (await store.kept<Me>(s.person, 'me').catch(() => null))?.body ?? null;
        if (kept) { current.current = s.token; setSession({ ...s, me: kept }); setReady(true); }
        try {
          const { data: me } = await api<Me>(s.token, 'GET', '/foundation/access/me');
          if (kept && current.current !== s.token) return; // signed out meanwhile
          current.current = s.token; setSession({ ...s, me });
          await store.keep(s.person, 'me', me).catch(() => undefined);
        } catch (e) {
          const refused = e instanceof ApiError && (e.status === 401 || e.status === 403);
          if (kept) { if (refused) await finish(s.token, s.person, 'ended'); } else if (refused) { await store.setSession(null); setNotice('ended'); } else setNotice('unreachable');
        }
      } else if (s) { await store.setSession(null); setNotice('ended'); }
    } catch { /* no usable session: sign-in is shown */ } finally { setReady(true); }
  })(); }, [finish]);
  const shown = ready && (fonts || !!fontError);
  useEffect(() => { if (shown) void SplashScreen.hideAsync(); }, [shown]);

  const begin = async (person: string) => {
    const got = await signIn(person);
    const { data: me } = await api<Me>(got.token, 'GET', '/foundation/access/me');
    await store.setSession({ ...got, person });
    await store.keep(person, 'me', me).catch(() => undefined);
    current.current = got.token; setNotice(null); setSession({ ...got, person, me });
  };
  const token = session?.token, whose = session?.person;
  const end = useCallback(async (why: 'ended' | 'signedOut') => { if (token && whose) await finish(token, whose, why); }, [finish, token, whose]);

  if (!shown) return null;
  return (
    <SafeAreaProvider>
      <LangContext.Provider value={{ lang, setLang }}>
        <StatusBar style={session ? 'dark' : 'light'} />
        {session ? <SignedIn key={session.person} session={session} end={end} /> : <SignIn notice={notice} onChoose={begin} />}
      </LangContext.Provider>
    </SafeAreaProvider>
  );
}

function SignedIn({ session, end }: { session: Session & { me: Me }; end: (why: 'ended' | 'signedOut') => Promise<void> }) {
  const { t } = useText();
  const inset = useSafeAreaInsets();
  const { me, person, token, expiresAt } = session;
  const [stack, setStack] = useState<Screen[]>([{ at: 'home' }]);
  const [drafts, setDrafts] = useState<Draft[]>([]);
  const [storeBad, setStoreBad] = useState(false);
  const [lost, setLost] = useState(false);
  const [question, setQuestion] = useState<Question | null>(null);
  const [typing, setTyping] = useState(false);
  const [pulling, setPulling] = useState(false);
  /** Set by a form with something unsaved in it: asks first, then goes on. */
  const guard = useRef<((goOn: () => void) => void) | null>(null);
  const refresh = useRef<(() => Promise<void>) | null>(null);
  const { width, fontScale } = useWindowDimensions();
  const here = stack[stack.length - 1];
  const scroll = useRef<ComponentRef<typeof ScrollView>>(null);
  const reloadDrafts = useCallback(async () => { try { setDrafts(await store.drafts(person)); setStoreBad(false); } catch { setStoreBad(true); } }, [person]);
  useEffect(() => { void reloadDrafts(); store.lost().then(setLost, () => undefined); }, [reloadDrafts]);
  useEffect(() => { const on = Keyboard.addListener('keyboardDidShow', () => setTyping(true)), off = Keyboard.addListener('keyboardDidHide', () => setTyping(false)); return () => { on.remove(); off.remove(); }; }, []);
  useEffect(() => { scroll.current?.scrollTo({ y: 0, animated: false }); }, [here]);

  const move = useCallback((f: (x: Screen[]) => Screen[]) => { const goOn = () => { guard.current = null; setStack(f); }; if (guard.current) guard.current(goOn); else goOn(); }, []);
  const back = useCallback(() => move((x) => (x.length > 1 ? x.slice(0, -1) : x)), [move]);
  useEffect(() => { const sub = BackHandler.addEventListener('hardwareBackPress', () => { if (stack.length < 2) return false; back(); return true; }); return () => sub.remove(); }, [stack.length, back]);
  const call = useCallback<AppState['call']>(async (method, path, body) => {
    if (expiresAt <= Date.now()) { void end('ended'); throw new ApiError(401, 'SESSION_ENDED'); }
    try { return await api(token, method, path, body); } catch (e) { if (e instanceof ApiError && e.status === 401) void end('ended'); throw e; }
  }, [token, expiresAt, end]);
  const value = useMemo<AppState>(() => ({
    me, person, call, drafts, reloadDrafts, signOut: () => end('signedOut'),
    go: (to) => move((x) => [...x, to]), tab: (to) => move(() => (to.at === 'home' ? [to] : [{ at: 'home' }, to])),
    ask: setQuestion, guard, refresh, toTop: () => scroll.current?.scrollTo({ y: 0, animated: true }),
  }), [me, person, call, drafts, reloadDrafts, end, move]);

  const tabs: [Screen, Key, IconType, boolean][] = [
    [{ at: 'home' }, 'home', House, true], [{ at: 'cases' }, 'casesTab', Activity, can(me, 'surveillance.cases.read')], [{ at: 'notices' }, 'notices', Bell, can(me, 'surveillance.notifications.read')],
    [{ at: 'saved' }, 'savedTab', Smartphone, can(me, 'surveillance.cases.ingest')], [{ at: 'account' }, 'account', User, true],
  ];
  const root = stack[1]?.at ?? 'home';
  const active = root === 'case' ? 'cases' : root === 'report' ? 'saved' : root;
  const deep = here.at === 'case' || here.at === 'report', reads = here.at !== 'report' && here.at !== 'saved' && here.at !== 'account';
  const pull = async () => { setPulling(true); try { await refresh.current?.(); } finally { setPulling(false); } };
  // With very large text the notice would fill the screen, so there it scrolls with the page.
  const loud = fontScale > 1.3;
  const demo = <View style={{ backgroundColor: banner.bg, borderTopWidth: 1, borderColor: banner.border, paddingHorizontal: space[4], paddingVertical: space[1] }}><Text style={{ fontFamily: font.medium, fontSize: 13, lineHeight: 18, color: banner.text, textAlign: 'center' }}>{t('demo')}</Text></View>;
  return (
    <AppContext.Provider value={value}>
      <View style={{ flex: 1, backgroundColor: color.page }}>
        <View style={{ backgroundColor: color.surface, borderBottomWidth: 1, borderColor: color.border, paddingTop: inset.top + space[2], paddingBottom: space[2], paddingHorizontal: space[4], flexDirection: 'row', alignItems: 'center', gap: space[3] }}>
          {deep ? <Pressable onPress={back} accessibilityRole="button" accessibilityLabel={t('back')} style={{ width: TARGET, height: TARGET, alignItems: 'center', justifyContent: 'center', borderWidth: 1, borderColor: color.control, borderRadius: radius.control }}><ArrowLeft size={20} color={color.heading} /></Pressable> : <SealMark size={40} />}
          <Text style={{ flex: 1, fontFamily: font.serifBold, fontSize: width < 360 ? 15 : 18, letterSpacing: width < 390 ? 1.1 : 2.16, color: color.heading }} numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7} maxFontSizeMultiplier={1.3}>MEDISENTRIA</Text>
          <LanguageSwitch />
        </View>
        {/* Android draws edge to edge, so the window need not shrink for the keyboard. The space is measured: if the window did shrink, nothing is added twice. */}
        <KeyboardAvoidingView style={{ flex: 1 }} behavior="padding">
          <ScrollView ref={scroll} keyboardShouldPersistTaps="handled" refreshControl={reads && Platform.OS !== 'web' ? <RefreshControl refreshing={pulling} onRefresh={() => { void pull(); }} colors={[color.primary]} tintColor={color.primary} /> : undefined} contentContainerStyle={{ padding: space[4], gap: space[3], width: '100%', maxWidth: 720, alignSelf: 'center' }}>
            {storeBad ? <Note tone="danger">{t('storeFail')}</Note> : null}
            {lost ? <><Note tone="warning">{t('lostDrafts')}</Note><Button onPress={() => { setLost(false); void store.lostRead().catch(() => undefined); }}>{t('understood')}</Button></> : null}
            {here.at === 'home' ? <Home /> : here.at === 'cases' ? <Cases /> : here.at === 'notices' ? <Notices /> : here.at === 'saved' ? <Saved justSaved={here.justSaved} /> : here.at === 'account' ? <Account version={app.expo.version} />
              : here.at === 'report' ? <ReportCase key={here.draft?.signalId ?? 'new'} draft={here.draft} /> : here.at === 'case' ? <CaseDetail key={here.id} id={here.id} seen={here.seen} sent={here.sent} /> : null}
            <View style={{ borderTopWidth: 1, borderColor: color.border, marginTop: space[4] }}><PoweredBy /></View>
            {loud ? demo : null}
          </ScrollView>
        </KeyboardAvoidingView>
        {loud || typing ? null : demo}
        {typing ? null : <View accessibilityRole="tablist" style={{ flexDirection: 'row', flexWrap: 'wrap', backgroundColor: color.primary, paddingBottom: inset.bottom }}>
          {tabs.filter((x) => x[3]).map(([to, key, I]) => {
            const on = active === to.at, count = key === 'savedTab' ? drafts.length : 0;
            return (
              <Pressable key={key} onPress={() => value.tab(to)} accessibilityRole="tab" accessibilityLabel={count ? `${t(key)}, ${count}` : t(key)} accessibilityState={{ selected: on }} style={{ flexGrow: 1, paddingHorizontal: 4, minHeight: 56, borderTopWidth: 3, borderColor: on ? '#FFFFFF' : 'transparent', alignItems: 'center', justifyContent: 'center', gap: 2, backgroundColor: on ? color.tabSelected : 'transparent' }}>
                <I size={22} color="#FFFFFF" /><Text style={{ fontFamily: on ? font.semibold : font.medium, fontSize: 12, color: '#FFFFFF' }}>{t(key)}{count ? ` (${count})` : ''}</Text>
              </Pressable>
            );
          })}
        </View>}
        <Ask question={question} close={() => setQuestion(null)} />
      </View>
    </AppContext.Provider>
  );
}
