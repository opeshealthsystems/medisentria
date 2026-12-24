// The text files at the root of the public website: robots.txt, sitemap.xml, llms.txt (llmstxt.org format) and llms-full.txt.
import type { Lang } from '../i18n';
import { faqFor } from './structuredData';
import { INDEXED, type SeoRoute } from './routes';
import { ENQUIRY_URL } from '../content/contact';
import { frenchAddresses, pageUrl } from './address';
import { alternates } from './head';
import { DEMO_URL, PUBLISHER, SITE_NAME, SITE_URL } from './site';

/** /demo only forwards to the demonstration, which refuses crawlers itself. Everything else is open, to AI crawlers too. */
export const robotsTxt = (): string => `User-agent: *\nDisallow: /demo\n\nSitemap: ${SITE_URL}/sitemap.xml\n`;

/** The languages that have addresses of their own. */
export const LANGS = (): readonly Lang[] => (frenchAddresses() ? ['en', 'fr'] : ['en']);

export const sitemapXml = (): string => `<?xml version="1.0" encoding="UTF-8"?>
<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml">
${INDEXED.flatMap((r) => LANGS().map((l) => `  <url><loc>${pageUrl(r.path, l)}</loc>${alternates(r.path).map((a) => `<xhtml:link rel="alternate" hreflang="${a.hreflang}" href="${a.href}"/>`).join('')}</url>`)).join('\n')}
</urlset>
`;

const INTRO = `# ${SITE_NAME}

> ${SITE_NAME} is a national health surveillance and health intelligence platform made by ${PUBLISHER.name}. It is already built and can be tried with invented data. Governments, health ministries, public health institutes and organisations can license it, configure it for their country and host it on servers they choose.

Key facts:

- Publisher: [${PUBLISHER.name}](${PUBLISHER.url}), Douala, Cameroon.
- Type: web application for disease surveillance, outbreak response, health programmes, official reporting and One Health warning signals. It has more than 60 working areas, with dashboards at national, regional, district and facility level.
- Status: a pilot on synthetic data. It is built and demonstrable, and ready to be configured and deployed. It is not yet approved for national release and is not in national use. Each country carries out its own acceptance, security, clinical and legal approvals before real patient information is entered.
- Diseases: there is no fixed list. Any human condition with an official code can be followed once the health authority approves its reporting rule. Malaria, HIV, tuberculosis, neglected tropical diseases and noncommunicable diseases have their own programme areas.
- Languages: English and French.
- Deployment: one installation serves one country. It was first specified for Cameroon and is configurable for other countries.
- Licensing: options include a national deployment licence, a source-code licence, and an intellectual property licence or transfer for the parts ${PUBLISHER.name} owns. Terms are set by contract. There is no public price list.
- Enquiries: [contact ${PUBLISHER.name}](${ENQUIRY_URL.en}) ([en français](${ENQUIRY_URL.fr})).
- It is not a hospital record system, a diagnostic tool, a source of treatment advice, or a replacement for DHIS2 or national registers.
`;

const OPTIONAL = new Set(['/request-access', '/certificates']);
const link = (r: SeoRoute): string => `- [${r.name.en}](${pageUrl(r.path)}): ${r.description.en}`;

export const llmsTxt = (): string => `${INTRO}
## Pages

${INDEXED.filter((r) => !OPTIONAL.has(r.path)).map(link).join('\n')}
- [Demonstration](${DEMO_URL}): The application with invented users and invented data. Never enter details of a real person.
${frenchAddresses() ? `\n## Pages en français\n\n${INDEXED.map((r) => `- [${r.name.fr}](${pageUrl(r.path, 'fr')}): ${r.description.fr}`).join('\n')}\n` : ''}
## Full text

- [Full description](${SITE_URL}/llms-full.txt): The English text of the main pages in one file.

## Optional

${INDEXED.filter((r) => OPTIONAL.has(r.path)).map(link).join('\n')}
`;

/** The longer description: the same introduction, then the text of each main page exactly as a visitor reads it. */
export function llmsFullTxt(pageText: (path: string) => string): string {
  const pages = INDEXED.filter((r) => !OPTIONAL.has(r.path)).map((r) => {
    const text = pageText(r.path);
    // A page may show its questions in a form the text extraction skips; the answers must be in the file either way.
    const missing = faqFor(r.path).filter((f) => !text.includes(f.q.en));
    return `## ${r.name.en}\n\nSource: ${pageUrl(r.path)}\n\n${text}${missing.map((f) => `\n\n### ${f.q.en}\n\n${f.a.en}`).join('')}`;
  });
  return `${INTRO}\n${pages.join('\n\n')}\n`;
}
