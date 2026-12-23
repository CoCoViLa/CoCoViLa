#!/usr/bin/env bash
# Opens a scheme file the way a double click does, on a system CoCoViLa was
# installed on, and checks that the Scheme Editor opened it: ended with
# SIGTERM, the editor saves its open tabs to ~/.cocovila/session.xml.
# On Linux it needs an X display (in CI: xvfb-run) and gio, which GNOME and
# others open files with; xdg-open does not know the file's type without a desktop.
#
# usage: installer-smoke-test.sh <scheme file> [timeout-seconds]
set -euo pipefail

scheme=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
timeout_s=${2:-60}
session="$HOME/.cocovila/session.xml"

if [[ -e $session ]]; then
  echo "This would change your own settings: $session exists" >&2
  exit 2
fi

case $(uname -s) in
  Darwin)
    program=/Applications/CoCoViLa.app/Contents/MacOS/CoCoViLa
    runtime=/Applications/CoCoViLa.app/Contents/runtime/Contents/Home
    open=(open)
    ;;
  *)
    program=/opt/cocovila/bin/CoCoViLa
    runtime=/opt/cocovila/lib/runtime
    open=(gio open)
    ;;
esac

# schemes are compiled against the Java classes that ecj reads through it
[[ -f $runtime/lib/jrt-fs.jar ]] || { echo "The Java runtime has no lib/jrt-fs.jar"; exit 1; }

"${open[@]}" "$scheme"

pid=
for ((i = 0; i < timeout_s; i++)); do
  pid=$(pgrep -f "^$program" | head -1) && [[ -n $pid ]] && break
  sleep 1
done
[[ -n $pid ]] || { echo "The scheme file did not start $program"; exit 1; }
echo "Started: $(ps -o args= -p "$pid")"

sleep 15 # nothing tells from outside that the scheme is open
kill -TERM "$pid"
for ((i = 0; i < 20; i++)); do
  kill -0 "$pid" 2> /dev/null || break
  sleep 0.5
done

if grep -qF "$(basename "$scheme")" "$session"; then
  echo "The scheme was open, and the session was saved"
else
  echo "The scheme is not in the saved session:"
  cat "$session" || true
  exit 1
fi
