# BUILD_CHECKLIST — Anchor Studio

Built by Muse, 2026-12-24. Evidence noted per item. Items are checked only
where verified in this environment; on-device runtime is the author's install
test (no emulator/device was available in the build sandbox).

## Phase 0 — Project foundation
- [x] Android project: Kotlin 2.1.0, Jetpack Compose, Material 3, min SDK 26 — `build.gradle.kts`, `app/build.gradle.kts`, Gradle wrapper included
- [x] Theme: near-black / warm off-white / one accent, dark first-class — `MainActivity.kt`, `ui/Components.kt`
- [x] Five tabs — Course, Gaps, Review, Ask, Publish — plus Settings — `MainActivity.kt`
- [x] Settings: Gemini key in Android Keystore AES-GCM encrypted storage, model persisted — `data/Gemini.kt`, Settings screen

## Phase 1 — Course graph
- [x] SQLite storage: nodes, relationships, concept uses, findings, proposals, versions, editions, AI jobs — `data/Models.kt`
- [x] FTS5 full-text search — `node_fts` virtual table, bm25 ranking, Course tab search
- [x] Permanent node IDs (W3.5, M5.4, APP-F.2, GLOSS:, OUT:); display numbering computed — seed generator + `ExportImport.displayNumber` (unit-tested)
- [x] Seed: full textbook graph — 291 nodes, ~54,700 words, 130 data tables, 130 callouts, from the manuscript DOCX — `assets/course_seed.json`, `tools/make_seed.py`
- [x] Outcomes (9), glossary (32 terms), rulebook (12 rules) as graph nodes — `domain/CourseKnowledge.kt`
- [x] Node versioning with restore — `node_versions` table, node detail history

## Phase 2 — Course tab
- [x] Tree with health badges, search, node detail (blocks, concepts, relationships, findings, versions)
- [x] Block editor: add/edit/reorder/delete, book palette only, persists as new version
- [x] Develop actions (6) returning proposals

## Phase 3 — Gap engine
- [x] Deterministic lint: dangling refs, undefined terms, used-before-taught, meta-prose, drill material/keys, transfer spine, annotated diffs, BPM formula recomputation, threshold consistency, claims discipline, accessibility routes, outcome coverage, captions, duplicate numbering — `domain/Lint.kt`
- [x] Editorial rulebook encoded in lint + AI system contract
- [x] Gap Inbox: type/severity/status filters, scope input, evidence + citations, defer/reject/reopen, draft repair
- [x] First real audit of the seeded book: 47 findings (1 Blocker, 7 Major, 39 Minor) — verified via `tools/AuditMain.kt`

## Phase 4 — AI jobs
- [x] Context-bundle assembly with ID-labeled nodes — `domain/Assist.kt`
- [x] Gemini audit: structured JSON, evidence must quote the node verbatim or the finding is discarded
- [x] Critic pass: second call refutes findings; survivors only
- [x] Repair + Develop drafts: Gemini when a key is set, labeled rule-based drafts otherwise
- [x] Ask: graph-only answers with citations; extractive without key, synthesized with key
- [x] No key / offline: AI jobs queue visibly; nothing fabricated

## Phase 5 — Review tab
- [x] Proposal queue: current vs proposed, editable before accept, rationale, citations, confidence, provenance
- [x] Accept applies as new node version + closes linked finding; Reject; Redraft
- [x] No AI output modifies content without approval — single apply path in `AppState.acceptProposal`

## Phase 6 — Publish tab
- [x] Format pass report computed from graph
- [x] Export DOCX (real OOXML), JSON graph, Markdown — file picker, real files
- [x] Import JSON/DOCX with diff preview; apply only on confirmation; audit reruns
- [x] Edition snapshots with change log; Blocker gate with explicit waiver

## Phase 7 — Verification
- [x] Main sources compile clean, zero errors/warnings — Kotlin 2.1.0 + Compose compiler, 257 classes
- [x] Unit tests: 10/10 pass (formula math, seeded defects, JSON, blocks, graph round-trip, DOCX round-trip, Markdown, retrieval citations, lint, numbering)
- [x] Seeded-defect self-test: 19/20 planted defects caught (pass mark 18) — unit test + Settings screen
- [x] Banned-term scan: zero hits across source, tests, tools, README, Gradle files
- [x] APK packaged and signed: `AnchorStudio-1.0.apk`, 7.6 MB, apksigner verify OK (v2+v3), seed asset + dex present
- [ ] On-device install and click-path — author's device; not available in build sandbox
- [ ] Gradle build in Android Studio — wrapper and build files included; sandbox could not run the Gradle daemon, so the APK was produced by the equivalent manual pipeline (`tools/build-apk.sh`) from the same sources

## Completion gate
1. Checklist verified item by item — yes, with the two device/Studio items above open.
2. Banned-term scan clean — yes, zero hits.
3. Tests passing incl. seeded-defect 19/20 — yes.
4. Every control wired to real logic — yes by construction and compile; device click-path pending install.
5. Persistence / offline / import-export round-trip — persistence and round-trips verified in code and unit tests; offline by design (SQLite + queued AI).
