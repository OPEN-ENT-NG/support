import { create } from 'zustand';
import { createJSONStorage, persist } from 'zustand/middleware';
import { TicketFiltersState } from '~/models';

export const DEFAULT_TICKET_FILTERS: TicketFiltersState = {
  search: '',
  status: [],
  schools: [],
  type: 'all',
  sortBy: 'modified',
  order: 'DESC',
};

export const TICKET_LIST_STORAGE_KEY = 'support-tickets-list';

export type TicketListSession = {
  userId: string | null;
  filters: TicketFiltersState;
  page: number;
};

type TicketListStore = TicketListSession & {
  saveSession: (session: TicketListSession) => void;
};

export const useTicketListStore = create<TicketListStore>()(
  persist(
    (set) => ({
      userId: null,
      filters: DEFAULT_TICKET_FILTERS,
      page: 1,
      saveSession: (session) => set(session),
    }),
    {
      name: TICKET_LIST_STORAGE_KEY,
      // When sessionStorage is unavailable, zustand keeps the state in memory only.
      storage: createJSONStorage(() => sessionStorage),
      partialize: ({ userId, filters, page }) => ({ userId, filters, page }),
    },
  ),
);
