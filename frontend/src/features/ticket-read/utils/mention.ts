import Mention from '@tiptap/extension-mention';
import { TicketAdmin } from '~/models';

const MAX_MENTION_SUGGESTIONS = 8;

export const MENTION_HTML_ATTRIBUTES = { class: 'text-primary fw-bold' };

/** Displays the mentions of published comments. */
export const MENTION_READ_EXTENSIONS = [
  Mention.configure({ HTMLAttributes: MENTION_HTML_ATTRIBUTES }),
];

// Case and accent insensitive, so that "@helene" finds "Hélène".
function normalize(text: string) {
  return text
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .toLowerCase();
}

export function filterMentionableAdmins(
  admins: TicketAdmin[],
  query: string,
): TicketAdmin[] {
  const search = normalize(query);
  return admins
    .filter((admin) => normalize(admin.username).includes(search))
    .slice(0, MAX_MENTION_SUGGESTIONS);
}

/** Ids of the users mentioned in the comment HTML, without duplicates. */
export function getMentionedIds(html: string): string[] {
  const document = new DOMParser().parseFromString(html, 'text/html');
  const ids = Array.from(
    document.querySelectorAll<HTMLElement>('span[data-type="mention"]'),
    (mention) => mention.dataset.id,
  );
  return [...new Set(ids)].filter((id): id is string => !!id);
}
