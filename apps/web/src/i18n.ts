export type Lang = 'en' | 'fr';

const en = {
  appName: 'MEDISENTRIA', skip: 'Skip to main content', menu: 'Menu', navLabel: 'Main navigation', language: 'Language',
  signOut: 'Sign out', signedInAs: 'Signed in as', roles: 'Your roles', noRoles: 'No active role in this organisation',
  'nav.overview': 'Overview', 'nav.teamAccess': 'Team access', 'nav.facilities': 'Health facilities', 'nav.regions': 'Administrative areas',
  'nav.codeSets': 'Code sets', 'nav.auditTrail': 'Audit trail', 'nav.accountSecurity': 'Account security',
  'desc.teamAccess': 'Request, approve and withdraw access for your team.',
  'desc.facilities': 'Register facilities and move them through review to active.',
  'desc.regions': 'Import and publish the official regions, districts and health areas.',
  'desc.codeSets': 'Import, review and publish clinical code sets such as ICD-10 and LOINC.',
  'desc.auditTrail': 'Check that the record of actions has not been altered.',
  'desc.accountSecurity': 'Invite people, enrol sign-in verification, end sessions and suspend accounts.',
  signInTitle: 'Sign in', signInHelp: 'Paste the access token issued for your account. Tokens are kept only for this browser tab.',
  token: 'Access token', signIn: 'Continue', invalidToken: 'That token could not be read.',
  notAllowedTitle: 'You do not have access to this area', notAllowedBody: 'Ask your organisation administrator to request access for you.',
  overviewTitle: 'Welcome', overviewBody: 'Choose an area from the menu. Only the areas available to your roles are shown.',
  loading: 'Loading…', retry: 'Try again', none: 'Nothing to show yet.', actions: 'Actions', status: 'Status', save: 'Save', submit: 'Submit',
  errDenied: 'You are not allowed to do this. Some actions need a recent two-step sign-in.',
  errRejected: 'This was refused because it breaks a safety rule: {reason}.',
  errConflict: 'This conflicts with the current state: {reason}.', errMissing: 'Nothing was found.', errUnavailable: 'The service is not available right now.',
  errNetwork: 'Could not reach the server.', done: 'Done.',
  // team access
  grantSubject: 'Person (account ID)', grantRole: 'Role', grantPurpose: 'Purpose', grantFrom: 'Starts', grantTo: 'Ends', grantRequest: 'Request access',
  grantApproval: 'Approval reference', approve: 'Approve', reject: 'Reject', revoke: 'Withdraw', requestedBy: 'Requested by', expiring: 'Expiring within 30 days',
  deniedByReason: 'Refused attempts by reason', grants: 'Access grants',
  // facilities
  facCode: 'Official facility code', facLicence: 'Licence reference', facExpiry: 'Licence expires', facArea: 'Administrative area code', facRep: 'Representative reference',
  facRegister: 'Register facility', facSearch: 'Open a facility by reference', facReference: 'Facility reference', open: 'Open', resolveDup: 'Resolve duplicate',
  activate: 'Activate', verified: 'Verified facilities', expiringLicences: 'Licences expiring within 60 days', revision: 'Revision', eligible: 'Counts in official reports',
  // regions
  regCountry: 'Country code', regAuthority: 'Authority reference', regEffective: 'Effective from', regUnits: 'Areas (one per line: level, code, name, parent code, from, to)',
  regImport: 'Import version', regPublish: 'Publish', regCompare: 'Compare with current', regAsOf: 'Show areas as of', regShow: 'Show', versions: 'Versions',
  unmapped: 'Facilities without an area', added: 'Added', removed: 'Removed', changed: 'Changed',
  // code sets
  csSystem: 'Code system', csVersion: 'Version', csEdition: 'Edition', csLicence: 'Source licence', csConcepts: 'Codes (one per line: code, display, language)',
  csImport: 'Import release', csImpact: 'Review impact', csPublish: 'Publish', csRollback: 'Roll back', csLookup: 'Look up a code', csCode: 'Code', csReleases: 'Releases',
  displayChanged: 'Display changed', unmappedCodes: 'Codes without mapping', integrityDigest: 'Content digest',
  // audit
  verify: 'Verify the record', intact: 'The record is intact.', broken: 'The record has been altered at entry {seq}.', checked: '{n} entries checked',
  events: 'Recent actions', coverage: 'Coverage', allowed: 'Allowed', denied: 'Refused', when: 'When', who: 'Who', what: 'Action', result: 'Result',
  // security
  invite: 'Invite a person', inviteRef: 'Invitation reference', enrol: 'Enrol my sign-in verification', endSession: 'End a session or device',
  kind: 'What to end', kindSession: 'Session', kindDevice: 'Device', kindSubject: 'All sessions of a person', target: 'Identifier',
  suspend: 'Suspend account', reactivate: 'Reactivate account', securityEvents: 'Revocations and suspensions',
} as const;

export type Key = keyof typeof en;

