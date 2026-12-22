/** Readable names for the ICD-10 condition codes NCD packs are defined for; any other code is shown as the code itself. */
const NAMES = {
    I10: { en: 'Hypertension', fr: 'Hypertension artérielle' },
    E10: { en: 'Type 1 diabetes', fr: 'Diabète de type 1' },
    E11: { en: 'Type 2 diabetes', fr: 'Diabète de type 2' },
    E14: { en: 'Diabetes', fr: 'Diabète' },
    J45: { en: 'Asthma', fr: 'Asthme' },
    J44: { en: 'Chronic obstructive pulmonary disease', fr: 'Bronchopneumopathie chronique obstructive' },
    I50: { en: 'Heart failure', fr: 'Insuffisance cardiaque' },
    N18: { en: 'Chronic kidney disease', fr: 'Maladie rénale chronique' },
};
export function conditionName(code, lang) {
    const n = NAMES[code];
    return n ? `${n[lang]} (${code})` : code;
}
/** One cohort entry as shown in the table and the enrolment picker: the same person with two conditions gives two distinguishable choices. */
export function cohortChoice(e, lang) {
    return `${e.patientLink} — ${conditionName(e.conditionCode, lang)}`;
}
