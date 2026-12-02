# Data Model

## Core record

`GameRecord` is the internal nine-field tab-separated representation:

1. `playerA`
2. `playerB`
3. `deckA`
4. `deckB`
5. `round`
6. `time`
7. `winner`
8. `bucketOne`
9. `bucketTwo`

Source: `src/main/java/ple/common/GameRecord.java:3`

The final cleaning output serializes these fields as a JSON object per line. Internal cleaning
stages continue to use the tab-separated `GameRecord.toLine()` representation.

## Raw input variants

The parser accepts object, nested-object, array-of-player, and hexadecimal-deck representations. It identifies:

- two deck candidates containing the configured deck size
- player identifiers
- round
- date/time
- winner

Source: `src/main/java/ple/common/JsonGameParser.java:25`

## Key entities

- `JsonGameParser` — tolerant JSON-to-`GameRecord` extraction
- `GameRecord` — canonicalized internal match representation
- `Archetypes` — subset and canonical card-key generation
- `CountsWritable` — node/edge aggregate `(count, winU, winV)`
- `StatsMapper` row — `(u, v, count, winU, winV, countU, countV, prediction)`

## Relationships

- Raw JSON produces exactly one `GameRecord`
- `GameRecord` feeds cleaning and graph jobs
- Cleaned `GameRecord` rows feed archetype node and edge records
- Node and edge aggregate outputs feed the stats cache and stats mapper
- Stats rows feed the Python analysis CLI

## File contracts

- Cleaning intermediate output: tab-separated `GameRecord.toLine()`
- Final cleaning output: one normalized JSON object per line
- Node output: `archetype TAB count TAB winU TAB winV`
- Edge output: `canonicalA;canonicalB TAB count TAB winU TAB winV`
- Stats output: `u;v;count;winU;winV;countU;countV;prediction`
- Node cache: `archetype TAB count`
