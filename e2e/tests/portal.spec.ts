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
  await expect(page.getByRole('row', { name: new RegExp(title) }).getByText('Published')).toBeVisible();

  await visitor.goto('/news');
  await expect(visitor.getByText(title)).toBeVisible();
});

test('a member is notified live when a pastor publishes an event, and the event shows a file for visitors', async ({ browser }) => {
  const s = await sharedScenario(await api());
  const title = `E2E Event ${Date.now()}`;
  const member = await (await browser.newContext()).newPage();
  await signIn(member, s.member);
  await member.goto('/overview');
  await expect(member.getByRole('link', { name: 'Notifications' })).toBeVisible();
  await member.waitForTimeout(1500); // let the live stream connect

  const page = await (await browser.newContext()).newPage();
  await signIn(page, s.pastor);
  await page.goto('/portal-admin');
  await page.getByRole('tab', { name: 'Posted events' }).click();
  await page.getByRole('button', { name: 'New post' }).click();
  await page.getByLabel('Title').fill(title);
  await page.getByLabel('Text', { exact: true }).fill('Join us for a day of teaching.');
  await page.getByLabel('Date and time').fill('2030-05-04T10:00');
  await page.getByLabel('Place').fill('Main hall');
  await page.getByRole('button', { name: 'Save post' }).click();
  await expect(page.getByText('Photos, videos and audio')).toBeVisible();
  await page.locator('input[type=file]').setInputFiles({ name: 'programme.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4 e2e') });
  await expect(page.getByText('programme.pdf')).toBeVisible();
  await page.getByRole('button', { name: 'Done' }).click();
  await page.getByRole('button', { name: `Actions for ${title}` }).click();
  await page.getByRole('menuitem', { name: 'Publish' }).click();

  // no reload: the member's screen shows the live message and the bell count
  await expect(member.getByText(`New event: ${title}`).first()).toBeVisible({ timeout: 15000 });

  const visitor = await (await browser.newContext()).newPage();
  await visitor.goto('/events');
  await expect(visitor.getByText(title)).toBeVisible();
  await expect(visitor.locator('article', { hasText: title }).getByRole('link', { name: /programme\.pdf/ })).toBeVisible();
});
