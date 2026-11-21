import Mention, { MentionNodeAttrs } from '@tiptap/extension-mention';
import { SuggestionProps } from '@tiptap/suggestion';
import { useMemo, useRef, useState } from 'react';
import { TicketAdmin } from '~/models';
import {
  filterMentionableAdmins,
  MENTION_HTML_ATTRIBUTES,
} from '../utils/mention';

export type MentionSuggestion = {
  admins: TicketAdmin[];
  selectedIndex: number;
  select: (admin: TicketAdmin) => void;
};

type MentionSuggestionProps = SuggestionProps<TicketAdmin, MentionNodeAttrs>;

function createPopupElement() {
  const element = document.createElement('div');
  element.style.zIndex = 'var(--edifice-popover-zindex)';
  return element;
}

/**
 * Mention extension of the comment editor: typing "@" suggests the given admins.
 * React renders the suggestions in `popupElement`, which tiptap keeps under the caret.
 */
export function useCommentMention(admins: TicketAdmin[]) {
  // The editor is created once, so the extension must read the admins loaded after it.
  const adminsRef = useRef(admins);
  adminsRef.current = admins;

  const [suggestion, setSuggestion] = useState<MentionSuggestion | null>(null);
  const suggestionRef = useRef(suggestion);
  suggestionRef.current = suggestion;

  const [popupElement] = useState(createPopupElement);

  const extensions = useMemo(() => {
    let unmountPopup: (() => void) | undefined;

    const show = (props: MentionSuggestionProps) =>
      setSuggestion({
        admins: props.items,
        selectedIndex: 0,
        select: (admin) =>
          props.command({ id: admin.id, label: admin.username }),
      });

    const moveSelection = (step: number) =>
      setSuggestion(
        (current) =>
          current && {
            ...current,
            selectedIndex:
              (current.selectedIndex + step + current.admins.length) %
              current.admins.length,
          },
      );

    const handleKeyDown = (event: KeyboardEvent) => {
      const current = suggestionRef.current;
      if (!current?.admins.length) return false;

      switch (event.key) {
        case 'ArrowDown':
          moveSelection(1);
          return true;
        case 'ArrowUp':
          moveSelection(-1);
          return true;
        case 'Enter':
          current.select(current.admins[current.selectedIndex]);
          return true;
        default:
          return false;
      }
    };

    return [
      Mention.configure({
        HTMLAttributes: MENTION_HTML_ATTRIBUTES,
        suggestion: {
          items: ({ query }) =>
            filterMentionableAdmins(adminsRef.current, query),
          render: () => ({
            onStart: (props: MentionSuggestionProps) => {
              show(props);
              unmountPopup = props.mount(popupElement);
            },
            onUpdate: show,
            onKeyDown: ({ event }) => handleKeyDown(event),
            onExit: () => {
              unmountPopup?.();
              unmountPopup = undefined;
              setSuggestion(null);
            },
          }),
        },
      }),
    ];
  }, [popupElement]);

  return { extensions, suggestion, popupElement };
}
