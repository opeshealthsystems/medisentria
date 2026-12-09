#!/usr/bin/env python3
"""Offline checks only; not full application tests or OpenAPI certification."""
from pathlib import Path
import csv
import hashlib
import json

root = Path(__file__).resolve().parents[1]
spec = root / "docs/specifications/v3.14.0"

def read(p):
    return json.loads(p.read_text(encoding="utf-8"))

def require(condition, message):
    if not condition:
        raise SystemExit(message)

def digest(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()

require(digest(spec / "master.json") == "28077a0156bbcd30738975c31fff6b5e410495337d7614fd40ca87b4d952fd30", "Master checksum mismatch")
require(digest(root / "gradle/wrapper/gradle-wrapper.jar") == "423cb469ccc0ecc31f0e4e1c309976198ccb734cdcbb7029d4bda0f18f57e8d9", "Wrapper checksum mismatch")
props = (root / "gradle/wrapper/gradle-wrapper.properties").read_text()
require("distributionSha256Sum=72f44c9f8ebcb1af43838f45ee5c4aa9c5444898b3468ab3f4af7b6076c5bc3f" in props, "Distribution checksum missing")
master = read(spec / "master.json")
index = read(spec / "product-index.json")
scope = read(spec / "scope.json")
require(master["document"]["version"] == "3.14.0" and len(master["module_catalog"]) == 100 and len(master["acceptance_scenarios"]) == 325, "Master inventory mismatch")
require(len(master["release_gates"]) == 8 and all(g["status"] == "open" for g in master["release_gates"]), "Baseline release gates changed")
applicable = {m["id"] for m in master["module_catalog"] if m["product"] != "MEDIFINIA"}
require(len(applicable) == 60 and {m["id"] for m in index["modules"]} == applicable, "Product scope mismatch")
require({s["id"] for s in index["top_level_acceptance_scenarios"]} == {s["id"] for s in master["acceptance_scenarios"] if s["module"] in applicable} and len(index["top_level_acceptance_scenarios"]) == 203, "Product scenario mismatch")
expected = [["CORE-01", "CORE-03", "CORE-06", "CORE-07", "CORE-09", "CORE-17"], ["MS-03", "MS-04", "MS-05", "MS-10", "MS-11", "MS-01", "MS-34", "MS-36"]]
require(len(scope["increments"]) == 2, "Unexpected increment count")
seen = set()
trace_expected = set()
for inc, ids, total in zip(scope["increments"], expected, [21, 25]):
    require([m["module_id"] for m in inc["modules"]] == ids, "Increment scope changed")
    require(sum(len(m["top_level_scenarios"]) for m in inc["modules"]) == total == inc["top_level_scenario_count"], "Scenario count changed")
    for m in inc["modules"]:
        mid = m["module_id"]
        actual = {s["id"] for s in master["acceptance_scenarios"] if s["module"] == mid}
        require({s["id"] for s in m["top_level_scenarios"]} == actual, f"Scenario mismatch: {mid}")
        pages = {p["legacy_page_id"] for p in master["legacy_page_mapping"] if p["module_id"] == mid}
        require(set(m["legacy_page_ids"]) == pages, f"Legacy page mismatch: {mid}")
        legacy = {t["id"] for t in master["legacy_v2_requirements"]["acceptance_tests"] if t["requirement"] in pages}
        require(set(m["legacy_page_test_ids"]) == legacy, f"Legacy test mismatch: {mid}")
        trace_expected.update((mid, sid) for sid in actual | legacy)
        seen.add(mid)
deferred = scope["deferred"]
later = set(deferred["shared_module_ids"] + deferred["medisentria_module_ids"])
require(seen.isdisjoint(later) and seen | later == applicable, "Deferred scope mismatch")
require(set(deferred["medifinia_only_module_ids"]) == {m["id"] for m in master["module_catalog"] if m["product"] == "MEDIFINIA"}, "Other-product scope mismatch")
with (spec / "traceability.csv").open(encoding="utf-8", newline="") as f:
    actual = {(r["module_id"], r["scenario_id"]) for r in csv.DictReader(f)}
require(trace_expected <= actual, "Traceability row missing")
contracts = spec / "contracts"
for name in ("ohn.openapi.json", "dhis2.openapi.json"):
    api = read(contracts / name)
    require(api["openapi"] == "3.1.0" and all(s["url"].endswith(".invalid") for s in api["servers"]), "Unexpected contract server/version")
    require("partnerOAuth" in api["components"]["securitySchemes"] and "mutualTLS" in api["components"]["securitySchemes"], "Security contract missing")
for p in (contracts / "examples").glob("*.json"):
    example = read(p)
    require(example.get("synthetic") is True and example.get("official_acceptance") is not True, f"Unsafe fixture: {p.name}")
sample = read(contracts / "examples/ohn-amended-lab.json")
# The sample contains ASCII keys/values, integer versions and no floats.
canonical = json.dumps(sample["payload"], sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode()
require(hashlib.sha256(canonical).hexdigest() == sample["payload_hash"], "Synthetic payload hash mismatch")
negative = read(contracts / "examples/dhis2-incomplete-negative.json")
require(negative["complete"] is False and negative["data_values"][0]["value"] is None, "Missing report value converted to zero")
print("Handoff integrity checks passed: baseline and wrapper hashes, scope, legacy traceability and mock contract metadata/hash. Not full application or OpenAPI validation.")
