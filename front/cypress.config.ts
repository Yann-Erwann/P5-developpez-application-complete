import { defineConfig } from 'cypress';

const caCertificate = process.env['MDD_E2E_CA_CERT'];

export default defineConfig({
  screenshotsFolder: 'dist/cypress/screenshots',
  trustedCertificates: caCertificate ? [{ filePath: caCertificate }] : [],
  e2e: {
    baseUrl: process.env['MDD_E2E_BASE_URL'] ?? 'https://localhost:4200',
    supportFile: false,
    setupNodeEvents(on) {
      on('before:browser:launch', (browser, launch) => {
        // Leave room around the desktop viewport so headless captures are not cropped.
        if (browser.isHeadless && browser.family === 'chromium') {
          if (browser.name === 'electron') {
            launch.preferences['width'] = 1600;
            launch.preferences['height'] = 1100;
          } else {
            launch.args.push('--window-size=1600,1100', '--force-device-scale-factor=1');
          }
        }
        return launch;
      });
    },
  },
});
