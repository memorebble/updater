# The live preview

The watch on the home screen is the real firmware in an emulator, which the app
runs as a program of its own.

- `app/src/main/jniLibs/arm64-v8a/libwatch.so` is QEMU for Android 9 and later.
  It is a program, but Android only unpacks files that are named like a library.
- `app/src/main/assets/watch` is the firmware and the flash memory it starts
  with.
- `app/src/main/assets/clips` are recordings of the demo, for phones that can't
  run the emulator.

## New firmware

Build [Memorebble](https://github.com/memorebble/memorebble-os) for
`qemu_pebble/m33` with the resources of `qemu_emery`. Then:

    emulator/pack.sh BUILD/pebbleos.elf BUILD/qemu_spi_flash.bin app/src/main/assets/watch
    WATCH_EMULATOR=... RECORD_CLIPS=$PWD/app/src/main/assets/clips \
        ./gradlew testDebugUnitTest --tests '*WatchTest.recordsTheDemo' --rerun

To try other firmware, put its files and recordings in `app/src/debug/assets`.
Git ignores that folder and release builds never contain it. For recordings of
it, add `WATCH_FILES=src/debug/assets/watch`.

## New emulator

From https://github.com/coredevices/qemu at
`fc9148d595ccb9bc060a6b444c80697682546370` with `android.patch`, glib 2.84.4,
libffi 3.4.6 and PCRE2 10.42. Put the four in `$WORK/qemu` and `$WORK/src`, with
meson in `$WORK/venv`, set `NDK` to version r29 of the Android NDK, and run:

    export WORK=... NDK=...
    emulator/deps.sh aarch64
    PIE=--enable-pie emulator/qemu.sh aarch64
    ninja -C $WORK/q-aarch64 qemu-system-arm

Strip the result with `llvm-strip`. For the tests on a computer, build it for
`x86_64` with `emulator/qemu.sh x86_64 -static --static`, and give its path in
`WATCH_EMULATOR`. Tests that need it are skipped without.

QEMU is under the GNU General Public License, version 2. Whoever gets the app
must be able to get this folder and the sources above too.
