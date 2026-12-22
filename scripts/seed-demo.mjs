#!/usr/bin/env node
/**
 * Fills a DEVELOPMENT/DEMO database with realistic sample data through the public API, so every rule (validation, permissions, audit)
 * is applied exactly as it would be for real users. Never run it against production.
 *
 *   E2E_ADMIN_EMAIL=... E2E_ADMIN_PASSWORD=... node scripts/seed-demo.mjs [baseUrl]
 *
 * Passwords are generated at random for each run and written to seed-credentials.local.md (git-ignored). Nothing secret is stored in the repo.
 * Demo addresses use the reserved ".test" domain, so no real mailbox can ever receive a message.
 */
import { randomBytes } from 'node:crypto';
import { writeFileSync } from 'node:fs';

const base = process.argv[2] ?? process.env.SEED_BASE_URL ?? 'http://localhost:18081';
const adminEmail = process.env.E2E_ADMIN_EMAIL;
const adminPassword = process.env.E2E_ADMIN_PASSWORD;
if (!adminEmail || !adminPassword) { console.error('Set E2E_ADMIN_EMAIL and E2E_ADMIN_PASSWORD (the administrator you signed in with).'); process.exit(1); }

const DOMAIN = 'demo.cfap.test';
const strongPassword = () => `Cf-${randomBytes(6).toString('base64url')}-${Math.floor(1000 + Math.random() * 9000)}x`;
const day = 864e5;
const iso = (offsetDays, hour = 10, hours = 2) => {
  const d = new Date(Date.now() + offsetDays * day); d.setUTCHours(hour, 0, 0, 0);
  return [d.toISOString(), new Date(d.getTime() + hours * 36e5).toISOString()];
};
const dateOnly = (offsetDays) => new Date(Date.now() + offsetDays * day).toISOString().slice(0, 10);

