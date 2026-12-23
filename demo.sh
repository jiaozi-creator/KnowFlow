#!/bin/sh
set -eu
cd "$(dirname "$0")"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d "$out" backend/src/main/java/com/knowflow/agent/ReviewEngine.java backend/src/main/java/com/knowflow/agent/Fusion.java backend/src/main/java/com/knowflow/agent/RuntimePolicy.java demo/Scenario.java demo/RankBench.java
java -cp "$out" Scenario
java -cp "$out" RankBench
