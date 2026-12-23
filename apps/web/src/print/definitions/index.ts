import type { Definition, Entry } from '../catalogue';
import * as board from './dashboards';
import * as sur from './surveillance';
import * as pro from './programmes';
import * as log from './logistics';
import * as form from './forms';
import { pageOf } from './page';

export const DEFINITIONS: Record<string, Definition> = {
  'national-dashboard': board.national, 'region-dashboard': board.region, 'district-dashboard': board.district, 'facility-dashboard': board.facility,
  'case-notification': sur.caseForm, 'case-list': sur.cases, 'weekly-bulletin': sur.bulletin, 'surveillance-overview': sur.overview, 'outbreak-situation': sur.outbreak, 'outbreak-list': sur.outbreaks, 'laboratory-result': sur.labResult, 'laboratory-summary': sur.labSummary, 'contact-list': sur.contactList,
  'malaria-report': pro.malaria, 'immunisation-report': pro.immunisation, 'vaccination-overdue': pro.overdue, 'vaccination-record': pro.record, 'mortality-summary': pro.mortality, 'civil-notice': pro.notice, 'maternal-summary': pro.maternal, 'child-summary': pro.child, 'hiv-summary': pro.hiv, 'tuberculosis-summary': pro.tb, 'ncd-summary': pro.ncd, 'ntd-summary': pro.ntd,
  'stock-report': log.stock, 'cold-chain-report': log.cold, 'emergency-situation': log.emergency, 'medicine-safety': log.medicine, 'vaccine-safety': log.vaccineSafety, 'performance-report': log.performance, 'data-quality': log.quality, 'government-report': log.government, 'audit-extract': log.audit,
  'form-case': form.caseForm, 'form-laboratory': form.labForm, 'form-vaccination': form.tally, 'form-stock': form.count, 'form-contact': form.followUp,
};
export const definition = (e: Entry): Definition => { const d = DEFINITIONS[e.id]; return d ?? pageOf(e); };
