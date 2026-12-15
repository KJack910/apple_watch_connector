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
