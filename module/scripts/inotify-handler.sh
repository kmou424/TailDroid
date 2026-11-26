#!/system/bin/sh

exec 9>&-
[ "${3:-}" = disable ] || exit 0
export TAILDROID_MODDIR=$2

case "$1" in
  n) exec "$2/bin/taildroid-ctl" stop ;;
  d) exec "$2/bin/taildroid-ctl" start ;;
esac
