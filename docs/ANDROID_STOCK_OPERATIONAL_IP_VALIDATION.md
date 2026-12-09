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

## ANT-11B stock IP positive controls (probe 0.4.8 / code 12)

Source implementation adds an explicitly user-triggered **Check stock IP capabilities (ANT-11B)** action to the existing separate native probe. It does not update the production Bridge or touch its saved pairing. It requests normal INTERNET and ACCESS_NETWORK_STATE permissions, observes a one-shot redacted Wi-Fi/IPv4/IPv6/VPN snapshot, exchanges fixed synthetic data bidirectionally on ephemeral loopback TCP/UDP sockets for each address family, and tries temporary public IpSecManager SPI and UDP encapsulation resource allocations (no tunnel, transform, key or remote traffic). All resources are closed. No IP address, port, SPI value, network identifier, credentials or application payloads are exported.

Android references: https://developer.android.com/reference/android/net/IpSecManager ; https://developer.android.com/reference/android/net/ConnectivityManager ; https://developer.android.com/reference/android/content/pm/PackageManager#FEATURE_IPSEC_TUNNELS . An advertised tunnel feature does not imply access to privileged tunnel APIs. WatchWitch's documented proof of concept was tested on old OS versions, requires privileged setup and does not establish watchOS 27 compatibility. Independent watchOS apps also have separate low-level networking restrictions (https://developer.apple.com/documentation/technotes/tn3135-low-level-networking-on-watchOS).

### Physical control protocol

1. Install the separate debug probe 0.4.8 only, leaving original paired software/data intact. Connect OPPO to normal trusted Wi-Fi.
2. Open probe and select Check stock IP capabilities (ANT-11B), confirm, wait for IP_CONTROL_SUMMARY and export redacted report. No Watch pairing, reset, root, dongle, VPN or second device is required for this control.
3. Record per-family TCP/UDP and allocation outcomes. Compare the Wi-Fi snapshot after disconnecting/reconnecting Wi-Fi if useful. Local loopback can pass without Wi-Fi.
4. Treat local successes only as phone capability evidence. IPSEC_SPI and IPSEC_UDP_ENCAP only prove resource allocation. No test establishes peer reachability, authenticated session, IDS readiness, or native features. The endpoint gate remains BLOCKED_ENDPOINT until authorized peer evidence is available. Do not extrapolate or scan endpoints.

Five JVM tests cover IPv4 TCP/UDP, IPv6 TCP/UDP (explicitly skipped if host has no IPv6 loopback), and address-family/loopback invariants. Android compilation and lint require the existing workflow; physical resource allocation results require the phone. The original pair need not be modified.

## ANT-11B physical result — 2026-12-09

Owner-reported output, OPPO Android 16 SDK 36, probe 0.4.8; APK workflow 48352310119 completed successfully. No independent physical observation by the developer.

```text
NETWORK_SNAPSHOT wifiVisible=true; wifiIPv4Present=true; wifiIPv6Present=true; vpnVisible=false; instantaneous=true
TCP_LOOPBACK_V4=PASS
UDP_LOOPBACK_V4=PASS
TCP_LOOPBACK_V6=PASS
UDP_LOOPBACK_V6=PASS
IPSEC_SPI_V4=PASS
IPSEC_SPI_V6=PASS
IPSEC_UDP_ENCAP=PASS
IPSEC_TUNNEL_FEATURE=true
IP_CONTROL_SUMMARY endpoint=UNVERIFIED; authenticatedSession=UNVERIFIED; transport=LOCAL_CONTROL_ONLY; watchReady=false; pairing=NOT_IMPLEMENTED; applicationPayloadWrites=false
```

All seven local operations passed; tunnel feature is advertised. This is not a tunnel creation or a Watch communication result. Endpoint remains BLOCKED_ENDPOINT. Next optional local positive control: build a transport-mode transform with fresh synthetic key material and attach it only to an app-owned loopback socket. It does not resolve peer authorization or tunnel-mode requirements.

## ANT-11C — local transport-mode attachment (probe 0.4.9 / code 13)

A new local-only check uses public IpSecTransform.Builder and IpSecManager.applyTransportModeTransform with randomly generated, ephemeral AES-GCM material, attaching an outbound transform to an app-owned loopback UDP socket. The socket is closed before the transform; temporary resources are released. No packet is sent, no remote endpoint is contacted, no saved pair or secret is accessed. IPSEC_ATTACH_V4 and IPSEC_ATTACH_V6 separately report whether construction and attachment return successfully; neither establishes encrypted traffic, tunnel mode, remote peer authentication, or watchOS compatibility. A failure is an observation about this specific local configuration, not proof of universal impossibility. References: https://developer.android.com/reference/android/net/IpSecTransform.Builder and https://developer.android.com/reference/android/net/IpSecManager . Hardware test pending. Do not equate this local control with resolution of BLOCKED_ENDPOINT.

