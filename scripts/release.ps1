<#
  Lanseaza o versiune noua a aplicatiei "Tratamentul meu".

  Pasi: verifica versiunea -> o creste in app/build.gradle.kts -> teste (inclusiv importul MyTherapy
  pe CSV-ul real, daca exista) -> APK semnat -> verifica ca APK-ul nu contine date personale ->
  copiaza APK-ul ca TratamentulMeu-v<ver>.apk -> commit + eticheta git -> push pe GitHub (origin)
  -> backup pe NAS (bundle + APK) -> verifica backup-ul prin clonare.

  Inainte de orice, verifica pe GitHub sa nu existe modificari facute din alta parte (ex. de pe telefon)
  care lipsesc aici. Daca exista, scriptul se opreste si cere `git pull`.

  Exemple:
    .\scripts\release.ps1 -Version 1.3 -Message "Notificare repetata daca doza nu e confirmata"
    .\scripts\release.ps1 -Version 1.3 -Message "test" -DryRun    # teste + build, fara nicio schimbare
    .\scripts\release.ps1 -OnlyNas                                  # doar reface backup-ul de pe NAS
#>
param(
    [string]$Version,
    [string]$Message,
    [switch]$DryRun,
    [switch]$OnlyNas
)

# Continue: in PowerShell 5.1 mesajele pe stderr ale git/gradle nu trebuie sa opreasca scriptul;
# erorile se verifica explicit prin $LASTEXITCODE.
$ErrorActionPreference = 'Continue'
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root

# Caile de pe acest PC stau in scripts\local.ps1, care NU intra in git (vezi scripts\local.example.ps1):
#   $tools  = folderul cu jdk\ si sdk\ (altfel se folosesc JAVA_HOME / ANDROID_HOME deja setate)
#   $nas    = folderul de backup (gol = backup sarit)
#   $csv    = un export MyTherapy real pentru test (optional)
#   $apkDir = unde se copiaza APK-ul (implicit: folderul de deasupra proiectului)
$tools = $null; $nas = $null; $csv = $null
$apkDir = Split-Path $root -Parent
$localCfg = Join-Path $PSScriptRoot 'local.ps1'
if (Test-Path $localCfg) { . $localCfg }
$scratch = Join-Path $env:TEMP 'tratament-release'

if ($tools) {
    $env:JAVA_HOME = (Get-ChildItem "$tools\jdk" -Directory | Select-Object -First 1).FullName
    $env:ANDROID_HOME = "$tools\sdk"
}
if (-not $env:JAVA_HOME -or -not $env:ANDROID_HOME) { Write-Host 'EROARE: seteaza $tools in scripts\local.ps1 sau JAVA_HOME si ANDROID_HOME.'; exit 1 }
$env:Path = "$env:JAVA_HOME\bin;C:\Program Files\Git\cmd;$env:Path"

function Step([string]$t) { Write-Host "==> $t" }
function Fail([string]$t) { Write-Host "EROARE: $t"; exit 1 }

function Sync-GitHub([string]$ver) {
    if (-not (git remote get-url origin 2>$null)) { Write-Host 'ATENTIE: nu exista remote-ul origin (GitHub); push sarit.'; return }
    Step 'Push pe GitHub (origin/main)'
    git push -q origin HEAD:main "v$ver"
    if ($LASTEXITCODE) { Write-Host 'ATENTIE: push-ul pe GitHub a esuat. Ruleaza mai tarziu: git push origin HEAD:main --tags'; return }
    Write-Host '    OK: GitHub actualizat'
}

