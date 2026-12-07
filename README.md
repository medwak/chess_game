# Royal Chess

A native Android chess game written in Java. All artwork and sounds are generated in code.

## Features

- Play against the computer (Easy, Medium, Hard) or two players on one phone
- Castling, en passant, promotion, checkmate and draw rules
- Walnut, Emerald and Sapphire boards
- Undo, hint, board flip, sound and automatic game saving

Requires Android 5.0 or later.

## Build

On Ubuntu, with a JDK installed:

    sudo apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23
    sh build.sh

This produces `RoyalChess.apk`. If `royalchess.keystore` is missing, the script creates one.
Keystores are ignored by git. Keep yours safe: an update must be signed with the same key
to install over an existing copy.

## Test the rules engine

    javac -d build/test src/com/isaac/royalchess/Engine.java test/EngineTest.java
    java -cp build/test EngineTest

## Layout

- `src/com/isaac/royalchess/Engine.java`: rules and computer opponent
- `src/com/isaac/royalchess/Art.java`: board and piece artwork
- `src/com/isaac/royalchess/Ui.java`: screens, animation and touch
- `src/com/isaac/royalchess/MainActivity.java`: Android activity and sound
