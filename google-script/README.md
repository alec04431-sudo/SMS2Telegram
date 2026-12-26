# Google Apps Script bridge

This project receives SMS and KONTUR applications from the Android app and forwards both to one Telegram chat.

## 1. Configure Script Properties

In Apps Script open Project Settings -> Script Properties and add:

| Property | Value |
|---|---|
| BOT_TOKEN | Your Telegram bot token |
| TELEGRAM_CHAT_ID | The destination private chat ID |

Do not put the bot token or chat ID in the Android app or commit them to GitHub. Keep them private in Script Properties.

## 2. Deploy the script

Replace Code.gs with the code in this folder, save, then Deploy -> New deployment -> Web app:
- Execute as: Me
- Who has access: Anyone

Copy the deployed URL ending in /exec and place it in the app's built-in `default_apps_script_url` resource when changing servers. The existing app build already contains the current endpoint.

## 3. Automatic device registration

On the first connection, the Android app sends a random installation ID. The script creates a unique random device key, stores only its SHA-256 hash in a `DEVICE_KEY_<device-id>` Script Property, and returns the key to that installation. The app saves the key locally. SMS, test messages and KONTUR submissions use that device key; users never enter `APP_SHARED_SECRET`.

The script allows up to 300 registered devices and 20 new registrations per UTC day. These limits reduce accidental or automated enrollment but do not authenticate users or fully prevent abuse because the registration endpoint is public. For distribution beyond a trusted group, add an invitation/approval mechanism or authenticated sign-in. To revoke a device, remove its `DEVICE_KEY_<device-id>` property in Script Properties. Existing installations with the old shared-secret build must update to the new APK and register again.

## 4. Supported requests and attachment limits

- SMS messages and test messages are sent through this endpoint.
- KONTUR applications support up to 10 image/PDF attachments.
- Each attachment is limited to 9 MiB; combined raw attachments are limited to 20 MiB.
- A failed attachment is reported in Telegram; the application reports the number of failed files.

Google Apps Script and Telegram have request/runtime limits. For very large media, reduce image size before attaching.
