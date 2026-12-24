import { expect, test, type Page } from '@playwright/test';
import { stubMyWork } from './myWorkStub';

// Visual quality gate: icons keep their proportions and stay legible on their background, text is never clipped,
// nothing glows, and nothing scrolls sideways, on public pages and signed-in pages, EN and FR, from phone to desktop.
// The one deliberate exception: the animated sign-in scene (its scanning beam is a light, by owner request).
const SIZES = [360, 390, 768, 1024, 1280, 1440];

async function audit(page: Page) {
  return page.evaluate(() => {
    const out: Record<string, string[]> = { distorted: [], lowContrast: [], clipped: [], glow: [], filledStroke: [], sideways: [], overlap: [] };
    const visible = (e: Element) => { const r = e.getBoundingClientRect(); const s = getComputedStyle(e); return r.width > 0 && r.height > 0 && s.visibility !== 'hidden' && s.display !== 'none' && Number(s.opacity) > 0; };
    const who = (e: Element) => `${e.tagName.toLowerCase()}${e.id ? '#' + e.id : ''}${typeof e.className === 'string' && e.className ? '.' + e.className.trim().split(/\s+/)[0] : ''}`;
    const rgb = (c: string) => { const m = c.match(/rgba?\(([^)]+)\)/); if (!m) return null; const [r, g, b, a = '1'] = m[1].split(',').map((x) => parseFloat(x)); return { r, g, b, a: Number(a) }; };
    const lum = (c: { r: number; g: number; b: number }) => { const f = (v: number) => { v /= 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; }; return 0.2126 * f(c.r) + 0.7152 * f(c.g) + 0.0722 * f(c.b); };
    const bgOf = (e: Element) => { for (let n: Element | null = e; n; n = n.parentElement) { const c = rgb(getComputedStyle(n).backgroundColor); if (c && c.a > 0.9) return c; } return { r: 255, g: 255, b: 255, a: 1 }; };
    const inScene = (e: Element) => !!e.closest('.sn-scene, [class*="sentinel"], [data-scene], .sr-only, .visually-hidden');
    for (const el of document.querySelectorAll('svg')) {
      if (!visible(el) || inScene(el)) continue;
      const r = el.getBoundingClientRect();
      const vb = el.viewBox?.baseVal;
      if (vb && vb.width > 0 && vb.height > 0 && r.width > 0) {
        const par = el.getAttribute('preserveAspectRatio');
        const ratio = (r.width / r.height) / (vb.width / vb.height);
        if (par === 'none' ? true : false) out.distorted.push(`${who(el)} preserveAspectRatio=none`);
        else if (el.closest('button, a, .kpi-dot, li') && (ratio < 0.97 || ratio > 1.03) && r.width < 64) out.distorted.push(`${who(el)} box ${r.width.toFixed(0)}x${r.height.toFixed(0)} vs viewBox ${vb.width}x${vb.height}`);
      }
      if (r.width < 14 || r.height < 14) { if (r.width < 14 && r.width > 0) out.distorted.push(`${who(el)} icon only ${r.width.toFixed(0)}px wide`); }
      if (el.classList.contains('lucide')) {
        const s = getComputedStyle(el);
        if (s.fill !== 'none' && s.fill !== 'rgba(0, 0, 0, 0)') out.filledStroke.push(`${who(el)} fill ${s.fill}`);
        const fg = rgb(s.stroke === 'none' || s.stroke.startsWith('url') ? s.color : s.stroke) ?? rgb(s.color);
        if (fg) { const bg = bgOf(el); const a = lum(fg), b = lum(bg); const cr = (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05); if (cr < 3) out.lowContrast.push(`${who(el)} ${el.getAttribute("class")} in ${el.parentElement ? who(el.parentElement) : ""} icon ${cr.toFixed(2)}:1`); }
      }
    }
    for (const el of document.querySelectorAll('img')) {
      if (!visible(el)) continue; const i = el as HTMLImageElement;
      if (i.naturalWidth > 0) { const r = i.getBoundingClientRect(); const k = (r.width / r.height) / (i.naturalWidth / i.naturalHeight); const fit = getComputedStyle(i).objectFit; if ((k < 0.97 || k > 1.03) && (fit === 'fill' || fit === '')) out.distorted.push(`${who(el)} stretched ${k.toFixed(2)}`); }
    }
    for (const el of document.body.querySelectorAll('*')) {
      if (!visible(el) || inScene(el)) continue;
      const s = getComputedStyle(el);
      if (el instanceof HTMLElement && (s.overflow === 'hidden' || s.overflowX === 'hidden' || s.textOverflow === 'ellipsis') && el.clientWidth > 2 && el.scrollWidth > el.clientWidth + 1 && (el.textContent ?? '').trim().length > 0 && el.children.length === 0) out.clipped.push(`${who(el)} "${(el.textContent ?? '').trim().slice(0, 30)}"`);
      if (s.boxShadow !== 'none') out.glow.push(`${who(el)} shadow`);
      if (el.closest('.mc') && s.animationName !== 'none' && s.animationIterationCount.includes('infinite')) out.glow.push(`${who(el)} pulses`);
      if (s.textShadow !== 'none') out.glow.push(`${who(el)} text-shadow`);
      if (s.filter && s.filter !== 'none') out.glow.push(`${who(el)} filter`);
      if (s.backgroundImage.includes('gradient')) out.glow.push(`${who(el)} gradient`);
    }
    // Collisions: two visible controls (links, buttons, fields) whose boxes overlap by more than 2px each way. Nested controls and inline links inside text are not collisions.
    const inter = [...document.body.querySelectorAll('a[href], button, input:not([type="hidden"]), select, textarea')].filter((e) => visible(e) && !inScene(e) && !(e.tagName === 'A' && getComputedStyle(e).display === 'inline'));
    const boxes = inter.map((e) => [e, e.getBoundingClientRect()] as const).filter(([, r]) => r.bottom > 0 && r.top < innerHeight * 3);
    for (let i = 0; i < boxes.length; i++) for (let j = i + 1; j < boxes.length; j++) {
      const [a, ra] = boxes[i], [b, rb] = boxes[j];
      if (a.contains(b) || b.contains(a)) continue;
      const w = Math.min(ra.right, rb.right) - Math.max(ra.left, rb.left), h = Math.min(ra.bottom, rb.bottom) - Math.max(ra.top, rb.top);
      if (w > 2 && h > 2) out.overlap.push(`${who(a)} x ${who(b)} (${w.toFixed(0)}x${h.toFixed(0)})`);
    }
    const de = document.documentElement; if (de.scrollWidth > de.clientWidth + 1) out.sideways.push(`${de.scrollWidth} > ${de.clientWidth}`);
    return out;
  });
}

