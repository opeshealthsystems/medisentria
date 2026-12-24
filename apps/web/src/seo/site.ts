/** Fixed facts about the public website, used by the page metadata, the structured data, the sitemap and the llms files. */
export const SITE_URL = 'https://www.medisentria.com';
export const SITE_NAME = 'MEDISENTRIA';
export const PUBLISHER = { name: 'Opes Health Systems', url: 'https://opeshealthsystems.com' } as const;
export const DEMO_URL = 'https://demo.medisentria.com';
/** The demonstration address set in the public website's config.js: what "Try the demo" links to. */
export const DEMO_ENTRY = `${SITE_URL}/demo`;
export const SHARE_IMAGE = { url: `${SITE_URL}/og-image.png`, width: 1200, height: 630 } as const;
