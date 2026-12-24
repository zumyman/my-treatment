# Tratamentul meu

Aplicație Android (Kotlin + Jetpack Compose) pentru evidența tratamentelor: pastile, injecții, picături etc.
Are mementouri, stoc, rotația locului de injectare, jurnal de doze, istoricul modificărilor de tratament,
raport PDF pentru medic, sincronizare WebDAV (NAS, Nextcloud etc.) și import din CSV (inclusiv exporturi din aplicații asemănătoare).

Utilizatorul scrie în română. Interfața aplicației e în română, cu diacritice.

## Unde e fiecare lucru

- `app/src/main/java/ro/tratament/app/`
  - `data/Model.kt`: modelul salvat ca JSON (`AppData`, `Medication`, `ScheduleVersion`, `DoseLog`, `TreatmentChange`).
  - `data/Schedule.kt`: calculul dozelor, versiuni de program (`effective`, `current`, `planned`), aderență.
  - `data/Repo.kt`: singurul loc care modifică datele (`mutate` → salvează, reprogramează alarmele, pornește sincronizarea). `Repo.MedEdit` e logica pură a editării, testabilă fără Android.
  - `data/MyTherapy.kt`: importul din CSV (logică pură, testată în `app/src/test`).
  - `alarm/`: AlarmManager (o alarmă pe medicament, pentru următoarea doză), notificări cu Luat/Amână/Sărit, repornire după boot.
  - `sync/`: WebDAV (OkHttp) și WorkManager. `report/`: PDF-ul.
  - `ui/`: ecranele Azi, Medicamente, Editare, Istoric, Setări.
- Build-ul nu are nevoie de Android Studio: ajung JDK 17 și Android SDK. Căile de pe PC-ul utilizatorului sunt în `scripts/local.ps1` și în `CLAUDE.local.md` (ambele în afara git).

## Build și teste

```powershell
# JAVA_HOME și ANDROID_HOME setate (sau $tools în scripts/local.ps1)
$env:MYTHERAPY_CSV = '<cale către un export MyTherapy>'  # opțional, test pe date reale
.\gradlew.bat testReleaseUnitTest assembleRelease --console=plain -q
```

Nu există emulator. Ce ține de Android (UI, notificări, alarme) nu poate fi verificat pe PC: spune-i utilizatorului ce trebuie încercat pe telefon.

**Build pe GitHub:** `.github/workflows/apk.yml` construiește APK-ul semnat la fiecare push pe `main` (pre-release `build-N`, se păstrează doar ultimul) și la fiecare etichetă `vX.Y` (release cu `MyTreatment-vX.Y.apk`). Cheia vine din secretele repo-ului (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). Așa utilizatorul primește APK-ul pe telefon fără PC.

**Versiuni noi: folosește skill-ul `release`** (`scripts/release.ps1`). Nu face pașii de mână.

## Reguli

- **Compatibilitatea datelor:** aplicația e folosită cu date reale. Câmpurile noi din model primesc valori implicite. Nu redenumi și nu șterge câmpuri serializate. JSON-ul folosește `ignoreUnknownKeys`.
- **Program:** câmpurile din `Medication` sunt programul inițial. Schimbările de doză sau program sunt `ScheduleVersion`, fiecare cu data `from`. Pentru o anumită zi folosește `Schedule.effective(med, zi)`, nu câmpurile direct. Nu chema `effective` pe o copie deja „efectivă”.
- **Istoric importat:** `historyUntil` marchează unde se termină istoricul. Până acolo dozele vin doar din jurnal, nu din program.
- **Fără date personale în APK sau în git:** exporturile CSV, backup-urile, APK-urile și căile locale sunt în `.gitignore`. Testele folosesc doar date inventate. Aplicația trebuie să pornească goală pentru oricine o instalează.
- **Cheia de semnare** (`tratament.jks`, `keystore.properties`) nu se regenerează și nu intră în git. Unde e copia de rezervă scrie în `CLAUDE.local.md`.
- **GitHub:** codul e și pe GitHub (remote `origin`, ramura `main`), ca utilizatorul să poată lucra și de pe telefon. Înainte să lucrezi pe PC, rulează `git pull`; după modificări, fă commit și `git push`. Cheia de semnare, APK-urile și datele personale nu se urcă niciodată pe GitHub.
- **Backup:** scriptul de release poate pune un `git bundle` și APK-ul într-un folder de backup (`$nas` din `scripts/local.ps1`). Nu modifica `safe.directory` sau alte setări globale ale Git.
- **Commit-uri:** fără linii `Co-Authored-By` sau alte mențiuni în mesaj (decizia utilizatorului pentru repo-ul public).
- PowerShell 5.1: scripturile `.ps1` rămân fără diacritice (se citesc ca ANSI). Fișierele Kotlin se scriu în UTF-8 fără BOM.
