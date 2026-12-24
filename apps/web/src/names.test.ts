import { describe, expect, it } from 'vitest';
import { antimicrobialText, codeText, dayOf, organismText, who } from './names';

describe('surveillance names', () => {
  it('reads codes as words in both languages and leaves unknown references alone', () => {
    expect(codeText('FEBRILE_SEIZURE', 'en')).toBe('Febrile seizure');
    expect(codeText('malaria-rdt', 'fr')).toBe('Test rapide du paludisme');
    expect(codeText('water_rationing', 'en')).toBe('Water rationing');
    for (const raw of ['RDT-1', 'MEDREAL', 'COND7', 'CULT-9XZ', 'RDT-ABC']) expect(codeText(raw, 'en')).toBe(raw);
    expect(codeText(null, 'en')).toBe('—');
    expect(organismText('112283007')).toBe('Escherichia coli');
    expect(organismText('999')).toBe('999');
    expect(antimicrobialText('J01CA04', 'fr')).toBe('Amoxicilline');
  });
  it('writes the day before the month and never moves a plain date', () => {
    expect(dayOf('2026-12-09', 'en')).toBe('9 Dec 2026');
    expect(dayOf('2026-12-09', 'fr')).toBe('9 déc. 2026');
    expect(dayOf(null, 'en')).toBe('—');
    expect(dayOf('soon', 'en')).toBe('soon');
  });
  it('names people, and never rewrites any other account', () => {
    expect(who('marie.tchoua')).toBe('Marie Tchoua');
    for (const s of ['commander.synthetic', 'epi', 'a@b.test', 'svc:lab']) expect(who(s)).toBe(s);
    expect(who(null)).toBe('—');
  });
});