const PUBLIC = ['/', '/about', '/what-we-monitor', '/who-it-is-for', '/request-access', '/certificates', '/verify', '/sign-in'];
for (const lang of ['en', 'fr'] as const) for (const w of SIZES) {
  test(`public pages ${lang} ${w}px: no distortion, collision, clipping, glow or sideways scroll`, async ({ page }) => {
    await page.addInitScript((l) => { try { localStorage.setItem('medisentria.lang', l); } catch { /* ignore */ } }, lang);
    await page.setViewportSize({ width: w, height: 900 });
    for (const p of PUBLIC) {
      await page.goto(p); await page.getByRole('heading', { level: 1 }).first().waitFor(); await page.waitForTimeout(250);
      const a = await audit(page);
      for (const [k, v] of Object.entries(a)) expect.soft(v, `${k} on ${p}`).toEqual([]);
    }
  });
}
for (const lang of ['en', 'fr'] as const) for (const w of SIZES) {
  test(`signed-in pages ${lang} ${w}px: same rules`, async ({ page }) => {
    await page.setViewportSize({ width: w, height: 900 });
    await stubMyWork(page, { lang });
    for (const p of ['/my-work', '/', '/surveillance/cases', '/account']) {
      await page.goto(p); await page.getByRole('heading', { level: 1 }).first().waitFor(); await page.waitForTimeout(500);
      const a = await audit(page);
      for (const [k, v] of Object.entries(a)) expect.soft(v, `${k} on ${p}`).toEqual([]);
    }
  });
}

test('the gate itself catches an overlap and a stretched icon (it must be able to fail)', async ({ page }) => {
  await page.setContent('<style>*{margin:0}</style><button style="position:absolute;left:0;top:0;width:100px;height:44px">A</button><button style="position:absolute;left:50px;top:10px;width:100px;height:44px">B</button>');
  const a = await audit(page);
  expect(a.overlap.length).toBeGreaterThan(0);
  await page.setContent('<button style="width:48px;height:48px"><svg viewBox="0 0 24 24" preserveAspectRatio="none" width="48" height="12"><path d="M0 0h24v24H0z"/></svg></button>');
  expect((await audit(page)).distorted.length).toBeGreaterThan(0);
});
