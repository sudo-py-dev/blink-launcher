#!/bin/bash
# Runs each line of a command file through CommandModelDebugActivity (debug build on the phone)
# and writes one JSON decision per line: decided_by (Model/Parser/Rejected) and the final command.
#   phone/suite.sh phone/commands.txt out.jsonl
> "$2"
while IFS= read -r c <&3; do
  q=${c//\'/\'\\\'\'}
  adb logcat -c
  adb shell "am start -S -W -n com.blink.launcher/com.blink.launcher.nlu.CommandModelDebugActivity --es command '$q' --ei iterations 1" >/dev/null
  l=""
  for i in $(seq 1 40); do l=$(adb logcat -d -s BlinkNlu:I | grep -m1 '{'); [ -n "$l" ] && break; sleep 0.25; done
  echo "${l#*: }" >> "$2"
done 3< "$1"
adb shell am force-stop com.blink.launcher
