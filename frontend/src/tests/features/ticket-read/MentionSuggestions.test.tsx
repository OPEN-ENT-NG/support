import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { MentionSuggestions } from '~/features/ticket-read/components/MentionSuggestions';
import { TicketAdmin } from '~/models';

vi.mock('~/hooks/usei18n', () => ({
  useI18n: () => ({ t: (key: string) => key }),
}));

vi.mock('~/utils/getAvatarURL', () => ({
  getAvatarURL: (userId: string) => `/avatar/${userId}`,
}));

const admins: TicketAdmin[] = [
  { id: 'adml-1', username: 'Hélène MARTIN' },
  { id: 'adml-2', username: 'Paul DURAND' },
];

function renderSuggestions(suggestedAdmins: TicketAdmin[], select = vi.fn()) {
  const container = document.createElement('div');
  document.body.appendChild(container);
  render(
    <MentionSuggestions
      suggestion={{ admins: suggestedAdmins, selectedIndex: 1, select }}
      container={container}
    />,
  );
  return { container, select };
}

describe('MentionSuggestions', () => {
  it('lists the admins in the popup and highlights the selected one', () => {
    const { container } = renderSuggestions(admins);

    const items = screen.getAllByRole('menuitem');
    expect(items.map((item) => item.textContent)).toEqual([
      'Hélène MARTIN',
      'Paul DURAND',
    ]);
    expect(items[0]).not.toHaveClass('selected');
    expect(items[1]).toHaveClass('selected');
    expect(container).toContainElement(items[0]);
  });

  it('inserts the clicked admin', async () => {
    const { select } = renderSuggestions(admins);

    await userEvent.click(
      screen.getByRole('menuitem', { name: 'Hélène MARTIN' }),
    );

    expect(select).toHaveBeenCalledWith(admins[0]);
  });

  it('shows nothing when no admin matches', () => {
    renderSuggestions([]);

    expect(screen.queryByRole('menubar')).not.toBeInTheDocument();
  });
});
