// Content of the public "Licensing" page. These are options for discussion, never terms: the signed contract decides.
import type { Bi } from './bi';

const b = (en: string, fr: string): Bi => ({ en, fr });

export interface LicenceOption { id: string; name: Bi; suits: Bi; included: Bi; owner: Bi; code: Bi; short: Bi }

export const LICENSING = {
  title: b('Licences for a national health surveillance platform', 'Licences pour une plateforme nationale de surveillance sanitaire'),
  lead: b(
    'Choose how much you want to hold: the right to run the platform, access to its source code, or rights in the intellectual property itself. Every option starts from the same built platform.',
    'Choisissez ce que vous souhaitez détenir : le droit d’utiliser la plateforme, l’accès à son code source, ou des droits sur la propriété intellectuelle elle-même. Chaque option part de la même plateforme déjà construite.',
  ),
  figure: b('Fig. 1  Two strands, the platform and your rules, joined at each point. Illustration only.', 'Fig. 1  Deux brins, la plateforme et vos règles, reliés en chaque point. Illustration uniquement.'),
  noteTitle: b('These are starting points, not contract terms', 'Des points de départ, pas des clauses de contrat'),
  note: b('The options on this page are available for discussion with Opes Health Systems. Rights, duration, fees and conditions are agreed in writing and take effect only through a signed contract.', 'Les options de cette page sont ouvertes à la discussion avec Opes Health Systems. Les droits, la durée, les frais et les conditions sont convenus par écrit et ne prennent effet qu’à la signature d’un contrat.'),
  tableTitle: b('Which licence types are available?', 'Quels types de licence sont proposés ?'),
  tableCaption: b('Licence options at a glance', 'Les options de licence en un coup d’œil'),
  colOption: b('Option', 'Option'),
  colSuits: b('Suits', 'Convient à'),
  colCode: b('Source code', 'Code source'),
  colOwner: b('Who owns the software', 'Propriétaire du logiciel'),
  detailTitle: b('What does each licence include?', 'Que comprend chaque licence ?'),
  dSuits: b('Who it suits', 'À qui elle convient'),
  dIncluded: b('What it can include', 'Ce qu’elle peut comprendre'),
  dOwner: b('Who owns what', 'Qui possède quoi'),
  ipTitle: b('What can be transferred, and what cannot?', 'Qu’est-ce qui peut être cédé, et qu’est-ce qui ne le peut pas ?'),
  ipLead: b('Some parts can be licensed or transferred, and others keep their own licences.', 'Certaines parties peuvent être concédées sous licence ou cédées, d’autres conservent leurs propres licences.'),
  dataTitle: b('Who owns the data under every licence?', 'À qui appartiennent les données, quelle que soit la licence ?'),
  data: b('Your health data is never part of a software licence. It stays under the control of the organisation your country names as legally responsible for it. The health rules, lists and schedules you enter are also yours.', 'Vos données de santé ne font jamais partie d’une licence logicielle. Elles restent sous le contrôle de l’organisme que votre pays désigne comme légalement responsable de ces données. Les règles, listes et calendriers sanitaires que vous saisissez sont également les vôtres.'),
};

const opes = b('This licence gives the right to use the platform and does not transfer ownership. Your data, rules and lists remain yours.', 'Cette licence donne le droit d’utiliser la plateforme et ne transfère pas la propriété. Vos données, règles et listes restent les vôtres.');

