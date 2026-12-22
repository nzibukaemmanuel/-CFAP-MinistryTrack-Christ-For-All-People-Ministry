# User guide (by role)

Sign in at your church's MinistryTrack address. If you were given a temporary password you must choose a new one first.
Forgot it? Use **Forgot password** on the sign-in page. The bell in the header shows unread notifications.
Use the sun/moon button to switch theme. Menu items you cannot use are not shown.

## Ministry Member
- See the ministries you belong to, their upcoming activities and the calendar.
- Register interest in an activity and, after it, leave **anonymous** feedback.
- Edit your profile and review your sign-in history under your name in the header.

## Activity Coordinator
- Open activities assigned to you; record progress notes, attendance (named or headcount) and expenses against the **approved** budget.
- Submit the post-activity report. Expenses over budget need an explanation. Mistakes are voided with a reason, never deleted.

## Ministry Leader
- Manage your ministry: members, objectives and KPIs, activities (draft, then **Submit for approval**), budget requests.
- Review coordinators' reports, see your ministry's participation and outreach aggregates, and export activities, finance, participation
  and outreach as CSV, Excel or PDF (the export buttons appear on the ministry and activities pages).
- Record outreach indicators (people reached, decisions, baptisms, ...); mark narratives confidential when needed.

## Pastor
- Church-wide dashboard, all ministries, approvals: **Notifications** announces each activity awaiting approval; approve or return it with comments.
- **Budgets** lists requests to approve or reject. **Outreach** gives church-wide aggregates. Reports can be reviewed and returned.
- Set church-level objectives and export data.

## System Administrator
- Manage users (create, deactivate, reset a temporary password), roles, ministries, church settings (name, logo, currency) and view the audit log.
- By design the administrator **cannot** see finance, individual attendance, outreach or analytics, and cannot export data.
  A pastor holds those responsibilities; ask them if you need a figure.

## Members portal (Pastor and System Administrator)
The portal at the site's front page is open to everyone without signing in. Staff sign in at /login. Under **Members portal** you write announcements, highlights and testimonies, and activity updates. Save a post, then add photos, videos or audio by uploading files or recording straight from your camera or microphone (the browser asks permission; recording needs the https address). For a live service, start the broadcast on YouTube, Vimeo or Facebook, paste the link into the post and tick "We are live right now". Posts stay hidden until you choose Publish. On the Events tab you can hide an approved activity from the public list.

## Live notifications and posting events
Signed-in people see new notifications appear instantly (a message and the bell count) without refreshing: when an activity of their department is approved, and when staff publish an event, announcement or live service. Pastors and the System Administrator post events under **Members portal > Posted events**: give the title, date and place, save, then attach photos, videos, audio or files (PDF, Word, Excel, PowerPoint, text) and press Publish. Visitors to the public portal see the event with its pictures and downloadable files. Visitors who are not signed in are not pushed notifications; they see the portal when they open it.

## My participation (everyone)
**My profile** now shows your departments, how many recorded sessions you were present at, and your latest attendance. Only you can see it.

## Joining a department (everyone)
Open **Join a department**, choose a department and press **Request to join** (a short message is optional). The leader is notified and answers; you are notified of the answer. You can withdraw a waiting request under **My requests**. Department leaders (and administrators) see **Requests waiting for you** on the same page and can approve, or decline with a reason.

## Photos on the portal
Photos are made web-friendly automatically (large ones are reduced) and location information is removed from them, so it is safe to publish pictures taken on a phone.

## Proposing portal posts (Department Leader)
Under **Members portal** you can write a highlight, news item, event or activity update for the department you lead and attach photos, videos and files. Press **Send for review**: the pastor is notified and decides. If it is sent back, the reason shows under the title; change it and send again. When it is published you are told. You cannot go live or change a post that is waiting for review.

## Settings (System Administrator)
Under **Settings** you change the system name, church name, abbreviation, brand colours and currency. They apply at once to the staff system and the public portal.

