#!/usr/bin/env bash
set -euo pipefail
# Solo en el emulador efímero de CI.
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
adb shell wm size 720x1280
adb shell wm density 320
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

sleep 2
adb logcat -c
adb shell am instrument -w pe.tikitiki.app.preview.test/pe.tikitiki.app.DeliveryProbe > probe.log &
pid=$!
sleep 3
adb shell settings put secure enabled_accessibility_services pe.tikitiki.app.preview/pe.tikitiki.app.accessibility.ClickAccessibilityService
adb shell settings put secure accessibility_enabled 1
for i in {1..50}; do
    if adb logcat -d -v raw -s TikiGate:I | grep -q READY_FOR_RECEIVER; then break; fi
    sleep 0.25
done
adb shell am start -W -n pe.tikitiki.app.preview.test/pe.tikitiki.receiver.ProbeActivity
wait "$pid"
cat probe.log
adb logcat -d -v raw -s TikiProbe:I | tee received.log
grep -q AUTO_OFF_OK probe.log
python3 - <<'PY'
lines = open("received.log").read().splitlines()
received = [line for line in lines if line.startswith("UP ")]
triangle6 = [(360,462),(477,640),(594,818),(360,818),(126,818),(243,640)]
diamond6 = [(360,462),(477,551),(594,640),(477,729),(360,818),(126,640)]
triangle10 = [(360,462),(438,581),(516,699),(594,818),(477,818),
              (360,818),(243,818),(126,818),(204,699),(282,581)]
expected = [f"UP {x} {y}" for x,y in
            triangle6*13 + diamond6 + (triangle10*20 + [(360,462),(438,521)])*2]
assert received == expected, received
assert lines.count("CLICK") == 488, lines
print("488/488 clics recibidos, incluidos el inicio y la rotación tras 200 contactos")
PY

# Comprobar los tres destinos en el emulador desechable.
adb shell am start -W -n pe.tikitiki.app.preview/pe.tikitiki.app.MainActivity
python3 - <<'PY'
import re, subprocess, time, xml.etree.ElementTree as ET

def locate(label, alternative_prefix=None):
    for _ in range(4):
        time.sleep(.6)
        subprocess.run(["adb","shell","uiautomator","dump","/sdcard/tiki-nav.xml"],check=True)
        tree = ET.fromstring(subprocess.check_output(["adb","exec-out","cat","/sdcard/tiki-nav.xml"]))
        for node in tree.iter("node"):
            if node.get("text") == label or node.get("content-desc") == label or (alternative_prefix and node.get("text","").startswith(alternative_prefix)):
                return [int(i) for i in re.findall(r"\d+",node.get("bounds"))]
    raise AssertionError(label)

def tap(label):
    x,y,r,b = locate(label)
    subprocess.run(["adb","shell","input","tap",str((x+r)//2),str((y+b)//2)],check=True)

locate("INICIO RÁPIDO")
tap("Perfiles")
locate("Nuevo perfil", alternative_prefix="Guardados · ")
tap("Herramientas")
locate("Tu espacio")
tap("Inicio")
locate("INICIO RÁPIDO")
print("Navegación comprobada en Inicio, Perfiles y Herramientas")
PY
