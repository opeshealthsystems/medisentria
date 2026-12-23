import { api } from '../api';
import { canonical, sha256 } from './data';
import type { Doc, Registration } from './model';

export type Output = 'PRINT' | 'PDF' | 'CSV' | 'FHIR';
export interface Issued { documentId: string; number: string; kind: string; period: string | null; place: string | null; language: string; checkCode: string; issuedAt: string; withdrawnAt: string | null; outputs: string[] }

const known = new Map<string, Registration>();
/** Tells the server that this content leaves the platform, and by which way. The same content printed and then downloaded keeps one number; the server records each way and checks the permission every time. */
export async function register(doc: Doc, output: Output): Promise<Registration> {
  const contentHash = await sha256(canonical(doc)), before = known.get(contentHash);
  const body = {
    documentId: before?.documentId ?? crypto.randomUUID(), kind: doc.kind, capability: doc.capability, period: doc.period?.start && doc.period.end ? `${doc.period.start}/${doc.period.end}` : null,
    place: doc.personal ? null : doc.place?.slice(0, 120) ?? null, language: doc.lang, contentHash, output,
  };
  const r = await api<Issued>('POST', '/printed-documents', body);
  const reg = { documentId: r.documentId, number: r.number, checkCode: r.checkCode, issuedAt: r.issuedAt };
  known.set(contentHash, reg);
  return reg;
}
export const registered = async (doc: Doc): Promise<Registration | null> => known.get(await sha256(canonical(doc))) ?? null;
