#!/usr/bin/env python3
"""Fixed-width and numeric-by-value golden comparator for CardDemo batch outputs.

Handles z/OS EBCDIC zoned-decimal overpunch characters ({, A-I for positive;
}, J-R for negative) versus GnuCOBOL plain ASCII digits so Java and COBOL
outputs can be compared accurately by numeric value.
"""

from __future__ import annotations

import argparse
import json
import sys
from dataclasses import dataclass
from decimal import Decimal, InvalidOperation
from pathlib import Path
from typing import Iterable, Sequence

POSITIVE_OVERPUNCH: dict[str, str] = {
    "{": "0",
    "A": "1",
    "B": "2",
    "C": "3",
    "D": "4",
    "E": "5",
    "F": "6",
    "G": "7",
    "H": "8",
    "I": "9",
}

NEGATIVE_OVERPUNCH: dict[str, str] = {
    "}": "0",
    "J": "1",
    "K": "2",
    "L": "3",
    "M": "4",
    "N": "5",
    "O": "6",
    "P": "7",
    "Q": "8",
    "R": "9",
}


@dataclass(frozen=True)
class FieldSpec:
    name: str
    start: int
    length: int
    kind: str = "text"  # "text", "numeric", "ignore"
    scale: int = 0
    trim: bool = False


@dataclass(frozen=True)
class FieldDiff:
    line_number: int
    field_name: str
    expected: str
    actual: str
    reason: str


@dataclass(frozen=True)
class CompareReport:
    expected_lines: int
    actual_lines: int
    diffs: tuple[FieldDiff, ...]

    @property
    def matched(self) -> bool:
        return self.expected_lines == self.actual_lines and len(self.diffs) == 0


def parse_zoned_decimal(raw: str, scale: int = 0) -> Decimal:
    """Parse a zoned-decimal or plain numeric string into a Decimal.

    Supports:
    - Plain digits with optional leading/trailing '+' or '-' and optional '.'
    - z/OS EBCDIC trailing overpunch ({, A-I => positive; }, J-R => negative)
    """
    text = raw.strip()
    if not text:
        raise ValueError("Empty numeric field")

    sign = 1
    if text[0] in ("+", "-"):
        sign = -1 if text[0] == "-" else 1
        text = text[1:]
    elif text[-1] in ("+", "-"):
        sign = -1 if text[-1] == "-" else 1
        text = text[:-1]

    if "." in text:
        try:
            return Decimal(text) * sign
        except InvalidOperation as exc:
            raise ValueError(f"Invalid decimal literal: {raw!r}") from exc

    last_char = text[-1]
    if last_char in POSITIVE_OVERPUNCH:
        digits = text[:-1] + POSITIVE_OVERPUNCH[last_char]
    elif last_char in NEGATIVE_OVERPUNCH:
        sign = -sign
        digits = text[:-1] + NEGATIVE_OVERPUNCH[last_char]
    elif last_char.isdigit():
        digits = text
    else:
        raise ValueError(f"Unsupported trailing character in zoned decimal: {raw!r}")

    if not digits.isdigit():
        raise ValueError(f"Non-digit characters in zoned decimal: {raw!r}")

    value = Decimal(digits) * sign
    if scale > 0:
        value = value.scaleb(-scale)
    return value


def normalize_overpunch_token(token: str) -> str:
    """Normalize a single overpunch-terminated digit run to a canonical signed digit string."""
    if len(token) >= 2 and token[:-1].isdigit():
        last = token[-1]
        if last in POSITIVE_OVERPUNCH:
            return token[:-1] + POSITIVE_OVERPUNCH[last]
        if last in NEGATIVE_OVERPUNCH:
            return "-" + token[:-1] + NEGATIVE_OVERPUNCH[last]
    return token


