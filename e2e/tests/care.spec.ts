import { expect, test } from '@playwright/test';
import { api, sharedScenario, signIn } from '../support/api';

test('a pastor records a visitor follow-up, adds a note and marks it done; a department leader cannot see it', async ({ browser }) => {
  const s = await sharedScenario(await api());
  const person = `Visitor ${Date.now()}`;
  const pastor = await (await browser.newContext()).newPage();
  await signIn(pastor, s.pastor);
  await pastor.goto('/care');
  await pastor.getByRole('button', { name: 'New care item' }).click();
  await pastor.getByLabel('Person').fill(person);
  await pastor.getByLabel('What is needed').fill('Welcome and invite to a department');
  await pastor.getByLabel('Owner').click();
  await pastor.getByRole('option').nth(1).click();
  await pastor.getByRole('button', { name: 'Save', exact: true }).click();
  await pastor.getByRole('tab', { name: 'All open' }).click();
  await expect(pastor.getByRole('row', { name: new RegExp(person) })).toBeVisible();

  await pastor.getByRole('button', { name: person, exact: true }).click();
  await pastor.getByLabel('Add a note').fill('Phoned, visiting on Friday');
  await pastor.getByRole('button', { name: 'Add note' }).click();
  await expect(pastor.getByText('Phoned, visiting on Friday')).toBeVisible();
  await pastor.getByRole('button', { name: 'Close', exact: true }).click();

  await pastor.getByRole('button', { name: `Actions for ${person}` }).click();
  await pastor.getByRole('menuitem', { name: 'Mark as done' }).click();
  await pastor.getByLabel('What was the outcome?').fill('Visited and joined the choir');
  await pastor.getByRole('button', { name: 'Save', exact: true }).click();
  await pastor.getByRole('tab', { name: 'Done and cancelled' }).click();
  await expect(pastor.getByRole('row', { name: new RegExp(person) })).toBeVisible();

  const leader = await (await browser.newContext()).newPage();
  await signIn(leader, s.leader);
  await expect(leader.getByRole('link', { name: 'Pastoral care' })).toHaveCount(0);
  await leader.goto('/care');
  await expect(leader).toHaveURL(/forbidden/);
});
