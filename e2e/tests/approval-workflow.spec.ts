import { expect, test } from '@playwright/test';
import { api, draftActivity, sharedScenario, signIn } from '../support/api';

test('leader submits an activity, the pastor is notified and approves it, and the leader is told', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const title = `E2E Camp ${Date.now()}`;
  const id = await draftActivity(ctx, s, title);

  // leader submits for approval through the UI
  const leaderPage = await (await browser.newContext()).newPage();
  await signIn(leaderPage, s.leader);
  await leaderPage.goto(`/activities/${id}`);
  await leaderPage.getByRole('button', { name: 'Submit for approval' }).click();
  await leaderPage.getByRole('button', { name: 'Submit', exact: true }).click();
  await expect(leaderPage.getByText('Submitted for approval.')).toBeVisible();
  await expect(leaderPage.getByRole('button', { name: 'Submit for approval' })).toHaveCount(0);

  // the pastor sees the notification badge, opens the activity and approves
  const pastorPage = await (await browser.newContext()).newPage();
  await signIn(pastorPage, s.pastor);
  await expect(pastorPage.getByRole('link', { name: /^Notifications/ })).toContainText('unread');
  await pastorPage.goto('/notifications');
  await pastorPage.getByRole('button', { name: /Activity awaiting approval/ }).first().click();
  await expect(pastorPage).toHaveURL(/\/activities\//);
  await pastorPage.getByRole('button', { name: 'Approve', exact: true }).click();
  await pastorPage.getByRole('dialog').getByRole('button', { name: 'Approve', exact: true }).click();
  await expect(pastorPage.getByText('Approved').first()).toBeVisible();

  // the leader is notified of the decision
  await expect(async () => {
    await leaderPage.goto('/notifications');
    await expect(leaderPage.getByRole('button', { name: /Activity approved/ }).first()).toBeVisible({ timeout: 2_000 });
  }).toPass({ timeout: 20_000 });
});

test('a ministry member cannot plan activities and does not see a draft', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const id = await draftActivity(ctx, s, `E2E Hidden ${Date.now()}`);
  const page = await (await browser.newContext()).newPage();
  await signIn(page, s.member);
  await page.goto('/activities');
  await expect(page.getByRole('button', { name: 'Plan activity' })).toHaveCount(0);
  await page.goto(`/activities/${id}`);
  await expect(page.getByText(/not found|could not|no access/i).first()).toBeVisible();
});
