// The installation's country profile, served by the application (docs/release/country-profile.md). The defaults are the specified Cameroon profile,
// used until the server answers. Nothing here is secret.
import { getConfig } from './runtimeConfig';

export interface CountryProfile {
  countryCode: string; countryNameEn: string; countryNameFr: string; timezone: string; currency: string;
  dataControllerName: string; dataControllerContact: string; dataProtectionOfficerContact: string;
  privacyLawName: string; privacyAuthorityName: string; healthAuthorityName: string;
}

export const DEFAULT_PROFILE: CountryProfile = {
  countryCode: 'CM', countryNameEn: 'Cameroon', countryNameFr: 'Cameroun', timezone: 'Africa/Douala', currency: 'XAF',
  dataControllerName: '', dataControllerContact: '', dataProtectionOfficerContact: '', privacyLawName: '', privacyAuthorityName: '', healthAuthorityName: '',
};

export async function loadProfile(fetcher: typeof fetch = fetch): Promise<CountryProfile> {
  try {
    const r = await fetcher(`${getConfig().apiBase}/api/v1/public/profile`);
    if (!r.ok) return DEFAULT_PROFILE;
    const body = (await r.json()) as Partial<CountryProfile> | null;
    return body && typeof body.countryCode === 'string' ? { ...DEFAULT_PROFILE, ...body } : DEFAULT_PROFILE;
  } catch { return DEFAULT_PROFILE; }
}
