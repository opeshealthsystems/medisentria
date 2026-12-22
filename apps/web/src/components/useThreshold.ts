import { api } from '../api';
import { useLoad } from './useLoad';

/** The organisation's small-count threshold in force, for explaining withheld figures. null until known: never guess the number. */
export function useThreshold(): number | null {
  const r = useLoad(() => api<{ smallCountThreshold: number }>('GET', '/settings/visible'));
  return r.data?.smallCountThreshold ?? null;
}
