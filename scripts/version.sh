#!/usr/bin/env bash
# Prints Quado's version (gradle.properties, quado.version); --build prints the build number.
cd "$(dirname "$0")/.."
key=quado.version; [ "${1:-}" = "--build" ] && key=quado.build
grep -oP "^$key=\K.*" gradle.properties
