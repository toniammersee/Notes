#!/usr/bin/env bash
# Gerätetest: erst die Prüfungen mit der Debug-Fassung, dann startet die verkleinerte Release-Fassung ohne Absturz.
set -euo pipefail
P=de.toniammersee.notes; mkdir -p geraet
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w "$P.test/androidx.test.runner.AndroidJUnitRunner" | tee geraet/test.txt
adb pull "/sdcard/Android/data/$P/files/heft.png" geraet/ || true
grep -q "^OK (" geraet/test.txt
adb uninstall "$P"; adb install app/build/outputs/apk/release/app-release.apk
adb logcat -c; adb shell am start -W -n "$P/.MainActivity"; sleep 8
adb exec-out screencap -p > geraet/start.png; adb logcat -d > geraet/log.txt
adb shell pidof "$P"
! grep -A20 "FATAL EXCEPTION" geraet/log.txt
