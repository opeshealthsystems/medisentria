// Text that belongs to the sign-in family only (sign-in, signed-out, session-ended, no-access, re-verify prompt).
// English is the reference; French is typed against it, so a missing or extra key fails the build.
// Existing strings in publicText.ts ('pub.si*', 'pub.na*', 'pub.su*') stay where they are and keep being used.
import { useSession } from './session';
import type { Lang } from './i18n';

const en = {
  'auth.eyebrow': 'Secure access',
  'auth.statement': 'One national picture of health threats.',
  'auth.statementSub': 'Reports from clinics, laboratories and communities, checked and brought together for the people who must act.',
  'auth.panelLabel': 'About this platform',
  'auth.requestLink': 'Request access',
  'auth.testInfra': 'Test infrastructure',
  'auth.testOnly': 'Test only',
  'auth.testLead': 'You are using a synthetic test sign-in. It holds no real accounts and is never used in production.',
  'auth.tokenLead': 'Paste a token issued for a synthetic account. This box does not exist in production builds.',
  'auth.signedOutLead': 'If this is a shared computer, close the window.',
  'auth.endedTitle': 'For your security',
  'auth.endedLead': 'Sessions end after a period without activity or when access changes.',
  'auth.naEyebrow': 'Access pending',
  'auth.naHow': 'Access is issued by your organisation and approved by a second person. Nothing here can be unlocked from this screen.',
  'auth.scanTitle': 'Live scan · illustration only',
  'auth.scanVirus': 'Virus',
  'auth.scanBacterium': 'Bacterium',
  'auth.scanParasite': 'Parasite',
  'auth.scanCocci': 'Coccal bacteria',
  'auth.scanBlood': 'Blood-stage parasite',
  'auth.scanDetected': 'Detected',
  'auth.scanSub': 'Illustration only. No real data.',
} as const;

export type AuthKey = keyof typeof en;

const fr: Record<AuthKey, string> = {
  'auth.eyebrow': 'Accès sécurisé',
  'auth.statement': 'Une vue nationale des menaces sanitaires.',
  'auth.statementSub': 'Les rapports des centres de santé, des laboratoires et des communautés, vérifiés et réunis pour ceux qui doivent agir.',
  'auth.panelLabel': 'À propos de cette plateforme',
  'auth.requestLink': 'Demander un accès',
  'auth.testInfra': 'Infrastructure de test',
  'auth.testOnly': 'Test uniquement',
  'auth.testLead': 'Vous utilisez une connexion de test synthétique. Elle ne contient aucun compte réel et n’est jamais utilisée en production.',
  'auth.tokenLead': 'Collez un jeton émis pour un compte synthétique. Ce champ n’existe pas dans les versions de production.',
  'auth.signedOutLead': 'Sur un ordinateur partagé, fermez la fenêtre.',
  'auth.endedTitle': 'Pour votre sécurité',
  'auth.endedLead': 'Les sessions se terminent après une période d’inactivité ou lorsque les accès changent.',
  'auth.naEyebrow': 'Accès en attente',
  'auth.naHow': 'L’accès est accordé par votre organisation et approuvé par une seconde personne. Rien ne peut être débloqué depuis cet écran.',
  'auth.scanTitle': 'Balayage en direct · illustration uniquement',
  'auth.scanVirus': 'Virus',
  'auth.scanBacterium': 'Bactérie',
  'auth.scanParasite': 'Parasite',
  'auth.scanCocci': 'Coques (bactéries)',
  'auth.scanBlood': 'Parasite au stade sanguin',
  'auth.scanDetected': 'Détection',
  'auth.scanSub': 'Illustration uniquement. Aucune donnée réelle.',
};

export const authDictionaries: Record<Lang, Record<AuthKey, string>> = { en, fr };
export const authText = (lang: Lang, key: AuthKey): string => authDictionaries[lang][key];
/** Translator for the sign-in family. */
export function useAuthText(): (key: AuthKey) => string {
  const { lang } = useSession();
  return (key) => authText(lang, key);
}
