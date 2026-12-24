import type { Locator, Page } from '@playwright/test';

/** Opens a folded form by its title. Data-entry forms stay folded below the lists, so a test opens one the way a person does. Does nothing when it is already open. */
export async function unfold(where: Page | Locator, title: string): Promise<void> {
  const toggle = where.getByRole('button', { name: title, exact: true, expanded: false });
  await where.getByRole('button', { name: title, exact: true }).first().waitFor();
  if (await toggle.count()) await toggle.click();
}
