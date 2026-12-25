# База СВО — Android-приложение для SMS и заявок КОНТУР

No Ads, No Pro/Premium, No Tracking, No Unnecessary Permissions.

Free & Open Source under MIT license, built for common good.

Support Android 5.0+ with no dependencies (Not even Play Store).

![Screenshots](docs/images/cover.png)

## Motivation

I use old Android phone to receive OTP from multiple numbers.

Existing apps from Play Store are full of ads, paywalls and some require unnecessary permissions.

Given that SMS OTP are sensitive data and leaking it poses critical security risk.

I decide to make an FOSS Telegram to SMS Forwarder, and share it freely for common good.

Everyone are free to review the code, compile it themselves and use it risk-free.

## How to use

The app sends both received SMS messages and KONTUR reports through one Google Apps Script web app to one Telegram bot and one destination group.

### Step 1: Configure the Telegram bot and group

1. Create or choose one Telegram bot using [@BotFather](https://t.me/BotFather).
2. Add the bot to the destination Telegram group and allow it to send messages.
3. Obtain the group chat ID (for example, using a trusted Telegram bot that reports chat IDs).

### Step 2: Configure Google Apps Script

1. Open the Google Apps Script project and replace the contents of `Code.gs` with [google-script/Code.gs](google-script/Code.gs).
2. In **Project Settings → Script Properties**, add:
   - `APP_SHARED_SECRET`: a long random secret.
   - `BOT_TOKEN`: the bot token from BotFather.
   - `TELEGRAM_CHAT_ID`: the destination group ID.
3. Choose **Deploy → New deployment → Web app**:
   - Execute as: **Me**
   - Who has access: **Anyone**
4. Copy the deployed URL ending in `/exec`. Open it in a browser and confirm the JSON response says `"configured":true`.

See [Google Apps Script setup guide](google-script/README.md) for details.

### Step 3: Configure the Android app

1. Enter the deployed Apps Script `/exec` URL in the first connection field.
2. Enter the same `APP_SHARED_SECRET` in the second field.
3. Tap **Validate and Continue**, then grant SMS permission.
4. Both SMS messages and KONTUR forms/attachments are sent to the same Telegram group.

The bot token and Telegram group ID are kept in Apps Script Script Properties; they are not entered in the Android app.

### Attachment limits

KONTUR supports up to 10 image/PDF files, up to 9 MiB per file and 20 MiB combined. Apps Script and Telegram have request and execution limits; reduce large photos before attaching them.

## Download

Although you are encouraged to build it from source code for maximum security, Play Store and APK are available.

APK Download: [Releases](https://github.com/imTigger/SMS2Telegram/releases/latest)

Play Store: [Play Store](https://play.google.com/store/apps/details?id=com.tigerworkshop.sms2telegram)

## Build from source

Just clone the project and use the latest version of Android Studio to import it.
