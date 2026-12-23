import type { jsPDF as JsPdf } from 'jspdf';
import { FAMILY, type Face, type FontSet } from './font';
import { sealParts, type Op, type Sheet } from './layout';
import { parsePath } from './path';

const base64 = (b: ArrayBuffer): string => { const a = new Uint8Array(b); let s = ''; for (let i = 0; i < a.length; i += 0x8000) s += String.fromCharCode(...a.subarray(i, i + 0x8000)); return btoa(s); };

/** Writes the laid-out pages as a PDF: the same lines at the same places, real text and drawings, fonts inside the file. The library is loaded only when somebody asks for a PDF. */
export async function toPdf(sheets: Sheet[], fonts: FontSet, info: { title: string; author: string; lang: string; subject: string }): Promise<Blob> {
  const { jsPDF } = await import('jspdf');
  const first = sheets[0], pdf: JsPdf = new jsPDF({ unit: 'pt', format: [first.w, first.h], orientation: first.w > first.h ? 'landscape' : 'portrait', compress: true, putOnlyUsedFonts: true });
  for (const f of Object.keys(FAMILY) as Face[]) { pdf.addFileToVFS(`${FAMILY[f]}.ttf`, base64(fonts.bytes[f])); pdf.addFont(`${FAMILY[f]}.ttf`, FAMILY[f], 'normal', undefined, 'Identity-H'); }
  pdf.setProperties({ title: info.title, author: info.author, subject: info.subject, creator: 'MEDISENTRIA' });
  pdf.setLanguage(info.lang === 'fr' ? 'fr' : 'en-GB');
  pdf.setLineCap('round'); pdf.setLineJoin('round');

  const path = (d: string, x: number, y: number, z: number, c?: string, sc?: string, sw = 1) => {
    if (c) pdf.setFillColor(c);
    if (sc) { pdf.setDrawColor(sc); pdf.setLineWidth(sw * z); }
    for (const s of parsePath(d)) {
      if (s[0] === 'M') pdf.moveTo(x + s[1] * z, y + s[2] * z);
      else if (s[0] === 'L') pdf.lineTo(x + s[1] * z, y + s[2] * z);
      else if (s[0] === 'C') pdf.curveTo(x + s[1] * z, y + s[2] * z, x + s[3] * z, y + s[4] * z, x + s[5] * z, y + s[6] * z);
      else pdf.close();
    }
    if (c && sc) pdf.fillStroke(); else if (c) pdf.fill(); else pdf.stroke();
  };
  const draw = (o: Op) => {
    switch (o.k) {
      case 't': pdf.setFont(FAMILY[o.f], 'normal'); pdf.setFontSize(o.z); pdf.setTextColor(o.c); pdf.text(o.s, o.x, o.y, { angle: o.rot ? -o.rot : 0, baseline: 'alphabetic' }); break;
      case 'r':
        if (o.c) pdf.setFillColor(o.c);
        if (o.sc) { pdf.setDrawColor(o.sc); pdf.setLineWidth(o.sw ?? 0.6); }
        if (o.dash) pdf.setLineDashPattern([o.dash, o.dash], 0);
        pdf.rect(o.x, o.y, o.w, o.h, o.c && o.sc ? 'FD' : o.c ? 'F' : 'S');
        if (o.dash) pdf.setLineDashPattern([], 0);
        break;
      case 'l': pdf.setDrawColor(o.c); pdf.setLineWidth(o.sw); pdf.line(o.x1, o.y1, o.x2, o.y2); break;
      case 'p': path(o.d, o.x, o.y, o.z, o.c, o.sc, o.sw); break;
      case 'seal': for (const s of sealParts(o.ink)) path(s.d, o.x, o.y, o.size / 600, s.c, s.sc, s.sw); break;
    }
  };
  sheets.forEach((s, i) => { if (i) pdf.addPage([s.w, s.h], s.w > s.h ? 'landscape' : 'portrait'); s.back.forEach(draw); s.ops.forEach(draw); });
  return pdf.output('blob');
}
