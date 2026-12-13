# Dispenser Visual (Fabric, Minecraft 26.3)

Client-side only. Nothing changes on the server; you just *see* a different item come out.

## Use
1. Look at a dispenser (or dropper) and press **B** (Open Dispenser Visual Menu).
2. Search and click an item. That dispenser now shows that item whenever it fires.
3. Press **V** (Toggle Dispenser Visuals) any time to switch the effect on/off.
4. Optional: "Only if item inside" makes the visual apply only while your chosen item is
   actually in that dispenser. Open the dispenser once so the mod can see its contents.

Both keys can be changed in Options > Controls > Dispenser Visual.

## Build
Needs JDK 25.
    gradle wrapper --gradle-version 9.6.0
    ./gradlew build
The jar is in build/libs/. Requires Fabric Loader 0.19.5+ and Fabric API 0.160.5+26.3.
