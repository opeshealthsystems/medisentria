import { describe, expect, it } from 'vitest';
import { dictionaries } from '../i18n';
import { AREAS } from '../routes';
import { HOME_CARDS, readFigure } from './homeCards';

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
    expect(readFigure({ cells: [{ indicator: 'DEATHS', value: null, suppressed: true }] }, 'cells:DEATHS')).toBeNull();
    expect(readFigure({ cells: [{ indicator: 'DEATHS', value: 7, suppressed: false }] }, 'cells:DEATHS')).toBe(7);
    expect(readFigure({ rounds: [{ administered: 5 }, { administered: 7 }] }, 'total:rounds.administered')).toBe(12);
    expect(readFigure({ rounds: [] }, 'total:rounds.administered')).toBeNull();
    expect(readFigure({ rounds: [{ administered: 5 }, {}] }, 'total:rounds.administered')).toBeNull();
    expect(readFigure({ exceptions: [] }, 'count:exceptions')).toBe(0);
    expect(readFigure({}, 'count:exceptions')).toBeNull();
    for (const r of [null, undefined, {}, [], { open: null }, { open: '' }]) expect(readFigure(r, 'open')).toBeNull();
  });
});
