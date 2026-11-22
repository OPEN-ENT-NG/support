import { FormControl, Label, Select } from '@edifice.io/react';
import { useMemo } from 'react';
import { useI18n } from '~/hooks/usei18n';
import { Ticket } from '~/models';
import { useTicketAssignee } from '../hooks/useTicketAssignee';

const NO_ASSIGNEE = 'none';

type TicketAssigneeSelectProps = {
  ticket: Ticket;
};

export function TicketAssigneeSelect({ ticket }: TicketAssigneeSelectProps) {
  const { t } = useI18n();
  const { admins, assign, isPending } = useTicketAssignee(ticket);
  const currentValue = ticket.assignee ?? NO_ASSIGNEE;

  const options = useMemo(() => {
    const adminOptions = admins.map((admin) => ({
      label: admin.username,
      value: admin.id,
    }));
    // An assignee who is no longer a local admin of the school stays shown until someone else is assigned.
    if (
      ticket.assignee &&
      !admins.some((admin) => admin.id === ticket.assignee)
    ) {
      adminOptions.push({
        label: ticket.assignee_name ?? ticket.assignee,
        value: ticket.assignee,
      });
    }
    return [
      { label: t('support.ticket.form.assignee.none'), value: NO_ASSIGNEE },
      ...adminOptions,
    ];
  }, [admins, ticket.assignee, ticket.assignee_name, t]);

  // Edifice's Select calls onValueChange whenever the selectedValue reference changes: keep it stable.
  const selectedValue = useMemo(
    () => options.find((option) => option.value === currentValue),
    [options, currentValue],
  );

  const handleValueChange = (option: string | { value: string }) => {
    const value = typeof option === 'string' ? option : option.value;
    if (value !== currentValue) {
      assign(value === NO_ASSIGNEE ? null : value);
    }
  };

  return (
    <FormControl id="assignee">
      <Label>{t('support.ticket.form.assignee.label')}</Label>
      <Select
        block
        size="md"
        options={options}
        selectedValue={selectedValue}
        placeholderOption={t('support.ticket.form.assignee.label')}
        onValueChange={handleValueChange}
        disabled={isPending}
      />
    </FormControl>
  );
}
