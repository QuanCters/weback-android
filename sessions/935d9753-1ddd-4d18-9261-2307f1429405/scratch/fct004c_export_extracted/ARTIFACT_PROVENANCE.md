# FCT-004C Replacement Candidate Artifact Provenance

- **Repository:** `QuanCters/weback-android`
- **PR:** `#13` (`feature/fct-004c-controlled-authentication`)
- **Candidate Commit SHA:** `c7747387e4fccc269c693b24079ba9e71ebbebb4`
- **Candidate Tree SHA:** `186960bf82016e81e42bc4c2b2a60d70612352f3`
- **Base Commit SHA (`main`):** `bc7f6d6589b4962c092574d998f6dfce532b17c7`
- **Approved Policy SHA-256 (`policies/checks.json`):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
- **Local Authoritative Verification Run ID:** `fct004c-impl-cand-4` (`verdict: PASS`, 11/11 checks)
- **Signing Certificate SHA-256 (`app-pilot.apk` & `app-pilot-androidTest.apk`):** `18c66cc394a5453a60eb8fabfa02a9975c32ee7208e84c33ff590f741d6df0d0`

## Exported Artifacts

| File | Source / Reuse Note | Size (bytes) | SHA-256 |
| :--- | :--- | ---: | :--- |
| `weback-fct004c-offline-debug.apk` | Built by `android-build` (`assembleDebug`) on `c774738` | 25772147 | `f80a7ed6a5f6f8582ae8d26f61795ad3973828618523ca988bdf28c03fe2225f` |
| `weback-fct004c-pilot.apk` | Built by `pilot-android-build` (`assemblePilot`) on `c774738` | 25772195 | `79186cbd62598e9e83d5a9ced29813367512db888a5d93dbdf59913782464b62` |
| `weback-fct004c-pilot-androidTest.apk` | Reused unchanged valid `pilot` instrumentation APK (`KeystoreHardwareSecurityLevelTest`; identical signer cert & `targetPackage=com.weback.robot.pilot`) | 944738 | `5587a83b9aa639503701b2741ce0ae4ec9c099d071d3a6b11282930403594638` |