## ANT-12 — consolidated functional diagnostics (probe 0.5.0 / code 14)

This APK preserves ANT-11B/C controls and adds local AES-GCM transport-mode datagram delivery tests for 128/256-bit keys on IPv4/IPv6 and IPv4 UDP encapsulation. Each row uses fresh synthetic key material, ephemeral loopback sockets and bounded read timeouts. The receiver first has an inbound transform attached; a plaintext test precedes outbound transform attachment and a fresh random protected-delivery test. Each row reports the failing phase, or plaintext=DELIVERED/NOT_OBSERVED/OTHER_DATA and protected=MATCH/MISMATCH/TIMEOUT. Plaintext absence is only a bounded observation. A matching protected-delivery result is a local functional observation, not independent wire encryption proof. Loopback and encapsulation behavior may differ from actual networks; failure does not establish universal impossibility. No Watch credentials, endpoint probing, new VPN or changes to existing pair.

Run the new **Run advanced IP validation (ANT-12)** button once on the target stock phone. Then use **Record Watch isolation test (ANT-12)** to report owner observations. For this second step:
- With the existing reference companion and pairing, record a fresh native baseline (read-only battery observation, not a cached value).
- Connect Watch and phone to trusted Wi-Fi using supported settings. Isolate other companions, root host, dongle, Watch Bluetooth and cellular where available. Do not reset the Watch or import pairing credentials.
- If the stock Companion is already available through its normal owner-authorized workflow, attempt ordinary reconnect once and record fresh readback if present. If not available, mark unavailable and leave the attempt unknown. Do not install or activate another pairing merely to complete the checklist.
- Fill the checklist after performing the observations, leaving unknown fields unknown. Restore normal Watch connectivity after the experiment. Share the redacted report. It never certifies readiness or peer authentication.

ANT-12 intentionally does not implement a native Watch service or identify an undocumented endpoint. The actual IP endpoint and independently established authenticated session remain prerequisites. The guided test makes missing evidence explicit and is not itself a connection test when no stock companion endpoint is available.

Public API references: https://developer.android.com/reference/android/net/IpSecAlgorithm ; https://developer.android.com/reference/android/net/IpSecTransform.Builder ; https://developer.android.com/reference/android/net/IpSecManager .

## ANT-12 physical result — 2026-12-09

Owner-reported output from probe 0.5.0 on OPPO Android 16 / SDK 36. Build 48356020679 passed compilation, unit-test task and lint. The following local observations were reported:

```text
NETWORK_SNAPSHOT wifiVisible=true; wifiIPv4Present=true; wifiIPv6Present=true; vpnVisible=false; instantaneous=true
TCP_LOOPBACK_V4=PASS
UDP_LOOPBACK_V4=PASS
TCP_LOOPBACK_V6=PASS
UDP_LOOPBACK_V6=PASS
IPSEC_ATTACH_V4=PASS
IPSEC_ATTACH_V6=PASS
IPSEC_SPI_V4=PASS
IPSEC_SPI_V6=PASS
IPSEC_UDP_ENCAP=PASS
IPSEC_GCM128_V4=plaintext=NOT_OBSERVED; protected=MATCH; wireEncryption=UNVERIFIED
IPSEC_GCM256_V4=plaintext=NOT_OBSERVED; protected=MATCH; wireEncryption=UNVERIFIED
IPSEC_GCM128_V6=plaintext=NOT_OBSERVED; protected=MATCH; wireEncryption=UNVERIFIED
IPSEC_GCM256_V6=plaintext=NOT_OBSERVED; protected=MATCH; wireEncryption=UNVERIFIED
IPSEC_GCM128_V4_ENCAP=plaintext=NOT_OBSERVED; protected=MATCH; wireEncryption=UNVERIFIED
IPSEC_TUNNEL_FEATURE=true
IP_CONTROL_SUMMARY endpoint=UNVERIFIED; authenticatedSession=UNVERIFIED; transport=LOCAL_CONTROL_ONLY; watchReady=false; pairing=NOT_IMPLEMENTED; applicationPayloadWrites=false
```

All nine preliminary operations passed; all five local datagram scenarios matched the expected bounded positive/negative observations. The owner did not submit WATCH_ISOLATION_SUMMARY. No independent wire observation, remote peer reachability, actual tunnel-mode construction, peer authentication, or native Watch service has been demonstrated. Endpoint remains BLOCKED_ENDPOINT. Do not equate transport-mode loopback delivery with operational Watch support. Further local crypto repetitions are not the priority; obtain the existing guided isolation observations without resetting or transferring the pair, and establish an authorized endpoint before implementing real peer transport.

