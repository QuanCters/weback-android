import unittest

from catalog_diff import catalog_changes, product_matrix


class CatalogDiffTest(unittest.TestCase):
    def test_new_removed_and_reclassified_entries_stay_visible(self):
        groups = {"control": {"activity_names": ["Move", "Gone"]}}
        inventory = {"activities": [{"fqcn": "Move", "category": "settings"},
                                    {"fqcn": "New", "category": "control"}]}
        changes = catalog_changes(groups, {"WF-01": {}}, inventory, "### Workflow WF-02: Demo")
        self.assertEqual(changes, [
            ("activity", "Gone", "MISSING_FROM_SOURCE"),
            ("activity", "Move", "CATEGORY_CHANGED"),
            ("activity", "New", "UNREVIEWED"),
            ("workflow", "WF-01", "MISSING_FROM_SOURCE"),
            ("workflow", "WF-02", "UNREVIEWED"),
        ])

    def test_matrix_keeps_physical_and_assurance_separate(self):
        features = [{"id": "WB-001", "baseline_assessment": {"classification": "UNSUPPORTED_BY_DEVICE"}}]
        progress = [{"id": "WB-001", "implementation": "IMPLEMENTED", "assurance": "DEFERRED",
                     "physical_compatibility": "NOT_EVALUATED_FOR_BATCH", "private_id": "do-not-export"}]
        self.assertEqual(product_matrix(features, progress), [{
            "id": "WB-001", "classification": "UNSUPPORTED_BY_DEVICE", "implementation": "IMPLEMENTED",
            "assurance": "DEFERRED", "physical_compatibility": "NOT_EVALUATED_FOR_BATCH",
        }])

    def test_duplicate_source_record_cannot_be_hidden_by_set_conversion(self):
        rows = [{"fqcn": "One", "category": "control"}] * 2
        with self.assertRaises(ValueError):
            catalog_changes({}, {}, {"activities": rows}, "")

    def test_matrix_rejects_missing_or_extra_progress_rows(self):
        with self.assertRaises(ValueError):
            product_matrix([], [{"id": "WB-999"}])
