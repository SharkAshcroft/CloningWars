#!/bin/sh
# Runs the Minecraft-free self-tests. Needs a JDK 21 (javac) or a JRE that includes jdk.compiler. From the project root: sh tools/selftest/run.sh
set -e
S=src/main/java/com/clonewars/streamend/skin
OUT=$(mktemp -d)
java -m jdk.compiler/com.sun.tools.javac.Main -d "$OUT" \
  $S/UrlValidator.java $S/SafeHttp.java $S/SkinResult.java $S/SkinStatus.java $S/PngInfo.java $S/SkinCache.java $S/ProviderBackoff.java $S/SkinDiskCache.java \
  src/main/java/com/clonewars/streamend/clone/CloneState.java src/main/java/com/clonewars/streamend/clone/CloneNames.java src/main/java/com/clonewars/streamend/clone/CloneMode.java src/main/java/com/clonewars/streamend/client/render/PixelGrid.java \
  $(find src/main/java/com/clonewars/streamend/ai -name '*.java') src/main/java/com/clonewars/streamend/clone/Aggression.java \
  src/main/java/com/clonewars/streamend/tank/TankLogic.java src/main/java/com/clonewars/streamend/tank/TankPhase.java \
  tools/selftest/SelfTest.java tools/selftest/AiSelfTest.java tools/selftest/TankSelfTest.java
java -cp "$OUT" com.clonewars.streamend.skin.SelfTest
java -cp "$OUT" com.clonewars.streamend.tank.TankSelfTest
java -cp "$OUT" com.clonewars.streamend.ai.AiSelfTest
