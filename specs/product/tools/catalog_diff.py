"""Compare frozen local sources with the reviewed crosswalk and print sanitized product state."""
import argparse
import json
import re
from pathlib import Path


def unique_map(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Duplicate catalog key: {key}")
        result[key] = value
    return result


def catalog_changes(groups, workflows, inventory, catalog_text):
    reviewed = unique_map((name, group) for group, rows in groups.items() for name in rows["activity_names"])
    actual = unique_map((row["fqcn"], row["category"]) for row in inventory["activities"])
    headings = re.findall(r"^### Workflow (WF-\d+):", catalog_text, re.MULTILINE)
    current_workflows = unique_map((key, None) for key in headings)
    changes = []
    for kind, old, new in (("activity", reviewed, actual), ("workflow", workflows, current_workflows)):
        for key in sorted(old.keys() | new.keys()):
            if key not in old:
                changes.append((kind, key, "UNREVIEWED"))
            elif key not in new:
                changes.append((kind, key, "MISSING_FROM_SOURCE"))
            elif kind == "activity" and old[key] != new[key]:
                changes.append((kind, key, "CATEGORY_CHANGED"))
    return changes


def product_matrix(features, progress):
    state = unique_map((row["id"], row) for row in progress)
    entries = unique_map((row["id"], row) for row in features)
    if state.keys() != entries.keys():
        raise ValueError("Progress and feature IDs differ")
    return [
        {"id": key, "classification": row["baseline_assessment"]["classification"],
         **{field: state[key][field] for field in ("implementation", "assurance", "physical_compatibility")}}
        for key, row in entries.items()
    ]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help="Frozen research final directory")
    args = parser.parse_args()
    product = Path(__file__).resolve().parents[1]
    index = json.loads((product / "feature-index.json").read_text())
    progress = json.loads((product / "progress.json").read_text())
    changes = catalog_changes(index["legacy_activity_groups"], index["legacy_workflows"],
                              json.loads((args.source / "feature_inventory.json").read_text()),
                              (args.source / "04_FEATURE_CATALOG.md").read_text())
    print(json.dumps({"changes": changes, "features": product_matrix(index["features"], progress["features"])}, indent=2))
    return int(bool(changes))


if __name__ == "__main__":
    raise SystemExit(main())
