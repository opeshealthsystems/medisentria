// The browser and accessibility tools installed for the website (apps/web), so there is one version of each in the project. Needs `npm ci` in apps/web.
export { test as base, expect, defineConfig } from '../../web/node_modules/@playwright/test/index.mjs';
import axe from '../../web/node_modules/@axe-core/playwright/dist/index.js';
export const AxeBuilder = axe.default ?? axe;
