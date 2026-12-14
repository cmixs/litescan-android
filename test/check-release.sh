#!/bin/bash
# Verify the optimized DEX, since unshrunk JVM tests cannot catch removed values().
set -euo pipefail
bt=${BT:-${SDK:-/tmp/sdk}/android-15}
"$bt/dexdump" "${1:-LiteScan.apk}" | awk '
function check() {
    if (enumClass && !values) {
        print "Missing values() in " descriptor > "/dev/stderr"
        failed=1
    }
}
/Class descriptor/ {check(); descriptor=$NF; enumClass=values=0}
/Superclass .*Ljava\/lang\/Enum;/ {enumClass=1; count++}
/name .*\047values\047/ {values=1}
END {check(); if (!count || failed) exit 1; print "Checked " count " release enums"}
'
