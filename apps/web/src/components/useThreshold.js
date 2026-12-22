import { api } from '../api';
import { useLoad } from './useLoad';
/** The organisation's small-count threshold in force, for explaining withheld figures. null until known: never guess the number. */
export function useThreshold() {
    const r = useLoad(() => api('GET', '/settings/visible'));
    return r.data?.smallCountThreshold ?? null;
}
