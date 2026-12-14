#!/bin/bash
set -eu
cd "$(dirname "$0")"
sdk=${SDK:-/tmp/sdk}
out=$(mktemp -d)
java -jar "$sdk/ecj.jar" -17 -proc:none -cp "$sdk/zxing.jar" -d "$out" "${1:-src/Decoder.java}" test/PositionTest.java
java -cp "$out:$sdk/zxing.jar" tw.litescan.pocket.PositionTest "$@"
