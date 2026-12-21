import { expect, test } from '@playwright/test';
import { api, draftActivity, sharedScenario, signIn } from '../support/api';

test('the dashboard renders its charts under the strict content-security policy', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  await draftActivity(ctx, s, `E2E Chart ${Date.now()}`);
  const page = await (await browser.newContext()).newPage();
  const violations: string[] = [];
  page.on('console', m => { if (/Content Security Policy|Refused to/i.test(m.text())) violations.push(m.text()); });
  await signIn(page, s.leader);
  await expect(page.getByRole('img', { name: /Line chart of monthly attendance/ }).locator('svg')).toBeVisible();
  expect(violations).toEqual([]);
});

test('a leader can download their ministry attendance as CSV', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const page = await (await browser.newContext()).newPage();
  await signIn(page, s.leader);
  await page.goto(`/ministries/${s.ministryId}`);
  const download = page.waitForEvent('download');
  await page.getByRole('group', { name: 'Export attendance' }).getByRole('button', { name: 'CSV' }).click();
  const file = await download;
  expect(file.suggestedFilename()).toMatch(/\.csv$/);
});
