#!/bin/sh
set -eu

project_dir=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
test_scratch=$(mktemp -d)
trap 'rm -rf -- "$test_scratch"' EXIT

if [ -n "${JAVA_HOME:-}" ]; then
    jdk_bin=$JAVA_HOME/bin/
elif [ -x '/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/javac' ]; then
    jdk_bin='/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/'
else
    jdk_bin=''
fi

mkdir "$test_scratch/classes"
"${jdk_bin}javac" -encoding UTF-8 -d "$test_scratch/classes" \
    "$project_dir/tests/src/android/content/Context.java" \
    "$project_dir/app/src/main/java/ru/ryukzak/packing/PackingList.java" \
    "$project_dir/tests/src/ru/ryukzak/packing/PackingListTest.java"
"${jdk_bin}java" -cp "$test_scratch/classes" ru.ryukzak.packing.PackingListTest "$test_scratch"
