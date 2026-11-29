#!/usr/bin/env python3
import hashlib
import json
import re
import subprocess
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

from verification.checks.apk_validator import parse_dex_classes

SCRATCH = Path("/home/quan/.gemini/antigravity-cli/brain/dfa49825-9245-48ba-8889-5667279178ad/scratch")
SCRATCH.mkdir(parents=True, exist_ok=True)

old_files = set(
    subprocess.check_output(["git", "ls-tree", "-r", "--name-only", "184175a", "app/src/test/java"])
    .decode()
    .splitlines()
)

def parse_junit(dir_path: str):
    res = {}
    for x in sorted(Path(dir_path).glob("TEST-*.xml")):
        root = ET.parse(x).getroot()
        cname = root.attrib["name"]
        cases = []
        for tc in root.findall("testcase"):
            status = "PASS"
            if tc.find("failure") is not None:
                status = "FAIL"
            elif tc.find("error") is not None:
                status = "ERROR"
            elif tc.find("skipped") is not None:
                status = "SKIP"
            cases.append({
                "classname": tc.attrib.get("classname", cname),
                "name": tc.attrib["name"],
                "status": status,
            })
        res[cname] = {"xml_file": str(x), "cases": cases}
    return res

dbg = parse_junit("app/build/test-results/testDebugUnitTest")
plt = parse_junit("app/build/test-results/testPilotUnitTest")

cloud_import_re = re.compile(
    r"com\.weback\.robot\.(app\.pilot|app\.session|protocol\.auth|protocol\.inventory|protocol\.pilot|protocol\.ws|ui\.pilot|"
    r"security\.(AuthorizedPilotEndpointTrustPolicy|EndpointTrustPolicy|ExternalPilotAuthorization|KeystoreAeadTokenStore|"
    r"PasswordDigestStrategy|PilotSanitizedExporter|UriValidator|ProductionEndpointTrustPolicy|TestLoopbackTrustPolicy|"
    r"OkHttpSecurityGuard|AndroidKeystoreAeadCipherProvider|AeadCipherProvider|TokenStore|TokenSaveResult|TokenLoadResult|"
    r"TokenClearResult|AndroidInstalledApkVerifier|InstalledApkVerifier|InstalledApkVerification|"
    r"FileBackedProvisionedPilotAuthorizationStore|InMemoryProvisionedPilotAuthorizationStore|"
    r"ProvisionedPilotAuthorizationStore|ProvisionedAuthorizationLoadResult|ExternalPilotAuthorizationLoader|"
    r"ConsumeAuthorizationResult|PilotActiveCallRegistry|PilotClientFactory))"
)

files_info = []
for src_set in ["test", "androidTest"]:
    for p in sorted(Path(f"app/src/{src_set}/java").rglob("*.kt")):
        rel = str(p)
        txt = p.read_text(encoding="utf-8")
        pkg_m = re.search(r"(?m)^package\s+([A-Za-z0-9_.]+)", txt)
        pkg = pkg_m.group(1) if pkg_m else ""
        cls_m = re.findall(r"(?m)^(?:open |abstract |internal |private )?class\s+([A-Za-z0-9_]+)", txt)
        obj_m = re.findall(r"(?m)^(?:internal |private )?object\s+([A-Za-z0-9_]+)", txt)
        imports = re.findall(r"(?m)^import\s+([A-Za-z0-9_.*]+)", txt)
        at_tests = len(re.findall(r"@Test\b", txt))
        stem = p.stem
        chosen_cls = stem if stem in cls_m else (cls_m[0] if cls_m else (obj_m[0] if obj_m else None))
        fqcn = f"{pkg}.{chosen_cls}" if chosen_cls else None
        dbg_entry = dbg.get(fqcn, {"xml_file": None, "cases": []}) if src_set == "test" and fqcn else {"xml_file": None, "cases": []}
        plt_entry = plt.get(fqcn, {"xml_file": None, "cases": []}) if src_set == "test" and fqcn else {"xml_file": None, "cases": []}
        is_legacy = rel in old_files
        uses_default_app_container = "DefaultAppContainer" in txt or "PilotContainerTestHooks" in txt
        cloud_imports = sorted({m.group(0) for m in cloud_import_re.finditer(txt)})
        fixtures = sorted(set(re.findall(
            r"(valid_mixed\.bin|bad_checksum\.bin|bad_padding\.bin|truncated\.bin|oversized_header\.bin|unknown_magic\.bin|zero_width\.bin|manifest\.json)",
            txt
        )))
        # Scan for src/main path literals
        scans_src_main = ("src/main" in txt) or ("app/src/main" in txt)
        files_info.append({
            "path": rel,
            "source_set": src_set,
            "fqcn": fqcn,
            "role": "test_class" if at_tests > 0 else "helper",
            "is_legacy_184175a": is_legacy,
            "at_test_count": at_tests,
            "debug_xml_file": dbg_entry["xml_file"],
            "debug_xml_count": len(dbg_entry["cases"]),
            "pilot_xml_file": plt_entry["xml_file"],
            "pilot_xml_count": len(plt_entry["cases"]),
            "uses_default_app_container": uses_default_app_container,
            "cloud_imports": cloud_imports,
            "scans_src_main": scans_src_main,
            "fixtures": fixtures,
            "project_imports": [i for i in imports if i.startswith("com.weback.robot")],
            "cases": dbg_entry["cases"],
        })

