/** Response shape of one API call, read from the page code by scripts/gen-demo-catalog.mjs. */
export interface Schema { t: 'o' | 'a' | 's' | 'n' | 'b' | 'e' | 'r' | 'any'; p?: Record<string, Schema>; o?: string[]; i?: Schema; v?: string[]; n?: number }
export interface CallDef { file: string; method: string; path: string; kind: 'api' | 'list' | 'headlist' | 'text'; schema: Schema | null; head: Schema | null }
export interface Catalog { calls: CallDef[]; hints: Record<string, Record<string, string[]>>; caps: string[] }
