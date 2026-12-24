import type { Lang } from '../i18n';

/** One meaning per colour. The shape and the word say the same thing, so a document reads in black and white. */
export type Tone = 'critical' | 'waiting' | 'good' | 'info' | 'plain';
/** Why there is no number. Never written as zero. */
export type Gap = 'WITHHELD' | 'MISSING';
export interface Num { n: number | null; gap?: Gap; unit?: string; tone?: Tone }
export interface TextCell { text: string; tone?: Tone; strong?: boolean }
export type Cell = string | Num | TextCell;

export interface Column { label: string; align?: 'left' | 'right'; /** Share of the width when the table has room to spare. */ grow?: number }
export interface FigureItem { label: string; value: Num; tone?: Tone; note?: string }
export interface Point { label: string; /** For machines: 2026-03. */ key?: string; value: Num; tone?: Tone }
export interface FormField { label: string; /** Sixths of the width. */ span?: number; kind?: 'line' | 'date' | 'choice' | 'box'; choices?: string[]; lines?: number }

export type Block =
  | { type: 'figures'; title?: string; items: FigureItem[] }
  | { type: 'months'; title: string; points: Point[]; note?: string }
  | { type: 'bars'; title: string; items: Point[]; note?: string }
  | { type: 'table'; title?: string; columns: Column[]; rows: Cell[][]; /** All rows that match, when only the first are printed. */ total?: number | null; more?: boolean; empty?: string; note?: string; /** Rows left empty, to fill in by hand. */ blank?: number; /** To be written on: ruled cells, high enough for a pen. */ byHand?: boolean }
  | { type: 'facts'; title?: string; items: [string, Cell][] }
  | { type: 'text'; title?: string; text: string; tone?: Tone }
  | { type: 'form'; title?: string; fields: FormField[] }
  | { type: 'sign'; title?: string; people: string[] };

export type Classification = 'INTERNAL' | 'CONFIDENTIAL' | 'OPEN';
export interface Source { name: string; at?: string | null; stale?: boolean }

/** What a document says. How it looks is layout.ts; how it leaves is SheetView, pdf.ts and data.ts. All of them read this and nothing else, so they cannot disagree. */
export interface Doc {
  /** Plain kind for the register and other systems, for example MALARIA_REPORT. */
  kind: string;
  /** The permission the content needed; the server checks it again when the document is registered. */
  capability: string;
  lang: Lang;
  title: string; subtitle?: string;
  period?: { label: string; start?: string; end?: string };
  place?: string;
  classification: Classification;
  /** Names or references of people: marked confidential, never offered as data for other systems, and the register keeps no place. */
  personal?: boolean;
  landscape?: boolean;
  sources: Source[];
  preparedBy: string; preparedAt: string;
  blocks: Block[];
  /** Figures only: offered in the exchange format for other health systems. */
  aggregate?: boolean;
  /** No figures as a file: the platform has its own approved export for this list. */
  noData?: boolean;
  /** A form to fill in by hand. */
  form?: boolean;
}

/** What the server gave when the document was registered. */
export interface Registration { documentId: string; number: string; checkCode: string; issuedAt: string }

export interface Letterhead { countryEn: string; countryFr: string; organisation: string; authority: string; contact: string }
/** Things that change the paper but not the content. */
export interface Paper { letterhead: Letterhead; demonstration: boolean; copy: boolean; landscape: boolean; registration: Registration | null; verifyUrl: string }

export const num = (n: unknown, gap: Gap = 'MISSING', unit?: string): Num => {
  const v = typeof n === 'string' && n.trim() !== '' ? Number(n) : n;
  return typeof v === 'number' && Number.isFinite(v) ? { n: v, ...(unit ? { unit } : {}) } : { n: null, gap, ...(unit ? { unit } : {}) };
};
export const isNum = (c: Cell): c is Num => typeof c === 'object' && 'n' in c;
