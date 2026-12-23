import { api } from '../../api';
import { shortRef } from './kit';

const ID = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;
/** The registered names of the facilities these references point to. A reference without a name is shown short; a name that cannot be read never stops the document. */
export async function facilityNames(refs: (string | null | undefined)[]): Promise<(ref: string | null | undefined) => string> {
  const ids = [...new Set(refs.map((r) => ID.exec(r ?? '')?.[0].toLowerCase()).filter((x): x is string => !!x))].slice(0, 500);
  const names = ids.length ? await api<Record<string, string>>('POST', '/printed-documents/facility-names', ids).catch(() => ({} as Record<string, string>)) : {};
  return (r) => { const id = ID.exec(r ?? '')?.[0].toLowerCase(); return (id && names[id]) || shortRef(r); };
}
