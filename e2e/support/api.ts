import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { APIRequestContext, Page, expect, request } from '@playwright/test';

const base = process.env.E2E_BASE_URL ?? 'http://localhost:18081';

export interface TestUser { id: string; email: string; password: string; token: string; }

function required(name: string): string {
  const v = process.env[name];
  if (!v) throw new Error(`Set ${name} to run the end-to-end tests (see playwright.config.ts).`);
  return v;
}

export async function api(): Promise<APIRequestContext> { return request.newContext({ baseURL: base }); }

async function login(ctx: APIRequestContext, email: string, password: string): Promise<string> {
  let r = await ctx.post('/api/v1/auth/login', { data: { email, password } });
  // the API allows 30 sign-ins a minute per address; wait for the window to pass instead of failing the run
  for (let i = 0; i < 3 && r.status() === 429; i++) { await new Promise(res => setTimeout(res, 21_000)); r = await ctx.post('/api/v1/auth/login', { data: { email, password } }); }
  expect(r.ok(), `login ${email}`).toBeTruthy();
  return (await r.json()).data.accessToken as string;
}

const auth = (token: string) => ({ Authorization: `Bearer ${token}` });

/** Creates a user with the given role through the admin API and completes the forced first-login password change. */
export async function createUser(ctx: APIRequestContext, adminToken: string, role: string, tag: string): Promise<TestUser> {
  const email = `e2e-${tag}-${Date.now()}-${Math.floor(Math.random() * 1e6)}@example.org`;
  const created = await ctx.post('/api/v1/users', { headers: auth(adminToken), data: { email, firstName: tag, lastName: 'E2E', roles: [role] } });
  expect(created.ok(), `create ${role}`).toBeTruthy();
  const body = (await created.json()).data;
  const temp = body.temporaryPassword as string;
  const first = await login(ctx, email, temp);
  const password = `E2e-Pass-${Date.now()}-ok1`;
  const changed = await ctx.post('/api/v1/auth/change-password', { headers: auth(first), data: { currentPassword: temp, newPassword: password } });
  expect(changed.ok(), 'change password').toBeTruthy();
  return { id: body.user.id as string, email, password, token: await login(ctx, email, password) };
}

export async function adminToken(ctx: APIRequestContext): Promise<string> {
  return login(ctx, required('E2E_ADMIN_EMAIL'), required('E2E_ADMIN_PASSWORD'));
}

export interface Scenario { pastor: TestUser; leader: TestUser; coordinator: TestUser; member: TestUser; admin: TestUser; ministryId: string; ministryName: string; }

/** A ministry with a leader and members, plus one user of every role involved. */
export async function scenario(ctx: APIRequestContext): Promise<Scenario> {
  const at = await adminToken(ctx);
  const [pastor, leader, coordinator, member, admin] = await Promise.all([
    createUser(ctx, at, 'PASTOR', 'pastor'), createUser(ctx, at, 'MINISTRY_LEADER', 'leader'), createUser(ctx, at, 'ACTIVITY_COORDINATOR', 'coord'),
    createUser(ctx, at, 'MINISTRY_MEMBER', 'member'), createUser(ctx, at, 'SYSTEM_ADMIN', 'admin'),
  ]);
  const ministryName = `E2E Ministry ${Date.now()}`;
  const m = await ctx.post('/api/v1/ministries', { headers: auth(pastor.token), data: { name: ministryName } });
  expect(m.ok()).toBeTruthy();
  const ministryId = (await m.json()).data.id as string;
  expect((await ctx.put(`/api/v1/ministries/${ministryId}/leader`, { headers: auth(pastor.token), data: { leaderId: leader.id } })).ok()).toBeTruthy();
  for (const u of [coordinator, member]) {
    expect((await ctx.post(`/api/v1/ministries/${ministryId}/members`, { headers: auth(leader.token), data: { userId: u.id, memberRole: 'MEMBER' } })).ok()).toBeTruthy();
  }
  return { pastor, leader, coordinator, member, admin, ministryId, ministryName };
}

/** Creates a draft activity starting in the near future, as the ministry leader. */
export async function draftActivity(ctx: APIRequestContext, s: Scenario, title: string): Promise<string> {
  const cats = await ctx.get('/api/v1/activity-categories', { headers: auth(s.leader.token) });
  const categoryId = (await cats.json()).data[0].id as string;
  const start = new Date(Date.now() + 5 * 864e5);
  const r = await ctx.post('/api/v1/activities', { headers: auth(s.leader.token), data: {
    ministryId: s.ministryId, categoryId, title, startAt: start.toISOString(), endAt: new Date(start.getTime() + 36e5).toISOString() } });
  expect(r.ok(), 'create activity').toBeTruthy();
  return (await r.json()).data.summary.id as string;
}

export async function signIn(page: Page, user: TestUser): Promise<void> {
  await page.goto('/login');
  await page.getByLabel('Email').fill(user.email);
  await page.getByLabel('Password').fill(user.password);
  const throttled = page.waitForResponse(r => r.url().endsWith('/api/v1/auth/login') && r.status() === 429, { timeout: 8_000 }).then(() => true, () => false);
  await page.getByRole('button', { name: 'Sign in' }).click();
  if (await throttled) {
    await page.waitForTimeout(21_000);
    await page.getByRole('button', { name: 'Sign in' }).click();
  }
  await expect(page).toHaveURL(/\/overview/, { timeout: 30_000 });
}

let shared: Promise<Scenario> | null = null;

/**
 * One scenario for the whole run. The API deliberately rate-limits sign-ins (30 per minute per address),
 * so creating fresh users for every test would trip it; tests isolate themselves with unique activity titles instead.
 */
const cacheFile = '.scenario.json';

/** Shared across spec files through a throw-away file that global-setup deletes at the start of each run. */
export async function sharedScenario(ctx: APIRequestContext): Promise<Scenario> {
  if (existsSync(cacheFile)) return JSON.parse(readFileSync(cacheFile, 'utf8')) as Scenario;
  shared ??= scenario(ctx);
  const s = await shared;
  writeFileSync(cacheFile, JSON.stringify(s));
  return s;
}
