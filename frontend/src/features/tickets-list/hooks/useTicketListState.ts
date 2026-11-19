import { useUser } from '@edifice.io/react';
import { useCallback } from 'react';
import { SortableTicketField, TicketFiltersState } from '~/models';
import { useSchools } from '~/services/queries/schools';
import { useTickets, useTicketsPerPage } from '~/services/queries/tickets';
import {
  DEFAULT_TICKET_FILTERS,
  useTicketListStore,
} from './useTicketListStore';

export function useTicketListState() {
  const { user } = useUser();
  const userId = user?.userId ?? null;
  const sessionUserId = useTicketListStore((state) => state.userId);
  const sessionFilters = useTicketListStore((state) => state.filters);
  const sessionPage = useTicketListStore((state) => state.page);
  const saveSession = useTicketListStore((state) => state.saveSession);

  // The tab may have been used by another account before: ignore its filters.
  const isOwnSession = sessionUserId === userId;
  const filters = isOwnSession ? sessionFilters : DEFAULT_TICKET_FILTERS;
  const page = isOwnSession ? sessionPage : 1;

  const { tickets, isPending: ticketsPending } = useTickets(
    page,
    filters.status,
    filters.type,
    filters.schools,
    filters.search,
    filters.sortBy,
    filters.order,
  );
  const { schools, isPending: schoolsPending } = useSchools();
  const { ticketsPerPage, isPending: ticketsPerPagePending } =
    useTicketsPerPage();

  const totalResults = tickets[0]?.total_results ?? 0;
  const isPending = ticketsPending || schoolsPending || ticketsPerPagePending;
  const isTableEmpty =
    !isPending && (!tickets || tickets.length === 0 || schools.length === 0);

  const setPage = useCallback(
    (newPage: number) => saveSession({ userId, filters, page: newPage }),
    [saveSession, userId, filters],
  );

  const handleSort = useCallback(
    (field: SortableTicketField) => {
      saveSession({
        userId,
        page: 1,
        filters: {
          ...filters,
          sortBy: field,
          order:
            filters.sortBy === field && filters.order === 'DESC'
              ? 'ASC'
              : 'DESC',
        },
      });
    },
    [saveSession, userId, filters],
  );

  const handleFiltersChange = useCallback(
    (newFilters: TicketFiltersState) =>
      saveSession({ userId, filters: newFilters, page: 1 }),
    [saveSession, userId],
  );

  return {
    filters,
    page,
    setPage,
    tickets,
    schools,
    ticketsPerPage,
    totalResults,
    isPending,
    isTableEmpty,
    handleSort,
    handleFiltersChange,
  };
}
