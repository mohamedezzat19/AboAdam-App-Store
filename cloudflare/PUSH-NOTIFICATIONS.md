# AboAdam instant release notifications

A separate Cloudflare Worker named `aboadam-push`. It does not replace or modify `aboadam-activation` or the Downloader update gateway.

## Function
- Checks the latest published GitHub Release for all Android apps in the Store catalog once per minute.
- Stores each repository's last seen release ID in Cloudflare KV to prevent duplicates.
- Sends high-priority FCM data messages to topic `aboadam-store-updates`.
- The Store notification identifies the app and version and opens the matching update flow.
- Saves the latest scan outcome and FCM response metadata in KV so diagnostics remain available even when Cloudflare's free Observability log allowance is exhausted.

## Cloudflare setup
1. Create a KV namespace and bind it as `PUSH_STATE`.
2. Deploy `aboadam-push.js` as a Worker called `aboadam-push`.
3. Add Worker secrets:
   - `GH_TOKEN`: GitHub read access to releases in the listed repositories.
   - `FIREBASE_SERVICE_ACCOUNT_JSON`: the Firebase service-account JSON. Keep it only in Cloudflare secrets.
   - `SCAN_SECRET`: a long random value protecting manual scans.
4. Add a one-minute Cron Trigger (`* * * * *`).
5. Check `GET /health` for service availability and `GET /status` for the latest scan, per-app result, release version, FCM message name, and any sanitized error. The status endpoint never returns secrets.
6. On the first scan, other apps are recorded as a baseline. The App Store itself sends one initial test notification if it has no saved baseline yet. Subsequent new stable releases send one notification each. If the initial test was sent before a device subscribed, publish a new Store release after confirming subscription; the Worker intentionally does not resend an already-processed release. The `/status` app entry will show `unchanged` when the current release was already processed; `notified: 0` means that scan did not submit any FCM messages. To test a subscribed device after that point, publish a fresh Store release and verify that the App Store entry changes to `notification_sent` with an `fcm_message_name`.

## Android Firebase configuration
The Store must be registered in the same Firebase project with Android package `com.aboadam.appstore`. Copy the four client values from that Android app into `app/src/main/res/values/fcm_config.xml`: `fcm_api_key`, `fcm_app_id`, `fcm_project_id`, and `fcm_sender_id`. The app subscribes to topic `aboadam-store-updates` at startup and when its FCM token is refreshed. Subscription success or failure is recorded locally.

In the app, open **Settings → تشخيص إشعارات المتجر** to see whether topic subscription succeeded, whether an FCM message reached the device, and why a notification may have been suppressed. The diagnostic view also lets the app retry topic subscription.

## Important
FCM is the Android delivery transport; Cloudflare is the watcher and sender. A Cloudflare Worker by itself cannot wake an Android app. Delivery also depends on network access, Google Play services, notification permission, the app's notification channel, and Android battery policies. The old periodic WorkManager polling is disabled; release alerts use FCM.
