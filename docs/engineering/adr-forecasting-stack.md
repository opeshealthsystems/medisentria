# ADR: forecasting stack for the first forecasting module (2026-12-09)

Status: PROPOSED for the integration build. It narrows, and does not replace, docs/specifications/v3.14.0/adr/001-forecasting.md (still owned by the analytics lead and architecture integrator; independent public-health review still required).

## Decision

1. The model interface is stack-neutral. `ForecastModel` (Java port, package `analytics`) has `id`, `version`, `requiredInputs`, `minimumHistory`, `maxHorizon` and `predict(series, horizon)`, which returns point estimates with a prediction interval per future period, or refuses with a reason (incomplete series, history too short, horizon too long). An implementation is a pure function of the series it receives.
2. The first and only implementation is `SeasonalNaiveModel`, pure Java with no library dependency: the value one season earlier, with an empirical 80 percent interval taken from the in-sample seasonal differences and widened with the square root of the number of seasons ahead. It is transparent, reproducible and has plain unit tests.
3. **Java suffices for the baseline.** It runs inside the existing service, in the existing transaction, authorisation, audit and backup boundary, with no new runtime, network path, dependency inventory entry or data-residency question.
4. **A Python (or other) service is justified only later and only by evidence**: an approved comparison on held-out synthetic and then real aggregate data showing that a model which cannot reasonably be written in Java beats the baseline by a margin the reviewers accept, and a recorded assessment of its added runtime, availability, security, SBOM and hosting risk. Until then no such service is built.
5. If such a service is ever added it sits behind the same `ForecastModel` port, receives only the purpose-limited aggregate series (no direct database access, no personal data), and goes through the same registry: proposal with documentation and held-out validation, approval by a different person with step-up, monitoring, suspension.

## Governance kept regardless of stack

- Only approved models produce visible forecasts; suspended models show no forecast values, old ones included.
- A run stores model version, the input series (hashed, reproducible), the source watermark from `Indicators`, completeness, horizon, intervals and a fixed disclaimer. Missing or too short history is no forecast, never zero.
- A forecast is a labelled scenario. It is never a confirmed outbreak and never clinical or public-health guidance.
- Monitoring compares past forecasts with what happened; error above the approved tolerance flags the model and a reviewer may suspend it. Flagging alone does not suspend.

## Consequences

- No benchmark of advanced models is claimed. The baseline will be poor wherever behaviour changes; its known limits are shown beside every forecast.
- The series are supplied from reproducible extracts; building period series from the source modules is a later increment (the watermark shows source freshness only).

## Status

Baseline implemented and covered by unit tests and PostgreSQL integration tests; no advanced model is claimed.
