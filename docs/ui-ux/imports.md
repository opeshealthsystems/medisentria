# Imports (`/imports`) — user guide

The Imports page lets hospitals and health institutions load registry and aggregate data in bulk:
download a template, fill it in a spreadsheet, upload it, have another person review it, and only then save it.
It is a cross-cutting administration tool, not one of the 60 specified modules, so it is not listed in `routes.json`;
`apps/web/src/routes.test.ts` (`CROSS_CUTTING`) checks that it never shadows a contract path.
Administrative areas (`/administrative-areas`) and code sets (`/code-sets`) keep their own import pages; the Imports page links to them.

## Data sets

| Data set | Saved through | Who can upload (role / purpose) | Scope of each row |
|---|---|---|---|
| Facility registry submissions | facility registration (`FacilityService.submit`), still verified and activated by a registry steward | `import_officer` + `facility_registrar` / `registry_management` | whole tenant |
| Health worker invitations | `HealthWorkerService.invite` (invitation is not verification) | `import_officer` + `facility_admin` / `workforce_registry` | facility in the row |
| Community health worker roster | `HealthWorkerService.invite` with cadre `CHW` | as above | facility in the row |
| Population denominators | one proposed version (`PopulationService.propose`), approved separately | `import_officer` + `population_steward` / `population_denominators` | whole tenant |
| Commodity stock snapshots | `CommodityService.receive` | `import_officer` + `logistics_officer` / `commodity_monitoring` | facility in the row |

Not offered (no governed aggregate write path exists yet, or the data is patient-level): aggregate notifiable-disease counts
(case signals are patient-linked) and immunisation coverage aggregates (doses are person-level). No patient-identifiable data can be imported.

## Templates

Each template is CSV (UTF-8 with byte-order mark, so spreadsheet software shows accents correctly) with a header row of column
keys and one synthetic example row (values contain `SYN-EXAMPLE`). Delete the example row: if it is uploaded unchanged the row is refused.
The **guide** download lists every column with its English and French label, type, whether it is required, its format (ISO dates
`YYYY-MM-DD`, date-times `2026-01-31T08:00:00Z`, allowed codes) and an example. XLSX is not offered: no vetted spreadsheet library is a dependency.
Comma or semicolon separators are both accepted.

## Upload, review and save

1. **Upload** (at most 2 MB and 5000 rows). The file is staged as a batch; nothing is written to live records.
   Unknown, missing or duplicated columns refuse the whole file. The same file cannot be staged again while a copy is waiting or saved.
2. **Checks** run on the server for every row: required cells, types and formats, allowed codes, references (published geography,
   registered facility, authority registry), duplicates inside the file and against existing records, and scope
   (tenant-wide grant, or a grant for the facility named in the row).
   Status becomes *Waiting for review* or *Has problems*. The **Problems** tab lists each line with plain-language reasons and
   **Download problem report** gives every failing line (formula-like cells are neutralised against CSV injection).
3. **Review**: a person with `import_reviewer` (and step-up sign-in), who did not upload the file and who also holds the module's own
   write role, approves or rejects. Approval re-runs every check, then saves all rows through the module's own service in one transaction:
   all rows or none. A batch can be saved only once (concurrent approvals: exactly one wins). If the module refuses a row, the batch
   becomes *Could not be saved* with the row number and reason, and nothing is written.
4. Every upload, decision, save, failure and report download is in the audit trail.

## Known gaps (PARTIAL)

- The sidebar entry is shown from tenant-scope grants; a facility-scoped officer can use the API but must open `/imports` directly.
- Reviewers commit in their own name, so they need the module write role as well as `import_reviewer`.
- Rejection reasons are a fixed short list. All eight national release gates remain OPEN.
