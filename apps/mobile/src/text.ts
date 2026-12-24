/** Every word in the app. Where the platform already has a wording (apps/web/src/i18n.ts, publicText.ts, labels.ts) it is the same one. */
import { PHONE, type Trouble } from './logic';

export type Lang = 'en' | 'fr';

const en = {
  demo: 'Demonstration only: invented data. Never enter details of a real person.',
  powered: 'Powered by', website: 'About MEDISENTRIA', back: 'Back', retry: 'Try again', loading: 'Loading…', language: 'Language',
  eyebrow: 'Secure access', signInTitle: 'Sign in', signInLead: 'This app shows the MEDISENTRIA demonstration. Sign in as one of its invented people. No password is needed.', signIn: 'Choose who to sign in as', signingIn: 'Signing in…',
  secure: 'What this phone keeps is encrypted, and is removed when you sign out. Reports you have not sent stay until you send or delete them.',
  chooseTitle: 'Who are you today?', chooseLead: 'Each person sees only what their work allows, as on the platform.',
  signInFailed: 'Sign-in did not work. Check your connection and try again.', ended: 'For your security', endedBody: 'Your session ended. Sign in again to continue. Reports saved on this phone are kept.',
  signedOut: 'You have signed out.', notRemoved: 'You have signed out, but what this phone had read could not be removed. It stays encrypted. Restart the phone and sign out again.', beingSent: 'This report is being sent. Wait a moment.', arrived: 'The platform already received this report as you first sent it. The changes you made afterwards were not added. Open the received report to compare, then delete this one.', openArrived: 'Open the received report',
  home: 'Home', casesTab: 'Cases', cases: 'Case signals', notices: 'Notifications', saved: 'Unsent reports', account: 'Account',
  welcome: 'Welcome', welcomeLead: 'Choose an area. Only the areas available to your roles are shown.', welcomeBack: 'Welcome back,', scope: 'Scope: the areas you have been granted',
  today: 'At a glance', overdue: 'Overdue notifications', classified: 'Classified cases', waiting: 'Awaiting classification', onTime: 'Receipt recorded on time', work: 'Your areas',
  casesText: 'Read reported disease cases and their classification.', reportTitle: 'Report a case signal', reportText: 'Report a case, even without a connection. It is sent when you say so.', noticesText: 'See which notifications are due or overdue.', savedText: 'Reports on this phone that have not been sent.',
  more: 'More on the platform', moreText: 'Other areas open on the website.',
  stale: 'No connection. Showing what was last read on {when}.', unreachable: 'The server cannot be reached. Check your connection.', refused: 'Your role does not allow this.', failed: 'This could not be done ({reason}).', nothing: 'Nothing to show.', loadMore: 'Show more',
  condition: 'Disease', classification: 'Classification', state: 'Status', event: 'Event date and time', onset: 'Symptom onset date (if known)', reported: 'Reported', by: 'by', evidence: 'Evidence reference', person: 'Person link (reference only)', notification: 'Notification', none: 'None', code: 'Code',
  deadline: 'Deadline', recipient: 'Recipient', receipt: 'Receipt reference', isOverdue: 'Overdue', details: 'Details',
  formLead: 'Give references only. Never write a person’s name.', evidenceHint: 'For example clinic:register-12', personHint: 'For example link:demo-34', dateLabel: 'Event date', timeLabel: 'Time', dateHint: 'Day/month/year, for example 23/12/2026', now: 'Now', yesterday: 'Yesterday',
  save: 'Save on this phone', send: 'Send now', sending: 'Sending…', delete: 'Delete this report', deleteAsk: 'Delete this unsent report? This cannot be undone.', cancel: 'Cancel', sent: 'Report sent.', savedNote: 'Saved on this phone. It has not been sent.', notSent: 'Not sent', noConnection: 'No connection. The report is saved on this phone; send it when you are connected.',
  noDiseases: 'The list of diseases could not be loaded. Connect to the internet, then try again.',
  'e.reference': 'Use letters, numbers and - _ . : / # only, without spaces.', 'e.condition': 'Choose a disease.', 'e.date': 'Enter a real date.', 'e.future': 'This is in the future.', 'e.onset': 'Enter a real date, not later than the event date.',
  signOut: 'Sign out', signOutAsk: 'Sign out? Unsent reports on this phone: {n}. They stay here for this person.', signOutPlain: 'Sign out of this phone?', roles: 'Roles', signedInAs: 'Signed in as', version: 'Version',
  storeFail: 'This phone could not open its encrypted storage, so nothing can be saved. Restart the phone. Do not remove the app: that would delete reports you have not sent.',
  savedTab: 'Unsent', timeHint: '24-hour time, for example 14:30', failedPlain: 'This could not be done. Try again later.', noRules: 'No disease can be reported yet.', fromList: 'No connection. These details come from the list you read earlier.', opensCase: 'Opens the case',
  leaveAsk: 'Leave without saving? What you typed will be lost.', leave: 'Leave', notSentFix: 'The report was not sent. Correct the fields marked in red.', notSavedFix: 'The report was not saved. Correct the fields marked in red.',
  lostDrafts: 'This phone could no longer open what it had kept. Reports saved here before and not sent could not be recovered: if you had any, report them again.', understood: 'I understand',
  'e.required': 'Fill in this field.', 'e.time': 'Enter a real time, for example 14:30.',
};
export type Key = keyof typeof en;

