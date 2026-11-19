import { Checkbox, Table } from '@edifice.io/react';
import { memo } from 'react';
import { Link } from 'react-router-dom';
import { School, Ticket } from '~/models';
import { ticketTableColumns } from './TicketTableColumns';

type TicketRowProps = {
  ticket: Ticket;
  school: School;
  ticketSelectionCallBack: (ticket: Ticket) => void;
  ticketSelected: boolean;
  canMultiSelect: boolean;
};

const TicketsTableRow = memo(function TicketsTableRow({
  ticket,
  school,
  ticketSelectionCallBack,
  ticketSelected,
  canMultiSelect,
}: TicketRowProps) {
  const ticketPath = `/tickets/${ticket.id}`;

  return (
    <Table.Tr>
      {canMultiSelect && (
        <Table.Td>
          <Checkbox
            onChange={() => ticketSelectionCallBack(ticket)}
            checked={ticketSelected}
          />
        </Table.Td>
      )}
      {ticketTableColumns.map((column) => (
        <Table.Td key={column.id} className="position-relative">
          {/* stretched-link keeps the whole cell clickable, padding included */}
          <Link
            to={ticketPath}
            className="d-block stretched-link text-reset text-decoration-none"
            style={{ width: column.width }}
          >
            {column.cell ? column.cell(ticket, school) : ticket[column.id]}
          </Link>
        </Table.Td>
      ))}
    </Table.Tr>
  );
});

export { TicketsTableRow };
