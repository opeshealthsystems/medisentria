import type { Schema } from './types';

/**
 * Builds synthetic values for a response shape. Everything is deterministic: the same collection, row number and field always give the
 * same value, so a list row, its record page and a report agree. Names are obviously fake, emails use the reserved example.test domain.
 */
export interface Ctx { collection: string; i: number; hints: Record<string, string[]>; lang: 'en' | 'fr'; empty: boolean }

export function hash(s: string): number {
  let h = 2166136261;
  for (let k = 0; k < s.length; k++) { h ^= s.charCodeAt(k); h = Math.imul(h, 16777619); }
  return (h >>> 0);
}
const pad = (n: number) => String(n).padStart(2, '0');
const GIVEN = ['Demo-Amina', 'Demo-Kofi', 'Demo-Lena', 'Demo-Tariq', 'Demo-Noa', 'Demo-Ravi', 'Demo-Zuri', 'Demo-Idris'];
const FAMILY = ['Sample', 'Example', 'Fictional', 'Placeholder', 'Specimen', 'Testcase'];
const TEXT = {
  en: ['Synthetic demo text. No real person or event.', 'Example entry created for the demonstration only.', 'Placeholder note: nothing here is real data.'],
  fr: ['Texte de démonstration synthétique. Aucune personne ni événement réel.', 'Entrée d’exemple créée pour la démonstration uniquement.', 'Note fictive : rien ici n’est une donnée réelle.'],
};
const GENERIC: Record<string, string[]> = {
  status: ['ACTIVE', 'PENDING', 'APPROVED', 'REJECTED', 'CLOSED'], state: ['ACTIVE', 'PENDING', 'APPROVED', 'REJECTED', 'CLOSED'],
  kind: ['ROUTINE', 'URGENT', 'FOLLOW_UP'], type: ['STANDARD', 'SPECIAL', 'REVIEW'], category: ['GENERAL', 'CLINICAL', 'ADMINISTRATIVE'],
  outcome: ['COMPLETED', 'PARTIAL', 'NOT_DONE'], decision: ['APPROVE', 'REJECT'], severity: ['LOW', 'MODERATE', 'HIGH'], priority: ['LOW', 'NORMAL', 'HIGH'],
  gender: ['female', 'male', 'other', 'unknown'], channel: ['EMAIL', 'SMS', 'PORTAL'], mode: ['MANUAL', 'AUTOMATIC'], level: ['FACILITY', 'DISTRICT', 'REGION'],
  classification: ['NORMAL', 'MODERATE', 'SEVERE'], verification: ['VERIFIED', 'UNVERIFIED'], method: ['MANUAL', 'DEVICE'], scope: ['FACILITY', 'DISTRICT', 'NATIONAL'],
};
const BAD = /REJECT|FAIL|OVERDUE|BREACH|SUSPEND|EXPIRE|ERROR|CANCEL|DENIED|REVOKED/;

function pick<T>(a: T[], n: number): T { return a[Math.abs(n) % a.length]; }
function noun(collection: string): string {
  const seg = collection.split('/').filter((x) => x && !x.startsWith(':')).pop() ?? 'record';
  const w = seg.replace(/-/g, ' ').replace(/ies$/, 'y').replace(/s$/, '');
  return w.replace(/\b\w/g, (c) => c.toUpperCase());
}
function dayOffset(ctx: Ctx, h: number): number { return ctx.i * 3 + (h % 5) + 1; }
const isoDay = (back: number) => new Date(Date.now() - back * 86400000).toISOString().slice(0, 10);
const isoTime = (back: number, h: number) => new Date(Date.now() - back * 86400000 - (h % 80000) * 1000).toISOString();

function hintFor(name: string, ctx: Ctx): string[] | null {
  const l = name.toLowerCase();
  for (const [k, v] of Object.entries(ctx.hints)) if (l === k || l.endsWith(k) || (k.length > 3 && k.endsWith(l) && l.length > 3)) return v;
  for (const k of Object.keys(GENERIC)) if (l === k || l.endsWith(k)) return GENERIC[k];
  return null;
}

