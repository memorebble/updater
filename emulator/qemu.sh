#!/bin/bash
# qemu.sh ARCH : configures the emulator for Android
ARCH=$1; A=${WORK:?}; P=$A/pfx-$ARCH; T=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin; mkdir -p $A/q-$ARCH; cd $A/q-$ARCH
printf '#!/bin/sh\nPKG_CONFIG_LIBDIR=%s/lib/pkgconfig exec /usr/bin/pkg-config --static "$@"\n' $P > $A/pc-$ARCH; chmod +x $A/pc-$ARCH
export PKG_CONFIG=$A/pc-$ARCH AR=$T/llvm-ar RANLIB=$T/llvm-ranlib STRIP=$T/llvm-strip NM=$T/llvm-nm OBJCOPY=$T/llvm-objcopy
../qemu/configure --cross-prefix=$T/llvm- --cc=$T/$ARCH-linux-android28-clang --cxx=$T/$ARCH-linux-android28-clang++ --host-cc=gcc --cpu=$ARCH --target-list=arm-softmmu  --without-default-features --enable-tcg --enable-system --enable-fdt=internal $PIE --disable-werror --disable-docs --disable-tools --disable-guest-agent --audio-drv-list= --disable-install-blobs --disable-download  --extra-cflags="-ffile-prefix-map=$A=. -I$P/include -Os -ffunction-sections -fdata-sections" --extra-ldflags="-L$P/lib -Wl,--gc-sections $2" "${@:3}"
