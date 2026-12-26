# Privacy Policy

**Last updated:** December 26, 2026

This Privacy Policy describes how **КОНТУР / SMS2Telegram** (the "App") handles information. The App is developed by **Tiger-Workshop**.

The App can forward incoming SMS messages and submit KONTUR missing-person reports, including photographs and PDF documents, to one Telegram chat through a Google Apps Script web app configured by the operator.

## 1. Information processed

### 1.1 SMS messages

When SMS forwarding is enabled and Android SMS permission is granted, the App reads the sender, message text, receipt time and (if enabled) SIM label. Messages are placed in a local delivery queue so they can be retried if the network or service is unavailable.

### 1.2 KONTUR applications and attachments

When a person submits a KONTUR form, the App sends the entered details (including the missing person's name, date/age, last-seen information, location, description and applicant contact details) and selected image/PDF attachments.

### 1.3 Connection settings

The App stores the Google Apps Script web-app URL and a unique device key issued during automatic device registration in its private app storage. The Telegram bot token and destination chat ID are configured separately in Google Apps Script **Script Properties** and are not entered into the App.

## 2. How information is transmitted

Both SMS messages and KONTUR applications are sent over HTTPS from the Android device to the operator's Google Apps Script web app. That script forwards the content and any attachments to the configured Telegram bot and destination chat using the official Telegram Bot API.

Accordingly, information is processed by Google Apps Script / Google infrastructure and Telegram. The operator controls the Apps Script project, bot and destination chat. The App developer does not operate a separate application database or receive copies through a developer-operated server.

## 3. Purpose and retention

Information is transmitted only to deliver SMS messages and KONTUR reports to the configured Telegram chat. Pending SMS messages may remain in the App's local queue until delivery succeeds or the user clears app data. Google Apps Script may temporarily cache SMS message identifiers to reduce duplicate deliveries; this cache expires automatically. Telegram messages and attachments are subject to Telegram's retention and chat settings.

## 4. Sensitive information

SMS messages may contain one-time passwords or other sensitive information. KONTUR reports may contain personal data, location details and photographs of individuals. Submit or forward this information only when you have the authority and a lawful basis to do so. Ensure that access to the Telegram destination group, Google account, Apps Script project and bot token is restricted to trusted people.

## 5. Permissions

- **RECEIVE_SMS:** detects incoming SMS messages for forwarding.
- **READ_PHONE_STATE:** optional, used only to display the SIM/carrier name when enabled.
- **INTERNET:** sends SMS and KONTUR submissions to Google Apps Script.

## 6. Third-party services

- **Google Apps Script / Google:** receives and processes requests at the web-app endpoint.
- **Telegram Bot API / Telegram:** receives the forwarded messages, form details and attachments.

Their own privacy policies and terms govern their processing of transmitted data.

## 7. Security

Requests to the Apps Script endpoint include a unique key issued to each registered device. The public registration endpoint has daily and total-device limits; it does not prove a person’s identity, so the operator should monitor registrations and revoke device keys if needed. The bot token and destination chat ID are stored in Apps Script Script Properties, not in the Android source or APK. A device key is stored by the App and may be extracted by someone with sufficient access to the device. Revoke that device entry in the Apps Script DEVICE_KEY_<device-id> Script Property if it is exposed. Keep the Apps Script project and Telegram group restricted to trusted operators.

No method of transmission or storage is completely secure.

## 8. Children's Privacy

The App is not directed to children under 13. Do not submit children's personal information unless you have the necessary authority and lawful basis.

## 9. Changes and contact

This policy may be updated when the App's data handling changes.

- **Developer:** Tiger-Workshop
- **Email:** sms2telegram[ at ]tiger-workshop.com
