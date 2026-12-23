#!/usr/bin/env bash
# Builds the installer for the system it runs on from the built jar, with a
# Java 17 runtime inside: .deb on Linux, .dmg on macOS, .msi on Windows (in
# Git Bash). The installers are not signed.
#
# usage: package.sh <version>     e.g. package.sh 1.2.0
#
# Run "mvnw package" first. Needs JDK 17 as JAVA_HOME or on the PATH, on
# Linux also fakeroot and binutils, and on Windows WiX 3. The installer goes
# to target/installers.
set -euo pipefail

version=$1
if ! [[ $version =~ ^[1-9][0-9]*\.[0-9]+\.[0-9]+$ ]]; then
  echo "The version must be three numbers, the first not 0: $version" >&2
  exit 2
fi

here=$(cd "$(dirname "$0")" && pwd)
cd "$here/../../.."
packaging=src/main/packaging
bin=${JAVA_HOME:+$JAVA_HOME/bin/}
java_version=$("${bin}jpackage" --version)
if [[ $java_version != 17* ]]; then
  echo "The installers bundle Java 17, but this is $java_version" >&2
  exit 2
fi

input=$(mktemp -d "${TMPDIR:-target}/package-XXXXXX")
trap 'rm -rf "${input:?}"' EXIT
cp target/cocovila-1.0-SNAPSHOT.jar "$input/cocovila.jar"
cp LICENSE.txt "$input/"

# Every module: package code may use any of the JDK, and the modules jpackage
# leaves out by default include the cryptography that https needs.
modules=$("${bin}java" --list-modules | tr -d '\r' | sed 's/@.*//' | grep -v '^jdk\.incubator\.' | paste -sd, -)

arch=$(uname -m)
[[ $arch == aarch64 ]] && arch=arm64
[[ $arch == x86_64 ]] && arch=x64

options=(
  --name CoCoViLa
  --app-version "$version"
  --vendor CoCoViLa
  --description "Compiler Compiler for Visual Languages"
  --copyright "Institute of Cybernetics at Tallinn University of Technology"
  --about-url https://cocovila.github.io/
  --input "$input"
  --main-jar cocovila.jar
  --main-class ee.ioc.cs.vsle.editor.Editor
  --add-modules "$modules"
  --file-associations "$packaging/scheme.properties"
  --dest target/installers
)

mkdir -p target/installers
case $(uname -s) in
  Linux)
    system=linux type=deb
    # linux/CoCoViLa.desktop replaces jpackage's menu entry, which does not
    # pass on the file to open. The libraries are named because jpackage
    # only finds those that are installed here.
    options+=(--icon src/main/resources/images/icon/cocovila-256.png
      --resource-dir "$packaging/linux"
      --linux-package-deps "libxi6, libxtst6, libfontconfig1"
      --linux-package-name cocovila --linux-shortcut
      --linux-menu-group "Development" --linux-app-category devel)
    ;;
  Darwin)
    system=macos type=dmg
    options+=(--icon "$packaging/cocovila.icns" --mac-package-identifier io.github.cocovila)
    ;;
  MINGW* | MSYS* | CYGWIN*)
    system=windows type=msi
    # The upgrade id must never change: by it an installer finds and replaces
    # the version installed before.
    options+=(--icon "$packaging/cocovila.ico"
      --win-per-user-install --win-dir-chooser --win-menu --win-shortcut
      --win-upgrade-uuid 5b0f6f0e-3c0b-4a55-9d53-0f5f8a7c2e61)
    ;;
  *)
    echo "No installer for $(uname -s)" >&2
    exit 2
    ;;
esac

"${bin}jpackage" --type "$type" "${options[@]}"

built=$(find target/installers -maxdepth 1 -iname "cocovila[-_]$version*.$type" | head -1)
result="target/installers/CoCoViLa-$version-$system-$arch.$type"
[[ $built == "$result" ]] || mv "$built" "$result"
echo "$result"
