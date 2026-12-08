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

## ANT-07-R0 — Independent transport and authenticated bond gates (2026-12-08)

ANT-06C physical results: see ANDROID_NATIVE_TRANSPORT_PROBE.md. All
reported offline tests passed on the agent's local revision; neither
the server profile nor concurrent GATT roles elicited application
reads or changed the ordinary SMP response timeout. This is negative
evidence for the tested configuration, not a proof about all watchOS
models or all possible transports.

The current upstream README describes the Strategy 4 order as BT_CL
bootstrap, uIKE user-authenticated pairing, OOB / LE Secure
Connections SMP, durable bond, then encrypted normal link. Therefore
a compatible byte transport is necessary but not sufficient. There
are two independent OS capability gates:
1. A peer-compatible initial stream on a fresh setup Watch. Public
   Android LE CoC sockets use a PSM, not a fixed CID. No alternative
   Watch endpoint/disclosure mechanism was established.
2. A supported OS handoff of the legitimately authenticated bond
   material. In the reviewed AOSP source BluetoothDevice
   createBondOutOfBand is a hidden SystemApi; AdapterService checks
   BLUETOOTH_PRIVILEGED when OOB data is supplied. Android's public
   permission reference marks this permission unavailable to ordinary
   third-party applications. Public createBond does not take this
   material. Association via CompanionDeviceManager is not a custom
   OOB key handoff. No supported alternative for this Watch was found.

Sources:
- https://android.googlesource.com/platform/packages/modules/Bluetooth/+/3ce40236e2/framework/java/android/bluetooth/BluetoothDevice.java
- https://android.googlesource.com/platform/packages/modules/Bluetooth/+/bc737138c2d4349d85b20c5b647a6e16def55939/android/app/src/com/android/bluetooth/btservice/AdapterService.java
- https://developer.android.com/reference/android/Manifest.permission#BLUETOOTH_PRIVILEGED
- https://developer.android.com/develop/connectivity/bluetooth/companion-device-pairing
- https://developer.android.com/reference/android/bluetooth/BluetoothAdapter
- https://support.apple.com/en-ke/guide/security/secc7d85209d/web
- https://github.com/LordixDemon/apple_watch_connector/blob/main/README.md (reviewed blob b863009af061ab87f665828a3c3f647e6c799a65)

Decision: the existing Strategy 4 implementation cannot be ported
end-to-end to the ordinary public SDK by simply replacing HCI with
GATT or CoC. Full fresh setup under all original constraints is not
currently demonstrated; an alternative authorized end-to-end route
would have to satisfy BOTH gates. No new APK or speculative protocol
writes. Do not equate public app association, cryptographic self-test,
or generic BOND_BONDED with authenticated Apple pairing. Reopen on
positive evidence of a documented or owner-authorized compatible
transport AND an OS-supported authenticated bond route. An isolated
standard GATT/CoC control against a consenting test peer may establish
SDK capability but cannot establish Watch compatibility. Preserve
the application bridge after legitimate setup as a separate fallback;
no implicit relaxation of original constraints. Do not bypass OS
permission checks or device activation/authentication protections.

## ANT-07-R1 — Android 17 QPR2 public trust pairing review (2026-12-08)

Google announced Android 17 QPR2 (SDK 37.2) in AOSP on 2026-12-03.
The public SDK now includes CompanionDeviceManager.requestDeviceTrustPairing
and OutOfBandPairingRequest.Builder. This is a material change in public
capabilities, but is not evidence that the upstream Watch pairing flow
can use them.

- The documented OOB builder exposes a Bluetooth LE selection, not
  caller-supplied OOB cryptographic material.
- The system trust request takes an association ID, optional OOB request,
  requested trust types, executor and callback; it mediates user consent.
- The documented LE OOB request requires an existing LE link and a
  registered active peer identity. The system-data transport API requires
  an already connected, ordered bidirectional stream. Neither establishes
  the missing Apple setup stream.
- API 37 exposes public bond/encryption status queries and transport-aware
  ordinary bonding. Reviewed API 37 and 37.2 Bluetooth class diffs and
  current socket documentation show no public arbitrary fixed-CID access.
- The owner's tested handset is API 36; API 37.2 availability on that handset
  was not verified. Do not require unlocking, firmware modification or
  an OS upgrade merely to repeat an unsupported pairing experiment.

Disposition: possible future system-mediated trust integration only if
its documented protocol and peer requirements match an authorized
Watch setup route. The new API is not a custom Apple OOB handoff and
does not resolve BT_CL. A local control with a compatible consenting
peer would validate Android behavior only; not a Watch bootstrap.
No new app code or APK.

