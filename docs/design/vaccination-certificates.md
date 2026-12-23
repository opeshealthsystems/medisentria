# Vaccination certificates: design plan

Stage: demonstration. Invented people, test signature. Tasks and rules are in `SPEC.md`. All sizes are for the finished page; 1 mm = 3.78 px on screen.

## 1. Two layouts

| | Desktop and print | Phone |
|---|---|---|
| Size | A4 landscape, 297 x 210 mm | 390 px wide, grows with content; down to 320 px |
| Safe margin | 8 mm: ordinary printers cut closer than 5 mm | 18 px |
| Columns | DNA band 30 mm, details 150 mm, code column 46 mm | One column, DNA band 48 px at the right |
| Reading order | Whose, which disease, is it valid, details, who signed | Disease, status, code, person, vaccination, signature |

### A4 zones (mm from top left)

| Zone | Left | Top | Width | Height | Holds |
|---|---|---|---|---|---|
| Border | 8 | 8 | 281 | 194 | Woven border, 2.6 mm deep |
| DNA band | 14 | 14 | 26 | 182 | Strand, 3.5 turns |
| Header | 46 | 14 | 233 | 15 | Logo 13 mm, title, certificate number |
| Heartbeat and tiny text | 46 | 30 | 233 | 9 | Heartbeat lines, then the tiny text line |
| Disease | 46 | 41 | 180 | 12 | Name in English and French |
| Person | 46 | 55 | 180 | 31 | 6 fields, 3 columns |
| Vaccination | 46 | 88 | 180 | 42 | 6 fields, 3 columns |
| Code column | 233 | 42 | 46 | 88 | QR 46 with its white margin, germ drawing 16 |
| Validity and signatures | 46 | 134 | 233 | 36 | Valid from, until, clinician, holder, number code, seal |
| Status bar | 46 | 178 | 233 | 9 | "Not valid for travel", issue date, key |

### Type

| Use | A4 | Phone | Weight |
|---|---|---|---|
| Disease | 42 px (11 mm) | 34 px | 700 |
| Certificate title | 26 px | 16 px | 700 |
| Values | 16 px | 15 px | 650 |
| Labels | 14 px, never smaller | 14 px | 400 |
| Tiny text | 0.9 mm on ordinary printers, 0.25 mm on security paper | drawing only | 400 |

Font: Inter, already in the platform. Dates are written 2026-03-12 so no country misreads them.

## 2. Colours

| Disease | Ink | Paper | Ink on paper |
|---|---|---|---|
| Yellow fever | `#8A5A00` | `#FFF8E6` | checked by test, 4.5 or more |
| Polio | `#0F5E6B` | `#EAF6F7` | same |
| COVID-19 | `#2F4B8F` | `#EEF2FC` | same |
| Meningitis | `#256B3F` | `#EDF7F0` | same |
| Cholera | `#1F5F9E` | `#EBF4FC` | same |
| Measles | `#7A3468` | `#FAF0F7` | same |
| Ebola | `#3B4950` | `#F1F4F5` | same |
| Mpox | `#93452B` | `#FCF1EC` | same |
| Any other disease | `#073656` | `#EFF4F8` | same |

One ink and one paper for each design. No gradient, no glow, no shadow. Red is kept for warnings only. Colour never carries meaning alone: the disease is always written.

## 3. Layers, bottom to top

| # | Layer | Measure | Screen | Office printer | Security printer |
|---|---|---|---|---|---|
| 1 | Paper tint | flat colour | yes | yes | paper without optical brightener, watermark |
| 2 | Germ watermark | 114 mm, 8 % | yes | yes | yes |
| 3 | Personal rosette | 8 rings, 0.13 mm lines | yes | yes | yes, with colour change across the sheet (rainbow print) |
| 4 | DNA strand | 6 lines a side, rung every 2.4 mm | yes | yes | yes |
| 5 | Heartbeat | 5 lines, 0.6 mm apart | yes | yes | raised ink you can feel |
| 6 | Woven border | 4 waves, 10 mm period | yes | yes | yes |
| 7 | Tiny text | section 1 | yes | soft | sharp |
| 8 | Text and fields | section 1 | yes | yes | yes |
| 9 | Signed QR code | 46 mm with margin, code 40 mm, logo 19 % of its width | yes | yes | yes |
| 10 | Number code | 20 mm | yes | yes | yes |
| 11 | Germ drawing | 16 mm | yes | yes | yes |
| 12 | Seal | 44 mm | yes | yes | embossed |
| 13 | Live seal | turns, shows the time | yes | no | no |
| 14 | UV layer | separate artwork, section 4 | preview only | **no** | invisible ink, glows under 365 nm |
| 15 | Hologram | 20 x 20 mm, section 5 | preview only | **no** | foil |
| 16 | Digital signature | in the QR code | yes | yes | yes |

Only layer 16 proves that a certificate is genuine. The other layers make copying harder and help a person notice a bad copy.

