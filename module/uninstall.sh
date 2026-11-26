#!/system/bin/sh

case "$0" in
  */*) MODDIR=${0%/*} ;;
  *) MODDIR=. ;;
esac
cd -P "$MODDIR" || exit 1
MODDIR=$PWD
DATA_DIR=/data/adb/taildroid
TAILDROID_MODDIR="$MODDIR" TAILDROID_DATA_DIR="$DATA_DIR" \
  "$MODDIR/bin/taildroid-ctl" stop || exit 1

if [ "${TAILDROID_PURGE_STATE:-0}" = 1 ]; then
  rm -rf "$DATA_DIR/state"
fi
