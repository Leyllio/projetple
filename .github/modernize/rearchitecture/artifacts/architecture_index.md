# Architecture Index

## Implementation Guide

This index is not the full contract. Do not implement from this file alone; follow the artifact paths below.

### Global artifacts

- `unit_graph.yaml`
  - who reads: all implementation workers
  - use for: unit boundaries, entrypoints, dependencies, exported signatures, shared references
  - consume: filter to the assigned unit name and follow source anchors only as discovery evidence
- `migration_boundary.yaml`
  - who reads: all implementation workers
  - use for: implementation scope
  - consume: `must_rewrite` is scope; for this analysis request it is empty and source anchors are not targets
- `wire_contracts.yaml`
  - who reads: workers touching external or file contracts
  - use for: CLI and data contracts, frozen shapes, semantic divergence
  - consume: filter rows where `unit == <assigned unit>`
- `shared_modules.yaml`
  - who reads: workers using shared modules
  - use for: shared field whitelist and migration strategy
  - consume: filter rows where `used_by_units` contains `<assigned unit>`
- `cross_unit_state.yaml`
  - who reads: workers touching file or cache handoffs
  - use for: implicit state passed between units
  - consume: filter flows where `writer.unit == <assigned unit>` or `reader.unit == <assigned unit>`
- `project-structure.md`, `tech-stack.md`, `data-model.md`
  - who reads: all workers
  - use for: project layers, existing stack, and existing record/file shapes

### Unit: pipeline-all

- external trigger: CLI `ple.Main all <rawInput> <baseOutput>`
- must read:
  - `units/pipeline-all/behavior.yaml`
  - `units/pipeline-all/bindings.yaml`
  - `units/pipeline-all/unit_decomposition.yaml`
- relevant global rows:
  - `wire_contracts.yaml`: `unit: pipeline-all`
  - `shared_modules.yaml`: no direct shared rows
  - `cross_unit_state.yaml`: no direct writer/reader row
- before DONE report: artifacts_read, implemented_must_preserve, unresolved_or_deferred, verification evidence

### Unit: cleaning-job

- external trigger: CLI `ple.Main clean <rawInput> <temporaryLines> <temporaryGames> <output>`
- must read:
  - `units/cleaning-job/behavior.yaml`
  - `units/cleaning-job/bindings.yaml`
  - `units/cleaning-job/unit_decomposition.yaml`
- relevant global rows:
  - `wire_contracts.yaml`: `unit: cleaning-job`
  - `shared_modules.yaml`: `used_by_units` contains `cleaning-job`
  - `cross_unit_state.yaml`: flows with `cleaning-job` as writer or reader
- before DONE report: artifacts_read, implemented_must_preserve, unresolved_or_deferred, verification evidence

### Unit: graph-job

- external trigger: CLI `ple.Main graph <cleanInput> <nodesOutput> <edgesOutput>`
- must read:
  - `units/graph-job/behavior.yaml`
  - `units/graph-job/bindings.yaml`
  - `units/graph-job/unit_decomposition.yaml`
- relevant global rows:
  - `wire_contracts.yaml`: `unit: graph-job`
  - `shared_modules.yaml`: `used_by_units` contains `graph-job`
  - `cross_unit_state.yaml`: flows with `graph-job` as writer or reader
- before DONE report: artifacts_read, implemented_must_preserve, unresolved_or_deferred, verification evidence

### Unit: stats-job

- external trigger: CLI `ple.Main stats <nodesDir> <edgesDir> <output> <cacheFile>`
- must read:
  - `units/stats-job/behavior.yaml`
  - `units/stats-job/bindings.yaml`
  - `units/stats-job/unit_decomposition.yaml`
- relevant global rows:
  - `wire_contracts.yaml`: `unit: stats-job`
  - `shared_modules.yaml`: no direct shared row
  - `cross_unit_state.yaml`: flows with `stats-job` as writer or reader
- before DONE report: artifacts_read, implemented_must_preserve, unresolved_or_deferred, verification evidence

### Unit: python-analysis

- external trigger: CLI `python3 python/analyse.py [--chi2] [--details] <stats-csv> [output.svg|output.png]`
- must read:
  - `units/python-analysis/behavior.yaml`
  - `units/python-analysis/bindings.yaml`
  - `units/python-analysis/unit_decomposition.yaml`
- relevant global rows:
  - `wire_contracts.yaml`: `unit: python-analysis`
  - `shared_modules.yaml`: no direct shared row
  - `cross_unit_state.yaml`: flows with `python-analysis` as writer or reader
- before DONE report: artifacts_read, implemented_must_preserve, unresolved_or_deferred, verification evidence
