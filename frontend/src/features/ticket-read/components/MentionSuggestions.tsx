import clsx from 'clsx';
import { createPortal } from 'react-dom';
import { useI18n } from '~/hooks/usei18n';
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
    <div
      className="dropdown-menu show position-static"
      role="listbox"
      aria-label={t('support.ticket.read.comment.mention.list')}
    >
      {suggestion.admins.map((admin, index) => (
        <button
          key={admin.id}
          type="button"
          role="option"
          aria-selected={index === suggestion.selectedIndex}
          className={clsx(
            'dropdown-item',
            index === suggestion.selectedIndex && 'active',
          )}
          // Keeps the focus in the editor, where the mention is inserted.
          onMouseDown={(event) => event.preventDefault()}
          onClick={() => suggestion.select(admin)}
        >
          {admin.username}
        </button>
      ))}
    </div>,
    container,
  );
}