Concrete next evidence requests:
1. Ask upstream maintainers for sanitized transport and authentication
   order from a successful modern Strategy 4 setup on supported hardware,
   and whether a standard peer-compatible bootstrap or system-supported
   bond handoff has been demonstrated.
2. Ask Android platform developers whether a user-approved, device-scoped
   interoperability interface exists or is planned for nonstandard
   Bluetooth setup services and legitimate OS-managed bonding. Do not
   request unrestricted raw HCI, key extraction or permission bypass.
3. Ask Apple whether a supported non-iOS initial setup/companion interface
   exists or is planned, preserving user authentication and activation
   protections. EU interoperability request portals exist but their
   applicability and outcome for watchOS/Android are not established.

Sources:
- https://developer.android.com/blog/posts/android-17-qpr-2-is-live-in-aosp
- https://developer.android.com/reference/android/companion/OutOfBandPairingRequest.Builder
- https://developer.android.com/reference/android/companion/CompanionDeviceManager
- https://developer.android.com/reference/android/companion/CompanionDeviceService
- https://developer.android.com/sdk/api_diff/37/changes/android.bluetooth.BluetoothDevice
- https://developer.android.com/sdk/api_diff/37.2/changes/android.bluetooth.BluetoothDevice
- https://developer.android.com/reference/android/bluetooth/BluetoothDevice
- https://digital-markets-act.ec.europa.eu/businesses-portal/interoperability_en
- https://developer.apple.com/support/ios-interoperability/


## ANT-07-R2 — Full lifecycle capability gate and signed system integration

The upstream protocol stack documentation (blob
6e29a38d243dbfea2efa473d032a7a9373b109af) identifies two distinct
BT_CL services for initial pairing and the normal link. The existing
two-gate model is necessary but insufficient for a production bridge:
a third gate is an authorized normal-link transport for activation,
IDS and reconnect with the same authenticated peer. Do not assume a
successful initial bond or an IP socket implies this capability.

The upstream controller exclusivity findings (blob
c10565e9d92187249c8fe9e4cdeb2b3491e29a62) also show that granting
a second application a controller lease would not ensure coexistence
with the stock Bluetooth stack. A supported system integration would
need a scoped interoperability profile managed by the existing stack
rather than competing for exclusive controller ownership.

AOSP documents Bluetooth as an optional Mainline APEX module from
Android 13. Mainline updates can be delivered through Google Play
system updates or partner OTA; on GMS devices the modules are signed
by Google. Verified Boot requires a trusted system image on a locked
device. An authorized platform update is therefore a conceptually
viable distribution path for additional Bluetooth capabilities
without user root, but it is not an ordinary installable third-party
APK and requires cooperation from the authorized platform provider.
No such provider integration was identified or implemented.

Reviewed public SDK contracts still expose LE CoC by PSM, not
arbitrary fixed CID. OOB trust pairing requires an existing LE link
and the peer address registration; it does not expose a caller-
provided Apple OOB cryptographic data contract. No public API evidence
satisfies all three lifecycle gates on the owner's existing handset.

Acceptance before implementation:
- peer-compatible initial transport supported by Android;
- authenticated OS-mediated bond accepted by both devices;
- peer-compatible normal link and durable reconnection;
- preserve other Bluetooth profiles, user confirmation, and OS/device
  authorization boundaries.

Do not construct a fake HCI backend, change authentication requirements,
or distribute an unauthorized system module. No source or APK changes
in this review. A signed platform profile remains a separate conditional
architecture, not a relaxation of the ordinary APK target.

References:
- https://developer.android.com/reference/android/bluetooth/BluetoothSocketSettings.Builder
- https://developer.android.com/reference/android/bluetooth/BluetoothAdapter
- https://developer.android.com/reference/android/companion/OutOfBandPairingRequest.Builder
- https://developer.android.com/reference/android/Manifest.permission#BLUETOOTH_PRIVILEGED
- https://source.android.com/docs/core/ota/modular-system/bluetooth
- https://source.android.com/docs/core/ota/modular-system
- https://source.android.com/docs/security/features/verifiedboot/device-state
- https://github.com/LordixDemon/apple_watch_connector/blob/main/docs/WATCH713_23S620_PROTOCOL_STACK.md
- https://github.com/LordixDemon/apple_watch_connector/blob/main/docs/ANDROID_HCI_EXCLUSIVITY_PIXEL10PRO.md
