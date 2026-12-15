# AWC-IP-POC-01 — experimental, not a Wi-Fi companion backend

Scope: existing owner-authorized pair on the rooted reference phone. No change to production Bridge, pairing, credentials, activation, APK, or bootloader. The stock OPPO and initial pairing remain separate acceptance gates.

## Run the actual application operation

From this directory with the reference phone connected over USB:

    python3 awc_ip_poc01.py --self-test
    python3 awc_ip_poc01.py --oneplus "$ONEPLUS" --out awc-poc01-report.json

Optional: add --watch-ip and/or --watch-mac only after confirming the current Watch network identity. The optional capture is limited to that identity on wlan0; its temporary packet file is removed after metadata analysis. Without these flags the native functional test still runs, but cannot attribute transport to IP. Follow the prompts: perform the Companion's About refresh with Bluetooth ON, then with Watch Bluetooth OFF and Wi-Fi ON/cellular OFF, and restore Bluetooth and refresh again. No raw journal or packet file belongs in the report.

The journal source is BridgeJournal.java; exact markers are from ModernIdsOutputProcessor.java and NanoSystemSettingsDiagnostics.java. The native bridge internally correlates each accepted NSS response to an outstanding request. The runner counts only newly logged requests and correlated valid battery responses after the phase boundary. This does not independently bind the exact UI action or an IP flow to an IDS session. A negative result is only evidence about the installed Bridge and configuration.

## Socket component

    javac --release 17 -d /tmp/awc-poc-classes IpsecUdpTransport.java
    java -cp /tmp/awc-poc-classes IpsecUdpTransport

RFC 3948 NAT-T framing and direct IKEv2 datagrams are separated; ESP classification is a header candidate, not verification or decryption. Loopback exercises actual bidirectional UDP with synthetic headers. The class requires explicit local/remote socket addresses; the constructor sends no data. No guessed Apple endpoints, authentication changes or remote traffic in self-test. This is not integrated into Android runtime or the paired Watch.

## Remaining integration gates

- Current LinkDirectorMessageCodec announces Bluetooth Scalable only. WatchWitch literature describes Wi-Fi endpoint exchange through LDM over IKEv2, but the modern authenticated format and valid transition for the present pair need verification.
- NormalLinkPipeSession owns ERTM, a Bluetooth prelude, Class D/C IKE and the relay framing. The Wi-Fi-specific role, identity binding and session creation must be validated rather than replacing the prelude with synthetic values.
- WatchWitch's UDPTransport delegates ESP to kernel xfrm; its NRLP-over-UDP implementation does not supply a complete ESP tunnel. Neither proves support for NAT-T on the present watch.
- First positive integration acceptance: existing authenticated peer, fresh IP session, IDS About response, transport attribution and recovery. No rootless or fresh-pairing claim follows from these local tests.

## POC-02 evidence hardening (report schema 2)

The runner now requires F2 recovery before interpreting F1, and records the
operator's explicit confirmation that the F1 refresh was actually performed.
An unavailable refresh is inconclusive, not a negative protocol result.
Positive IP candidates additionally require capture integrity, coverage,
zero reported kernel drops, and frames attributed to the declared address
pair, with a decoded IKE or ESP candidate. These are necessary but not
sufficient to associate the application response with an authenticated IP SA.
No capture flags means no IP attribution.

Recovery and refresh are separate experimental controls. Do not interpret
the F1 negative verdict as evidence that the Watch does not support Wi-Fi;
it only describes the installed bridge under the measured conditions.
The runner remains a rooted-reference diagnostic, not a stock Android test.

## Rootless architecture decision record

Source inspection at 5d88b93e:
- NormalLinkIdsSessionBridge currently holds a concrete NormalLinkPipeSession.
- NormalLinkPipeSession binds the Bluetooth prelude, ERTM, relay scheduling,
  Class D/C sessions, and authenticated inner addressing.
- NormalLinkIpTransport already invokes userspace IPv6 ESP crypto, but both
  send and receive paths also depend on Bluetooth relay/ERTM types. Reuse of
  cryptographic primitives does not establish wire-format compatibility on Wi-Fi.
