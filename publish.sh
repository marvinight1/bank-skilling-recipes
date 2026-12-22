#!/bin/sh
# Build the plugin and drop it into the test copy's live-update folder (the running test copy reloads it).
# The test build is named "Bank Skilling - Recipes (Beta)" so it's easy to tell apart from the Plugin Hub version;
# it's built from a temporary copy, so the real source (and what ships) keeps the normal name.
set -e
cd "$(dirname "$0")"
export JAVA_HOME=~/jdk/jdk-17.0.21+9
./gradlew -q test
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
tar --exclude=./build --exclude=./.gradle --exclude=./.git -cf - . | tar -xf - -C "$TMP"
sed -i 's/name = "Bank Skilling - Recipes",/name = "Bank Skilling - Recipes (Beta)",/' \
	"$TMP/src/main/java/com/marvinight/bankexpansion/BankWindowExpansionPlugin.java"
grep -q 'name = "Bank Skilling - Recipes (Beta)",' "$TMP/src/main/java/com/marvinight/bankexpansion/BankWindowExpansionPlugin.java"
(cd "$TMP" && ./gradlew -q jar)
cp "$TMP/build/libs/bank-window-expansion-1.0.jar" /mnt/claude-share/bank-window-expansion-test/plugin/bank-window-expansion.jar
echo "published (beta) $(date +%H:%M)"