const fr: Record<Key, string> = {
  demo: 'Démonstration uniquement : données fictives. Ne saisissez jamais les données d’une personne réelle.',
  powered: 'Propulsé par', website: 'À propos de MEDISENTRIA', back: 'Retour', retry: 'Réessayer', loading: 'Chargement…', language: 'Langue',
  eyebrow: 'Accès sécurisé', signInTitle: 'Connexion', signInLead: 'Cette application présente la démonstration de MEDISENTRIA. Connectez-vous comme l’une de ses personnes fictives. Aucun mot de passe n’est nécessaire.', signIn: 'Choisir une personne', signingIn: 'Connexion en cours…',
  secure: 'Ce que ce téléphone conserve est chiffré et supprimé à la déconnexion. Les déclarations non envoyées restent jusqu’à leur envoi ou leur suppression.',
  chooseTitle: 'Qui êtes-vous aujourd’hui ?', chooseLead: 'Chaque personne ne voit que ce que son travail permet, comme sur la plateforme.',
  signInFailed: 'La connexion a échoué. Vérifiez votre réseau et réessayez.', ended: 'Pour votre sécurité', endedBody: 'Votre session est terminée. Reconnectez-vous pour continuer. Les déclarations enregistrées sur ce téléphone sont conservées.',
  signedOut: 'Vous êtes déconnecté.', notRemoved: 'Vous êtes déconnecté, mais les données lues par ce téléphone n’ont pas pu être supprimées. Elles restent chiffrées. Redémarrez le téléphone et déconnectez-vous à nouveau.', beingSent: 'Cette déclaration est en cours d’envoi. Patientez un instant.', arrived: 'La plateforme a déjà reçu cette déclaration telle que vous l’aviez d’abord envoyée. Les modifications faites ensuite n’ont pas été ajoutées. Ouvrez la déclaration reçue pour comparer, puis supprimez celle-ci.', openArrived: 'Ouvrir la déclaration reçue',
  home: 'Accueil', casesTab: 'Cas', cases: 'Signaux de cas', notices: 'Notifications', saved: 'Déclarations non envoyées', account: 'Compte',
  welcome: 'Bienvenue', welcomeLead: 'Choisissez un domaine. Seuls les domaines liés à vos rôles sont affichés.', welcomeBack: 'Bon retour,', scope: 'Périmètre : les domaines qui vous sont accordés',
  today: 'En bref', overdue: 'Notifications en retard', classified: 'Cas classés', waiting: 'En attente de classification', onTime: 'Accusé enregistré dans les délais', work: 'Vos domaines',
  casesText: 'Consultez les cas déclarés et leur classification.', reportTitle: 'Déclarer un signal de cas', reportText: 'Déclarez un cas, même sans connexion. Il est envoyé quand vous le décidez.', noticesText: 'Consultez les notifications à faire ou en retard.', savedText: 'Déclarations de ce téléphone qui n’ont pas été envoyées.',
  more: 'Plus sur la plateforme', moreText: 'Les autres domaines s’ouvrent sur le site.',
  stale: 'Pas de connexion. Données lues le {when}.', unreachable: 'Le serveur est injoignable. Vérifiez votre connexion.', refused: 'Votre rôle ne le permet pas.', failed: 'Cette action a échoué ({reason}).', nothing: 'Rien à afficher.', loadMore: 'Afficher plus',
  condition: 'Maladie', classification: 'Classification', state: 'Statut', event: 'Date et heure de l’événement', onset: 'Date de début des symptômes (si connue)', reported: 'Déclaré', by: 'par', evidence: 'Référence de la preuve', person: 'Lien vers la personne (référence seulement)', notification: 'Notification', none: 'Aucune', code: 'Code',
  deadline: 'Échéance', recipient: 'Destinataire', receipt: 'Référence de l’accusé', isOverdue: 'En retard', details: 'Détails',
  formLead: 'Donnez uniquement des références. N’écrivez jamais le nom d’une personne.', evidenceHint: 'Par exemple clinic:register-12', personHint: 'Par exemple link:demo-34', dateLabel: 'Date de l’événement', timeLabel: 'Heure', dateHint: 'Jour/mois/année, par exemple 23/12/2026', now: 'Maintenant', yesterday: 'Hier',
  save: 'Enregistrer sur ce téléphone', send: 'Envoyer', sending: 'Envoi…', delete: 'Supprimer cette déclaration', deleteAsk: 'Supprimer cette déclaration non envoyée ? Cette action est définitive.', cancel: 'Annuler', sent: 'Déclaration envoyée.', savedNote: 'Enregistrée sur ce téléphone. Elle n’a pas été envoyée.', notSent: 'Non envoyée', noConnection: 'Pas de connexion. La déclaration est enregistrée sur ce téléphone ; envoyez-la quand le réseau sera revenu.',
  noDiseases: 'La liste des maladies n’a pas pu être chargée. Connectez le téléphone à Internet, puis réessayez.',
  'e.reference': 'Lettres, chiffres et - _ . : / # uniquement, sans espace.', 'e.condition': 'Choisissez une maladie.', 'e.date': 'Saisissez une date réelle.', 'e.future': 'Ce moment est dans le futur.', 'e.onset': 'Saisissez une date réelle, au plus tard celle de l’événement.',
  signOut: 'Se déconnecter', signOutAsk: 'Se déconnecter ? Déclarations non envoyées sur ce téléphone : {n}. Elles y restent pour cette personne.', signOutPlain: 'Se déconnecter de ce téléphone ?', roles: 'Rôles', signedInAs: 'Connecté en tant que', version: 'Version',
  storeFail: 'Ce téléphone n’a pas pu ouvrir son stockage chiffré : rien ne peut être enregistré. Redémarrez le téléphone. Ne supprimez pas l’application : les déclarations non envoyées seraient perdues.',
  savedTab: 'À envoyer', timeHint: 'Heure sur 24 h, par exemple 14:30', failedPlain: 'Cette action a échoué. Réessayez plus tard.', noRules: 'Aucune maladie ne peut encore être déclarée.', fromList: 'Pas de connexion. Ces détails viennent de la liste lue précédemment.', opensCase: 'Ouvre le cas',
  leaveAsk: 'Quitter sans enregistrer ? Votre saisie sera perdue.', leave: 'Quitter', notSentFix: 'La déclaration n’a pas été envoyée. Corrigez les champs signalés en rouge.', notSavedFix: 'La déclaration n’a pas été enregistrée. Corrigez les champs signalés en rouge.',
  lostDrafts: 'Ce téléphone n’a pas pu rouvrir ce qu’il avait conservé. Les déclarations enregistrées ici et non envoyées n’ont pas pu être récupérées : si vous en aviez, déclarez-les à nouveau.', understood: 'J’ai compris',
  'e.required': 'Remplissez ce champ.', 'e.time': 'Saisissez une heure réelle, par exemple 14:30.',
};
const all: Record<Lang, Record<Key, string>> = { en, fr };
export const text = (lang: Lang, key: Key, fill: Record<string, string> = {}): string => Object.entries(fill).reduce((s, [k, v]) => s.replace(`{${k}}`, v), all[lang][key]);