- IpsecUdpTransport is a standalone datagram/framing experiment only.

Android's public IpSecManager exposes socket transport-mode transforms.
Do not assume privileged tunnel interfaces or a shell xfrm invocation are
available on a stock phone. Evaluate an app-owned UDP/userspace data path
first *if* an owner-authorized native reference confirms the encapsulation.
A VpnService is an optional routing architecture, not proof of ESP access
or compatibility with the Apple peer.

Next gates:
1. F0/F1/F2 report from the existing reference pair; optional peer-scoped
   capture only with independently confirmed addresses.
2. Establish what an ordinary authenticated Wi-Fi link on the matching
   watchOS version actually requires using owner-authorized reference
   observations. No unprotected discovery injection, guessed endpoints,
   synthetic pairing values, or production pairing changes.
3. Define a transport-independent session contract from those observations;
   verify it in local synthetic tests before enabling live transport.
4. Demonstrate authenticated IP session, fresh NSS response attributable
   to that session, and recovery on the reference phone.
5. Repeat on stock Android with ordinary app permissions, no root or
   privileged Bluetooth access. Initial pairing is a separate gate.

References:
- https://developer.android.com/reference/android/net/IpSecManager
- https://www.petsymposium.org/popets/2025/popets-2025-0121.php

## POC-03: journal continuity and the IDS seam (schema 3)

The reference BridgeJournal rotates its log in place above 5 MiB and retains
a 1 MiB tail. Filtered snapshots are now required to preserve the entire
previous filtered prefix. A detectable discontinuity returns
INCONCLUSIVE_JOURNAL_CONTINUITY, not a negative Wi-Fi result. This check is
conservative, and cannot detect truncation that leaves the same filtered
prefix (particularly an empty baseline). It does not prove exact UI-to-request
correlation. Optional capture startup/analysis failures are reported separately
and do not by themselves prevent the functional F2 recovery. A functional
positive without valid capture remains transport-unattributed.

Source audit at f550f594:
- NormalLinkIdsSessionBridge.acceptDeliveredIp (around lines 651–717) already
  handles delivered clear IPv6 and invokes the IDS coordinator; it is a useful
  inbound seam, not a complete transport abstraction. Its delivered type,
  output frames, non-IDS paths and outgoing replies still depend on NormalLink.
- appendIdsOutput / drainDeferredIpv6Into (around lines 809–875) preserve
  ordering on backpressure: sendIpv6 returning null means defer, not drop.
  Preserve these semantics in any adapter.
- pollLinkDirectorAnnouncements, native QUIC, internet relay and receiver-ready
  operations have additional concrete NormalLink/ERTM dependencies. Do not
  pretend that renaming acceptErtmFrame or changing the socket addresses them.
- NormalLinkIpTransport.sendIpv6 first produces a complete protected IPv6
  packet via encryptIpv6Transport, then applies NetworkRelay and ERTM. A
  protected IPv6 packet is not a NAT-T ESP payload. Do not feed one directly
  into IpsecUdpTransport as ESP_CANDIDATE.
- OrdinaryClassDSession already exposes encryptIpv6Transport/decryptIpv6Transport
  and encryptEsp/decryptEsp, guarded by requireReady. Their existence does not
  determine the peer's Wi-Fi wire format or establish an authenticated Wi-Fi SA.

Candidate extraction sequence (not implemented):
1. Define independent delivered-packet, outbound result and lifecycle types;
   keep transport-specific framing and scheduling outside the IDS coordinator.
2. First adapt the existing Bluetooth implementation, preserving ordering,
   ownership, teardown and packet routing. Require existing regression tests
   plus a fake-backend test for FIFO under backpressure.
3. Only after a matching owner-authorized native Wi-Fi reference is available,
   implement a separate IP adapter using the observed session and framing
   requirements. Do not substitute synthetic prelude or pairing values.
4. Retain the G1–G7 evidence gates; do not infer fresh pairing from existing
   authenticated-pair tests.

Validation in this iteration: seven unittest methods for the copied
assess/verdict excerpt passed locally; full runner, Android build, capture
failure paths and hardware operation have not been executed in this iteration.
No production or pairing files changed.
