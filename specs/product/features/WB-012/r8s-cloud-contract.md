# Rapido R8S cloud control

The owner approved a separate Internet-capable Control build on 2026-12-14 for automatic cleaning, a standby request, and return to base. This T4 implementation uses WB-006 through WB-010, WB-012 through WB-014 and WB-030. The device is absent from the account screen. No firmware, target, operational approval or cloud service acceptance is established. Hardware tests are NOT_RUN.

## Protocol evidence

E-005, WeBack 6.1.7, [reference baseline](../../../../docs/reference/RE_BASELINE.md), static client evidence E1. Paths below are relative to the original client package. No vendor implementation is included.

- `enums/p.java:237`, `utils/c.java:584-586,1131-1142,1478-1481` and `activity/simple/LaserVisualActivity.java:1369-1388` route this family to the laser screen and its visual adapter. A family prefix alone cannot identify a unit.
- `LaserVisualActivity.java:1038-1066,1437-1465`, `enums/b.java:18-25` and the corresponding enum bytecode distinguish `AutoClean`, `Standby` and `BackCharging`. Standby requests the end of an ordinary run. It cannot guarantee a stop. The context-specific `Pause` and `ContinueClean` paths do not establish general pause or resume. The simulator's Clean and GoHome spellings stay in its own contract.
- `activity/simple/ywvisual/k.java:16-36` and `websocket/c.java:56-61,120-130,144-147` specify `send_to_device` with the selected `sub_type`, `thing_name`, `topic_name` equal to `$aws/things/{thing}/shadow/update`, and `topic_payload.state.working_status`. The builder resolves the topic discrepancy in the registry. No desired wrapper or invented correlation ID.
- `websocket/e.java:159-169,176-198,272-276` supplies token and region headers and reads `thing_status_update` by thing name. `utils/c.java:891,2195-2220,2349-2352,2407` reads nested `thing_status`. Only a complete, connected report with matching vendor firmware, integer battery 0 through 100, known mode and explicit `NoError` can authorize a request. These conservative checks may reject real partial data. Returning and charging are separate observations. There is no established causal command acknowledgement.

## Trust and lifetime

Only `com.weback.robot.control` has this writer. Pilot, Local, Debug and Release keep their entry points. Control uses the existing region router, normal TLS verification, no proxies, no redirects, no retry and manual credential entry. An unconfigured build can check sign-in and show the returned origins. It discards credentials and grants no inventory or socket access. No login runs on startup. The app never takes credentials from another app.

A reviewed private device profile must match the digest pinned at build time. The app has no default profile or runtime switch. An operator must independently establish the account, inventory identity, unit, firmware, API and WSS URLs, eligible actions, freshness, safety limits, and human approval before supplying that profile. A QR scan or map IP cannot establish this link. A missing, altered or expired binding cannot grant control. The owner must select the verified inventory entry and confirm a safe area and a physical stop method for each request.

The session owns one socket and at most one request. Close on background, expiry or transport failure. Ignore callbacks from a closed session. Changing status invalidates pending consent. Enqueueing bytes leaves execution unconfirmed. If the outcome remains unknown, check the robot directly. Closing the app cannot stop movement. No automatic resend, Wi-Fi reset, pairing or fallback to LAN.

## Offline acceptance

| Requirements | Independent checks |
| --- | --- |
| WB-006, WB-007, WB-008 | Wrong account, missing profile, changed origin, expiry, malformed or empty inventory, duplicate or non-owner target prevent socket use. No credentials in the UI state. |
| WB-009, WB-010, WB-030 | Compare full literal command objects. Reject duplicate keys, unrelated targets, stale, malformed or incomplete state and wrong firmware. Never infer a healthy state from defaults. |
| WB-012, WB-013, WB-014 | From standby or charging permit automatic cleaning above the approved minimum, inclusive. From cleaning allow standby or return. From returning allow standby. From standby allow return. Require action approval, a recent report and deliberate confirmation. Test double submission, invalidated consent, late messages, transport failure, timeout, and returning versus charging. |
| WB-012-REQ-04, WB-013-REQ-04 | UI tests use synthetic data. Device tests require a separately agreed supervised action. No simulated result qualifies hardware. |

The Control build and tests are supplementary to the existing mandatory candidate checks. An actual authorization and hardware evidence remain separate from this implementation.
