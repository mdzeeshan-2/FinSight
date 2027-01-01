import { useRef } from 'react';

/**
 * Gives a submission a stable key until it succeeds, so pressing the button again after a lost
 * connection replays the same operation instead of moving money twice.
 */
export function useIdempotencyKey() {
  const pending = useRef<{ payload: string; key: string } | null>(null);

  return {
    keyFor(payload: object): string {
      const serialized = JSON.stringify(payload);
      if (pending.current?.payload !== serialized) {
        pending.current = { payload: serialized, key: crypto.randomUUID() };
      }
      return pending.current.key;
    },
    clear() {
      pending.current = null;
    },
  };
}
