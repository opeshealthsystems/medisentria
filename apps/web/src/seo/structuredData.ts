// schema.org data. Only what the page itself says: no ratings, reviews, prices or customers.
import { FAQ, type FaqEntry } from '../content/faq';
import type { Lang } from '../i18n';
import type { SeoRoute } from './routes';
import { pageUrl } from './address';
import { PUBLISHER, SHARE_IMAGE, SITE_NAME, SITE_URL } from './site';

const ORG = `${PUBLISHER.url}/#organization`, SITE = `${SITE_URL}/#website`, APP = `${SITE_URL}/#software`;

const SUMMARY: Record<Lang, string> = {
  en: 'National health intelligence and disease surveillance platform. Built and demonstrable with invented data; each country configures it, tests it and gives its own approvals before live use.',
  fr: 'Plateforme nationale de veille sanitaire et de surveillance des maladies. Construite et démontrable avec des données fictives ; chaque pays la configure, la teste et donne ses propres approbations avant tout usage réel.',
};
const FEATURES: Record<Lang, string[]> = {
  en: ['Case reporting and classification', 'Laboratory results', 'Outbreak alerts and response', 'Contact tracing', 'Immunisation and disease programmes', 'One Health warning signals', 'DHIS2 and government reporting', 'National, regional, district and facility dashboards', 'Role-based access with second-person approval', 'Audit trail'],
  fr: ['Déclaration et classification des cas', 'Résultats de laboratoire', 'Alertes et riposte aux épidémies', 'Recherche des contacts', 'Vaccination et programmes de lutte contre les maladies', 'Signaux d’alerte Une seule santé', 'Rapports officiels et DHIS2', 'Tableaux de bord nationaux, régionaux, de district et de formation sanitaire', 'Accès selon le rôle avec approbation par une seconde personne', 'Journal d’audit'],
};

export const faqFor = (path: string): readonly FaqEntry[] => (FAQ as Record<string, FaqEntry[] | undefined>)[path] ?? [];

type Node = Record<string, unknown>;

export function structuredData(route: SeoRoute, lang: Lang): { '@context': string; '@graph': Node[] } {
  const url = pageUrl(route.path, lang);
  const graph: Node[] = [
    { '@type': 'Organization', '@id': ORG, name: PUBLISHER.name, url: PUBLISHER.url },
    { '@type': 'WebSite', '@id': SITE, name: SITE_NAME, url: pageUrl('/'), inLanguage: ['en', 'fr'], publisher: { '@id': ORG } },
    {
      '@type': 'SoftwareApplication', '@id': APP, name: SITE_NAME, url: pageUrl('/'), description: SUMMARY[lang],
      applicationCategory: 'HealthApplication', applicationSubCategory: 'Public health surveillance', operatingSystem: 'Web browser',
      inLanguage: ['en', 'fr'], featureList: FEATURES[lang], image: SHARE_IMAGE.url,
      audience: { '@type': 'Audience', audienceType: lang === 'fr' ? 'États, ministères de la santé et organismes de santé publique' : 'Governments, health ministries and public health organisations' },
      creator: { '@id': ORG }, publisher: { '@id': ORG },
    },
    { '@type': 'WebPage', '@id': `${url}#webpage`, url, name: route.title[lang], description: route.description[lang], inLanguage: lang, isPartOf: { '@id': SITE }, about: { '@id': APP } },
  ];
  if (route.path !== '/') {
    const home = lang === 'fr' ? 'Accueil' : 'Home';
    graph.push({ '@type': 'BreadcrumbList', '@id': `${url}#breadcrumb`, itemListElement: [
      { '@type': 'ListItem', position: 1, name: home, item: pageUrl('/', lang) },
      { '@type': 'ListItem', position: 2, name: route.name[lang], item: url },
    ] });
  }
  const faq = faqFor(route.path);
  if (faq.length) graph.push({ '@type': 'FAQPage', '@id': `${url}#faq`, inLanguage: lang, mainEntity: faq.map((f) => ({ '@type': 'Question', name: f.q[lang], acceptedAnswer: { '@type': 'Answer', text: f.a[lang] } })) });
  return { '@context': 'https://schema.org', '@graph': graph };
}
