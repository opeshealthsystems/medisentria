import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { api } from '../api';
import { Field } from './ui';
import { useLoad } from './useLoad';
import { useSession } from '../session';
/** Server page size for facility options (ProgrammePaging.PAGE). */
export const FACILITY_PAGE = 200;
/** Reads every page of facility options: a full page means more may follow. */
export async function loadAllFacilities(fetchPage, maxPages = 50) {
    const all = [];
    for (let page = 0; page < maxPages; page++) {
        const rows = await fetchPage(page);
        all.push(...rows);
        if (rows.length < FACILITY_PAGE)
            break;
    }
    return all;
}
/** Chooses a registered facility for a programme record. The server lists only facilities the caller may use and checks the choice again. */
export function FacilityPicker({ base, value, onChange }) {
    const { t } = useSession();
    const options = useLoad(() => loadAllFacilities((page) => api('GET', `${base}/facilities?page=${page}`)), [base]);
    return (_jsx(Field, { label: t('progFacility'), hint: t('progFacilityHelp'), children: (id) => (_jsxs("select", { id: id, value: value, onChange: (e) => onChange(e.target.value), children: [_jsx("option", { value: "", children: t('progFacilityNone') }), (options.data ?? []).map((o) => _jsx("option", { value: o.facilityRef, children: o.officialCode }, o.facilityRef))] })) }));
}
