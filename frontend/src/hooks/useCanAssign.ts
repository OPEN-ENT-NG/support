import { useHasWorkflow } from '@edifice.io/react';

export function useCanAssign(): boolean {
  return (
    useHasWorkflow(
      'net.atos.entng.support.controllers.FakeRight|assignTicket',
    ) === true
  );
}
