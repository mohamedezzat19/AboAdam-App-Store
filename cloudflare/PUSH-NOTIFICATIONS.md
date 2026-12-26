# AboAdam instant release notifications

A separate Cloudflare Worker named `aboadam-push`. It does not replace or modify `aboadam-activation` or the Downloader update gateway.

## Function
- Checks the latest published GitHub Release for all Android apps in the Store catalog once per minute.
- Stores each repository's last seen release ID in Cloudflare KV to prevent duplicates.
- Sends FCM data messages to topic `aboadam-store-updates`.
- The Store notification identifies the app and version and opens the matching update flow.

## Cloudflare setup
1. Create a KV namespace named `ABOADAM_PUSH_STATE` and bind it as `PUSH_STATE`.
2. Deploy `aboadam-push.js` as a new Worker called `aboadam-push`.
3. Add Worker secrets:
   - `GH_TOKEN`: GitHub read access to releases in the listed repositories.
   - `FIREBASE_SERVICE_ACCOUNT_JSON`: the Firebase service-account JSON. Keep it only in Cloudflare secrets.
   - `SCAN_SECRET`: a long random value protecting manual scans.
4. Add a one-minute Cron Trigger (`* * * * *`).
5. Check `GET /health`. The first scheduled scan records the current releases as a baseline; only releases published afterward send notifications.

## Android Firebase configuration
The Store must be registered in the same Firebase project with Android package `com.aboadam.appstore`. Copy the four client values from that Android app into `app/src/main/res/values/fcm_config.xml`: `fcm_api_key`, `fcm_app_id`, `fcm_project_id`, and `fcm_sender_id`. The app subscribes automatically to topic `aboadam-store-updates` at startup. The Firebase service-account JSON is server-side only and must never be placed in the APK or GitHub source.

## Important
FCM is the Android delivery transport; Cloudflare is the watcher and sender. A Cloudflare Worker by itself cannot wake an Android app. Delivery also depends on notification permission, network, Google Play services and Android battery policies. The existing periodic WorkManager check remains a fallback.
