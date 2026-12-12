import { describe, expect, it } from 'vitest';
import { FACILITY_PAGE, loadAllFacilities, type FacilityOption } from './FacilityPicker';

const rows = (n: number, from: number): FacilityOption[] => Array.from({ length: n }, (_, i) => ({ facilityRef: `facility:${from + i}`, officialCode: `F${from + i}` }));

describe('loadAllFacilities', () => {
  it('reads past the first page so a facility beyond the server page size can be chosen', async () => {
    const asked: number[] = [];
    const all = await loadAllFacilities(async (page) => { asked.push(page); return page < 2 ? rows(FACILITY_PAGE, page * FACILITY_PAGE) : rows(3, 400); });
    expect(asked).toEqual([0, 1, 2]);
    expect(all).toHaveLength(2 * FACILITY_PAGE + 3);
    expect(all.some((o) => o.facilityRef === 'facility:402')).toBe(true);
  });
  it('stops after a short page', async () => {
    const asked: number[] = [];
    await loadAllFacilities(async (page) => { asked.push(page); return rows(5, 0); });
    expect(asked).toEqual([0]);
  });
});
