---
name: release
description: Lansează o versiune nouă a aplicației Android „Tratamentul meu” - crește versiunea, rulează testele (inclusiv importul MyTherapy pe datele reale), construiește APK-ul semnat TratamentulMeu-vX.Y.apk, face commit + etichetă git, le urcă pe GitHub și actualizează backup-ul (dacă e configurat). Folosește-l când utilizatorul cere o versiune nouă, un APK nou, „publică”, „fă release”, „vreau să instalez modificările” sau după ce o modificare a aplicației e gata de instalat pe telefon.
---

# Lansare versiune nouă – Tratamentul meu

Toți pașii mecanici îi face `scripts/release.ps1`. Tu decizi versiunea și mesajul, rulezi scriptul și raportezi.

## 1. Înainte

- Modificările de cod trebuie să fie gata. Dacă nu sunt, termină-le întâi; skill-ul doar lansează.
- Citește versiunea actuală: `versionName` din `app/build.gradle.kts`, sau `git describe --tags --abbrev=0 --match "v*"` (etichetele `build-*` sunt build-uri de test de pe GitHub).
- Alege versiunea nouă:
  - **patch** (1.2.1 → 1.2.2): corecturi și texte, fără funcții noi;
  - **minor** (1.2 → 1.3): o funcție nouă sau o schimbare vizibilă.
  - Nu schimba formatul datelor salvate fără compatibilitate (câmpuri noi cu valori implicite). Utilizatorii au deja date salvate.
- Mesajul: o propoziție în română **fără diacritice** (apare în commit), care spune ce s-a schimbat pentru utilizator.

## 2. Proba (recomandat la schimbări mari)

```powershell
.\scripts\release.ps1 -Version <X.Y> -Message "<ce s-a schimbat>" -DryRun
```

Proba rulează testele și build-ul, fără să schimbe versiunea, git, GitHub sau backup-ul.

## 3. Lansarea

```powershell
.\scripts\release.ps1 -Version <X.Y> -Message "<ce s-a schimbat>"
```

Scriptul se oprește cu `EROARE:` la orice problemă și, dacă testele sau build-ul pică, readuce versiunea la cea veche. Citește eroarea, repară cauza, apoi rulează din nou. Nu ocoli pașii.

Dacă pe GitHub sunt commit-uri care lipsesc local (de exemplu modificări făcute de pe telefon), scriptul se oprește înainte de build. Rulează `git pull`, verifică ce a venit, apoi rulează din nou.

Dacă push-ul pe GitHub eșuează, lansarea locală se încheie oricum. Spune-i utilizatorului și rulează mai târziu `git push origin HEAD:main --tags`.

Dacă folderul de backup nu e accesibil (ex. NAS deconectat), lansarea locală se încheie oricum. Spune-i utilizatorului și rulează mai târziu `.\scripts\release.ps1 -OnlyNas`.

## 4. După

1. Trimite APK-ul cu SendUserFile: `TratamentulMeu-v<X.Y>.apk` din folderul afișat de script la final (`APK: ...`).
2. Spune-i utilizatorului, în română, pe scurt:
   - ce e nou în versiune;
   - că se instalează **peste** versiunea veche și datele rămân;
   - ce nu ai putut verifica (testele rulează pe PC, nu pe telefon).

## Reguli (nu le încălca)

- **Fără date personale în APK.** CSV-ul MyTherapy și orice export rămân în afara proiectului și a git. Scriptul verifică APK-ul, dar nu adăuga fișiere de date în `assets`/`res`. Aplicația trebuie să rămână bună de instalat și de altcineva, de la zero.
- **Cheia de semnare** (`tratament.jks`, `keystore.properties`) nu intră în git și nu se regenerează niciodată. Fără ea, actualizările nu se pot instala peste versiunea de pe telefon. Unde e copia de rezervă scrie în `CLAUDE.local.md`.
- **Nu schimba setările globale ale Git** (de exemplu `safe.directory`) ca să meargă backup-ul. Backup-ul folosește intenționat un fișier `git bundle`.
- Codul merge doar în repository-ul de GitHub al proiectului (remote `origin`). Nu trimite codul sau APK-ul în alte locuri (alte repository-uri, cloud) fără să ceară utilizatorul.
