import { TicketApiCode, TicketType } from './ticket';

export type SortOrder = 'ASC' | 'DESC';

export type SortableTicketField =
  | 'id'
  | 'status'
  | 'subject'
  | 'category_label'
  | 'owner'
  | 'modified'
  | 'event_count'
  | 'school_id'
  | 'escalation_date'
  | 'profile';

export type TicketFiltersState = {
  search: string;
  status: TicketApiCode[];
  schools: string[];
  type: TicketType;
  sortBy: SortableTicketField;
  order: SortOrder;
};
