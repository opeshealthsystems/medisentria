"""Validate synthetic Gradle test evidence without exporting test names or payloads."""
import json
import os
from pathlib import Path
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET

MODULES = {"application": "build/test-results/test",
           "healthcore_reuse": "third_party/healthcore/build/test-results/test"}
GUARD = "com.opeshealth.medisentria.EvidenceRevisionRuntimeGuardIntegrationTest"
REQUIRED = ("runtimeGuardRejectsEvidencePolicyPredicateDrift",
            "runtimeGuardRejectsFoundationPolicyPredicateDrift",
            "directIdentitySqlEnforcesTenantIsolationAndClearsScope",
            "directAuditSqlEnforcesTenantIsolationAndRollback",
            "directAccessGrantSqlEnforcesTenantAndParentIsolation",
            "directGeographySqlEnforcesTenantAndVersionIsolation",
            "directFacilitySqlEnforcesTenantAndRevisionIsolation",
            "directTerminologySqlEnforcesTenantAndReleaseIsolation",
            "directEvidenceSqlEnforcesTenantAndFacilityIsolation",
            "legacyMalformedChainsCannotBeReturnedOrCountedAcrossScopes",
            "directEvidenceTextRejectsBlankAndOversizedUtf16",
            "runtimeGuardRejectsEvidenceUniqueKeyDrift",
            "runtimeGuardRejectsEvidenceParentForeignKeyDrift",
            "runtimeGuardRejectsEvidenceNullabilityDrift",
            "runtimeGuardRejectsEvidenceCheckConstraintDrift")
CONCURRENCY_CLASS = "com.opeshealth.medisentria.EvidenceIntegrationTest"
CONCURRENCY = ("competingRevisionsCannotBothWin",
               "concurrentCrossEpisodeEventCollisionRollsBackLosingEpisode",
               "concurrentIdenticalCorrectionReplayDoesNotDuplicateRevision",
               "directSqlCorrectionWaitsForApplicationCorrectionAndRejectsStaleRevision",
               "concurrentIdenticalIdentifiersRemainIsolatedAcrossTenantAndFacility",
               "independentScopesCommitWhileAnotherScopeRollsBack",
               "directSqlCorrectionWaitsForRollbackAndCommits")
INTEGRITY = ("correctionRetractionReplayAndIsolation",
             "directScopedSqlCannotSkipInitialRevisionOrStartRetracted",
             "directScopedSqlCannotSkipCorrectionOrAppendAfterRetraction",
             "malformedHistoricalCodeRejectsReplayCorrectionHistoryAndSnapshotWithoutCrossScopeImpact",
             "historicalSupplementaryCodeLengthUsesTheSameLimitAsCommandValidation",
             "malformedTextCannotEnterEvidenceCommandsAndValidUnicodeRoundTrips",
             "malformedHistoricalActorCannotBeHiddenByLaterValidCorrection")
REQUIRED_CLASSES = (dict.fromkeys(REQUIRED, GUARD) | dict.fromkeys(CONCURRENCY, CONCURRENCY_CLASS)
                    | dict.fromkeys(INTEGRITY, CONCURRENCY_CLASS))
COUNTS = ("tests", "failures", "errors", "skipped")


def collect(directory):
    totals = dict.fromkeys(COUNTS, 0)
    matches = {name: [] for name in REQUIRED_CLASSES}
    valid = invalid = 0
    for report in sorted(directory.glob("TEST-*.xml")):
        try:
            suite = ET.parse(report).getroot()
            declared = {key: int(suite.attrib[key]) for key in COUNTS}
            cases = suite.findall("testcase")
            actual = {"tests": len(cases), "failures": 0, "errors": 0, "skipped": 0}
            found = []
            for case in cases:
                states = [key for key in ("failure", "error", "skipped") if case.find(key) is not None]
                if len(states) > 1:
                    raise ValueError("ambiguous testcase outcome")
                state = states[0] if states else "passed"
                if states:
                    actual[{"failure": "failures", "error": "errors", "skipped": "skipped"}[state]] += 1
                name = case.get("name", "").removesuffix("()")
                if name in REQUIRED_CLASSES and case.get("classname") == REQUIRED_CLASSES[name]:
                    found.append((name, state))
            if suite.tag != "testsuite" or declared != actual:
                raise ValueError("inconsistent report counters")
        except (OSError, ET.ParseError, KeyError, ValueError):
            invalid += 1
            continue
        valid += 1
        for key in COUNTS:
            totals[key] += actual[key]
        for name, state in found:
            matches[name].append(state)
    status = "partial" if invalid and valid else "invalid" if invalid else "present" if valid else "missing"
    return {"status": status, "valid_files": valid, "invalid_files": invalid,
            "counts": totals if valid else None}, matches


