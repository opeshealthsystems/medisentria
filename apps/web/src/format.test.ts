import { describe, expect, it } from 'vitest';
import { conditionText, decimalText, loc, refText } from './format';

describe('format', () => {
  it('writes the day before the month in both languages', () => {
    const d = new Date('2026-12-03T10:00:00Z');
    expect(d.toLocaleDateString(loc('en'), { timeZone: 'UTC' })).toBe('03/12/2026');
    expect(d.toLocaleDateString(loc('fr'), { timeZone: 'UTC' })).toBe('03/12/2026');
  });
  it('names a disease and keeps its code; an unknown code stays as it is', () => {
    expect(conditionText('B50', 'en')).toBe('Malaria (B50)');
    expect(conditionText('A00', 'fr')).toBe('Choléra (A00)');
    expect(conditionText('Z99', 'en')).toBe('Z99');
    expect(conditionText(null, 'en')).toBe('—');
  });
  it('reads a plain reference as words and leaves identifiers alone', () => {
    expect(refText('demo:health-authority')).toBe('Health authority');
    expect(refText('facility:55555555-5555-4555-8555-555555550001')).toBe('facility:55555555-5555-4555-8555-555555550001');
    expect(refText('SYN-DASH-F1')).toBe('SYN-DASH-F1');
    expect(refText(null)).toBe('');
  });
  it('writes a rounded figure with the decimal mark of the language and keeps its decimals', () => {
    expect(decimalText('46.4', 'fr')).toBe('46,4');
    expect(decimalText('90.0', 'en')).toBe('90.0');
  });
});
