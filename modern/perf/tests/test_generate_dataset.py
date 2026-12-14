"""Unit tests for the deterministic CardDemo performance dataset generator."""

from __future__ import annotations

import csv
import json
import sys
import tempfile
import unittest
from pathlib import Path

PERF_DIR = Path(__file__).resolve().parents[1]
if str(PERF_DIR) not in sys.path:
    sys.path.insert(0, str(PERF_DIR))

from generate_dataset import (  # noqa: E402
    BASELINE_CUSTOMERS,
    BASELINE_PENDING_AUTH_SUMMARIES,
    BASELINE_TRANSACTIONS,
    DAILY_TRAN_RECORD_LENGTH,
    GeneratorConfig,
    card_number_for_index,
    encode_zoned_decimal,
    generate_dataset,
)


class GenerateDatasetTest(unittest.TestCase):

    def test_zoned_decimal_encoding_positive_and_negative(self) -> None:
        self.assertEqual(encode_zoned_decimal(0, 11), "0000000000{")
        self.assertEqual(encode_zoned_decimal(12345, 11), "0000001234E")
        self.assertEqual(encode_zoned_decimal(-9190, 11), "0000000919}")
        self.assertEqual(encode_zoned_decimal(-5047, 11), "0000000504P")

    def test_byte_identical_determinism_for_same_seed(self) -> None:
        with tempfile.TemporaryDirectory() as tmp1, tempfile.TemporaryDirectory() as tmp2:
            m1 = generate_dataset(GeneratorConfig(
                scale=2, seed=42, output_dir=Path(tmp1), daily_tran_count=25,
            ))
            m2 = generate_dataset(GeneratorConfig(
                scale=2, seed=42, output_dir=Path(tmp2), daily_tran_count=25,
            ))
            self.assertEqual(m1["counts"], m2["counts"])
            self.assertEqual(m1["checksums_sha256"], m2["checksums_sha256"])

            # Different seed must produce different customer/transaction checksums
            with tempfile.TemporaryDirectory() as tmp3:
                m3 = generate_dataset(GeneratorConfig(
                    scale=2, seed=99, output_dir=Path(tmp3), daily_tran_count=25,
                ))
                self.assertNotEqual(
                    m1["checksums_sha256"]["custdat.csv"],
                    m3["checksums_sha256"]["custdat.csv"],
                )
                self.assertNotEqual(
                    m1["checksums_sha256"]["transact.csv"],
                    m3["checksums_sha256"]["transact.csv"],
                )

    def test_exact_scaled_counts_and_referential_integrity(self) -> None:
        scale = 4
        daily_count = 40
        with tempfile.TemporaryDirectory() as tmp:
            out_dir = Path(tmp)
            manifest = generate_dataset(GeneratorConfig(
                scale=scale,
                seed=20261214,
                output_dir=out_dir,
                daily_tran_count=daily_count,
            ))
            counts = manifest["counts"]
            self.assertEqual(counts["usrsec"], 10)
            self.assertEqual(counts["trantype"], 7)
            self.assertEqual(counts["trancatg"], 18)
            self.assertEqual(counts["discgrp"], 51)
            self.assertEqual(counts["custdat"], BASELINE_CUSTOMERS * scale)
            self.assertEqual(counts["acctdat"], BASELINE_CUSTOMERS * scale)
            self.assertEqual(counts["carddat"], BASELINE_CUSTOMERS * scale)
            self.assertEqual(counts["cardxref"], BASELINE_CUSTOMERS * scale)
            self.assertEqual(counts["tcatbalf"], BASELINE_CUSTOMERS * scale)
            self.assertEqual(counts["transact"], BASELINE_TRANSACTIONS * scale)
            self.assertEqual(
                counts["pending_auth_summary"],
                BASELINE_PENDING_AUTH_SUMMARIES * scale,
            )
            self.assertEqual(
                counts["pending_auth_detail"],
                BASELINE_PENDING_AUTH_SUMMARIES * scale * 2,
            )
            self.assertEqual(counts["dailytran_records"], daily_count)

            # Verify FK integrity across CSVs
            with (out_dir / "custdat.csv").open(encoding="utf-8") as fh:
                cust_ids = {row["cust_id"] for row in csv.DictReader(fh)}
            with (out_dir / "acctdat.csv").open(encoding="utf-8") as fh:
                acct_rows = list(csv.DictReader(fh))
                acct_ids = {row["acct_id"] for row in acct_rows}
                # All generated accounts should have positive balance for billpay testing
                for row in acct_rows:
                    self.assertGreater(float(row["curr_bal"]), 0.0)
                    self.assertEqual(row["active_status"], "Y")
            with (out_dir / "carddat.csv").open(encoding="utf-8") as fh:
                card_rows = list(csv.DictReader(fh))
                card_nums = {row["card_num"] for row in card_rows}
                for row in card_rows:
                    self.assertIn(row["acct_id"], acct_ids)
                    self.assertEqual(len(row["card_num"]), 16)
                    self.assertTrue(row["card_num"].isdigit())
            with (out_dir / "cardxref.csv").open(encoding="utf-8") as fh:
                for row in csv.DictReader(fh):
                    self.assertIn(row["card_num"], card_nums)
                    self.assertIn(row["cust_id"], cust_ids)
                    self.assertIn(row["acct_id"], acct_ids)
            with (out_dir / "transact.csv").open(encoding="utf-8") as fh:
                for row in csv.DictReader(fh):
                    self.assertEqual(len(row["tran_id"]), 16)
                    self.assertTrue(row["tran_id"].isdigit())
                    self.assertIn(row["tran_card_num"], card_nums)

            # Verify manifest.json is valid JSON on disk
            disk_manifest = json.loads((out_dir / "manifest.json").read_text(encoding="utf-8"))
            self.assertEqual(disk_manifest["scale"], scale)
            self.assertEqual(disk_manifest["key_ranges"]["min_card_num"], card_number_for_index(1))

    def test_dailytran_fixed_width_350_bytes(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            out_dir = Path(tmp)
            generate_dataset(GeneratorConfig(
                scale=1, seed=7, output_dir=out_dir, daily_tran_count=15,
            ))
            lines = (out_dir / "dailytran.txt").read_text(encoding="utf-8").splitlines()
            self.assertEqual(len(lines), 15)
            for line in lines:
                self.assertEqual(len(line), DAILY_TRAN_RECORD_LENGTH)
                # Key (0..16) must be 16 ASCII digits
                self.assertTrue(line[0:16].isdigit())
                # Card num (262..278) must be 16 ASCII digits
                self.assertTrue(line[262:278].isdigit())
                # Amount (132..143) must be 10 digits + overpunch char
                self.assertTrue(line[132:142].isdigit())
                self.assertIn(line[142], "{ABCDEFGHI}JKLMNOPQR")


if __name__ == "__main__":
    unittest.main()
