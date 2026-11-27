# Messages

[فارسی](README.fa.md) · [Build and development](docs/DEVELOPMENT.md) · [Filtering rules](docs/FILTERING.md)

Messages is an Android SMS app made with Iranian users in mind. Iranian phones can receive a large volume of Persian promotional texts, and some may reach the inbox in Google Messages. This project applies local rules tailored to Iranian sender formats and common Persian advertising language to help keep those messages in a separate spam folder.

The app is independent and is not affiliated with Google. It supports Android 8.0 and newer and currently handles SMS. MMS sending and downloading, and RCS, are not supported.

## Themes

Choose a theme in **⋮ → Settings → Appearance**. Modern dark uses blue accents, Gradient dark uses violet accents, and Light provides a light interface. System and standard dark options are also available.

![Preview of the Modern dark, Light, and Gradient dark inbox themes](docs/images/themes.png)

These are rendered previews with sample conversations. The appearance of status bars and screen spacing can vary by device.

## Features

- Send and receive SMS, including multipart messages and a choice of SIM when available.
- Scan existing messages during setup and filter new messages locally. Review **Spam & blocked** and restore a message or trust a sender.
- Protect contacts and common banking, verification and medical-result language, subject to the rule order and manual blocks.
- Search message text, open a matching message, and return to the first unread message in a conversation.
- English and Persian interfaces, message notifications, archives, and several themes.

Spam filtering uses rules, not a guarantee. It can miss advertising or move a legitimate message to spam. Check the spam folder, especially after setup, and restore important messages.

## Download and install

1. Download **Messages-1.0.1.apk** from the [Releases page](https://github.com/Shahbodshs/Messages-For-Iran-Remove-Spam-Messages/releases/latest). Android may ask you to allow installation from the browser or file manager you used.
2. Open Messages and choose **Set up**, then select it as the default SMS app and grant the requested SMS permissions. Allow notifications if you want message alerts. Contacts and phone permissions enable contact names and SIM selection.
3. If Android denies access to become the default SMS app, open **Settings → Apps → Messages → App info → ⋮ → Allow restricted settings** and confirm. The exact labels vary by device and Android version. This setting gives an app access to sensitive capabilities, so enable it only if you trust the developer and the APK.
4. Return to Messages, finish granting permissions, and set it as your default SMS app. The app checks existing SMS once access is available. You can review filtered messages in **Spam & blocked**.

Google documents the [restricted-settings steps](https://support.google.com/android/answer/12623953?hl=en). SMS messages remain in Android's SMS database. Other SMS apps may still display messages classified as spam here.

**SHA-256 of Messages-1.0.1.apk**

```
19000c955b1fb4f97cc4f4eea6ad4b7b9c437b1e61e77b033c077ffce8fdee21
```

## Privacy, distribution and scan results

The app has no internet permission, analytics, remote filtering service or cloud backup. SMS content is stored in Android's SMS provider. Classification and settings are stored locally, and a receive journal temporarily stores incoming content during processing. The source code is available for inspection in this repository.

The developer chose direct APK distribution because the Google Play developer registration fee is currently beyond the project's budget. Google lists a one-time US$25 Play Console registration fee. Android may display warnings or restrict sensitive permissions for apps installed outside an app store. A store warning or a registration fee alone cannot establish whether an app is safe.

The developer supplied screenshots of a VirusTotal scan. Most engines visible in them report **Undetected**, while **K7GW reports Trojan (005972731)**, and some engines could not process the file. The screenshots do not show a file hash or report link, so they do not establish that the scanned file is the APK above. A detection can be investigated with the vendor, but it cannot be dismissed or treated as proof of malware from the screenshot alone. Users can independently scan the exact APK, compare its SHA-256, and review the source.

The 1.0.1 APK is a non-debuggable release signed with the same development key used for prior beta builds, allowing Android to accept it as an update. The private key is not included in the repository and must be retained securely for future updates.

[Google Play registration details](https://support.google.com/googleplay/android-developer/answer/6112435?hl=en) · [Android restricted settings](https://support.google.com/android/answer/12623953?hl=en)

## How it is built

Kotlin and Jetpack Compose implement the Android interface with Material 3. Android Telephony handles SMS, Room stores local metadata, and DataStore stores preferences. The classifier is a separate pure Kotlin module. Builds use JDK 17, Gradle 8.11.1 and Android SDK 35.

```sh
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug
```

See [development and build instructions](docs/DEVELOPMENT.md) for dependencies, architecture, permissions, tests and known limitations. Carrier delivery, dual SIM, and manufacturer-specific behavior require testing on actual devices.

## License

This project is available under the [MIT License](LICENSE).
