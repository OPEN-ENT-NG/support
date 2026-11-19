import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { TicketsFilters } from '~/features/tickets-list/components/TicketsFilters';
import { TicketFiltersState } from '~/models';

vi.mock('~/hooks/usei18n', () => ({
  useI18n: () => ({ t: (key: string) => key }),
}));

const filters: TicketFiltersState = {
  search: 'wifi',
  status: [],
  schools: [],
  type: 'all',
  sortBy: 'modified',
  order: 'DESC',
};

function renderFilters(onChange = vi.fn()) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  render(
    <QueryClientProvider client={client}>
      <TicketsFilters filters={filters} schools={[]} onChange={onChange} />
    </QueryClientProvider>,
  );
  return onChange;
}

describe('TicketsFilters', () => {
  it('does not notify a change on mount, so the restored page is kept', () => {
    const onChange = renderFilters();

    expect(screen.getByTestId('search-bar')).toHaveValue('wifi');
    expect(onChange).not.toHaveBeenCalled();
  });

  it('notifies the new search once the user has typed', async () => {
    const onChange = renderFilters();

    await userEvent.type(screen.getByTestId('search-bar'), ' 5G');

    await waitFor(() =>
      expect(onChange).toHaveBeenCalledWith({ ...filters, search: 'wifi 5G' }),
    );
  });
});
