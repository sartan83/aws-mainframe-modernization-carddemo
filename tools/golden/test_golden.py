#!/usr/bin/env python3
"""Unit and GnuCOBOL smoke tests for tools/golden/."""

from __future__ import annotations

import shutil
import tempfile
import unittest
from decimal import Decimal
from pathlib import Path

import compare
import golden


class CompareTests(unittest.TestCase):
    def test_parse_zoned_decimal_overpunch_and_plain(self) -> None:
        self.assertEqual(compare.parse_zoned_decimal("00000012345{", scale=2), Decimal("1234.50"))
        self.assertEqual(compare.parse_zoned_decimal("000000123450", scale=2), Decimal("1234.50"))
        self.assertEqual(compare.parse_zoned_decimal("00000012345A", scale=2), Decimal("1234.51"))
        self.assertEqual(compare.parse_zoned_decimal("00000012345I", scale=2), Decimal("1234.59"))
        self.assertEqual(compare.parse_zoned_decimal("00000012345}", scale=2), Decimal("-1234.50"))
        self.assertEqual(compare.parse_zoned_decimal("00000012345J", scale=2), Decimal("-1234.51"))
        self.assertEqual(compare.parse_zoned_decimal("00000012345R", scale=2), Decimal("-1234.59"))
        self.assertEqual(compare.parse_zoned_decimal("-000000123451", scale=2), Decimal("-1234.51"))
        self.assertEqual(compare.parse_zoned_decimal("1234.50-"), Decimal("-1234.50"))

    def test_compare_records_matches_plain_vs_overpunch_by_value(self) -> None:
        schema = [
            compare.FieldSpec("acct_id", 0, 11, kind="text"),
            compare.FieldSpec("status", 11, 1, kind="text"),
            compare.FieldSpec("balance", 12, 12, kind="numeric", scale=2),
            compare.FieldSpec("timestamp", 24, 10, kind="ignore"),
        ]
        zos_record = "00000000001Y00000012345{2022-07-19"
        gnu_record = "00000000001Y0000001234502026-12-14"
        self.assertEqual(compare.compare_records(zos_record, gnu_record, fields=schema), [])

        bad_record = "00000000001Y00000012345}2026-12-14"
        diffs = compare.compare_records(zos_record, bad_record, fields=schema)
        self.assertEqual(len(diffs), 1)
        self.assertEqual(diffs[0].field_name, "balance")
        self.assertEqual(diffs[0].reason, "numeric value mismatch")

    def test_compare_files_and_cli(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            p_exp = Path(tmp) / "exp.txt"
            p_act = Path(tmp) / "act.txt"
            p_exp.write_text("00000000001Y00000001000{\n", encoding="ascii")
            p_act.write_text("00000000001Y000000010000\n", encoding="ascii")
            schema = [
                compare.FieldSpec("id", 0, 12, kind="text"),
                compare.FieldSpec("amt", 12, 12, kind="numeric", scale=2),
            ]
            report = compare.compare_files(p_exp, p_act, fields=schema)
            self.assertTrue(report.matched)


class GoldenHarnessTests(unittest.TestCase):
    def test_sanitize_custrec_removes_tabs(self) -> None:
        src = (golden.APP_CPY_DIR / "CUSTREC.cpy").read_text(encoding="latin-1")
        self.assertIn("\t", src)
        sanitized = golden.sanitize_custrec(src)
        self.assertNotIn("\t", sanitized)

    def test_patch_cbstm03a_stubs_tiot_walk(self) -> None:
        src = (golden.APP_CBL_DIR / "CBSTM03A.CBL").read_text(encoding="latin-1")
        patched = golden.patch_cbstm03a_source(src)
        self.assertNotIn("SET ADDRESS OF PSA-BLOCK", patched)
        self.assertIn("OPEN OUTPUT STMT-FILE HTML-FILE.", patched)

    @unittest.skipUnless(shutil.which("cobc"), "cobc (gnucobol) not installed")
    def test_syntax_check_cbstm03a_with_harness_patches(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            _, res = golden.compile_program("CBSTM03A", Path(tmp), syntax_only=True)
            self.assertEqual(res.returncode, 0, msg=res.stderr)

    @unittest.skipUnless(shutil.which("cobc"), "cobc (gnucobol) not installed")
    def test_smoke_cbact01c_and_cbtrn02c(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            work_dir = Path(tmp)

            res1, outs1 = golden.smoke_cbact01c(work_dir)
            self.assertEqual(res1.returncode, 0, msg=f"CBACT01C failed:\n{res1.stderr}\n{res1.stdout}")
            self.assertGreater(outs1["OUTFILE"].stat().st_size, 0)
            self.assertGreater(outs1["ARRYFILE"].stat().st_size, 0)

            res2, outs2 = golden.smoke_cbtrn02c(work_dir)
            self.assertIn(
                res2.returncode,
                (0, 4),
                msg=f"CBTRN02C failed:\n{res2.stderr}\n{res2.stdout}",
            )
            self.assertIn("END OF EXECUTION OF PROGRAM CBTRN02C", res2.stdout)
            self.assertGreater(outs2["TRANFILE_TXT"].stat().st_size, 0)
            self.assertGreater(outs2["ACCTFILE_TXT"].stat().st_size, 0)
            self.assertGreater(outs2["TCATBALF_TXT"].stat().st_size, 0)
            self.assertGreater(outs2["DALYREJS"].stat().st_size, 0)


if __name__ == "__main__":
    unittest.main()
