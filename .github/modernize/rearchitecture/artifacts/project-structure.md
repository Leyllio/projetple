# Project Structure

## Project type

CLI/batch data-processing project with no HTTP frontend or service API.

## Top-level modules

- `src/main/java/ple/`: Java/Hadoop implementation
- `src/test/java/ple/common/`: JUnit unit tests
- `python/`: local statistical analysis CLI
- `data/`: sample and generated datasets/results
- `report/` and `slides/`: documentation deliverables
- `PLAN/`, `docs/`: project planning and statistical documentation

## Java package breakdown

- `ple` — CLI dispatcher and Hadoop Tool entrypoint
- `ple.cleaning` — raw JSON normalization and exact/mirror deduplication
- `ple.graph` — node and edge match-up graph generation
- `ple.stats` — node/edge merge and observed-versus-predicted statistics
- `ple.common` — parser, record, configuration, archetype, writable, and job utilities

## Layer view

- Entry-point/dispatch: `src/main/java/ple/Main.java`
- Job orchestration: cleaning, graph, and stats job classes
- MapReduce mappers/reducers: nested classes in each job
- Shared domain/data helpers: `ple.common`
- Local presentation/analysis: `python/analyse.py`

## Entry points

- `ple.Main.main` dispatches `clean`, `graph`, `stats`, and `all`
- Standalone `CleaningJob.main`, `GraphJob.main`, and `StatsJob.main`
- `python/analyse.py` is a standalone argparse CLI

## Functional areas

- Raw-data parsing and normalization
- Exact and temporal/mirror deduplication
- Archetype node generation
- Canonical non-directed edge generation
- Observed/predicted match-up statistics
- Local regression, chi-square, residual, and SVG/PNG analysis
- LSD/HDFS deployment and execution scripts

## Key source counts

- Java main sources: 10 files, 1456 lines
- Java test sources: 2 files, 128 lines
- Python sources: 1 file, 232 lines
- Script and Maven tooling: `pom.xml`, `run_pipeline.sh`, `deploy_lsd.sh`, `test_script.py`

## Key configuration files

- `pom.xml` — Maven dependencies, Java release, shading, and test plugins
- `README.md` — build and Hadoop execution contract
- `run_pipeline.sh` — LSD/HDFS data copy and pipeline launch
- `deploy_lsd.sh` — cluster deployment helper
- `test_script.py` — optional local pipeline and Python analysis smoke tests
