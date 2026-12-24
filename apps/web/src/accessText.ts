// Text for the public "Request access" page. English is the reference; French is typed against it (parity enforced by the
// build and by accessText.test.ts). There is no sign-up form in this platform: accounts are issued by the organisation and
// access is granted by approval, so this page only explains the process and collects nothing.
import type { Lang } from './i18n';

const en = {
  'ra.title': 'Request access',
  'ra.lead': 'MEDISENTRIA has no public sign-up. Your organisation issues your account, and a second person approves the access you need. This page explains how it works. Nothing is collected here.',
  'ra.howTitle': 'How access works',
  'ra.step': 'Step {n}',
  'ra.s1.title': 'Your organisation issues your account',
  'ra.s1.body': 'Your organisation creates your sign-in account. MEDISENTRIA never sees your password.',
  'ra.s2.title': 'Your administrator requests your access',
  'ra.s2.body': 'An administrator at your organisation asks for the role and the area you need, such as a facility or a district.',
  'ra.s3.title': 'A second person approves',
  'ra.s3.body': 'The person who asks cannot be the person who approves. Nothing is granted until someone else has reviewed the request.',
  'ra.s4.title': 'You sign in',
  'ra.s4.body': 'Sign in with your organisation account. For sensitive actions you may be asked to confirm it is you again.',
  'ra.prepTitle': 'What to have ready',
  'ra.prep1.title': 'Your organisation',
  'ra.prep1.body': 'The name of the organisation you work for.',
  'ra.prep2.title': 'The role you need',
  'ra.prep2.body': 'What you do, for example “data officer” or “district officer”.',
  'ra.prep3.title': 'Your facility or area',
  'ra.prep3.body': 'The health facility, district or region you are responsible for.',
  'ra.rolesLink': 'See the roles',
  'ra.whyTitle': 'Why it works this way',
  'ra.why': 'Health information is sensitive. Access is denied unless it has been granted for a specific role and area, so that each person sees only what they need to do their work.',
  'ra.haveTitle': 'Already have an account?',
  'ra.haveBody': 'Sign in to continue to your workspace.',
  'ra.notSureTitle': 'Not sure who your administrator is?',
  'ra.notSureBody': 'Ask your organisation’s focal point for MEDISENTRIA, or your supervisor.',
  'ra.signIn': 'Sign in',
  'ra.figCaption': 'Fig. 1  Each ring is a check before access is granted. Illustration only.',
} as const;

export type AccessKey = keyof typeof en;

const fr: Record<AccessKey, string> = {
  'ra.title': 'Demander un accès',
  'ra.lead': 'MEDISENTRIA n’a pas d’inscription publique. Votre organisation crée votre compte, et une seconde personne approuve l’accès dont vous avez besoin. Cette page explique la marche à suivre. Aucune donnée n’est collectée ici.',
  'ra.howTitle': 'Comment l’accès est accordé',
  'ra.step': 'Étape {n}',
  'ra.s1.title': 'Votre organisation vous attribue un compte',
  'ra.s1.body': 'Votre organisation crée votre compte de connexion. MEDISENTRIA ne voit jamais votre mot de passe.',
  'ra.s2.title': 'Votre administrateur demande votre accès',
  'ra.s2.body': 'Un administrateur de votre organisation demande le rôle et la zone dont vous avez besoin, par exemple une formation sanitaire ou un district.',
  'ra.s3.title': 'Une seconde personne approuve',
  'ra.s3.body': 'La personne qui demande ne peut pas être celle qui approuve. Rien n’est accordé tant qu’une autre personne n’a pas examiné la demande.',
  'ra.s4.title': 'Vous vous connectez',
  'ra.s4.body': 'Connectez-vous avec le compte de votre organisation. Pour les actions sensibles, il peut vous être demandé de confirmer à nouveau votre identité.',
  'ra.prepTitle': 'Ce qu’il faut préparer',
  'ra.prep1.title': 'Votre organisation',
  'ra.prep1.body': 'Le nom de l’organisation pour laquelle vous travaillez.',
  'ra.prep2.title': 'Le rôle dont vous avez besoin',
  'ra.prep2.body': 'Ce que vous faites, par exemple « agent des données » ou « agent de district ».',
  'ra.prep3.title': 'Votre formation sanitaire ou votre zone',
  'ra.prep3.body': 'La formation sanitaire, le district ou la région dont vous êtes responsable.',
  'ra.rolesLink': 'Voir les rôles',
  'ra.whyTitle': 'Pourquoi cette procédure',
  'ra.why': 'Les informations de santé sont sensibles. L’accès est refusé tant qu’il n’a pas été accordé pour un rôle et une zone précis, afin que chaque personne ne voie que ce dont elle a besoin pour son travail.',
  'ra.haveTitle': 'Vous avez déjà un compte ?',
  'ra.haveBody': 'Connectez-vous pour accéder à votre espace.',
  'ra.notSureTitle': 'Vous ne savez pas qui est votre administrateur ?',
  'ra.notSureBody': 'Adressez-vous au point focal MEDISENTRIA de votre organisation ou à votre responsable.',
  'ra.signIn': 'Se connecter',
  'ra.figCaption': 'Fig. 1  Chaque anneau est une vérification avant l’octroi d’un accès. Illustration uniquement.',
};

export const accessDictionaries: Record<Lang, Record<AccessKey, string>> = { en, fr };

export function accessText(lang: Lang, key: AccessKey, vars?: Record<string, string | number>): string {
  let text = accessDictionaries[lang][key] ?? accessDictionaries.en[key];
  for (const [k, v] of Object.entries(vars ?? {})) text = text.replace(`{${k}}`, String(v));
  return text;
}
