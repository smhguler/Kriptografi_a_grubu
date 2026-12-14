# GF(2^m) JavaFX uygulamasini derler ve calistirir.
#
# JavaFX su sirayla aranir:
#   1) PATH_TO_FX ortam degiskeni (JavaFX SDK'nin lib klasoru)
#   2) C:\javafx-sdk-*, %LOCALAPPDATA%\Programs\Java\javafx-sdk-*, Program Files\Java\javafx-sdk-*
#   3) Maven onbellegi (~/.m2), herhangi bir surum
# Hicbiri bulunamazsa JavaFX gerektirmeyen Swing surumu (GF2mApp) acilir.

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

function Find-JavaFx {
    if ($env:PATH_TO_FX -and (Test-Path (Join-Path $env:PATH_TO_FX "javafx.controls.jar"))) {
        return $env:PATH_TO_FX
    }

    $sdkRoots = @("C:\", (Join-Path $env:LOCALAPPDATA "Programs\Java"), (Join-Path $env:ProgramFiles "Java"))
    foreach ($root in $sdkRoots) {
        if (-not (Test-Path $root)) { continue }
        $sdk = Get-ChildItem $root -Directory -Filter "javafx-sdk-*" -ErrorAction SilentlyContinue |
            Sort-Object Name -Descending |
            Where-Object { Test-Path (Join-Path $_.FullName "lib\javafx.controls.jar") } |
            Select-Object -First 1
        if ($sdk) { return Join-Path $sdk.FullName "lib" }
    }

    $repo = Join-Path $env:USERPROFILE ".m2\repository\org\openjfx"
    $controls = Join-Path $repo "javafx-controls"
    if (Test-Path $controls) {
        foreach ($dir in Get-ChildItem $controls -Directory | Sort-Object Name -Descending) {
            $v = $dir.Name
            $jars = @("base", "controls", "graphics") | ForEach-Object {
                Join-Path $repo "javafx-$_\$v\javafx-$_-$v-win.jar"
            }
            if (-not ($jars | Where-Object { -not (Test-Path $_) })) { return $jars -join ";" }
        }
    }
    return $null
}

$out = Join-Path $PSScriptRoot "out"
New-Item -ItemType Directory -Force $out | Out-Null

$mp = Find-JavaFx
if (-not $mp) {
    Write-Host "JavaFX bulunamadi; Swing surumu aciliyor. JavaFX surumu icin PATH_TO_FX degiskenini SDK'nin lib klasorune ayarla."
    javac -encoding UTF-8 -d $out GF2mApp.java
    if (-not $?) { exit 1 }
    java -cp $out GF2mApp
    exit
}

Write-Host "JavaFX: $mp"
javac --module-path $mp --add-modules javafx.controls -encoding UTF-8 -d $out GF2mApp.java GF2mFX.java
if (-not $?) { exit 1 }
Copy-Item gf2m.css $out -Force

java --module-path $mp --add-modules javafx.controls --enable-native-access=javafx.graphics -cp $out GF2mFX
