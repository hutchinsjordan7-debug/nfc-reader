# NFC Reader

NFC Reader v1.0 is an Android app that reads NFC tags and cards, writes NDEF tags, and keeps everything on the phone. It was designed and built with Grok.

The app works offline. It has no ads, no account, and no internet permission.

## What it does

- Reads ordinary NFC tags and contactless cards through Android's NFC API.
- Writes NDEF tags: text, URL, phone number, SMS, email, Wi-Fi, contact card (vCard), location, an app to open, or a custom MIME record.
- Optionally encrypts tag data and exported files with AES-256-GCM. The key is derived from a password with PBKDF2-HMAC-SHA256 (200,000 rounds, random salt). Passwords are never saved. A lost password cannot be recovered.
- Keeps a local scan history with names, notes, and search.
- Saves write templates, and can export, import, and share history or templates.

## Card details are a hint, not proof

The card view shows only values Android provides without a key: UID, UID length, maker code, ATQA, SAK, ATS bytes, and card type and size. A note that a UID looks normal or unusual is a hint. It is not proof that a card is original or a copy. Copied cards can look identical through the phone's standard NFC API.

The app does not copy, clone, emulate, or crack cards, and it does not read bank cards, door keys, or key fobs beyond those unauthenticated fields.

## Requirements

- JDK 17
- Android SDK Platform 34 and Build-Tools 34.0.0
- A device or emulator running Android 8.0 (API 26) or newer. NFC hardware is optional, so the app can install on phones without NFC; scanning and writing need a phone with NFC turned on.

## Build

From the repository root, with `ANDROID_HOME` set to your Android SDK (or a gitignored `local.properties` containing `sdk.dir`):

```bash
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

You can also open the project in Android Studio and run it on a device.

## Release signing

Debug builds are signed with the automatic debug keystore and need no extra setup.

Release signing is optional. `./gradlew assembleRelease` produces an unsigned release APK unless you supply a keystore. Never commit the keystore, its passwords, or `local.properties`.

Copy `keystore.properties.example` to `keystore.properties` and point it at your keystore:

```properties
storeFile=release.keystore
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

`storeFile` is relative to the repository root unless it is an absolute path.

The same values can come from the environment. Environment variables override `keystore.properties` when both are set:

| Variable | Properties key |
| --- | --- |
| `NFC_KEYSTORE_FILE` | `storeFile` |
| `NFC_KEYSTORE_PASSWORD` | `storePassword` |
| `NFC_KEY_ALIAS` | `keyAlias` |
| `NFC_KEY_PASSWORD` | `keyPassword` |

All four must be present. If any are missing, release signing is skipped.

## Permissions

- `android.permission.NFC` — scan and write tags.
- NFC hardware is declared with `android:required="false"`, so devices without NFC can still install the app.
- The app does not request internet access.

## License

MIT. Copyright (c) 2026 Ash J. Ryker. See [LICENSE](LICENSE).
