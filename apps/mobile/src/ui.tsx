import { createContext, useContext, useEffect, useRef, type ComponentRef, type ComponentType, type ReactNode, type Ref } from 'react';
import { AccessibilityInfo, ActivityIndicator, Linking, Modal, Platform, Pressable, ScrollView, StyleSheet, Text, TextInput, View, type TextStyle } from 'react-native';
import Svg, { Circle, Path } from 'react-native-svg';
import AlertTriangle from 'lucide-react-native/icons/triangle-alert';
import CirclePlain from 'lucide-react-native/icons/circle';
import CircleAlert from 'lucide-react-native/icons/circle-alert';
import CheckCircle from 'lucide-react-native/icons/circle-check';
import Clock from 'lucide-react-native/icons/clock';
import Info from 'lucide-react-native/icons/info';
import { OPES } from './config';
import { text, type Key, type Lang } from './text';
import { auth, color, font, paperTones, radius, space, TARGET, tones, type Tone } from './theme';

export const LangContext = createContext<{ lang: Lang; setLang: (l: Lang) => void }>({ lang: 'en', setLang: () => undefined });
export const useText = () => { const { lang } = useContext(LangContext); return { lang, t: (k: Key, fill?: Record<string, string>) => text(lang, k, fill) }; };
export type IconType = ComponentType<{ size?: number; color?: string; strokeWidth?: number }>;

/** The platform's mark, drawn from the same shapes as apps/web/src/components/Seal.tsx. */
export function SealMark({ size = 40, dark = false }: { size?: number; dark?: boolean }) {
  const bg = dark ? auth.bone : color.primary, fg = dark ? auth.ink : '#FFFFFF', hex = dark ? auth.amberInk : '#FFFFFF';
  return (
    <Svg width={size} height={size} viewBox="0 0 64 64" accessibilityElementsHidden importantForAccessibility="no">
      <Circle cx={32} cy={32} r={32} fill={bg} />
      <Circle cx={32} cy={32} r={28} stroke={fg} strokeWidth={1.6} fill="none" />
      <Path d="M32 16.5L45.42 24.25L45.42 39.75L32 47.5L18.58 39.75L18.58 24.25Z" stroke={hex} strokeWidth={2.2} strokeLinejoin="round" fill="none" />
      <Path d="M10 32H23L28 15L35 45L39 32H54" stroke={fg} strokeWidth={3.2} strokeLinecap="round" strokeLinejoin="round" fill="none" />
    </Svg>
  );
}

export function LanguageSwitch({ onPaper = false }: { onPaper?: boolean }) {
  const { lang, setLang } = useContext(LangContext);
  const { t } = useText();
  const edge = onPaper ? auth.ink : color.primary;
  return (
    <View style={[s.lang, { borderColor: edge, borderRadius: onPaper ? radius.auth : radius.control }]} accessibilityLabel={t('language')}>
      {(['en', 'fr'] as const).map((l) => (
        <Pressable key={l} onPress={() => setLang(l)} accessibilityRole="button" accessibilityState={{ selected: lang === l }} accessibilityLabel={l === 'en' ? 'EN, English' : 'FR, Français'} style={[s.langBtn, lang === l && { backgroundColor: edge }]}>
          <Text style={{ fontFamily: font.semibold, fontSize: 16, color: lang === l ? (onPaper ? auth.bone : '#FFFFFF') : edge }}>{l.toUpperCase()}</Text>
        </Pressable>
      ))}
    </View>
  );
}

export function Button({ children, onPress, kind = 'line', icon: I, busy, disabled, paper = false, link = false }: { children: string; onPress: () => void; kind?: 'primary' | 'line' | 'danger'; icon?: IconType; busy?: boolean; disabled?: boolean; paper?: boolean; link?: boolean }) {
  const off = busy || disabled;
  const main = paper ? auth.ink : color.primary;
  const ink = off ? (paper ? auth.muted : tones.neutral.text) : kind === 'primary' ? (paper ? auth.bone : '#FFFFFF') : kind === 'danger' ? tones.danger.text : main;
  return (
    <Pressable onPress={onPress} disabled={off} accessibilityRole={link ? 'link' : 'button'} accessibilityState={{ disabled: !!off, busy: !!busy }}
      style={({ pressed }) => [s.btn, { borderColor: kind === 'danger' ? tones.danger.text : main, borderRadius: paper ? radius.auth : radius.control, backgroundColor: kind === 'primary' ? main : kind === 'danger' ? tones.danger.bg : paper ? 'transparent' : color.surface },
        paper && { minHeight: 52 }, pressed && { backgroundColor: kind === 'primary' ? (paper ? auth.pressed : color.primaryPressed) : color.selected }, off && { backgroundColor: paper ? auth.disabled : tones.neutral.bg, borderColor: tones.neutral.border }]}>
      {busy ? <ActivityIndicator color={ink} /> : I ? <I size={20} color={ink} /> : null}
      <Text style={{ fontFamily: font.semibold, fontSize: 16, color: ink, flexShrink: 1, textAlign: 'center' }}>{children}</Text>
    </Pressable>
  );
}

