# Tech Stack

## Languages and runtimes

- Java source/target release: 8 (`maven.compiler.release`)
- Python: Python 3 script
- Bash: LSD/HDFS deployment and execution scripts

## Java framework and libraries

- Apache Hadoop 2.7.3
  - `hadoop-common`
  - `hadoop-mapreduce-client-core`
- Jackson Databind 2.21.4
- JUnit 4.13.2

## Build and packaging

- Maven artifact: `ple:ple-projet:1.0-SNAPSHOT`
- Maven Compiler Plugin 3.14.1
- Maven Resources Plugin 4.0.0
- Maven Jar Plugin 3.4.2
- Maven Shade Plugin 3.6.0
- Maven Surefire Plugin 3.2.5
- Shade output: `target/ple-projet.jar`
- Shade manifest main class: `ple.Main`

## Hadoop runtime conventions

- Hadoop `Tool`/`ToolRunner` CLI
- MapReduce `Job`, `Mapper`, `Reducer`, `Combiner`
- Hadoop `Configuration`
- Hadoop DistributedCache
- HDFS `FileSystem` and `Path`
- Optional Gzip intermediate output
- Java 8 compatibility

## Python dependencies

- Python standard library: `argparse`, `csv`, `sys`
- Matplotlib, declared in `requirements.txt`, for PNG output
- SVG output requires no third-party package

## Runtime configuration

Hadoop configuration keys used by the implementation:

- `ple.time.window.ms` — default `5000`
- `ple.time.tolerance.ms` — default `3000`
- `ple.archetype.sizes` — default `1`
- `ple.archetype.hex` — default `false`
- `ple.deck.size` — default `8`
- `ple.reducers` — fixed override
- `ple.reducer.bytes` — default `268435456`
- `ple.reducers.max` — default `200`
- `ple.compress.intermediate` — default `false`

## Platform assumptions

- LSD/HDFS environment
- Hadoop classpath available for cluster and local execution
- Java native Hadoop library path may be required
- Master dataset is external to the repository and accessed through HDFS
