#!/bin/sh
# Build the plugin and drop it into the test copy's live-update folder (the running test copy reloads it).
set -e
cd "$(dirname "$0")"
JAVA_HOME=~/jdk/jdk-17.0.21+9 ./gradlew -q test jar
cp build/libs/bank-window-expansion-1.0.jar /mnt/claude-share/bank-window-expansion-test/plugin/bank-window-expansion.jar
echo "published $(date +%H:%M)"
