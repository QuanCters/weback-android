#!/usr/bin/env python3
"""
Builds and cross-checks:
- L04A_S_SOURCE_OWNERSHIP_INVENTORY.json
- L04A_S_DEX_CLASS_FAMILY_INVENTORY.json
- L04A_S_DEX_RULE_COVERAGE_REPORT.json
against canonical 948c0b2 source declarations and debug/pilot APKs.
"""
import json
import re
from pathlib import Path

REPO = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec")
AUDIT_REPO = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-audit")
SCRATCH = Path("/home/quan/.gemini/antigravity-cli/brain/dfa49825-9245-48ba-8889-5667279178ad/scratch")
OUT_DIR = REPO / "docs" / "engineering"

raw_decls = json.loads((SCRATCH / "raw_main_decls.json").read_text())
raw_dex = json.loads((SCRATCH / "raw_dex_descriptors.json").read_text())

CANONICAL_SHA = "948c0b23a70a73a83bf2d8cb02e88e071618e2d4"

CLOUD_FILES = {
    "app/src/main/java/com/weback/robot/app/pilot/PilotSessionController.kt",
    "app/src/main/java/com/weback/robot/app/session/SessionCoordinator.kt",
    "app/src/main/java/com/weback/robot/app/session/DeviceInventoryRepository.kt",
    "app/src/main/java/com/weback/robot/protocol/auth/AuthGateway.kt",
    "app/src/main/java/com/weback/robot/protocol/auth/OfflineFixtureAuthGateway.kt",
    "app/src/main/java/com/weback/robot/protocol/auth/OkHttpAuthGateway.kt",
    "app/src/main/java/com/weback/robot/protocol/auth/RegionEndpointRouter.kt",
    "app/src/main/java/com/weback/robot/protocol/inventory/DeviceInventoryGateway.kt",
    "app/src/main/java/com/weback/robot/protocol/inventory/OfflineFixtureInventoryGateway.kt",
    "app/src/main/java/com/weback/robot/protocol/inventory/OkHttpDeviceInventoryGateway.kt",
    "app/src/main/java/com/weback/robot/protocol/pilot/PilotReadOnlyTransportBoundary.kt",
    "app/src/main/java/com/weback/robot/protocol/ws/ConnectionConfig.kt",
    "app/src/main/java/com/weback/robot/protocol/ws/OfflineFixtureRealtimeTransport.kt",
    "app/src/main/java/com/weback/robot/protocol/ws/OkHttpWebSocketTransport.kt",
    "app/src/main/java/com/weback/robot/protocol/ws/RealtimeSessionTransport.kt",
    "app/src/main/java/com/weback/robot/security/AuthorizedPilotEndpointTrustPolicy.kt",
    "app/src/main/java/com/weback/robot/security/EndpointTrustPolicy.kt",
    "app/src/main/java/com/weback/robot/security/ExternalPilotAuthorization.kt",
    "app/src/main/java/com/weback/robot/security/KeystoreAeadTokenStore.kt",
    "app/src/main/java/com/weback/robot/security/PasswordDigestStrategy.kt",
    "app/src/main/java/com/weback/robot/security/PilotSanitizedExporter.kt",
    "app/src/main/java/com/weback/robot/security/TokenStore.kt",
    "app/src/main/java/com/weback/robot/security/UriValidator.kt",
    "app/src/main/java/com/weback/robot/ui/pilot/PilotReadinessSheet.kt",
}

CLOUD_PREFIX_PACKAGES = {
    "com.weback.robot.app.pilot": "Lcom/weback/robot/app/pilot/",
    "com.weback.robot.app.session": "Lcom/weback/robot/app/session/",
    "com.weback.robot.protocol.auth": "Lcom/weback/robot/protocol/auth/",
    "com.weback.robot.protocol.inventory": "Lcom/weback/robot/protocol/inventory/",
    "com.weback.robot.protocol.pilot": "Lcom/weback/robot/protocol/pilot/",
    "com.weback.robot.protocol.ws": "Lcom/weback/robot/protocol/ws/",
    "com.weback.robot.ui.pilot": "Lcom/weback/robot/ui/pilot/",
}

