#!/usr/bin/env bash
# Starts one of the editors from the built jar and checks that its main window
# appears without uncaught exceptions. Needs an X display (in CI: xvfb-run) and
# xwininfo (x11-utils).
#
# usage: editor-smoke-test.sh <jar> <main-class> <window-title> [timeout-seconds]
set -euo pipefail

jar=$(realpath "$1")
main_class=$2
title=$3
timeout_s=${4:-60}

# The editors write config.xml and generated/ into the working directory.
workdir=$(mktemp -d)
cd "$workdir"

java -cp "$jar" "$main_class" > editor.log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT

fail() {
  echo "$title: $1"
  cat editor.log
  exit 1
}

for ((i = 0; i < timeout_s; i++)); do
  if xwininfo -root -tree | grep -qF "\"$title"; then
    sleep 2 # let startup finish, then look for errors
    if grep -q "Exception in thread" editor.log; then
      fail "window appeared, but an uncaught exception was logged"
    fi
    echo "$title: window appeared after ${i}s"
    exit 0
  fi
  kill -0 "$pid" 2>/dev/null || fail "exited before showing its window"
  sleep 1
done
fail "no window after ${timeout_s}s"
