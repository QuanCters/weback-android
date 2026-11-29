# Stage L01R — Protocol Contract & Oracle Review (`HOSLAM TCP`)

- **Target Documents:** `specs/changes/LOC-001/design.md` (§2, §3), `requirements.md` (`REQ-LOCAL-502`..`504`), `hoslam-evidence-and-unknowns.md`, `validation.md` (`TEST-LOCAL-502`..`511`), `docs/rapido_spec_pack/HOSLAM_PROTOCOL_SPEC.md`, `docs/rapido_spec_pack/tools/verify_capture.py`, `docs/rapido_spec_pack/fixtures/*`

---

## 1. Independent Binary & Wire Audit

| Protocol Element | `LOC-001` Spec Statement | Independent Audit Result | Evidence / Defect Ref |
|---|---|---|---|
| **Magic bytes** | `68 6f 73 6c 6d 61 70 00` (`hoslmap\0`), `68 6f 73 6c 63 61 63 00` (`hoslcac\0`), `68 6f 73 6c 74 72 61 6a` (`hosltraj`) | **VERIFIED** against `valid_mixed.bin` offsets `0`, `44`, `64`, `88`, `132`, `176` and `verify_capture.py` | Clean |
| **Frame length (`8..11`)** | Unsigned 32-bit LE, `16 <= L <= 2_097_152` checked before body allocation | **DEFECT (`FIND-L01R-02`)**: `design.md` line 54 shift expression omits `.toLong() and 0xFFL` per byte (`b3 shl 24` overflows signed `Int`); `TEST-LOCAL-505` permits `InvalidLength` on `0x80000010`/`0xFFFFFFFF`, masking signed-`Int` length bugs | `FIND-L01R-02` (`P1`) |
| **Raw uint8 raster (`36..`)** | Row-major u8 grayscale at offset 36 (`b & 0xFF`, `RGBA=(v,v,v,255)`), zero `Inflater`/ZLIB/LZ4, no flip/transpose/quantization | **VERIFIED** (correctly reverses Stage 0 ZLIB assumption; preserves cloud `REG-04` ZLIB strictly outside local HOSLAM) | Clean |
| **`W` / `H` & overflow** | u32 LE at offsets `28` (`W`), `32` (`H`); `W in 1..1024`, `H in 1..1024`, `W.toLong() * H.toLong() <= 1_048_576L` before allocation | **VERIFIED** for valid bounds; max `1024x1024` yields `total = 1_048_616 <= 2_097_152`. `TEST-LOCAL-506` should also explicitly cover `H=0` and `hoslmap\0` `< 40` / `L > aligned + 4` | `FIND-L01R-02`, `FIND-L01R-07` |
| **Alignment & padding** | `end = 36L + W * H`, `aligned = (end + 3L) and 3L.inv()`, `L == aligned + 4L`, pad `[end..aligned-1]` all `0x00` | **VERIFIED** against `valid_mixed.bin` (`2x2` pad `0`, `3x1` pad `1`, `2x1` pad `2`, `1x1` pad `3`) and `bad_padding.bin` (`0x01` pad with matching checksum `1298`). Typed error for `< 40` and `L != aligned + 4L` needs pinning; `TEST-LOCAL-506` should test nonzero pad at indices `1` and `2` | `FIND-L01R-02`, `FIND-L01R-07` |
| **Additive checksum** | `sum(frame[0..L-5] & 0xFF) mod 2^32 == u32 LE at [L-4..L-1]` | **VERIFIED** (`(2_097_152 - 4) * 255 = 534,772,740 < 2^32`; all 6 frames in `valid_mixed.bin` match independently: `1424`, `943`, `1342`, `1297`, `1168`, `1167`; `bad_checksum.bin` mutates pixel `00 -> 01` keeping `1424`) | Clean |
| **Max frame / raster caps** | `2 MiB` (`2_097_152` B) frame, `1024x1024` raster explicitly labeled application defensive limits, not protocol maxima | **VERIFIED** (`oversized_header.bin` = 12 bytes declaring `0x00200001 = 2_097_153` tests cap+1 pre-allocation rejection) | Clean |
| **`hoslcac\0` & `hosltraj`** | `hoslcac\0`: `L == 20`, `12..15` opaque. `hosltraj`: `L >= 16 && (L - 16) % 8 == 0`, float32 pairs opaque (no pose overlay) | **VERIFIED** structurally (`1` aux payload `0000803e`, `1` traj `1.5f, -2.0f` in `valid_mixed.bin`). Recommend explicitly testing `N=0` (`L=16`) and `NaN`/`Infinity` floats in `TEST-LOCAL-508` | `FIND-L01R-07` (`P2`) |
| **Unknowns preservation** | Map metadata `12..27`, `hoslcac\0`, `hosltraj` transforms, pixel-to-occupancy semantics stay unverified (`U03`..`U06`) | **VERIFIED** (zero invented semantics or pose overlays) | Clean |
| **Fragmented / coalesced TCP** | `1`, `7`, `12`, every boundary `1..len-1`, random, concatenated chunks | **VERIFIED** conceptually; **`L02A` blocked** because `Task 2` allowed paths exclude `app/src/test/resources/` where `valid_mixed.bin` would live | `FIND-L01R-01` (`P1`) |
| **Truncation / errors / EOF** | Boundary EOF -> `Disconnected`; mid-frame EOF -> `TruncatedFrame`; 0-map invalid for map view; fail-closed without resync | **DEFECT (`FIND-L01R-02`)**: `EndOfStream` undefined vs `Disconnected`; error offset (frame start vs byte offset) undefined; `L02A` `HoslamStreamFramer` output contract undefined; `AC-502.2` mixes `L02A`, `L02B`, `L03A`, `L04B` failures | `FIND-L01R-01`, `FIND-L01R-02` (`P1`) |
| **Session reset / lifecycle** | Reset parser across sessions; deadlines `5s`/`30s`/`10s`/`15s`/`180s`; `aux`/`traj` do not reset staleness | **DEFECT (`FIND-L01R-05`)**: FSM in `design.md` §3 lacks `Stale -> Error` edge (`15s` `frameRead`, codec failure, `180s` cap) and `WaitingForMap -> Error` `15s` mid-frame timeout | `FIND-L01R-05` (`P1`) |