# Previous 11-check / L01F2 proposal rules from t4-transition-proposal.md §3
PROPOSAL_L01F2_PREFIXES = (
    "Lcom/weback/robot/app/pilot/",
    "Lcom/weback/robot/app/session/",
    "Lcom/weback/robot/protocol/pilot/",
    "Lcom/weback/robot/ui/pilot/",
)
PROPOSAL_L01F2_STEMS = {
    "Lcom/weback/robot/core/PilotAppContainer",
    "Lcom/weback/robot/core/DefaultPilotContainer",
    "Lcom/weback/robot/core/PilotCapabilityBridgeImpl",
    "Lcom/weback/robot/core/PilotContainerTestHooks",
    "Lcom/weback/robot/core/InMemoryMockTokenStore",
    "Lcom/weback/robot/core/NonPersistentSessionStore",
    "Lcom/weback/robot/protocol/auth/AuthGateway",
    "Lcom/weback/robot/protocol/auth/OfflineFixtureAuthGateway",
    "Lcom/weback/robot/protocol/auth/OkHttpAuthGateway",
    "Lcom/weback/robot/protocol/auth/RegionEndpointRouter",
    "Lcom/weback/robot/protocol/inventory/DeviceInventoryGateway",
    "Lcom/weback/robot/protocol/inventory/OfflineFixtureInventoryGateway",
    "Lcom/weback/robot/protocol/inventory/OkHttpDeviceInventoryGateway",
    "Lcom/weback/robot/protocol/ws/ConnectionConfig",
    "Lcom/weback/robot/protocol/ws/OfflineFixtureRealtimeTransport",
    "Lcom/weback/robot/protocol/ws/OkHttpWebSocketTransport",
    "Lcom/weback/robot/protocol/ws/RealtimeSessionTransport",
    "Lcom/weback/robot/protocol/ws/RealtimeSessionTransportKt",
    "Lcom/weback/robot/security/AuthorizedPilotEndpointTrustPolicy",
    "Lcom/weback/robot/security/AuthorizedPilotEndpointTrustPolicyKt",
    "Lcom/weback/robot/security/IpAddressPolicy",
    "Lcom/weback/robot/security/OriginProvenanceResult",
    "Lcom/weback/robot/security/OriginProvenanceVerifier",
    "Lcom/weback/robot/security/DynamicOriginEvaluation",
    "Lcom/weback/robot/security/DynamicOriginConfirmationResult",
    "Lcom/weback/robot/security/PilotActiveCallRegistry",
    "Lcom/weback/robot/security/PilotClientFactory",
    "Lcom/weback/robot/security/EndpointTrustPolicy",
    "Lcom/weback/robot/security/EndpointTrustDecision",
    "Lcom/weback/robot/security/ProductionEndpointTrustPolicy",
    "Lcom/weback/robot/security/TestLoopbackTrustPolicy",
    "Lcom/weback/robot/security/OkHttpSecurityGuard",
    "Lcom/weback/robot/security/ExternalPilotAuthorizationLoader",
    "Lcom/weback/robot/security/ExternalPilotAuthorizationKt",
    "Lcom/weback/robot/security/AndroidInstalledApkVerifier",
    "Lcom/weback/robot/security/FileBackedProvisionedPilotAuthorizationStore",
    "Lcom/weback/robot/security/InMemoryProvisionedPilotAuthorizationStore",
    "Lcom/weback/robot/security/ProvisionedAuthorizationLoadResult",
    "Lcom/weback/robot/security/ProvisionedPilotAuthorizationStore",
    "Lcom/weback/robot/security/AndroidKeystoreAeadCipherProvider",
    "Lcom/weback/robot/security/KeystoreAeadTokenStore",
    "Lcom/weback/robot/security/AeadCipherProvider",
    "Lcom/weback/robot/security/TokenStore",
    "Lcom/weback/robot/security/PasswordDigestStrategy",
    "Lcom/weback/robot/security/Utf8TlsDefault",
    "Lcom/weback/robot/security/PilotSanitizedExporter",
    "Lcom/weback/robot/security/UriValidator",
}

# Reconciled L04A-S CLOUD_PILOT_DEX_RULES (hybrid: package prefixes for pure cloud packages + exact stems for mixed packages)
RECONCILED_CLOUD_PREFIXES = (
    "Lcom/weback/robot/app/pilot/",
    "Lcom/weback/robot/app/session/",
    "Lcom/weback/robot/protocol/auth/",
    "Lcom/weback/robot/protocol/inventory/",
    "Lcom/weback/robot/protocol/pilot/",
    "Lcom/weback/robot/protocol/ws/",
    "Lcom/weback/robot/ui/pilot/",
)

