/** Sidebar navigation. Items are added as each module ships. `permissions` (any-of) hides items the backend would reject. */
export interface NavItem {
  label: string;
  path: string;
  icon: string; // inline SVG path data (24x24, stroke)
  permissions?: string[];
}

export const NAV_ITEMS: NavItem[] = [
  { label: 'Overview', path: '/overview', icon: 'M3 12l9-9 9 9M5 10v10h14V10' },
  { label: 'Ministries', path: '/ministries', icon: 'M4 21V8l8-5 8 5v13M9 21v-6h6v6' },
  { label: 'Users', path: '/users', icon: 'M16 11a4 4 0 10-8 0 4 4 0 008 0zM4 21a8 8 0 0116 0', permissions: ['USER_MANAGE'] },
  { label: 'Audit log', path: '/audit', icon: 'M9 5h10M9 12h10M9 19h10M4 5h.01M4 12h.01M4 19h.01', permissions: ['AUDIT_VIEW'] },
];
