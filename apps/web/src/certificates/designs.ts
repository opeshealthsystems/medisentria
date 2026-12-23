import type { GermKey } from './art';

export interface Design { key: GermKey; ink: string; paper: string; en: string; fr: string; germEn: string; germFr: string }
/** One ink and one paper for each disease (design plan, section 2). A disease without a design of its own gets the neutral one. */
const D: Record<string, Design> = {
  YELLOW_FEVER: { key: 'yf', ink: '#8A5A00', paper: '#FFF8E6', en: 'Yellow fever', fr: 'Fièvre jaune', germEn: 'Yellow fever virus', germFr: 'Virus de la fièvre jaune' },
  POLIO: { key: 'po', ink: '#0F5E6B', paper: '#EAF6F7', en: 'Polio', fr: 'Poliomyélite', germEn: 'Poliovirus', germFr: 'Poliovirus' },
  COVID_19: { key: 'co', ink: '#2F4B8F', paper: '#EEF2FC', en: 'COVID-19', fr: 'COVID-19', germEn: 'SARS-CoV-2 virus', germFr: 'Virus SARS-CoV-2' },
  MENINGITIS: { key: 'me', ink: '#256B3F', paper: '#EDF7F0', en: 'Meningitis', fr: 'Méningite', germEn: 'Meningococcus bacteria', germFr: 'Bactérie méningocoque' },
  CHOLERA: { key: 'ch', ink: '#1F5F9E', paper: '#EBF4FC', en: 'Cholera', fr: 'Choléra', germEn: 'Cholera bacteria', germFr: 'Bactérie du choléra' },
  MEASLES: { key: 'ms', ink: '#7A3468', paper: '#FAF0F7', en: 'Measles', fr: 'Rougeole', germEn: 'Measles virus', germFr: 'Virus de la rougeole' },
  EBOLA: { key: 'eb', ink: '#3B4950', paper: '#F1F4F5', en: 'Ebola', fr: 'Maladie à virus Ebola', germEn: 'Ebola virus', germFr: 'Virus Ebola' },
  MPOX: { key: 'mp', ink: '#93452B', paper: '#FCF1EC', en: 'Mpox', fr: 'Variole simienne', germEn: 'Mpox virus', germFr: 'Virus mpox' },
};
export const DISEASES = Object.keys(D);
export function design(code: string | null | undefined): Design {
  const plain = (code ?? '').replace(/_/g, ' ').toLowerCase(), name = plain.charAt(0).toUpperCase() + plain.slice(1);
  return D[code ?? ''] ?? { key: 'any', ink: '#073656', paper: '#EFF4F8', en: name, fr: name, germEn: '', germFr: '' };
}

/** What a card shows. Null fields are printed as "not stated", never left out. */
export interface CertificateData { number: string; diseaseCode: string; international: boolean; holderName: string; birthDate: string; sex: string | null; nationality: string | null; documentNumber: string | null; guardianName: string | null; productName: string; manufacturer: string;
  batchRef: string; doseNumber: number; givenOn: string; clinicianName: string; institutionCode: string; institutionName: string; validFrom: string; validTo: string | null; issuedOn: string; signatureEnds: string; keyId: string; fingerprint: string; signedText: string; state: string;
  /** false only for a live certificate, which names its issuer. Anything else is shown as a test. */
  test?: boolean; issuerNameEn?: string | null; issuerNameFr?: string | null; issuerCountry?: string | null }

/** Examples for the public page: an invented person, and a code that no check accepts. */
export function specimen(code: string, i: number): CertificateData {
  const d = design(code), at = `2026-0${1 + (i % 9)}-12`;
  return { number: `VC-SPEC-${String(i + 1).padStart(4, '0')}`, diseaseCode: code, international: code === 'YELLOW_FEVER' || code === 'POLIO', holderName: 'EXEMPLE Amina', birthDate: '1994-05-04', sex: 'female', nationality: null, documentNumber: 'SPECIMEN-0001', guardianName: null,
    productName: code === 'YELLOW_FEVER' ? 'Stabilized Yellow Fever Vaccine' : `${d.en} (specimen)`, manufacturer: code === 'YELLOW_FEVER' ? 'Institut Pasteur de Dakar' : 'Specimen', batchRef: `DEMO-${1000 + i * 111}`, doseNumber: 1, givenOn: at, clinicianName: 'Dr Exemple',
    institutionCode: 'DEMO-0001', institutionName: 'Demonstration Health Centre 1', validFrom: code === 'YELLOW_FEVER' ? '2026-01-22' : '', validTo: null, issuedOn: at.replace('-12', '-14'), signatureEnds: '', keyId: '', fingerprint: `${(37 * (i + 3)) % 256}`.padStart(2, '0').repeat(3).slice(0, 6).padEnd(64, `${i + 1}b7d`),
    signedText: `MEDISENTRIA SPECIMEN ${d.key.toUpperCase()} - NOT A CERTIFICATE - NOT VALID FOR TRAVEL - `.repeat(4), state: 'SPECIMEN' };
}
