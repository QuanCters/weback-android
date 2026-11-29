# Technology stack and architecture

## Pinned baseline (from repository Gradle files)
| Component | Version / configuration |
|---|---|
| Kotlin & Compose compiler plugin | 2.1.21 |
| AGP / Gradle wrapper | 8.7.2 / 8.10.2 (wrapper checksum preserved) |
| JVM target | Java/Kotlin 17; host JDK per existing toolchain, verify locally |
| Android SDK | compile 35, target 35, min 31 |
| Compose BOM / Material3 | 2024.10.01 / 1.3.1 |
| AndroidX core / lifecycle / activity-compose | 1.15.0 / 2.8.7 / 1.9.3 |
| Coroutines / serialization | 1.9.0 / 1.7.3 |
| OkHttp / MockWebServer | 4.12.0 |
| JUnit / Robolectric | 4.13.2 / 4.14.1 |
| AndroidX test ext / runner | 1.2.1 / 1.6.2 |

Preserve single `:app` module, manual DI, Compose + StateFlow, pure Kotlin domain, bounded coroutine IO, existing Gradle catalog and manifest restrictions. No dependency upgrade or new framework without separate approved reason. SDK/Gradle configuration is authoritative, not old roadmap version numbers.

## Variant boundary
- `debug`: offline simulator, no INTERNET permission; common and existing cloudPilot code may compile per current source-set design, but no live access.
- `pilot`: `com.weback.robot.pilot`, current approved cloud pilot restrictions, concrete cloudPilot source. No activation of command writer merely because static legacy token exists.
- `local`: `com.weback.robot.local`, INTERNET only, dedicated receive-only local adapter, no concrete cloudPilot DEX classes; existing local APK remains historical acceptance artifact.
- `release`: offline baseline per current variant contract. A future command-capable product build or source-set change requires an approved architecture/security transition, not silent widening of `local` or `pilot`.

## Layer ownership
`domain` pure Kotlin (no Android, networking/serialization libs; preserve existing DomainPurityTest) → typed state, capability and command contracts. `protocol` adapters/codec/fixtures (LAN raw HOSLAM separate from cloud ZLIB). `app` repositories/use cases own generation, lifecycle and state; `ui` Compose renders state and emits explicit user intent; `core` manual factories compose only permitted adapters. Inspect existing symbols first, reuse them rather than duplicate. New paths in plans are suggestions subject to exact per-feature allowlist resolved before editing.

## Cross-feature contracts
- Capability: feature ID, model/firmware scope, support status, transport, evidence ID. Default UNKNOWN. Registry gate in UI and dispatcher (not UI only).
- SelectedDevice: internal typed key, source/transport, binding generation; never log raw identity. All async callbacks fenced.
- Field<T>: Known(value, source, receivedAt, generation), Unknown(reason), Stale(lastValue, age). Freshness per verified contract; not guessed default.
- Command lifecycle: Idle, Pending, TransportAccepted, Confirmed, Rejected, UnknownOutcome. Physical completion requires documented ACK/readback semantics; timeout after send is ambiguous. Existing simulator semantics preserved via adapter-specific mapping.
- Map: immutable RasterSnapshot and source-specific optional transform/semantic layers; no metric claims without calibration. HOSLAM read-only remains byte-bounded and checksum-validated. No cross-generation overlays.
- Diagnostics: typed bounded sanitized event history; explicit copy; no raw exception, credentials, map or automatic uploads.

## Build/test
Use existing `./gradlew` tasks. Example `./gradlew :app:testLocalUnitTest --tests '*LocalTimeoutAndEofTest'` for relevant existing test; confirm actual class names first. `testDebugUnitTest`, `testPilotUnitTest`, `testLocalUnitTest`, `assembleLocal` are existing tasks. Never run live hardware in CI. Run current protected harness at integration; no policy edit from feature worktree.