const NOTE_ICON: Record<Tone, IconType> = { danger: AlertTriangle, warning: AlertTriangle, success: CheckCircle, info: Info, neutral: Info };
/** Always an icon and words: the meaning never rests on colour alone. */
export function Note({ tone, title, children, paper = false, speak = false }: { tone: Tone; title?: string; children: ReactNode; paper?: boolean; speak?: boolean }) {
  const c = paper ? paperTones[tone === 'danger' || tone === 'success' ? tone : 'warning'] : tones[tone], I = NOTE_ICON[tone];
  // Spoken once, after the screen reader has finished with the new page; a live region that arrives with its text is often skipped.
  useEffect(() => { if (!speak || typeof children !== 'string') return; const later = setTimeout(() => AccessibilityInfo.announceForAccessibility(children), 900); return () => clearTimeout(later); }, [speak, children]);
  return (
    <View accessibilityRole={tone === 'danger' ? 'alert' : undefined} accessibilityLiveRegion={speak ? 'none' : 'polite'} style={[s.note, { backgroundColor: c.bg, borderColor: c.border }, paper && s.paperNote]}>
      <I size={20} color={c.text} />
      <View style={{ flex: 1 }}>{title ? <Text style={{ fontFamily: font.semibold, fontSize: 16, color: c.text }}>{title}</Text> : null}<Text style={[s.body, { color: c.text }]}>{children}</Text></View>
    </View>
  );
}

const BADGE_ICON: Record<Tone, IconType> = { neutral: CirclePlain, info: Info, warning: Clock, success: CheckCircle, danger: CircleAlert };
/** A status always has an icon and a word, as on the website; a plain badge is only a number. */
export function Badge({ tone, children, plain = false }: { tone: Tone; children: string; plain?: boolean }) {
  const c = tones[tone], I = BADGE_ICON[tone];
  return <View style={[s.badge, { backgroundColor: c.bg, borderColor: c.border }]}>{plain ? null : <I size={16} color={c.text} />}<Text style={{ flexShrink: 1,  fontFamily: font.semibold, fontSize: 14, color: c.text }}>{children}</Text></View>;
}
/** The website's colours (stateTone in apps/web/src/pages/surveillance.tsx). The tone comes from the stored status, never from its wording. */
export const toneOf = (state: string): Tone => ({ CLASSIFIED: 'success', ACKNOWLEDGED: 'success', QUARANTINED: 'danger', ESCALATED: 'danger', RETRACTED: 'danger', WITHDRAWN: 'danger', SENT: 'info', CANDIDATE: 'info' } as Record<string, Tone>)[state] ?? 'neutral';

/** The page title. A new page starts here for a screen reader too. */
export function H1({ children }: { children: string }) {
  const at = useRef<ComponentRef<typeof Text>>(null);
  useEffect(() => { if (Platform.OS === 'web') return; const later = setTimeout(() => { if (at.current) AccessibilityInfo.sendAccessibilityEvent(at.current as never, 'focus'); }, 300); return () => clearTimeout(later); }, []);
  return <Text ref={at} accessibilityRole="header" style={s.h1}>{children}</Text>;
}
export const H2 = ({ children }: { children: string }) => <Text accessibilityRole="header" style={s.h2}>{children}</Text>;
export const P = ({ children, style }: { children: ReactNode; style?: TextStyle }) => <Text style={[s.body, { color: color.muted }, style]}>{children}</Text>;
export const Card = ({ children }: { children: ReactNode }) => <View style={s.card}>{children}</View>;
export const Fact = ({ name, children }: { name: string; children: ReactNode }) => <View style={{ gap: 2 }}><Text style={s.small}>{name}</Text>{typeof children === 'string' ? <Text style={[s.body, { color: color.text }]}>{children}</Text> : children}</View>;

export function Tile({ icon: I, title, body, badge, link = false, onPress }: { icon: IconType; title: string; body?: string; badge?: ReactNode; link?: boolean; onPress: () => void }) {
  return (
    <Pressable onPress={onPress} accessibilityRole={link ? 'link' : 'button'} style={({ pressed }) => [s.card, pressed && { borderColor: color.primary, backgroundColor: color.selected }]}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space[2] }}><I size={24} color={color.headingSoft} /><Text style={s.tile}>{title}</Text>{badge}</View>
      {body ? <P>{body}</P> : null}
    </Pressable>
  );
}

