# My Treatment (Tratamentul meu)

An Android app for keeping track of treatments: pills, injections, drops and more. No account, no ads, your data stays on your phone.

## Features

- Dose reminders with Taken / Snooze (30 min to 4 hours) / Skipped
- Stock tracking
- Injection site rotation
- Dose log and history of treatment changes
- PDF report for your doctor
- Sync to your own WebDAV server (NAS, Nextcloud, ...)
- CSV import (exports from similar apps, or any simple table)
- English, Romanian, German, French, Spanish, Italian

## Install

1. Download the `.apk` from [Releases](../../releases).
2. Open it on your phone and allow installing from that source.
3. Allow notifications, and check *Settings* in the app so reminders ring on time.

### Verify the download

Every release lists the APK's SHA-256. The signing certificate SHA-256 is always:

```
8335935f6fa747b3ee293a0c7119c7e21c365604414954506a4ba547747c863b
```

## Build

JDK 17 and the Android SDK are enough:

```
./gradlew testReleaseUnitTest assembleDebug
```

Release builds are signed only if you provide your own `keystore.properties`.

## Pe scurt, în română

Evidența tratamentelor: mementouri pentru doze, stoc, locul injecțiilor, istoric și raport PDF pentru medic. Datele rămân pe telefon. APK-ul se descarcă din [Releases](../../releases).

## Disclaimer

This app helps you keep track. It does not give medical advice and comes with no warranty. Ask your doctor before changing any treatment.

## License

[GPL-3.0](LICENSE) · [Privacy policy](PRIVACY.md)
