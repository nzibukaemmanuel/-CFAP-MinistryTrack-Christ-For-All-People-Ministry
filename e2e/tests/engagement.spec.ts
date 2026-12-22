import { Page, expect, test } from '@playwright/test';
import { api, sharedScenario, signIn } from '../support/api';

/** Reads the "What is a + b?" question on a public form and types the answer. */
async function solve(page: Page): Promise<void> {
  const label = page.getByText(/Quick check: What is \d+ \+ \d+\?/);
  await expect(label).toBeVisible();
  const [, a, b] = (await label.textContent())!.match(/(\d+) \+ (\d+)/)!;
  await page.getByLabel(/Quick check/).fill(String(Number(a) + Number(b)));
}

test('a visitor sends a prayer request and the prayer team sees it and closes it', async ({ browser }) => {
  const s = await sharedScenario(await api());
  const request = `Please pray for healing ${Date.now()}`;
  const visitor = await (await browser.newContext()).newPage();
  await visitor.goto('/pray');
  await visitor.getByLabel('Your prayer request').fill(request);
  await solve(visitor);
  await visitor.getByRole('button', { name: 'Send request' }).click();
  await expect(visitor.getByText('Please tick the box to continue.')).toBeVisible();
  await visitor.getByLabel(/I agree that the prayer team/).check();
  await visitor.getByRole('button', { name: 'Send request' }).click();
  await expect(visitor.getByText('We have received your request and will pray.')).toBeVisible();

  const pastor = await (await browser.newContext()).newPage();
  await signIn(pastor, s.pastor);
  await pastor.goto('/prayer');
  const row = pastor.getByRole('row', { name: new RegExp(request) });
  await expect(row).toBeVisible();
  await pastor.getByRole('button', { name: /Actions for prayer request from anonymous/ }).first().click();
  await pastor.getByRole('menuitem', { name: 'Mark as being prayed for' }).click();
  await pastor.getByRole('button', { name: 'Save' }).click();
  await pastor.getByRole('tab', { name: 'Being prayed for' }).click();
  await expect(pastor.getByRole('row', { name: new RegExp(request) })).toBeVisible();
});

test('a member asks for an account, cannot sign in until approved, then can', async ({ browser }) => {
  const s = await sharedScenario(await api());
  const email = `reg-${Date.now()}@example.org`, password = 'Welcome12345';
  const visitor = await (await browser.newContext()).newPage();
  await visitor.goto('/register');
  await visitor.getByLabel('First name').fill('Grace');
  await visitor.getByLabel('Last name').fill('Newcomer');
  await visitor.getByLabel('Email', { exact: true }).fill(email);
  await visitor.getByLabel('Choose a password').fill(password);
  await solve(visitor);
  await visitor.getByLabel(/I agree that the church keeps my name/).check();
  await visitor.getByRole('button', { name: 'Request account' }).click();
  await expect(visitor.getByText(/once an administrator approves it/)).toBeVisible();

  // right password, but not approved yet
  await visitor.goto('/login');
  await visitor.getByLabel('Email').fill(email);
  await visitor.getByLabel('Password').fill(password);
  await visitor.getByRole('button', { name: 'Sign in' }).click();
  await expect(visitor.getByText(/waiting for approval/)).toBeVisible();

  const admin = await (await browser.newContext()).newPage();
  await signIn(admin, s.admin);
  await admin.goto('/users');
  const item = admin.getByRole('listitem').filter({ hasText: email });
  await expect(item).toBeVisible();
  await item.getByRole('button', { name: 'Approve' }).click();
  await expect(item).toHaveCount(0);

  await visitor.getByLabel('Password').fill(password);
  await visitor.getByRole('button', { name: 'Sign in' }).click();
  await expect(visitor).toHaveURL(/overview/);
});

test('a visitor says "I\'m coming" to a posted event and the pastor sees who is coming', async ({ browser }) => {
  const s = await sharedScenario(await api());
  const title = `E2E Coming ${Date.now()}`;
  const pastor = await (await browser.newContext()).newPage();
  await signIn(pastor, s.pastor);
  await pastor.goto('/portal-admin');
  await pastor.getByRole('tab', { name: 'Posted events' }).click();
  await pastor.getByRole('button', { name: 'New post' }).click();
  await pastor.getByLabel('Title').fill(title);
  await pastor.getByLabel('Text', { exact: true }).fill('Come and see.');
  await pastor.getByLabel('Date and time').fill('2030-06-01T10:00');
  await pastor.getByRole('button', { name: 'Save post' }).click();
  await expect(pastor.getByText('Photos, videos and audio')).toBeVisible();
  await pastor.getByRole('button', { name: 'Done' }).click();
  await pastor.getByRole('button', { name: `Actions for ${title}` }).click();
  await pastor.getByRole('menuitem', { name: 'Publish' }).click();
  await expect(pastor.getByRole('row', { name: new RegExp(title) }).getByText('Published')).toBeVisible();

  const visitor = await (await browser.newContext()).newPage();
  await visitor.goto('/events');
  const card = visitor.locator('article', { hasText: title });
  await card.getByRole('button', { name: "I'm coming" }).click();
  await card.getByLabel('Your name').fill('Visitor Vera');
  await card.getByLabel('Email or phone number').fill('vera@example.org');
  await solve(card.page());
  await card.getByLabel(/I agree that the church keeps my name/).check();
  await card.getByRole('button', { name: 'Send' }).click();
  await expect(card.getByText(/Thank you, we will look out for you/)).toBeVisible();

  await pastor.getByRole('button', { name: `Actions for ${title}` }).click();
  await pastor.getByRole('menuitem', { name: 'Who is coming' }).click();
  await expect(pastor.getByText('Visitor Vera')).toBeVisible();
  await expect(pastor.getByText('vera@example.org')).toBeVisible();
});

test('the home page shows visit details set by the administrator, and sermons can be browsed', async ({ browser }) => {
  const s = await sharedScenario(await api());
  const admin = await (await browser.newContext()).newPage();
  await signIn(admin, s.admin);
  await admin.goto('/settings');
  await admin.getByLabel('Address').fill('KG 11 Ave, Kigali');
  await admin.getByLabel('Service times').fill('Sunday 9:00');
  await admin.getByRole('button', { name: 'Save settings' }).click();
  await expect(admin.getByText('Settings saved.')).toBeVisible();

  const visitor = await (await browser.newContext()).newPage();
  await visitor.goto('/');
  await expect(visitor.getByRole('heading', { name: 'Visit us' })).toBeVisible();
  await expect(visitor.getByText('KG 11 Ave, Kigali')).toBeVisible();
  await visitor.getByRole('link', { name: 'Sermons', exact: true }).click();
  await expect(visitor.getByRole('heading', { name: 'Sermons' })).toBeVisible();

  // leave the settings as they were: test text must not stay on the real home page
  await admin.getByLabel('Address').fill('');
  await admin.getByLabel('Service times').fill('');
  await admin.getByRole('button', { name: 'Save settings' }).click();
  await expect(admin.getByText('Settings saved.').last()).toBeVisible();
});
