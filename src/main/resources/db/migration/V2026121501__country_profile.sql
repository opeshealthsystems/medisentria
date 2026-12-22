-- One product for many countries: the country is chosen per installation (docs/release/country-profile.md) and enforced by the application.
-- The database keeps checking the shape of each value. Existing rows satisfy the wider checks.
alter table loc_release drop constraint loc_release_jurisdiction_check, add constraint loc_release_jurisdiction_check check(jurisdiction ~ '^[A-Z]{2}$');
alter table loc_release drop constraint loc_release_timezone_check, add constraint loc_release_timezone_check check(length(timezone) between 3 and 40);
alter table loc_release drop constraint loc_release_currency_check, add constraint loc_release_currency_check check(currency ~ '^[A-Z]{3}$');
alter table loc_release drop constraint loc_release_currency_minor_units_check, add constraint loc_release_currency_minor_units_check check(currency_minor_units between 0 and 4 and (currency not in ('XAF','XOF') or currency_minor_units=0));
alter table loc_label drop constraint loc_label_locale_check, add constraint loc_label_locale_check check(locale ~ '^(en|fr)-[A-Z]{2}$');
alter table geography_version drop constraint geography_version_country_code_check, add constraint geography_version_country_code_check check(country_code ~ '^[A-Z]{2}$');
