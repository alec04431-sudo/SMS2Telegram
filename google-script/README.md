# Google Apps Script bridge

This project receives SMS and KONTUR applications from the Android app and forwards both to one Telegram chat.

## 1. Configure Script Properties

In the Apps Script editor open Project Settings (gear) -> Script Properties and add:

| Property | Value |
|---|---|
| APP_SHARED_SECRET | A long random secret you create |
| BOT_TOKEN | Your Telegram bot token |
| TELEGRAM_CHAT_ID | The destination group/chat ID |

Do not put the bot token in the Android app or commit it to GitHub. Add the bot to the Telegram group and grant it permission to send messages.

## 2. Add the script

Replace the default contents of Code.gs with the code in this folder's Code.gs, then save.

## 3. Deploy as a web app

Choose Deploy -> New deployment -> Web app:
- Execute as: Me
- Who has access: Anyone

Copy the deployed URL ending in /exec. Do not use the editor URL.

Open the deployed URL in a browser. It should return JSON with the service name and configured:true.

## 4. Configure the Android app

The Android app setup screen expects:
- Google Apps Script /exec URL in the URL field.
- The same APP_SHARED_SECRET in the secret field.

The bot token and Telegram group ID remain only in Script Properties.

The shared secret is stored in the app's private storage and is embedded in the installed app when configured. Treat the APK as private to your organization and rotate the secret if it is distributed beyond trusted users.

## 5. Supported requests and attachment limits

- SMS messages and test messages are sent through this endpoint.
- KONTUR applications support up to 10 image/PDF attachments.
- Each attachment is limited to 10 MiB; combined raw attachments are limited to 24 MiB.
- A failed attachment is reported in Telegram; the application reports the number of failed files.

Google Apps Script and Telegram have request/runtime limits. For very large media, reduce image size before attaching.

## Security notes

The web app is publicly reachable because Google Apps Script web apps require a public access setting for unauthenticated Android clients. Every request is checked against APP_SHARED_SECRET. This is a shared app credential, not a substitute for user-specific authentication. Anyone who extracts it from the APK could submit requests; rotate it in Script Properties and rebuild the APK if compromised.