## ANT-13 — direct receive-only Watch LAN ingress diagnostic (probe 0.5.1 / code 15)

WatchWitch reports that Wi-Fi companion communication starts toward a previously configured companion address, with IKEv2 and ESP (see https://github.com/seemoo-lab/watchwitch/blob/main/README.md and https://www.petsymposium.org/popets/2025/popets-2025-0121.php). The old WatchWitch setup is not a stock Android authorization method. Do not copy pair secrets, change or spoof peer identity, redirect a protected session, or infer that existing pairing to another phone automatically authorizes this phone.

The new **Observe Watch IP ingress (ANT-13)** action is a direct, bounded, receive-only diagnostic. The owner enters their own Watch's private IPv4 address obtained from trusted settings/router. The app requires a unique matching Wi-Fi subnet, binds available UDP 500/4500 sockets to the Wi-Fi network and its local address without port reuse, observes for 45 seconds, filters the reported packets by selected source IP, and closes sockets on completion, cancellation or Activity stop. It sends no datagrams and logs only aggregate counts, never addresses, payloads, headers or secrets. Header-shape classification does not establish protocol validity, identity or authentication. No raw ESP, IPv6 peer ingress, tunnel or real IDS session is implemented. Ports in use are not taken over. Android policy may prevent binding. No data are collected from other source addresses beyond discarding unrelated datagrams.

Test: confirm baseline on original companion; preserve pairing; use own trusted LAN, verify Watch IP and Wi-Fi, isolate root host/OTG and Watch Bluetooth/cellular as feasible. Start observation, keep probe open, use normal Watch user controls if appropriate. Share WATCH_INGRESS_BIND, WATCH_INGRESS_LISTEN, WATCH_INGRESS_COUNT and WATCH_INGRESS_SUMMARY along with the ANT-12 isolation report. Restore connectivity. A selected-IP datagram is evidence of delivery to this app, not authorization. No datagrams is inconclusive, especially if Watch is still configured to address the previous companion. Do not modify the paired address to make this test pass. No listener available is a distinct negative capability result. Three JVM tests cover IPv4 scope, subnet checks and header-shape classification. Build and physical ingress pending at implementation time.

Next production implementation remains conditional on a supported/owner-authorized endpoint and authenticated peer acceptance; no simulated readiness.

## ANT-13 physical ingress result — 2026-12-09

Owner-reported logs, OPPO Android 16 SDK 36, probe 0.5.1. The supplied reports include repeated observations; run labels and independent isolation conditions were not included, so do not assign each log to a particular power state or count duplicates as independent trials. All reported observation windows have the same outcome:

```text
WATCH_INGRESS_BIND port=500; result=ERROR:BindException
WATCH_INGRESS_BIND port=4500; result=PASS
WATCH_INGRESS_LISTEN windowSeconds=45; peerFilter=OWNER_SELECTED; responses=false
WATCH_INGRESS_COUNT port=4500; selectedIpPackets=0; ikev2Shaped=0; espShaped=0; other=0
WATCH_INGRESS_SUMMARY result=NO_SELECTED_IP_DATAGRAM; sourceIdentity=UNVERIFIED; endpoint=UNVERIFIED; authenticatedSession=UNVERIFIED; watchReady=false; responses=false
```

Port 500 bind failed; the exception class alone does not establish whether the cause was access policy, an existing bind, or another address/resource condition. Port 4500 bind succeeded, but no selected-source datagram arrived in the observation windows. This does not establish that the Watch emitted no IP traffic. The Watch is paired to the rooted reference phone, not the OPPO. No authorized destination on the OPPO is established. IPv6 and other negotiated transports were not observed.

Design correction: standard IKE UDP ports were used as a hypothesis, not a confirmed watchOS 27 companion endpoint. WatchWitch (PoPETs 2025, section 5.2/Figure 9, https://doi.org/10.56553/popets-2025-0121) describes a separately configured Wi-Fi endpoint and a different IKE listener configuration; section 5.4 also identifies tunnel-mode limitations. Do not extrapolate its setup to this pair or OS. Further speculative listeners or repeat local crypto tests are not justified. Next gate: inspect supported upstream companion connection/transfer features and collect a positive control for an explicitly authorized network session (or a user-installed independent Watch app if pursuing a separate, reduced-scope product). Preserve existing pairing and device authorization; do not redirect another device's protected session or import identity material. Physical native autonomy remains NOT_DEMONSTRATED / BLOCKED_ENDPOINT.
