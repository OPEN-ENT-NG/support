import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { TicketAssigneeSelect } from '~/features/ticket-read/components/TicketAssigneeSelect';
import { Ticket, TicketAdmin } from '~/models';
import { getTicketAdmins, updateTicketAssignee } from '~/services/api';

vi.mock('~/hooks/usei18n', () => ({
  useI18n: () => ({ t: (key: string) => key }),
}));

vi.mock('~/services/api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('~/services/api')>()),
  getTicketAdmins: vi.fn(),
  updateTicketAssignee: vi.fn(),
}));

const TICKET_ID = 42;

const admins: TicketAdmin[] = [
  { id: 'adml-1', username: 'Hélène MARTIN' },
  { id: 'adml-2', username: 'Paul DURAND' },
];

function renderSelect(assignee: Partial<Ticket> = {}) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const ticket = { id: TICKET_ID, ...assignee } as Ticket;
  render(
    <QueryClientProvider client={client}>
      <TicketAssigneeSelect ticket={ticket} />
    </QueryClientProvider>,
  );
}

async function openSelect() {
  await userEvent.click(screen.getByRole('combobox'));
  await waitFor(() => expect(screen.getAllByRole('menuitem')).toHaveLength(3));
}

describe('TicketAssigneeSelect', () => {
  beforeEach(() => {
    vi.mocked(getTicketAdmins).mockResolvedValue(admins);
    vi.mocked(updateTicketAssignee).mockReset().mockResolvedValue(undefined);
  });

  it('shows the assignee and offers "none" then the local admins of the ticket', async () => {
    renderSelect({ assignee: 'adml-2', assignee_name: 'Paul DURAND' });

    expect(screen.getByRole('combobox')).toHaveTextContent('Paul DURAND');
    await openSelect();
    expect(
      screen.getAllByRole('menuitem').map((item) => item.textContent),
    ).toEqual([
      'support.ticket.form.assignee.none',
      'Hélène MARTIN',
      'Paul DURAND',
    ]);
    expect(getTicketAdmins).toHaveBeenCalledWith(String(TICKET_ID));
  });

  it('assigns the ticket to the chosen admin', async () => {
    renderSelect();
    await openSelect();

    await userEvent.click(
      screen.getByRole('menuitem', { name: 'Paul DURAND' }),
    );

    expect(updateTicketAssignee).toHaveBeenCalledWith(TICKET_ID, 'adml-2');
  });

  it('removes the assignment with "none"', async () => {
    renderSelect({ assignee: 'adml-1', assignee_name: 'Hélène MARTIN' });
    await openSelect();

    await userEvent.click(
      screen.getByRole('menuitem', {
        name: 'support.ticket.form.assignee.none',
      }),
    );

    expect(updateTicketAssignee).toHaveBeenCalledWith(TICKET_ID, null);
  });

  it('saves nothing while the ticket is only displayed', async () => {
    renderSelect({ assignee: 'adml-1', assignee_name: 'Hélène MARTIN' });

    await openSelect();

    expect(updateTicketAssignee).not.toHaveBeenCalled();
  });

  it('still shows an assignee who is no longer a local admin of the school', async () => {
    renderSelect({ assignee: 'former-adml', assignee_name: 'Ancien ADML' });

    await userEvent.click(screen.getByRole('combobox'));

    await waitFor(() =>
      expect(screen.getAllByRole('menuitem')).toHaveLength(4),
    );
    expect(screen.getByRole('menuitem', { name: 'Ancien ADML' })).toBeVisible();
    expect(updateTicketAssignee).not.toHaveBeenCalled();
  });
});
