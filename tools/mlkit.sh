#!/bin/sh
# 用接著的手機測 ML Kit 翻譯。用法：tools/mlkit.sh 句子檔（一行一句日文）
# 需要先安裝除錯版 App
set -eu
PKG=dev.local.jatranslator
adb shell "run-as $PKG sh -c 'rm -f files/mt-out.txt; cat > files/mt-in.txt'" < "$1"
adb shell am start -n $PKG/.MlKitTestActivity >/dev/null
adb shell "i=0; while [ \$i -lt 150 ]; do run-as $PKG ls files/mt-out.txt >/dev/null 2>&1 && break; sleep 1; i=\$((i+1)); done"
adb shell run-as $PKG cat files/mt-out.txt
adb shell run-as $PKG rm -f files/mt-in.txt files/mt-out.txt
