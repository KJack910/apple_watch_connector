# Android native transport probe — milestone ANT-01

Status: experimental source patch; no APK or physical result yet. The goal is to establish evidence for the built-in controller on stock Android, without HCI/HAL access. No change to production Bridge, USB mode, signing or Companion IPC.

## Build and run

From the repository root, after applying the patch:

```sh
cd apple-watch-bridge
./gradlew :native-transport-probe:testDebugUnitTest :native-transport-probe:lintDebug :native-transport-probe:assembleDebug
```

Install `native-transport-probe/build/outputs/apk/debug/native-transport-probe-debug.apk` with the normal package installer (or optional ADB install; not a runtime dependency). Android 13+, SDK 36 build environment. Open Watch Native Probe, grant Nearby devices access, turn Bluetooth on normally, and scan in foreground. Select only your own Watch in setup mode if available; do not erase a paired device just for this probe. Share the report using the explicit share control, after reviewing it. The report has no address, raw advertisement, PIN, keys, or characteristic values; model/version and service UUIDs may still reveal device capabilities. Stop closes GATT and scanning; leaving the activity stops both.

`neverForLocation` may filter some BLE advertisements on Android. A negative scan is not proof of protocol absence. Record model/OS manually if desired; test with normal Bluetooth accessories attached as a coexistence control. The module observes only FE25 candidates decoded by the existing `HciCodec`; legacy advertisements that upstream does not decode are not covered. No invented PSMs or fixed-CID attempts, no privileged permissions, no hidden APIs.

## Evidence gates

| Gate | Required observation | Status |
|---|---|---|
| A | FE25 candidate reported by public scanner | Unverified on hardware |
| B | Actual GATT connected callback | Unverified |
| C | Service/characteristic inventory returned | Unverified |
| D | Documented or observed alternate bidirectional bootstrap | Not implemented |
| E | User-authorized durable system bond accepted by Watch | Not implemented |
| F | Authenticated IDS plus activation and reconnect | Not implemented |

A successful GATT inventory does not imply D, E or F. Strategy 3 also depends on fixed CID BT_CL, so the existing legacy flow is not a complete workaround. A public L2CAP CoC socket accepts a PSM, not a fixed CID. Do not equate the two or expose a false ready state. Study `docs/EXPERIMENTAL_LEGACY_PAIRING.md`, `docs/MACOS_PAIRING_TRANSPORT_FINDINGS.md`, `docs/NO_ROOT_USB.md` and the existing `BluetoothController` interface before proposing a next transport. A confirmed alternate endpoint, if found, can be integrated above the raw packet transport rather than masquerading as a controller.

## Validation boundaries

Unit tests exercise state transitions, stale epochs and the upstream FE25 physical fixture. Android compilation, lint, upstream JVM test integration and real hardware remain to be run. No root/USB/bootloader changes are required to run the intended probe.

## ANT-02 — GATT endpoint evidence

Version 0.2.0 records service, characteristic and descriptor UUIDs, decodes characteristic property flags and identifies the documented legacy NanoRegistry service/control combination. A writable property is only an advertisement, not proof of write authorization or protocol compatibility. No attribute values are accessed, no PSM is guessed, and no bond is requested. Inventory is capped at 128 rows, totals are retained, and the GATT link is released after inventory. Extended scanning is requested only when supported, batch callbacks are handled, and a fresh scan resets the report. A separate legacy-only button allows a controlled comparison.

Physical acceptance: with an owner-controlled Watch in setup mode, capture the redacted report. Record whether the scan, GATT discovery and the NanoRegistry inventory are observed. Test both a modern and a legacy Watch if available. Compare the output with `docs/EXPERIMENTAL_LEGACY_PAIRING.md`; neither the legacy control characteristic nor a generic writable GATT characteristic establishes a substitute for BT_CL. An absent endpoint is not proof of its absence in every mode or OS version. No pairing or IDS claim is made.

