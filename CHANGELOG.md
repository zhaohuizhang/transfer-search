# Changelog

All notable changes to this project will be documented in this file.

## [1.3.0] - 2026-12-03

### Added
- **Contact Update & Delete**:
  - `PUT /contacts/{id}` full update: `id` / `userId` / `createTime` are immutable,
    `userId` must match the record owner, and `contactPinyin` / `contactInitial`
    are always recomputed from the new `contactName` (张三 → 李四 = `lisi` / `ls`).
  - `DELETE /contacts/{id}?userId=` hard-deletes the row, publishes a `DELETE`
    sync event and removes the contact from `recent:contact-ids:{userId}` and
    `freq:contacts:{userId}`. MySQL / Kafka / Elasticsearch / Redis are cleaned
    on write instead of relying on read-time stale removal.
  - Idempotent delete: a successful delete writes `deleted:contact:{userId}:{id}`
    for 24h (`search.contact.delete-idempotency-hours`), so repeated calls return
    `204`; an id that never existed returns `404 CONTACT_NOT_FOUND`.
  - Minimal structured error contract (`{code,message}`): `CONTACT_NOT_FOUND`,
    `INVALID_ARGUMENT`, `SEARCH_UNAVAILABLE`, `INTERNAL_ERROR`.
- `ContactSyncEvent` with `UPSERT` / `DELETE`, dispatched by the consumer.
- ES delete is performed through the entity so the `@Routing("userId")` routing
  is applied; deleting by id alone would miss the shard and leave the document
  searchable.

### Changed
- **BREAKING**: the `contact-sync` message body changes from a bare
  `ContactDocument` to `ContactSyncEvent{type, payload}`.
  Compatibility period: the consumer still accepts legacy bare `ContactDocument`
  messages and treats them as `UPSERT`. Roll out **consumers first, then
  producers** — an old consumer cannot deserialize the new event and would drop
  the ES update.
- Consumer no longer swallows Elasticsearch failures; retryable exceptions are
  rethrown for Kafka retry (bounded by the container retry policy; DLT/outbox is
  out of scope for this release), malformed/unknown payloads are logged and skipped.

### Fixed
- Contact search could keep returning deleted contacts because ES deletes lacked
  the user routing.

## [1.2.0] - 2026-12-03

### Added
- **Transfer Home Screen Recommendations**:
  - New `GET /contacts/recommend?userId=&limit=&scene=` returning the most likely transfer
    contacts for a user without any keyword.
  - Three-stage degradation: Redis behavior signals → MySQL newly-added contacts → empty result.
    Redis outages degrade silently instead of failing the home screen.
  - Scoring `recent-weight * exp(-Δdays/tau-days) + freq-weight * log(1 + 30d count)`,
    tunable via `search.recommend.*` in `application.yml`.
  - `source` (BEHAVIOR / MIXED / FALLBACK / EMPTY) and per-item `recommendReason`
    for UI labels and degradation metrics.
  - `POST /contacts/transfer-event` as the behavior-signal write path.
  - New `freq:contacts:{userId}` ZSet tracking 30-day transfer frequency.

### Changed
- **BREAKING**: `recent:contacts:{userId}` was name-based and is replaced by
  `recent:contact-ids:{userId}` with `contactId` members, so duplicate names no longer
  collide and details can be resolved. `GET /contacts/recent` now returns contact ids.
- Recent-contact boosting in Elasticsearch now uses a single `ids` query on the document
  `_id` instead of N term filters on the non-existent `contactName.keyword` sub-field.
- Contact responses from the recommender expose only a masked account number
  (`****` + last 4 digits).
- `addRecentContact(userId, contactName)` now resolves the name to a `contactId`
  before recording the event.

### Fixed
- `UnfinishedStubbing`-prone test setup replaced by pre-built `TypedTuple` fixtures.
- Redis recent-contact keys now have TTLs and are trimmed to 50 entries per user.

## [1.1.0] - 2026-03-24

### Added
- **Banking-Grade Pinyin Search (Advanced)**:
  - Support for Chinese, full Pinyin, Pinyin initials, and mixed-input searching.
  - Prefix matching via `edge_ngram` for instant feedback.
  - Fuzzy matching (Levenshtein distance) for Pinyin typo tolerance.
  - Autocomplete (Suggest) API using Elasticsearch Completion Suggester.
- **Observability & Debugging**:
  - New `SearchResponseDTO` providing metadata: latentcy (`took`), search `dsl`, and `matchedFields`.
  - Analyze API (`GET /contacts/analyze`) for real-time pinyin tokenization inspection.
- **Large-Scale Validation**:
  - High-performance data generation script (Python) supporting 10,000+ records.
  - Mass-scale verification results (100% success rate on 10k data).
- **Documentation**:
  - Comprehensive `test_guide.md` for functional verification.
  - Updated `README.md` with search principles and architecture.

### Fixed
- Mapping issue for `completion` field in Elasticsearch.
- Duplicate entry errors in MySQL caused by millisecond-level ID collisions in parallel imports.
- Missing imports and package declarations in `ContactSearchRepository`.
- Unused imports across service and repository layers.

### Modified
- Standardized search results format across `ContactService` and `VoiceService`.
- Enhanced `ContactSearchRepository` with weighted scoring (`function_score`) to prioritize exact matches and frequent contacts.

## [1.0.0] - Initial Version
- Basic contact management and simple search functionality.
