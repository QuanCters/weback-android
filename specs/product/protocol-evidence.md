# Protocol evidence and activation gates

## Evidence levels
E0 Unknown/hypothesis; E1 static legacy observation (exact class/method or frozen finding); E2 independently checked contract fixture or capture interpretation with model/firmware scope; E3 authorized physical behavior on exact candidate. E2 fixtures alone do not prove live service acceptance; observed behavior does not establish authenticated control. Use `templates/protocol-contract.md` for every new real adapter or feature. Record provenance, held-out/negative controls, known unknowns and approval. No fabricated samples.

## LAN HOSLAM: preserve confirmed boundary
TCP 9999 is receive-only, manual canonical RFC1918 IPv4 and explicit consent, no DNS/proxy/app payload. Frame: magic 8 bytes (`hoslmap\0`, `hoslcac\0`, `hosltraj`), u32 LE total length at 8, body, u32 LE additive unsigned checksum modulo 2^32. Existing bounds 16..2 MiB, MAP width/height u32 LE at 28/32, raw grayscale at 36, align4 zero pad, max 1024 each and 1,048,576 pixels. Metadata 12..27 opaque, AUX exact 20 bytes opaque 4, TRAJ `(L-16)%8==0` opaque records. Do not decode opaque fields by guess. Synthetic empty trajectory is defensive rule, not confirmed vendor emission. Cloud ZLIB is distinct. Use existing codec tests/fixtures; no parser relaxation to avoid bugs.

## Evidence anchor and limits
- E-002 private owner capture: prior accepted 230 frames (77 MAP,77 AUX,76 TRAJ), 73 unique raster hashes; raw capture remains local; not proof of Android wire capture. D1/R2 observed Android MAP 35 frames; HIL-01 21/21, HIL-04 6/6 functional, HIL-05 pass reported. D2 observed 64 cycles at 308x325, ~140.8s and manual stop. R1 timeout and owner short disconnect cause unresolved. Accepted APK `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` bound to old candidate only.
- AX3000HV2 conntrack: observed first 10 packets/9,996 inbound bytes per target flow, no complete MAP/FIN/RST; strong empirical cap hypothesis, no full-wire PASS. No need to repeat. WAN independence unknown.
- Static RE: cloud shadow real-time flat state vs REST desired wrapper, distinct cloud ZLIB, model-specific routes, legacy SoftAP/BLE framing. Static observed Clean/Pause/GoHome tokens are not a LAN control protocol. Current cloud server/auth acceptance and model support require evidence; no guessed endpoints, passwords, refresh strategy or CAPTCHA bypass.

## Unknown register mapping
U01 model/firmware → WB-001/006/030/034; U02 reliability → WB-002/004/035; U03 coordinates → WB-019/021/024–026; U04 trajectory → WB-020; U05 AUX → WB-021; U06 occupancy → WB-019; U07 status/settings → WB-010/011/016/017/029/030; U08 control → WB-012–018/024–027/031; U09 firmware → WB-034 research only; U10 WAN → WB-032; U11 identity → WB-006; U12 existing build/policy → adoption/WB-035. Preserve original U IDs; do not mark closed from this document.

## Activation rule
LOCAL_ONLY permits ordinary non-network code/synthetic tests. LOCAL_READ_ONLY_EXISTING permits preservation of existing source only, no new live tests by default. EVIDENCE_REQUIRED permits offline research, contract draft, capability-disabled implementation and simulator tests; real behavior stays BLOCKED until actual evidence and required PO/Lead approval. RESEARCH_ONLY permits non-invasive offline documentation only. FINAL_ONLY covers candidate integration and deferred assurance, hardware only under separate authorization. No generic capability adapter may grant itself authority.
