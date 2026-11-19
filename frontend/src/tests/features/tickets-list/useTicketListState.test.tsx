import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { TicketFiltersState } from '~/models';

const STORAGE_KEY = 'support-tickets-list';
const CURRENT_USER_ID = 'user-1';

const DEFAULT_FILTERS: TicketFiltersState = {
  search: '',
  status: [],
  schools: [],
  type: 'all',
  sortBy: 'modified',
  order: 'DESC',
};

vi.mock('@edifice.io/react', () => ({
  useUser: () => ({ user: { userId: CURRENT_USER_ID } }),
}));

vi.mock('~/services/queries/tickets', () => ({
  useTickets: () => ({ tickets: [], isPending: false }),
  useTicketsPerPage: () => ({ ticketsPerPage: 10, isPending: false }),
}));

vi.mock('~/services/queries/schools', () => ({
  useSchools: () => ({ schools: [], isPending: false }),
}));

function saveInSessionStorage(
  userId: string,
  filters: TicketFiltersState,
  page: number,
) {
  sessionStorage.setItem(
    STORAGE_KEY,
    JSON.stringify({ state: { userId, filters, page }, version: 0 }),
  );
}

// The zustand store reads sessionStorage when its module is first imported,
// so each test imports a fresh copy of the hook.
async function renderTicketListState() {
  vi.resetModules();
  const { useTicketListState } =
    await import('~/features/tickets-list/hooks/useTicketListState');
  return renderHook(() => useTicketListState());
}

describe('useTicketListState', () => {
  beforeEach(() => sessionStorage.clear());
  afterEach(() => vi.restoreAllMocks());

  it('restores the filters and page saved for the current user', async () => {
    const savedFilters: TicketFiltersState = {
      ...DEFAULT_FILTERS,
      search: 'wifi',
      status: [2],
    };
    saveInSessionStorage(CURRENT_USER_ID, savedFilters, 3);

    const { result } = await renderTicketListState();

    expect(result.current.filters).toEqual(savedFilters);
    expect(result.current.page).toBe(3);
  });

  it('ignores the filters saved by another user in the same tab', async () => {
    saveInSessionStorage(
      'another-user',
      { ...DEFAULT_FILTERS, search: 'wifi' },
      3,
    );

    const { result } = await renderTicketListState();

    expect(result.current.filters).toEqual(DEFAULT_FILTERS);
    expect(result.current.page).toBe(1);
  });

  it('saves filter changes in sessionStorage and goes back to page 1', async () => {
    const { result } = await renderTicketListState();
    const newFilters: TicketFiltersState = { ...DEFAULT_FILTERS, status: [1] };

    act(() => result.current.setPage(4));
    act(() => result.current.handleFiltersChange(newFilters));

    expect(result.current.page).toBe(1);
    expect(
      JSON.parse(sessionStorage.getItem(STORAGE_KEY) ?? '{}').state,
    ).toEqual({ userId: CURRENT_USER_ID, filters: newFilters, page: 1 });
  });

  it('toggles the sort order when sorting twice on the same column', async () => {
    const { result } = await renderTicketListState();

    act(() => result.current.handleSort('status'));
    expect(result.current.filters).toMatchObject({
      sortBy: 'status',
      order: 'DESC',
    });

    act(() => result.current.handleSort('status'));
    expect(result.current.filters).toMatchObject({
      sortBy: 'status',
      order: 'ASC',
    });
  });

  it('keeps working in memory when sessionStorage is unavailable', async () => {
    vi.spyOn(window, 'sessionStorage', 'get').mockImplementation(() => {
      throw new DOMException('Access denied', 'SecurityError');
    });
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});

    const { result } = await renderTicketListState();
    act(() => result.current.setPage(2));

    expect(result.current.page).toBe(2);
    expect(warn).toHaveBeenCalled();
  });
});
