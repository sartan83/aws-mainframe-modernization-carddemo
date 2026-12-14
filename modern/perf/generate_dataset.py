#!/usr/bin/env python3
"""Deterministic synthetic dataset generator for CardDemo performance baselines.

Generates a reproducible PostgreSQL dataset (CSV + COPY loader SQL + manifest)
and a fixed-width 350-byte ASCII daily-transactions file (`dailytran.txt`,
CVTRA06Y.cpy layout) for k6 online and Spring Batch throughput/latency runs.

Default scale is x1000 relative to the CardDemo seed dataset:
  - 50,000 customers (`custdat`)
  - 50,000 accounts (`acctdat`)
  - 50,000 cards (`carddat`) & 50,000 cross-references (`cardxref`)
  - 50,000 transaction category balances (`tcatbalf`)
  - 300,000 transactions (`transact`)
  - 10,000 IMS pending auth summaries + 20,000 details (configurable)
  - 10 users (`usrsec`), 7 `trantype`, 18 `trancatg`, 51 `discgrp`
  - Fixed-width 350-byte `dailytran.txt` for `posttranJob` / `fullBatchCycle`
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import random
from dataclasses import dataclass
from datetime import date, datetime, timedelta
from pathlib import Path
from typing import Dict, List, Sequence, Tuple

BASELINE_CUSTOMERS = 50
BASELINE_TRANSACTIONS = 300
BASELINE_PENDING_AUTH_SUMMARIES = 10
DEFAULT_SCALE = 1000
DEFAULT_SEED = 20261214
DEFAULT_DAILY_TRAN_COUNT = 3000
DAILY_TRAN_RECORD_LENGTH = 350

POSITIVE_OVERPUNCH = "{ABCDEFGHI"
NEGATIVE_OVERPUNCH = "}JKLMNOPQR"

FIRST_NAMES = (
    "Immanuel", "Enrico", "Larry", "Aniya", "Ward", "Elena", "Marcus", "Sofia",
    "Daniel", "Priya", "Liam", "Hannah", "Mateo", "Chloe", "Noah", "Amara",
    "Lucas", "Nadia", "Ethan", "Maya", "Owen", "Clara", "Isaac", "Zara",
)

MIDDLE_NAMES = (
    "Madeline", "April", "Cody", "Ray", "Grace", "Lee", "Marie", "James",
    "Ann", "Paul", "Rose", "Dean", "Claire", "Alan", "Jade", "Cole",
)

LAST_NAMES = (
    "Kessler", "Rosenbaum", "Homenick", "Von", "Jones", "Patel", "Romano",
    "Nakamura", "Okafor", "Lindqvist", "Bauer", "Silva", "Kowalski", "Moreau",
    "Chen", "Alvarez", "Vargas", "Fischer", "Bennett", "Harper", "Sato", "Mendez",
)

STREETS = (
    "Deshaun Route", "Myrna Flats", "Esta Parks", "Oak Ridge Way",
    "Cedar Creek Rd", "Maple Grove Ave", "Harbor View Blvd", "Summit Ridge Dr",
    "Pinehurst Ln", "Riverbend Pkwy", "Meadowbrook Ct", "Highland Ter",
)

CITIES = (
    "Altenwerthshire", "West Bernita", "New Gladys", "North Enoshaven",
    "Fidelshire", "North Makenziemouth", "Austin", "Columbus",
    "Raleigh", "Denver", "Portland", "Charlotte",
)

STATES = ("NC", "IN", "GA", "TX", "OH", "CO", "OR", "WA", "VA", "PA", "MI", "AZ")

MERCHANTS = (
    ("Abshire-Lowe", "POS TERM"),
    ("Nitzsche Nicolas Lowe", "POS TERM"),
    ("Ernser Roob Gleason", "POS TERM"),
    ("Summit Grocery Mart", "POS TERM"),
    ("Metro Fuel Express", "POS TERM"),
    ("Cloudline Airlines", "ONLINE"),
    ("Harborview Pharmacy", "POS TERM"),
    ("Pinecrest Hardware", "POS TERM"),
    ("Riverbend Bistro", "POS TERM"),
    ("Northstar Electronics", "ONLINE"),
)

ACCOUNT_GROUPS = ("A000000000", "DEFAULT", "ZEROAPR")

USERS: Sequence[Tuple[str, str, str, str, str]] = (
    ("USER0001", "Jane", "Doe", "PASSWORD", "U"),
    ("USER0002", "John", "Smith", "PASSWORD", "U"),
    ("USER0003", "Alice", "Johnson", "PASSWORD", "U"),
    ("USER0004", "Bob", "Williams", "PASSWORD", "U"),
    ("USER0005", "Carol", "Brown", "PASSWORD", "U"),
    ("ADMIN001", "Root", "Admin", "PASSWORD", "A"),
    ("ADMIN002", "Sys", "Admin", "PASSWORD", "A"),
    ("ADMIN003", "Ops", "Admin", "PASSWORD", "A"),
    ("ADMIN004", "Sec", "Admin", "PASSWORD", "A"),
    ("ADMIN005", "Audit", "Admin", "PASSWORD", "A"),
)

TRAN_TYPES: Sequence[Tuple[str, str]] = (
    ("01", "Purchase"),
    ("02", "Payment"),
    ("03", "Credit"),
    ("04", "Authorization"),
    ("05", "Refund"),
    ("06", "Reversal"),
    ("07", "Adjustment"),
)

TRAN_CATEGORIES: Sequence[Tuple[str, int, str]] = (
    ("01", 1, "Regular Sales Draft"),
    ("01", 2, "Regular Cash Advance"),
    ("01", 3, "Convenience Check Debit"),
    ("01", 4, "ATM Cash Advance"),
    ("01", 5, "Interest Amount"),
    ("02", 1, "Cash payment"),
    ("02", 2, "Electronic payment"),
    ("02", 3, "Check payment"),
    ("03", 1, "Credit to Account"),
    ("03", 2, "Credit to Purchase balance"),
    ("03", 3, "Credit to Cash balance"),
    ("04", 1, "Zero dollar authorization"),
    ("04", 2, "Online purchase authorization"),
    ("04", 3, "Travel booking authorization"),
    ("05", 1, "Refund credit"),
    ("06", 1, "Fraud reversal"),
    ("06", 2, "Non-fraud reversal"),
    ("07", 1, "Sales draft credit adjustment"),
)

DISC_GROUP_RATES: Sequence[Tuple[str, int, str, str, str]] = (
    # (tran_type_cd, tran_cat_cd, A000000000_rate, DEFAULT_rate, ZEROAPR_rate)
    ("01", 1, "15.00", "15.00", "0.00"),
    ("01", 2, "25.00", "25.00", "0.00"),
    ("01", 3, "25.00", "25.00", "0.00"),
    ("01", 4, "25.00", "25.00", "0.00"),
    ("02", 1, "0.00", "0.00", "0.00"),
    ("02", 2, "0.00", "0.00", "0.00"),
    ("02", 3, "0.00", "0.00", "0.00"),
    ("03", 1, "0.00", "0.00", "0.00"),
    ("03", 2, "0.00", "0.00", "0.00"),
    ("03", 3, "0.00", "0.00", "0.00"),
    ("04", 1, "15.00", "15.00", "0.00"),
    ("04", 2, "15.00", "15.00", "0.00"),
    ("04", 3, "15.00", "15.00", "0.00"),
    ("05", 1, "15.00", "15.00", "0.00"),
    ("06", 1, "15.00", "15.00", "0.00"),
    ("06", 2, "15.00", "15.00", "0.00"),
    ("07", 1, "15.00", "0.00", "0.00"),
)

POSTABLE_TRAN_PAIRS: Sequence[Tuple[str, int]] = (
    ("01", 1),
    ("01", 2),
    ("01", 4),
    ("02", 2),
    ("03", 1),
    ("05", 1),
)


@dataclass(frozen=True)
class GeneratorConfig:
    scale: int = DEFAULT_SCALE
    seed: int = DEFAULT_SEED
    output_dir: Path = Path("modern/perf/data")
    daily_tran_count: int = DEFAULT_DAILY_TRAN_COUNT
    include_pending_auth: bool = True


def card_number_for_index(idx: int) -> str:
    """Deterministically map 1-based account index to a unique 16-digit card number."""
    return f"4000{idx:012d}"


def acct_id_str(idx: int) -> str:
    return f"{idx:011d}"


def tran_id_str(idx: int) -> str:
    return f"{idx:016d}"


def encode_zoned_decimal(cents: int, total_digits: int = 11) -> str:
    """Encode integer cents as COBOL PIC S9(n)V99 ASCII zoned-decimal with overpunch."""
    negative = cents < 0
    abs_val = abs(cents)
    digits = f"{abs_val:0{total_digits}d}"
    if len(digits) > total_digits:
        raise ValueError(f"Value {cents} exceeds {total_digits} digits")
    last_digit = int(digits[-1])
    table = NEGATIVE_OVERPUNCH if negative else POSITIVE_OVERPUNCH
    return digits[:-1] + table[last_digit]


def format_daily_tran_record(
    tran_id: str,
    tran_type_cd: str,
    tran_cat_cd: int,
    tran_source: str,
    tran_desc: str,
    tran_amt_cents: int,
    merchant_id: int,
    merchant_name: str,
    merchant_city: str,
    merchant_zip: str,
    card_num: str,
    orig_ts: str,
    proc_ts: str,
) -> str:
    """Format a single 350-byte CVTRA06Y.cpy ASCII fixed-width record."""
    rec = (
        f"{tran_id:<16.16}"
        f"{tran_type_cd:<2.2}"
        f"{tran_cat_cd:04d}"
        f"{tran_source:<10.10}"
        f"{tran_desc:<100.100}"
        f"{encode_zoned_decimal(tran_amt_cents, 11)}"
        f"{merchant_id:09d}"
        f"{merchant_name:<50.50}"
        f"{merchant_city:<50.50}"
        f"{merchant_zip:<10.10}"
        f"{card_num:<16.16}"
        f"{orig_ts:<26.26}"
        f"{proc_ts:<26.26}"
        + (" " * 20)
    )
    if len(rec) != DAILY_TRAN_RECORD_LENGTH:
        raise AssertionError(f"Expected 350-byte record, got {len(rec)}")
    return rec


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _write_csv(path: Path, headers: Sequence[str], rows) -> int:
    count = 0
    with path.open("w", encoding="utf-8", newline="\n") as fh:
        writer = csv.writer(fh, lineterminator="\n")
        writer.writerow(headers)
        for row in rows:
            writer.writerow(row)
            count += 1
    return count


def generate_dataset(config: GeneratorConfig) -> Dict[str, object]:
    if config.scale < 1:
        raise ValueError("scale must be >= 1")
    if config.daily_tran_count < 0:
        raise ValueError("daily_tran_count must be >= 0")

    out_dir = config.output_dir
    out_dir.mkdir(parents=True, exist_ok=True)
    rng = random.Random(config.seed)

    num_accounts = BASELINE_CUSTOMERS * config.scale
    num_transactions = BASELINE_TRANSACTIONS * config.scale
    num_pending_summaries = (
        BASELINE_PENDING_AUTH_SUMMARIES * config.scale if config.include_pending_auth else 0
    )

    counts: Dict[str, int] = {}

    # 1. usrsec
    counts["usrsec"] = _write_csv(
        out_dir / "usrsec.csv",
        ("user_id", "first_name", "last_name", "password", "user_type"),
        USERS,
    )

    # 2. trantype
    counts["trantype"] = _write_csv(
        out_dir / "trantype.csv",
        ("tran_type", "tran_type_desc"),
        TRAN_TYPES,
    )

    # 3. trancatg
    counts["trancatg"] = _write_csv(
        out_dir / "trancatg.csv",
        ("tran_type", "tran_cat_cd", "tran_cat_type_desc"),
        TRAN_CATEGORIES,
    )

    # 4. discgrp
    discgrp_rows = []
    for group_idx, group_id in enumerate(ACCOUNT_GROUPS):
        for tran_type_cd, tran_cat_cd, r0, r1, r2 in DISC_GROUP_RATES:
            rate = (r0, r1, r2)[group_idx]
            discgrp_rows.append((group_id, tran_type_cd, tran_cat_cd, rate))
    counts["discgrp"] = _write_csv(
        out_dir / "discgrp.csv",
        ("acct_group_id", "tran_type_cd", "tran_cat_cd", "int_rate"),
        discgrp_rows,
    )

    # 5-9. custdat, acctdat, carddat, cardxref, tcatbalf streamed in lockstep
    base_dob = date(1955, 1, 1)
    base_open = date(2015, 1, 1)

    with (
        (out_dir / "custdat.csv").open("w", encoding="utf-8", newline="\n") as f_cust,
        (out_dir / "acctdat.csv").open("w", encoding="utf-8", newline="\n") as f_acct,
        (out_dir / "carddat.csv").open("w", encoding="utf-8", newline="\n") as f_card,
        (out_dir / "cardxref.csv").open("w", encoding="utf-8", newline="\n") as f_xref,
        (out_dir / "tcatbalf.csv").open("w", encoding="utf-8", newline="\n") as f_tcat,
    ):
        w_cust = csv.writer(f_cust, lineterminator="\n")
        w_acct = csv.writer(f_acct, lineterminator="\n")
        w_card = csv.writer(f_card, lineterminator="\n")
        w_xref = csv.writer(f_xref, lineterminator="\n")
        w_tcat = csv.writer(f_tcat, lineterminator="\n")

        w_cust.writerow((
            "cust_id", "first_name", "middle_name", "last_name",
            "addr_line_1", "addr_line_2", "addr_line_3",
            "addr_state_cd", "addr_country_cd", "addr_zip",
            "phone_num_1", "phone_num_2", "ssn", "govt_issued_id",
            "dob_yyyy_mm_dd", "eft_account_id", "pri_card_holder_ind",
            "fico_credit_score",
        ))
        w_acct.writerow((
            "acct_id", "active_status", "curr_bal", "credit_limit",
            "cash_credit_limit", "open_date", "expiration_date",
            "reissue_date", "curr_cyc_credit", "curr_cyc_debit",
            "addr_zip", "group_id",
        ))
        w_card.writerow((
            "card_num", "acct_id", "cvv_cd", "embossed_name",
            "expiration_date", "active_status",
        ))
        w_xref.writerow(("card_num", "cust_id", "acct_id"))
        w_tcat.writerow(("acct_id", "tran_type_cd", "tran_cat_cd", "tran_cat_bal"))

        for i in range(1, num_accounts + 1):
            first = FIRST_NAMES[rng.randrange(len(FIRST_NAMES))]
            middle = MIDDLE_NAMES[rng.randrange(len(MIDDLE_NAMES))]
            last = LAST_NAMES[rng.randrange(len(LAST_NAMES))]
            street_num = 100 + (i % 9800)
            street = STREETS[rng.randrange(len(STREETS))]
            city = CITIES[rng.randrange(len(CITIES))]
            state = STATES[rng.randrange(len(STATES))]
            zip_code = f"{10000 + (i * 7919) % 89999:05d}"
            area1 = 200 + (i % 700)
            exch1 = 200 + ((i * 3) % 700)
            line1 = 1000 + ((i * 7) % 9000)
            area2 = 200 + ((i * 5) % 700)
            exch2 = 200 + ((i * 11) % 700)
            line2 = 1000 + ((i * 13) % 9000)
            ssn = f"{100000000 + ((i * 104729) % 899999999):09d}"
            govt_id = f"{i:020d}"
            dob = (base_dob + timedelta(days=rng.randrange(15000))).isoformat()
            eft_id = f"{i:010d}"
            fico = 580 + rng.randrange(271)

            w_cust.writerow((
                i, first, middle, last,
                f"{street_num} {street}", f"Apt. {100 + (i % 899)}", city,
                state, "USA", zip_code,
                f"({area1}){exch1}-{line1}", f"({area2}){exch2}-{line2}",
                ssn, govt_id, dob, eft_id, "Y", fico,
            ))

            # Positive balance so CB00 bill payment can reliably pay accounts
            curr_bal_cents = 15000 + rng.randrange(250000)
            credit_limit_cents = 500000 + rng.randrange(4500000)
            cash_limit_cents = credit_limit_cents // 2
            open_dt = base_open + timedelta(days=rng.randrange(2500))
            exp_dt = date(2028, (i % 12) + 1, 28)
            reissue_dt = date(2026, (i % 12) + 1, 15)
            group_id = ACCOUNT_GROUPS[i % len(ACCOUNT_GROUPS)]

            w_acct.writerow((
                i, "Y",
                f"{curr_bal_cents / 100:.2f}",
                f"{credit_limit_cents / 100:.2f}",
                f"{cash_limit_cents / 100:.2f}",
                open_dt.isoformat(), exp_dt.isoformat(), reissue_dt.isoformat(),
                "0.00", f"{curr_bal_cents / 100:.2f}",
                zip_code, group_id,
            ))

            card_num = card_number_for_index(i)
            cvv = 100 + (i % 899)
            embossed = f"{first} {last}"[:50]

            w_card.writerow((card_num, i, cvv, embossed, exp_dt.isoformat(), "Y"))
            w_xref.writerow((card_num, i, i))
            w_tcat.writerow((i, "01", 1, f"{curr_bal_cents / 100:.2f}"))

    counts["custdat"] = num_accounts
    counts["acctdat"] = num_accounts
    counts["carddat"] = num_accounts
    counts["cardxref"] = num_accounts
    counts["tcatbalf"] = num_accounts

    # 10. transact (300 * scale)
    base_ts = datetime(2026, 6, 1, 8, 0, 0)
    with (out_dir / "transact.csv").open("w", encoding="utf-8", newline="\n") as f_tran:
        w_tran = csv.writer(f_tran, lineterminator="\n")
        w_tran.writerow((
            "tran_id", "tran_type_cd", "tran_cat_cd", "tran_source",
            "tran_desc", "tran_amt", "tran_merchant_id",
            "tran_merchant_name", "tran_merchant_city", "tran_merchant_zip",
            "tran_card_num", "tran_orig_ts", "tran_proc_ts",
        ))
        for t in range(1, num_transactions + 1):
            acct_idx = ((t - 1) % num_accounts) + 1
            card_num = card_number_for_index(acct_idx)
            tran_type_cd, tran_cat_cd = POSTABLE_TRAN_PAIRS[t % len(POSTABLE_TRAN_PAIRS)]
            merch_name, source = MERCHANTS[rng.randrange(len(MERCHANTS))]
            city = CITIES[rng.randrange(len(CITIES))]
            zip_code = f"{10000 + (t * 3571) % 89999:05d}"
            amt_cents = 500 + rng.randrange(49500)
            if tran_type_cd in ("02", "03", "05"):
                amt_cents = -amt_cents
            ts = (base_ts + timedelta(seconds=t * 3)).strftime("%Y-%m-%d %H:%M:%S.000000")
            desc = f"CardDemo perf tx at {merch_name}"[:100]
            w_tran.writerow((
                tran_id_str(t),
                tran_type_cd,
                tran_cat_cd,
                source,
                desc,
                f"{amt_cents / 100:.2f}",
                800000000 + (t % 999999),
                merch_name,
                city,
                zip_code,
                card_num,
                ts,
                ts,
            ))
    counts["transact"] = num_transactions

    # 11 & 12. IMS pending_auth_summary & pending_auth_detail
    num_pending_details = 0
    with (
        (out_dir / "pending_auth_summary.csv").open("w", encoding="utf-8", newline="\n") as f_sum,
        (out_dir / "pending_auth_detail.csv").open("w", encoding="utf-8", newline="\n") as f_dtl,
    ):
        w_sum = csv.writer(f_sum, lineterminator="\n")
        w_dtl = csv.writer(f_dtl, lineterminator="\n")
        w_sum.writerow((
            "acct_id", "cust_id", "auth_status", "acct_status",
            "credit_limit", "cash_limit", "credit_balance", "cash_balance",
            "approved_auth_cnt", "declined_auth_cnt",
            "approved_auth_amt", "declined_auth_amt",
        ))
        w_dtl.writerow((
            "acct_id", "auth_date_9c", "auth_time_9c", "auth_orig_date",
            "auth_orig_time", "card_num", "auth_type", "card_expiry_date",
            "message_type", "message_source", "auth_id_code", "auth_resp_code",
            "auth_resp_reason", "processing_code", "transaction_amt",
            "approved_amt", "merchant_category_code", "acquirer_country_code",
            "pos_entry_mode", "merchant_id", "merchant_name", "merchant_city",
            "merchant_state", "merchant_zip", "transaction_id", "match_status",
            "auth_fraud", "fraud_rpt_date",
        ))
        for a in range(1, num_pending_summaries + 1):
            card_num = card_number_for_index(a)
            w_sum.writerow((
                a, a, "A", "ACTIVE",
                "10000.00", "5000.00", "250.00", "0.00",
                2, 0, "120.00", "0.00",
            ))
            for d_idx in range(2):
                date_9c = 999999 - 260615
                time_9c = 999999 - (100000 + d_idx * 100 + (a % 50))
                w_dtl.writerow((
                    a, date_9c, time_9c, "260615", f"{100000 + d_idx * 100:06d}",
                    card_num, "AUTH", "2812", "0100", "VISA", f"A{a % 99999:05d}",
                    "00", "0000", "000000", "60.00", "60.00", "5411", "840",
                    5, f"M{a:014d}", "Summit Grocery Mart", "Austin", "TX",
                    "78701", f"T{a:012d}{d_idx:02d}", "P", " ", "",
                ))
                num_pending_details += 1

    counts["pending_auth_summary"] = num_pending_summaries
    counts["pending_auth_detail"] = num_pending_details

    # 13. Fixed-width 350-byte ASCII dailytran.txt for batch posting benchmarks
    daily_tran_path = out_dir / "dailytran.txt"
    daily_start_id = num_transactions + 1_000_000
    batch_ts = datetime(2026, 6, 15, 19, 0, 0)
    with daily_tran_path.open("w", encoding="utf-8", newline="\n") as f_daily:
        for d in range(1, config.daily_tran_count + 1):
            acct_idx = ((d - 1) % num_accounts) + 1
            card_num = card_number_for_index(acct_idx)
            merch_name, source = MERCHANTS[d % len(MERCHANTS)]
            city = CITIES[d % len(CITIES)]
            zip_code = f"{10000 + (d * 1009) % 89999:05d}"
            amt_cents = 1000 + (d * 37) % 25000
            ts = (batch_ts + timedelta(seconds=d)).strftime("%Y-%m-%d %H:%M:%S.000000")
            line = format_daily_tran_record(
                tran_id=tran_id_str(daily_start_id + d),
                tran_type_cd="01",
                tran_cat_cd=1,
                tran_source=source,
                tran_desc=f"Daily batch perf purchase at {merch_name}",
                tran_amt_cents=amt_cents,
                merchant_id=810000000 + d,
                merchant_name=merch_name,
                merchant_city=city,
                merchant_zip=zip_code,
                card_num=card_num,
                orig_ts=ts,
                proc_ts=ts,
            )
            f_daily.write(line + "\n")
    counts["dailytran_records"] = config.daily_tran_count

    # 14. PostgreSQL \copy loader script (FK-safe order)
    load_sql_path = out_dir / "load.sql"
    load_sql_lines = [
        "-- Generated by modern/perf/generate_dataset.py",
        "\\set ON_ERROR_STOP on",
        "BEGIN;",
        "TRUNCATE TABLE auth_fraud_report, pending_auth_detail, pending_auth_summary,"
        " transact, tcatbalf, discgrp, trancatg, trantype,"
        " cardxref, carddat, acctdat, custdat, usrsec CASCADE;",
        "\\copy usrsec FROM 'usrsec.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy trantype FROM 'trantype.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy trancatg FROM 'trancatg.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy discgrp FROM 'discgrp.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy custdat FROM 'custdat.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy acctdat FROM 'acctdat.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy carddat FROM 'carddat.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy cardxref FROM 'cardxref.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy tcatbalf FROM 'tcatbalf.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy transact FROM 'transact.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy pending_auth_summary FROM 'pending_auth_summary.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "\\copy pending_auth_detail FROM 'pending_auth_detail.csv' WITH (FORMAT csv, HEADER true, NULL '\\N')",
        "COMMIT;",
        "ANALYZE;",
    ]
    load_sql_path.write_text("\n".join(load_sql_lines) + "\n", encoding="utf-8")

    # 15. Deterministic manifest with SHA-256 checksums
    artifact_files = sorted(
        p.name for p in out_dir.iterdir()
        if p.is_file() and p.name != "manifest.json"
    )
    checksums = {name: sha256_file(out_dir / name) for name in artifact_files}

    manifest: Dict[str, object] = {
        "scale": config.scale,
        "seed": config.seed,
        "daily_tran_count": config.daily_tran_count,
        "include_pending_auth": config.include_pending_auth,
        "counts": counts,
        "key_ranges": {
            "min_acct_id": acct_id_str(1),
            "max_acct_id": acct_id_str(num_accounts),
            "min_card_num": card_number_for_index(1),
            "max_card_num": card_number_for_index(num_accounts),
            "min_tran_id": tran_id_str(1),
            "max_tran_id": tran_id_str(num_transactions),
        },
        "checksums_sha256": checksums,
    }
    (out_dir / "manifest.json").write_text(
        json.dumps(manifest, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    return manifest


def parse_args(argv: Sequence[str] | None = None) -> GeneratorConfig:
    parser = argparse.ArgumentParser(
        description="Generate deterministic CardDemo performance dataset (default x1000)."
    )
    parser.add_argument(
        "--scale",
        type=int,
        default=DEFAULT_SCALE,
        help=f"Scale multiplier relative to 50-account / 300-tx seed (default: {DEFAULT_SCALE}).",
    )
    parser.add_argument(
        "--seed",
        type=int,
        default=DEFAULT_SEED,
        help=f"PRNG seed for byte-identical deterministic output (default: {DEFAULT_SEED}).",
    )
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=Path("modern/perf/data"),
        help="Output directory for CSVs, dailytran.txt, load.sql, and manifest.json.",
    )
    parser.add_argument(
        "--daily-tran-count",
        type=int,
        default=DEFAULT_DAILY_TRAN_COUNT,
        help=f"Number of 350-byte ASCII records in dailytran.txt (default: {DEFAULT_DAILY_TRAN_COUNT}).",
    )
    parser.add_argument(
        "--no-pending-auth",
        action="store_true",
        help="Skip generating IMS pending_auth_summary / pending_auth_detail rows.",
    )
    args = parser.parse_args(argv)
    return GeneratorConfig(
        scale=args.scale,
        seed=args.seed,
        output_dir=args.output_dir,
        daily_tran_count=args.daily_tran_count,
        include_pending_auth=not args.no_pending_auth,
    )


def main(argv: Sequence[str] | None = None) -> int:
    config = parse_args(argv)
    manifest = generate_dataset(config)
    print(json.dumps({
        "scale": manifest["scale"],
        "seed": manifest["seed"],
        "output_dir": str(config.output_dir),
        "counts": manifest["counts"],
    }, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