RECONCILED_CLOUD_STEMS = {
    # Root transitional / Pilot UI workflow enum
    "Lcom/weback/robot/PilotUiWorkflow",
    # Core container/bridge cloud symbols
    "Lcom/weback/robot/core/DefaultAppContainer",
    "Lcom/weback/robot/core/DefaultPilotContainer",
    "Lcom/weback/robot/core/PilotAppContainer",
    "Lcom/weback/robot/core/PilotCapabilityBridgeImpl",
    "Lcom/weback/robot/core/PilotCapabilityBridgeImplKt",
    "Lcom/weback/robot/core/PilotContainerTestHooks",
    "Lcom/weback/robot/core/InMemoryMockTokenStore",
    "Lcom/weback/robot/core/NonPersistentSessionStore",
    # Security mixed package — cloud/pilot/keystore/token-store families ONLY
    "Lcom/weback/robot/security/AuthorizedPilotEndpointTrustPolicy",
    "Lcom/weback/robot/security/AuthorizedPilotEndpointTrustPolicyKt",
    "Lcom/weback/robot/security/IpAddressPolicy",
    "Lcom/weback/robot/security/OriginProvenanceResult",
    "Lcom/weback/robot/security/OriginProvenanceVerifier",
    "Lcom/weback/robot/security/DynamicOriginEvaluation",
    "Lcom/weback/robot/security/DynamicOriginConfirmationResult",
    "Lcom/weback/robot/security/PilotActiveCallRegistry",
    "Lcom/weback/robot/security/PilotClientFactory",
    "Lcom/weback/robot/security/EndpointTrustPolicy",
    "Lcom/weback/robot/security/EndpointTrustDecision",
    "Lcom/weback/robot/security/ProductionEndpointTrustPolicy",
    "Lcom/weback/robot/security/TestLoopbackTrustPolicy",
    "Lcom/weback/robot/security/OkHttpSecurityGuard",
    "Lcom/weback/robot/security/ExternalPilotAuthorizationLoader",
    "Lcom/weback/robot/security/ExternalPilotAuthorizationKt",
    "Lcom/weback/robot/security/InstalledApkVerification",
    "Lcom/weback/robot/security/InstalledApkVerifier",
    "Lcom/weback/robot/security/AndroidInstalledApkVerifier",
    "Lcom/weback/robot/security/ProvisionedAuthorizationPreview",
    "Lcom/weback/robot/security/ProvisionedAuthorizationLoadResult",
    "Lcom/weback/robot/security/ProvisionedActivationPreparation",
    "Lcom/weback/robot/security/ProvisionedRawLoadResult",
    "Lcom/weback/robot/security/LedgerCheckResult",
    "Lcom/weback/robot/security/ConsumeAuthorizationResult",
    "Lcom/weback/robot/security/ProvisionedPilotAuthorizationStore",
    "Lcom/weback/robot/security/FileBackedProvisionedPilotAuthorizationStore",
    "Lcom/weback/robot/security/InMemoryProvisionedPilotAuthorizationStore",
    "Lcom/weback/robot/security/AndroidKeystoreAeadCipherProvider",
    "Lcom/weback/robot/security/KeystoreAeadTokenStore",
    "Lcom/weback/robot/security/AeadCipherProvider",
    "Lcom/weback/robot/security/EncryptedPayload",
    "Lcom/weback/robot/security/MissingKeystoreKeyException",
    "Lcom/weback/robot/security/PermanentlyInvalidatedKeyException",
    "Lcom/weback/robot/security/KeyDeletionResult",
    "Lcom/weback/robot/security/TokenStore",
    "Lcom/weback/robot/security/TokenSaveResult",
    "Lcom/weback/robot/security/TokenLoadResult",
    "Lcom/weback/robot/security/TokenClearResult",
    "Lcom/weback/robot/security/PasswordDigestStrategy",
    "Lcom/weback/robot/security/Utf8TlsDefault",
    "Lcom/weback/robot/security/PilotSanitizedExporter",
    "Lcom/weback/robot/security/UriValidator",
}

LOCAL_LIVE_DEX_STEMS = {
    "Lcom/weback/robot/protocol/local/ReceiveOnlyTcpSource",
    "Lcom/weback/robot/security/LocalLanTrustPolicy",
    "Lcom/weback/robot/security/LocalDiagnosticSanitizer",
}

def matches_rule(cls_desc: str, prefixes: tuple, stems: set) -> str | None:
    for p in prefixes:
        if cls_desc.startswith(p):
            return p
    for s in stems:
        if cls_desc == f"{s};" or cls_desc.startswith(f"{s}$"):
            return s
    return None

def stem_to_dex_desc(stem: str) -> str:
    return f"{stem};"

# 1. Build Source Ownership Inventory across all 75 main files + special/generated items
ownership_entries = []
dex_stem_to_source = {}

