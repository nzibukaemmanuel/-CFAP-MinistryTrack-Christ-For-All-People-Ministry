import { expect, test } from '@playwright/test';
import { api, sharedScenario, signIn } from '../support/api';

test.describe('Sign-in journey', () => {
  test('an unauthenticated visitor is sent to the sign-in page', async ({ page }) => {
    await page.goto('/activities');
    await expect(page).toHaveURL(/\/login/);
    await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  });

  test('wrong credentials show a generic error and keep the visitor signed out', async ({ page }) => {
    await page.goto('/login');
    await page.getByLabel('Email').fill('nobody@example.org');
    await page.getByLabel('Password').fill('Wrong-Password-1');
    await page.getByRole('button', { name: 'Sign in' }).click();
    await expect(page.getByRole('alert')).toBeVisible();
    await expect(page).toHaveURL(/\/login/);
  });

  test('a user can sign in, see their dashboard and sign out', async ({ page }) => {
    const ctx = await api();
    const user = (await sharedScenario(ctx)).member;
    await signIn(page, user);
    await expect(page.getByRole('heading', { name: /Good (morning|afternoon|evening)/ })).toBeVisible();
    await page.getByRole('button', { name: 'Sign out' }).click();
    await expect(page).toHaveURL(/\/login/);
    await page.goto('/overview');
    await expect(page).toHaveURL(/\/login/);
  });
});
