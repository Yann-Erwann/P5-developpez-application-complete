import { defineConfig, devices } from '@playwright/test';

const baseURL = process.env['MDD_E2E_BASE_URL'] ?? 'https://localhost:4200';
const loopback = ['localhost', '127.0.0.1', '[::1]'].includes(new URL(baseURL).hostname);

export default defineConfig({
  testDir: './e2e',
  outputDir: './dist/e2e-results',
  use: {
    baseURL,
    ignoreHTTPSErrors: loopback,
    launchOptions: { executablePath: process.env['MDD_E2E_CHROMIUM'] },
  },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'], viewport: { width: 1440, height: 900 } } },
    { name: 'mobile', use: { ...devices['Pixel 7'], viewport: { width: 390, height: 844 } } },
  ],
});
