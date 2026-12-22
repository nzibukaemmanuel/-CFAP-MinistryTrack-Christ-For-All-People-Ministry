import { Routes } from '@angular/router';
import { authGuard, guestGuard, permissionGuard } from './core/guards/auth.guards';
import { PublicLayout } from './layout/public/public-layout';
import { Shell } from './layout/shell/shell';
import { PortalLayout } from './features/portal/portal-layout';

export const routes: Routes = [
  {
    // The public members portal: no sign-in needed.
    path: '',
    component: PortalLayout,
    children: [
      { path: '', pathMatch: 'full', title: 'Welcome', loadComponent: () => import('./features/portal/portal-pages').then(m => m.PortalHome) },
      { path: 'events', title: 'Events', data: { kind: 'events' }, loadComponent: () => import('./features/portal/portal-pages').then(m => m.PortalList) },
      { path: 'news', title: 'News', data: { kind: 'news' }, loadComponent: () => import('./features/portal/portal-pages').then(m => m.PortalList) },
      { path: 'gallery', title: 'Gallery and live', data: { kind: 'gallery' }, loadComponent: () => import('./features/portal/portal-pages').then(m => m.PortalList) },
      { path: 'stories', title: 'Stories', data: { kind: 'stories' }, loadComponent: () => import('./features/portal/portal-pages').then(m => m.PortalList) },
      { path: 'sermons', title: 'Sermons', loadComponent: () => import('./features/portal/portal-sermons').then(m => m.PortalSermons) },
      { path: 'pray', title: 'Prayer requests', loadComponent: () => import('./features/portal/portal-prayer').then(m => m.PortalPrayer) },
      { path: 'search', title: 'Search and archive', loadComponent: () => import('./features/portal/portal-search').then(m => m.PortalSearch) },
      { path: 'departments', title: 'Departments', data: { kind: 'departments' }, loadComponent: () => import('./features/portal/portal-pages').then(m => m.PortalList) },
    ],
  },
  {
    path: '',
    component: PublicLayout,
    canActivate: [guestGuard],
    children: [
      { path: 'login', title: 'Sign in', loadComponent: () => import('./features/auth/login').then(m => m.Login) },
      { path: 'register', title: 'Create an account', loadComponent: () => import('./features/auth/register').then(m => m.Register) },
      { path: 'forgot-password', title: 'Forgot password', loadComponent: () => import('./features/auth/forgot-password').then(m => m.ForgotPassword) },
      { path: 'reset-password', title: 'Reset password', loadComponent: () => import('./features/auth/reset-password').then(m => m.ResetPassword) },
    ],
  },
  {
    path: '',
    component: Shell,
    canActivate: [authGuard],
    children: [
      { path: 'overview', title: 'Overview', loadComponent: () => import('./features/overview/overview').then(m => m.Overview) },
      { path: 'profile', title: 'My profile', loadComponent: () => import('./features/profile/profile').then(m => m.Profile) },
      { path: 'security', title: 'Two-step sign-in', loadComponent: () => import('./features/security/security-page').then(m => m.SecurityPage) },
      { path: 'change-password', title: 'Change password', loadComponent: () => import('./features/auth/change-password').then(m => m.ChangePassword) },
      { path: 'activities', title: 'Activities', loadComponent: () => import('./features/activities/activities-list').then(m => m.ActivitiesList) },
      { path: 'activities/:id', title: 'Activity', loadComponent: () => import('./features/activities/activity-detail').then(m => m.ActivityDetailPage) },
      { path: 'calendar', title: 'Calendar', loadComponent: () => import('./features/activities/calendar').then(m => m.ActivityCalendar) },
      { path: 'objectives', title: 'Objectives', loadComponent: () => import('./features/objectives/objectives-list').then(m => m.ObjectivesList) },
      { path: 'objectives/:id', title: 'Objective', loadComponent: () => import('./features/objectives/objective-detail').then(m => m.ObjectiveDetailPage) },
      { path: 'outreach', title: 'Outreach', loadComponent: () => import('./features/outreach/outreach-overview').then(m => m.OutreachOverview) },
      { path: 'prayer', title: 'Prayer requests', canActivate: [permissionGuard], data: { permissions: ['PRAYER_MANAGE'] }, loadComponent: () => import('./features/prayer/prayer-page').then(m => m.PrayerPage) },
      { path: 'care', title: 'Pastoral care', canActivate: [permissionGuard], data: { permissions: ['CARE_MANAGE'] }, loadComponent: () => import('./features/care/care-page').then(m => m.CarePage) },
      { path: 'notifications', title: 'Notifications', loadComponent: () => import('./features/notifications/notifications-page').then(m => m.NotificationsPage) },
      { path: 'feedback', title: 'Feedback', loadComponent: () => import('./features/feedback/feedback-page').then(m => m.FeedbackPage) },
      { path: 'budgets', title: 'Budgets', loadComponent: () => import('./features/finance/budgets-list').then(m => m.BudgetsList) },
      { path: 'reports', title: 'Reports', loadComponent: () => import('./features/reports/reports-list').then(m => m.ReportsList) },
      { path: 'reports/:id', title: 'Report', loadComponent: () => import('./features/reports/report-detail').then(m => m.ReportDetailPage) },
      { path: 'ministries', title: 'Departments', loadComponent: () => import('./features/ministries/ministries-list').then(m => m.MinistriesList) },
      { path: 'ministries/:id', title: 'Department', loadComponent: () => import('./features/ministries/ministry-detail').then(m => m.MinistryDetail) },
      {
        path: 'users', title: 'Users', canActivate: [permissionGuard], data: { permissions: ['USER_MANAGE'] },
        loadComponent: () => import('./features/users/users-list').then(m => m.UsersList),
      },
      {
        path: 'audit', title: 'Audit log', canActivate: [permissionGuard], data: { permissions: ['AUDIT_VIEW'] },
        loadComponent: () => import('./features/audit/audit-logs').then(m => m.AuditLogs),
      },
      {
        path: 'portal-admin', title: 'Members portal', canActivate: [permissionGuard], data: { permissions: ['PORTAL_MANAGE', 'PORTAL_PROPOSE'] },
        loadComponent: () => import('./features/portal/portal-admin').then(m => m.PortalAdmin),
      },
      {
        path: 'settings', title: 'Settings', canActivate: [permissionGuard], data: { permissions: ['SETTINGS_MANAGE'] },
        loadComponent: () => import('./features/settings/settings-page').then(m => m.SettingsPage),
      },
      { path: 'membership', title: 'Join a department', loadComponent: () => import('./features/membership/membership-page').then(m => m.MembershipPage) },
      { path: 'forbidden', title: 'Access denied', loadComponent: () => import('./features/auth/forbidden').then(m => m.Forbidden) },
    ],
  },
  { path: '**', redirectTo: '' },
];