export function Field({ label, hint, error, value, onChange, numeric, input }: { label: string; hint?: string; error?: string; value: string; onChange: (v: string) => void; /** Digits only: the number pad, and a tap selects all so that typing replaces it. */ numeric?: boolean; input?: Ref<ComponentRef<typeof TextInput>> }) {
  return (
    <View style={{ gap: space[1] }}>
      <Text style={{ fontFamily: font.semibold, fontSize: 16, color: color.text }}>{label}</Text>
      {hint ? <Text style={s.small}>{hint}</Text> : null}
      <TextInput ref={input} value={value} onChangeText={onChange} accessibilityLabel={error ? `${label}. ${error}` : label} accessibilityHint={hint} autoCapitalize="none" autoCorrect={false} autoComplete="off" importantForAutofill="no" maxLength={numeric ? 10 : 200} inputMode={numeric ? 'numeric' : undefined} selectTextOnFocus={numeric} style={[s.input, error ? { borderColor: tones.danger.text, borderWidth: 2 } : null]} />
      {error ? <Text accessibilityLiveRegion="polite" style={{ fontFamily: font.medium, fontSize: 14, color: tones.danger.text }}>{error}</Text> : null}
    </View>
  );
}

export interface Question { text: string; choices: { label: string; icon?: IconType; kind?: 'primary' | 'line' | 'danger'; run?: () => void }[] }
/** A question that must be answered. The Android back button and a tap outside do nothing but close it. */
export function Ask({ question, close }: { question: Question | null; close: () => void }) {
  return (
    <Modal visible={!!question} transparent animationType="fade" onRequestClose={close} statusBarTranslucent navigationBarTranslucent>
      <View style={{ flex: 1, backgroundColor: 'rgba(15, 23, 42, .48)', justifyContent: 'center', padding: space[4] }}>
        <Pressable onPress={close} accessible={false} importantForAccessibility="no" tabIndex={-1} style={StyleSheet.absoluteFill} />
        <View accessibilityViewIsModal style={{ backgroundColor: color.surface, borderRadius: radius.card, width: '100%', maxWidth: 480, maxHeight: '90%', alignSelf: 'center' }}>
          <ScrollView style={{ flexGrow: 0 }} contentContainerStyle={{ padding: space[4], gap: space[3] }}>
            <Text accessibilityRole="header" style={[s.body, { fontFamily: font.semibold, color: color.heading }]}>{question?.text}</Text>
            {question?.choices.map((c) => <Button key={c.label} icon={c.icon} kind={c.kind} onPress={() => { close(); c.run?.(); }}>{c.label}</Button>)}
          </ScrollView>
        </View>
      </View>
    </Modal>
  );
}

/** Owner rule: every footer credits Opes Health Systems and links to its website. */
export function PoweredBy({ onPaper = false }: { onPaper?: boolean }) {
  const { t } = useText();
  const c = onPaper ? auth.muted : color.muted;
  return (
    <Pressable accessibilityRole="link" onPress={() => { void Linking.openURL(OPES); }} style={{ minHeight: TARGET, justifyContent: 'center', alignSelf: 'flex-start' }}>
      <Text style={{ fontFamily: font.body, fontSize: 14, color: c }}>{t('powered')} <Text style={{ fontFamily: font.semibold, textDecorationLine: 'underline' }}>Opes Health Systems</Text></Text>
    </Pressable>
  );
}

export const s = StyleSheet.create({
  h1: { fontFamily: font.semibold, fontSize: 24, lineHeight: 32, color: color.heading },
  h2: { fontFamily: font.semibold, fontSize: 20, lineHeight: 28, color: color.heading, marginTop: space[2] },
  body: { fontFamily: font.body, fontSize: 16, lineHeight: 24 },
  small: { fontFamily: font.body, fontSize: 14, lineHeight: 20, color: color.muted },
  tile: { fontFamily: font.semibold, fontSize: 16, lineHeight: 24, color: color.headingSoft, flexGrow: 1, flexShrink: 1, flexBasis: 150 },
  card: { backgroundColor: color.surface, borderWidth: 1, borderColor: color.border, borderRadius: radius.card, padding: space[4], gap: space[2] },
  btn: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: space[2], minHeight: TARGET, paddingHorizontal: space[4], paddingVertical: space[2], borderWidth: 1 },
  note: { flexDirection: 'row', gap: space[3], borderWidth: 1, borderRadius: radius.card, padding: space[3] },
  paperNote: { borderWidth: 0, borderLeftWidth: 4, borderRadius: radius.auth, padding: space[4] },
  badge: { flexDirection: 'row', alignItems: 'center', gap: space[1], maxWidth: '100%', borderWidth: 1, borderRadius: radius.tag, paddingHorizontal: space[2], paddingVertical: 2, alignSelf: 'flex-start' },
  input: { minHeight: 48, borderWidth: 1, borderColor: color.control, borderRadius: radius.control, backgroundColor: color.surface, color: color.text, fontFamily: font.body, fontSize: 16, paddingHorizontal: space[3], paddingVertical: space[2] },
  lang: { flexDirection: 'row', borderWidth: 1, overflow: 'hidden' },
  langBtn: { minWidth: TARGET, minHeight: TARGET, alignItems: 'center', justifyContent: 'center' },
});
