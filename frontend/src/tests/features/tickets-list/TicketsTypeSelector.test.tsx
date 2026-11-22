import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { TicketsTypeSelector } from '~/features/tickets-list/components/TicketsTypeSelector';
import { TicketFiltersState } from '~/models';

vi.mock('~/hooks/usei18n', () => ({
  useI18n: () => ({ t: (key: string) => key }),
}));

const filters: TicketFiltersState = {
  search: '',
  status: [],
  schools: [],
  type: 'all',
  sortBy: 'modified',
  order: 'DESC',
};

describe('TicketsTypeSelector', () => {
  it('filters the tickets assigned to the current admin', async () => {
    const onChange = vi.fn();
    render(<TicketsTypeSelector filters={filters} onChange={onChange} />);

    await userEvent.click(screen.getByTestId('segmented-option-assigned'));

    expect(onChange).toHaveBeenCalledWith({ ...filters, type: 'assigned' });
  });
});
