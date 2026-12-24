import { defineConfig } from '@playwright/test';

// Real-stack run: browser -> built web app -> real Spring application -> real PostgreSQL, signing in through the synthetic OIDC provider.
// Start the stack first (see dev/real-stack.sh). Nothing in this run is stubbed.
// The users' clock: the server counts days in Cameroon, so a run between 23:00 and midnight UTC must not send yesterday's date.
process.env.TZ = 'Africa/Douala';

export default defineConfig({
  testDir: 'e2e-real',
  workers: 1,
  webServer: { command: 'npx vite preview --host 127.0.0.1 --port 4173 --strictPort', url: 'http://127.0.0.1:4173', reuseExistingServer: true, timeout: 60000 },
  use: { baseURL: 'http://127.0.0.1:4173', trace: 'off', timezoneId: 'Africa/Douala', launchOptions: process.env.PW_CHROMIUM ? { executablePath: process.env.PW_CHROMIUM, args: ['--no-sandbox'] } : {} },
});
