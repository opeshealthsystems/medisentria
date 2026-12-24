import { Platform } from 'react-native';

/** This build talks to the public demonstration only (invented data). A national installation gets its own build with its own address. */
export const SERVER = 'https://demo.medisentria.com';
/** The browser preview used in development goes through a local relay, because a browser may not read another site's sign-in reply. */
export const REACH = Platform.OS === 'web' ? '' : SERVER;
export const RETURN_TO = `${SERVER}/sign-in`;
export const CLIENT = 'medisentria-web';
export const WEBSITE = 'https://www.medisentria.com';
export const OPES = 'https://opeshealthsystems.com';

/** The invented people whose work this app covers. */
export const PEOPLE = [
  { id: 'officer.synthetic', role: 'surveillance_officer', en: 'Reports and follows disease cases across the country', fr: 'Déclare et suit les cas de maladie dans tout le pays' },
  { id: 'facility1.synthetic', role: 'facility', en: 'Reports cases from one health facility', fr: 'Déclare les cas d’une formation sanitaire' },
  { id: 'district.synthetic', role: 'district_officer', en: 'Follows cases and notifications for a district', fr: 'Suit les cas et les notifications d’un district' },
] as const;
