// Browser tests of the Billing centre and the marketplace: npm run test:e2e. The server's answers are made up (src/pages/billing/billing.fixtures.ts), so no server or database is needed.
// Uses the Chrome that is installed. Without one: npx playwright install chromium, and E2E_BUNDLED=1.
import { defineConfig } from '@playwright/test'

const sizes = { phone: [390, 844], tablet: [768, 1024], laptop: [1366, 768] } as const

export default defineConfig({
  testDir: 'e2e', testMatch: '*.e2e.ts', outputDir: 'node_modules/.tmp/e2e', reporter: 'list', fullyParallel: true, timeout: 45_000,
  use: { baseURL: 'http://127.0.0.1:5199', ...(process.env.E2E_BUNDLED ? {} : { channel: 'chrome' }), launchOptions: { args: ['--no-sandbox'] }, reducedMotion: 'reduce' },
  projects: Object.entries(sizes).map(([name, [width, height]]) => ({ name, use: { viewport: { width, height }, hasTouch: width < 1000 } })),
  webServer: { command: 'npx vite preview --host 127.0.0.1 --port 5199 --strictPort', url: 'http://127.0.0.1:5199', reuseExistingServer: false, timeout: 60_000 },
})
