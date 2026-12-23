/** Reads and checks a vaccination certificate in the browser. Nothing is sent anywhere: the only input besides the QR text is the public list of keys and cancelled fingerprints. */
/** test: this key only ever signed tests. The issuer is stated for live keys. */
export interface TrustedKey { keyId: string; publicKey: string; test?: boolean; issuerNameEn?: string | null; issuerNameFr?: string | null }
export interface Trust { configured: boolean; test: boolean; asOf: string; keys: TrustedKey[]; cancelled: string[]; institutions: { code: string; name: string }[]; products: { productId: string; name: string; manufacturer: string }[] }
export interface Reading { name: string; birthDate: string; sex: string | null; nationality: string | null; documentNumber: string | null; guardian: string | null; productId: string; disease: string | null; product: string | null; manufacturer: string | null;
  givenOn: string; clinician: string | null; institutionCode: string | null; institution: string | null; batch: string; validFrom: string | null; validTo: string | null; signatureEnds: string; test: boolean; issuerNameEn: string | null; issuerNameFr: string | null; issuerCountry: string | null }
export type Verdict = 'VALID' | 'NOT_YET_VALID' | 'EXPIRED' | 'RENEW' | 'CANCELLED' | 'NOT_GENUINE' | 'NOT_A_CERTIFICATE';
export interface Result { verdict: Verdict; reading: Reading | null; fingerprint: string | null }

const ALPHABET = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:';
type Cbor = number | string | Uint8Array | Cbor[] | Map<number | string, Cbor> | null;
const MAX_TEXT = 4000, MAX_BYTES = 20_000;

export function base45(text: string): Uint8Array {
  const out: number[] = [];
  for (let i = 0; i < text.length; i += 3) {
    const part = [...text.slice(i, i + 3)].map((c) => ALPHABET.indexOf(c));
    if (part.length < 2 || part.some((n) => n < 0)) throw new Error('base45');
    const n = part[0] + part[1] * 45 + (part[2] ?? 0) * 2025;
    if (n > (part.length === 3 ? 0xffff : 0xff)) throw new Error('base45');
    if (part.length === 3) out.push(n >> 8);
    out.push(n & 0xff);
  }
  return Uint8Array.from(out);
}

async function inflate(bytes: Uint8Array): Promise<Uint8Array> {
  const reader = new Blob([bytes as BlobPart]).stream().pipeThrough(new DecompressionStream('deflate')).getReader();
  const parts: Uint8Array[] = []; let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.length; if (size > MAX_BYTES) { await reader.cancel(); throw new Error('too large'); }
    parts.push(value);
  }
  const all = new Uint8Array(size); let at = 0;
  for (const p of parts) { all.set(p, at); at += p.length; }
  return all;
}

export function cbor(bytes: Uint8Array): Cbor {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength); let at = 0;
  const count = (x: number): number => {
    if (x < 24) return x;
    if (x === 24) return view.getUint8(at++);
    if (x === 25) { at += 2; return view.getUint16(at - 2); }
    if (x === 26) { at += 4; return view.getUint32(at - 4); }
    if (x === 27) { at += 8; return Number(view.getBigUint64(at - 8)); }
    throw new Error('cbor');
  };
  const read = (depth: number): Cbor => {
    if (depth > 12) throw new Error('cbor');
    const head = view.getUint8(at++), major = head >> 5;
    if (major === 7) { if (head === 0xf6) return null; throw new Error('cbor'); }
    const n = count(head & 31);
    if (major === 0) return n;
    if (major === 1) return -1 - n;
    if (major === 2 || major === 3) { if (at + n > bytes.length) throw new Error('cbor'); const v = bytes.slice(at, at + n); at += n; return major === 2 ? v : new TextDecoder('utf-8', { fatal: true }).decode(v); }
    if (n > 1000) throw new Error('cbor');
    if (major === 4) return Array.from({ length: n }, () => read(depth + 1));
    if (major === 5) { const m = new Map<number | string, Cbor>(); for (let i = 0; i < n; i++) { const k = read(depth + 1); if (typeof k !== 'number' && typeof k !== 'string') throw new Error('cbor'); m.set(k, read(depth + 1)); } return m; }
    return read(depth + 1); // a tag
  };
  const v = read(0);
  if (at !== bytes.length) throw new Error('cbor');
  return v;
}

const hex = (b: Uint8Array) => [...b].map((x) => x.toString(16).padStart(2, '0')).join('');
const fromBase64 = (s: string) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
export async function fingerprintOf(text: string): Promise<string> { return hex(new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text)))); }

function byteString(b: Uint8Array): number[] { const n = b.length; return [...(n < 24 ? [0x40 | n] : n < 256 ? [0x58, n] : [0x59, n >> 8, n & 255]), ...b]; }
const text = (m: Map<number | string, Cbor>, k: string) => { const v = m.get(k); return typeof v === 'string' ? v : null; };
const isMap = (v: Cbor | undefined): v is Map<number | string, Cbor> => v instanceof Map;