---

## 2. Independent Fixture & Tool Reproduction (Read-Only)

Executed read-only against `docs/rapido_spec_pack/fixtures/` on `2026-11-27`:

1. **`valid_mixed.bin`** (`220` bytes, SHA-256 `631aa7fabc331da5b9245a193a4f00c0a242096e487db96dfca2707835a46fe5`):
   - `verify_capture.py`: exit `0` (`PASS`), `counts: {map: 4, aux: 1, trajectory: 1}`, `dimensions: {2x2: 1, 3x1: 1, 2x1: 1, 1x1: 1}`, `padding: {0: 1, 1: 1, 2: 1, 3: 1}`, `unique_rasters: 4`.
   - Independent Python byte parser confirmed exact pixel hex & SHA-256 digests matching `manifest.json`: `2x2` `007f80ff` (`89273d2f...`), `3x1` `ff0080` (`ef192b7a...`), `2x1` `807f` (`e65aceb8...`), `1x1` `ff` (`a8100ae6...`).
2. **Negative Vectors (All 6 SHA-256 matched `manifest.json`, all exited `1` in `verify_capture.py`):**
   - `bad_checksum.bin` (`44` B, `47c0c4c6...`): `FAIL: checksum mismatch: 0` (pixel 0 mutated `00->01`, stored checksum `1424` vs computed `1425`).
   - `bad_padding.bin` (`44` B, `197a8fb2...`): `FAIL: layout/padding: 0` (3x1 raster, pad byte `01`, stored checksum `1298` matches byte sum `1298`).
   - `truncated.bin` (`43` B, `73bfe975...`): `FAIL: truncated body: 0` (44-byte frame truncated to 43 bytes).
   - `oversized_header.bin` (`12` B, `9a27de4e...`): `FAIL: invalid length: 0` (length `0x00200001 = 2,097,153`).
   - `unknown_magic.bin` (`16` B, `afa798ad...`): `FAIL: invalid magic: 0` (magic `"unknown!"`, valid len `16`, valid checksum `833`).
   - `zero_width.bin` (`40` B, `40996e4c...`): `FAIL: dimensions: 0` (`W=0, H=1`, valid len `40`, valid checksum `907`).
3. **Private Capture (`E-002` — `hoslmap_20261127_075438.bin`):** **`NOT_RUN`** (not present in workspace or spec pack).
