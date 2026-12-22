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

  // the archive finds it by words, and a search that matches nothing says so
  await visitor.getByRole('link', { name: 'Search', exact: true }).click();
  await visitor.getByLabel('Search', { exact: true }).fill(title);
  await expect(visitor.getByText(title)).toBeVisible();
  await visitor.getByLabel('Search', { exact: true }).fill(`nothing-${Date.now()}-xyz`);
  await expect(visitor.getByText('Nothing matches your search.')).toBeVisible();
});

test('a member is notified live when a pastor publishes an event, and the event shows a file for visitors', async ({ browser }) => {
  const s = await sharedScenario(await api());
  const title = `E2E Event ${Date.now()}`;
  const member = await (await browser.newContext()).newPage();
  await signIn(member, s.member);
  await member.goto('/overview');
  await expect(member.getByRole('link', { name: /^Notifications/ })).toBeVisible();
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

test('a department leader proposes a story, the pastor sends it back, then publishes it', async ({ browser }) => {
  const s = await sharedScenario(await api());
  const title = `E2E Proposal ${Date.now()}`;
  const leader = await (await browser.newContext()).newPage();
  await signIn(leader, s.leader);
  await leader.goto('/portal-admin');
  await expect(leader.getByRole('tab', { name: 'Activity events' })).toHaveCount(0);
  await leader.getByRole('tab', { name: 'Highlights and stories' }).click();
  await leader.getByRole('button', { name: 'New proposal' }).click();
  await leader.getByLabel('Type').click();
  await expect(leader.getByRole('option', { name: 'Event' })).toBeVisible();
  await expect(leader.getByRole('option', { name: 'Live broadcast' })).toHaveCount(0);
  await leader.getByRole('option', { name: 'Highlight or testimony' }).click();
  await leader.getByLabel('Department').click();
  await leader.getByRole('option', { name: s.ministryName }).click();
  await leader.getByLabel('Title').fill(title);
  await leader.getByLabel('Text', { exact: true }).fill('God healed a family during our outreach.');
  await leader.getByRole('button', { name: 'Save post' }).click();
  await expect(leader.getByText('Photos, videos and audio')).toBeVisible();
  await leader.getByRole('button', { name: 'Done' }).click();
  await leader.getByRole('button', { name: `Actions for ${title}` }).click();
  await leader.getByRole('menuitem', { name: 'Send for review' }).click();
  await expect(leader.getByRole('row', { name: new RegExp(title) }).getByText('Awaiting review')).toBeVisible();

  const pastor = await (await browser.newContext()).newPage();
  await signIn(pastor, s.pastor);
  await pastor.goto('/portal-admin');
  await pastor.getByRole('tab', { name: 'Awaiting review' }).click();
  await pastor.getByRole('button', { name: `Actions for ${title}` }).click();
  await pastor.getByRole('menuitem', { name: 'Send back with a reason' }).click();
  await pastor.getByLabel('What should be changed?').fill('Please add the date of the outreach');
  await pastor.getByRole('button', { name: 'Send back' }).click();
  // wait until the send-back has been saved before the leader looks (otherwise the reload can race it)
  await expect(pastor.getByRole('button', { name: `Actions for ${title}` })).toHaveCount(0);

  await leader.reload();
  await leader.getByRole('tab', { name: 'Highlights and stories' }).click();
  await expect(leader.getByText('Returned: Please add the date of the outreach')).toBeVisible();
  await leader.getByRole('button', { name: `Actions for ${title}` }).click();
  await leader.getByRole('menuitem', { name: 'Send for review' }).click();
  await expect(leader.getByRole('row', { name: new RegExp(title) }).getByText('Awaiting review')).toBeVisible();

  await pastor.reload();
  await pastor.getByRole('tab', { name: 'Awaiting review' }).click();
  await pastor.getByRole('button', { name: `Actions for ${title}` }).click();
  await pastor.getByRole('menuitem', { name: 'Publish' }).click();
  await expect(pastor.getByText(title)).toHaveCount(0); // no longer awaiting review

  const visitor = await (await browser.newContext()).newPage();
  await visitor.goto('/stories');
  await expect(visitor.getByText(title)).toBeVisible();
});
