import { expect, test } from '@playwright/test';
import { adminToken, api, createUser } from '../support/api';
import { totp } from '../support/totp';

test('a staff member turns on two-step sign-in, then needs a code (or a recovery code) to sign in', async ({ browser }) => {
  const ctx = await api();
  const user = await createUser(ctx, await adminToken(ctx), 'MINISTRY_LEADER', 'twostep');

  // set it up from the profile page
  const page = await (await browser.newContext()).newPage();
  await page.goto('/login');
  await page.getByLabel('Email').fill(user.email);
  await page.getByLabel('Password').fill(user.password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/overview/, { timeout: 30_000 });
  await page.goto('/profile');
  await page.getByRole('link', { name: 'Two-step sign-in' }).click();
  await expect(page.getByText('protected by your password only')).toBeVisible();
  await page.getByRole('button', { name: 'Set up two-step sign-in' }).click();
  await expect(page.getByAltText('QR code to scan with your authenticator app')).toBeVisible();
  const secret = (await page.getByTestId('mfa-secret').innerText()).trim();

  await page.getByLabel('6-digit code').fill('000000');
  await page.getByRole('button', { name: 'Turn on' }).click();
  await expect(page.getByRole('alert')).toContainText('not right');

  await page.getByLabel('6-digit code').fill(totp(secret));
  await page.getByRole('button', { name: 'Turn on' }).click();
  await expect(page.getByText('Save your recovery codes')).toBeVisible();
  const recovery = (await page.getByTestId('recovery-codes').locator('li').allInnerTexts()).map(t => t.trim());
  expect(recovery).toHaveLength(10);
  await page.getByRole('button', { name: 'I have saved them' }).click();
  await expect(page.getByText('9 recovery codes left').or(page.getByText('10 recovery codes left'))).toBeVisible();

  // a new browser: the password alone is not enough
  const other = await (await browser.newContext()).newPage();
  await other.goto('/login');
  await other.getByLabel('Email').fill(user.email);
  await other.getByLabel('Password').fill(user.password);
  await other.getByRole('button', { name: 'Sign in' }).click();
  await expect(other.getByLabel('Authentication code')).toBeVisible();
  await expect(other).toHaveURL(/\/login/);
  await other.getByLabel('Authentication code').fill('111111');
  await other.getByRole('button', { name: 'Verify' }).click();
  await expect(other.getByRole('alert')).toContainText('not right');
  await other.getByLabel('Authentication code').fill(totp(secret, 1)); // the next 30-second code; the setup code was already used
  await other.getByRole('button', { name: 'Verify' }).click();
  await expect(other).toHaveURL(/\/overview/, { timeout: 30_000 });

  // a recovery code works once
  const third = await (await browser.newContext()).newPage();
  await third.goto('/login');
  await third.getByLabel('Email').fill(user.email);
  await third.getByLabel('Password').fill(user.password);
  await third.getByRole('button', { name: 'Sign in' }).click();
  await third.getByLabel('Authentication code').fill(recovery[0]);
  await third.getByRole('button', { name: 'Verify' }).click();
  await expect(third).toHaveURL(/\/overview/, { timeout: 30_000 });
  const fourth = await (await browser.newContext()).newPage();
  await fourth.goto('/login');
  await fourth.getByLabel('Email').fill(user.email);
  await fourth.getByLabel('Password').fill(user.password);
  await fourth.getByRole('button', { name: 'Sign in' }).click();
  await fourth.getByLabel('Authentication code').fill(recovery[0]);
  await fourth.getByRole('button', { name: 'Verify' }).click();
  await expect(fourth.getByRole('alert')).toContainText('not right');
});

test('when the church requires two-step sign-in, people are held on the setup page until they finish it', async ({ browser }) => {
  const ctx = await api();
  const at = await adminToken(ctx);
  const admin = await createUser(ctx, at, 'SYSTEM_ADMIN', 'mfaadmin');
  const plain = await createUser(ctx, at, 'MINISTRY_MEMBER', 'mfaplain');
  const auth = { Authorization: `Bearer ${admin.token}` };

  // the administrator sets it up first (the switch refuses otherwise), then requires it for everyone
  const refused = await ctx.put('/api/v1/settings', { headers: auth, data: await settingsWith(ctx, auth, true) });
  expect(refused.status()).toBe(422);
  const setup = (await (await ctx.post('/api/v1/auth/mfa/setup', { headers: auth })).json()).data;
  expect((await ctx.post('/api/v1/auth/mfa/confirm', { headers: auth, data: { code: totp(setup.secret) } })).ok()).toBeTruthy();
  expect((await ctx.put('/api/v1/settings', { headers: auth, data: await settingsWith(ctx, auth, true) })).ok()).toBeTruthy();
  try {
    const page = await (await browser.newContext()).newPage();
    await page.goto('/login');
    await page.getByLabel('Email').fill(plain.email);
    await page.getByLabel('Password').fill(plain.password);
    await page.getByRole('button', { name: 'Sign in' }).click();
    await expect(page).toHaveURL(/\/security/, { timeout: 30_000 });
    await expect(page.getByText('Your church requires two-step sign-in')).toBeVisible();
    await page.goto('/overview');
    await expect(page).toHaveURL(/\/security/); // held here until setup is done
    await page.getByRole('button', { name: 'Set up two-step sign-in' }).click();
    const secret = (await page.getByTestId('mfa-secret').innerText()).trim();
    await page.getByLabel('6-digit code').fill(totp(secret));
    await page.getByRole('button', { name: 'Turn on' }).click();
    await page.getByRole('button', { name: 'I have saved them' }).click();
    await expect(page.getByText('cannot be turned off')).toBeVisible();
    await page.getByRole('link', { name: 'Overview' }).first().click();
    await expect(page).toHaveURL(/\/overview/);
  } finally {
    await ctx.put('/api/v1/settings', { headers: auth, data: await settingsWith(ctx, auth, false) });
  }
});

async function settingsWith(ctx: Awaited<ReturnType<typeof api>>, headers: Record<string, string>, mfaRequired: boolean) {
  const current = (await (await ctx.get('/api/v1/settings', { headers })).json()).data;
  return { ...current, mfaRequired };
}
