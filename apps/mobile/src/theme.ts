/**
 * The demo's own design values, copied from apps/web/src/styles.css (signed-in pages) and apps/web/src/auth.css (sign-in).
 * Change them there first: the app must look like the platform.
 */
export const auth = {
  ink: '#08202B', bone: '#EFE9DC', dim: '#9DB3BA', amber: '#F0A640', paper: '#F2EEE4', text: '#0B222D', muted: '#47606B', amberInk: '#8F4A00',
  rule: '#CFC8B8', field: '#FBF9F3', pressed: '#123748', disabled: '#DAD5C7',
} as const;

export const color = {
  page: '#F7F5F0', surface: '#FFFFFF', subtle: '#F3F5F7', pressed: '#E2E8F0', text: '#172B4D', muted: '#526174', heading: '#073656', headingSoft: '#104766',
  link: '#0B4AA2', border: '#D9E0E7', control: '#64748B', primary: '#073656', primaryPressed: '#104766', onPrimary: '#FFFFFF', selected: '#E8F0FE', selectedText: '#0B4AA2', tabSelected: '#14667F',
} as const;

export type Tone = 'danger' | 'warning' | 'success' | 'info' | 'neutral';
export const tones: Record<Tone, { text: string; bg: string; border: string }> = {
  danger: { text: '#B42318', bg: '#FDECEC', border: '#C47B7B' },
  warning: { text: '#854D0E', bg: '#FFF4D6', border: '#B28A48' },
  success: { text: '#166534', bg: '#E8F5EC', border: '#72A483' },
  info: { text: '#174EA6', bg: '#EAF2FF', border: '#759BC6' },
  neutral: { text: '#475569', bg: '#EDF1F5', border: '#8897A8' },
};
/** Notices on the sign-in page (.auth .notice in auth.css): no frame, a rule on the left. */
export const paperTones = {
  danger: { text: '#8C1D18', bg: '#F3DCD7', border: '#8C1D18' }, warning: { text: '#5E3200', bg: '#F6E7C8', border: '#8F4A00' }, success: { text: '#1E5B36', bg: '#E2ECDD', border: '#1E5B36' },
} as const;
export const banner = { bg: '#FFF4D6', text: '#5C3606', border: '#B28A48' } as const;

export const font = {
  body: 'Inter_400Regular', medium: 'Inter_500Medium', semibold: 'Inter_600SemiBold', bold: 'Inter_700Bold',
  serif: 'Newsreader_400Regular', serifBold: 'Newsreader_600SemiBold', mono: 'JetBrainsMono_500Medium',
} as const;
export const space = { 1: 4, 2: 8, 3: 12, 4: 16, 6: 24, 8: 32, 12: 48 } as const;
export const radius = { control: 6, card: 8, tag: 4, auth: 2 } as const;
/** The smallest side of anything a finger must hit. */
export const TARGET = 44;
