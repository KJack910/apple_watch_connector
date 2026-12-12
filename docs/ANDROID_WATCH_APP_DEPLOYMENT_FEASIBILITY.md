# ANT-16 — Independent watchOS app deployment feasibility (2026-12-12)

## Target and scope

Owner-reported Watch8,2 / watchOS 27.0.1 is already paired and activated via rooted reference Android. OPPO CPH2629 is stock Android 16/API 36. Preserve existing pair. Goal: install a developer-owned signed watch-only application using a supported authorization workflow and then independently validate local app-to-app communication with the OPPO. This is not native Apple companion parity, and not a fresh pairing replacement.

## New public evidence: Xcode 27 Device Hub

Apple Xcode 27 release notes explicitly document network pairing for watchOS 27 and later via Device Hub > Add > Pair Nearby Device. WWDC26 watchOS Group Lab (around 19–22 minutes) confirms direct Mac-to-Watch network communication rather than proxying via iPhone. A current documentation variant explicitly says the companion iPhone need not be present when pairing a watchOS device. Another indexed documentation variant still requires initial companion iPhone pairing and Developer Mode on both devices. These are not equivalent to a guarantee of working with an unofficial Android system pair. A developer forum report describes initiating Device Hub nearby pairing before Developer Mode becomes visible and then completing the consent flow on Watch; that report uses a conventional iPhone pair and does not prove our configuration.

Xcode 27 requires Apple silicon Mac and macOS Tahoe 26.6 or later. Signed development deployment can use a Personal Team in general, subject to eligibility and seven-day provisioning expiry; applicability to this Watch must be tested. Ad Hoc is a paid Developer Program workflow with registered devices and valid provisioning; not a persistent free installer. Alternative EU marketplace packages explicitly exclude watch apps. Watch MDM requires conventional supervised iPhone enrollment and is unsuitable for preserving this existing pair. No documented Android-based signed app installer identified in prior repository README and indexed searches; this is not an exhaustive code audit.

## Physical acceptance sequence

1. Confirm baseline Watch functionality via existing rooted companion. Keep original pair and do not reset or replace it.
2. On compatible Mac with Xcode 27 and watchOS SDK, use a trusted shared Wi-Fi network permitting peer communication. Keep watch unlocked and charged. Open Xcode > Open Developer Tool > Device Hub > Add > Pair Nearby Device, choose Apple Watch. Use only visible user-approved system prompts. If Developer Mode is offered, enable it only with owner's explicit consent; it requires reboot and on-device confirmation. If the flow requires an iPhone or erasing/re-pairing the Watch, stop.
3. Record discovery, Developer Mode availability, developer trust pairing and run destination separately. No secrets, addresses, identifiers or raw logs required.
4. Only if device is available, create a watch-only SwiftUI target, choose own developer team/automatic signing and run a minimal visible build marker. Verify actual launch on Watch, not simulator. No need for third-party subscription or App Store publication for this developer test.
5. Turn off rooted reference and close/disconnect Xcode, verify installed test app launch, then reboot Watch and check again. Restore original connectivity and verify original companion still works.
6. Only after deploy/launch/persistence gate, implement independent BLE central/peripheral test with app-specific service and explicit app-level peer authorization, then feature permissions and background/reconnect tests. Do not equate development trust with native IDS authorization. Record provisioning expiration separately from runtime autonomy.

## Result state

XCODE27_DIRECT_WATCH_PAIRING_DOCUMENTED = YES
UNOFFICIAL_PAIR_DEVICE_HUB_COMPATIBILITY = UNKNOWN
DEVELOPER_MODE = UNTESTED
SIGNED_APP_INSTALL = UNTESTED
INDEPENDENT_APP_LAUNCH = UNTESTED
NATIVE_STOCK_COMPANION = BLOCKED_COMPATIBLE_AUTHORIZED_CHANNEL

No device tests or new APK in this milestone. No permission/identity bypass, signing bypass, or private install protocol implementation.

## Sources

- https://developer.apple.com/documentation/xcode-release-notes/xcode-27-release-notes
- https://developer.apple.com/documentation/Xcode/managing-your-simulated-and-physical-devices-in-device-hub?changes=la_7_9&language=objc
- https://developer.apple.com/documentation/xcode/pairing-your-devices-with-your-mac
- https://developer.apple.com/videos/play/wwdc2026/8014/
- https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device
- https://developer.apple.com/forums/thread/829704
- https://developer.apple.com/help/account/basics/about-your-developer-account
- https://developer.apple.com/help/account/devices/devices-overview
- https://developer.apple.com/xcode/system-requirements/
- https://developer.apple.com/documentation/marketplacekit/distributing-your-app-on-an-alternative-marketplace?changes=_3
- https://support.apple.com/en-gb/guide/deployment/dep04f0c5414/web
- https://developer.apple.com/documentation/watchos-apps/creating-independent-watchos-apps/
