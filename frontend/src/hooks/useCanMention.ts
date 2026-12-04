import { useHasWorkflow } from '@edifice.io/react';

export function useCanMention(): boolean {
  return (
    useHasWorkflow(
      'net.atos.entng.support.controllers.FakeRight|mentionInComment',
    ) === true
  );
}