export const LICENCES: LicenceOption[] = [
  { id: 'national', name: b('National deployment licence', 'Licence de déploiement national'),
    suits: b('A ministry of health or national public health institute launching one platform for the whole country.', 'Un ministère de la santé ou un institut national de santé publique qui lance une plateforme pour tout le pays.'),
    short: b('One country', 'Un pays'),
    included: b('The right to run the platform for one country, its configuration to your areas and rules, and installation on hosting you choose. Training and support can be added.', 'Le droit d’utiliser la plateforme pour un pays, sa configuration selon vos zones et vos règles, et l’installation sur l’hébergement de votre choix. La formation et l’assistance peuvent être ajoutées.'),
    owner: opes, code: b('Not included by default', 'Non inclus par défaut') },
  { id: 'organisation', name: b('Organisation or programme licence', 'Licence d’organisation ou de programme'),
    suits: b('A disease programme, hospital network, agency or non-governmental organisation with a defined scope.', 'Un programme de lutte contre une maladie, un réseau hospitalier, une agence ou une organisation non gouvernementale au périmètre défini.'),
    short: b('One organisation', 'Une organisation'),
    included: b('The right to run agreed parts of the platform for one organisation or programme. Reporting to the national authority stays under that authority’s rules.', 'Le droit d’utiliser des parties convenues de la plateforme pour une organisation ou un programme. Les rapports à l’autorité nationale restent soumis aux règles de celle-ci.'),
    owner: opes, code: b('Not included by default', 'Non inclus par défaut') },
  { id: 'regional', name: b('Regional or multi-country licence', 'Licence régionale ou multipays'),
    suits: b('A regional body or a group of countries that want the same platform.', 'Un organisme régional ou un groupe de pays souhaitant la même plateforme.'),
    short: b('Several countries', 'Plusieurs pays'),
    included: b('The right to run the platform in each country named in the contract. One installation serves one country, so each keeps its own system, rules and data.', 'Le droit d’utiliser la plateforme dans chaque pays désigné au contrat. Une installation sert un seul pays : chacun garde donc son système, ses règles et ses données.'),
    owner: b('This licence gives the right to use the platform and does not transfer ownership. Each country keeps its own data, rules and lists.', 'Cette licence donne le droit d’utiliser la plateforme et ne transfère pas la propriété. Chaque pays garde ses propres données, règles et listes.'), code: b('Not included by default', 'Non inclus par défaut') },
  { id: 'source', name: b('Source-code licence', 'Licence de code source'),
    suits: b('A country with its own engineering team that wants to inspect, build and adapt the software.', 'Un pays doté de sa propre équipe technique, qui veut examiner, compiler et adapter le logiciel.'),
    short: b('Countries with engineers', 'Pays avec des ingénieurs'),
    included: b('An agreed copy of the source code, with the right to inspect it and to make the changes the contract allows. Technical handover can be added.', 'Une copie convenue du code source, avec le droit de l’examiner et d’y apporter les modifications prévues au contrat. Un transfert technique peut être ajouté.'),
    owner: b('This licence gives agreed rights to use the source code and does not transfer ownership. The contract says who owns the changes you make.', 'Cette licence donne des droits convenus sur l’usage du code source et ne transfère pas la propriété. Le contrat précise à qui appartiennent vos modifications.'), code: b('Included', 'Inclus') },
  { id: 'ip', name: b('IP licence or IP transfer', 'Licence ou cession de propriété intellectuelle'),
    suits: b('A State or institution that needs long-term independence, or wants to develop the platform as its own national product.', 'Un État ou une institution qui recherche une indépendance durable, ou qui veut développer la plateforme comme son propre produit national.'),
    short: b('Long-term independence', 'Indépendance durable'),
    included: b('An intellectual property licence or transfer can be discussed for the parts that belong to Opes Health Systems. The parts concerned are identified and confirmed by legal review before any contract.', 'Une licence ou une cession de propriété intellectuelle peut être discutée pour les parties qui appartiennent à Opes Health Systems. Les parties concernées sont identifiées et confirmées par un examen juridique avant tout contrat.'),
    owner: b('A licence gives agreed rights without transferring ownership. A transfer passes ownership of the parts confirmed by legal review. Third-party parts cannot be transferred.', 'Une licence donne des droits convenus sans transférer la propriété. Une cession transmet la propriété des parties confirmées par l’examen juridique. Les composants de tiers ne peuvent pas être cédés.'), code: b('Included, as agreed', 'Inclus, selon accord') },
  { id: 'support', name: b('Support and maintenance', 'Assistance et maintenance'),
    suits: b('Any licence holder that wants help after installation.', 'Tout titulaire d’une licence qui souhaite un accompagnement après l’installation.'),
    short: b('Added to any licence', 'S’ajoute à toute licence'),
    included: b('Agreed help with updates, corrections, questions and training. Response times and hours of service are set in the contract.', 'Une aide convenue pour les mises à jour, les corrections, les questions et la formation. Les délais de réponse et les horaires de service sont fixés au contrat.'),
    owner: b('Support changes nothing about ownership.', 'L’assistance ne change rien à la propriété.'), code: b('Does not apply', 'Sans objet') },
];

export const IP_PARTS: { name: Bi; body: Bi }[] = [
  { name: b('Can be discussed', 'Ouvert à la discussion'), body: b('The parts of the software, designs and documents that belong to Opes Health Systems. The exact list will be established during legal review, before any contract.', 'Les parties du logiciel, des conceptions et des documents qui appartiennent à Opes Health Systems. La liste exacte sera établie lors de l’examen juridique, avant tout contrat.') },
  { name: b('Keeps its own licence', 'Conserve sa propre licence'), body: b('Open-source parts such as PostgreSQL, Spring Boot, React, nginx and the fonts. You may use them under their own terms, but we cannot transfer them.', 'Les composants libres comme PostgreSQL, Spring Boot, React, nginx et les polices de caractères. Vous pouvez les utiliser selon leurs propres conditions, mais nous ne pouvons pas les céder.') },
  { name: b('Obtained by the country', 'À obtenir par le pays'), body: b('Medical code lists and other content owned by outside publishers. They are not supplied with the platform, and some need a licence from their publisher.', 'Les listes de codes médicaux et autres contenus appartenant à des éditeurs externes. Elles ne sont pas fournies avec la plateforme, et certaines exigent une licence de leur éditeur.') },
];