const fr: Record<Key, string> = {
  appName: 'MEDISENTRIA', skip: 'Aller au contenu principal', menu: 'Menu', navLabel: 'Navigation principale', language: 'Langue',
  signOut: 'Se déconnecter', signedInAs: 'Connecté en tant que', roles: 'Vos rôles', noRoles: 'Aucun rôle actif dans cette organisation',
  'nav.overview': 'Accueil', 'nav.teamAccess': "Accès de l'équipe", 'nav.facilities': 'Formations sanitaires', 'nav.regions': 'Zones administratives',
  'nav.codeSets': 'Jeux de codes', 'nav.auditTrail': "Journal d'audit", 'nav.accountSecurity': 'Sécurité des comptes',
  'desc.teamAccess': "Demandez, approuvez et retirez les accès de votre équipe.",
  'desc.facilities': "Enregistrez les formations sanitaires et conduisez-les de l'examen à l'activation.",
  'desc.regions': 'Importez et publiez les régions, districts et aires de santé officiels.',
  'desc.codeSets': 'Importez, examinez et publiez les jeux de codes cliniques tels que CIM-10 et LOINC.',
  'desc.auditTrail': "Vérifiez que le registre des actions n'a pas été modifié.",
  'desc.accountSecurity': 'Invitez des personnes, activez la vérification de connexion, terminez des sessions et suspendez des comptes.',
  signInTitle: 'Connexion', signInHelp: "Collez le jeton d'accès émis pour votre compte. Il n'est conservé que pour cet onglet.",
  token: "Jeton d'accès", signIn: 'Continuer', invalidToken: "Ce jeton n'a pas pu être lu.",
  notAllowedTitle: "Vous n'avez pas accès à cette zone", notAllowedBody: "Demandez à l'administrateur de votre organisation de demander l'accès pour vous.",
  overviewTitle: 'Bienvenue', overviewBody: 'Choisissez une zone dans le menu. Seules les zones disponibles pour vos rôles sont affichées.',
  loading: 'Chargement…', retry: 'Réessayer', none: 'Rien à afficher pour le moment.', actions: 'Actions', status: 'Statut', save: 'Enregistrer', submit: 'Envoyer',
  errDenied: "Vous n'êtes pas autorisé à faire cela. Certaines actions exigent une connexion récente en deux étapes.",
  errRejected: "Refusé car une règle de sécurité n'est pas respectée : {reason}.",
  errConflict: "Cela entre en conflit avec l'état actuel : {reason}.", errMissing: 'Rien trouvé.', errUnavailable: "Le service n'est pas disponible pour le moment.",
  errNetwork: 'Serveur injoignable.', done: 'Terminé.',
  grantSubject: 'Personne (identifiant de compte)', grantRole: 'Rôle', grantPurpose: 'Finalité', grantFrom: 'Début', grantTo: 'Fin', grantRequest: "Demander l'accès",
  grantApproval: "Référence d'approbation", approve: 'Approuver', reject: 'Rejeter', revoke: 'Retirer', requestedBy: 'Demandé par', expiring: 'Expire dans 30 jours',
  deniedByReason: 'Tentatives refusées par motif', grants: "Accès accordés",
  facCode: 'Code officiel de la formation sanitaire', facLicence: "Référence de l'autorisation", facExpiry: "Fin de l'autorisation", facArea: 'Code de la zone administrative', facRep: 'Référence du représentant',
  facRegister: 'Enregistrer la formation sanitaire', facSearch: 'Ouvrir une formation sanitaire par référence', facReference: 'Référence', open: 'Ouvrir', resolveDup: 'Résoudre le doublon',
  activate: 'Activer', verified: 'Formations sanitaires vérifiées', expiringLicences: 'Autorisations expirant dans 60 jours', revision: 'Révision', eligible: 'Compte dans les rapports officiels',
  regCountry: 'Code du pays', regAuthority: "Référence de l'autorité", regEffective: 'En vigueur depuis', regUnits: 'Zones (une par ligne : niveau, code, nom, code parent, début, fin)',
  regImport: 'Importer la version', regPublish: 'Publier', regCompare: 'Comparer avec la version actuelle', regAsOf: 'Afficher les zones au', regShow: 'Afficher', versions: 'Versions',
  unmapped: 'Formations sanitaires sans zone', added: 'Ajoutées', removed: 'Retirées', changed: 'Modifiées',
  csSystem: 'Système de codes', csVersion: 'Version', csEdition: 'Édition', csLicence: 'Licence de la source', csConcepts: 'Codes (un par ligne : code, libellé, langue)',
  csImport: 'Importer la publication', csImpact: "Examiner l'impact", csPublish: 'Publier', csRollback: 'Revenir en arrière', csLookup: 'Rechercher un code', csCode: 'Code', csReleases: 'Publications',
  displayChanged: 'Libellé modifié', unmappedCodes: 'Codes sans correspondance', integrityDigest: 'Empreinte du contenu',
  verify: 'Vérifier le registre', intact: 'Le registre est intact.', broken: "Le registre a été modifié à l'entrée {seq}.", checked: '{n} entrées vérifiées',
  events: 'Actions récentes', coverage: 'Couverture', allowed: 'Autorisées', denied: 'Refusées', when: 'Quand', who: 'Qui', what: 'Action', result: 'Résultat',
  invite: 'Inviter une personne', inviteRef: "Référence d'invitation", enrol: 'Activer ma vérification de connexion', endSession: 'Terminer une session ou un appareil',
  kind: 'Que terminer', kindSession: 'Session', kindDevice: 'Appareil', kindSubject: "Toutes les sessions d'une personne", target: 'Identifiant',
  suspend: 'Suspendre le compte', reactivate: 'Réactiver le compte', securityEvents: 'Révocations et suspensions',
};

export const dictionaries: Record<Lang, Record<Key, string>> = { en, fr };

export function translate(lang: Lang, key: Key, vars?: Record<string, string | number>): string {
  let text = dictionaries[lang][key] ?? dictionaries.en[key];
  for (const [k, v] of Object.entries(vars ?? {})) text = text.replace(`{${k}}`, String(v));
  return text;
}
