import { renderHook } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { useIsTicketAdmin } from '~/hooks/useIsTicketAdmin';

type Functions = Record<string, { scope: string[] | null }>;

const { currentUser } = vi.hoisted(() => ({
  currentUser: { functions: {} as Functions },
}));

vi.mock('@edifice.io/react', () => ({
  useUser: () => ({ user: currentUser }),
}));

function isTicketAdmin(functions: Functions) {
  currentUser.functions = functions;
  return renderHook(() => useIsTicketAdmin('school-1')).result.current;
}

describe('useIsTicketAdmin', () => {
  it('is true for the ADMC, whatever the school', () => {
    expect(isTicketAdmin({ SUPER_ADMIN: { scope: null } })).toBe(true);
  });

  it('is true for a local admin of the ticket school', () => {
    expect(isTicketAdmin({ ADMIN_LOCAL: { scope: ['school-1'] } })).toBe(true);
  });

  it('is false for a local admin of another school', () => {
    expect(isTicketAdmin({ ADMIN_LOCAL: { scope: ['school-2'] } })).toBe(false);
  });

  it('is false for a user who is not an admin', () => {
    expect(isTicketAdmin({})).toBe(false);
  });
});
