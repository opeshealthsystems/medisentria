import type { Lang } from './i18n';

// Plain-language text for the codes the server returns. Unknown codes fall back to a readable form so nothing raw is shown as a key.
// A unit test scans the Java sources and fails if a refusal reason used there has no entry here in both languages.
const ACTIONS: Record<string, [string, string]> = {
  ACCESS_REQUEST: ['Requested access', 'Accès demandé'],
  ACCESS_APPROVE: ['Approved access', 'Accès approuvé'],
  ACCESS_REJECT: ['Rejected access', 'Accès rejeté'],
  ACCESS_REVOKE: ['Withdrew access', 'Accès retiré'],
  ACCESS_LIST: ['Viewed access grants', 'Consultation des accès'],
  ACCESS_REPORT: ['Viewed the access report', 'Consultation du rapport d’accès'],
  ACCESS_SELF: ['Viewed own access', 'Consultation de son propre accès'],
  AUDIT_EXPORT: ['Read the audit record', 'Lecture du registre d’audit'],
  AUDIT_VERIFY: ['Verified the audit record', 'Vérification du registre d’audit'],
  AUDIT_COVERAGE: ['Viewed audit coverage', 'Consultation de la couverture d’audit'],
  FACILITY_SUBMIT: ['Registered a facility', 'Formation sanitaire enregistrée'],
  FACILITY_RESOLVE_DUPLICATE: ['Resolved a facility duplicate', 'Doublon de formation sanitaire résolu'],
  FACILITY_APPROVE: ['Approved a facility', 'Formation sanitaire approuvée'],
  FACILITY_ACTIVATE: ['Activated a facility', 'Formation sanitaire activée'],
  FACILITY_READ: ['Viewed a facility', 'Consultation d’une formation sanitaire'],
  FACILITY_REPORT: ['Viewed the facility report', 'Consultation du rapport des formations sanitaires'],
  GEOGRAPHY_IMPORT: ['Imported administrative areas', 'Zones administratives importées'],
  GEOGRAPHY_PUBLISH: ['Published administrative areas', 'Zones administratives publiées'],
  GEOGRAPHY_COMPARE: ['Compared area versions', 'Versions de zones comparées'],
  GEOGRAPHY_READ: ['Viewed administrative areas', 'Consultation des zones administratives'],
  GEOGRAPHY_REPORT: ['Viewed the areas report', 'Consultation du rapport des zones'],
  IDENTITY_INVITE: ['Invited a person', 'Personne invitée'],
  IDENTITY_MFA_ENROLL: ['Enrolled sign-in verification', 'Vérification de connexion activée'],
  IDENTITY_SESSION_REGISTER: ['Registered a session', 'Session enregistrée'],
  IDENTITY_REVOKE: ['Ended a session or device', 'Session ou appareil terminé'],
  IDENTITY_SUSPEND: ['Suspended an account', 'Compte suspendu'],
  IDENTITY_REACTIVATE: ['Reactivated an account', 'Compte réactivé'],
  IDENTITY_REPORT: ['Viewed the security report', 'Consultation du rapport de sécurité'],
  TERMINOLOGY_IMPORT: ['Imported a code set release', 'Publication de jeu de codes importée'],
  TERMINOLOGY_IMPACT: ['Reviewed release impact', 'Impact de la publication examiné'],
  TERMINOLOGY_PUBLISH: ['Published a code set release', 'Publication de jeu de codes publiée'],
  TERMINOLOGY_ROLLBACK: ['Rolled back a code set release', 'Retour arrière d’une publication'],
  TERMINOLOGY_LOOKUP: ['Looked up a code', 'Code recherché'],
  TERMINOLOGY_LIST: ['Listed code set releases', 'Publications listées'],
};
const REASONS: Record<string, [string, string]> = {
  NO_ACTIVE_GRANT: ['no active access grant', 'aucun accès actif'],
  STEP_UP_REQUIRED: ['a recent two-step sign-in is required', 'une connexion récente en deux étapes est requise'],
  SUBJECT_SUSPENDED: ['the account is suspended', 'le compte est suspendu'],
  SESSION_REVOKED: ['the session was ended', 'la session a été terminée'],
  DEVICE_REVOKED: ['the device was ended', 'l’appareil a été terminé'],
  SUBJECT_REVOKED: ['all sessions of this person were ended', 'toutes les sessions de cette personne ont été terminées'],
  SELF_APPROVAL: ['you cannot approve your own request', 'vous ne pouvez pas approuver votre propre demande'],
  SELF_SUSPENSION: ['you cannot suspend your own account', 'vous ne pouvez pas suspendre votre propre compte'],
  SEPARATION_OF_DUTIES: ['this role cannot be combined with another role held', 'ce rôle ne peut pas être combiné avec un autre rôle détenu'],
  GRANT_TOO_LONG: ['the access period is too long', 'la période d’accès est trop longue'],
  GRANT_ALREADY_EXPIRED: ['the access period has already ended', 'la période d’accès est déjà terminée'],
  NOT_APPROVED: ['approval is missing', 'l’approbation est manquante'],
  REQUEST_ID_REUSED: ['this request was already sent with different details', 'cette demande a déjà été envoyée avec des détails différents'],
  COUNTRY_NOT_PERMITTED: ['this country is not permitted', 'ce pays n’est pas autorisé'],
  DUPLICATE_CODE_IN_VERSION: ['a code appears twice in this version', 'un code apparaît deux fois dans cette version'],
  DUPLICATE_CONCEPT: ['a code appears twice', 'un code apparaît deux fois'],
  GEOGRAPHY_NOT_EFFECTIVE: ['the area is not in effect', 'la zone n’est pas en vigueur'],
  INVALID_UNIT_PERIOD: ['the dates of an area are not valid', 'les dates d’une zone ne sont pas valides'],
  ORPHANED_PARENT: ['a parent area is missing', 'une zone parente est manquante'],
  OVERLAPPING_EFFECTIVE_VERSION: ['another version covers the same dates', 'une autre version couvre les mêmes dates'],
  VERSION_ID_REUSED: ['this version was already sent with different content', 'cette version a déjà été envoyée avec un contenu différent'],
  LICENCE_EXPIRED: ['the licence has expired', 'l’autorisation a expiré'],
  UNKNOWN_OFFICIAL_CODE: ['the official facility code is not in the registry', 'le code officiel n’est pas dans le registre'],
  UNRESOLVED_DUPLICATE: ['a possible duplicate must be resolved first', 'un doublon possible doit d’abord être résolu'],
  DUPLICATE_OFFICIAL_CODE: ['this official code is already registered', 'ce code officiel est déjà enregistré'],
  DUPLICATE_FLAGGED: ['a possible duplicate was flagged', 'un doublon possible a été signalé'],
  SUSPEND_BEFORE_CORRECTION: ['suspend the facility before correcting it', 'suspendez la formation sanitaire avant de la corriger'],
  REVISION_ALREADY_EXISTS: ['this revision already exists', 'cette révision existe déjà'],
  REVISION_OUT_OF_SEQUENCE: ['the revision number is out of sequence', 'le numéro de révision est hors séquence'],
  MISSING_OR_UNKNOWN_CODE_SYSTEM: ['the code system is missing or unknown', 'le système de codes est manquant ou inconnu'],
  CODE_SYSTEM_EDITION_CONFLATION: ['the edition does not match the code system', 'l’édition ne correspond pas au système de codes'],
  INVALID_CODE_FORMAT: ['a code has an invalid format', 'un code a un format invalide'],
  INVALID_MAPPING: ['a mapping is not valid', 'une correspondance n’est pas valide'],
  MAPPING_EVIDENCE_REQUIRED: ['a mapping needs evidence', 'une correspondance nécessite une preuve'],
  NO_ROLLBACK_TARGET: ['there is no earlier release to return to', 'il n’y a pas de publication antérieure'],
  VERSION_ALREADY_IMPORTED: ['this version was already imported', 'cette version a déjà été importée'],
  RELEASE_ID_REUSED: ['this release was already sent with different content', 'cette publication a déjà été envoyée avec un contenu différent'],
  MFA_NOT_ASSERTED_BY_ISSUER: ['the sign-in provider did not confirm two-step verification', 'le fournisseur de connexion n’a pas confirmé la vérification en deux étapes'],
  TOKEN_ID_REQUIRED: ['the sign-in token has no identifier', 'le jeton de connexion n’a pas d’identifiant'],
  SESSION_ALREADY_REGISTERED: ['this session is already registered', 'cette session est déjà enregistrée'],
  ACCOUNT_ALREADY_INVITED: ['this person was already invited', 'cette personne a déjà été invitée'],
  AUDIT_UNAVAILABLE: ['the audit record is unavailable', 'le registre d’audit est indisponible'],
  EVENT_ID_REUSED_WITH_DIFFERENT_PAYLOAD: ['this entry identifier was reused with different content', 'cet identifiant d’entrée a été réutilisé avec un contenu différent'],
  OHN_NOT_CONFIGURED: ['the partner connection is not configured', 'la connexion au partenaire n’est pas configurée'],
  OHN_UNREACHABLE: ['the partner service is unreachable', 'le service partenaire est injoignable'],
  OHN_MALFORMED_RECEIPT: ['the partner receipt is malformed', 'le reçu du partenaire est mal formé'],
  NETWORK: ['the server could not be reached', 'le serveur est injoignable'],
};
const EVENTS: Record<string, [string, string]> = {
  INVITED: ['Invited', 'Invité'],
  MFA_ENROLLED: ['Sign-in verification enrolled', 'Vérification de connexion activée'],
  SESSION_ISSUED: ['Session issued', 'Session émise'],
  SESSION_REGISTERED: ['Session registered', 'Session enregistrée'],
  SESSION_REVOKED: ['Session ended', 'Session terminée'],
  DEVICE_REVOKED: ['Device ended', 'Appareil terminé'],
  SUBJECT_REVOKED: ['All sessions ended', 'Toutes les sessions terminées'],
  SUSPENDED: ['Account suspended', 'Compte suspendu'],
  REACTIVATED: ['Account reactivated', 'Compte réactivé'],
};

const humanise = (code: string) => code.replaceAll('_', ' ').toLowerCase();
const pick = (table: Record<string, [string, string]>, code: string | null | undefined, lang: Lang): string => {
  if (!code) return '';
  const hit = table[code];
  return hit ? hit[lang === 'fr' ? 1 : 0] : humanise(code);
};
export const actionText = (code: string | null | undefined, lang: Lang) => pick(ACTIONS, code, lang);
export const reasonText = (code: string | null | undefined, lang: Lang) => {
  if (code && code.startsWith('INVALID_STATE_')) return lang === 'fr' ? `état actuel : ${humanise(code.slice(14))}` : `current state: ${humanise(code.slice(14))}`;
  return pick(REASONS, code, lang);
};
export const eventText = (code: string | null | undefined, lang: Lang) => pick(EVENTS, code, lang);
export const KNOWN = { actions: Object.keys(ACTIONS), reasons: Object.keys(REASONS), events: Object.keys(EVENTS) };
