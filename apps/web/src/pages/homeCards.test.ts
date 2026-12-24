import { describe, expect, it } from 'vitest';
import { dictionaries } from '../i18n';
import { AREAS } from '../routes';
import { HOME_CARDS, missingWord, readFigure } from './homeCards';

describe('home cards', () => {
  it('every card belongs to an area with a report, and every label exists in both languages', () => {
    for (const [key, card] of Object.entries(HOME_CARDS)) {
      const a = AREAS.find((x) => x.key === key);
      expect(a?.namespace, key).toBeTruthy();
      for (const x of card.figures) for (const d of [dictionaries.en, dictionaries.fr]) expect((d as Record<string, string>)[x.label], `${key} ${x.label}`).toBeTruthy();
    }
  });
  it('reads numbers, sums and protected cells, and never turns a missing figure into zero', () => {
    expect(readFigure({ open: 3 }, 'open')).toBe(3);
    expect(readFigure({ rate: '91.5' }, 'rate')).toBe(91.5);
    expect(readFigure({ s: { HIGH: 2, LOW: 1 } }, 'sum:s')).toBe(3);
    expect(readFigure({ verified: [1, 2] }, 'len:verified')).toBe(2);
    expect(readFigure({}, 'len:verified')).toBeNull();
    expect(readFigure({ s: { OPEN: 4 } }, 'map:s.OPEN')).toBe(4);
    expect(readFigure({ s: { OPEN: 4 } }, 'map:s.CLOSED')).toBe(0);
    expect(readFigure({}, 'map:s.OPEN')).toBeNull();
    expect(readFigure({ cells: [{ indicator: 'DEATHS', value: null, suppressed: true }] }, 'cells:DEATHS')).toBeNull();
    expect(readFigure({ cells: [{ indicator: 'DEATHS', value: 7, suppressed: false }] }, 'cells:DEATHS')).toBe(7);
    expect(readFigure({ rows: [{ positive: 2 }, { positive: 3 }] }, 'rows:positive')).toBe(5);
    expect(readFigure({ completeness: { validated: 4 } }, 'in:completeness.validated')).toBe(4);
    expect(readFigure({ figures: [{ key: 'A', value: 6, status: 'OK' }] }, 'fig:A')).toBe(6);
    expect(readFigure({ figures: [{ key: 'A', value: null, status: 'SUPPRESSED' }] }, 'fig:A')).toBeNull();
    expect(missingWord({ figures: [{ key: 'A', value: null, status: 'SUPPRESSED' }] }, 'fig:A')).toBe('ohfs.SUPPRESSED');
    expect(missingWord({ figures: [] }, 'fig:A')).toBe('areas.NO_DATA');
    for (const at of ['rows:positive', 'in:completeness.validated', 'fig:A']) expect(readFigure({}, at)).toBeNull();
    expect(readFigure({ rounds: [{ administered: 5 }, { administered: 7 }] }, 'total:rounds.administered')).toBe(12);
    expect(readFigure({ rounds: [] }, 'total:rounds.administered')).toBeNull();
    expect(readFigure({ rounds: [{ administered: 5 }, {}] }, 'total:rounds.administered')).toBeNull();
    expect(readFigure({ exceptions: [] }, 'count:exceptions')).toBe(0);
    expect(readFigure({}, 'count:exceptions')).toBeNull();
    expect(readFigure({ byState: { DRAFT: 2 } }, 'map:byState.DRAFT')).toBe(2);
    expect(readFigure({ byState: { DRAFT: 2 } }, 'map:byState.ACTIVE')).toBe(0); // counted, and none
    expect(readFigure({}, 'map:byState.ACTIVE')).toBeNull(); // not counted: a word, not zero
    for (const r of [null, undefined, {}, [], { open: null }, { open: '' }]) expect(readFigure(r, 'open')).toBeNull();
  });
});