## Good to know
- Everything important is recorded in the audit log: approvals, budget decisions, named attendance views and exports.
- Sessions end after inactivity of the refresh token; sign in again if asked.

## Settings: how the system operates (System Administrator)

On **Settings**, two switches control behaviour, not just appearance:

- **New activities need approval.** On (the default), a submitted activity waits for the pastor or administrator. Off, it is approved as soon as the leader submits it. The rule is fixed when an activity is created, so changing the switch never re-routes activities that already exist.
- **Send email copies of notifications.** The master switch for email. Email also needs the mail server configured, and each person can still opt out on their Notifications page.

Every change is recorded in the audit log.

## Searching the archive (everyone)
The **Search** link in the portal menu opens the archive. Type words from a title or text, and pick a type (news, events, stories, updates, live) and a year if you like. It finds everything that was ever published, including old announcements that have left the News page. Posts that are still drafts, waiting for review, archived or unpublished are never shown.

## Two-step sign-in (everyone)
Open **Profile > Two-step sign-in** and press **Set up**. Install an authenticator app (Google Authenticator, Microsoft Authenticator or Authy), scan the picture, type the 6-digit code it shows, and save the **recovery codes** you are given. From then on, signing in asks for your password and then a code. Lost your phone? Enter one recovery code instead of the app code (each works once), then set up again. If you have neither, ask an administrator to reset it for you (Users, row menu, **Reset two-step sign-in**); you can then sign in with your password and set it up again.

The System Administrator can require it for everyone under **Settings**. Turn it on for your own account first. Once it is required, people who have not set it up are taken to the setup page when they sign in and cannot use the rest of the system until they finish.

## The overview page (dashboard)
The first thing on the page is **Needs your attention**: one list of everything waiting for you (approvals, reports, budgets, portal posts to review, people asking to join your departments, unread notifications), each with a count and a link straight to the work. When it is empty you are all caught up.

Below it, each figure is compared with last month where that makes sense (activities completed, attendance), and the finance card shows how much of the approved budget is spent. Church leadership and department leaders also see **Most active departments** and **Gone quiet** (no activity in 90 days). Portal managers see **Members portal** figures (posts published, upcoming events, live now, posts to review). Administrators see **Account security**: how many accounts use two-step sign-in, failed sign-ins in the last 7 days, locked accounts, demo accounts that are still active, and accounts that have never signed in. These show counts only, never names. Everyone sees only what their role allows.

## Event sign-up, prayer requests and registration (visitors and members)
- **I'm coming.** On an event, press *I'm coming*, give your name, an email or phone number and how many people, answer the quick sum, tick the box and send. Sending again with the same contact updates your sign-up. Your name and contact are deleted 30 days after the event.
- **Prayer requests.** Open *Prayer requests* on the portal. Name and contact are optional. Only the prayer team reads it.
- **Create an account.** Open *Create an account*. An administrator approves it; until then signing in says your request is waiting.
- **Sermons.** Browse by series, speaker or year. A pastor posts a sermon from *Members portal → Sermons* and can add a series and speaker.
- **Visit us.** The administrator fills address, service times, map link and phone under *Settings → Visit us*. Until then the block is not shown.

### For staff
- *Prayer requests* (pastor and administrator): mark a request as being prayed for, followed up, or closed. Closing removes the contact details.
- *Users*: account requests appear at the top with Approve and Decline.
- *Members portal → Posted events → Who is coming* and the same button on an activity page show names, contacts and the head-count.

## Pastoral care (Pastor and System Administrator)
Open *Pastoral care*. Press *New care item*, choose the type (visitor follow-up, care visit or prayer need), enter the person, what is needed, the owner and the due date. The owner is notified. *Assigned to me* shows your items; *Overdue* shows what is late (the overview also lists these). Open a person to read the history and add notes. *Mark as done* or *Cancel* asks for the outcome; closed items stay on record and can be reopened.
