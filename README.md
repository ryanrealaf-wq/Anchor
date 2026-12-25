# Anchor Studio

Single-purpose Android app for developing, auditing, repairing, formatting, and
publishing *The Anapestic Anchor: Lyrics, Rhythm & Cognitive Poetics*.

Built by Muse after Google AI Studio delivered an empty skeleton. Kotlin +
Jetpack Compose + SQLite (FTS5). No Firebase, no accounts, no analytics.

## What it does

- **Course** — the full textbook as a structured graph: 291 nodes seeded from
  the manuscript (6 weeks / 12 lessons, 13 mechanics chapters, appendices,
  130 data tables + 130 callout boxes, ~54,700 words) plus first-class Outcome, Glossary, and Rulebook
  nodes. Full-text search (FTS5), health badges, node detail with concepts,
  relationships, findings, version history, block editor, Develop actions.
- **Gaps** — deterministic lint engine (dangling refs, undefined terms,
  used-before-taught, meta-prose, drill material/keys, transfer spine,
  annotated diffs, BPM formula recomputation, threshold consistency, claims
  discipline, accessibility routes, outcome coverage, captions, numbering)
  plus optional Gemini AI audit with evidence verification and a critic pass.
- **Review** — every repair/develop draft is a proposal with diff, rationale,
  citations, confidence, and provenance. Accept applies it as a new node
  version. Nothing auto-applies.
- **Ask** — answers only from the graph with node citations; extractive
  without a key, Gemini-synthesized with one.
- **Publish** — format pass, edition snapshots with change logs, blocker
  gate with explicit waiver, export DOCX / JSON graph / Markdown, import
  JSON or DOCX with diff preview before applying.
- **Settings** — Gemini API key (AES-GCM, Android Keystore), model choice,
  seeded-defect self-test, AI job queue.

Offline-first: course, search, audit, review, and publish work with no
connection. AI jobs queue visibly when no key is set; results are never
fabricated. Rule-based drafts are labeled as such.

## Architecture

```
app/src/main/java/com/jose/anchorstudio/
  MainActivity.kt          theme, navigation shell, five tabs + settings
  data/Models.kt           SQLite entities, DAO, FTS5 index
  data/Repository.kt       seeding, relationships, concept uses, FTS, search
  data/Gemini.kt           Keystore-encrypted settings + Gemini API client
  domain/Json.kt           dependency-free JSON reader/writer
  domain/CourseKnowledge.kt outcomes, glossary, thresholds, rulebook
  domain/Lint.kt           deterministic gap engine + seeded-defect self-test
  domain/Assist.kt         retrieval, context bundles, rule-based drafts
  domain/ExportImport.kt   JSON / Markdown / DOCX write + read, numbering
  ui/AppState.kt           state holder; every mutation writes through SQLite
  ui/*Screens.kt           Course, Gaps, Review, Ask, Publish, Settings
app/src/main/assets/course_seed.json   the textbook as a course graph
tools/make_seed.py         regenerates the seed from the DOCX manuscript
```

Node IDs are permanent (`W3.5`, `M5.4`, `APP-F.2`, `CON:`, `GLOSS:`, `OUT:`).
Display numbering is computed from tree position at export, so Part I and
Part II section numbers never collide.

## Data formats

**JSON graph** (`anchor-studio-graph` v1): `{format, version, title, nodes[]}`,
each node `{id, parent, order, type, title, blocks[]}`, each block
`{type, text}` with type in prose/table/callout/verse/diff/formula/caption/heading.
Export → import round-trip is lossless (unit-tested).

**Loading the full textbook:** it is already seeded. To refresh from a newer
manuscript, run `python3 tools/make_seed.py <textbook.docx> app/src/main/assets/course_seed.json`
and reinstall, or import the DOCX in Publish (preview diff, then apply).

## Build

Requires JDK 17 and Android SDK platform 35 / build-tools 35.

```
./gradlew assembleDebug        # APK: app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # lint, formula, JSON, graph/DOCX round-trips
```

Install on device: `adb install app/build/outputs/apk/debug/app-debug.apk`
or copy the APK to the phone and open it (allow install from this source).

## Quality gates

- Seeded-defect self-test: 20 planted defects, lint must catch at least 18
  (Settings → Run self-test; also a unit test).
- Banned-term scan: zero hits for the finished-product law's banned terms.
- Every control exercised; persistence across restart; offline operation;
  import/export round-trip. See BUILD_CHECKLIST.md for verified evidence.
