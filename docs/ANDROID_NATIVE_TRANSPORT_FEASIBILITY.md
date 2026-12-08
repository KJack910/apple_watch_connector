# ANT-06-R0 — Public-SDK transport feasibility decision

Date: 2026-12-08. Scope: fresh Strategy 4 Watch8,2 / watchOS 27.0.1,
Android 16 API 36, locked bootloader, no root, no external controller,
no previously provisioned iPhone. Status: research blocked on transport
evidence; not a universal impossibility proof.

## Required interfaces

The existing protocol engine needs a compatible initial peer stream and
a legitimate authenticated bond handoff. A generic bidirectional byte
stream is insufficient unless the Watch actually accepts the protocol
over that stream in setup mode. Upstream README and
WATCH713_23S620_PROTOCOL_STACK.md identify BT_CL fixed signaling CID
0x003a and dynamically negotiated pairing pipe. HalTransportSession
owns the low-level controller transport; HalGattServer additionally
serves peer ATT transactions. GATT does not expose the BT_CL channel.

## Candidate review

| Candidate | Public SDK capability | Compatibility evidence | Decision |
|---|---|---|---|
| GATT client | Read/write attributes, notifications | 8/8 control reads and Nearby CCCD; no notifications or application exchange | Keep diagnostics; no pairing adapter |
| GATT server | Host own characteristics | Upstream ancillary ATT handling, no documented GATT replacement for BT_CL | Consider only targeted peer-role experiment if new trace justifies it |
| LE CoC (API 29+) | Client with remote PSM; listener with assigned PSM | No Watch setup pairing PSM established | Blocked pending real endpoint |
| BluetoothSocketSettings (API 36) | Configurable LE/RFCOMM sockets | Still needs PSM/UUID; designated server PSM privileged | Does not expose arbitrary fixed CID |
| CompanionDeviceManager | App association and discovery | Does not itself create connection or change SMP protocol | Later app lifecycle integration only |
| Ordinary system bond | createBond | Repeated SMP response timeout ~30 s | No more identical trials |
| IP/Wi-Fi | TCP/UDP and standard networking | Upstream initial Wi-Fi transfer follows secure pairing and normal link | No verified factory/setup bootstrap |
| Raw HCI / fixed CID | Internal Bluetooth stack | Required by existing raw-controller implementation | Outside public SDK scope |

The AOSP internal L2CAP code contains fixed-channel operations but their
existence is not a public application contract. CID and PSM are
different identifiers. Do not assume a CID is an accessible PSM.

## Cross-platform corroboration

Upstream Windows WinRT backend explicitly reports fixed_l2cap=false,
pairing=false, operational_ids=false and WINDOWS_PAIRING_BOOTSTRAP_RESTRICTED.
Upstream macOS research observed a setup link but no pairing stream,
and the ordinary app reports MACOS_PAIRING_BOOTSTRAP_RESTRICTED.
Those findings do not establish an Android proof; they corroborate that
a platform-independent pairing engine cannot replace missing OS
transport capabilities.

## Reopening criteria

1. Positive source-backed evidence of an authorized alternate endpoint
   on a fresh Strategy 4 Watch (service identity, direction, transport,
   expected protocol and prerequisites), not merely a local API.
2. A bounded reproducible experiment demonstrating actual bidirectional
   protocol compatibility on that endpoint using public SDK.
3. Legitimate user-authenticated pairing and OS bond handoff.
4. Production integration only after 1–3; then normal link, IDS,
   activation and reconnect each require independent acceptance.

Useful external research is comparison against a modern successful
owner-authorized upstream trace with only sanitized transport metadata,
including whether any standard CoC or IP bootstrap exists before the
BT_CL negotiation. Legacy traces and unrelated peer PSMs are not
evidence for Strategy 4. No guessed PSMs, raw-log publication, or
authentication changes.

## Disposition

No new APK, no speculative transport adapter, no root/USB fallback
selected implicitly. Preserve 0.4.3 diagnostics. If no qualifying
endpoint emerges, record this implementation as unsupported under
current constraints, not as a completed bridge. USB OTG is an existing
upstream alternative only if the owner elects to relax that constraint.

## References

- https://developer.android.com/reference/android/bluetooth/BluetoothDevice
- https://developer.android.com/reference/android/bluetooth/BluetoothAdapter
- https://developer.android.com/reference/android/bluetooth/BluetoothSocketSettings.Builder
- https://developer.android.com/reference/android/bluetooth/BluetoothGattServer
- https://developer.android.com/develop/connectivity/bluetooth/companion-device-pairing
- https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/system/stack/l2cap/l2c_api.cc
- https://github.com/LordixDemon/apple_watch_connector/blob/main/README.md (inspected blob b863009af061ab87f665828a3c3f647e6c799a65)
- https://github.com/LordixDemon/apple_watch_connector/blob/main/docs/WATCH713_23S620_PROTOCOL_STACK.md (blob 6e29a38d243dbfea2efa473d032a7a9373b109af)
- https://github.com/LordixDemon/apple_watch_connector/blob/main/docs/MACOS_PAIRING_TRANSPORT_FINDINGS.md (blob 77118093f4109cddf8326b0678fe196f480bb957)
- https://github.com/LordixDemon/apple_watch_connector/blob/main/crates/watch-transport-windows/src/lib.rs (blob 8a67cd3d1367f43bc34187afac0a429816fdb6cc)
- https://support.apple.com/en-ca/guide/security/secc7d85209d/web

## Follow-up ANT-06A

Owner explicitly retained the original setup-from-zero requirements.
The application-level bridge with an already configured watchOS device
is parked for later. The limited GATT-server control tests ancillary
inbound reads, not a replacement bootstrap. Upstream
docs/live-20261203-iphone-capture/IKEV2_COC_DEEP_REPORT.md demonstrates
standard CoC on unrelated paired Mac handles, not the legacy Watch;
this must not be extrapolated to a modern Strategy 4 PSM. No exact
modern Watch8,2 CoC bootstrap trace was found in the reviewed sources.