def evidence(root, regression):
    reports = {}
    checks = {}
    for module, relative in MODULES.items():
        reports[module], matches = collect(root / relative)
        if module == "application":
            checks = {name: states[0] if len(states) == 1 else "duplicate" if states else "missing"
                      for name, states in matches.items()}
    verified = regression == "success" and all(
        report["status"] == "present" and report["counts"]["tests"] > 0
        and report["counts"]["failures"] == report["counts"]["errors"] == report["counts"]["skipped"] == 0
        for report in reports.values()) and all(state == "passed" for state in checks.values())
    return {"schema_version": 1, "regression_step": regression if regression in
            {"success", "failure", "skipped", "cancelled"} else "unknown",
            "modules": reports, "required_guard_regressions": {name: checks[name] for name in REQUIRED},
            "required_concurrency_regressions": {name: checks[name] for name in CONCURRENCY},
            "required_evidence_integrity_regressions": {name: checks[name] for name in INTEGRITY},
            "evidence_verified": verified, "scope": "component test evidence only; not a release decision"}


class EvidenceTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)

    def put(self, module, filename, cases, failures=0, errors=0, skipped=0):
        directory = self.root / MODULES[module]
        directory.mkdir(parents=True, exist_ok=True)
        (directory / filename).write_text(f'<testsuite tests="{len(cases)}" failures="{failures}" errors="{errors}" skipped="{skipped}">' + ''.join(cases) + '<system-out>PRIVATE_TEST_MARKER</system-out></testsuite>')

    def good(self):
        self.put("application", "TEST-guard.xml", [f'<testcase classname="{GUARD}" name="{name}()"/>' for name in REQUIRED])
        self.put("application", "TEST-concurrency.xml", [f'<testcase classname="{CONCURRENCY_CLASS}" name="{name}()"/>' for name in CONCURRENCY])
        self.put("application", "TEST-integrity.xml", [f'<testcase classname="{CONCURRENCY_CLASS}" name="{name}()"/>' for name in INTEGRITY])
        self.put("healthcore_reuse", "TEST-reuse.xml", ['<testcase classname="PRIVATE_TEST_MARKER" name="PRIVATE_TEST_MARKER"/>'])

    def test_complete_evidence_and_no_payload_leak(self):
        self.good()
        result = evidence(self.root, "success")
        self.assertTrue(result["evidence_verified"])
        self.assertNotIn("PRIVATE_TEST_MARKER", json.dumps(result))

    def test_missing_module_and_failed_step(self):
        self.good()
        (self.root / MODULES["healthcore_reuse"] / "TEST-reuse.xml").unlink()
        self.assertFalse(evidence(self.root, "success")["evidence_verified"])
        self.assertIsNone(evidence(self.root, "failure")["modules"]["healthcore_reuse"]["counts"])

    def test_skipped_guard_is_not_passed(self):
        self.good()
        self.put("application", "TEST-guard.xml", [f'<testcase classname="{GUARD}" name="{name}()">' + ("<skipped/>" if name == REQUIRED[0] else "") + "</testcase>" for name in REQUIRED], skipped=1)
        self.assertFalse(evidence(self.root, "success")["evidence_verified"])
        self.assertEqual(evidence(self.root, "success")["required_guard_regressions"][REQUIRED[0]], "skipped")

    def test_nonmandatory_skips_prevent_complete_component_evidence(self):
        for module in MODULES:
            with self.subTest(module=module):
                self.good()
                self.put(module, "TEST-extra.xml", [
                    '<testcase classname="SyntheticAdditional" name="completed"/>',
                    '<testcase classname="SyntheticAdditional" name="notExecuted"><skipped/></testcase>'], skipped=1)
                result = evidence(self.root, "success")
                self.assertFalse(result["evidence_verified"])
                self.assertEqual(result["regression_step"], "success")
                self.assertEqual(result["modules"][module]["status"], "present")
                self.assertEqual(result["modules"][module]["counts"]["skipped"], 1)
                self.assertEqual(dict.fromkeys(REQUIRED, "passed"), result["required_guard_regressions"])
                self.assertEqual(dict.fromkeys(CONCURRENCY, "passed"), result["required_concurrency_regressions"])
                # Remove only the synthetic extra report before exercising the other module.
                (self.root / MODULES[module] / "TEST-extra.xml").unlink()
                self.assertTrue(evidence(self.root, "success")["evidence_verified"])

    def test_missing_or_skipped_direct_sql_proofs_are_rejected(self):
        for required in REQUIRED[2:]:
            with self.subTest(required=required):
                self.good()
                self.put("application", "TEST-guard.xml", [f'<testcase classname="{GUARD}" name="{name}()"/>' for name in REQUIRED if name != required])
                result = evidence(self.root, "success")
                self.assertEqual(result["required_guard_regressions"][required], "missing")
                self.assertFalse(result["evidence_verified"])
                self.put("application", "TEST-guard.xml", [f'<testcase classname="{GUARD}" name="{name}()">' + ("<skipped/>" if name == required else "") + "</testcase>" for name in REQUIRED], skipped=1)
                result = evidence(self.root, "success")
                self.assertEqual(result["required_guard_regressions"][required], "skipped")
                self.assertFalse(result["evidence_verified"])

    def test_inconsistent_xml_is_partial(self):
        self.good()
        self.put("application", "TEST-invalid.xml", ['<testcase/>'], failures=1)
        result = evidence(self.root, "success")
        self.assertEqual(result["modules"]["application"]["status"], "partial")
        self.assertFalse(result["evidence_verified"])

    def test_duplicate_guard_and_unsuccessful_step(self):
        self.good()
        self.assertFalse(evidence(self.root, "failure")["evidence_verified"])
        self.put("application", "TEST-duplicate.xml", [f'<testcase classname="{GUARD}" name="{REQUIRED[0]}()"/>'])
        result = evidence(self.root, "success")
        self.assertEqual(result["required_guard_regressions"][REQUIRED[0]], "duplicate")
        self.assertFalse(result["evidence_verified"])


    def test_concurrency_proofs_must_pass_in_application(self):
        for required in CONCURRENCY:
            for scenario in ("missing", "skipped", "failure", "error", "wrong_class", "wrong_module", "duplicate"):
                with self.subTest(required=required, scenario=scenario):
                    self.good()
                    cases = [f'<testcase classname="{CONCURRENCY_CLASS}" name="{name}()"/>' for name in CONCURRENCY if name != required]
                    correct = f'<testcase classname="{CONCURRENCY_CLASS}" name="{required}()"'
                    if scenario in ("skipped", "failure", "error"):
                        cases.append(correct + f'><{scenario}/></testcase>')
                    elif scenario == "wrong_class":
                        cases.append(f'<testcase classname="{GUARD}" name="{required}()"/>')
                    elif scenario == "wrong_module":
                        self.put("healthcore_reuse", "TEST-reuse.xml", [correct + '/>'])
                    elif scenario == "duplicate":
                        cases.extend([correct + '/>', correct + '/>'])
                    self.put("application", "TEST-concurrency.xml", cases,
                             failures=int(scenario == "failure"), errors=int(scenario == "error"), skipped=int(scenario == "skipped"))
                    result = evidence(self.root, "success")
                    self.assertFalse(result["evidence_verified"])
                    expected = "missing" if scenario in ("wrong_class", "wrong_module") else scenario
                    self.assertEqual(expected, result["required_concurrency_regressions"][required])

    def test_evidence_integrity_proofs_are_mandatory(self):
        for required in INTEGRITY:
            for scenario in ("missing", "skipped", "failure", "error", "wrong_class", "wrong_module", "duplicate"):
                with self.subTest(required=required, scenario=scenario):
                    self.good()
                    cases = [f'<testcase classname="{CONCURRENCY_CLASS}" name="{name}()"/>' for name in INTEGRITY if name != required]
                    correct = f'<testcase classname="{CONCURRENCY_CLASS}" name="{required}()"'
                    if scenario in ("skipped", "failure", "error"):
                        cases.append(correct + f'><{scenario}/></testcase>')
                    elif scenario == "wrong_class":
                        cases.append(f'<testcase classname="{GUARD}" name="{required}()"/>')
                    elif scenario == "wrong_module":
                        self.put("healthcore_reuse", "TEST-reuse.xml", [correct + '/>'])
                    elif scenario == "duplicate":
                        cases.extend([correct + '/>', correct + '/>'])
                    self.put("application", "TEST-integrity.xml", cases,
                             failures=int(scenario == "failure"), errors=int(scenario == "error"), skipped=int(scenario == "skipped"))
                    result = evidence(self.root, "success")
                    self.assertFalse(result["evidence_verified"])
                    expected = "missing" if scenario in ("wrong_class", "wrong_module") else scenario
                    self.assertEqual(expected, result["required_evidence_integrity_regressions"][required])

    def test_all_concurrency_proofs_report_passed(self):
        self.good()
        result = evidence(self.root, "success")
        self.assertTrue(result["evidence_verified"])
        self.assertEqual(dict.fromkeys(CONCURRENCY, "passed"), result["required_concurrency_regressions"])
        self.assertEqual(dict.fromkeys(INTEGRITY, "passed"), result["required_evidence_integrity_regressions"])


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]])
    else:
        outcome = os.environ.get("REGRESSION_OUTCOME", "unknown")
        result = evidence(Path.cwd(), outcome)
        payload = json.dumps(result, indent=2) + "\n"
        destination = Path(sys.argv[1])
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_text(payload, encoding="utf-8")
        if os.environ.get("GITHUB_STEP_SUMMARY"):
            with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
                summary.write("## Synthetic test evidence\n\n```json\n" + payload + "```\n")
        print(payload, end="")
        sys.exit(0 if outcome != "success" or result["evidence_verified"] else 1)
