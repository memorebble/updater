#!/bin/sh
# pack.sh ELF FLASH TARGET : packs a qemu_emery build of the firmware for the live preview.
set -e
mkdir -p "$3"
"${CROSS_COMPILE:-arm-none-eabi-}strip" -o "$3/firmware" "$1"
gzip -9nc "$3/firmware" > "$3/firmware.z"
gzip -9nc "$2" > "$3/flash.z"
rm "$3/firmware"