(SCRATCH / "raw_test_audit.json").write_text(json.dumps(files_info, indent=2))

# Extract all declarations in app/src/main/java
main_decls = []
for p in sorted(Path("app/src/main/java").rglob("*.kt")):
    rel = str(p)
    txt = p.read_text(encoding="utf-8")
    pkg_m = re.search(r"(?m)^package\s+([A-Za-z0-9_.]+)", txt)
    pkg = pkg_m.group(1) if pkg_m else ""
    types = re.findall(r"(?m)^(?:(public|internal|private)\s+)?(?:[a-z]+\s+)*(class|interface|object)\s+([A-Za-z0-9_]+)", txt)
    top_funs = re.findall(r"(?m)^(?:(public|internal|private)\s+)?(?:suspend\s+|inline\s+)*fun\s+([A-Za-z0-9_]+)", txt)
    comp_funs = re.findall(r"(?m)^@Composable\s*\n(?:(?:public|internal|private)\s+)?fun\s+([A-Za-z0-9_]+)", txt)
    top_vals = re.findall(r"(?m)^(?:(public|internal|private)\s+)?(?:const\s+)?(?:val|var)\s+([A-Za-z0-9_]+)", txt)
    imports = re.findall(r"(?m)^import\s+([A-Za-z0-9_.*]+)", txt)
    main_decls.append({
        "file": rel,
        "package": pkg,
        "types": [{"vis": v or "public", "kind": k, "name": n} for v, k, n in types],
        "top_funs": [{"vis": v or "public", "name": n} for v, n in top_funs] + [{"vis": "public", "name": f"@Composable {n}"} for n in comp_funs],
        "top_vals": [{"vis": v or "public", "name": n} for v, n in top_vals],
        "project_imports": [i for i in imports if i.startswith("com.weback.robot")],
        "third_party_imports": [i for i in imports if not i.startswith("com.weback.robot") and not i.startswith("kotlin") and not i.startswith("java.")],
    })

(SCRATCH / "raw_main_decls.json").write_text(json.dumps(main_decls, indent=2))

# Extract DEX descriptors
dex_data = {}
for variant, rel in [("debug", "app/build/outputs/apk/debug/app-debug.apk"), ("pilot", "app/build/outputs/apk/pilot/app-pilot.apk")]:
    p = Path(rel)
    sha = hashlib.sha256(p.read_bytes()).hexdigest()
    descs = []
    dex_counts = {}
    with zipfile.ZipFile(p, "r") as zf:
        for d in sorted(n for n in zf.namelist() if n.endswith(".dex")):
            all_d = parse_dex_classes(zf.read(d), d)
            proj_d = [c for c in all_d if c.startswith("Lcom/weback/robot/")]
            dex_counts[d] = {"all_classes": len(all_d), "project_classes": len(proj_d)}
            for c in proj_d:
                descs.append({"dex": d, "descriptor": c, "stem": c[:-1].split("$")[0]})
    dex_data[variant] = {"apk_path": rel, "sha256": sha, "dex_counts": dex_counts, "descriptors": descs}

(SCRATCH / "raw_dex_descriptors.json").write_text(json.dumps(dex_data, indent=2))

helpers = [f for f in files_info if f["source_set"] == "test" and f["role"] == "helper"]
tclasses = [f for f in files_info if f["source_set"] == "test" and f["role"] == "test_class"]
legacy_t = [f for f in tclasses if f["is_legacy_184175a"]]
new_t = [f for f in tclasses if not f["is_legacy_184175a"]]

print("test/ helpers:", len(helpers), [h["path"] for h in helpers])
print("test/ test_classes:", len(tclasses), "debug_xml:", sum(f["debug_xml_count"] for f in tclasses), "pilot_xml:", sum(f["pilot_xml_count"] for f in tclasses))
print("legacy (184175a):", len(legacy_t), "+1 helper =", len(legacy_t) + 1, "tests =", sum(f["debug_xml_count"] for f in legacy_t))
print("new (L02A-L03A):", len(new_t), "+1 helper =", len(new_t) + 1, "tests =", sum(f["debug_xml_count"] for f in new_t))
for f in tclasses:
    if f["at_test_count"] != f["debug_xml_count"] or f["debug_xml_count"] != f["pilot_xml_count"]:
        print("COUNT MISMATCH:", f["path"], f["at_test_count"], f["debug_xml_count"], f["pilot_xml_count"])
print("DEX debug stems:", len({x["stem"] for x in dex_data["debug"]["descriptors"]}), "pilot stems:", len({x["stem"] for x in dex_data["pilot"]["descriptors"]}))
