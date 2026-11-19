import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { TicketsTableRow } from '~/features/tickets-list/components/TicketsTableRow';
import { ticketTableColumns } from '~/features/tickets-list/components/TicketTableColumns';
import { School, Ticket } from '~/models';

vi.mock('~/hooks/usei18n', () => ({
  useI18n: () => ({ t: (key: string) => key }),
}));

const ticket: Ticket = {
  id: 42,
  owner: 'owner-id',
  profile: 'Teacher',
  subject: 'Impossible de se connecter',
  description: '<p>Description</p>',
  created: '2026-11-01T10:00:00.000',
  modified: '2026-11-02T10:00:00.000',
  status: 1,
  school_id: 'school-id',
  escalation_status: 1,
  escalation_date: null,
  event_count: 3,
  locale: 'fr',
  issue_update_date: null,
  category: '1',
  category_label: null,
  owner_name: 'Jean Dupont',
  last_issue_update: null,
  short_desc: 'Description',
  total_results: 1,
};

const school: School = {
  UAI: '0000000A',
  distributions: [],
  exports: null,
  externalId: 'ext-id',
  feederName: null,
  hasApp: null,
  id: 'school-id',
  ignoreMFA: null,
  levelsOfEducation: [],
  manualName: null,
  name: 'Lycée Test',
  parents: [],
  punctualTimetable: null,
  source: 'MANUAL',
  timetable: null,
};

function renderRow(canMultiSelect = false, onSelect = vi.fn()) {
  render(
    <MemoryRouter initialEntries={['/']}>
      <Routes>
        <Route
          path="/"
          element={
            <table>
              <tbody>
                <TicketsTableRow
                  ticket={ticket}
                  school={school}
                  ticketSelectionCallBack={onSelect}
                  ticketSelected={false}
                  canMultiSelect={canMultiSelect}
                />
              </tbody>
            </table>
          }
        />
        <Route path="/tickets/:ticketId" element={<p>Ticket page</p>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('TicketsTableRow', () => {
  it('renders a real link to the ticket in every data cell', () => {
    renderRow();

    const links = screen.getAllByRole('link');
    expect(links).toHaveLength(ticketTableColumns.length);
    links.forEach((link) => {
      expect(link).toHaveAttribute('href', '/tickets/42');
    });
  });

  it('opens the ticket on a simple click', async () => {
    renderRow();

    await userEvent.click(screen.getByText('Jean Dupont'));

    expect(screen.getByText('Ticket page')).toBeInTheDocument();
  });

  it('selects the ticket without navigating when the checkbox is clicked', async () => {
    const onSelect = vi.fn();
    renderRow(true, onSelect);

    const checkbox = screen.getByRole('checkbox');
    expect(checkbox.closest('a')).toBeNull();

    await userEvent.click(checkbox);

    expect(onSelect).toHaveBeenCalledWith(ticket);
    expect(screen.queryByText('Ticket page')).not.toBeInTheDocument();
  });
});
