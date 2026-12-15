#!/usr/bin/env python3
"""AWC-IP-POC-01: actual native About refresh, existing authorized pair only.
No APK install, pairing change, keys, protocol injection, or raw-log export.
"""
import argparse
import datetime as dt
import hashlib
import ipaddress
import json
from pathlib import Path
import re
import shlex
import subprocess as sp
import tempfile
import time
import unittest
import uuid

JOURNAL = '/data/user/0/dev.applewatchandroid.bridge/files/bluetooth-runs.log'
REQUEST = 'NSS DIAGNOSTIC REQUEST: type=5;'
RESPONSE = 'NSS DIAGNOSTIC RX: type=6 correlated=true; About response:'
DOWN = 'OPERATIONAL transport disconnected;'
PATTERN = 'NSS DIAGNOSTIC REQUEST: type=5;|NSS DIAGNOSTIC RX: type=6 |OPERATIONAL transport disconnected;'


def adb(serial, *args, timeout=15):
    p = sp.run(['adb', '-s', serial, *args], stdout=sp.PIPE, stderr=sp.PIPE, timeout=timeout)
    if p.returncode:
        raise RuntimeError(f'ADB command failed (status {p.returncode}); check connection/root/journal')
    return p.stdout


def root_cmd(command):
    return 'su -c ' + shlex.quote(command)


def root(serial, command, timeout=15):
    return adb(serial, 'shell', root_cmd(command), timeout=timeout).decode(errors='replace')


def snapshot(serial):
    command = (f'test -r {JOURNAL} || exit 2; '
               f'grep -E {shlex.quote(PATTERN)} {JOURNAL}; rc=$?; [ "$rc" -le 1 ]')
    return root(serial, command).splitlines()


def assess(before, after):
    # The journal rotates in place. A missing/reordered prefix means the
    # phase boundary cannot be established from these filtered snapshots.
    if after[:len(before)] != before:
        return {'journal_continuity': False, 'native_readback_observed': False}
    requests = replies = down = 0
    battery = None
    for line in after[len(before):]:
        if REQUEST in line:
            requests += 1
        elif RESPONSE in line and requests:
            m = re.search(r'\bbatteryCapacityRaw=(\d+)\b', line)
            if m and 0 <= int(m[1]) <= 100:
                replies += 1
                battery = int(m[1])
        elif DOWN in line:
            down += 1
    return {'journal_continuity': True,
            'new_about_requests': requests, 'new_correlated_battery_responses': replies,
            'battery_percent': battery, 'disconnect_markers': down,
            'native_readback_observed': replies > 0}


def poll(serial, before, seconds):
    deadline = time.monotonic() + seconds
    while True:
        result = assess(before, snapshot(serial))
        if not result['journal_continuity'] or result['native_readback_observed'] or time.monotonic() >= deadline:
            return result
        time.sleep(1)


def phase(serial, label, instruction, seconds):
    print(f'\n{label}: {instruction}', flush=True)
    input('Premi Invio quando pronto, PRIMA di toccare Aggiorna nel Companion. ')
    before = snapshot(serial)
    input('Tocca Aggiorna nella pagina About/Informazioni; poi premi Invio. Se non disponibile, premi solo Invio. ')
    result = poll(serial, before, seconds)
    print(json.dumps(result, ensure_ascii=False), flush=True)
    return result


def capture_start(serial, ip, mac, seconds):
    terms = []
    if ip:
        terms.append('host ' + ip)
    if mac:
        terms.append('ether host ' + mac)
    name = '/data/local/tmp/awc-poc-' + uuid.uuid4().hex
    command = (f'umask 077; timeout -s INT {seconds} tcpdump -i wlan0 -nn -s 160 -U '
               f'-w {name}.pcap {shlex.quote(" or ".join(terms))} > {name}.log 2>&1')
    proc = sp.Popen(['adb', '-s', serial, 'shell', root_cmd(command)],
                    stdout=sp.DEVNULL, stderr=sp.DEVNULL)
    try:
        for _ in range(10):
            time.sleep(.5)
            log = root(serial, f'cat {name}.log 2>/dev/null || true')
            if 'listening on wlan0' in log and 'Kernel filter failed' not in log:
                return proc, name, time.monotonic()
            if proc.poll() is not None:
                break
        raise RuntimeError('tcpdump not ready; capture not started')
    except BaseException:
        proc.wait(timeout=seconds + 15)
        root(serial, f'rm -f {name}.pcap {name}.log')
        raise