for f in raw_decls:
    fpath = f["file"]
    pkg = f["package"]
    pkg_slash = "L" + pkg.replace(".", "/") + "/"
    stem_file = Path(fpath).stem

    # Determine declaration entries
    decls = list(f["types"])
    # Check if top-level funs/vals exist (generating *Kt facade)
    has_kt_facade = False
    if fpath.endswith("RealtimeSessionTransport.kt") or fpath.endswith("AuthorizedPilotEndpointTrustPolicy.kt") or fpath.endswith("ExternalPilotAuthorization.kt") or fpath.endswith("LocalMapModels.kt") or fpath.endswith("MapCanvas.kt") or fpath.endswith("MapScreen.kt") or fpath.endswith("PilotReadinessSheet.kt") or fpath.endswith("DashboardScreen.kt") or fpath.endswith("Theme.kt") or fpath.endswith("Color.kt") or fpath.endswith("Type.kt"):
        has_kt_facade = True

    if fpath in CLOUD_FILES:
        owner = "cloud_pilot"
        dest = fpath.replace("app/src/main/java/", "app/src/cloudPilot/java/")
        allowed = ["debug", "pilot"]
        forbidden = ["local", "release"]
        rationale = "Cloud pilot, Cognito/OkHttp/WS transport, Keystore/TokenStore, or Pilot UI class; excluded from local and release compilation and DEX."
        for d in decls:
            stem = pkg_slash + d["name"]
            dex_stem_to_source[stem] = (fpath, owner)
            rule = CLOUD_PREFIX_PACKAGES.get(pkg) or stem
            ownership_entries.append({
                "source_file": fpath,
                "declaration_name": d["name"],
                "declaration_kind": d["kind"],
                "visibility": d["vis"],
                "current_package": pkg,
                "proposed_destination": dest,
                "owner_classification": owner,
                "allowed_variants": allowed,
                "forbidden_variants": forbidden,
                "dependencies": f["project_imports"] + f["third_party_imports"],
                "expected_dex_family": stem,
                "matching_rule_or_prefix": rule,
                "rationale": rationale,
            })
        if has_kt_facade:
            kt_name = f"{stem_file}Kt"
            stem = pkg_slash + kt_name
            dex_stem_to_source[stem] = (fpath, owner)
            rule = CLOUD_PREFIX_PACKAGES.get(pkg) or stem
            ownership_entries.append({
                "source_file": fpath,
                "declaration_name": kt_name,
                "declaration_kind": "kotlin_file_facade",
                "visibility": "public",
                "current_package": pkg,
                "proposed_destination": dest,
                "owner_classification": owner,
                "allowed_variants": allowed,
                "forbidden_variants": forbidden,
                "dependencies": f["project_imports"],
                "expected_dex_family": stem,
                "matching_rule_or_prefix": rule,
                "rationale": "Kotlin top-level function/composable file facade generated from cloudPilot source file.",
            })
    elif fpath == "app/src/main/java/com/weback/robot/MainActivity.kt":
        # Split: MainActivity stays shared_main; PilotUiWorkflow moves to cloud_pilot
        dex_stem_to_source["Lcom/weback/robot/MainActivity"] = (fpath, "shared_main")
        dex_stem_to_source["Lcom/weback/robot/PilotUiWorkflow"] = (fpath, "cloud_pilot")
        ownership_entries.append({
            "source_file": fpath,
            "declaration_name": "MainActivity",
            "declaration_kind": "class",
            "visibility": "public",
            "current_package": pkg,
            "proposed_destination": fpath,
            "owner_classification": "shared_main",
            "allowed_variants": ["debug", "pilot", "local", "release"],
            "forbidden_variants": [],
            "dependencies": ["AppContainer", "PilotCapabilityBridge?", "DashboardScreen", "MapScreen"],
            "expected_dex_family": "Lcom/weback/robot/MainActivity",
            "matching_rule_or_prefix": "ALLOWED_SHARED",
            "rationale": "Decoupled in L04A to delegate optional Pilot UI/resume lifecycle strictly through app.container.pilotCapabilityBridge (null in local/release).",
        })
        ownership_entries.append({
            "source_file": fpath,
            "declaration_name": "PilotUiWorkflow",
            "declaration_kind": "enum class",
            "visibility": "private",
            "current_package": pkg,
            "proposed_destination": "app/src/cloudPilot/java/com/weback/robot/core/PilotAppContainer.kt (inside PilotCapabilityBridgeImpl) or app/src/cloudPilot/java/com/weback/robot/ui/pilot/",
            "owner_classification": "cloud_pilot",
            "allowed_variants": ["debug", "pilot"],
            "forbidden_variants": ["local", "release"],
            "dependencies": ["PilotReadinessSheet"],
            "expected_dex_family": "Lcom/weback/robot/PilotUiWorkflow (relocated to ui/pilot or PilotCapabilityBridgeImpl)",
            "matching_rule_or_prefix": "Lcom/weback/robot/PilotUiWorkflow (plus target cloudPilot prefix/stem)",
            "rationale": "Private UI workflow enum (MOCK/LIVE) solely controlling PilotReadinessSheet; relocated into src/cloudPilot/ with PilotCapabilityBridgeImpl in L04A so MainActivity has zero Pilot UI coupling.",
        })
    elif fpath == "app/src/main/java/com/weback/robot/core/AppContainer.kt":
        for d in decls:
            name = d["name"]
            stem = pkg_slash + name
            if name in ("AppContainer", "AppContainerDependency"):
                dex_stem_to_source[stem] = (fpath, "shared_main")
                ownership_entries.append({
                    "source_file": fpath,
                    "declaration_name": name,
                    "declaration_kind": d["kind"],
                    "visibility": d["vis"],
                    "current_package": pkg,
                    "proposed_destination": fpath,
                    "owner_classification": "shared_main",
                    "allowed_variants": ["debug", "pilot", "local", "release"],
                    "forbidden_variants": [],
                    "dependencies": ["RobotTransport", "DispatcherProvider", "MonotonicClock", "DiagnosticLogger", "LocalMapRepository", "PilotCapabilityBridge?"],
                    "expected_dex_family": stem,
                    "matching_rule_or_prefix": "ALLOWED_SHARED",
                    "rationale": (
                        "Core AppContainer interface stripped of concrete cloud properties in L04A; exposes PilotCapabilityBridge? (null for local/release)."
                        if name == "AppContainer" else
                        "Pure enum of dependency resolution keys (zero cloud imports) preserved in shared main so OfflineAppContainer and DefaultPilotContainer share the R1 dependencyResolutionObserver seam."
                    ),
                })
            else:
                # PilotContainerTestHooks, DefaultAppContainer (-> DefaultPilotContainer), InMemoryMockTokenStore, NonPersistentSessionStore
                dex_stem_to_source[stem] = (fpath, "cloud_pilot")
                target_name = "DefaultPilotContainer" if name == "DefaultAppContainer" else name
                ownership_entries.append({
                    "source_file": fpath,
                    "declaration_name": name,
                    "declaration_kind": d["kind"],
                    "visibility": d["vis"],
                    "current_package": pkg,
                    "proposed_destination": "app/src/cloudPilot/java/com/weback/robot/core/PilotAppContainer.kt" + (f" (as {target_name})" if target_name != name else ""),
                    "owner_classification": "cloud_pilot",
                    "allowed_variants": ["debug", "pilot"],
                    "forbidden_variants": ["local", "release"],
                    "dependencies": ["OkHttp*", "KeystoreAeadTokenStore", "PilotSessionController", "SessionCoordinator"],
                    "expected_dex_family": pkg_slash + target_name,
                    "matching_rule_or_prefix": stem + (f" & {pkg_slash + target_name}" if target_name != name else ""),
                    "rationale": "Concrete cloud/pilot container, hooks, and mock/non-persistent token stores relocated to src/cloudPilot/ in L04A.",
                })
    else:
        # Shared main files
        for d in decls:
            stem = pkg_slash + d["name"]
            dex_stem_to_source[stem] = (fpath, "shared_main")
            ownership_entries.append({
                "source_file": fpath,
                "declaration_name": d["name"],
                "declaration_kind": d["kind"],
                "visibility": d["vis"],
                "current_package": pkg,
                "proposed_destination": fpath,
                "owner_classification": "shared_main",
                "allowed_variants": ["debug", "pilot", "local", "release"],
                "forbidden_variants": [],
                "dependencies": f["project_imports"] + f["third_party_imports"],
                "expected_dex_family": stem,
                "matching_rule_or_prefix": "ALLOWED_SHARED",
                "rationale": "Pure domain, simulator, shared HOSLAM codec/replay/viewer, shared non-sensitive logger/redactor, or shared app entry.",
            })
        if has_kt_facade:
            kt_name = f"{stem_file}Kt"
            stem = pkg_slash + kt_name
            dex_stem_to_source[stem] = (fpath, "shared_main")
            ownership_entries.append({
                "source_file": fpath,
                "declaration_name": kt_name,
                "declaration_kind": "kotlin_file_facade",
                "visibility": "public",
                "current_package": pkg,
                "proposed_destination": fpath,
                "owner_classification": "shared_main",
                "allowed_variants": ["debug", "pilot", "local", "release"],
                "forbidden_variants": [],
                "dependencies": f["project_imports"],
                "expected_dex_family": stem,
                "matching_rule_or_prefix": "ALLOWED_SHARED",
                "rationale": "Kotlin top-level function/composable file facade for shared main file.",
            })

