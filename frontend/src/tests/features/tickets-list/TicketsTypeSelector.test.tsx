import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { TicketsTypeSelector } from '~/features/tickets-list/components/TicketsTypeSelector';
import { TicketFiltersState } from '~/models';

const { rights } = vi.hoisted(() => ({ rights: { canAssign: true } }));

vi.mock('~/hooks/usei18n', () => ({
  useI18n: () => ({ t: (key: string) => key }),
}));

vi.mock('~/hooks/useCanAssign', () => ({
  useCanAssign: () => rights.canAssign,
}));

const filters: TicketFiltersState = {
  search: '',
  status: [],
  schools: [],
  type: 'all',
  sortBy: 'modified',
  order: 'DESC',
};

function isSelected(type: string) {
  return screen
    .getByTestId(`segmented-option-${type}`)
    .closest('.ant-segmented-item')
    ?.classList.contains('ant-segmented-item-selected');
}

describe('TicketsTypeSelector', () => {
  beforeEach(() => {
    rights.canAssign = true;
  });

  it('filters the tickets assigned to the current admin', async () => {
    const onChange = vi.fn();
    render(<TicketsTypeSelector filters={filters} onChange={onChange} />);

    await userEvent.click(screen.getByTestId('segmented-option-assigned'));

    expect(onChange).toHaveBeenCalledWith({ ...filters, type: 'assigned' });
  });

  it('hides the assigned filter without the right to assign', () => {
    rights.canAssign = false;
    render(
      <TicketsTypeSelector
        filters={{ ...filters, type: 'assigned' }}
        onChange={vi.fn()}
      />,
    );

    expect(
      screen.queryByTestId('segmented-option-assigned'),
    ).not.toBeInTheDocument();
    expect(isSelected('all')).toBe(true);
  });
});
