export interface User {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  phone: string | null;
  enabled: boolean;
  mustChangePassword: boolean;
  mfaEnabled: boolean;
  roles: string[];
  permissions: string[];
  lastLoginAt: string | null;
  createdAt: string;
}

export interface Session {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: User;
  /** Password accepted but a code is still needed: there is no session yet (accessToken and user are empty). */
  mfaRequired?: boolean;
  mfaToken?: string | null;
  /** The church requires two-step sign-in and this person has not set it up. */
  mfaSetupRequired?: boolean;
}

export interface Role {
  code: string;
  name: string;
  description: string;
  permissions: string[];
}

export interface LoginEvent {
  occurredAt: string;
  success: boolean;
  failureReason: string | null;
  ipAddress: string | null;
  userAgent: string | null;
}
