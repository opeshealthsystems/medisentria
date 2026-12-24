import type { Page } from '@playwright/test';

/** Data-entry forms wait folded below the lists: opens every one on the page, so a test can fill them. That a form starts folded and opens from its button is proven in operations.spec.ts. */
export async function openForms(page: Page): Promise<void> {
  await page.locator('.entry-toggle').first().waitFor();
  await page.locator('.entry-toggle[aria-expanded="false"]').evaluateAll((all) => all.forEach((b) => (b as HTMLElement).click()));
}
