import { expect, test } from '@playwright/test';
import { api, sharedScenario, signIn } from '../support/api';

test('the System Administrator has no finance, outreach or budget access in the UI or the API', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const page = await (await browser.newContext()).newPage();
  await signIn(page, s.admin);
  const nav = page.getByRole('navigation').first();
  await expect(nav.getByRole('link', { name: 'Users' })).toBeVisible();
  await expect(nav.getByRole('link', { name: 'Audit log' })).toBeVisible();
  for (const hidden of ['Budgets', 'Outreach']) await expect(nav.getByRole('link', { name: hidden })).toHaveCount(0);

  // the dashboard has system figures but no finance
  await expect(page.getByText('Active users')).toBeVisible();
  await expect(page.getByText('Approved budget')).toHaveCount(0);

  // and the API refuses finance, outreach and exports even with a valid token
  const h = { Authorization: `Bearer ${s.admin.token}` };
  expect((await ctx.get(`/api/v1/ministries/${s.ministryId}/finance`, { headers: h })).status()).toBe(403);
  expect((await ctx.get(`/api/v1/ministries/${s.ministryId}/outreach`, { headers: h })).status()).toBe(403);
  expect((await ctx.get('/api/v1/exports/activities', { headers: h })).status()).toBe(403);
});

test('a pastor sees the church-wide navigation and dashboard', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const page = await (await browser.newContext()).newPage();
  await signIn(page, s.pastor);
  const nav = page.getByRole('navigation').first();
  for (const link of ['Ministries', 'Activities', 'Budgets', 'Outreach']) await expect(nav.getByRole('link', { name: link })).toBeVisible();
  await expect(nav.getByRole('link', { name: 'Users' })).toHaveCount(0);
  await expect(page.getByText('Active ministries')).toBeVisible();
});
