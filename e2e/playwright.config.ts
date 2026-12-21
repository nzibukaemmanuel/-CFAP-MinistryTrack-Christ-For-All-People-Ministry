import { defineConfig, devices } from '@playwright/test';

/**
 * Runs against an already-running stack (docker compose up -d). Required environment:
 *   E2E_ADMIN_EMAIL / E2E_ADMIN_PASSWORD   an existing System Administrator, used only to create throw-away test users through the API
 * Optional: E2E_BASE_URL (default http://localhost:18081).
 * Nothing secret is stored in the repository.
 */
export default defineConfig({
  testDir: './tests',
  globalSetup: './support/global-setup.ts',
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  workers: 1,
  retries: process.env.CI ? 1 : 0,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:18081',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    acceptDownloads: true,
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