/** Codes ISO 3166 leaves free for private use, "XX" among them: no country ever has one. */
const NO_COUNTRY = /^(AA|Q[M-Z]|X[A-Z]|ZZ)$/;
/** The country a certificate says it was issued by, read from its signed content; null for a test. This alone tells a test from a live certificate: the server's word is not asked. */
export const signedCountry = (iss: unknown): string | null => (typeof iss === 'string' && /^[A-Z]{2}$/.test(iss) && !NO_COUNTRY.test(iss) ? iss : null);

/** today as yyyy-mm-dd on the checker's own clock. */
export const localDay = (d = new Date()) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

export async function check(raw: string, trust: Trust, now = new Date()): Promise<Result> {
  const qr = raw.trim();
  if (!qr.startsWith('HC1:') || qr.length > MAX_TEXT) return { verdict: 'NOT_A_CERTIFICATE', reading: null, fingerprint: null };
  const no: Result = { verdict: 'NOT_GENUINE', reading: null, fingerprint: null };
  try {
    const cose = cbor(await inflate(base45(qr.slice(4))));
    if (!Array.isArray(cose) || cose.length !== 4) return no;
    const [guarded, , payload, signature] = cose;
    if (!(guarded instanceof Uint8Array) || !(payload instanceof Uint8Array) || !(signature instanceof Uint8Array)) return no;
    const header = cbor(guarded);
    if (!isMap(header) || header.get(1) !== -7) return no; // only ES256
    const kid = header.get(4);
    const keys = trust.keys.filter((k) => kid instanceof Uint8Array && k.keyId === hex(kid));
    const signed = Uint8Array.from([0x84, 0x6a, ...new TextEncoder().encode('Signature1'), ...byteString(guarded), 0x40, ...byteString(payload)]);
    let by: TrustedKey | null = null;
    for (const k of keys) {
      const key = await crypto.subtle.importKey('spki', fromBase64(k.publicKey) as BufferSource, { name: 'ECDSA', namedCurve: 'P-256' }, false, ['verify']);
      if (await crypto.subtle.verify({ name: 'ECDSA', hash: 'SHA-256' }, key, signature as BufferSource, signed as BufferSource)) by = k;
    }
    if (!by) return no;
    const claims = cbor(payload); if (!isMap(claims)) return no;
    const country = signedCountry(claims.get(1));
    if (country && (by.test ?? trust.test ?? true)) return no; // a key for tests can never make a live certificate, whatever the content says
    const hcert = claims.get(-260); if (!isMap(hcert)) return no;
    const [kind, body] = [...hcert.entries()][0] ?? []; if (typeof kind !== 'number' || !isMap(body)) return no;
    const list = body.get('v'); const v = Array.isArray(list) ? list[0] : undefined; if (!isMap(v)) return no;
    const productId = text(v, 'vp') ?? '', code = text(v, 'is'), known = trust.products.find((p) => p.productId === productId), ends = Number(claims.get(4) ?? 0);
    const reading: Reading = { name: text(body, 'n') ?? '', birthDate: text(body, 'dob') ?? '', sex: text(body, 's'), nationality: text(body, 'ntl'), documentNumber: text(body, 'nid'), guardian: text(body, 'gn'), productId,
      disease: known?.name.split('|')[0] ?? null, product: known?.name.split('|').slice(1).join('|') ?? null, manufacturer: known?.manufacturer ?? null, givenOn: text(v, 'dt') ?? '', clinician: text(v, 'cn'), institutionCode: code,
      institution: trust.institutions.find((x) => x.code === code)?.name ?? null, batch: text(v, 'bo') ?? '', validFrom: text(v, 'vls'), validTo: text(v, 'vle'), signatureEnds: new Date(ends * 1000).toISOString(), test: !country,
      issuerNameEn: country ? by.issuerNameEn ?? null : null, issuerNameFr: country ? by.issuerNameFr ?? null : null, issuerCountry: country };
    const fingerprint = await fingerprintOf(qr), today = localDay(now);
    const verdict: Verdict = trust.cancelled.includes(fingerprint.slice(0, 32)) ? 'CANCELLED' : reading.validTo && today > reading.validTo ? 'EXPIRED' : now.getTime() >= ends * 1000 ? 'RENEW' : reading.validFrom && today < reading.validFrom ? 'NOT_YET_VALID' : 'VALID';
    return { verdict, reading, fingerprint };
  } catch { return no; }
}

export const NUMBER = /^VC-[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}$/;
/** What a scanned code holds: a certificate, a certificate number (our own small code), or neither. */
export function scanned(value: string): { certificate: string } | { number: string } | null {
  const v = value.trim();
  if (v.startsWith('HC1:')) return { certificate: v };
  const n = /#n=([A-Za-z0-9-]+)$/.exec(v)?.[1]?.toUpperCase();
  return n && NUMBER.test(n) ? { number: n } : null;
}
