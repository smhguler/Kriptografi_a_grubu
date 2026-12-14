# GF(2^m) JavaFX uygulamasini derler ve calistirir.
# JavaFX jar'lari Maven onbelleginden (~/.m2) alinir; farkli bir JavaFX SDK
# kullanacaksan $fx degiskenini onun lib klasoruyle degistir.

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

$repo = Join-Path $env:USERPROFILE ".m2\repository\org\openjfx"
$v = "17.0.6"
$fx = @("base", "controls", "graphics") | ForEach-Object {
    Join-Path $repo "javafx-$_\$v\javafx-$_-$v-win.jar"
}
$mp = $fx -join ";"

$out = Join-Path $PSScriptRoot "out"
New-Item -ItemType Directory -Force $out | Out-Null

javac --module-path $mp --add-modules javafx.controls -encoding UTF-8 -d $out GF2mApp.java GF2mFX.java
if (-not $?) { exit 1 }
Copy-Item gf2m.css $out -Force

java --module-path $mp --add-modules javafx.controls --enable-native-access=javafx.graphics -cp $out GF2mFX
