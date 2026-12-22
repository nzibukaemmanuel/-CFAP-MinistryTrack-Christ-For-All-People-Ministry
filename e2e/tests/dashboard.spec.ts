import { expect, test } from '@playwright/test';
import { api, draftActivity, sharedScenario, signIn } from '../support/api';

test('the dashboard puts what needs you first, and shows each role only its own figures', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const title = `E2E Dash ${Date.now()}`;
  const id = await draftActivity(ctx, s, title);
  const submitted = await ctx.post(`/api/v1/activities/${id}/transitions`, { headers: { Authorization: `Bearer ${s.leader.token}` }, data: { action: 'SUBMIT' } });
  expect(submitted.ok()).toBeTruthy();

  // the pastor sees the approval waiting, and the link goes to the filtered list
  const pastor = await (await browser.newContext()).newPage();
  await signIn(pastor, s.pastor);
  await expect(pastor.getByRole('heading', { name: /Good (morning|afternoon|evening)/ })).toBeVisible();
  const attention = pastor.locator('[aria-labelledby=attn-h]');
  await expect(attention.getByText('Activities waiting for your approval')).toBeVisible();
  await attention.getByRole('link', { name: /Activities waiting for your approval/ }).click();
  await expect(pastor).toHaveURL(/\/activities\?status=SUBMITTED/);
  await expect(pastor.getByText(title)).toBeVisible();
  await pastor.goto('/overview');
  await expect(pastor.getByText('Members portal', { exact: true })).toBeVisible();
  await expect(pastor.getByText('Account security')).toHaveCount(0); // not theirs to see

  // the administrator sees account security, with counts only
  const admin = await (await browser.newContext()).newPage();
  await signIn(admin, s.admin);
  await expect(admin.getByText('Account security')).toBeVisible();
  await expect(admin.getByText('Accounts with two-step sign-in')).toBeVisible();
  await expect(admin.getByText('Demo accounts still active')).toBeVisible();

  // a plain member sees a calm personal page
  const member = await (await browser.newContext()).newPage();
  await signIn(member, s.member);
  await expect(member.getByText('Needs your attention')).toBeVisible();
  await expect(member.getByText('Account security')).toHaveCount(0);
  await expect(member.getByText('Most active departments')).toHaveCount(0);
  await expect(member.getByText('Members portal', { exact: true })).toHaveCount(0);
});
