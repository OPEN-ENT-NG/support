import { MentionNodeAttrs, MentionOptions } from '@tiptap/extension-mention';
import { SuggestionProps } from '@tiptap/suggestion';
import { act, renderHook } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { useCommentMention } from '~/features/ticket-read/hooks/useCommentMention';
import { TicketAdmin } from '~/models';

const admins: TicketAdmin[] = [
  { id: 'adml-1', username: 'Hélène MARTIN' },
  { id: 'adml-2', username: 'Paul DURAND' },
];

type ItemsProps = Parameters<
  NonNullable<MentionOptions['suggestion']['items']>
>[0];

function renderMention(initialAdmins = admins) {
  const hook = renderHook(({ list }) => useCommentMention(list), {
    initialProps: { list: initialAdmins },
  });
  const { suggestion } = hook.result.current.extensions[0]
    .options as MentionOptions;
  const renderer = suggestion.render!();
  const unmountPopup = vi.fn();
  const props = {
    items: initialAdmins,
    command: vi.fn(),
    mount: vi.fn(() => unmountPopup),
  };
  const start = () =>
    act(() =>
      renderer.onStart!(
        props as unknown as SuggestionProps<TicketAdmin, MentionNodeAttrs>,
      ),
    );
  const pressKey = (key: string) => {
    let handled = false;
    act(() => {
      handled = renderer.onKeyDown!({
        event: new KeyboardEvent('keydown', { key }),
      } as Parameters<NonNullable<typeof renderer.onKeyDown>>[0]);
    });
    return handled;
  };
  const items = (query: string) =>
    suggestion.items!({ query } as ItemsProps) as TicketAdmin[];

  return { hook, renderer, props, unmountPopup, start, pressKey, items };
}

describe('useCommentMention', () => {
  it('suggests the admins matching the query, including those loaded after the editor', () => {
    const { hook, items } = renderMention([]);
    expect(items('')).toEqual([]);

    hook.rerender({ list: admins });

    expect(items('paul')).toEqual([admins[1]]);
  });

  it('shows the suggestions in the popup positioned by tiptap', () => {
    const { hook, props, start } = renderMention();

    start();

    expect(props.mount).toHaveBeenCalledWith(hook.result.current.popupElement);
    expect(hook.result.current.suggestion).toMatchObject({
      admins,
      selectedIndex: 0,
    });
  });

  it('moves the selection with the arrow keys and inserts the selected admin with Enter', () => {
    const { hook, props, start, pressKey } = renderMention();
    start();

    expect(pressKey('ArrowDown')).toBe(true);
    expect(hook.result.current.suggestion?.selectedIndex).toBe(1);
    expect(pressKey('ArrowDown')).toBe(true);
    expect(hook.result.current.suggestion?.selectedIndex).toBe(0);
    expect(pressKey('ArrowUp')).toBe(true);
    expect(hook.result.current.suggestion?.selectedIndex).toBe(1);

    expect(pressKey('Enter')).toBe(true);
    expect(props.command).toHaveBeenCalledWith({
      id: 'adml-2',
      label: 'Paul DURAND',
    });
  });

  it('lets the editor handle the keys when no admin matches', () => {
    const { renderer, props, pressKey } = renderMention();
    act(() =>
      renderer.onStart!({ ...props, items: [] } as unknown as SuggestionProps<
        TicketAdmin,
        MentionNodeAttrs
      >),
    );

    expect(pressKey('Enter')).toBe(false);
  });

  it('removes the popup when the suggestion ends', () => {
    const { hook, renderer, unmountPopup, start } = renderMention();
    start();

    act(() =>
      renderer.onExit!(
        {} as unknown as SuggestionProps<TicketAdmin, MentionNodeAttrs>,
      ),
    );

    expect(unmountPopup).toHaveBeenCalled();
    expect(hook.result.current.suggestion).toBeNull();
  });
});
