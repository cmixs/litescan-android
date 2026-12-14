#!/bin/bash
set -eu
cd "$(dirname "$0")"
sdk=${SDK:-/tmp/sdk}
out=$(mktemp -d)
java -jar "$sdk/ecj.jar" -1.8 -proc:none -cp "$sdk/zxing.jar" -d "$out" src/Decoder.java test/DecodeTest.java
java -cp "$out:$sdk/zxing.jar" tw.litescan.pocket.DecodeTest