Android SDK references: [BluetoothDevice](https://developer.android.com/reference/android/bluetooth/BluetoothDevice) (CoC uses a PSM), [Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions) (`neverForLocation` may filter advertisements). The probe intentionally keeps that privacy restriction.

The branch-scoped `Android native probe` GitHub Actions workflow builds the isolated debug APK, executes its JVM tests and lint, and uploads the APK only on success. It requires Actions enabled on the fork. It has read-only repository permissions, does not use signing secrets, and does not build the production Bridge. CI has not yet been executed.

## ANT-03 — Native transport boundary

The diagnostic application now depends on an Android-independent
`NativeWatchTransport` contract. `AndroidStockWatchTransport` owns the scanner,
GATT client, callback epochs, timeouts, and candidate-to-device mapping.
The activity owns permissions, selection and report presentation only.
The public observer receives a local candidate ID, label, RSSI and connectability,
not a MAC address or raw advertisement. Non-connectable observations cannot
start a GATT inspection. Old candidate IDs are not reused between scans.

The capability registry distinguishes public SDK operations, operations
requiring peer evidence, and operations not exposed by the public SDK.
Availability is not evidence of success. In particular no generic PSM,
GATT characteristic, or system bond is represented as an Apple bootstrap.
There is no production integration or authenticated IDS channel at this stage.
No production HAL, Companion, or root/USB backend has been modified.

## ANT-04A — Notification endpoint diagnostic (not a pairing transport)

Two physical ANT-03 inventories reported FE25 Strategy 4, successful BLE
connection and five services (seven characteristics, five descriptors) in
both extended and legacy scan modes on Android API 36 / watchOS 27.0.1.
This is user-reported hardware evidence, not an automated hardware test.
NanoRegistry was not observed; Continuity and Nearby each advertised
WRITE, NOTIFY and extended properties. These UUID pairs are also used by
upstream StockBluetoothReconnectProbe, which requires an existing bond.

Version 0.4.0 adds two explicitly selected notification observation modes.
Each run targets only one exact service/characteristic pair and its standard
CCCD. It records local registration, request status, descriptor callback,
notification counts and lengths, and OS bond state. A successful descriptor
callback is distinct from a local registration or queued request. The
connection is bounded to 12 seconds for CCCD completion and 30 seconds
of observation thereafter; stopping or leaving the activity closes it.
No application characteristic writes, guessed packets, PINs, key material,
addresses or notification payloads. The default inventory mode stays read-only.
Cancel unexpected system pairing prompts. A successful subscription, or even
an unsolicited notification, does not prove a bidirectional Apple pairing
bootstrap. No pairing, activation or IDS readiness is implemented.

Run one observation per fresh scan; export each report separately. Use the
same Watch setup state as ANT-03. Report whether any Android or Watch pairing
prompt appeared. Build and physical verification of ANT-04A are pending.

## ANT-04A-R1 — Diagnostic callback reliability

User report on Android 16 / Watch8,2 / watchOS 27.0.1: Continuity
(extended scan) queued a CCCD write, then timed out after 12 s with
BOND_NONE (10). Nearby (legacy scan) returned GATT_SUCCESS for its CCCD
write; its final observation summary was not included. Different scan
modes and single trials do not establish an endpoint-specific failure.
The successful callback is evidence of descriptor access only, not a
pairing transport or confirmed persistent unbonded subscription.

Version 0.4.1 matches descriptor callbacks by endpoint UUIDs, descriptor
UUID and service/characteristic instance IDs within the current GATT
session instead of requiring Java reference identity. Logs callback
matching, latency, notifications received before confirmation, and a
summary on manual/lifecycle stop or disconnect. CCCD deadline is 35 s;
observation after success remains 30 s. No application writes or
pairing requests are introduced. Compare both endpoints in the same scan
mode and export after NOTIFY_SUMMARY. Preserve agent-local build and
bond-observer fixes when merging. Build and device tests are pending.

## ANT-04C — Controlled ATT and link baseline

User reports for 0.4.1 (same extended scan): Continuity at -70 dBm
disconnected with decimal status 22 after 33331 ms without a CCCD callback;
Nearby at -36 dBm confirmed its CCCD at 58 ms and completed a 30 s
observation with zero notifications and BOND_NONE. This is evidence for
unbonded Nearby CCCD access, not an application data channel. AOSP
identifies 22 (0x16) as local-host termination; the underlying cause is
not established. The different RSSI values confound comparison.

Version 0.4.2 adds a 45-second idle BLE/GATT hold following inventory, four
standard GAP/DIS characteristic reads, and separate read-only CCCD and
Extended Properties descriptor checks for the two exact Apple endpoints.
Operations are serialized and time-bounded; security errors terminate the
read sequence and no application values are recorded. Only the standard
descriptor bit classifications and read lengths are reported. A fresh
session CCCD read is not a readback of an earlier connection's CCCD write.
The ordinary notification modes remain available; actual CCCD response
latency is retained separately from observation duration. Screen remains
on while the probe activity is visible. No bond initiation, guessed PSMs,
or application writes. Cancel unexpected pairing prompts.

Run LINK_HOLD, STANDARD_READS, and each ENDPOINT_READS separately from
fresh scans in the same scan mode, with devices close and unchanged setup
state. Export after CONTROL_SUMMARY. If time allows repeat Continuity
notifications at comparable RSSI. Upstream documentation still identifies
BT_CL as the NetworkRelay bootstrap, so these checks do not constitute
a working alternate transport. Compile, lint and device testing pending.

## ANT-04C physical result and ANT-05A ordinary Android bond experiment

User-reported 0.4.2 results: idle link hold completed in 45010 ms
(scan RSSI -80 dBm), four GAP/DIS reads and four Apple descriptor reads
all succeeded. Continuity and Nearby CCCDs were DISABLED in fresh
connections; both Extended Properties descriptors reported RELIABLE_WRITE
and not WRITABLE_AUXILIARIES. Bond state remained BOND_NONE. Descriptor
properties do not authorize a characteristic write or demonstrate a
protocol transport. The fifth optional Continuity notification repeat
was not supplied. No PSM or alternate Apple bootstrap was discovered.

Version 0.4.3 adds a separate user-confirmed Android createBond()
experiment (ANT-05A). This deliberately tests ordinary OS bonding, not
Apple's custom OOB procedure. It uses no concurrent GATT connection,
requests once, observes the exact selected device via bond-state broadcasts
and public getBondState polling, and stops after 60 seconds or a terminal
observation. It does not intercept PINs, inject keys, approve prompts,
retry, or remove bonds. Initial state must be BOND_NONE. A system prompt
may temporarily obscure the activity; bounded observation survives
onStop but closes on destroy or manual stop. Stopping observation does
not cancel an OS bond request. The system may save a bond; remove it only
through normal Bluetooth Settings if the owner chooses. Test last on an
owner-controlled Watch in setup mode, not on a configured primary Watch.
No Apple pairing, activation, BT_CL or IDS capability is claimed even
if the system reports BONDED. The original modes remain unchanged.
Build, lint and physical testing of 0.4.3 pending. Preserve agent-local
build/logging fixes on integration. 

## ANT-05A physical result — transport decision gate (2026-12-07)

Owner-reported Android 16/API 36, Watch8,2 / watchOS 27.0.1, Strategy 4.
The standard Android createBond() request at scan RSSI -39 dBm was queued,
BOND_NONE was observed at 38 ms, BOND_BONDING at 89 ms, and BOND_NONE at
30261 ms; the summary completed at 30273 ms with no bond. This establishes
that one ordinary bonding attempt did not complete, not why it failed.
Whether either device displayed a system pairing prompt is not reported.
A separate Continuity observation (0.4.2, -49 dBm) ended by
USER_OR_LIFECYCLE_STOP at 5860 ms; it is not a completed CCCD trial.

The known Strategy 4 path in upstream README, HalTransportSession and
the modern pairing transport uses BT_CL before the authenticated pairing
and OOB handoff. HalGattServer additionally services peer ATT requests,
but this is ancillary and is not a replacement for BT_CL. Public Android
CoC requires an actual remote PSM; no Watch pairing PSM has been
established. Do not equate GATT UUIDs, fixed CIDs and PSMs or assume a
NearBy subscription establishes a pairing stream.

Next evidence gate: use the existing 0.4.3 APK, optionally capture a
single owner-controlled attempt with Android's documented Bluetooth
HCI snoop/bugreport diagnostics. No root, bootloader unlock, packet
injection, changed authentication or additional APK is needed.
https://source.android.com/docs/core/connect/bluetooth/verifying_debugging
Collect only a locally sanitized timeline: connection transport,
pairing request/response present or absent, pairing failure code if
present, disconnection reason, any BT_CL channel activity (direction,
counts only), and whether a confirmation prompt appeared. A missing
packet in a filtered/incomplete trace is not proof of absence. Do not
publish raw snoop logs, bugreports, identifiers, packet bodies, PINs,
keys, or unrelated devices. Disable diagnostic logging after collection.
If the phone vendor omits usable data, record the capture as unavailable.

Do not schedule additional APK iterations until a documented or
observed authorized bootstrap candidate changes the architecture.
A possible public GATT server can serve ancillary ATT traffic but
cannot expose arbitrary fixed L2CAP CIDs. An eventual alternative must
demonstrate bidirectional protocol compatibility and a legitimate
authenticated OS bonding path before claiming readiness. The current
probe is useful for diagnostics; production pairing remains unsupported.

## ANT-05A ADB validation — 2026-12-07 UTC

Owner-provided sanitized diagnostic report and logcat independently
corroborate the repeated failure of ordinary system bonding on API 36,
Watch8,2 / watchOS 27.0.1, Strategy 4. No raw log is committed.

- 23:56:23.850 createBond() called by nativeprobe.
- 23:56:23.934 LE link established.
- 23:56:24.034 local SMP state PAIR_REQ_RSP; stack logs sending Pairing Request.
- 23:56:54.036 SMP_RSP_TIMEOUT (30.002 s after request).
- 23:56:54.041 stack bond state returns to none.
- 23:56:54.043 post-bond idle timer 3000 ms.
- 23:56:57.092 local-host termination recorded.

The stack selected LE, not BR/EDR. The failure occurred before a
successful SMP pairing response was processed. This is stack evidence,
not a verified on-air capture. Redacted peer identity and timestamps
limit attribution; no valid HCI capture was found in the bugreport.
Do not infer that BT_CL traffic was absent. The raw report noted an
unrelated duplicate preflight monitor; it is not included in evidence.
Only sanitized conclusions are retained, not identifiers or payloads.

Additional capture observation: preflight logcat contained
"btsnoop log is enabled, skip dumping btsnooz log". AOSP documents a
privacy-limited in-memory BTSnoop and btsnooz.py extraction from the
text bugreport:
https://source.android.com/docs/core/connect/bluetooth/verifying_debugging
One optional control is to disable full snoop via Developer Options,
restart Bluetooth, reproduce once using the existing APK and immediately
collect a bugreport. Check btsnooz artifacts and the text report locally;
a filtered/missing capture is not negative wire evidence. Keep only
sanitized event metadata. No elevated access or security modification.
If unavailable, close the capture experiment rather than repeatedly
building new diagnostic APKs.

Decision: ordinary system bond is not a demonstrated bootstrap;
no alternate public transport has yet been established. Do not send
arbitrary proprietary GATT payloads or guess PSMs. No code change or
rebuild required for this result.

## ANT-05A BTSnooz control — 2026-12-08 UTC

Owner-provided sanitized report and logcat: full HCI snoop disabled via
Developer Options; Bluetooth restarted and reported DISABLED. The single
ordinary system bonding trial again returned to BOND_NONE.

- 01:25:09.774 stack bond state 0 -> 1.
- 01:25:09.939 GATT_CONN_OK (stack marker).
- 01:25:09.944 SMP transitions WAIT_APP_RSP -> PAIR_REQ_RSP;
  smp_send_cmd reports Pairing Request, local OOB flag 0.
- 01:25:39.947 SMP_RSP_TIMEOUT, status 22, security level 0:
  30.003 s after the local request marker.
- 01:25:39.958 stack bond state 1 -> 0.
- 01:25:42.994 local-host termination recorded.

The earlier full-snoop trial timed out after 30.002 s. This supports a
repeatable response timeout at the local SMP state machine, not a proof
of on-air delivery or deliberate rejection by the peer. The previous
inventory-only session in this log is not part of this SMP trial.

BTSnooz control unsuccessful: no BTSNOOP_LOG_SUMMARY section;
official btsnooz.py reported "No btsnooz section found". The CFA files
were 16-byte pre-session artifacts. No usable HCI capture. Two
undated skip-dumping messages cannot be attributed to this trial.
Zero explicit BT_CL markers is not proof of zero BT_CL traffic.
No raw logs, identifiers or packet data are committed.

Decision: close repeated bond and bugreport experiments on this
configuration. Preserve ANT-05A as verified diagnostics, not pairing
support. A future native transport implementation requires positive
evidence of an alternate compatible public endpoint and a legitimate
authentication/bonding handoff. Public GATT server access alone does
not supply BT_CL; a public CoC socket requires a peer-provided PSM.
No new APK, no guessed endpoints or arbitrary proprietary messages.

## ANT-06-R0 research gate

See [public-SDK feasibility decision](ANDROID_NATIVE_TRANSPORT_FEASIBILITY.md) for API 36 and cross-platform review, candidate matrix and reopening criteria. No new APK or pairing claims.

## ANT-06A — Local GATT server role control

Owner retains full fresh setup on stock Android as the primary objective.
A separate application-level Android/watchOS bridge is deferred, not a
replacement for initial pairing. Upstream HalGattServer services peer
ATT requests alongside BT_CL; the public Android GATT server can test
whether any inbound standard attribute reads reach an ordinary app.

Version 0.4.4 adds an explicit opt-in server role experiment. The probe
hosts only standard Device Information manufacturer/model read attributes,
returns truthful Android Build.MANUFACTURER/MODEL only to the selected
peer, rejects writes, does not advertise or impersonate an Apple device,
does not start bonding, and logs only request labels, counts and statuses.
Waits for service-added callback before connecting via public
BluetoothGattServer.connect(selected,false); registration timeout 10 s,
connection timeout 20 s, observation 45 s after connected. Stops on
lifecycle/manual stop. No private payload or keys. Android handles
discovery internally; a lack of application read callbacks does not prove
absence of discovery or other ATT activity. A response queued is not a
peer acknowledgment. No BT_CL or pairing transport is implemented.

Run once on a fresh setup Watch, wait for SERVER_SUMMARY, report any
unexpected prompt. If no qualifying reads arrive, do not repeat or
expand arbitrary services without new source-backed evidence. A positive
result validates reverse-direction ATT access only. Build/lint/device
testing pending. Preserve agent-local changes; do not rewrite main.

## ANT-06B — Upstream compatibility profile and connected system bond

0.4.5 keeps the ANT-06A standard DIS control and adds two explicit
experimental modes: upstream static compatibility profile, and the same
profile plus one ordinary Android system bond attempt on its live link.
Source: HalGattServer.java, upstream blob
5177fd42294c68caa2c8c38701f06a6c937b2fad. The fixture reproduces its DIS
manufacturer/model/firmware and static FE25 characteristic read response.
The FE25 characteristic advertises READ/NOTIFY and supports only the
standard CCCD enable/disable state; no unsolicited notification or
private application packet is generated. Device name, GAP/GATT system
database, controller address, keys and security policy are unchanged.
No advertising or claims of genuine Apple identity/authentication.
Only the owner-selected peer receives fixture values; other requests
are denied. No writes to application characteristics accepted.

Service registrations are serialized on callbacks, as required by the
public SDK. In the combined mode the one explicitly authorized
createBond() request occurs 5 s after the GATT server observes a
connected link, while the profile stays registered. Observation lasts
up to 70 s; the standalone profile uses 45 s. The existing bond state
observer supplies SYSTEM_BOND_SUMMARY. Neither successful CCCD nor
BOND_BONDED establishes authenticated Apple pairing. OS bonding may
continue after observation stops.

Test standard server first, compatibility-only second, and combined
mode last, each from fresh scan. No reset of configured Watch or
retries; if a system bond persists, remove only manually if the owner
chooses. Report SERVER_SUMMARY and SYSTEM_BOND_SUMMARY and any prompts.
This is a new condition, not a repeat of standalone SMP. A negative
result cannot prove absence of all ATT traffic because discovery is
handled by Android. The known uIKE/BT_CL stream still has no public
transport; do not send its frames through unrelated GATT characteristics.
Compile, lint and device validation pending. Preserve agent-local
instrumentation. No changes to main.

## ANT-06C — Companion pairing prerequisite assessment (0.4.6)

The probe adds an offline runtime check using actual shared IkeV2Codec
and X448: control/pairing SA_INIT construction, split uIKE frame decode
and local X448 agreement with synthetic key material. No radio, Watch
PIN, real device key or Apple authentication. Output is booleans only.
Run separately and export before starting scan (scan clears report).
CI runs the existing full core:test suite including offline IKEv2,
GSPM, ML-KEM, ERTM, fixed-channel routing and NetworkRelay regression
tests. These are JVM tests, not on-Watch proof.

COMPANION_ASSESSMENT hosts the existing compatibility GATT server,
opens a public GATT client to the selected peer, and inventories remote
attributes while the server is registered. No proprietary writes.
One owner-approved ordinary system bond follows successful inventory
and a 5-second delay. SDK client/server states do not prove two ACLs.
Inventory deadline 15 s, observation up to 90 s from server connection.
Both clients closed on finish. Earlier modes remain available.

Export LOCAL_CORE_CHECK separately and session SERVER_SUMMARY,
SYSTEM_BOND_SUMMARY (if attempted) and COMPANION_ASSESSMENT.
No successful GATT or system bond is interpreted as Apple authentication,
activation, IDS or readiness. Proprietary transport, authenticated PIN
exchange and legitimate system bond handoff remain missing. No BT_CL/uIKE
frames into unrelated attributes. Build, tests and device validation
pending. Preserve agent-local instrumentation.

## ANT-06C physical validation — 2026-12-08 UTC

Owner-provided sanitized summaries and stack logcat. Android 16/API 36,
Watch8,2 / watchOS 27.0.1. Agent reports local tested commit
32595b12c1925b6b993bfe3bb1cf723fbf37e282, incorporating 5bd0842
and prior local fixes. Reported core 1331/1331 and probe 37/37 tests,
lint zero issues, assembleDebug successful, APK signature and installed
artifact hash verified. These are agent-reported results for the local
revision, not a fresh build of the remote branch. On-device offline
control/pairing frame and X448 checks passed; no actual Apple auth.

| Mode | Registered services | Link duration ms | Inbound reads | CCCD writes | Final bond |
| --- | ---: | ---: | ---: | ---: | --- |
| Standard DIS | 1 | 45002 | 0 | 0 | NONE |
| Compatibility profile | 2 | 45001 | 0 | 0 | NONE |
| Companion assessment | 2 | 39145 | 0 | 0 | NONE |

Combined mode observed server and client connected and remote inventory
5 services/7 characteristics/5 descriptors, no Nano control. One
authorized ordinary bond request entered BONDING, returned to NONE in
30114 ms. No system prompt was confirmed. No new endpoint, real
authentication, activation, IDS or readiness was established. The
initial header was stale ANT-05A with version 0.4.6; after fresh scan
ANT-06C. No raw device log or identity information committed.

Controlled trial log markers:
- 03:45:30.763 local SMP Pairing Request
- 03:46:00.764 SMP_RSP_TIMEOUT (30.001 s); security level 0
- post-bond idle timer 3000 ms; local termination at 03:46:03.828.
This reproduces the earlier 30.002 and 30.003 s timeouts despite the
local GATT compatibility profile and simultaneous client/server roles.
The stack actually selected LE despite the generic transport request.
No valid HCI capture; lack of logged BT_CL does not prove absence on air.

Additional source comparison: each of the apparent CIDs 0x0052,
0x0053, 0x0054 appears immediately following
l2cu_allocate_ccb: is_dynamic=false, cid 0x0000; another 0x0055
appears during the explicit SMP fixed-channel setup. AOSP
l2cu_allocate_ccb assigns a pool-derived provisional local CID and
runs allocation adjustment before l2cu_initialize_fixed_ccb assigns
the actual fixed channel ID. The log sequence is consistent with that
implementation, not positive evidence of a negotiated dynamic CoC.
The precise OEM source is unavailable. No PSM observed. EATT count
zero in the observed client ATT send markers. Do not treat these
numbers as PSMs or infer a new stream.
Reference:
https://android.googlesource.com/platform/packages/modules/Bluetooth/+/4c1664bcb9199db8d3e6dd60bec818ecf9379760/system/stack/l2cap/l2c_utils.cc

Decision: close the current Watch GATT profile / ordinary bond
experiment. A positive control using a separate consenting test
peer and a neutral standard GATT service can validate inbound callback
instrumentation if needed, but is not evidence for Apple bootstrap and
is not an additional dependency of the proposed production system.
The next high-information research is a source-backed comparison
with a successful modern Strategy 4 setup on already-supported
hardware, restricted to sanitized transport metadata and legitimate
authentication order. Public CoC needs a real peer-compatible PSM
disclosure mechanism. No arbitrary service messages, blind PSM
search, repeated SMP trial, credential extraction or security-policy
change. No new APK until positive endpoint evidence warrants it.
Keep application-level bridge alternative separate.


## ANT-08A — Android Watch association assessment (0.4.7)

A narrow CDM control, distinct from ANT-06C's GATT compatibility and
ordinary bonding. After a fresh scan, select only the owned Watch and
choose "Assess Android Watch association". The application stops its
existing Bluetooth operation and requests the documented WATCH profile
with an exact selected-device BLE scan filter. Android owns the chooser
and consent. The requested association may persist and the system
profile can grant additional permissions. No contacts, notifications,
health data, Bluetooth bond request, system-data sync, generic profile
connection, private protocol or OOB operations are performed by this
probe. The address and association ID are not exported. A rotating peer
address or chooser failure is inconclusive.

Compare ASSOCIATION_CAPABILITIES BEFORE/AFTER (owned association count,
Watch profile count and relevant Bluetooth permission booleans).
ASSOCIATION_SUMMARY records selected peer match, role and system bond
state; only the real onAssociationCreated callback is positive evidence
of the app association. It is not authenticated Apple pairing. The
120-second deadline stops observation, not the OS request. After a
normal app restart, "Inspect saved Companion associations" reports
the current counts without connecting or reading personal data. Remove
the probe association via system settings if no longer desired.

The Android API documentation permits some management of supported
already-bonded profiles by associated apps; this does not establish
access to arbitrary fixed CID or custom OOB data. No repeated bond
attempt is prescribed. Existing tests remain; no production backend
change. Build/lint/physical association result pending.
References:
https://developer.android.com/develop/connectivity/bluetooth/companion-device-pairing
https://developer.android.com/reference/android/companion/AssociationRequest
https://developer.android.com/reference/android/companion/CompanionDeviceManager
https://developer.android.com/reference/android/bluetooth/BluetoothDevice


## ANT-08A physical result — 2026-12-08, OPPO Reno12 Pro

Owner-provided sanitized diagnostic output, probe 0.4.7 / ANT-08A,
Android 16 API 36; reference handset CPH2629, ColorOS 16
CPH2629_16.0.5.1310(EX01), as reported separately by owner.
Extended scan observed connectable Strategy 4 Watch8,2 / watchOS
27.0.1, RSSI -47 dBm. The system chooser was invoked and
onAssociationCreated reported ASSOCIATION_OBSERVED, peerMatched=true,
watchProfile=true, elapsedMs=13068.

| Observation | Before | After | Persistence check |
| --- | --- | --- | --- |
| Owned associations | 1 | 2 | 2 |
| WATCH profiles | 1 | 2 | 2 |
| BLUETOOTH_CONNECT | true | true | true |
| BLUETOOTH_SCAN | true | true | true |
| BLUETOOTH_PRIVILEGED | false | false | false |

System bond state was BOND_NONE (10) at the completion callback.
The probe did not request a bond. Bootstrap remained UNVERIFIED;
Apple pairing NOT_TESTED; watchReady=false. This confirms CDM
association with the selected peer, not Apple authentication or
native transport. No change in the three measured permission flags.
Other role effects were not measured. The baseline was not a clean
zero-association state; the counts cannot establish whether the two
entries refer to the same physical watch. Persistence was observed
at a subsequent inspection; the supplied output does not establish
whether a phone reboot occurred. No current build report was supplied,
so the exact installed revision and ANT-09A test results are unverified.

Decision: close the CDM feasibility experiment as a successful
association control, not a resolution of the bootstrap or authenticated
bond gates. Do not accumulate more associations or repeat the same
test. Keep CDM as optional lifecycle metadata. No new pairing APK
until evidence establishes a peer-compatible transport supported by
the public SDK, and an authorized authentication path. Existing
supported controller paths remain unchanged.


## ANT-09B — local secure LE CoC allocation control

A separate explicitly selected local SDK control, not a Watch transport.
"Check local LE CoC allocation" stops existing probe operations, calls
BluetoothAdapter.listenUsingL2capChannel() off the UI thread, checks
the returned dynamic PSM range, and closes the socket immediately.
No accept, outbound connection, advertisement, payload or bond request.
No PSM value, remote identifiers or error text exported. Success is
LOCAL_COC_SUMMARY result=ALLOCATED_AND_CLOSED. Permission denial,
Bluetooth unavailable, allocation/close failure and unexpected PSM
are distinct observations. No additional permissions, no version bump;
the separate ANT-09B marker identifies this control.

Success establishes local allocation only, not a usable remote endpoint,
bidirectional transport, peer authentication, or Apple Watch pairing.
A neutral consenting peer is required for subsequent end-to-end testing,
and actual Watch endpoint evidence is still required independently.
Build and physical validation pending. Existing ANT-08A hardware
result and ANT-09A offline model remain unchanged.

References:
https://developer.android.com/reference/android/bluetooth/BluetoothAdapter
https://developer.android.com/reference/android/bluetooth/BluetoothServerSocket
https://developer.android.com/reference/android/bluetooth/BluetoothDevice


## ANT-08A follow-up — post-association GATT inventory, 2026-12-08

Owner-provided redacted report, Android 16/API 36, probe 0.4.7,
reference OPPO CPH2629, Watch8,2/watchOS 27.0.1, Strategy 4.
Fresh extended scan, RSSI -36 dBm, one connectable candidate.
INVENTORY_ONLY connected with BOND_NONE (10), no explicit bond request.
Inventory complete (truncated=false): 5 services, 7 characteristics,
5 descriptors. Standard GAP/GATT/DIS and the same two proprietary
service/characteristic pairs as before association; no Nano service,
Nano control or advertised Nano writable attribute. No attribute
value read/write. Clean stop. No newly exposed endpoint observed.

The post-CDM inventory matches the previous observed topology. This
is evidence against CDM alone changing the exposed GATT service set
in this trial, not proof of absence of all possible transports or
protected services. No new Apple authentication or pairing evidence.
Do not repeat association, inventory or ordinary bond without a new
testable hypothesis. Local CoC allocation control remains untested;
it establishes only local SDK capability, not Watch compatibility.

Build evidence supplied separately: owner-provided BUILD_REPORT for
local merge 2553e61d5f56f93d0cb1b492f19d32f6f91ac287, parents
32595b12c1925b6b993bfe3bb1cf723fbf37e282 and
1cffc2e2045508c8284061452712c52d20413185. Reported core 1331/1331,
probe 41/41 (including all four coordinator tests), lint zero issues,
assembleDebug succeeded. Local revision not pushed, installed APK
hash not independently verified. These results do not cover ANT-09B.


## ANT-09B physical result — 2026-12-08

Owner-provided redacted diagnostic output, probe 0.4.7, Android 16
API 36, reference OPPO Reno12 Pro CPH2629. Two separate local
allocation controls returned ALLOCATED_AND_CLOSED, allocated=true,
peerConnection=NOT_TESTED, appleBootstrap=UNVERIFIED, watchReady=false.
This establishes reproducible local secure LE CoC server socket
allocation and closure via public Android APIs on the reference handset.
No remote peer connection, data transfer, authentication, or pairing
was tested. Exact installed revision and build report for ANT-09B
were not independently verified.

Next optional control: a consenting separate standard BLE peer with
a documented LE CoC test endpoint, for bidirectional test traffic
only. Not a production hardware dependency or evidence of Apple
compatibility. No new Watch-side experiment justified by local
allocation alone.


## ANT-09C — secure LE CoC neutral peer control

Use two consenting Android phones with this same diagnostic APK. Pair
the phones normally in Android Settings first. No bond requests by
the test. The peer selector accepts only already-bonded devices
classified by Android as PHONE; some phones may not appear and this
is an inconclusive control, not a reason to bypass the filter.

On both phones open "Open LE CoC peer control (two phones)", load
bonded test phones, select the other test phone. Start server on one;
enter its locally displayed dynamic PSM and ephemeral test code on
the other and start client. Keep both screens open. The server verifies
the selected remote peer before exchanging synthetic frames. Two
separate secure connections, no retry after failure. Three frame sizes
16/257/4096, chunked writes and exact-length reads, challenges and
echo verification in each direction, completion marker, socket
cleanup. 90-second total foreground deadline, accept deadline 60s,
cancel closes resources; stale UI callbacks ignored. No application
payload from Watch, Apple protocol, advertising, added permissions,
or private APIs. No PSM, test code, Bluetooth names or addresses in
the exported report. Temporary code is only test-session correlation,
not Apple authentication.

Collect COC_PEER_SUMMARY from both devices. Success requires
TWO_ROUNDS_VERIFIED, completedRounds=2 on both. Byte count is synthetic
payload only; not a measurement of on-air packet fragmentation.
Failure stage and round count aid diagnosis. Device class and address
presentation can differ across stacks; neutral failure is not proof
of Apple compatibility or incompatibility. No claim of Apple readiness.
No version bump; ANT-09C identifies the new control. Four JVM codec
tests added. Build and physical validation pending.


## ANT-10A — bounded dynamic GATT topology observation

Adds "Observe GATT service changes — 60 seconds" on a freshly selected
owned Watch. Reuses public BLE/GATT discovery, records baseline topology,
holds the link for 60 seconds after baseline, observes public
onServiceChanged callbacks, and requests one scheduled rediscovery at
30 seconds plus event-driven rediscovery (maximum four requests total).
One discovery in flight, 12-second per-request timeout, bounded overall
deadline; failures and disconnect stop the observation. No hidden cache
refresh, attribute value reads/writes, proprietary messages or bond request.
No new permissions or external test phone. The existing APK version is
unchanged; ANT-10A is the new diagnostic marker.

GattInventoryDiff compares sorted service/characteristic/descriptor
parent paths and property flags, including multiplicity. Truncated
inventories are inconclusive; identical UUID instances with different
metadata can have topology ambiguity. The result is a comparison of
SDK-reported metadata, not on-air proof of service availability.
DYNAMIC_SNAPSHOT and DYNAMIC_SUMMARY report callback counts, discovery
requests, changed/inconclusive snapshots and pending/unprocessed changes.
No callbacks or unchanged topology does not prove that protected or
other states cannot expose different services. A changed snapshot is not
evidence of a pairing endpoint. No automatic endpoint selection or
connection to proprietary transports. Build and five new JVM tests pending.

Public API reference:
https://developer.android.com/reference/android/bluetooth/BluetoothGattCallback#onServiceChanged(android.bluetooth.BluetoothGatt)
