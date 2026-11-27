#!/system/bin/sh

case "$0" in
  */*) MODDIR=${0%/*} ;;
  *) MODDIR=. ;;
esac
cd -P "$MODDIR" || exit 1
export TAILDROID_MODDIR=$PWD
DATA_DIR=${TAILDROID_DATA_DIR:-/data/adb/taildroid}
RUN_DIR=$DATA_DIR/run
umask 077
mkdir -p "$RUN_DIR" || exit 1
exec >>"$RUN_DIR/service.log" 2>&1

wait_for_boot() (
  [ "$(getprop sys.boot_completed)" = 1 ] && exit 0
  boot_dir=$(mktemp -d "$RUN_DIR/.boot.XXXXXX") || exit 1
  log_pid=
  trap 'if [ -n "$log_pid" ]; then kill "$log_pid" 2>/dev/null; wait "$log_pid" 2>/dev/null; fi
          rm -f "$boot_dir/events"; rmdir "$boot_dir"' EXIT
  mkfifo "$boot_dir/events" || exit 1
  # Boot log activity prompts a property check; the property itself is authoritative.
  logcat -b system -b events -T 1 >"$boot_dir/events" &
  log_pid=$!
  timeout 180 /system/bin/sh -c '
        {
            [ "$(getprop sys.boot_completed)" = 1 ] && exit 0
            while IFS= read -r event; do
                [ "$(getprop sys.boot_completed)" = 1 ] && exit 0
            done
        } <"$1"
        exec sleep 180
    ' sh "$boot_dir/events"
  [ "$(getprop sys.boot_completed)" = 1 ]
)

lock_watcher() {
  if command -v flock >/dev/null 2>&1; then
    flock -n 9
    return
  fi
  for busybox in /data/adb/magisk/busybox /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox; do
    if [ -x "$busybox" ]; then
      "$busybox" flock -n 9
      return
    fi
  done
  printf '%s\n' "flock is unavailable; cannot supervise module toggles"
  return 1
}

# Block redirection keeps FD 9 inheritable under Android mksh (exec N> sets FD_CLOEXEC).
# The watcher holds the lock for its lifetime; each handler closes its inherited copy.
{
  lock_watcher || exit 1
  if ! wait_for_boot; then
    printf '%s\n' "Boot completion was not observed; skipping automatic start"
    boot_ready=false
  else
    boot_ready=true
  fi

  inotifyd "$TAILDROID_MODDIR/scripts/inotify-handler.sh" "$TAILDROID_MODDIR:dn" &
  watcher=$!
  if [ "$boot_ready" = true ] && [ ! -e disable ] && [ ! -e remove ] &&
    [ "$(bin/taildroid-ctl config get AUTO_START)" = true ]; then
    bin/taildroid-ctl start 9>&-
  fi
  wait "$watcher"
} 9>>"$RUN_DIR/watcher.lock"
