# Stock Android session architecture — proposal (ANT-09 design)

Status: partial offline implementation; production transport not implemented. Target: fresh setup and native services
on a locked, unrooted Android handset using its integrated controller,
without iPhone or external controller in production. Preserve user consent,
peer authentication and platform security boundaries.

## Reference handset

Owner-reported read-only getprop results: CPH2629 / OP5AE1L1,
Android 16 (SDK 36), ColorOS V16.0.0, firmware
CPH2629_16.0.5.1310(EX01), security patch 2026-11-01,
SoC and board MT6878/mt6878. OPPO confirms Bluetooth 5.4 for CPH2629.
Do not infer a Bluetooth controller part number from the SoC property.
Do not require Android 17 APIs. This is a test baseline, not a model allowlist.

## Preserve existing boundaries

- Flutter BridgeTransport and WatchBridgeService: existing commands,
  observations and feature availability. Existing root/USB/desktop paths
  stay unchanged.
- NativeWatchTransport in native-transport-probe: diagnostic-only;
  keep its separate reporting contract. ANT-08A remains pending physical
  validation. CDM association is not a bond or Apple pairing.
- Existing protocol-runtime and core: reuse tested protocol logic only
  after a compatible authenticated channel exists. Do not feed synthetic
  HCI events to the real runtime or represent simulated readiness as physical.

## Proposed logical components (not yet implemented)

1. StockSessionCoordinator: owns one serialized session, cancellation,
   timeout and epoch; publishes observations and feature-specific support.
2. CapabilityResolver: distinguishes API availability, peer compatibility,
   OS authorization and verified runtime outcome. Reports unknown separately
   from unsupported. No permission or endpoint inferred from device model.
3. AndroidLinkProvider: public BLE discovery, GATT inventory, and documented
   CoC only when a peer-supported PSM is established. CDM consent and
   presence are orthogonal to transport capability.
4. PairingTransportProvider: must return an actual peer-compatible,
   bidirectional authenticated-protocol transport or explicit unavailable.
   No stock implementation established.
5. SystemBondProvider: system-owned authenticated association compatible
   with the selected peer, with no private key export or auth bypass.
   Existing ordinary bond attempts time out; no stock compatible provider
   established.
6. OperationalTransportProvider: actual normal link, activation and IDS
   exchange; must establish encrypted reconnect to the same peer.
   No stock implementation established.
7. NativeFeatureGateway: feature operations routed to verified native
   services only; unverified features return unsupported/unavailable.
   Reuse Flutter observations; no fabricated receipts.

Provider contracts are semantic responsibilities, not claims that Android
has these operations. Providers may be implemented by the existing authorized
controller backend or a future documented interoperable platform interface.
A stock APK cannot manufacture a missing capability by composition.

## State and invariants

DISCOVERED -> LINK_OBSERVED -> BOOTSTRAP_VERIFIED ->
PEER_AUTHENTICATED -> SYSTEM_BOND_VERIFIED -> NORMAL_LINK_VERIFIED ->
SETUP_VERIFIED -> OPERATIONAL.

CDM_ASSOCIATED is independent metadata, not a transition to authenticated.
This is a coarse acceptance model, not an instruction to reorder the original
protocol. Original protocol ordering and durable state handling remain intact.
All transport failures/cancellation invalidate live readiness and pending
receipts; stale callbacks cannot restore it. Reconnect verifies the same
authenticated peer before publishing operational features. A mock session
can only publish a test result, never physical watch readiness.

## Incremental validation

A. Run existing ANT-08A on reference firmware; collect only redacted
   ASSOCIATION_CAPABILITIES BEFORE/AFTER and ASSOCIATION_SUMMARY plus
   restart inspection. No repeated bond trial. Treat chooser failure or
   rotating address as inconclusive.
B. Optional independent positive control: consenting standard BLE test
   peripheral with documented GATT and dynamically disclosed CoC endpoint,
   using Android public APIs. Verify stream ownership, timeout, teardown,
   loss and reconnection. Test hardware is not a production dependency.
   This validates SDK plumbing, not Apple compatibility.
C. Offline coordinator tests: no endpoint, declined consent, stale
   callbacks, timeout, authentication failure, loss after setup,
   reconnect mismatch and unsupported feature response.
D. Physical Watch gates: require source-backed peer-compatible endpoint
   and supported OS authentication path before implementing or running
   actual pairing. Require normal-link and native feature evidence before
   promoting the stock backend to production.

No arbitrary PSM search, private API/permission bypass, firmware changes,
or activation bypass. No new pairing APK justified until the two independent
transport and authentication blockers have a supported path; a neutral
transport test and offline coordinator may proceed independently.
Do not claim universal compatibility from one handset or from CDM.

## Sources

- https://www.oppo.com/it/smartphones/series-reno/reno12-pro/specs/
- https://developer.android.com/reference/android/bluetooth/BluetoothDevice
- https://developer.android.com/reference/android/bluetooth/BluetoothSocketSettings.Builder
- https://developer.android.com/reference/android/Manifest.permission#BLUETOOTH_PRIVILEGED
- https://developer.android.com/develop/connectivity/bluetooth/companion-device-pairing
- ANDROID_NATIVE_TRANSPORT_PROBE.md (ANT-06C and ANT-08A)
- ANDROID_NATIVE_TRANSPORT_FEASIBILITY.md (ANT-07)
- apple-watch-companion/lib/services/bridge_transport.dart
- apple-watch-bridge/native-transport-probe/src/main/java/dev/applewatchandroid/bridge/NativeWatchTransport.java

## ANT-09A — offline acceptance model

Added StockCapabilityResolver and StockSessionCoordinator to the diagnostic
module, with four JUnit tests. Distinguishes API, authorization, peer and
runtime evidence, blocks out-of-order acceptance, invalidates epochs on
stop. MODEL_COMPLETE is strictly an offline result; the classes do not
perform pairing, expose a physical readiness flag, or change radio behavior.
No APK version bump or production integration. Android SDK 36 socket settings
still require a peer-provided dynamic LE PSM (128–255); no alternative Watch
endpoint was found. ANT-08A physical validation remains outstanding.
