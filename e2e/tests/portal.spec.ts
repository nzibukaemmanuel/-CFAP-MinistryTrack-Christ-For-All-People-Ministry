import { expect, test } from '@playwright/test';
import { api, sharedScenario, signIn } from '../support/api';

// 1x1 transparent PNG
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64');

test('the portal is public, and a pastor can publish a post with a photo that visitors then see', async ({ browser }) => {
  const visitor = await (await browser.newContext()).newPage();
  await visitor.goto('/');
  await expect(visitor.getByRole('link', { name: 'Staff sign in' })).toBeVisible();
  await visitor.goto('/login');
  await expect(visitor.getByLabel('Email')).toBeVisible();

  const s = await sharedScenario(await api());
  const title = `E2E Portal ${Date.now()}`;
  const page = await (await browser.newContext()).newPage();
  await signIn(page, s.pastor);
  await page.goto('/portal-admin');
  await page.getByRole('button', { name: 'New post' }).click();
  await page.getByLabel('Title').fill(title);
  await page.getByLabel('Text', { exact: true }).fill('A short update with a picture.');
  await page.getByRole('button', { name: 'Save post' }).click();
  await expect(page.getByText('Photos, videos and audio')).toBeVisible();
  await page.locator('input[type=file]').setInputFiles({ name: 'pic.png', mimeType: 'image/png', buffer: PNG });
  await expect(page.getByText('pic.png')).toBeVisible();
  await page.getByRole('button', { name: 'Done' }).click();

  // not public while it is a draft
  await visitor.goto('/news');
  await expect(visitor.getByText(title)).toHaveCount(0);

  await page.getByRole('button', { name: `Actions for ${title}` }).click();
  await page.getByRole('menuitem', { name: 'Publish' }).click();

  await visitor.goto('/news');
  await expect(visitor.getByText(title)).toBeVisible();
});
