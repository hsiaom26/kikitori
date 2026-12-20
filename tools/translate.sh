#!/bin/sh
# 用接著的手機測 App 實際使用的翻譯。用法：tools/translate.sh 句子檔 [hidden]
# 需要先安裝除錯版 App。加 hidden 代表 App 退到背景後才翻
set -eu
PKG=dev.local.jatranslator
HIDDEN=false
[ "${2:-}" = hidden ] && HIDDEN=true
adb shell "run-as $PKG sh -c 'rm -f files/sys-out.txt; cat > files/mt-in.txt'" < "$1"
adb shell am start -n $PKG/.SystemTranslateTestActivity --ez hidden $HIDDEN >/dev/null
adb shell "i=0; while [ \$i -lt 150 ]; do run-as $PKG ls files/sys-out.txt >/dev/null 2>&1 && break; sleep 1; i=\$((i+1)); done"
adb shell run-as $PKG cat files/sys-out.txt
adb shell run-as $PKG rm -f files/mt-in.txt files/sys-out.txt
