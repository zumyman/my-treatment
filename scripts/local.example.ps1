# Copiaza acest fisier ca scripts\local.ps1 si completeaza caile de pe PC-ul tau.
# local.ps1 nu intra in git. Toate valorile sunt optionale.

# Folderul cu uneltele de build: jdk\<versiune>\ si sdk\ (altfel se folosesc JAVA_HOME si ANDROID_HOME)
$tools = 'C:\android-tools'

# Folder de backup (ex. pe un NAS); gol = fara backup
$nas = ''

# Un export MyTherapy real, ca testele sa verifice importul pe date reale
$csv = ''

# Unde se copiaza APK-ul semnat (implicit: folderul de deasupra proiectului)
# $apkDir = 'C:\APK'