async function call(method, path, token, body) {
  for (let attempt = 0; ; attempt++) {
    const r = await callOnce(method, path, token, body);
    // sign-ins are limited to 30 a minute per address: wait and try again instead of failing
    if (r.status === 429 && attempt < 4) { console.log('  ...waiting a minute for the sign-in limit'); await new Promise((x) => setTimeout(x, 62000)); continue; }
    return r;
  }
}
async function callOnce(method, path, token, body) {
  const res = await fetch(`${base}/api/v1${path}`, {
    method, headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let json; try { json = text ? JSON.parse(text) : {}; } catch { json = { raw: text }; }
  return { ok: res.ok, status: res.status, data: json.data, message: json.message, json };
}
const must = async (label, p) => { const r = await p; if (!r.ok) throw new Error(`${label} failed: ${r.status} ${r.message ?? JSON.stringify(r.json).slice(0, 300)}`); return r.data; };
/** Optional steps: a refusal by a business rule is reported but does not stop the seed. */
const soft = async (label, p) => { const r = await p; if (!r.ok) console.warn(`  - skipped ${label}: ${r.status} ${r.message ?? ''}`); return r.ok ? r.data : null; };

const login = async (email, password) => (await must(`login ${email}`, call('POST', '/auth/login', null, { email, password }))).accessToken;

const PEOPLE = [
  // key, first, last, role
  ['admin2', 'Grace', 'Uwase', 'SYSTEM_ADMIN'],
  ['pastor', 'David', 'Mugisha', 'PASTOR'],
  ['pastor2', 'Esther', 'Nakato', 'PASTOR'],
  ['worship-lead', 'Samuel', 'Kamanzi', 'MINISTRY_LEADER'],
  ['youth-lead', 'Ruth', 'Mukamana', 'MINISTRY_LEADER'],
  ['children-lead', 'Joseph', 'Ssemakula', 'MINISTRY_LEADER'],
  ['outreach-lead', 'Miriam', 'Niyonsenga', 'MINISTRY_LEADER'],
  ['coord1', 'Peter', 'Habimana', 'ACTIVITY_COORDINATOR'],
  ['coord2', 'Sarah', 'Atim', 'ACTIVITY_COORDINATOR'],
  ['coord3', 'Daniel', 'Mutesi', 'ACTIVITY_COORDINATOR'],
  ['member1', 'Joy', 'Ineza', 'MINISTRY_MEMBER'],
  ['member2', 'Moses', 'Kato', 'MINISTRY_MEMBER'],
  ['member3', 'Rebecca', 'Uwimana', 'MINISTRY_MEMBER'],
  ['member4', 'Isaac', 'Mbabazi', 'MINISTRY_MEMBER'],
  ['member5', 'Naomi', 'Akello', 'MINISTRY_MEMBER'],
  ['member6', 'Eric', 'Nsengiyumva', 'MINISTRY_MEMBER'],
];

const DEPARTMENTS = [
  { name: 'Worship and Music', desc: 'Leads the congregation in worship on Sundays and at special services.', purpose: 'To lead people into the presence of God through music.', leader: 'worship-lead' },
  { name: 'Youth', desc: 'Discipleship, mentoring and fellowship for young people aged 13-30.', purpose: 'To raise a generation that knows and follows Christ.', leader: 'youth-lead' },
  { name: "Children's", desc: 'Sunday school and holiday programmes for children.', purpose: 'To teach children the Word in a safe, joyful place.', leader: 'children-lead' },
  { name: 'Evangelism and Outreach', desc: 'Community visits, crusades, and care for the needy.', purpose: 'To take the gospel and practical love to our neighbours.', leader: 'outreach-lead' },
];

const people = {};
const lines = [];

async function main() {
  const admin = await login(adminEmail, adminPassword);

  console.log('Creating users...');
  for (const [key, first, last, role] of PEOPLE) {
    // an address left over from an earlier run has an unknown password, so take the next free one (name, name-2, name-3...)
    let email, r;
    for (let n = 1; ; n++) {
      email = `${key}${n > 1 ? '-' + n : ''}@${DOMAIN}`;
      r = await call('POST', '/users', admin, { email, firstName: first, lastName: last, roles: [role] });
      if (r.status !== 409 && r.status !== 422) break;
    }
    if (!r.ok) throw new Error(`create ${email}: ${r.status} ${r.message}`);
    const temp = r.data.temporaryPassword;
    const first1 = await login(email, temp);
    const password = strongPassword();
    await must(`password ${email}`, call('POST', '/auth/change-password', first1, { currentPassword: temp, newPassword: password }));
    people[key] = { key, first, last, role, email, id: r.data.user.id, password, token: await login(email, password) };
  }
  const have = (k) => people[k]?.token;
  const pastor = people.pastor;
  if (!have('pastor')) throw new Error('The pastor already exists from an earlier run; delete the demo users first or use a fresh database.');

  console.log('Creating departments and members...');
  const ministries = {};
  for (const d of DEPARTMENTS) {
    let r = await call('POST', '/ministries', pastor.token, { name: d.name, description: d.desc, purpose: d.purpose });
    let m = r.data;
    if (r.status === 409) { // created by an earlier run: reuse it
      const all = await must('departments', call('GET', '/ministries?size=200', pastor.token));
      m = (all.items ?? all).find((x) => x.name === d.name);
    } else if (!r.ok) throw new Error(`department ${d.name}: ${r.status} ${r.message}`);
    ministries[d.name] = m.id;
    await must('leader', call('PUT', `/ministries/${m.id}/leader`, pastor.token, { leaderId: people[d.leader].id }));
  }
  const rosters = {
    'Worship and Music': ['coord1', 'member1', 'member2', 'member3'],
    'Youth': ['coord2', 'member2', 'member4', 'member5'],
    "Children's": ['coord3', 'member1', 'member6'],
    'Evangelism and Outreach': ['coord1', 'member3', 'member5', 'member6'],
  };
  for (const d of DEPARTMENTS) {
    for (const k of rosters[d.name]) {
      await soft(`member ${k}`, call('POST', `/ministries/${ministries[d.name]}/members`, people[d.leader].token, { userId: people[k].id, memberRole: k.startsWith('coord') ? 'COORDINATOR' : 'MEMBER' }));
    }
  }

  console.log('Creating objectives...');
  const church = await soft('church objective', call('POST', '/objectives', pastor.token, {
    scope: 'CHURCH', title: 'Grow the congregation and deepen discipleship this year', description: 'Welcome new families and help every member join a department.',
    expectedOutcomes: 'More regular attenders and more people serving.', startDate: dateOnly(-60), endDate: dateOnly(300), status: 'ACTIVE' }));
  if (church) {
    const ind = await soft('indicator', call('POST', `/objectives/${church.summary?.id ?? church.id}/indicators`, pastor.token, { name: 'Average Sunday attendance', type: 'COUNT', unit: 'people', target: 300, baseline: 180 }));
    const oid = church.summary?.id ?? church.id;
    const indId = ind?.id ?? ind?.indicators?.[0]?.id;
    if (indId) await soft('measurement', call('POST', `/objectives/${oid}/indicators/${indId}/measurements`, pastor.token, { measuredOn: dateOnly(-10), value: 214, notes: 'Average of the last four Sundays.' }));
  }
  await soft('youth objective', call('POST', '/objectives', people['youth-lead'].token, {
    scope: 'MINISTRY', ministryId: ministries.Youth, title: 'Weekly youth discipleship groups', description: 'Small groups that meet every week.',
    expectedOutcomes: 'Every young person belongs to a group.', startDate: dateOnly(-30), endDate: dateOnly(150), status: 'ACTIVE' }));

  console.log('Planning activities...');
  const cats = await must('categories', call('GET', '/activity-categories', pastor.token));
  const cat = (i) => cats[i % cats.length].id;
  const expCats = await must('expense categories', call('GET', '/expense-categories', pastor.token));
  const indicators = await must('indicators', call('GET', '/outreach/indicators', pastor.token));

  const activity = async (leaderKey, dept, title, offset, extra = {}) => {
    const [startAt, endAt] = iso(offset);
    const r = await call('POST', '/activities', people[leaderKey].token, {
      ministryId: ministries[dept], categoryId: cat(extra.cat ?? 0), title, startAt, endAt, description: extra.description ?? title,
      expectedOutcomes: extra.outcomes ?? 'People are encouraged and served.', targetAudience: extra.audience ?? 'Whole church',
      location: extra.location ?? 'Main sanctuary', expectedAttendance: extra.attendance ?? 120, estimatedBudget: extra.budget ?? 500000,
      priority: extra.priority ?? 'MEDIUM', planLevel: 'MONTHLY' });
    if (!r.ok) { console.warn(`  - ${title}: ${r.status} ${r.message ?? ''}`); return null; }
    return r.data.summary.id;
  };
  const transition = (leaderKey, id, action, reason) => soft(`${action} ${id.slice(0, 8)}`, call('POST', `/activities/${id}/transitions`, people[leaderKey].token, { action, reason }));
  const decide = (id, decision, comments) => soft(`decide ${id.slice(0, 8)}`, call('POST', `/activities/${id}/decision`, pastor.token, { decision, comments }));

  // 1. Completed activities, run through the full real workflow: an activity can only be submitted with a future start, so each one starts
  //    tomorrow, is approved, started, has spending and attendance recorded by its assigned coordinator, is completed, and gets a submitted report.
  const done = [];
  const completedSpecs = [
    ['worship-lead', 'coord1', 'Worship and Music', 'Sunday worship service', { attendance: 210, cat: 0 }],
    ['youth-lead', 'coord2', 'Youth', 'Youth conference weekend', { attendance: 90, cat: 1, budget: 900000 }],
    ['outreach-lead', 'coord1', 'Evangelism and Outreach', 'Community feeding outreach', { attendance: 150, cat: 2, budget: 700000 }],
    ['children-lead', 'coord3', "Children's", 'Holiday Bible club', { attendance: 60, cat: 0, budget: 300000 }],
  ];
  const today = dateOnly(0);
  for (const [lk, ck, dept, title, extra] of completedSpecs) {
    const id = await activity(lk, dept, title, 1, extra);
    if (!id) continue;
    done.push({ id, lk, ck, title, dept });
    await soft('assign coordinator', call('POST', `/activities/${id}/assignments`, people[lk].token, { userId: people[ck].id, role: 'COORDINATOR' }));
    await transition(lk, id, 'SUBMIT');
    await decide(id, 'APPROVED', 'Approved. Go ahead and prepare well.');
    const requested = 400000 + Math.floor(Math.random() * 300000);
    const b = await soft('budget', call('POST', `/activities/${id}/budgets`, people[lk].token, { requestedAmount: requested, justification: 'Venue set-up, materials, refreshments and transport.' }));
    if (b) {
      await soft('submit budget', call('POST', `/budgets/${b.id}/submit`, people[lk].token, {}));
      await soft('approve budget', call('POST', `/budgets/${b.id}/decision`, pastor.token, { outcome: 'APPROVE', approvedAmount: requested, comments: 'Approved as requested.' }));
    }
    await transition(lk, id, 'START');
    let i = 0;
    for (const [share, text] of [[0.45, 'Sound hire and set-up'], [0.3, 'Refreshments and water'], [0.15, 'Printing and materials']]) {
      await soft('expenditure', call('POST', `/activities/${id}/expenditures`, people[ck].token, {
        categoryId: expCats[i % expCats.length].id, amount: Math.round(requested * share), spentOn: today, description: text, paymentReference: `RCPT-${id.slice(0, 4).toUpperCase()}-${++i}` }));
    }
    await soft('attendance', call('POST', `/activities/${id}/attendance-sessions`, people[ck].token, {
      sessionDate: today, title, aggregateCount: 90 + Math.floor(Math.random() * 110), visitorCount: 12 + Math.floor(Math.random() * 20),
      firstTimerCount: 3 + Math.floor(Math.random() * 8), volunteerCount: 8 + Math.floor(Math.random() * 10) }));
    await transition(lk, id, 'COMPLETE', 'The programme was held as planned and the objectives were met.');
    // a new report is created blank; it is then filled in and submitted
    const rep = await soft('report', call('POST', `/activities/${id}/reports`, people[ck].token, {}));
    const rid = rep?.summary?.id ?? rep?.id;
    if (rid) {
      await soft('write report', call('PUT', `/reports/${rid}`, people[ck].token, {
        executedOn: today, location: 'Church premises', attendeeCount: 110 + Math.floor(Math.random() * 90),
        achievements: 'The programme ran on time and the response was encouraging.', expectedOutcomes: 'People encouraged and served.',
        actualOutcomes: 'Outcomes met; several new people asked to join a department.', challenges: 'Limited seating and a short power cut.',
        lessonsLearned: 'Start set-up earlier and test equipment the day before.', recommendations: 'Repeat next quarter with more volunteers.', actualExpenditure: Math.round(requested * 0.9) }));
      await soft('submit report', call('POST', `/reports/${rid}/submit`, people[ck].token, {}));
    }
  }

  // 2. Upcoming activities in different states.
  const approved = await activity('worship-lead', 'Worship and Music', 'Praise and worship night', 9, { attendance: 200, budget: 600000, priority: 'HIGH' });
  if (approved) { await transition('worship-lead', approved, 'SUBMIT'); await decide(approved, 'APPROVED', 'Approved.'); }
  const awaiting = await activity('youth-lead', 'Youth', 'Youth career guidance evening', 6, { attendance: 70, budget: 250000, cat: 1 });
  if (awaiting) await transition('youth-lead', awaiting, 'SUBMIT');
  const awaiting2 = await activity('outreach-lead', 'Evangelism and Outreach', 'City centre crusade', 20, { attendance: 800, budget: 2500000, priority: 'CRITICAL', cat: 2 });
  if (awaiting2) await transition('outreach-lead', awaiting2, 'SUBMIT');
  await activity("children-lead", "Children's", "Children's Day celebration", 30, { attendance: 120, budget: 400000 });
  await activity('worship-lead', 'Worship and Music', 'Choir rehearsal camp', 12, { attendance: 40, budget: 150000 });
  const clashDraft = await activity('youth-lead', 'Youth', 'Youth sports day', 9, { attendance: 80, budget: 200000, cat: 1 });

  if (approved) {
    await soft('assign coordinator', call('POST', `/activities/${approved}/assignments`, people['worship-lead'].token, { userId: people.coord1.id, role: 'COORDINATOR' }));
    await soft('task', call('POST', `/activities/${approved}/tasks`, people['worship-lead'].token, { title: 'Book the sound engineer', assigneeId: people.coord1.id, dueDate: dateOnly(5) }));
    await soft('task', call('POST', `/activities/${approved}/tasks`, people['worship-lead'].token, { title: 'Prepare the song list', assigneeId: people.member1.id, dueDate: dateOnly(4) }));
  }

  console.log('Recording outreach...');
  const sp = indicators.find((i) => i.type === 'SPIRITUAL_DEVELOPMENT') ?? indicators[0];
  const out = indicators.find((i) => i.type === 'OUTREACH') ?? indicators[1] ?? indicators[0];
  const o = (k, ind, type, qty, narrative, off) => soft('outreach', call('POST', `/ministries/${ministries[k]}/outreach`, people[DEPARTMENTS.find((d) => d.name === k).leader].token, {
    type, indicator: ind.code, periodStart: dateOnly(off - 7), periodEnd: dateOnly(off), quantity: qty, narrative, confidential: false }));
  await o('Evangelism and Outreach', out, 'OUTREACH', 42, 'Visited homes in two neighbourhoods and prayed with families.', -10);
  await o('Evangelism and Outreach', out, 'OUTREACH', 65, 'Food parcels shared with families in need.', -14);
  await o('Youth', sp, 'SPIRITUAL_DEVELOPMENT', 18, 'Weekly discipleship groups met; new believers followed up.', -7);
  await o('Worship and Music', sp, 'SPIRITUAL_DEVELOPMENT', 9, 'Choir members completed a short discipleship course.', -20);

  console.log('Sending feedback...');
  await soft('feedback', call('POST', '/feedback', people.member1.token, { category: 'SUGGESTION', subject: 'More seats for Sunday service', message: 'The sanctuary is full by 9am. Could we add a second service or more seating?', anonymous: false }));
  await soft('feedback', call('POST', '/feedback', people.member4.token, { category: 'PRAISE', subject: 'Thank you', message: 'The youth conference was a blessing to me and my friends.', anonymous: true }));
  await soft('feedback', call('POST', '/feedback', people.member6.token, { category: 'PROBLEM', subject: 'Sound in the back rows', message: 'It is hard to hear the preaching from the back of the hall.', anonymous: true }));

  // ---- credentials file
  const out2 = [
    '# Demo credentials (development only)', '',
    `Generated ${new Date().toISOString()} for ${base}. This file is git-ignored. Delete it, and the demo users, before going live.`, '',
    '| Role | Name | Email | Password |', '|---|---|---|---|',
    `| System Administrator (yours) | - | ${adminEmail} | (the one you chose) |`,
    ...PEOPLE.map(([k, f, l, role]) => `| ${role} | ${f} ${l} | ${people[k].email} | ${people[k].password ?? '(already existed)'} |`),
    '', '## What each role can do',
    '- SYSTEM_ADMIN: everything, across all departments (church decision).',
    '- PASTOR: church-wide view, approves activities, budgets and reports, manages departments and objectives, reads feedback.',
    '- MINISTRY_LEADER: manages their own department: plans activities, budgets, attendance, outreach, reports.',
    '- ACTIVITY_COORDINATOR: works on assigned activities (progress, tasks, attendance, spending).',
    '- MINISTRY_MEMBER: sees their department, gives feedback, registers interest.',
    '', '## Departments and leaders',
    ...DEPARTMENTS.map((d) => `- ${d.name}: ${people[d.leader].email}`),
  ];
  writeFileSync('seed-credentials.local.md', out2.join('\n') + '\n');
  console.log('\nDone. Credentials written to seed-credentials.local.md (git-ignored).');
}

main().catch((e) => { console.error('\nSeed failed:', e.message); process.exit(1); });
