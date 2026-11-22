import { useToast } from '@edifice.io/react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useI18n } from '~/hooks/usei18n';
import { Ticket } from '~/models';
import { updateTicketAssignee } from '~/services';
import { ticketsQueryKeys, useTicketAdmins } from '~/services/queries';

/**
 * Only for the admins of the ticket: the admins route is reserved to them.
 */
export function useTicketAssignee(ticket: Ticket) {
  const { t } = useI18n();
  const toast = useToast();
  const queryClient = useQueryClient();
  const ticketId = String(ticket.id);
  const admins = useTicketAdmins(ticketId, true);

  const mutation = useMutation({
    mutationFn: (assignee: string | null) =>
      updateTicketAssignee(ticket.id, assignee),
    onSuccess: () => {
      toast.success(t('support.ticket.assignee.update.success'));
      // The key prefix also refreshes the ticket's history, which shows the assignment.
      queryClient.invalidateQueries({
        queryKey: ticketsQueryKeys.byId(ticketId),
      });
      queryClient.invalidateQueries({ queryKey: ticketsQueryKeys.lists() });
    },
    onError: (error) => {
      console.error('Error assigning ticket:', error);
      toast.error(t('support.ticket.assignee.update.error'));
    },
  });

  return { admins, assign: mutation.mutate, isPending: mutation.isPending };
}
