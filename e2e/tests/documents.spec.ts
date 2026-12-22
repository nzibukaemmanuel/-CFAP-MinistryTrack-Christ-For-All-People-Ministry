import { expect, test } from '@playwright/test';
import { api, draftActivity, sharedScenario, signIn } from '../support/api';

test('a leader uploads a document to an activity, downloads it and removes it with a reason', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const id = await draftActivity(ctx, s, `E2E Docs ${Date.now()}`);
  const page = await (await browser.newContext({ acceptDownloads: true })).newPage();
  await signIn(page, s.leader);
  await page.goto(`/activities/${id}`);

  await page.getByLabel('Upload a document').setInputFiles({ name: 'budget-notes.txt', mimeType: 'text/plain', buffer: Buffer.from('hello from e2e') });
  await expect(page.getByRole('button', { name: 'budget-notes.txt' })).toBeVisible();

  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'budget-notes.txt' }).click();
  expect((await download).suggestedFilename()).toBe('budget-notes.txt');

  await page.getByLabel('Upload a document').setInputFiles({ name: 'run.exe', mimeType: 'application/octet-stream', buffer: Buffer.from('MZ') });
  await expect(page.getByRole('alert').filter({ hasText: 'Allowed types' })).toBeVisible();

  await page.getByRole('button', { name: 'Remove', exact: true }).click();
  await page.getByLabel('Reason for removing').fill('Uploaded by mistake');
  await page.getByRole('button', { name: 'Remove', exact: true }).click();
  await expect(page.getByRole('button', { name: 'budget-notes.txt' })).toHaveCount(0);
});