# Add planned L04A / L04B variant composition roots & generated classes explicitly
planned_l04a_additions = [
    ("app/src/main/java/com/weback/robot/core/PilotCapabilityBridge.kt", "PilotCapabilityBridge", "interface", "shared_main", ["debug", "pilot", "local", "release"], [], "Lcom/weback/robot/core/PilotCapabilityBridge", "ALLOWED_SHARED", "New L04A variant-neutral bridge interface in src/main/core/."),
    ("app/src/main/java/com/weback/robot/core/OfflineAppContainer.kt", "OfflineAppContainer", "class", "shared_main", ["debug", "pilot", "local", "release"], [], "Lcom/weback/robot/core/OfflineAppContainer", "ALLOWED_SHARED", "New L04A offline/local container with pilotCapabilityBridge = null and R1 provider/resolution seams."),
    ("app/src/cloudPilot/java/com/weback/robot/core/PilotAppContainer.kt", "PilotAppContainer", "interface", "cloud_pilot", ["debug", "pilot"], ["local", "release"], "Lcom/weback/robot/core/PilotAppContainer", "Lcom/weback/robot/core/PilotAppContainer", "New L04A cloud/pilot container interface."),
    ("app/src/cloudPilot/java/com/weback/robot/core/PilotAppContainer.kt", "DefaultPilotContainer", "class", "cloud_pilot", ["debug", "pilot"], ["local", "release"], "Lcom/weback/robot/core/DefaultPilotContainer", "Lcom/weback/robot/core/DefaultPilotContainer", "Renamed DefaultAppContainer relocated to src/cloudPilot/."),
    ("app/src/cloudPilot/java/com/weback/robot/core/PilotAppContainer.kt", "PilotCapabilityBridgeImpl", "class", "cloud_pilot", ["debug", "pilot"], ["local", "release"], "Lcom/weback/robot/core/PilotCapabilityBridgeImpl", "Lcom/weback/robot/core/PilotCapabilityBridgeImpl", "New L04A concrete Pilot bridge wired only in debug/pilot."),
    ("app/src/{debug,pilot,release,local}/java/com/weback/robot/core/VariantAppContainerFactory.kt", "VariantAppContainerFactory", "object", "variant_composition_root", ["debug", "pilot", "local", "release"], [], "Lcom/weback/robot/core/VariantAppContainerFactory", "VARIANT_SPECIFIC_COMPOSITION_ROOT", "Per-variant composition root factory instantiated by WeBackApplication."),
    ("app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt", "ReceiveOnlyTcpSource", "class", "local_only (L04B)", ["local"], ["debug", "pilot", "release"], "Lcom/weback/robot/protocol/local/ReceiveOnlyTcpSource", "Lcom/weback/robot/protocol/local/ReceiveOnlyTcpSource", "Future L04B receive-only LAN TCP source; excluded from debug/pilot/release DEX."),
    ("app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt", "LocalLanTrustPolicy", "class/object", "local_only (L04B)", ["local"], ["debug", "pilot", "release"], "Lcom/weback/robot/security/LocalLanTrustPolicy", "Lcom/weback/robot/security/LocalLanTrustPolicy", "Future L04B RFC1918:9999 trust policy; excluded from debug/pilot/release DEX."),
    ("app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt", "LocalDiagnosticSanitizer", "object", "local_only (L04B)", ["local"], ["debug", "pilot", "release"], "Lcom/weback/robot/security/LocalDiagnosticSanitizer", "Lcom/weback/robot/security/LocalDiagnosticSanitizer", "Future L04B construction-time diagnostic sanitizer; excluded from debug/pilot/release DEX."),
    ("generated", "BuildConfig", "generated class", "generated", ["debug", "pilot", "local", "release"], [], "Lcom/weback/robot/BuildConfig", "GENERATED_BUILD_CONFIG", "AGP-generated build constants per variant."),
    ("generated", "R", "generated class", "generated", ["debug", "pilot", "local", "release"], [], "Lcom/weback/robot/R", "GENERATED_RESOURCES", "AGP-generated resource index."),
    ("generated", "ComposableSingletons", "generated classes", "generated", ["debug", "pilot", "local", "release"], [], "Lcom/weback/robot/ui/*/ComposableSingletons", "GENERATED_COMPOSE (ui/pilot/ covered by Lcom/weback/robot/ui/pilot/)", "Compose compiler singleton lambdas per UI package."),
]
for sf, dn, dk, oc, av, fv, df, mr, rat in planned_l04a_additions:
    ownership_entries.append({
        "source_file": sf,
        "declaration_name": dn,
        "declaration_kind": dk,
        "visibility": "public/internal",
        "current_package": "com.weback.robot" if "generated" in sf else sf.split("java/")[1].rsplit("/", 1)[0].replace("/", "."),
        "proposed_destination": sf,
        "owner_classification": oc,
        "allowed_variants": av,
        "forbidden_variants": fv,
        "dependencies": [],
        "expected_dex_family": df,
        "matching_rule_or_prefix": mr,
        "rationale": rat,
    })

