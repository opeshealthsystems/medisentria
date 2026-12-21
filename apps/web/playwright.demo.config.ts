import { defineConfig } from '@playwright/test';

// Browser tests for the demo-data build (VITE_DEMO_DATA=true). The normal config builds without the flag, so the demo spec skips itself there.
// Run: npm run e2e:demo   (PW_PORT picks the preview port)
const port = Number(process.env.PW_PORT ?? 4174);

export default defineConfig({
  testDir: 'e2e',
  testMatch: /demo-data\.spec\.ts/,
  use: { baseURL: `http://localhost:${port}`, trace: 'off', launchOptions: process.env.PW_CHROMIUM ? { executablePath: process.env.PW_CHROMIUM, args: ['--no-sandbox'] } : {} },
  webServer: { command: `VITE_DEMO_DATA=true npx vite build --outDir dist-demo && VITE_DEMO_DATA=true npx vite preview --outDir dist-demo --port ${port} --strictPort`, env: { VITE_DEMO_DATA: 'true' }, url: `http://localhost:${port}`, reuseExistingServer: true, timeout: 180000 },
});
