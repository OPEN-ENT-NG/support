import { useUserScope } from './useUserScope';

/**
 * True for the ADMC and the local admins of the ticket's school:
 * they are the admins who can mention others on the ticket or assign it.
 */
export function useIsTicketAdmin(schoolId: string | undefined): boolean {
  const scope = useUserScope();
  return scope === null || (!!schoolId && scope.includes(schoolId));
}