source_inv_doc = {
    "schema_version": 1,
    "stage": "L04A-S",
    "change_id": "LOC-001",
    "canonical_commit": CANONICAL_SHA,
    "reconciled_ownership_decisions": {
        "security_TokenStore_kt": "Moves to app/src/cloudPilot/java/com/weback/robot/security/TokenStore.kt (100% cloud/session-owned; zero offline/local references). TokenStore, TokenSaveResult, TokenLoadResult, and TokenClearResult are all covered in CLOUD_PILOT_DEX_RULES.",
        "MainActivity_PilotUiWorkflow": "Private enum controlling PilotReadinessSheet moves out of MainActivity.kt into app/src/cloudPilot/ (inside PilotCapabilityBridgeImpl / ui/pilot/) so shared MainActivity holds zero pilot UI workflow state.",
        "AppContainerDependency_and_R1_seams": "AppContainerDependency enum (zero cloud imports) remains in shared AppContainer.kt; OfflineAppContainer exposes robotTransportProvider, localStreamSourceProvider, and dependencyResolutionObserver; DefaultPilotContainer retains all 5 provider seams + dependencyResolutionObserver in src/cloudPilot/.",
        "BootSessionTimeProvider_kt": "Remains in shared src/main/core/BootSessionTimeProvider.kt per design.md §1.1 (zero cloud/OkHttp/Keystore dependencies; wraps SystemClock.elapsedRealtime()).",
    },
    "summary": {
        "canonical_main_kt_files": len(raw_decls),
        "total_ownership_entries_incl_planned_l04a_l04b_and_generated": len(ownership_entries),
        "cloud_pilot_files_moving_from_main": len(CLOUD_FILES),
    },
    "declarations": ownership_entries,
}
(OUT_DIR / "L04A_S_SOURCE_OWNERSHIP_INVENTORY.json").write_text(json.dumps(source_inv_doc, indent=2) + "\n")

# 2. Build DEX Class Family Inventory across debug & pilot APKs
generated_stems = {
    "Lcom/weback/robot/BuildConfig": ("generated", "generated"),
    "Lcom/weback/robot/R": ("generated", "generated"),
    "Lcom/weback/robot/ui/map/ComposableSingletons": ("app/src/main/java/com/weback/robot/ui/map/MapScreen.kt", "shared_main"),
    "Lcom/weback/robot/ui/pilot/ComposableSingletons": ("app/src/main/java/com/weback/robot/ui/pilot/PilotReadinessSheet.kt", "cloud_pilot"),
    "Lcom/weback/robot/ui/screens/ComposableSingletons": ("app/src/main/java/com/weback/robot/ui/screens/DashboardScreen.kt", "shared_main"),
}
dex_stem_to_source.update(generated_stems)

