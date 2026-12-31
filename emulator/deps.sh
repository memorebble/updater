#!/bin/bash
# deps.sh ARCH : static libs for Android in and/pfx-ARCH
set -e; ARCH=$1; A=${WORK:?}; TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin; P=$A/pfx-$ARCH; T=$ARCH-linux-android; API=28; W=$A/w-$ARCH; mkdir -p $P/{lib/pkgconfig,include} $W/{ffi,pcre,intl}
export PATH=$A/venv/bin:/usr/bin:/bin CC=$TC/$T$API-clang AR=$TC/llvm-ar RANLIB=$TC/llvm-ranlib STRIP=$TC/llvm-strip CFLAGS="-O2 -fPIC"
[ -f $P/lib/libffi.a ] || (cd $W/ffi; $A/src/libffi-3.4.6/configure -q --host=$T --prefix=$P --disable-shared --enable-static --disable-docs --disable-exec-static-tramp --disable-multi-os-directory; make -s -j2 install) > $W/ffi.log 2>&1 &
[ -f $P/lib/libpcre2-8.a ] || (cd $W/pcre; $A/src/pcre2-10.42/configure -q --host=$T --prefix=$P --disable-shared --enable-static; make -s -j2 install-libLTLIBRARIES install-includeHEADERS install-nodist_includeHEADERS install-pkgconfigDATA) > $W/pcre.log 2>&1 &
cat > $P/include/libintl.h <<'H'
#pragma once
#ifdef __cplusplus
extern "C" {
#endif
#define FA(n) __attribute__((format_arg(n)))
char *gettext(const char *) FA(1); char *dgettext(const char *, const char *) FA(2); char *dcgettext(const char *, const char *, int) FA(2);
char *ngettext(const char *, const char *, unsigned long) FA(1) FA(2); char *dngettext(const char *, const char *, const char *, unsigned long) FA(2) FA(3);
char *textdomain(const char *); char *bindtextdomain(const char *, const char *); char *bind_textdomain_codeset(const char *, const char *);
#ifdef __cplusplus
}
#endif
H
cat > $W/intl/i.c <<'H'
#include <libintl.h>
#define R(x) return (char *)(x)
char *gettext(const char *m){R(m);} char *dgettext(const char *d,const char *m){R(m);} char *dcgettext(const char *d,const char *m,int c){R(m);}
char *ngettext(const char *a,const char *b,unsigned long n){R(n==1?a:b);} char *dngettext(const char *d,const char *a,const char *b,unsigned long n){R(n==1?a:b);}
char *textdomain(const char *d){R(d);} char *bindtextdomain(const char *d,const char *p){R(p);} char *bind_textdomain_codeset(const char *d,const char *c){R(c);}
H
$CC $CFLAGS -I$P/include -c $W/intl/i.c -o $W/intl/i.o; $AR rcs $P/lib/libintl.a $W/intl/i.o
wait %1; wait %2
cat > $W/cross.ini <<I
[binaries]
c = '$CC'
cpp = '$CC++'
ar = '$AR'
strip = '$STRIP'
pkg-config = '/usr/bin/pkg-config'
[built-in options]
c_args = ['-I$P/include']
c_link_args = ['-L$P/lib']
cpp_args = ['-I$P/include']
cpp_link_args = ['-L$P/lib']
[properties]
pkg_config_libdir = '$P/lib/pkgconfig'
[host_machine]
system = 'android'
cpu_family = '$ARCH'
cpu = '$ARCH'
endian = 'little'
I
unset CC AR RANLIB STRIP CFLAGS
meson setup --wipe $W/glib $A/src/glib-2.84.4 --cross-file $W/cross.ini --prefix $P -Ddefault_library=static -Dbuildtype=release -Dtests=false -Dintrospection=disabled -Dnls=disabled -Dlibmount=disabled -Dselinux=disabled -Dman-pages=disabled -Ddtrace=disabled -Dsystemtap=disabled -Dsysprof=disabled -Dglib_debug=disabled -Dlibelf=disabled -Dxattr=false --wrap-mode=nodownload > $W/glib.log 2>&1 || meson setup $W/glib $A/src/glib-2.84.4 --cross-file $W/cross.ini --prefix $P -Ddefault_library=static -Dbuildtype=release -Dtests=false -Dintrospection=disabled -Dnls=disabled -Dlibmount=disabled -Dselinux=disabled -Dman-pages=disabled -Dglib_debug=disabled -Dlibelf=disabled -Dxattr=false --wrap-mode=nodownload > $W/glib.log 2>&1
ninja -j2 -C $W/glib install >> $W/glib.log 2>&1
