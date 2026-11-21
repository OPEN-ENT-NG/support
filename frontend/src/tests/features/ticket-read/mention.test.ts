import { describe, expect, it } from 'vitest';
import {
  filterMentionableAdmins,
  getMentionedIds,
} from '~/features/ticket-read/utils/mention';
import { TicketAdmin } from '~/models';

const admins: TicketAdmin[] = [
  { id: 'adml-1', username: 'Hélène MARTIN' },
  { id: 'adml-2', username: 'Paul DURAND' },
];

describe('filterMentionableAdmins', () => {
  it('matches any part of the name, ignoring case and accents', () => {
    expect(filterMentionableAdmins(admins, 'helene')).toEqual([admins[0]]);
    expect(filterMentionableAdmins(admins, 'dur')).toEqual([admins[1]]);
  });

  it('suggests at most 8 admins', () => {
    const manyAdmins = Array.from({ length: 10 }, (_, index) => ({
      id: `adml-${index}`,
      username: `Admin ${index}`,
    }));

    expect(filterMentionableAdmins(manyAdmins, '')).toHaveLength(8);
  });
});

describe('getMentionedIds', () => {
  it('returns the id of each mentioned user once', () => {
    const html =
      '<p>Bonjour <span data-type="mention" data-id="adml-1" data-label="Hélène MARTIN">@Hélène MARTIN</span>' +
      ' et <span data-type="mention" data-id="adml-2" data-label="Paul DURAND">@Paul DURAND</span>,' +
      ' merci <span data-type="mention" data-id="adml-1" data-label="Hélène MARTIN">@Hélène MARTIN</span></p>';

    expect(getMentionedIds(html)).toEqual(['adml-1', 'adml-2']);
  });

  it('ignores the spans that are not mentions', () => {
    expect(
      getMentionedIds('<p><span data-id="adml-1">texte</span></p>'),
    ).toEqual([]);
  });
});