**Personal rosette.** Its shape is worked out from the certificate's own fingerprint, so no two are the same. The checking page draws the same rosette after a successful check: if the two differ, the paper was altered.

**Seal, 44 mm (approved by the owner, 2026-12-23).** One ink. From the outside, as a share of the radius: milled edge with 72 teeth (100 to 92 %); woven mesh of 20 crossing lines (91 to 76 %); solid lettered ring, "MEDISENTRIA" above and "NATIONAL HEALTH INTELLIGENCE" below (74 to 54 %); 60 beads (50 %); tiny ring with the certificate number and "TEST NOT VALID FOR TRAVEL" (44 %); band from the certificate's own fingerprint (43 to 37 %); disc with the emblem of the official MEDISENTRIA seal, from the same geometry (36 %). On screens under 120 px the tiny ring is left out. It carries no state or WHO emblem; the red line under the certificate says that it is a test.

**UV seal and UV squares (security paper only).** Two inks that show only under a long-wave (365 nm) lamp: green, and red for the woven bands. The UV seal lies exactly over the printed one. Four squares of 40 mm at the foot of the page: official emblem, DNA strand, germ, two letters. No picture is outlined: inside it the fine lines shift by half a step and change ink. Each vaccine has its own set. The printer confirms line widths and inks.

**Live seal.** On a phone the two halves of the woven mesh turn against each other and follow a finger or the tilt of the phone, the 60 beads count the seconds and the time stands below, so a screenshot is easy to spot. With "reduce motion" on, only the time changes.

## 4. UV artwork (security printer only)

Two inks, both invisible in daylight: yellow-green for the pattern, red for the words.

| Element | Place | Ink |
|---|---|---|
| Second DNA strand, crossing the visible one | DNA band | yellow-green |
| Large germ drawing, in line | centre, 90 mm | yellow-green |
| Disease name, 14 mm letters | under the person fields | red |
| Threads, 40, random | whole sheet | both |

The platform exports this as its own page, one ink for each file layer, so it can never be printed by mistake with ordinary ink as if it were real.

## 5. Hologram artwork (security printer only)

20 x 20 mm, at the lower right of the code column, touching the edge of the QR margin and never the code. Three images: the logo, the certificate mark "MS", and the DNA strand, shown at three viewing angles. The foil maker prepares the master; the platform supplies line artwork only. The screen never shows a fake hologram: a moving colour effect is easy to copy and teaches people to trust the wrong thing.

## 6. Icons

All from the platform's own icon set (Lucide), 2 px line, one size for each place.

| Meaning | Icon | Size |
|---|---|---|
| Valid | circle with tick | 48 |
| Not valid yet, expired | clock | 48 |
| Cancelled, not genuine | circle with cross | 48 |
| Scan | scan frame | 24 |
| Picture or file | image | 24 |
| Type the number | keyboard | 24 |
| Print | printer | 20 |
| Certificates in the menu | identity card | 20 |

Germ drawings, DNA, heartbeat, border, rosette and seal are drawn by formula in `apps/web/src/certificates/art.ts`; there are no image files and no licences to buy.

## 7. Audit of the first drawings

| # | Gap found | Decision |
|---|---|---|
| 1 | Border 4 mm from the edge: office printers cut it | Moved to 8 mm |
| 2 | QR code 57 mm wide; WHO recommends 35 to 60 mm across the diagonal | Code 40 mm wide, diagonal 57 mm |
| 3 | A phone's camera cannot open WHO's code as a web page | Second, small code opens the checking page with the certificate number only |
| 4 | The same rosette for everyone with one vaccine | Personal rosette |
| 5 | A screenshot looks the same as the real phone page | Live seal |
| 6 | UV and hologram were missing | Sections 4 and 5, print only, said plainly |
| 7 | "Dr Exemple" had a drawn signature that proves nothing | Name of the clinician printed; line for a real signature on paper; no invented signature |
| 8 | Institution typed by hand could be invented | Taken from the dose and checked in the facility register |
| 9 | Long names and French labels could overflow | Fields wrap; tested with 60 letters |
| 10 | No design for a disease nobody has planned | Neutral design, used until one is drawn |
| 11 | Black-and-white printing | Every meaning is in words; QR stays black |
| 12 | Screen readers would read the patterns | Patterns are hidden from them; fields are a list |
| 13 | No photograph of the holder | Kept out: the officer compares name and birth date with the passport. Less personal data |
| 14 | A signature that never ends cannot be withdrawn if the key is stolen | Signature ends after 2 years; the vaccination does not. The holder gets a fresh code |
| 15 | Red cross, WHO emblem, coat of arms | Not used; each needs permission |

## 8. What each stage needs

| Stage | Paper | Needs |
|---|---|---|
| Demonstration | Any | Nothing more |
| National | Office paper is enough: the signature protects it | Ministry as issuer, custody of the signing key |
| Security paper | Watermark, UV, foil, serial number | A licensed security printer, stock control, a budget from its quotation |
