import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getTickets } from '~/services/api';

const { post } = vi.hoisted(() => ({ post: vi.fn() }));

vi.mock('@edifice.io/client', () => ({
  odeServices: { http: () => ({ post }) },
}));

function sentBody() {
  return post.mock.lastCall?.[1];
}

describe('getTickets', () => {
  beforeEach(() => post.mockReset());

  it('asks for the tickets assigned to the current admin', () => {
    getTickets(1, [], 'assigned', []);

    expect(post).toHaveBeenCalledWith('/support/tickets', expect.anything());
    expect(sentBody().assignedToMe).toBe(true);
    expect(sentBody().applicant).toBeUndefined();
  });

  it('does not filter on the assignee for the other types', () => {
    getTickets(1, [], 'mine', []);

    expect(sentBody().applicant).toBe('ME');
    expect(sentBody().assignedToMe).toBeUndefined();
  });
});
