#!/usr/bin/env python3
"""ANT-11A: offline classification of reported, owner-authorized observations.
No device access, credentials, networking, or claims of independent verification.
"""
import argparse
import json
from pathlib import Path
import unittest

GATES = (
    ("INVALID_PRECONDITIONS", ("owner_authorized", "existing_pair_preserved")),
    ("BLOCKED_BASELINE", ("native_baseline_observed",)),
    ("BLOCKED_ISOLATION", ("android_stock", "bootloader_locked", "no_root_host", "no_otg", "no_other_companion", "watch_bluetooth_off")),
    ("BLOCKED_NETWORK", ("phone_on_wifi", "watch_on_wifi")),
    ("BLOCKED_ENDPOINT", ("authorized_ip_endpoint_observed",)),
    ("BLOCKED_SESSION", ("fresh_authenticated_ip_session", "transport_attributed_to_ip")),
    ("BLOCKED_NATIVE_SERVICE", ("fresh_correlated_native_readback",)),
    ("BLOCKED_RECOVERY", ("network_loss_clears_readiness", "reconnect_after_network_loss", "reconnect_after_restart")),
)
FIELDS = {field for _, fields in GATES for field in fields}


def assess(record):
    if not isinstance(record, dict) or set(record) - FIELDS:
        raise ValueError("Expected an object containing only known observation fields")
    if any(v is not None and type(v) is not bool for v in record.values()):
        raise ValueError("Each observation must be true, false, or null")
    for status, fields in GATES:
        missing = [f for f in fields if record.get(f) is None]
        negative = [f for f in fields if record.get(f) is False]
        if missing or negative:
            return {"verdict": status, "unknown": missing, "negative": negative,
                    "independently_verified": False}
    return {"verdict": "REPORTED_AUTONOMY_CANDIDATE", "unknown": [], "negative": [],
            "independently_verified": False}


class EvidenceTests(unittest.TestCase):
    def setUp(self):
        self.complete = dict.fromkeys(FIELDS, True)

    def test_empty(self):
        self.assertEqual(assess({})["verdict"], "INVALID_PRECONDITIONS")

    def test_wifi_not_endpoint(self):
        self.complete["authorized_ip_endpoint_observed"] = None
        self.assertEqual(assess(self.complete)["verdict"], "BLOCKED_ENDPOINT")

    def test_each_gate_required(self):
        for status, fields in GATES:
            for field in fields:
                for value in (None, False):
                    with self.subTest(field=field, value=value):
                        result = assess(dict(self.complete, **{field: value}))
                        self.assertEqual(result["verdict"], status)
                        self.assertIn(field, result["unknown" if value is None else "negative"])

    def test_complete_is_report_only(self):
        result = assess(self.complete)
        self.assertEqual(result["verdict"], "REPORTED_AUTONOMY_CANDIDATE")
        self.assertFalse(result["independently_verified"])

    def test_invalid_inputs(self):
        for record in ([], {"unknown_field": True}, {"android_stock": "true"}, {"android_stock": 1}):
            with self.assertRaises(ValueError):
                assess(record)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--template", action="store_true")
    mode.add_argument("--self-test", action="store_true")
    mode.add_argument("--input", type=Path)
    args = parser.parse_args()
    if args.self_test:
        result = unittest.TextTestRunner(verbosity=2).run(unittest.defaultTestLoader.loadTestsFromTestCase(EvidenceTests))
        return 0 if result.wasSuccessful() else 1
    if args.template:
        print(json.dumps(dict.fromkeys(sorted(FIELDS)), indent=2))
        return 0
    try:
        print(json.dumps(assess(json.loads(args.input.read_text(encoding="utf-8"))), indent=2))
    except (OSError, ValueError) as exc:
        parser.error(str(exc))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
