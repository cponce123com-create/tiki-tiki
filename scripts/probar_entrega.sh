#!/usr/bin/env bash
set -euo pipefail
# Solo en el emulador efímero de CI.
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
adb shell wm size 720x1280
adb shell wm density 320
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am start -W -n pe.tikitiki.app.preview.test/pe.tikitiki.receiver.ProbeActivity
sleep 2
adb logcat -c
adb shell am instrument -w pe.tikitiki.app.preview.test/pe.tikitiki.app.DeliveryProbe > probe.log &
pid=$!
sleep 3
adb shell settings put secure enabled_accessibility_services pe.tikitiki.app.preview/pe.tikitiki.app.accessibility.ClickAccessibilityService
adb shell settings put secure accessibility_enabled 1
wait "$pid"
cat probe.log
adb logcat -d -v raw -s TikiProbe:I | tee received.log
grep -q DELIVERY_OK probe.log
python3 - <<'PY'
lines = open("received.log").read().splitlines()
received = [line for line in lines if line.startswith("UP ")]
expected = [f"UP {x} {y}" for y in (531,749) for x in (177,360,542)] * 12
expected += expected[:6] + ["UP 360 462", "UP 477 640", "UP 594 818", "UP 360 818", "UP 126 818", "UP 243 640"]
assert received == expected, received
assert lines.count("CLICK") == 84, lines
print("84/84 clics recibidos en la segunda aplicación, en orden y posición correctos")
PY