def capture_finish(serial, capture, ip, mac, local_ip, local_mac, phase_covered, seconds):
    proc, name, _ = capture
    try:
        proc.wait(timeout=seconds + 15)
        log = root(serial, f'cat {name}.log')
        data = adb(serial, 'exec-out', root_cmd(f'cat {name}.pcap'), timeout=30)
        remote_hash = root(serial, f'sha256sum {name}.pcap').split()[0]
        if hashlib.sha256(data).hexdigest() != remote_hash:
            raise RuntimeError('PCAP transfer checksum mismatch')
        pair = []
        if ip and local_ip:
            pair.append(f'(ip.src == {ip} && ip.dst == {local_ip}) || (ip.src == {local_ip} && ip.dst == {ip})')
        if mac and local_mac:
            pair.append(f'(eth.src == {mac} && eth.dst == {local_mac}) || (eth.src == {local_mac} && eth.dst == {mac})')
        if not pair:
            raise RuntimeError('No verified local/peer address pair for attribution')
        pair_filter = '(' + ' || '.join(pair) + ')'
        filters = {'pair_frames': pair_filter, 'ike_decoded': 'isakmp', 'esp_decoded': 'esp',
                   'udp5000_candidates': 'udp.port == 5000', 'udp4500_candidates': 'udp.port == 4500',
                   'udp500_candidates': 'udp.port == 500', 'tcp4500_candidates': 'tcp.port == 4500'}
        with tempfile.TemporaryDirectory(prefix='awc-poc-') as tmp:
            path = Path(tmp) / 'capture.pcap'
            path.write_bytes(data)
            counts = {}
            for key, flt in filters.items():
                expr = flt if key == 'pair_frames' else pair_filter + ' && (' + flt + ')'
                result = sp.run(['tshark', '-r', str(path), '-Y', expr, '-T', 'fields', '-e', 'frame.number'],
                                capture_output=True, timeout=30, check=True)
                counts[key] = len(result.stdout.splitlines())
        dropped = re.search(r'(\d+) packets dropped by kernel', log)
        return {'capture_integrity': True, 'capture_covers_wifi_action': phase_covered,
                'kernel_drop_count': int(dropped[1]) if dropped else None, **counts}
    finally:
        root(serial, f'rm -f {name}.pcap {name}.log')


def verdict(baseline, wifi, recovery, isolation, capture):
    if any(p.get('journal_continuity') is False for p in (baseline, wifi, recovery)):
        return 'INCONCLUSIVE_JOURNAL_CONTINUITY'
    if not baseline.get('native_readback_observed'):
        return 'BLOCKED_NATIVE_BASELINE'
    if not recovery.get('native_readback_observed'):
        return 'INCONCLUSIVE_NATIVE_RECOVERY'
    if not isolation:
        return 'INCONCLUSIVE_WIFI_ISOLATION'
    if not wifi.get('refresh_performed'):
        return 'INCONCLUSIVE_WIFI_REFRESH_NOT_PERFORMED'
    if not wifi.get('native_readback_observed'):
        return 'NATIVE_READBACK_NOT_OBSERVED_WITH_BT_OFF'
    if (not capture or capture.get('capture_integrity') is not True
            or not capture.get('capture_covers_wifi_action')
            or capture.get('kernel_drop_count') != 0
            or not capture.get('pair_frames')):
        return 'NATIVE_READBACK_OBSERVED_TRANSPORT_UNATTRIBUTED'
    if not (capture.get('ike_decoded') or capture.get('esp_decoded')):
        return 'NATIVE_READBACK_OBSERVED_TRANSPORT_UNATTRIBUTED'
    return 'CANDIDATE_IP_NATIVE_READBACK_REQUIRES_SESSION_CORRELATION'


