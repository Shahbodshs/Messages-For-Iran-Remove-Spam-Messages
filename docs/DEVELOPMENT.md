# Messages (previously Nava)

Messages is an Android SMS app designed to keep unwanted promotional texts out of your main inbox, with particular attention to Persian-language messages and Iranian senders. It scans existing SMS during setup and filters new incoming messages on the device. You can review spam, restore messages, and trust or block senders.

The app uses Kotlin and Jetpack Compose for its interface, Material 3 for controls, Android Telephony for SMS, Room for local classification and delivery metadata, and DataStore for preferences. The filtering rules run locally and the app has no internet permission. Its interface offers English and Persian, light and dark themes, search, unread message positioning, and dual-SIM selection.

This is an independent project inspired by Google Messages. It supports SMS on Android 8.0 and newer. MMS transport and RCS are not supported.

## Download

Download the APK from the GitHub Releases page, transfer it to your Android phone, and open it to install. The published build is signed with the same development key as earlier beta builds, so future updates need to use the same signing key. The signing key is private and is not included in the source.

## Open and build

1. Open this directory in Android Studio.
2. Use JDK 17 for Gradle. Install Android SDK Platform 35 and Build Tools 35.0.0.
3. Let Android Studio create `local.properties` for your SDK. Do not reuse another computer’s SDK path.
4. Sync Gradle, then build:

```sh
./gradlew :core:test :app:assembleDebug :app:lintDebug
```

On Windows use `gradlew.bat`. The APK is `app/build/outputs/apk/debug/app-debug.apk`. Dependencies require internet during the initial build; the installed app does not have internet permission. Gradle 8.11.1, AGP 8.9.2, Kotlin 2.1.20, SDK 35, minimum Android 8.0 / API 26 are pinned for reproducibility. These are deliberate compatible versions, not a claim to use the newest tools.

## Install and set up

1. Transfer `Messages-1.0.1.apk` to your Android phone, open it, and allow installation from the app opening the file. Or run `adb install -r Messages-1.0.1.apk` with USB debugging enabled.
2. Launch Messages and tap **Set up**. Accept Android’s default SMS app request.
3. Grant SMS permissions. Contacts and phone permission enable names/photos and SIM choices. On Android 13+, grant notification permission for legitimate-message alerts.
4. If you use two SIMs, select the SIM inside the composer or choose a default SMS SIM in Android settings.
5. Open the **three-dot menu** for Spam & blocked, Archived, and Settings. Appearance offers Modern dark, Gradient dark, Light, Dark, and System default, wallpaper colors on Android 12+, English and Persian.

After setup, Nava checks existing incoming SMS once using the same rules as incoming deliveries. Users updating from version 1.0 or 1.1 get a fresh scan when they open Nava with SMS read access. Local sorting can run even when the device reports a different default SMS app. The inbox shows scan progress, and classified spam moves to Spam and blocked during the scan. Previously allowed messages are checked again. Manual restorations and existing spam entries are preserved. Reopening the app after an interruption resumes unfinished work. Manually blocking a sender is an explicit action that also moves their existing incoming messages to spam. Removing a sender rule only affects future classification; use **Not spam** or **Restore** to recover existing messages.

The published APK is a non-debuggable release build signed with the development key used for the beta builds so it can update them. Keep this key private and use the same key for future updates. Uninstalling Nava removes its private classification/settings data, but not the Android SMS provider’s messages.

## Included behavior

- Real SMS send/receive through Android Telephony, multipart message splitting/assembly, per-part sending and delivery status, dual SIM selection, and retry for failed sends.
- Default SMS role request, SMS/SENDTO intents, respond-via-message service, protected delivery receivers, and post-unlock recovery jobs.
- Inbox search across names, numbers and message bodies; unread badges; multi-select read/delete/archive/pin; archived restoration.
- Rounded conversation bubbles, timestamps/status, selection/copy/forward/delete, persisted drafts, contact photos/initials, call and add-contact actions, link list, chat colors, and notification snoozing.
- Silent spam storage, restoration, exact trusted/blocked identities, and simple automatic-protection settings.
- Notification direct reply and mark-read, configurable Android channel sound/vibration, and optional message previews.
- Persian/English UI, mixed-direction message text, localized notification labels from Android’s locale, Material 3 and edge-to-edge layouts.

## Scope and limits

**SMS is implemented. MMS transport and RCS are not.** The required WAP push receiver retains MMS notification payloads locally, and the inbox displays an MMS notice. Nava does not download or send MMS attachments. Existing MMS/RCS histories are not displayed as SMS; use a capable app for those conversations. RCS messages held only by Google Messages are outside Android’s standard SMS provider.

Carrier delivery reports are optional: “Sent” means Android reported successful transmission; “Delivered” appears only after successful reports for every part. An interrupted or missing callback can leave a message awaiting status. Nava never automatically resends an uncertain message, which avoids duplicate transmissions.

This is intentionally strict filtering: non-Iranian numbers, short codes, alphanumeric senders, and abbreviated service numbers go to spam unless trusted or protected by content. A format-valid number is not proof of legitimacy. Bare `کد` and `رمز` are protected as requested; an advertiser can exploit such language. Specific promotional code phrases are excluded from that protection. Keywords such as `فروش` can also occur in personal conversations. Review spam and trust necessary service senders.

