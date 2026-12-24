import { kit, type Ctx, type Definition } from './kit';
import type { Block, Column, Doc, FormField } from '../model';

const blank = (capability: string, make: (k: ReturnType<typeof kit>) => { title: string; subtitle?: string; blocks: Block[]; landscape?: boolean; people?: boolean }): Definition => ({
  kind: 'FORM', capability,
  build: async (c: Ctx): Promise<Doc> => { const k = kit(c), m = make(k); return k.doc({ kind: 'FORM', capability, form: true, noData: true, title: m.title, subtitle: m.subtitle, blocks: m.blocks, landscape: m.landscape, classification: 'INTERNAL' }); },
});
type K = ReturnType<typeof kit>;
const L = (label: string, span = 3): FormField => ({ label, span }), D = (label: string, span = 3): FormField => ({ label, span, kind: 'date' }), O = (label: string, choices: string[], span = 6): FormField => ({ label, span, kind: 'choice', choices }), B = (label: string, lines = 3): FormField => ({ label, span: 6, kind: 'box', lines });
const yes = (k: K) => [k.s('Yes', 'Oui'), k.s('No', 'Non'), k.s('Not known', 'Inconnu')];
const sex = (k: K) => [k.s('Female', 'Féminin'), k.s('Male', 'Masculin')];
const col = (label: string, grow = 0): Column => ({ label, grow });
const facility = (k: K): FormField[] => [L(k.s('Facility', 'Établissement')), L(k.s('District', 'District'), 2), L(k.s('Form number', 'N° de fiche'), 1)];