def compare_records(
    expected: str,
    actual: str,
    line_number: int = 1,
    fields: Sequence[FieldSpec] | None = None,
    ignore_trailing_spaces: bool = False,
) -> list[FieldDiff]:
    """Compare two fixed-width records, optionally using a FieldSpec schema."""
    if not fields:
        exp_val = expected.rstrip(" ") if ignore_trailing_spaces else expected
        act_val = actual.rstrip(" ") if ignore_trailing_spaces else actual
        if exp_val == act_val:
            return []
        return [
            FieldDiff(
                line_number=line_number,
                field_name="<line>",
                expected=exp_val,
                actual=act_val,
                reason="line mismatch",
            )
        ]

    diffs: list[FieldDiff] = []
    for spec in fields:
        if spec.kind == "ignore":
            continue
        exp_slice = expected[spec.start : spec.start + spec.length]
        act_slice = actual[spec.start : spec.start + spec.length]

        if spec.kind == "numeric":
            try:
                exp_num = parse_zoned_decimal(exp_slice, scale=spec.scale)
                act_num = parse_zoned_decimal(act_slice, scale=spec.scale)
            except ValueError as exc:
                diffs.append(
                    FieldDiff(
                        line_number=line_number,
                        field_name=spec.name,
                        expected=exp_slice,
                        actual=act_slice,
                        reason=f"numeric parse error: {exc}",
                    )
                )
                continue
            if exp_num != act_num:
                diffs.append(
                    FieldDiff(
                        line_number=line_number,
                        field_name=spec.name,
                        expected=f"{exp_slice} ({exp_num})",
                        actual=f"{act_slice} ({act_num})",
                        reason="numeric value mismatch",
                    )
                )
        else:
            exp_txt = exp_slice.strip() if spec.trim else exp_slice
            act_txt = act_slice.strip() if spec.trim else act_slice
            if exp_txt != act_txt:
                diffs.append(
                    FieldDiff(
                        line_number=line_number,
                        field_name=spec.name,
                        expected=exp_txt,
                        actual=act_txt,
                        reason="text mismatch",
                    )
                )
    return diffs


def compare_files(
    expected_path: Path,
    actual_path: Path,
    fields: Sequence[FieldSpec] | None = None,
    sort_lines: bool = False,
    ignore_trailing_spaces: bool = False,
) -> CompareReport:
    exp_lines = expected_path.read_text(encoding="latin-1").splitlines()
    act_lines = actual_path.read_text(encoding="latin-1").splitlines()
    if sort_lines:
        exp_lines = sorted(exp_lines)
        act_lines = sorted(act_lines)

    diffs: list[FieldDiff] = []
    max_len = max(len(exp_lines), len(act_lines))
    for idx in range(max_len):
        line_no = idx + 1
        if idx >= len(exp_lines):
            diffs.append(
                FieldDiff(line_no, "<eof>", "<missing>", act_lines[idx], "extra line in actual")
            )
            continue
        if idx >= len(act_lines):
            diffs.append(
                FieldDiff(line_no, "<eof>", exp_lines[idx], "<missing>", "missing line in actual")
            )
            continue
        diffs.extend(
            compare_records(
                exp_lines[idx],
                act_lines[idx],
                line_number=line_no,
                fields=fields,
                ignore_trailing_spaces=ignore_trailing_spaces,
            )
        )

    return CompareReport(
        expected_lines=len(exp_lines),
        actual_lines=len(act_lines),
        diffs=tuple(diffs),
    )


def load_schema(schema_path: Path) -> list[FieldSpec]:
    raw = json.loads(schema_path.read_text(encoding="utf-8"))
    return [
        FieldSpec(
            name=entry["name"],
            start=int(entry["start"]),
            length=int(entry["length"]),
            kind=entry.get("kind", "text"),
            scale=int(entry.get("scale", 0)),
            trim=bool(entry.get("trim", False)),
        )
        for entry in raw
    ]


def main(argv: Iterable[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Compare CardDemo COBOL golden outputs against Java outputs."
    )
    parser.add_argument("expected", type=Path, help="Golden expected file path")
    parser.add_argument("actual", type=Path, help="Actual output file path")
    parser.add_argument("--schema", type=Path, default=None, help="JSON FieldSpec schema path")
    parser.add_argument("--sort", action="store_true", help="Sort lines before comparing")
    parser.add_argument(
        "--ignore-trailing-spaces",
        action="store_true",
        help="Ignore trailing spaces on line-level comparisons",
    )
    parser.add_argument("--max-diffs", type=int, default=20, help="Maximum diffs to print")
    args = parser.parse_args(list(argv) if argv is not None else None)

    fields = load_schema(args.schema) if args.schema else None
    report = compare_files(
        args.expected,
        args.actual,
        fields=fields,
        sort_lines=args.sort,
        ignore_trailing_spaces=args.ignore_trailing_spaces,
    )

    if report.matched:
        print(f"MATCH: {report.expected_lines} line(s) verified.")
        return 0

    print(
        f"MISMATCH: expected {report.expected_lines} line(s), actual {report.actual_lines} line(s), "
        f"{len(report.diffs)} diff(s).",
        file=sys.stderr,
    )
    for diff in report.diffs[: args.max_diffs]:
        print(
            f"  line {diff.line_number} [{diff.field_name}] ({diff.reason}): "
            f"expected={diff.expected!r} actual={diff.actual!r}",
            file=sys.stderr,
        )
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
