# AboAdam App Store

A central Android app catalog and update center for the AboAdam application family.

## Product goals

- Show every AboAdam app in one catalog, whether installed or not.
- Detect installed apps by exact Android package name.
- Show installed version, available version, release notes, and update size.
- Install apps that are not present on the device.
- Update one app or queue updates for all eligible apps.
- Prefer a verified delta update when an exact compatible base is available; otherwise fall back to the complete APK.
- Verify package identity, APK hashes, and signing-certificate continuity before handing an APK to Android's package installer.
- Preserve each existing app's package ID, signing identity, user data, and independent release history.

## Android installation model

For ordinary Android installations, Android's package installer displays the required user confirmation. Silent installation is not assumed and would require device-owner, system, or other privileged deployment.

## Repository status

Initial project specification and catalog scaffold. The Android client, signed release catalog, and update engine are not yet implemented.

## Planned milestones

1. Define the app catalog and release-manifest schema.
2. Inspect each existing AboAdam repository to record its real package ID and signing-certificate fingerprint.
3. Build the Android store shell: catalog, app details, installed state, and update queue.
4. Implement full-APK installation and verification.
5. Integrate the AOD1 delta engine only after its generator and patcher pass reconstruction, corruption, base-hash, and signature tests.
6. Add CI builds and publish signed release metadata.

## Safety rules

- Never install an APK whose package name differs from the catalog entry.
- Never apply a delta unless the installed base version and SHA-256 match exactly.
- Never accept a reconstructed APK unless its target SHA-256 and signing identity validate.
- Fall back to the full APK when a delta is unavailable, incompatible, or larger than the configured threshold.
- Do not modify the existing Share, Cast, Receiver, VPN, or Router app package IDs.

## App repositories

- [AboAdam Share](https://github.com/mohamedezzat19/AboAdam-share)
- [AboAdam Cast](https://github.com/mohamedezzat19/AboEzzat-Cast)
- [AboAdam Receiver](https://github.com/mohamedezzat19/AboEzzat-Receiver)
- [AboAdam VPN](https://github.com/mohamedezzat19/AboEzzat-VPN)
- [AboAdam Router](https://github.com/mohamedezzat19/AboAdam-Router)