export const caseForm = blank('surveillance.cases.read', (k) => ({
  title: k.s('Case notification form', 'Fiche de notification d’un cas'), subtitle: k.s('One form for each person. Enter it in the platform the same day.', 'Une fiche par personne. À saisir dans la plateforme le jour même.'),
  blocks: [
    { type: 'form', title: k.s('Who reports', 'Qui notifie'), fields: [...facility(k), L(k.s('Name of the health worker', 'Nom de l’agent de santé')), L(k.s('Telephone', 'Téléphone'), 1), D(k.s('Date', 'Date'), 2)] },
    { type: 'form', title: k.s('Person', 'Personne'), fields: [L(k.s('Family name and given names', 'Nom et prénoms'), 4), L(k.s('Age (years or months)', 'Âge (ans ou mois)'), 2), O(k.s('Sex', 'Sexe'), sex(k), 2), L(k.s('Village or quarter', 'Village ou quartier'), 2), L(k.s('Telephone of a relative', 'Téléphone d’un proche'), 2)] },
    { type: 'form', title: k.s('Disease suspected', 'Maladie suspectée'), fields: [O(k.s('Tick one', 'Cochez une case'), [k.s('Cholera', 'Choléra'), k.s('Malaria', 'Paludisme'), k.s('Measles', 'Rougeole'), k.s('Meningitis', 'Méningite'), k.s('Yellow fever', 'Fièvre jaune'), k.s('Rabies', 'Rage'), k.s('Polio', 'Polio'), k.s('Haemorrhagic fever', 'Fièvre hémorragique'), 'COVID-19', k.s('Other', 'Autre')]), D(k.s('First symptoms', 'Premiers symptômes'), 2), D(k.s('First visit', 'Première consultation'), 2), O(k.s('Vaccinated against this disease', 'Vacciné contre cette maladie'), yes(k), 2), O(k.s('Admitted', 'Hospitalisé'), yes(k), 2), O(k.s('Outcome', 'Évolution'), [k.s('Alive', 'Vivant'), k.s('Died', 'Décédé')], 2), O(k.s('Sample taken', 'Prélèvement fait'), yes(k), 2), B(k.s('Signs, and contact with other sick people or animals', 'Signes, et contact avec d’autres malades ou des animaux'), 3)] },
    { type: 'sign', people: [k.s('Health worker', 'Agent de santé'), k.s('Head of the facility', 'Responsable de l’établissement')] },
  ],
}));
export const labForm = blank('surveillance.laboratory.read', (k) => ({
  title: k.s('Laboratory request', 'Demande d’analyse'), subtitle: k.s('Goes with the sample. Write the same number on the tube.', 'Accompagne le prélèvement. Écrivez le même numéro sur le tube.'),
  blocks: [
    { type: 'form', title: k.s('Request', 'Demande'), fields: [...facility(k), L(k.s('Requested by', 'Demandé par'), 2), L(k.s('Telephone', 'Téléphone'), 2), O(k.s('Urgent', 'Urgent'), [k.s('Yes', 'Oui'), k.s('No', 'Non')], 2)] },
    { type: 'form', title: k.s('Person', 'Personne'), fields: [L(k.s('Family name and given names', 'Nom et prénoms'), 4), L(k.s('Age', 'Âge'), 1), O(k.s('Sex', 'Sexe'), k.l === 'fr' ? ['F', 'M'] : ['F', 'M'], 1)] },
    { type: 'form', title: k.s('Sample', 'Prélèvement'), fields: [O(k.s('Kind', 'Nature'), [k.s('Blood', 'Sang'), k.s('Stool', 'Selles'), k.s('Spinal fluid', 'Liquide cérébrospinal'), k.s('Nose or throat swab', 'Écouvillon nez ou gorge'), k.s('Sputum', 'Crachat'), k.s('Urine', 'Urine'), k.s('Other', 'Autre')]), D(k.s('Taken on', 'Prélevé le')), L(k.s('Time', 'Heure'), 1), L(k.s('Kept at (°C)', 'Conservé à (°C)'), 2), O(k.s('Tests asked for', 'Examens demandés'), [k.s('Cholera culture', 'Culture choléra'), k.s('Malaria rapid test', 'Test rapide paludisme'), k.s('Malaria smear', 'Frottis paludisme'), k.s('Measles IgM', 'IgM rougeole'), k.s('Yellow fever IgM', 'IgM fièvre jaune'), k.s('Meningitis', 'Méningite'), k.s('Tuberculosis', 'Tuberculose'), k.s('Resistance', 'Résistance'), k.s('Other', 'Autre')]), B(k.s('Reason and signs', 'Motif et signes'), 2)] },
    { type: 'form', title: k.s('For the laboratory', 'Réservé au laboratoire'), fields: [D(k.s('Received on', 'Reçu le'), 2), O(k.s('State of the sample', 'État du prélèvement'), [k.s('Good', 'Bon'), k.s('Refused', 'Refusé')], 2), L(k.s('If refused, why', 'Si refusé, pourquoi'), 2)] },
    { type: 'sign', people: [k.s('Requested by', 'Demandé par'), k.s('Received by the laboratory', 'Reçu par le laboratoire')] },
  ],
}));
export const tally = blank('programmes.immunisation.read', (k) => ({
  title: k.s('Vaccination session tally', 'Pointage d’une séance de vaccination'), subtitle: k.s('One stroke for each dose. Add up at the end of the session.', 'Un trait par dose. Additionnez en fin de séance.'),
  blocks: [
    { type: 'form', fields: [...facility(k), D(k.s('Date of the session', 'Date de la séance')), O(k.s('Place', 'Lieu'), [k.s('Facility', 'Établissement'), k.s('Outreach', 'Stratégie avancée'), k.s('Campaign', 'Campagne')], 3)] },
    { type: 'table', byHand: true, title: k.s('Doses given', 'Doses administrées'), columns: [col(k.s('Vaccine and dose', 'Vaccin et dose')), col(k.s('Under 1 year: strokes', 'Moins de 1 an : traits'), 2), col(k.s('Total', 'Total')), col(k.s('1 year and over: strokes', '1 an et plus : traits'), 2), col(k.s('Total', 'Total'))], rows: ['BCG', `${k.s('Polio', 'Polio')} 0`, `${k.s('Polio', 'Polio')} 1`, `${k.s('Polio', 'Polio')} 2`, `${k.s('Polio', 'Polio')} 3`, 'Penta 1', 'Penta 2', 'Penta 3', `${k.s('Measles and rubella', 'Rougeole et rubéole')} 1`, `${k.s('Measles and rubella', 'Rougeole et rubéole')} 2`, k.s('Yellow fever', 'Fièvre jaune'), k.s('Meningitis A', 'Méningite A')].map((x) => [{ text: `${x}\n`, strong: true }, '', '', '', '']) },
    { type: 'table', title: k.s('Vials', 'Flacons'), columns: [col(k.s('Vaccine', 'Vaccin'), 1), col(k.s('Batch number', 'Numéro de lot'), 1), col(k.s('Expiry', 'Péremption')), col(k.s('Received', 'Reçus')), col(k.s('Opened', 'Ouverts')), col(k.s('Returned', 'Rendus')), col(k.s('Lost', 'Perdus'))], rows: [], blank: 6 },
    { type: 'form', fields: [L(k.s('Fridge temperature, start (°C)', 'Température du réfrigérateur, début (°C)')), L(k.s('Fridge temperature, end (°C)', 'Température du réfrigérateur, fin (°C)')), B(k.s('Reactions after vaccination', 'Réactions après vaccination'), 2)] },
    { type: 'sign', people: [k.s('Vaccinator', 'Vaccinateur'), k.s('Supervisor', 'Superviseur')] },
  ],
}));
export const count = blank('logistics.commodities.read', (k) => ({
  title: k.s('Stock count', 'Inventaire du stock'), subtitle: k.s('Count what is on the shelf, one line for each batch.', 'Comptez ce qui est sur l’étagère, une ligne par lot.'), landscape: true,
  blocks: [
    { type: 'form', fields: [...facility(k), D(k.s('Date of the count', 'Date de l’inventaire')), L(k.s('Store or room', 'Magasin ou salle'))] },
    { type: 'table', columns: [col(k.s('Product', 'Produit'), 3), col(k.s('Unit', 'Unité'), 1), col(k.s('Batch', 'Lot'), 1), col(k.s('Expiry', 'Péremption'), 1), col(k.s('On the card', 'Sur la fiche'), 1), col(k.s('Counted', 'Compté'), 1), col(k.s('Difference', 'Écart'), 1), col(k.s('Remark', 'Remarque'), 2)], rows: [], blank: 26 },
    { type: 'sign', people: [k.s('Counted by', 'Compté par'), k.s('Checked by', 'Vérifié par')] },
  ],
}));
export const followUp = blank('surveillance.contacts.read', (k) => ({
  title: k.s('Contact follow-up', 'Suivi d’un contact'), subtitle: k.s('One form for each contact. Visit every day until the last day.', 'Une fiche par contact. Une visite par jour jusqu’au dernier jour.'),
  blocks: [
    { type: 'form', title: k.s('Contact', 'Contact'), fields: [L(k.s('Family name and given names', 'Nom et prénoms'), 4), L(k.s('Age', 'Âge'), 1), O(k.s('Sex', 'Sexe'), ['F', 'M'], 1), L(k.s('Village or quarter', 'Village ou quartier')), L(k.s('Telephone', 'Téléphone')), L(k.s('Outbreak reference', 'Référence de la flambée')), D(k.s('Last contact with the sick person', 'Dernier contact avec le malade')), O(k.s('Kind of contact', 'Type de contact'), [k.s('Same home', 'Même foyer'), k.s('Health care', 'Soins'), k.s('Community', 'Communauté'), k.s('Travel', 'Voyage')])] },
    { type: 'table', byHand: true, title: k.s('Daily visits', 'Visites quotidiennes'), columns: [col(k.s('Day', 'Jour')), col(k.s('Date', 'Date'), 1), col(k.s('Seen (yes, no)', 'Vu (oui, non)'), 1), col(k.s('Temperature (°C)', 'Température (°C)'), 1), col(k.s('Signs', 'Signes'), 3), col(k.s('Initials', 'Initiales'), 1)], rows: Array.from({ length: 21 }, (_, i) => [String(i + 1), '', '', '', '', '']) },
    { type: 'text', tone: 'critical', text: k.s('Fever, vomiting, diarrhoea or bleeding: keep the person apart, call the district at once, and do not wait for the next visit.', 'Fièvre, vomissements, diarrhée ou saignement : isolez la personne, appelez le district immédiatement, n’attendez pas la prochaine visite.') },
    { type: 'sign', people: [k.s('Health worker', 'Agent de santé'), k.s('End of follow-up confirmed by', 'Fin du suivi confirmée par')] },
  ],
}));
