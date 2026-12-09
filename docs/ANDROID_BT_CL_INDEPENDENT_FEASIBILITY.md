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