Spam is kept in the Android SMS database, with Nava’s classification in Room. Spam rows are marked read/seen in the provider to avoid standard badges, while Nava keeps a separate spam unread marker. Other SMS apps can still display these rows. Switching apps does not delete messages. Restoring spam marks it read and does not replay its notification.

Android controls permissions, default-app eligibility, battery restrictions, first-unlock storage access and notification visibility. Force-stopping an app prevents delivery until Android permits it again. Nava uses the supported SMS receiver rather than a continuous service. It does not promise to bypass OS/OEM restrictions.

## Architecture

| Component | Location |
| --- | --- |
| Pure Kotlin normalization, regex and classification | `core/src/main/kotlin/app/nava/core` |
| SMS provider access and per-message partitioning | `app/.../data/MessageRepository.kt` |
| Durable receive journal, metadata, sender policy, delivery parts | `app/.../data/Database.kt` |
| DataStore preferences | `app/.../data/Preferences.kt` |
| SMS receiving, sending, callback handling and recovery | `app/.../telephony` |
| Notifications | `app/.../telephony/NavaNotifications.kt` |
| StateFlow ViewModel and Compose screens | `app/.../ui` |

Room stores metadata; actual SMS text lives in Android’s standard provider. A receive journal temporarily holds the message until provider insertion and metadata commit complete. Recovery checks for an already inserted row before inserting again. A PDU/subscription digest deduplicates recent repeated deliveries. Provider IDs are checked against content/date signatures before old metadata can apply. Sent-part callbacks are persisted and aggregated. No migration uses destructive fallback.

The app has no internet permission, analytics, remote services or cloud backup. It relies on the Android app sandbox and the phone’s storage encryption; it does not claim additional independent encryption.

## Tests

```sh
./gradlew :core:test
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

Repository instrumentation tests require a **disposable emulator**, the default SMS role, and SMS permission:

```sh
adb shell cmd role add-role-holder android.app.role.SMS app.nava.sms
adb shell pm grant app.nava.sms android.permission.READ_SMS
adb shell pm grant app.nava.sms android.permission.SEND_SMS
adb shell pm grant app.nava.sms android.permission.RECEIVE_SMS
./gradlew :app:connectedDebugAndroidTest
```

They check silent spam, shared-sender separation, duplicate delivery, trusted/blocked exclusivity, interrupted-receive recovery and preservation of unclassified existing history. They insert and delete only prefixed test messages, but should not be run on a personal phone.

The history-scan tests cover mixed incoming and outgoing messages, silent filtering, interruption recovery, one-time completion, permissions and sender policies. The JVM test suite also exercises the real repository and Room against a SQLite SMS-provider adapter, plus actual Compose screen rendering and navigation through Robolectric. Rendered previews use test fixtures and do not seed the installed app. The provider adapter does not simulate a carrier, radio hardware or OEM permissions.

For actual SIM validation, send/receive a short SMS, a Persian multipart SMS and an OTP; confirm delivery reports if supported, both SIMs, locked/background receipt, first unlock after reboot, notification reply, spam silence, restoration, and switching the default app. Emulator results cannot establish carrier or OEM reliability.

## References

Default-role components and provider responsibilities follow [Android Telephony](https://developer.android.com/reference/android/provider/Telephony) and [SMS delivery broadcasts](https://developer.android.com/reference/android/provider/Telephony.Sms.Intents). Sending uses [SmsManager](https://developer.android.com/reference/android/telephony/SmsManager). Geographic area codes use the [CRA plan published by ITU, October 2026](https://www.itu.int/dms_pub/itu-t/oth/02/02/T02020000660035PDFE.pdf). See `docs/FILTERING.md` for a summary of rule choices.

Version 1.5 rechecks existing messages with updated opt-out, emoji, and medical-result rules while preserving manual restores and blocks. Promotional emoji filtering follows trusted sender and important service-message protections. Medical results containing جواب or آزمایش take priority over automatic promotional signals.

On cold launch, the inbox first displays up to 500 recent messages with their saved classifications while the full history loads. The progress bar indicates loading and search results may be incomplete until it finishes.

Search waits for a 500 ms pause in typing, then filters in a cancellable background task. Clearing the search starts restoring the list immediately. Normalized message text is cached while messages are loaded.

Version 1.8 captures the SMS sent result before the receiver goes asynchronous. A later confirmed delivery can correct a previously recorded failure. Older failed entries without delivery evidence remain unchanged because their actual transmission status cannot be determined reliably. Verify with the recipient before retrying. Back clears an active inbox search.

Search shows individual matching messages in inbox and archived conversations. Selecting a result opens and highlights that message. Normal chat entry starts at the latest message without an animated jump.

Version 2.0 displays the name Messages, uses a blue chat-bubble icon, places dual-SIM selection in the composer, and adjusts the conversation to keyboard insets.

Version 2.1 uses compact inbox rows. Tap the Messages title to scroll to the top, or tap the search icon to open search.

Version 2.2 uses medium-sized inbox rows. Chats open at the first unread message, with a New messages divider retained for that visit even after the messages are marked read. Chats without unread messages open at the latest message. Selecting a specific search result still opens that message.
