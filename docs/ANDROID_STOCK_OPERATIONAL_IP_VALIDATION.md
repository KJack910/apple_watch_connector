# Stock Android operational IP feasibility and acceptance plan

2026-12-09. Reference phone OPPO CPH2629, Android 16/API 36; Watch8,2/watchOS 27.0.1. Upstream reviewed at e15d739d7aaaa290f19f8c979466d6d470da7261. No physical post-pairing IP evidence yet.

## Scope

Target: existing Companion and Bridge on locked, unrooted Android, no persistent external radio or helper. Distinguish initial setup without a dongle (not demonstrated) from optional one-time USB setup followed by independent operation (also not demonstrated). Preserve all original authentication, device ownership, activation and secure storage requirements. Do not copy identity secrets, redirect another device's protected session, or bypass platform permissions.

## Evidence

- Upstream docs/NO_ROOT_USB.md currently requires the dongle for reconnect.
- docs/PROTOCOL_STACK.md and NormalLinkIdsSessionBridge.java: inner IPv6/TCP and IDS are carried by authenticated ESP/NetworkRelay and ERTM, not evidence of an OS Wi-Fi socket.
- docs/FEATURES_AND_SERVICES.md: native QUIC consumes caller-supplied datagrams over the existing relay and uses authenticated discovery/pinning. Wi-Fi archive acknowledgement is not proof of network join.
- WatchWitch (https://github.com/seemoo-lab/watchwitch; https://petsymposium.org/popets/2025/popets-2025-0121.php) demonstrates post-pair Wi-Fi interoperability in a different environment, but its documented setup requires a jailbroken iPhone and rooted Android. Not an admissible stock solution.
- Apple documents Wi-Fi use when paired iPhone is unavailable (https://support.apple.com/en-lamr/guide/watch/apd0443fb403/27/watchos/27). This is not a public Android companion API.
- Android public VpnService, IpSecManager and Ikev2VpnProfile provide different network/security capabilities; none establishes Apple endpoint discovery or peer authorization by itself.

## Hardware acceptance gates (existing original signed Bridge and Companion first)

1. Reference setup: owner-authorized pairing and activation through supported upstream USB route on the target phone, if owner accepts one-time hardware. Record build and device versions, original readiness, feature baselines, no credentials. Keep original pair and do not reset merely for a test.
2. Network prerequisite: owner joins the same trusted Wi-Fi using supported Watch settings. Independently confirm both devices are connected; this is not proof of peer reachability.
3. Transport isolation: stop active Bridge session cleanly, disconnect dongle; confirm no alternative root host or second phone is running. Observe existing Companion status and use its ordinary reconnect control. Record whether the original app requires USB. Do not perform arbitrary endpoint probes, modify routing or credentials, or infer success from Watch Internet access.
4. IP feasibility gate: require evidence of a documented or authorized authenticated Watch companion network endpoint and peer acceptance. If none is available, mark BLOCKED_ENDPOINT, do not implement a production IP transport.
5. Conditional implementation after gate 4: preserve existing pair binding and authentication, expose an independent high-level transport interface rather than fake HCI, and add tests with synthetic test peers. Public API and user consent only. No fallback to unauthenticated messages.
6. Physical acceptance: original Companion must establish fresh authenticated IDS readiness over IP without USB/root/other helper, maintain session, recover after network loss and phone/Watch restart, and demonstrate every claimed original feature independently. Negative test: unauthorized peer rejected; stale readiness cleared when transport drops. Review background operation and stock Bluetooth coexistence. Cross-device tests on different OEMs before claiming systematic support.

## Current outcome

BLOCKED_ENDPOINT. No new APK or protocol modification justified from current evidence. One-time USB setup is a separate, optional relaxation of original strict requirements. Do not describe the original fork as supporting standalone stock operation until the physical gates pass. Existing limitations of upstream features (including calls/audio) remain.

## ANT-11A offline evidence classifier

`tools/ant11_evidence.py` is a standard-library-only classifier for owner-reported observations. It does not communicate with devices, import pair secrets, change networking or create an authenticated endpoint.

```sh
python3 tools/ant11_evidence.py --self-test
python3 tools/ant11_evidence.py --template > observations.json
python3 tools/ant11_evidence.py --input observations.json
```

Record true only for an observed condition, false for a documented negative result, and null for an untested condition. Keep underlying, redacted evidence separately. The existing owner-authorized pairing on the rooted reference phone can serve as the baseline; no new pairing, USB setup, reset or pair transfer is required for this observational step. During the isolated trial the reference phone must not participate. Watch Bluetooth-off is a conservative test control, not a production requirement. If no authorized companion IP endpoint is available, leave the endpoint gate unresolved and stop.

The classifier reports the first unsatisfied gate and distinguishes negative from unknown evidence. Even complete inputs produce only REPORTED_AUTONOMY_CANDIDATE, never independent verification or production readiness. Synthetic unit tests do not change the physical outcome BLOCKED_ENDPOINT.