function str(name: string, ctx: Ctx, h: number): string {
  const l = name.toLowerCase();
  const i = ctx.i;
  if (/email/.test(l)) return `demo.user${pad((h % 9) + 1)}@example.test`;
  if (/phone|msisdn/.test(l)) return '+000 555 0100';
  if (/familyname|lastname|surname/.test(l)) return pick(FAMILY, i + h);
  if (/givenname|firstname/.test(l)) return pick(GIVEN, i + h);
  if (/(^|[a-z])(url|uri|href)$/.test(l) || l === 'link') return `https://demo.example.test/${noun(ctx.collection).toLowerCase().replace(/ /g, '-')}`;
  if (/^ip(address)?$/.test(l)) return `192.0.2.${(h % 200) + 1}`;
  if (/(At|Time|Timestamp|Watermark)$/.test(name) || /^(asof|generatedat|watermark)$/.test(l)) return isoTime(dayOffset(ctx, h), h);
  if (/(On|Date|Day|Start|End|Since|Until|Expiry)$/.test(name) || /^(from|to|start|end|since|until|birthdate|dob)$/.test(l)) return isoDay(dayOffset(ctx, h));
  if (/^period$|^month$|^reportingperiod$/.test(l)) return isoDay(40).slice(0, 7);
  if (/(^|[a-z])(actor|owner|assignee|reviewer|requester|approver|steward|officer|author|submitter|proposer|decider|recipient|clinician|user|subject)$/.test(l) || /by$/.test(l)) return `demo.user${pad((h % 6) + 1)}@example.test`;
  if (/facility/.test(l) && /name|label|title/.test(l)) return `Demo Facility ${pad((i % 12) + 1)}`;
  if (/(area|region|district)(code|ref|id)?$/.test(l) && !/name/.test(l)) return `DEMO-AREA-${pad((i % 5) + 1)}`;
  if (/(area|region|district|organisation|org|tenant).*name|^(area|region|district)$/.test(l)) return `Demo ${/district/.test(l) ? 'District' : 'Region'} ${pad((i % 5) + 1)}`;
  if (/facility(id|ref|code)$/.test(l)) return `demo-facility-${pad((i % 12) + 1)}`;
  const hint = (/status|state|kind|type|category|outcome|decision|severity|priority|gender|channel|mode|level|classification|verification|method|scope/.test(l)) ? hintFor(name, ctx) : null;
  if (hint) return pick(hint, i);
  if (/(^|[a-z])id$|ref$|key$|uuid|^seq/.test(l) || l === 'id') {
    const base = l === 'id' ? noun(ctx.collection).toLowerCase().replace(/ /g, '-') : l.replace(/(id|ref|key)$/, '') || 'item';
    return `demo-${base.replace(/[^a-z0-9]/g, '')}-${pad(i + 1)}`;
  }
  if (/name|title|label|display|heading/.test(l)) return `Demo ${noun(ctx.collection)} ${pad(i + 1)}`;
  if (/note|comment|reason|description|summary|narrative|text|message|body|detail|remark|explanation|justification|rationale|instruction/.test(l)) return pick(TEXT[ctx.lang], i + h);
  if (/percent/.test(l)) return `${40 + (h % 55)}.${h % 10}`;
  if (/version/.test(l)) return `v1.${i % 4}`;
  if (/unit/.test(l)) return pick(['kg', 'cm', 'mm'], i);
  if (/currency/.test(l)) return 'USD';
  if (/lang|locale/.test(l)) return ctx.lang;
  if (/code|system/.test(l)) return `DEMO_CODE_${(i % 6) + 1}`;
  const generic = hintFor(name, ctx);
  if (generic && /status|state/.test(l)) return pick(generic, i);
  return `Demo value ${pad(i + 1)}`;
}

function num(name: string, ctx: Ctx, h: number): number {
  const l = name.toLowerCase();
  if (ctx.empty) return 0;
  if (/percent|rate|ratio|score|coverage|completeness|proportion|share/.test(l)) return Math.round((35 + (h % 62) + (h % 10) / 10) * 10) / 10;
  if (/year/.test(l)) return 2026;
  if (/month$/.test(l)) return (h % 12) + 1;
  if (/^(lat|latitude)/.test(l)) return Math.round((0.3 + (h % 100) / 100) * 1e4) / 1e4;
  if (/^(lon|lng|longitude)/.test(l)) return Math.round((32 + (h % 100) / 100) * 1e4) / 1e4;
  if (/overdue|unverified|rejected|failed|pending|open|breach|late|error|duplicate|suppressed/.test(l)) return h % 5;
  if (/age|months|days|weeks|hours/.test(l)) return 1 + (h % 59);
  if (/threshold|limit|max|min|size|capacity/.test(l)) return 5 + (h % 20);
  if (/seq|number$|version|revision|line/.test(l)) return ctx.i + 1;
  if (/measurement|value|amount|quantity|stock|balance/.test(l)) return Math.round((2 + (h % 400) / 10) * 10) / 10;
  return 3 + (h % 38);
}

const BIG = /^(items|rows|results|records|batches|entries|data|people|units|versions|series|points|cells|positions|grants|queue)$/;

export function gen(schema: Schema, ctx: Ctx, name = '', path = '', rootObject = false): unknown {
  const h = hash(`${ctx.collection}|${ctx.i}|${path}${name}`);
  if (schema.n && !ctx.empty && ctx.i >= 2 && h % 5 === 0) return null;
  switch (schema.t) {
    case 'e': return schema.v![ctx.i % schema.v!.length];
    case 's': return str(name, ctx, h);
    case 'n': return num(name, ctx, h);
    case 'b': {
      const l = name.toLowerCase();
      if (/overdue|breach|revoked|expired|stale|failed|suppressed|error|duplicate|locked|rejected/.test(l)) return ctx.i % 7 === 3;
      if (/^(is|has|can)?(active|enabled|valid|linked|verified|available|complete|current|allowed|published|ok)/.test(l)) return ctx.i % 7 !== 3;
      return (h % 2) === 0;
    }
    case 'a': {
      if (ctx.empty) return [];
      const n = rootObject ? 12 : 3;
      return Array.from({ length: n }, (_, j) => gen(schema.i!, { ...ctx, i: rootObject ? j : ctx.i * 3 + j + 50 }, name, `${path}${name}[${j}].`));
    }
    case 'r': return Object.fromEntries(['DEMO_A', 'DEMO_B', 'DEMO_C'].map((k, j) => [k, gen(schema.i!, { ...ctx, i: ctx.i + j }, k, `${path}${name}.${k}.`)]));
    case 'o': {
      const out: Record<string, unknown> = {};
      const root = path === '';
      for (const [k, s] of Object.entries(schema.p ?? {})) {
        out[k] = s.t === 'a' ? gen(s, ctx, k, `${path}${name ? name + '.' : ''}`, root && BIG.test(k)) : gen(s, ctx, k, `${path}${name ? name + '.' : ''}`);
      }
      return out;
    }
    default: return schema.n ? null : 'Demo value';
  }
}

export const isBadState = (v: unknown) => typeof v === 'string' && BAD.test(v);
