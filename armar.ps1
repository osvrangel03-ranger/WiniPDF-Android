# Arma y firma el APK. Antes de cada versión nueva, sube "numero" y "nombre" en app\build.gradle.
$ErrorActionPreference = 'Stop'
$t = "$env:USERPROFILE\Tools"; $h = "$t\android-simplymusic"; $gradle = 'gradle'
# En la PC de Osvaldo: Gradle y SDK compartidos (solo lectura) y caché propia. En otra: JAVA_HOME, ANDROID_HOME y gradle del PATH.
if (Test-Path "$h\gradle") {
  $gradle = "$h\gradle\bin\gradle.bat"; $env:ANDROID_HOME = "$h\sdk"
  $env:GRADLE_USER_HOME = "$t\android-winipdf\cache"; $env:GRADLE_RO_DEP_CACHE = "$h\cache\caches"
  if (-not $env:JAVA_HOME) { $env:JAVA_HOME = (Get-ChildItem $t -Directory -Filter 'jdk-*' | Select-Object -Last 1).FullName }
}
Push-Location $PSScriptRoot; try { & $gradle --console=plain -q ':app:assembleRelease'; $ok = $LASTEXITCODE -eq 0 } finally { Pop-Location }
if (-not $ok) { throw 'No se pudo armar el APK' }
$n = [regex]::Match((Get-Content "$PSScriptRoot\app\build.gradle" -Raw), 'nombre = "([\d.]+)"').Groups[1].Value
Copy-Item "$PSScriptRoot\app\build\outputs\apk\release\app-release.apk" "$PSScriptRoot\WiniPDF-$n.apk" -Force; "Listo: $PSScriptRoot\WiniPDF-$n.apk"
