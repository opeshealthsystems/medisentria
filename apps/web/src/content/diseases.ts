// Diseases and outbreaks on "What we monitor". Nothing is listed that the repository does not name:
//  programmes      src/main/java/.../programmes, pages/ncdConditions.ts
//  named           citizen/words.ts (disease names and advice)
//  certificates    certificates/designs.ts      vaccines  citizen/words.ts
//  one health      surveillance/OneHealthService.java and the white paper, section 5
import type { Bi } from './bi';

const b = (en: string, fr: string): Bi => ({ en, fr });

export const DISEASES_TEXT = {
  title: b('Which diseases can be monitored?', 'Quelles maladies peuvent être surveillées ?'),
  lead: b('Any human condition with an official code can be monitored, once your health authority has approved its reporting rule. The software contains no fixed list. The groups below show what already has its own place in the platform.', 'Toute affection humaine dotée d’un code officiel peut être surveillée, dès que votre autorité sanitaire a approuvé sa règle de déclaration. Le logiciel ne contient aucune liste figée. Les groupes ci-dessous montrent ce qui a déjà sa place dans la plateforme.'),
  outTitle: b('How are outbreaks detected and handled?', 'Comment les épidémies sont-elles détectées et gérées ?'),
  outLead: b('The platform points to a possible outbreak. People decide whether it is one.', 'La plateforme signale une épidémie possible. Ce sont des personnes qui décident s’il s’agit bien d’une épidémie.'),
  demo: b('The demonstration uses a few examples, such as malaria and cholera, with invented rules and invented data.', 'La démonstration utilise quelques exemples, comme le paludisme et le choléra, avec des règles et des données fictives.'),
};

export const DISEASE_GROUPS: { id: string; name: Bi; note: Bi; items: Bi[] }[] = [
  { id: 'programmes', name: b('Diseases with their own programme', 'Maladies dotées de leur propre programme'),
    note: b('Built: cases, follow-up and reports have dedicated pages. Each country adds its approved definitions.', 'Construit : les cas, le suivi et les rapports ont des pages dédiées. Chaque pays ajoute ses définitions approuvées.'),
    items: [b('Malaria', 'Paludisme'), b('HIV', 'VIH'), b('Tuberculosis', 'Tuberculose'), b('Neglected tropical diseases, one approved package for each condition', 'Maladies tropicales négligées, un dossier approuvé par affection')] },
  { id: 'ncd', name: b('Noncommunicable diseases', 'Maladies non transmissibles'),
    note: b('Built: conditions the platform already names. Each country approves the ones it follows.', 'Construit : affections que la plateforme nomme déjà. Chaque pays approuve celles qu’il suit.'),
    items: [b('Hypertension', 'Hypertension artérielle'), b('Type 1 and type 2 diabetes', 'Diabète de type 1 et de type 2'), b('Asthma', 'Asthme'), b('Chronic obstructive pulmonary disease', 'Bronchopneumopathie chronique obstructive'), b('Heart failure', 'Insuffisance cardiaque'), b('Chronic kidney disease', 'Maladie rénale chronique')] },
  { id: 'epidemic', name: b('Epidemic-prone diseases', 'Maladies à potentiel épidémique'),
    note: b('Set up for each country: the platform already names these. Each is monitored once your authority approves its rule.', 'À configurer pour chaque pays : la plateforme nomme déjà ces maladies. Chacune est surveillée dès que votre autorité approuve sa règle.'),
    items: [b('Cholera', 'Choléra'), b('Measles', 'Rougeole'), b('Meningitis', 'Méningite'), b('Yellow fever', 'Fièvre jaune'), b('Viral haemorrhagic fever, including Ebola', 'Fièvres hémorragiques virales, dont la maladie à virus Ebola'), b('Mpox', 'Mpox'), b('Polio', 'Poliomyélite'), b('COVID-19', 'COVID-19')] },
  { id: 'vaccines', name: b('Vaccines the platform names', 'Vaccins nommés par la plateforme'),
    note: b('Set up for each country: doses are recorded against your approved national schedule.', 'À configurer pour chaque pays : les doses sont enregistrées selon votre calendrier national approuvé.'),
    items: [b('Tuberculosis (BCG)', 'Tuberculose (BCG)'), b('Polio', 'Poliomyélite'), b('Five-in-one vaccine', 'Vaccin pentavalent'), b('Pneumococcal disease', 'Pneumocoque'), b('Rotavirus', 'Rotavirus'), b('Measles and rubella', 'Rougeole et rubéole'), b('Yellow fever', 'Fièvre jaune'), b('Meningitis', 'Méningite'), b('HPV', 'Papillomavirus humain (HPV)'), b('Hepatitis B', 'Hépatite B'), b('Tetanus and diphtheria', 'Tétanos et diphtérie'), b('Cholera', 'Choléra')] },
  { id: 'health', name: b('Health events beyond single diseases', 'Événements de santé au-delà d’une maladie'),
    note: b('Built: each has its own pages, reviews and reports.', 'Construit : chacun a ses pages, ses vérifications et ses rapports.'),
    items: [b('Maternal and newborn health', 'Santé de la mère et du nouveau-né'), b('Child growth and nutrition', 'Croissance et nutrition de l’enfant'), b('Antimicrobial resistance', 'Résistance aux antimicrobiens'), b('Illness after vaccination', 'Manifestations postvaccinales indésirables (MAPI)'), b('Medicine reactions and product quality', 'Réactions aux médicaments et qualité des produits'), b('Causes of death', 'Causes de décès')] },
  { id: 'onehealth', name: b('Animal, plant and environmental signals', 'Signaux animaux, végétaux et environnementaux'),
    note: b('Built as early warning only. The responsible service keeps its own system.', 'Construit comme alerte précoce uniquement. Le service compétent garde son propre système.'),
    items: [b('Unusual animal deaths', 'Mortalité animale inhabituelle'), b('Crop disease', 'Maladies des cultures'), b('Unsafe water', 'Eau insalubre')] },
];

export const OUTBREAK_STEPS: { name: Bi; body: Bi }[] = [
  { name: b('Signal', 'Signal'), body: b('Probable and confirmed cases are compared with a threshold your authority approved. Thin reporting gives “inconclusive”, never “no outbreak”.', 'Les cas probables et confirmés sont comparés à un seuil approuvé par votre autorité. Des rapports trop rares donnent « non concluant », jamais « pas d’épidémie ».') },
  { name: b('Warning across species', 'Alerte entre espèces'), body: b('An alert is raised when checked human and animal signals meet in the same district within a set number of days.', 'Une alerte est émise lorsque des signaux humains et animaux vérifiés se rejoignent dans un même district en un nombre de jours défini.') },
  { name: b('Response', 'Riposte'), body: b('A team opens an incident, links cases and samples, assigns tasks and traces contacts.', 'Une équipe ouvre un incident, relie cas et échantillons, attribue des tâches et recherche les contacts.') },
  { name: b('Confirmation and review', 'Confirmation et bilan'), body: b('Only a government reviewer who is not in command can confirm an outbreak. The incident closes with a review.', 'Seul un réviseur gouvernemental qui ne dirige pas la riposte peut confirmer une épidémie. L’incident se clôt par un bilan.') },
];
