#!/bin/sh
# Sürüm ve düğme kurallarını bilgisayarda dener: sh kaynak/test.sh
cd "$(dirname "$0")" && J="${JAVA_HOME:-$HOME/Android/jdk17}/bin" && O=../dist/test && mkdir -p $O
"$J/javac" -encoding UTF-8 -d $O launcher/src/com/renstek/gamelauncher/Rules.java launcher/test/RulesTest.java || exit 1
"$J/java" -cp $O com.renstek.gamelauncher.RulesTest
