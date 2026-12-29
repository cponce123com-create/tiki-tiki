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
adb logcat -d -v raw -s TikiGate:I
grep -q NOTIFICATION_OK probe.log
python3 - <<'PY'
lines = open("received.log").read().splitlines()
received = [line for line in lines if line.startswith("UP ")]
triangle6 = [(248,462),(345,640),(442,818),(248,818),(54,818),(151,640)]
diamond6 = [(248,462),(345,551),(442,640),(345,729),(248,818),(54,640)]
triangle10 = [(248,462),(297,551),(345,640),(394,729),(442,818),
              (313,818),(183,818),(54,818),(119,699),(183,581)]
expected = [f"UP {x} {y}" for x,y in
            triangle6*12 + triangle6[:2] + triangle6 + diamond6 + triangle6 + (triangle10*20 + [(248,462),(313,521)])*2]
assert all(int(line.split()[1]) + 38 <= 482 for line in received)
assert received == expected, received
# Normal no puede perder clics. En Rápida un receptor lento puede omitir alguno, y se informa.
clicks, up = [0]*(len(received)+1), 0
for line in lines:
    if line.startswith("UP "): up += 1
    elif line == "CLICK": clicks[up] += 1
fast, normal, start = [0,0], [0,0], 0
for name,size in [("fast",12),("normal",12)]*3 + [("normal",20),("fast",202),("normal",202)]:
    total = fast if name == "fast" else normal
    total[0] += sum(clicks[start+1:start+size+1])
    total[1] += size
    start += size
assert start == len(received)
print(f"Toques en orden y posición: {len(received)}. Clics en Normal {normal[0]}/{normal[1]} · en Rápida {fast[0]}/{fast[1]}")
assert normal[0] == normal[1] and fast[0] >= fast[1]*0.85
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