const LABELS: Record<string, [string, string]> = {
  CANDIDATE: ['Awaiting classification', 'En attente de classification'], QUARANTINED: ['Held: no approved rule', 'En attente : aucune règle approuvée'], CLASSIFIED: ['Classified', 'Classé'], RETRACTED: ['Retracted', 'Retiré'],
  SUSPECTED: ['Suspected', 'Suspect'], PROBABLE: ['Probable', 'Probable'], CONFIRMED: ['Confirmed', 'Confirmé'], DRAFT: ['Draft', 'Brouillon'], PREPARED: ['Prepared', 'Préparée'], SENT: ['Sent, awaiting receipt', 'Envoyée, accusé en attente'],
  ACKNOWLEDGED: ['Receipt recorded', 'Accusé enregistré'], ESCALATED: ['Escalated', 'Escaladée'], WITHDRAWN: ['Withdrawn', 'Retirée'],
  surveillance_officer: ['Surveillance officer', 'Agent de surveillance'], district_officer: ['District officer', 'Agent de district'], facility: ['Health facility officer', 'Agent de formation sanitaire'], facility_admin: ['Facility administrator', 'Administrateur de la formation sanitaire'],
  facility_data_officer: ['Facility data officer', 'Agent des données de la formation sanitaire'], civil_liaison: ['Civil registration liaison', 'Agent de liaison de l’état civil'], cold_chain_officer: ['Cold chain officer', 'Agent de la chaîne du froid'], mortality_officer: ['Mortality officer', 'Agent de mortalité'], pharmacist: ['Pharmacist', 'Pharmacien'], vaccinator: ['Vaccinator', 'Vaccinateur'],
};
export const label = (code: string, lang: Lang): string => LABELS[code]?.[lang === 'fr' ? 1 : 0] ?? code.replaceAll('_', ' ').toLowerCase();

