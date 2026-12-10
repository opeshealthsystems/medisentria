import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: 'e2e',
  use: { ...(process.env.PW_VIEWPORT ? { viewport: { width: Number(process.env.PW_VIEWPORT.split('x')[0]), height: Number(process.env.PW_VIEWPORT.split('x')[1]) } } : {}), baseURL: 'http://localhost:4290', trace: 'off', launchOptions: process.env.PW_CHROMIUM ? { executablePath: process.env.PW_CHROMIUM, args: ['--no-sandbox'] } : {} },
  webServer: { command: 'npm run build && npx vite preview --port 4290', url: 'http://localhost:4290', reuseExistingServer: true, timeout: 120000 },
});
