import { describe, expect, it } from 'vitest';
import { signatureText } from './codeSets';

describe('a signature file', () => {
  it('is sent as base64, whether the file holds bytes or base64 already', () => {
    const bytes = Uint8Array.from([0x30, 0x06, 0x02, 0x01, 0x81, 0x02, 0x01, 0xff]), text = btoa(String.fromCharCode(...bytes));
    expect(signatureText(bytes)).toBe(text);
    expect(signatureText(new TextEncoder().encode(`${text}\n`))).toBe(text);
  });
});
