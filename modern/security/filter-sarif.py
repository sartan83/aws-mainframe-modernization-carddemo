#!/usr/bin/env python3
"""Filter documented CodeQL suppressions from SARIF outputs and enforce zero
remaining error/warning security alerts.

Usage:
    python3 modern/security/filter-sarif.py <sarif-dir> <suppressions-json>
"""

import glob
import json
import os
import sys


def filter_sarif_files(sarif_dir: str, suppressions_path: str) -> list[str]:
    with open(suppressions_path, encoding="utf-8") as fh:
        entries = json.load(fh)
    accepted = {(e["rule"], e["path"]): e["reason"] for e in entries}

    sarif_files = sorted(glob.glob(os.path.join(sarif_dir, "*.sarif")))
    if not sarif_files:
        raise FileNotFoundError(f"No .sarif files found in {sarif_dir}")

    alerts: list[str] = []
    for sarif_file in sarif_files:
        with open(sarif_file, encoding="utf-8") as fh:
            sarif = json.load(fh)

        for run in sarif.get("runs", []):
            rules = {
                r["id"]: r
                for r in run.get("tool", {}).get("driver", {}).get("rules", [])
            }
            kept = []
            for res in run.get("results", []):
                locations = res.get("locations", [])
                if locations:
                    loc = locations[0].get("physicalLocation", {})
                    uri = loc.get("artifactLocation", {}).get("uri", "")
                    line = loc.get("region", {}).get("startLine", "?")
                else:
                    uri = ""
                    line = "?"

                rule_id = res.get("ruleId", "")
                if (rule_id, uri) in accepted:
                    print(f"suppressed {rule_id} {uri}: {accepted[(rule_id, uri)]}")
                    continue

                kept.append(res)
                if res.get("suppressions"):
                    continue

                level = res.get("level") or rules.get(rule_id, {}).get(
                    "defaultConfiguration", {}
                ).get("level", "warning")
                if level in ("error", "warning"):
                    alerts.append(f"{rule_id} {uri}:{line} ({level})")

            run["results"] = kept

        with open(sarif_file, "w", encoding="utf-8") as fh:
            json.dump(sarif, fh)

    return alerts


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print(f"Usage: {argv[0]} <sarif-dir> <suppressions-json>", file=sys.stderr)
        return 2

    alerts = filter_sarif_files(argv[1], argv[2])
    if alerts:
        print("CodeQL error/warning alerts found:")
        for alert in alerts:
            print(f"  - {alert}")
        return 1

    print("CodeQL: no error/warning security alerts")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