def summarize_apk_stems(variant_key: str):
    stems = {}
    for item in raw_dex[variant_key]["descriptors"]:
        st = item["stem"]
        rec = stems.setdefault(st, {"dex_files": set(), "descriptors": []})
        rec["dex_files"].add(item["dex"])
        rec["descriptors"].append(item["descriptor"])
    return stems

dbg_stems = summarize_apk_stems("debug")
plt_stems = summarize_apk_stems("pilot")
assert set(dbg_stems.keys()) == set(plt_stems.keys())
all_stems = sorted(plt_stems.keys())
assert len(all_stems) == 201

dex_family_records = []
unmapped = []
for st in all_stems:
    if st not in dex_stem_to_source:
        unmapped.append(st)
        src_file, owner = "UNMAPPED", "UNMAPPED"
    else:
        src_file, owner = dex_stem_to_source[st]

    desc_sample = stem_to_dex_desc(st)
    old_rule = matches_rule(desc_sample, PROPOSAL_L01F2_PREFIXES, PROPOSAL_L01F2_STEMS)
    new_rule = matches_rule(desc_sample, RECONCILED_CLOUD_PREFIXES, RECONCILED_CLOUD_STEMS)
    dex_family_records.append({
        "stem": st,
        "source_file": src_file,
        "ownership_classification": owner,
        "debug_dex_files": sorted(dbg_stems[st]["dex_files"]),
        "debug_descriptor_count": len(dbg_stems[st]["descriptors"]),
        "pilot_dex_files": sorted(plt_stems[st]["dex_files"]),
        "pilot_descriptor_count": len(plt_stems[st]["descriptors"]),
        "covered_by_l01f2_proposal_rules": old_rule is not None,
        "l01f2_matching_rule": old_rule,
        "covered_by_l04a_s_reconciled_rules": new_rule is not None,
        "l04a_s_matching_rule": new_rule,
    })

assert not unmapped, f"Unmapped DEX stems: {unmapped}"

cloud_observed = [r for r in dex_family_records if r["ownership_classification"] == "cloud_pilot"]
shared_observed = [r for r in dex_family_records if r["ownership_classification"] != "cloud_pilot"]

omitted_from_l01f2 = [r["stem"] for r in cloud_observed if not r["covered_by_l01f2_proposal_rules"]]
uncovered_by_l04a_s = [r["stem"] for r in cloud_observed if not r["covered_by_l04a_s_reconciled_rules"]]
false_positives_l04a_s = [r["stem"] for r in shared_observed if r["covered_by_l04a_s_reconciled_rules"]]

assert len(uncovered_by_l04a_s) == 0, f"Uncovered cloud stems: {uncovered_by_l04a_s}"
assert len(false_positives_l04a_s) == 0, f"False positives on shared stems: {false_positives_l04a_s}"

dex_inv_doc = {
    "schema_version": 1,
    "stage": "L04A-S",
    "change_id": "LOC-001",
    "canonical_commit": CANONICAL_SHA,
    "apk_provenance": {
        "debug": {
            "path": raw_dex["debug"]["apk_path"],
            "sha256": raw_dex["debug"]["sha256"],
            "dex_files": raw_dex["debug"]["dex_counts"],
            "total_project_descriptors": len(raw_dex["debug"]["descriptors"]),
            "unique_project_stems": len(dbg_stems),
        },
        "pilot": {
            "path": raw_dex["pilot"]["apk_path"],
            "sha256": raw_dex["pilot"]["sha256"],
            "dex_files": raw_dex["pilot"]["dex_counts"],
            "total_project_descriptors": len(raw_dex["pilot"]["descriptors"]),
            "unique_project_stems": len(plt_stems),
        },
    },
    "reconciliation_counts": {
        "observed_project_stems": len(all_stems),
        "observed_cloud_pilot_stems": len(cloud_observed),
        "observed_shared_and_generated_stems": len(shared_observed),
        "observed_cloud_stems_omitted_in_l01f2_proposal": len(omitted_from_l01f2),
        "omitted_stems_exact_list": omitted_from_l01f2,
        "earlier_18_omissions_reconciliation_note": "Earlier pre-audit narrative count of 18 omitted stems omitted PilotUiWorkflow (+1), one of the 7 ExternalPilotAuthorization auxiliary types (+1), and DefaultAppContainer (+1, which is planned to rename to DefaultPilotContainer in L04A). Exact count against 948c0b2 app-pilot.apk is 21 observed cloud stems not in L01F2 explicit list (20 omitted auxiliary/result/workflow types: 4 protocol/auth, 1 protocol/inventory, 7 ExternalPilotAuthorization, 4 KeystoreAeadTokenStore, 3 TokenStore sealed results, 1 PilotUiWorkflow; plus 1 DefaultAppContainer).",
        "future_l04a_cloud_stems_not_yet_in_948c0b2_apks": [
            "Lcom/weback/robot/core/PilotAppContainer",
            "Lcom/weback/robot/core/DefaultPilotContainer",
            "Lcom/weback/robot/core/PilotCapabilityBridgeImpl",
            "Lcom/weback/robot/core/PilotCapabilityBridgeImplKt",
        ],
        "future_l04b_local_live_stems_not_yet_in_948c0b2_apks": sorted(LOCAL_LIVE_DEX_STEMS),
    },
    "observed_dex_families": dex_family_records,
}
(OUT_DIR / "L04A_S_DEX_CLASS_FAMILY_INVENTORY.json").write_text(json.dumps(dex_inv_doc, indent=2) + "\n")

