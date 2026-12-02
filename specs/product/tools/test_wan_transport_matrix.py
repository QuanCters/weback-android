import json
import unittest
from pathlib import Path


PRODUCT = Path(__file__).resolve().parents[1]
MATRIX = PRODUCT / "features/WB-032/transport-matrix.json"


class WanTransportMatrixTest(unittest.TestCase):
    def test_all_features_have_one_evidenced_target_transport_class(self):
        matrix = json.loads(MATRIX.read_text())
        index_path = (MATRIX.parent / matrix["evidence_index"]).resolve()
        self.assertEqual(PRODUCT / "feature-index.json", index_path)
        index = json.loads(index_path.read_text())
        features = {row["id"]: row for row in index["features"]}
        classes = {"LOCAL_NATIVE", "LOCAL_READ_ONLY", "CLOUD_REQUIRED",
                   "LOCAL_APP_ONLY", "UNSUPPORTED", "UNKNOWN"}
        ids = [row["id"] for row in matrix["features"]]
        self.assertCountEqual([f"WB-{n:03d}" for n in range(1, 36)], ids)
        for row in matrix["features"]:
            with self.subTest(feature=row["id"]):
                self.assertIn(row["transport"], classes)
                self.assertTrue(row["basis"].strip())
                baseline = features[row["id"]]["baseline_assessment"]
                self.assertTrue(baseline["source_and_test_refs"])
                for path in baseline["source_and_test_refs"]:
                    self.assertTrue((PRODUCT.parents[1] / path).is_file(), path)

    def test_fixtures_and_ordinary_lan_do_not_establish_physical_wan_independence(self):
        matrix = json.loads(MATRIX.read_text())
        rows = {r["id"]: r for r in matrix["features"]}
        self.assertEqual("WAN_INDEPENDENCE_UNVERIFIED", matrix["physical_wan_assurance"])
        self.assertEqual("NOT_RUN", matrix["device_isolation_test"])
        expected = {f"WB-{n:03d}": "UNKNOWN" for n in range(1, 36)}
        for number in (1, 3, 4, 5, 33, 35):
            expected[f"WB-{number:03d}"] = "LOCAL_APP_ONLY"
        for number in (7, 8, 9, 22):
            expected[f"WB-{number:03d}"] = "CLOUD_REQUIRED"
        expected["WB-002"] = "LOCAL_READ_ONLY"
        self.assertEqual(expected, {ident: row["transport"] for ident, row in rows.items()})
        self.assertEqual(
            "Raster frames were received over LAN while WAN was available.",
            rows["WB-002"]["basis"],
        )
        self.assertEqual(
            "The mock viewer displays a packaged fixture. Live cloud ingestion requires a verified cloud source.",
            rows["WB-022"]["basis"],
        )
        self.assertEqual("LOCAL_READ_ONLY", rows["WB-002"]["transport"])
        for feature in ("WB-010", "WB-012", "WB-013", "WB-014"):
            self.assertEqual("UNKNOWN", rows[feature]["transport"])
        for feature in ("WB-007", "WB-008", "WB-009", "WB-022"):
            self.assertEqual("CLOUD_REQUIRED", rows[feature]["transport"])
