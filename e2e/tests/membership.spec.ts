import { expect, test } from '@playwright/test';
import { api, createUser, adminToken, sharedScenario, signIn } from '../support/api';

test('a new member asks to join a department and the leader approves', async ({ browser }) => {
  const ctx = await api();
  const s = await sharedScenario(ctx);
  const newcomer = await createUser(ctx, await adminToken(ctx), 'MINISTRY_MEMBER', 'newcomer');

  const person = await (await browser.newContext()).newPage();
  await signIn(person, newcomer);
  await person.goto('/membership');
  const card = person.locator('article', { hasText: s.ministryName });
  await card.getByRole('button', { name: 'Request to join' }).click();
  await person.getByLabel('A short message to the leader (optional)').fill('I would like to help');
  await person.getByRole('button', { name: 'Send request' }).click();
  await expect(card.getByText('Request sent, waiting for the leader')).toBeVisible();

  const leader = await (await browser.newContext()).newPage();
  await signIn(leader, s.leader);
  await leader.goto('/membership');
  await expect(leader.getByText('Requests waiting for you')).toBeVisible();
  const row = leader.getByRole('row', { name: /newcomer/ });
  await expect(row.getByText('I would like to help')).toBeVisible();
  await row.getByRole('button', { name: /Actions for/ }).click();
  await leader.getByRole('menuitem', { name: 'Approve' }).click();
  await expect(row).toHaveCount(0);

  await person.reload();
  await expect(person.locator('article', { hasText: s.ministryName }).getByText('You are a member')).toBeVisible();
});
