# FCT-004B Frozen Candidate Physical-Device Acceptance Checklist

- [x] Preflight device identity (RFCX90EZP3X, SM-S911B, SDK 34) and verify frozen artifact checksums
- [x] Non-destructive compatible APK installation on device (`com.weback.robot`, `com.weback.robot.pilot`, `com.weback.robot.pilot.test`)
- [x] Sandbox and permission separation audit (distinct UIDs, package identity, INTERNET isolation, storage separation)
- [x] Pilot hardware Keystore verification execution (`KeystoreHardwareSecurityLevelTest` on `com.weback.robot.pilot.test`)
- [x] Default-denied networking observation (OS UID netstats deltas, proc/net sockets across cold boot, lifecycle, mock pilot, disconnect)
- [x] Runtime smoke testing of offline and pilot APKs (dashboard simulator controls, mock pilot workflow, FLAG_SECURE, disconnect & wipe, cold restart)
- [x] Non-destructive rollback readiness verification (without executing destructive rollback)
- [x] Compile device acceptance evidence bundle, screenshots, and Human T4 UAT checklist

