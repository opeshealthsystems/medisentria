import { defineConfig } from '@playwright/test';

// PW_PORT lets parallel checkouts run their own preview server instead of reusing another one on the default port.
const port = Number(process.env.PW_PORT ?? 4173);

export default defineConfig({
  testDir: 'e2e',
  use: { ...(process.env.PW_VIEWPORT ? { viewport: { width: Number(process.env.PW_VIEWPORT.split('x')[0]), height: Number(process.env.PW_VIEWPORT.split('x')[1]) } } : {}), baseURL: `http://localhost:${port}`, trace: 'off', launchOptions: process.env.PW_CHROMIUM ? { executablePath: process.env.PW_CHROMIUM, args: ['--no-sandbox'] } : {} },
  webServer: { command: `npm run build && npx vite preview --port ${port} --strictPort`, env: { VITE_ALLOW_TOKEN_SIGNIN: 'true' }, url: `http://localhost:${port}`, reuseExistingServer: true, timeout: 120000 },
});
