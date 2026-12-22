import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { describe, expect, it } from 'vitest';
import { Logo, Seal, SealMark } from './Seal';
import { SEAL_DNAA, SEAL_INFO, SEAL_R } from './sealGeometry';
const pub = (f) => readFileSync(resolve(__dirname, '../../public', f), 'utf8');
describe('seal geometry', () => {
    it('centres the ring lettering on 12 and 6 o’clock', () => {
        expect(Math.abs(SEAL_INFO.top.span[0] + SEAL_INFO.top.span[1])).toBeLessThan(0.2);
        expect(Math.abs((SEAL_INFO.bottom.span[0] + SEAL_INFO.bottom.span[1]) / 2 - 180)).toBeLessThan(0.2);
    });
    it('keeps all lettering inside the text band (typographic overshoot only)', () => {
        for (const t of [SEAL_INFO.top, SEAL_INFO.bottom]) {
            expect(t.rmin).toBeGreaterThanOrEqual(SEAL_R.bandIn - 3);
            expect(t.rmax).toBeLessThanOrEqual(SEAL_R.bandOut + 3);
        }
    });
    it('leaves the lettering clear of the tick ring and the inner ring', () => {
        expect(SEAL_R.tickOuter - SEAL_R.tickMajor - SEAL_INFO.top.rmax).toBeGreaterThan(10);
        expect(SEAL_INFO.top.rmin - SEAL_R.ringA).toBeGreaterThan(5);
    });
    it('keeps the lettering off the 3 and 9 o’clock separators', () => {
        expect(SEAL_INFO.top.span[1]).toBeLessThan(80);
        expect(SEAL_INFO.bottom.span[0]).toBeGreaterThan(100);
    });
    it('draws the DNA ring as a closed curve', () => {
        expect(SEAL_DNAA.startsWith('M')).toBe(true);
        expect(SEAL_DNAA.endsWith('Z')).toBe(true);
    });
});
describe('seal components', () => {
    const markup = renderToStaticMarkup(createElement('div', null, createElement(Seal), createElement(SealMark), createElement(SealMark, { size: 16 }), createElement(Logo)));
    it('contain no live text, so they need no font', () => {
        const svgs = markup.match(/<svg[\s\S]*?<\/svg>/g) ?? [];
        expect(svgs.length).toBe(4);
        for (const s of svgs) {
            expect(s).not.toMatch(/<text|<tspan|font-family/);
        }
    });
    it('give the seal one accessible name, and hide decorative marks', () => {
        expect(renderToStaticMarkup(createElement(Seal))).toContain('role="img"');
        expect(renderToStaticMarkup(createElement(Seal))).toContain('aria-label="MEDISENTRIA"');
        expect(renderToStaticMarkup(createElement(Seal, { decorative: true }))).toContain('aria-hidden="true"');
        expect(renderToStaticMarkup(createElement(Seal, { decorative: true }))).not.toContain('role="img"');
    });
    it('make the logo lockup read as the visible name once, with a hideable strapline', () => {
        const logo = renderToStaticMarkup(createElement(Logo, { tagline: 'Veille sanitaire' }));
        expect(logo.match(/MEDISENTRIA/g)?.length).toBe(1);
        expect(logo).toContain('aria-hidden="true"');
        expect(logo).toContain('logo-tag');
        expect(renderToStaticMarkup(createElement(Logo, { tagline: false }))).not.toContain('logo-tag');
    });
    it('switch the mark to the minimal drawing below 24px', () => {
        const small = renderToStaticMarkup(createElement(SealMark, { size: 16 }));
        const big = renderToStaticMarkup(createElement(SealMark, { size: 48 }));
        expect(small.length).toBeLessThan(big.length);
    });
});
describe('standalone assets', () => {
    it('have outlined lettering and no live text', () => {
        for (const f of ['seal.svg', 'seal-light.svg', 'mark.svg', 'favicon.svg'])
            expect(pub(f)).not.toMatch(/<text|<tspan|font-family|<image/);
    });
    it('use no gradients, filters or shadows', () => {
        for (const f of ['seal.svg', 'seal-light.svg', 'mark.svg', 'favicon.svg'])
            expect(pub(f)).not.toMatch(/gradient|filter|feGaussian|drop-shadow|opacity/i);
    });
    it('are linked from the page head', () => {
        const html = readFileSync(resolve(__dirname, '../../index.html'), 'utf8');
        expect(html).toContain('/favicon.svg');
        expect(html).toContain('apple-touch-icon');
    });
});
