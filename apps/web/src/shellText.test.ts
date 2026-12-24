import { describe, expect, it } from 'vitest';
import { SHELL } from './shellText';

describe('header and footer wording', () => {
  const all = Object.entries(SHELL);
  it('has both languages, and the French is translated', () => {
    for (const [key, v] of all) {
      expect(v.en.trim(), key).not.toBe('');
      expect(v.fr.trim(), key).not.toBe('');
      expect(v.fr, key).not.toBe(v.en);
    }
  });
  it('shows no module codes and makes no approval or certification claim', () => {
    for (const [key, v] of all) for (const text of [v.en, v.fr]) {
      expect(text, key).not.toMatch(/\b(CORE|MS|MF|SCR|P0\d)[-_ ]?\d+/);
      expect(text, key).not.toMatch(/\b(certified|approved|production[- ]ready|compliant|certifiée?|approuvée?|conforme)\b/i);
    }
  });
});