/** Why the server refused, in the platform's own words (apps/web/src/codes.ts). */
const REASONS: Record<string, [string, string]> = {
  DUPLICATE_EVIDENCE: ['this evidence was already reported', 'cette preuve a déjà été déclarée'],
  REQUEST_ID_REUSED: ['this request was already sent with different details', 'cette demande a déjà été envoyée avec des détails différents'],
  EVENT_IN_FUTURE: ['the event date is in the future', 'la date de l’événement est dans le futur'],
  ONSET_IN_FUTURE: ['the onset time is in the future', 'l’heure de début est dans le futur'],
  ONSET_AFTER_REPORT: ['the symptom onset date cannot be after the date of the report', 'la date de début des symptômes ne peut pas être postérieure à la date du signalement'],
  FACILITY_OUT_OF_SCOPE: ['that facility is outside your access', 'cette formation sanitaire est hors de votre accès'],
  INVALID_REFERENCE: ['the reference is missing or not valid', 'la référence est absente ou non valable'],
  NO_ACTIVE_GRANT: ['no active access grant', 'aucun accès actif'],
};
/** One sentence for the person, in the language now chosen. A code the app does not know is never shown raw. */
export function say(x: Trouble, lang: Lang): string {
  if (x.status === PHONE) return text(lang, 'storeFail');
  if (x.status === 0) return text(lang, 'unreachable');
  const why = REASONS[x.code]?.[lang === 'fr' ? 1 : 0];
  return why ? text(lang, 'failed', { reason: why }) : text(lang, x.status === 403 ? 'refused' : 'failedPlain');
}
