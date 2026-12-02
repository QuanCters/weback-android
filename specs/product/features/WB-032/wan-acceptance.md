# WB-032-VAL-03 operator plan

**Status: NOT_RUN · WAN_INDEPENDENCE_UNVERIFIED.** DA-05 (L06 / HIL-06) remains open. Earlier physical map reception had WAN available. The VAL-02/04 fixture supplies synthetic bytes to the manual read-only adapter. The WB-001 per-feature matrix remains the canonical classification.

## Before each observation

The hardware owner must separately authorize the candidate, target, isolation scope, time limit and restoration method. Start with the robot stationary. Verify normal WAN status for each device and a fresh read-only map on the shared LAN. Stop the session. Identify how the owner will verify each device’s WAN status independently and undo the single-device change even if the phone loses connectivity. If scope, LAN continuity or rollback cannot be verified, stop here.

## Phone-only WAN isolation

Keep the robot at baseline. The owner isolates only the phone’s WAN paths, including cellular and any alternate uplink, while retaining its local Wi-Fi route. Verify the phone has lost WAN and the robot retains baseline WAN. From a fresh manual viewer session, confirm the selected local target and observe whether a newly accepted map arrives after isolation. Record the source label, session outcome and map count. A retained raster or replay cannot satisfy the observation. Restore and verify before considering the robot scope.

## Robot-only WAN isolation

Start from a restored baseline under separate authorization. The owner isolates only the robot’s WAN path while retaining phone-to-robot LAN reachability and normal phone WAN. Independently verify both conditions. Open a fresh manual read-only session and record the same new-map observation. Keep the robot stationary throughout. Classify each scope separately. Neither observation covers simultaneous isolation or other features.

## Restore after each scope

On success, timeout, unexpected behavior or loss of scope visibility, stop the viewer and undo the device-specific change immediately. Verify both devices have their original WAN and LAN state, any phone uplink settings are restored, and a fresh baseline read-only session receives a map again. Close that session. If restoration cannot be confirmed, stop all trials and hand recovery to the hardware owner.

Record only the candidate identifier, authorized scope, verified isolation, new-map outcome and restore result in the coordinator’s sanitized evidence. Unverified isolation or ambiguous map provenance is INCONCLUSIVE. Record a missing map under verified conditions as a failed observation. A router-wide change, robot command, raw capture or external service request is outside this plan.
