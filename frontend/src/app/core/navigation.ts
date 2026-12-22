/** Sidebar navigation. Items are added as each module ships. `permissions` (any-of) hides items the backend would reject. */
export interface NavItem {
  label: string;
  path: string;
  icon: string; // inline SVG path data (24x24, stroke)
  permissions?: string[];
}

export const NAV_ITEMS: NavItem[] = [
  { label: 'Overview', path: '/overview', icon: 'M3 12l9-9 9 9M5 10v10h14V10' },
  { label: 'Departments', path: '/ministries', icon: 'M4 21V8l8-5 8 5v13M9 21v-6h6v6' },
  { label: 'Join a department', path: '/membership', icon: 'M16 11a4 4 0 10-8 0 4 4 0 008 0zM4 21a8 8 0 0112 -6.9M19 15v6M16 18h6' },
  { label: 'Activities', path: '/activities', icon: 'M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 012-2h2a2 2 0 012 2M9 5h6M9 12l2 2 4-4' },
  { label: 'Outreach', path: '/outreach', icon: 'M12 21a9 9 0 100-18 9 9 0 000 18zM3 12h18M12 3a14 14 0 010 18M12 3a14 14 0 000 18', permissions: ['ANALYTICS_CHURCH'] },
  { label: 'Budgets', path: '/budgets', icon: 'M12 8c-1.7 0-3 .9-3 2s1.3 2 3 2 3 .9 3 2-1.3 2-3 2m0-8V6m0 12v-2m0-8c1.1 0 2.1.4 2.7 1M12 16c-1.1 0-2.1-.4-2.7-1M4 6h16a1 1 0 011 1v10a1 1 0 01-1 1H4a1 1 0 01-1-1V7a1 1 0 011-1z', permissions: ['BUDGET_APPROVE'] },
  { label: 'Reports', path: '/reports', icon: 'M9 12h6M9 16h6M9 8h6M5 4h14a1 1 0 011 1v14a1 1 0 01-1 1H5a1 1 0 01-1-1V5a1 1 0 011-1z' },
  { label: 'Objectives', path: '/objectives', icon: 'M12 21a9 9 0 100-18 9 9 0 000 18zM12 17a5 5 0 100-10 5 5 0 000 10zM12 13a1 1 0 100-2 1 1 0 000 2z' },
  { label: 'Calendar', path: '/calendar', icon: 'M8 3v4M16 3v4M4 9h16M5 5h14a1 1 0 011 1v14a1 1 0 01-1 1H5a1 1 0 01-1-1V6a1 1 0 011-1z' },
  { label: 'Feedback', path: '/feedback', icon: 'M7 8h10M7 12h6m-9 8l3-3h11a2 2 0 002-2V6a2 2 0 00-2-2H6a2 2 0 00-2 2v14z' },
  { label: 'Members portal', path: '/portal-admin', icon: 'M3 12h18M12 3a14 14 0 010 18M12 3a14 14 0 000 18M12 21a9 9 0 100-18 9 9 0 000 18z', permissions: ['PORTAL_MANAGE', 'PORTAL_PROPOSE'] },
  { label: 'Pastoral care', path: '/care', icon: 'M4 21v-2a4 4 0 014-4h2M12 11a4 4 0 100-8 4 4 0 000 8zM15 18l2 2 4-4', permissions: ['CARE_MANAGE'] },
  { label: 'Prayer requests', path: '/prayer', icon: 'M12 21s-7-4.5-7-10a4 4 0 017-2.6A4 4 0 0119 11c0 5.5-7 10-7 10z', permissions: ['PRAYER_MANAGE'] },
  { label: 'Users', path: '/users', icon: 'M16 11a4 4 0 10-8 0 4 4 0 008 0zM4 21a8 8 0 0116 0', permissions: ['USER_MANAGE'] },
  { label: 'Settings', path: '/settings', icon: 'M12 15a3 3 0 100-6 3 3 0 000 6zM19.4 15a1.7 1.7 0 00.3 1.8l.1.1a2 2 0 11-2.8 2.8l-.1-.1a1.7 1.7 0 00-1.8-.3 1.7 1.7 0 00-1 1.5V21a2 2 0 11-4 0v-.1a1.7 1.7 0 00-1.1-1.5 1.7 1.7 0 00-1.8.3l-.1.1a2 2 0 11-2.8-2.8l.1-.1a1.7 1.7 0 00.3-1.8 1.7 1.7 0 00-1.5-1H3a2 2 0 110-4h.1a1.7 1.7 0 001.5-1.1 1.7 1.7 0 00-.3-1.8l-.1-.1a2 2 0 112.8-2.8l.1.1a1.7 1.7 0 001.8.3H9a1.7 1.7 0 001-1.5V3a2 2 0 114 0v.1a1.7 1.7 0 001 1.5 1.7 1.7 0 001.8-.3l.1-.1a2 2 0 112.8 2.8l-.1.1a1.7 1.7 0 00-.3 1.8V9a1.7 1.7 0 001.5 1H21a2 2 0 110 4h-.1a1.7 1.7 0 00-1.5 1z', permissions: ['SETTINGS_MANAGE'] },
  { label: 'Audit log', path: '/audit', icon: 'M9 5h10M9 12h10M9 19h10M4 5h.01M4 12h.01M4 19h.01', permissions: ['AUDIT_VIEW'] },
];
