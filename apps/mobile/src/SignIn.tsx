import { useState } from 'react';
import { Image, Pressable, ScrollView, Text, useWindowDimensions, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import ArrowLeft from 'lucide-react-native/icons/arrow-left';
import FlaskConical from 'lucide-react-native/icons/flask-conical';
import LogIn from 'lucide-react-native/icons/log-in';
import ShieldCheck from 'lucide-react-native/icons/shield-check';
import { PEOPLE } from './config';
import { label } from './text';
import { auth, banner, font, radius, space, TARGET } from './theme';
import { Button, LanguageSwitch, Note, PoweredBy, SealMark, useText } from './ui';

/** The platform's sign-in page: ink band with the artwork, then paper with the serif title. */
export function SignIn({ notice, onChoose }: { notice: 'ended' | 'signedOut' | 'notRemoved' | 'unreachable' | null; onChoose: (person: string) => Promise<void> }) {
  const { t, lang } = useText();
  const inset = useSafeAreaInsets();
  // Same size as on the website, smaller on short screens so the sign-in button stays in view.
  const screen = useWindowDimensions(), art = Math.min(300, screen.width - 32, screen.height * 0.34);
  // With very large text the notice would fill the screen, so there it scrolls with the page.
  const loud = screen.fontScale > 1.3;
  const [choosing, setChoosing] = useState(false);
  const [busy, setBusy] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);
  const choose = async (id: string) => {
    setBusy(id); setFailed(false);
    try { await onChoose(id); } catch { setFailed(true); setBusy(null); }
  };
  const small = { flex: 1, fontFamily: font.body, fontSize: 14, lineHeight: 21, color: auth.muted } as const;
  const demo = (
    <View style={{ backgroundColor: banner.bg, borderTopWidth: 1, borderColor: banner.border, paddingHorizontal: space[4], paddingTop: space[2], paddingBottom: space[2] + inset.bottom, flexDirection: 'row', gap: space[2], alignItems: 'center' }}>
      <FlaskConical size={18} color={banner.text} /><Text style={{ flex: 1, fontFamily: font.medium, fontSize: 14, lineHeight: 20, color: banner.text }}>{t('demo')}</Text>
    </View>
  );
  return (
    <View style={{ flex: 1, backgroundColor: auth.ink, paddingTop: inset.top }}>
      <ScrollView style={{ backgroundColor: auth.paper }} contentContainerStyle={{ flexGrow: 1 }} bounces={false}>
        <View style={{ backgroundColor: auth.ink, paddingHorizontal: space[4], paddingTop: space[3], paddingBottom: space[3] }}>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 10 }} accessible accessibilityLabel="MEDISENTRIA">
            <SealMark size={36} dark />
            <Text style={{ fontFamily: font.serifBold, fontSize: 18, letterSpacing: 2.16, color: auth.bone }}>MEDISENTRIA</Text>
          </View>
          {!choosing && <Image source={require('../assets/sentinel.png')} style={{ width: art, height: art * 232.5 / 300, alignSelf: 'center' }} resizeMode="contain" accessibilityElementsHidden importantForAccessibility="no" />}
        </View>
        <View style={{ padding: space[4], paddingBottom: space[6], gap: space[4], width: '100%', maxWidth: 480, alignSelf: 'center' }}>
          <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: space[3] }}>
            {choosing ? (
              <Pressable onPress={() => setChoosing(false)} accessibilityRole="button" style={{ flexDirection: 'row', alignItems: 'center', gap: space[2], minHeight: TARGET }}>
                <ArrowLeft size={20} color={auth.ink} /><Text style={{ fontFamily: font.medium, fontSize: 16, color: auth.ink, textDecorationLine: 'underline' }}>{t('back')}</Text>
              </Pressable>
            ) : <View />}
            <LanguageSwitch onPaper />
          </View>
          <View style={{ gap: space[2] }}>
            {choosing ? null : <Text style={{ fontFamily: font.mono, fontSize: 14, lineHeight: 20, letterSpacing: 1.12, textTransform: 'uppercase', color: auth.amberInk }}>{t('eyebrow')}</Text>}
            <Text accessibilityRole="header" style={{ fontFamily: font.serif, fontSize: 36, lineHeight: 40, letterSpacing: -0.36, color: auth.ink }}>{t(choosing ? 'chooseTitle' : 'signInTitle')}</Text>
          </View>
          {notice && !choosing ? <Note paper speak tone={notice === 'signedOut' ? 'success' : 'warning'} title={notice === 'ended' ? t('ended') : undefined}>{t(notice === 'ended' ? 'endedBody' : notice)}</Note> : null}
          {failed ? <Note paper speak tone="danger">{t('signInFailed')}</Note> : null}
          <Text style={{ fontFamily: font.body, fontSize: 17, lineHeight: 27, color: auth.muted }}>{t(choosing ? 'chooseLead' : 'signInLead')}</Text>
          {choosing ? PEOPLE.map((p) => (
            <Pressable key={p.id} disabled={busy !== null} onPress={() => { void choose(p.id); }} accessibilityRole="button" accessibilityState={{ busy: busy === p.id }}
              style={({ pressed }) => ({ borderWidth: 1, borderColor: auth.ink, borderRadius: radius.auth, padding: space[4], gap: space[1], backgroundColor: pressed || busy === p.id ? '#E4DFD1' : auth.field, opacity: busy && busy !== p.id ? 0.6 : 1 })}>
              <Text style={{ fontFamily: font.semibold, fontSize: 17, color: auth.ink }}>{label(p.role, lang)}</Text>
              <Text style={{ fontFamily: font.body, fontSize: 15, lineHeight: 22, color: auth.muted }}>{busy === p.id ? t('signingIn') : p[lang]}</Text>
            </Pressable>
          )) : (
            <>
              <Button kind="primary" paper icon={LogIn} onPress={() => setChoosing(true)}>{t('signIn')}</Button>
              <View style={{ flexDirection: 'row', gap: space[3] }}><ShieldCheck size={20} color={auth.ink} /><Text style={small}>{t('secure')}</Text></View>
            </>
          )}
          <View style={{ borderTopWidth: 1, borderColor: auth.rule, paddingTop: space[2] }}><PoweredBy onPaper /></View>
        </View>
        {loud ? demo : null}
      </ScrollView>
      {loud ? null : demo}
    </View>
  );
}
