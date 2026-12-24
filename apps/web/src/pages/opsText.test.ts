import { describe, expect, it } from 'vitest';
import { dayText, personText, productText, readable } from './opsText';

describe('names on the operations pages', () => {
  it('turns plain references into words and leaves codes alone', () => {
    expect(readable('store:demo-fridge-1')).toBe('Demo fridge 1');
    expect(readable('monthly_stock')).toBe('Monthly stock');
    expect(readable('CN-B-00012')).toBe('CN-B-00012');
    expect(readable('11111111-1111-4111-8111-111111111111')).toBe('11111111-1111-4111-8111-111111111111');
    expect(readable('practitioner:aline-ngono')).toBe('Aline Ngono');
    expect(readable(null)).toBe('—');
  });
  it('names products, people and days', () => {
    expect(productText('ZINC-20', 'en')).toBe('Zinc 20 mg');
    expect(productText('NEW-CODE', 'fr')).toBe('NEW-CODE');
    expect(personText('claire.abena')).toBe('Claire Abena');
    expect(personText('admin.synthetic')).toBe('admin.synthetic');
    expect(dayText('2026-12-05', 'en')).toBe('5 Dec 2026');
    expect(dayText(null, 'en')).toBe('—');
  });
});
