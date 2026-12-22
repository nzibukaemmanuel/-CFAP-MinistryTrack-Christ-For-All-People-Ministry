import { expect, test } from '@playwright/test';
import { api, sharedScenario, signIn } from '../support/api';

test('the System Administrator has full access (church decision): finance, outreach, budgets and exports', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const page = await (await browser.newContext()).newPage();
  await signIn(page, s.admin);
  const nav = page.getByRole('navigation').first();
  for (const link of ['Users', 'Audit log', 'Budgets', 'Outreach', 'Departments']) await expect(nav.getByRole('link', { name: link })).toBeVisible();
  await expect(page.getByText('Active users', { exact: true })).toBeVisible();

  const h = { Authorization: `Bearer ${s.admin.token}` };
  expect((await ctx.get(`/api/v1/ministries/${s.ministryId}/finance`, { headers: h })).status()).toBe(200);
  expect((await ctx.get(`/api/v1/ministries/${s.ministryId}/outreach`, { headers: h })).status()).toBe(200);
  expect((await ctx.get('/api/v1/exports/activities', { headers: h })).status()).toBe(200);
});

test('a pastor sees the church-wide navigation and dashboard', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const page = await (await browser.newContext()).newPage();
  await signIn(page, s.pastor);
  const nav = page.getByRole('navigation').first();
  for (const link of ['Departments', 'Activities', 'Budgets', 'Outreach']) await expect(nav.getByRole('link', { name: link })).toBeVisible();
  await expect(nav.getByRole('link', { name: 'Users' })).toHaveCount(0);
  await expect(page.getByText('Active departments', { exact: true })).toBeVisible();
});
