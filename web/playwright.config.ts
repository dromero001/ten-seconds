import { defineConfig } from '@playwright/test';

/** Against the whole demonstration: two banks, their fraud checks, the clearing system, PostgreSQL and Kafka. */
export default defineConfig({
  testDir: 'e2e',
  workers: 1, // they share the invented customers and their money
  timeout: 60_000,
  expect: { timeout: 10_000 },
  reporter: process.env['CI'] ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: { baseURL: 'http://localhost:8101', locale: 'es-ES', trace: 'retain-on-failure' },
  webServer: {
    command: process.platform === 'win32' ? '..\\gradlew.bat -p .. :demo:run' : '../gradlew -p .. :demo:run',
    url: 'http://localhost:8102/api/bank',
    timeout: 240_000,
    reuseExistingServer: !process.env['CI'],
  },
});
