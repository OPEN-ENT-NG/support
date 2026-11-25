import { Avatar, Menu } from '@edifice.io/react';
import { createPortal } from 'react-dom';
import { useI18n } from '~/hooks/usei18n';
import { getAvatarURL } from '~/utils/getAvatarURL';
import { MentionSuggestion } from '../hooks/useCommentMention';

type MentionSuggestionsProps = {
  suggestion: MentionSuggestion | null;
  container: HTMLElement;
};

export function MentionSuggestions({
  suggestion,
  container,
}: MentionSuggestionsProps) {
  const { t } = useI18n();

  if (!suggestion?.admins.length) return null;

  return createPortal(
    // Keeps the focus in the editor, which handles the arrow keys and inserts the mention.
    <div
      className="bg-white border rounded shadow p-8"
      onMouseDown={(event) => event.preventDefault()}
    >
      <Menu label={t('support.ticket.read.comment.mention.list')}>
        {suggestion.admins.map((admin, index) => (
          <Menu.Item key={admin.id}>
            <Menu.Button
              selected={index === suggestion.selectedIndex}
              leftIcon={
                <Avatar
                  alt=""
                  src={getAvatarURL(admin.id)}
                  size="xs"
                  variant="circle"
                />
              }
              onClick={() => suggestion.select(admin)}
            >
              {admin.username}
            </Menu.Button>
          </Menu.Item>
        ))}
      </Menu>
    </div>,
    container,
  );
}