function Sync-Nas([string]$ver) {
    if (-not $nas) { Write-Host 'Backup sarit: nu e setat $nas in scripts\local.ps1.'; return }
    if (-not (Test-Path $nas)) { Write-Host "ATENTIE: NAS-ul ($nas) nu e accesibil. Ruleaza mai tarziu: .\scripts\release.ps1 -OnlyNas"; return }
    Step "Backup NAS: $nas"
    New-Item -ItemType Directory -Force "$nas\apk", "$nas\cheie-semnare" | Out-Null
    # Bundle (nu depozit git pe NAS: acela pica verificarea safe.directory si nu vrem sa o slabim global).
    $tmp = "$nas\TratamentulMeu.bundle.tmp"
    git bundle create $tmp --all | Out-Null
    if ($LASTEXITCODE) { Fail 'git bundle a esuat' }
    Move-Item $tmp "$nas\TratamentulMeu.bundle" -Force
    if ($ver) {
        $apk = Join-Path $apkDir "TratamentulMeu-v$ver.apk"
        if (Test-Path $apk) { Copy-Item $apk "$nas\apk\" -Force }
    }
    foreach ($f in 'tratament.jks', 'keystore.properties') {
        if (-not (Test-Path "$nas\cheie-semnare\$f")) { Copy-Item $f "$nas\cheie-semnare\" -Force }
    }
    # Verificare: clonare din bundle
    $v = Join-Path $scratch 'verify'
    Remove-Item $v -Recurse -Force -ErrorAction SilentlyContinue
    git clone -q "$nas\TratamentulMeu.bundle" $v
    if ($LASTEXITCODE) { Fail 'clonarea din bundle-ul de pe NAS a esuat' }
    $head = git -C $v rev-parse HEAD
    if ($head -ne (git rev-parse HEAD)) { Fail 'bundle-ul de pe NAS nu contine ultimul commit' }
    if ($ver -and -not (git -C $v tag -l "v$ver")) { Fail "bundle-ul de pe NAS nu contine eticheta v$ver" }
    Remove-Item $v -Recurse -Force
    Write-Host "    OK: bundle verificat (HEAD $($head.Substring(0,7)))"
}

if ($OnlyNas) {
    $last = git describe --tags --abbrev=0 --match 'v*' 2>$null
    Sync-Nas ($last -replace '^v', '')
    exit 0
}

if (-not $Version -or -not $Message) { Fail 'Lipseste -Version sau -Message (vezi exemplele din antetul scriptului).' }
if (-not (Test-Path 'tratament.jks') -or -not (Test-Path 'keystore.properties')) { Fail 'Lipseste cheia de semnare (tratament.jks / keystore.properties). Recupereaz-o din copia de rezerva.' }
if (git tag -l "v$Version") { Fail "Eticheta v$Version exista deja." }

# --- GitHub: nu lansa peste modificari care lipsesc local ---
if (git remote get-url origin 2>$null) {
    git fetch -q origin main
    if ($LASTEXITCODE) { Write-Host 'ATENTIE: GitHub nu e accesibil; nu pot verifica daca exista modificari noi acolo.' }
    else {
        $behind = [int](git rev-list --count HEAD..origin/main)
        if ($behind -gt 0) { Fail "Pe GitHub sunt $behind commit-uri care lipsesc aici (ex. facute de pe telefon). Ruleaza intai: git pull" }
    }
}

# --- versiunea ---
$gradle = Join-Path $root 'app\build.gradle.kts'
$orig = [IO.File]::ReadAllText($gradle)
$oldName = [regex]::Match($orig, 'versionName = "(.+?)"').Groups[1].Value
$oldCode = [int][regex]::Match($orig, 'versionCode = (\d+)').Groups[1].Value
try { $newer = [version]$Version -gt [version]$oldName } catch { Fail "Versiune invalida: $Version (foloseste ex. 1.3 sau 1.3.1)" }
if (-not $newer) { Fail "Versiunea $Version nu e mai mare decat cea actuala ($oldName)." }
$newCode = $oldCode + 1
Step "Versiune: $oldName (build $oldCode) -> $Version (build $newCode)$(if ($DryRun) { '  [PROBA]' })"

$utf8 = New-Object System.Text.UTF8Encoding $false
if (-not $DryRun) {
    $bumped = $orig -replace 'versionName = ".+?"', "versionName = `"$Version`"" -replace 'versionCode = \d+', "versionCode = $newCode"
    [IO.File]::WriteAllText($gradle, $bumped, $utf8)
}

# --- teste + build ---
if ($csv -and (Test-Path $csv)) { $env:MYTHERAPY_CSV = $csv; Step 'Teste (inclusiv importul pe CSV-ul MyTherapy real) + build APK' }
else { Step 'Teste + build APK (CSV-ul MyTherapy nu e disponibil, testul pe date reale se sare)' }
& .\gradlew.bat testReleaseUnitTest assembleRelease --console=plain -q
if ($LASTEXITCODE) {
    if (-not $DryRun) { [IO.File]::WriteAllText($gradle, $orig, $utf8) }
    Fail 'Testele sau build-ul au esuat (versiunea a fost readusa la cea veche).'
}

$built = Join-Path $root 'app\build\outputs\apk\release\app-release.apk'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($built)
$leak = $zip.Entries | Where-Object {
    $_.Name -match '\.(csv|json)$' -and
    $_.FullName -notmatch '^(META-INF|kotlin)/' -and
    $_.FullName -ne 'kotlin-tooling-metadata.json'   # metadate standard ale compilatorului Kotlin
}
$zip.Dispose()
if ($leak) {
    if (-not $DryRun) { [IO.File]::WriteAllText($gradle, $orig, $utf8) }
    Fail ("APK-ul contine fisiere de date: " + (($leak | ForEach-Object FullName) -join ', '))
}
$size = [math]::Round((Get-Item $built).Length / 1MB, 1)
Write-Host "    OK: APK semnat, $size MB, fara date personale"

if ($DryRun) {
    Write-Host 'PROBA reusita. Nu s-a schimbat nimic (versiune, git, NAS).'
    exit 0
}

# --- APK cu versiunea in nume ---
$dest = Join-Path $apkDir "TratamentulMeu-v$Version.apk"
Copy-Item $built $dest -Force
Step "APK: $dest"

# --- git ---
Step "Git: commit + eticheta v$Version"
git add -A
$msg = "Tratamentul meu v${Version}: $Message`n`nCo-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
git -c user.name='Tratamentul meu' -c user.email='tratament@localhost' commit -q -m $msg
if ($LASTEXITCODE) { Fail 'git commit a esuat' }
git tag "v$Version"

Sync-GitHub $Version
Sync-Nas $Version

Write-Host ''
Write-Host "GATA: v$Version (build $newCode)"
Write-Host "  APK: $dest"
