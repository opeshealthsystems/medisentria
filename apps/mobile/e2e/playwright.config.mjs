import { defineConfig } from './tools.mjs';

// One worker: every test starts its own mock server on the same port, so nothing one test does can reach another.
export default defineConfig({
  testDir: '.',
  outputDir: process.env.E2E_OUTPUT ?? 'test-results',
  workers: 1,
  fullyParallel: false,
  retries: 0,
  forbidOnly: !!process.env.CI,
  timeout: 45000,
  expect: { timeout: 8000 },
  reporter: 'list',
  use: {
    baseURL: `http://127.0.0.1:${process.env.E2E_PORT ?? 4661}`,
    viewport: { width: 390, height: 844 }, locale: 'en-GB', timezoneId: 'Africa/Douala',
    actionTimeout: 8000, trace: 'off', screenshot: 'only-on-failure',
    launchOptions: process.env.PW_CHROMIUM ? { executablePath: process.env.PW_CHROMIUM } : {},
  },
});
