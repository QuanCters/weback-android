# Stage L05 Hardware-in-the-Loop (HIL) G3 Readiness Handoff (`LOC-001` rev `1.3.0`, Task 7)

- **Target Gate:** Stage **L05** (`Task 7` — Human-Authorized Physical Receive-Only Acceptance, `REQ-LOCAL-510` / `AC-510.2` / `TEST-LOCAL-523` `HIL-01`..`HIL-05`)
- **Risk Tier:** `T4 (Critical Risk)`
- **Current Status:** **`NOT_RUN` / `AWAITING_L05_HUMAN_HIL_AUTHORIZATION`**
- **Verified Execution Owner:** `041729aa-4dcf-45d9-a2c5-3346335f367a` *(superseding revoked `a44e3eda...`; prior `L05_HARDWARE_ACCEPTANCE_HANDOFF_R2.md` `d6248639...` preserved)*

---

## 1. Entry Prerequisites Verified (`tasks.md` Task 7 & `AC-510.2`)

| Prerequisite | Status | Verified Evidence |
| :--- | :---: | :--- |
| **L04B (`Task 6`) merged to canonical `main`** | **`MET`** | PR `#23` `MERGED` (`68d2aea811b554a3a9dff4f9b02fe88394fd4c80`, sole parent `d52d685de768cf187d7156a925e825f17ea91111`, tree `cb7dbf916d2cb759f5f39b977852264ae6489d9b`) |
| **Post-merge 15-check CI passed on `main`** | **`MET`** | GitHub Actions Run [`46211068027`](https://github.com/QuanCters/weback-android/actions/runs/46211068027) Attempt `1`, `ci-46211068027-1` (`15/15 PASS`, `Evidence Audit PASSED`, `is_transition = false`, `policies/checks.json`) |
| **Approved `local` APK verified & bound to landed tree** | **`MET`** | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/local/app-local.apk` (`25,157,705` B, SHA-256 `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9`, `com.weback.robot.local`, `apk_validator.py --connectivity-policy local` **`PASS`**, `apksigner` v2 verified, `cb7dbf91...` tree match) |
| **Offline control APK verified (optional side-by-side)** | **`MET`** | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/debug/app-debug.apk` (`26,009,731` B, SHA-256 `6e59e63a97507e2a71d1c7c199ba5fe933d570bd54e26898c07fe94218ab93c5`, `com.weback.robot`, `apk_validator` **`PASS`**) |
| **Human PO + Lead Maintainer L05 HIL authorization** | **`PENDING`** | Must be explicitly granted by the human Product Owner / Lead Maintainer before any ADB install, phone launch, or LAN packet reception |

---

## 2. Strict Scope & Non-Authorization Boundary

- **Authorized Scope Upon Human L05 Approval:** **Solely `HIL-01` through `HIL-05`** (`AC-510.2`, `TEST-LOCAL-523`) executed manually by the human owner on an authorized Android >= 12 test phone observing the owner's Rapido R8S on the owner's private LAN (`TCP :9999`, receive-only).
- **Explicitly Excluded / Unauthorized in L05:**
  - **`HIL-06` (Device-scoped WAN isolation, `LF-014` / `AC-510.3`)** and **Research Unknowns `U01`..`U12`** belong to **Stage L06 / Task 8** and require separate written authorization and separate spec PRs.
  - **No outbound commands, probes, firmware changes, or Zigma Free actions.**
  - **No private data in Git:** Raw `.pcap`/`.pcapng`, raw `.bin` captures, real LAN IPv4s, MACs, Wi-Fi SSIDs, and unredacted `adb logcat` dumps MUST remain private and out of the repository and CI artifacts.

---

## 3. Honest APK Observability & Measurement Limitations (Review Before L05 Sign-Off)

Inspection of the merged `0eef66be` / `68d2aea8` Kotlin sources identified three observability constraints in `app-local.apk` that do **not** alter `AC-510.2` criteria, but require external owner tooling:

1. **`HIL-02` `>= 2` Distinct Raster SHA-256 Hashes:**
   - `RasterSnapshot.rasterSha256` exists in `domain/map/RasterSnapshot.kt`, but `MapViewModel`, `MapScreen`, `MapCanvas`, and `LocalDiagnosticLogger` **do not display or log `rasterSha256`**. The UI shows `Maps: N` (`mapCount`), `Map Age: ... ms`, rendered canvas updates, and (in accessibility semantics) dimensions `WxH` + `generation X`.
   - **Required External Method:** Verify `>= 2` distinct raster SHA-256 digests offline from the private router-side TCP `:9999` packet stream captured concurrently during `HIL-02`/`HIL-03`, extracting `hoslmap\0` raster payload bytes `[36 .. 36 + W * H - 1]` and hashing each frame independently.
2. **`HIL-05` Privacy Inspection (`LocalDiagnosticLogger` vs `logcat`/disk):**
   - `app-local.apk` has **no in-app diagnostic log viewer screen**, and `LocalDiagnosticLogger` holds its 200-entry buffer strictly in process memory (neither rendered on screen nor printed to `logcat`).
   - **Required Device Method:** Verify on-device privacy via `adb -s <SERIAL> logcat` (zero leaked LAN IPs, port `9999`, SSIDs, secrets, or raw HOSLAM bytes) and `adb -s <SERIAL> shell run-as com.weback.robot.local` sandbox file checks (zero persisted map images, dumps, or target IPs in `files/`, `cache/`, or `shared_prefs/`).
3. **`HIL-04` Teardown Latency (`<= 1,000 ms`):**
   - `app-local.apk` emits no millisecond socket-close timestamps to UI or `logcat`.
   - **Required External Method:** Measure socket close timing externally using TCP `FIN`/`RST` timestamps from the owner's router-side packet capture correlated with a time-synced UI action / `adb` lifecycle trigger (or explicitly note clock-sync uncertainty if millisecond human-tap synchronization is unavailable).

---

## 4. Exact Execution Guide Reference

Proceed only after explicit human L05 approval by following [L05_OWNER_HIL_EXECUTION_GUIDE.md](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_OWNER_HIL_EXECUTION_GUIDE.md). Until executed and reviewed, `TEST-LOCAL-523` / `AC-510.2` remains **`NOT_RUN`**.
