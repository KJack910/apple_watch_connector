# ANT-14 — BT_CL-independent feasibility decision

Status: BLOCKED_COMPATIBLE_AUTHORIZED_CHANNEL. Research audit, not a production backend. Target: OPPO Android 16/API 36, locked/unrooted, integrated Bluetooth only; Watch8,2/watchOS 27.0.1 currently paired to the rooted reference phone. Preserve the existing pairing and device authorization.

## Evidence and dependency boundaries

- Repository README documents the Strategy 4 bootstrap and subsequent normal link; both use the existing controller transport. The no-root USB guide retains the external controller for reconnect, not only initial pairing.
- ANT-06/07/09: GATT controls and public LE CoC availability do not establish a Watch-compatible bootstrap; fixed CID access and raw HCI are not exposed by the reviewed public SDK. CDM consent does not establish Apple pairing.
- ANT-12: owner-reported nine local controls and five synthetic protected datagram scenarios passed. No remote transport, tunnel-mode construction, or peer authentication was demonstrated.
- ANT-13: port 500 bind failed; port 4500 bind passed; no selected-source datagrams observed. This is inconclusive because the Watch is paired to another phone and the endpoint hypothesis is unverified.
- Apple Platform Security (published 2026-01-28) describes secure IKEv2 pairing on modern watchOS/iOS, persistent authenticated session keys and Bluetooth/Wi-Fi/cellular as distinct link layers. It does not expose a third-party Android pairing endpoint.
- WatchWitch demonstrates Wi-Fi interoperability under a different privileged setup, not the current stock constraints.

## Decisions

1. Fresh setup and post-pairing autonomy are distinct; neither is demonstrated for stock integrated Bluetooth. Existing rooted pairing is not authorization for the OPPO.
2. Do not equate PSM and fixed CID, local IPsec and remote peer trust, or app-defined protocols and native companion services.
3. No new APK justified until there is evidence of a compatible authorized peer endpoint or a supported handoff/association mechanism. Do not guess endpoints or change existing pair identity.
4. An independent watchOS application using public APIs could establish a separate owner-authorized app-to-app channel, but is a reduced-scope product, not native companion parity. It requires installation on Watch (not a firmware modification).
5. Android vendor/platform cooperation is a legitimate route to request a narrow, consent-based accessory interoperability API, rather than privileged raw controller access. Apple cooperation may independently be necessary for a documented companion authorization path. EU DMA request channels are an opportunity to ask, not evidence that either vendor is required to provide this particular API. Existing iOS interoperability measures for third-party accessories do not automatically apply to Apple Watch as an accessory to Android.

## Next evidence gate

Request an upstream maintainer review of whether a supported, owner-authorized stock companion association or reconnect path exists independent of the raw-controller backend. Ask platform providers about documented consent-based accessory transport interfaces; no request for unrestricted controller privileges. Proceed to provider integration only when the endpoint and authorization contract are established. Keep original pair intact. If neither condition can be satisfied, record the strict APK-only objective as currently blocked, not universally proven impossible.

## Sources

- Repository README, docs/NO_ROOT_USB.md, docs/ANDROID_NATIVE_TRANSPORT_FEASIBILITY.md, docs/ANDROID_STOCK_SESSION_ARCHITECTURE.md, docs/ANDROID_STOCK_OPERATIONAL_IP_VALIDATION.md.
- https://developer.android.com/reference/android/bluetooth/BluetoothSocketSettings.Builder
- https://developer.android.com/reference/android/bluetooth/BluetoothDevice
- https://support.apple.com/en-nz/guide/security/secc7d85209d/web
- https://developer.apple.com/documentation/technotes/tn3135-low-level-networking-on-watchos
- https://developer.apple.com/documentation/watchos-apps/keeping-your-watchos-app-s-content-up-to-date
- https://github.com/seemoo-lab/watchwitch
- https://developer.android.com/dma-interop-request
- https://eur-lex.europa.eu/legal-content/EN/TXT/?uri=CELEX%3A52025DMA100203


## ANT-15 — public evidence review (2026-12-10)

- Android BluetoothSocketSettings.Builder documentation (updated 2026-08-03) exposes LE sockets by dynamic PSM, not arbitrary fixed CID. Bluetooth SIG L2CAP specifications distinguish service multiplexers and channel identifiers. No documented public fixed-channel adapter was identified.
- Apple Platform Security documents authenticated pairing for watchOS 26+ with iOS 26+ and independently protected Bluetooth, Wi-Fi and cellular links. A transport is not an authorization mechanism.
- WatchWitch (PoPETs 2025, sections 5.2 and 5.4) relies on privileged reference setup, occasional reference phone discovery and rooted Android tunnel networking. The ANT-12 transport-mode loopback result does not resolve its tunnel-mode or authorization limitations. ANT-13 did not test a known authorized destination.
- Newly reviewed practical alternative: Merge Watch publicly describes its Android app as BLE peripheral and its watchOS app as BLE central, plus optional encrypted relay/push. Its App Store listing advertises notifications and other features. This is vendor-reported functionality, not an independent hardware test or native pairing replacement.
- Apple WWDC21/22 and WatchKit documentation explicitly support an app connecting to a BLE peripheral and receiving characteristic updates in supported background circumstances. Independent watchOS apps can be installed from the Watch App Store when the device is configured and installation is available; availability on the existing unofficial pair is unverified. HealthKit requires explicit authorization per supported data type. Standard HTTPS/URLSession is an alternative; low-level networking has restrictions. WatchConnectivity is for paired iOS/watchOS apps, not a generic Android bridge.

Decision: keep strict native companion objective BLOCKED_COMPATIBLE_AUTHORIZED_CHANNEL. No new strict-path APK justified. Optional separate public-SDK app-to-app proof of concept (Android peripheral + independent watchOS central, own application identity, explicit owner consent, synthetic counter/readback, background and restart tests) is technically grounded but relaxes the APK-only constraint. It does not replace native pairing or prove native services, and deployment on the current Watch is not yet demonstrated. No product implementation or installation performed in this review.

Sources:
- https://developer.android.com/reference/android/bluetooth/BluetoothSocketSettings.Builder
- https://www.bluetooth.com/wp-content/uploads/Files/Specification/HTML/Core-62/out/en/host/logical-link-control-and-adaptation-protocol-specification.html
- https://support.apple.com/en-au/guide/security/secc7d85209d/web
- https://www.petsymposium.org/popets/2025/popets-2025-0121.pdf
- https://www.merge.watch/terms_of_service.html
- https://apps.apple.com/it/app/merge-watch-to-smartphone/id6755054765
- https://developer.apple.com/videos/play/wwdc2021/10005/
- https://developer.apple.com/videos/play/wwdc2022/10135/
- https://developer.apple.com/documentation/watchkit/interacting-with-bluetooth-peripherals-during-background-app-refresh
- https://developer.apple.com/documentation/watchos-apps/creating-independent-watchos-apps
- https://developer.apple.com/documentation/Xcode/configuring-healthkit-access
- https://developer.apple.com/documentation/watchos-apps/keeping-your-watchos-app-s-content-up-to-date
- https://developer.apple.com/documentation/technotes/tn3135-low-level-networking-on-watchos
