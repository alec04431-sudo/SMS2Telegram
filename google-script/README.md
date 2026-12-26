# Google Apps Script bridge — per-device approval

This version no longer uses APP_SHARED_SECRET in the Android app.

## Script Properties

Keep only these two properties:
- `BOT_TOKEN`: Telegram bot token.
- `TELEGRAM_CHAT_ID`: your private Telegram chat ID (the bot must have been started by you).

Remove the old `APP_SHARED_SECRET` property after the new version is deployed. Never put the bot token or chat ID in the APK or GitHub.

## Deploy the new script

1. Replace the contents of `Code.gs` with this repository version and save.
2. Choose **Deploy → Manage deployments → Edit** (pencil).
3. For Version choose **New version**, then click **Deploy**.
4. Keep the existing web-app URL. Access should remain **Anyone**, execute as **Me**.

## How device pairing works

1. The app creates a random installation ID and requests access.
2. The Apps Script sends an approval link to the configured Telegram private chat.
3. You open that link only if you recognize the device.
4. The app polls for approval and receives a unique key for that installation.
5. SMS and KONTUR requests use that device key. The shared app secret is not entered or embedded.

The approval URL is a bearer approval link. Keep it private; do not forward it. To revoke a device, remove its `DEVICE_<device-id>` property in Script Properties.

## Attachments

Up to 10 image/PDF files; 9 MiB per file and 20 MiB combined. Apps Script and Telegram limits still apply.