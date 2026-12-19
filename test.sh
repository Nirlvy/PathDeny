#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d "$dir" src/io/github/nirlvy/pathdeny/{Policy,Gate,Selection,Cleanup}.java tests/PolicyTest.java
java -Djava.io.tmpdir="$dir" -cp "$dir" io.github.nirlvy.pathdeny.PolicyTest
