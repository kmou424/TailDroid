#!/system/bin/sh

case "$0" in
  */*) MODDIR=${0%/*} ;;
  *) MODDIR=. ;;
esac
cd -P "$MODDIR" || exit 1
export TAILDROID_MODDIR="$PWD"
exec "$TAILDROID_MODDIR/bin/taildroid-ctl" supervise