# 3. Build DEX Rule Coverage Report (checking EVERY individual descriptor, not just stems!)
all_pilot_descs = [x["descriptor"] for x in raw_dex["pilot"]["descriptors"]]
covered_descs = []
uncovered_cloud_descs = []
false_pos_descs = []

stem_owner_map = {r["stem"]: r["ownership_classification"] for r in dex_family_records}
for d in all_pilot_descs:
    st = d[:-1].split("$")[0]
    owner = stem_owner_map[st]
    matched = matches_rule(d, RECONCILED_CLOUD_PREFIXES, RECONCILED_CLOUD_STEMS)
    if owner == "cloud_pilot":
        if matched:
            covered_descs.append(d)
        else:
            uncovered_cloud_descs.append(d)
    else:
        if matched:
            false_pos_descs.append(d)

assert len(uncovered_cloud_descs) == 0
assert len(false_pos_descs) == 0

rule_cov_doc = {
    "schema_version": 1,
    "stage": "L04A-S",
    "change_id": "LOC-001",
    "canonical_commit": CANONICAL_SHA,
    "matching_semantics": "if rule.endswith('/'): cls_desc.startswith(rule) else: cls_desc == f'{rule};' or cls_desc.startswith(f'{rule}$')",
    "proposed_cloud_pilot_dex_rules": {
        "package_prefixes_pure_cloud": list(RECONCILED_CLOUD_PREFIXES),
        "exact_class_family_stems_mixed_and_root": sorted(RECONCILED_CLOUD_STEMS),
    },
    "proposed_local_live_dex_rules": sorted(LOCAL_LIVE_DEX_STEMS),
    "coverage_verification_on_948c0b2_apks": {
        "total_project_descriptors_inspected": len(all_pilot_descs),
        "cloud_pilot_descriptors_matched": len(covered_descs),
        "cloud_pilot_descriptors_uncovered": len(uncovered_cloud_descs),
        "shared_or_generated_descriptors_false_positives": len(false_pos_descs),
        "omitted_from_l01f2_now_covered_count": len(omitted_from_l01f2),
        "omitted_from_l01f2_now_covered_stems": omitted_from_l01f2,
        "mixed_packages_kept_unblocked_for_shared_classes": {
            "Lcom/weback/robot/core/": [
                "Lcom/weback/robot/core/AppContainer",
                "Lcom/weback/robot/core/AppContainerDependency",
                "Lcom/weback/robot/core/PilotCapabilityBridge",
                "Lcom/weback/robot/core/OfflineAppContainer",
                "Lcom/weback/robot/core/VariantAppContainerFactory",
                "Lcom/weback/robot/core/BootSessionTimeProvider",
                "Lcom/weback/robot/core/AndroidBootSessionTimeProvider",
                "Lcom/weback/robot/core/AuthMonotonicClock",
                "Lcom/weback/robot/core/AndroidAuthMonotonicClock",
                "Lcom/weback/robot/core/BootTimeSnapshot",
                "Lcom/weback/robot/core/WallClock",
                "Lcom/weback/robot/core/SystemWallClock",
                "Lcom/weback/robot/core/DispatcherProvider",
                "Lcom/weback/robot/core/DefaultDispatcherProvider",
                "Lcom/weback/robot/core/MonotonicClock",
                "Lcom/weback/robot/core/SystemMonotonicClock",
            ],
            "Lcom/weback/robot/security/": [
                "Lcom/weback/robot/security/DiagnosticEvent",
                "Lcom/weback/robot/security/DiagnosticLogger",
                "Lcom/weback/robot/security/InMemoryDiagnosticLogger",
                "Lcom/weback/robot/security/NoOpDiagnosticLogger",
                "Lcom/weback/robot/security/SecretRedactor",
            ],
        },
        "second_reconciliation_gate_requirement": "Mandatory re-audit against actual built L04A app-debug.apk, app-pilot.apk, and app-local.apk DEX files before L04A G5/G6 merge.",
    },
}
(OUT_DIR / "L04A_S_DEX_RULE_COVERAGE_REPORT.json").write_text(json.dumps(rule_cov_doc, indent=2) + "\n")
print("Wrote SOURCE_OWNERSHIP, DEX_CLASS_FAMILY, and DEX_RULE_COVERAGE JSONs successfully.")
print("Cloud observed stems:", len(cloud_observed), "| Shared+Gen:", len(shared_observed), "| Omitted in L01F2:", len(omitted_from_l01f2))
print("Pilot descriptors covered:", len(covered_descs), "| Uncovered:", len(uncovered_cloud_descs), "| FalsePos:", len(false_pos_descs))