class EvidenceTests(unittest.TestCase):
    def test_old_response_is_not_fresh(self):
        old = [REQUEST, RESPONSE + ' fields={}; batteryCapacityRaw=87 charging=false']
        self.assertFalse(assess(old, old)['native_readback_observed'])
    def test_fresh_correlated(self):
        self.assertEqual(assess([], [REQUEST, RESPONSE + ' fields={}; batteryCapacityRaw=87 charging=false'])['battery_percent'], 87)
    def test_unmatched_or_invalid(self):
        for lines in ([RESPONSE + ' batteryCapacityRaw=87'], [REQUEST, RESPONSE + ' batteryCapacityRaw=101'],
                      [REQUEST, 'NSS DIAGNOSTIC RX: type=6 correlated=false']):
            self.assertFalse(assess([], lines)['native_readback_observed'])
    def test_journal_discontinuity(self):
        old = [REQUEST, RESPONSE + ' batteryCapacityRaw=87']
        for current in (old[1:], list(reversed(old)), [REQUEST], []):
            result = assess(old, current)
            self.assertFalse(result['journal_continuity'])
            self.assertFalse(result['native_readback_observed'])

    def test_duplicate_append_is_fresh(self):
        old = [REQUEST, RESPONSE + ' batteryCapacityRaw=87']
        self.assertTrue(assess(old, old + old)['native_readback_observed'])

    def test_continuity_verdict(self):
        good = {'native_readback_observed': True, 'refresh_performed': True}
        for phase in range(3):
            phases = [good.copy() for _ in range(3)]
            phases[phase]['journal_continuity'] = False
            self.assertEqual(verdict(*phases, True, None), 'INCONCLUSIVE_JOURNAL_CONTINUITY')

    def test_verdicts(self):
        good = {'native_readback_observed': True, 'refresh_performed': True}
        bad = {'native_readback_observed': False, 'refresh_performed': True}
        cap = {'capture_integrity': True, 'capture_covers_wifi_action': True,
               'kernel_drop_count': 0, 'pair_frames': 1, 'esp_decoded': 1}
        cases = [
            (bad, good, good, True, cap, 'BLOCKED_NATIVE_BASELINE'),
            (good, good, bad, True, cap, 'INCONCLUSIVE_NATIVE_RECOVERY'),
            (good, good, good, False, cap, 'INCONCLUSIVE_WIFI_ISOLATION'),
            (good, {}, good, True, cap, 'INCONCLUSIVE_WIFI_REFRESH_NOT_PERFORMED'),
            (good, bad, good, True, cap, 'NATIVE_READBACK_NOT_OBSERVED_WITH_BT_OFF'),
            (good, good, good, True, {}, 'NATIVE_READBACK_OBSERVED_TRANSPORT_UNATTRIBUTED'),
            (good, good, good, True, cap, 'CANDIDATE_IP_NATIVE_READBACK_REQUIRES_SESSION_CORRELATION'),
        ]
        for baseline, wifi, recovery, isolation, capture, expected in cases:
            with self.subTest(expected=expected):
                self.assertEqual(verdict(baseline, wifi, recovery, isolation, capture), expected)
        for key, value in [('capture_integrity', False), ('capture_covers_wifi_action', False),
                           ('kernel_drop_count', 1), ('pair_frames', 0), ('esp_decoded', 0)]:
            with self.subTest(key=key):
                self.assertEqual(verdict(good, good, good, True, {**cap, key: value}),
                                 'NATIVE_READBACK_OBSERVED_TRANSPORT_UNATTRIBUTED')


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--oneplus'); p.add_argument('--watch-ip'); p.add_argument('--watch-mac')
    p.add_argument('--seconds', type=int, default=20, choices=range(5, 61), metavar='5..60')
    p.add_argument('--out', type=Path, default=Path('awc-poc01-report.json'))
    p.add_argument('--self-test', action='store_true')
    a = p.parse_args()
    if a.self_test:
        return 0 if unittest.TextTestRunner(verbosity=2).run(unittest.defaultTestLoader.loadTestsFromTestCase(EvidenceTests)).wasSuccessful() else 1
    if not a.oneplus:
        p.error('--oneplus required')
    if a.watch_ip:
        a.watch_ip = str(ipaddress.IPv4Address(a.watch_ip))
    if a.watch_mac and not re.fullmatch(r'[0-9a-fA-F]{2}(:[0-9a-fA-F]{2}){5}', a.watch_mac):
        p.error('invalid --watch-mac')
    report = {'schema': 3, 'experiment': 'AWC-IP-POC-01', 'existing_bridge_only': True,
              'started_utc': dt.datetime.now(dt.timezone.utc).isoformat(), 'independently_verified': False}
    capture = None
    try:
        if root(a.oneplus, 'id -u').strip() != '0':
            raise RuntimeError('root on paired reference phone required for this diagnostic only')
        snapshot(a.oneplus)
        report['baseline'] = phase(a.oneplus, 'F0 BASELINE', 'Bluetooth Watch ON, pair originale attivo.', a.seconds)
        if not report['baseline']['native_readback_observed']:
            report['verdict'] = ('INCONCLUSIVE_JOURNAL_CONTINUITY'
                                 if not report['baseline']['journal_continuity']
                                 else 'BLOCKED_NATIVE_BASELINE')
            return 2
        local_ip = local_mac = None
        if a.watch_ip or a.watch_mac:
            local = adb(a.oneplus, 'shell', 'ip -4 -o addr show dev wlan0').decode()
            m = re.search(r'\binet (\d+\.\d+\.\d+\.\d+)/', local)
            local_ip = m[1] if m else None
            local_mac = root(a.oneplus, 'cat /sys/class/net/wlan0/address').strip()
            if not re.fullmatch(r'[0-9a-fA-F]{2}(:[0-9a-fA-F]{2}){5}', local_mac):
                local_mac = None
        input('\nF1 WIFI: premi Invio per iniziare la transizione. NON disattivare ancora Bluetooth. ')
        if a.watch_ip or a.watch_mac:
            try:
                capture = capture_start(a.oneplus, a.watch_ip, a.watch_mac, 75)
            except (RuntimeError, OSError, sp.SubprocessError) as exc:
                report['capture_error_type'] = type(exc).__name__
                print('Cattura IP non disponibile; proseguo con il solo test funzionale.', flush=True)
        try:
            print('Disattiva Bluetooth sul Watch, mantieni Wi-Fi connesso, spegni cellulare se presente.', flush=True)
            isolation = input('Confermi tutti questi stati? [s/N] ').strip().lower() in ('s','si','sì','y','yes')
            report['wifi_isolation_owner_confirmed'] = isolation
            before = snapshot(a.oneplus)  # exclude events before the operator confirmed isolation
            refresh = input('Tocca Aggiorna nel Companion. Confermi di averlo effettivamente premuto? [s/N] ').strip().lower() in ('s','si','sì','y','yes')
            report['wifi'] = poll(a.oneplus, before, a.seconds)
            report['wifi']['refresh_performed'] = refresh
            print(json.dumps(report['wifi'], ensure_ascii=False), flush=True)
            if capture:
                covered = capture[0].poll() is None and time.monotonic() - capture[2] < 70
                try:
                    report['ip_capture'] = capture_finish(a.oneplus, capture, a.watch_ip, a.watch_mac,
                                                          local_ip, local_mac, covered, 75)
                    capture = None
                except (RuntimeError, OSError, sp.SubprocessError, IndexError) as exc:
                    report['capture_error_type'] = type(exc).__name__
                    print('Cattura IP inconcludente; eseguo comunque il ripristino funzionale.', flush=True)
        finally:
            print('Riattiva Bluetooth sul Watch per ripristinare il collegamento originale.', flush=True)
        report['recovery'] = phase(a.oneplus, 'F2 RECOVERY', 'Bluetooth Watch ON, attendi riconnessione.', a.seconds)
        report['verdict'] = verdict(report['baseline'], report['wifi'], report['recovery'],
                                    report['wifi_isolation_owner_confirmed'], report.get('ip_capture'))
        return 0
    except (RuntimeError, OSError, sp.SubprocessError, KeyboardInterrupt, EOFError) as exc:
        report['verdict'] = 'INCONCLUSIVE_TOOL_OR_OPERATOR_ERROR'
        report['error_type'] = type(exc).__name__
        print('Test interrotto; ripristina Bluetooth sul Watch. Nessuna conclusione negativa sul protocollo.')
        return 2
    finally:
        if capture:
            try:
                capture[0].wait(timeout=90)
                root(a.oneplus, f'rm -f {capture[1]}.pcap {capture[1]}.log')
            except Exception:
                report['capture_cleanup_unconfirmed'] = True
        a.out.write_text(json.dumps(report, indent=2, ensure_ascii=False) + '\n')
        print(f'Report: {a.out}\n{report.get("verdict")}')

if __name__ == '__main__':
    raise SystemExit(main())
