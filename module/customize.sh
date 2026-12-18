#!/system/bin/sh

# shellcheck disable=SC2034
SKIPUNZIP=1

package_abi='@PACKAGE_ABI@'
device_abi=$(getprop ro.product.cpu.abi) || abort "Unable to identify device ABI"
[ "$device_abi" = "$package_abi" ] || abort "TailDroid requires $package_abi, device reports $device_abi"

ui_print "- Installing TailDroid"
for entry in module.prop service.sh uninstall.sh bin/tailscaled bin/taildroid-ctl \
  THIRD_PARTY_NOTICES.txt; do
  unzip -o "$ZIPFILE" "$entry" -d "$MODPATH" >&2 || abort "Unable to extract $entry"
done

set_perm_recursive "$MODPATH" 0 0 0755 0644 || abort "Unable to set payload permissions"
for entry in service.sh uninstall.sh bin/tailscaled bin/taildroid-ctl; do
  set_perm "$MODPATH/$entry" 0 0 0755 || abort "Unable to set permissions on $entry"
done
ln -sf tailscaled "$MODPATH/bin/tailscale" || abort "Unable to link tailscale"

init_runtime() (
  umask 077
  DATA_DIR=/data/adb/taildroid
  mkdir -p "$DATA_DIR/state" "$DATA_DIR/run" "$DATA_DIR/taildrop" || exit 1
  [ -e "$DATA_DIR/runtime.conf" ] && exit 0
  defaults=$(mktemp "$DATA_DIR/.runtime.conf.XXXXXX") || exit 1
  trap 'rm -f "$defaults"' EXIT
  TAILDROID_MODDIR="$MODPATH" TAILDROID_DATA_DIR="$DATA_DIR" \
    "$MODPATH/bin/taildroid-ctl" config get >"$defaults" || exit 1
  ln "$defaults" "$DATA_DIR/runtime.conf" 2>/dev/null || [ -f "$DATA_DIR/runtime.conf" ]
)
init_runtime || abort "Unable to initialize TailDroid runtime"

is_companion_self_reinstall() {
  pkg=moe.kmou424.taildroid
  pidof "$pkg" >/dev/null 2>&1 || return 1
  archive_ver=$(sed -n '/^appVersionCode=/p' "$MODPATH/module.prop" |
    head -n 1 | tr -d '\r\n[:space:]')
  if [ -n "$archive_ver" ]; then
    archive_ver=${archive_ver#appVersionCode=}
  else
    archive_ver=$(sed -n 's/^versionCode=//p' "$MODPATH/module.prop" |
      head -n 1 | tr -d '\r\n[:space:]')
  fi
  [ -n "$archive_ver" ] || return 1
  installed_ver=$(dumpsys package "$pkg" 2>/dev/null |
    sed -n 's/^[[:space:]]*versionCode=\([0-9][0-9]*\).*/\1/p' | head -n 1)
  [ "$installed_ver" = "$archive_ver" ] || return 1

  activities=$(dumpsys activity activities 2>/dev/null) || return 1
  top=$(printf '%s\n' "$activities" | grep 'topResumedActivity=' | head -n 1)
  if [ -n "$top" ]; then
    printf '%s\n' "$top" | grep -Eq '[[:space:]]moe\.kmou424\.taildroid/'
  else
    printf '%s\n' "$activities" |
      grep -Eq '(mResumedActivity|ResumedActivity)[=:].*[[:space:]]moe\.kmou424\.taildroid/'
  fi
}

if [ "${BOOTMODE:-false}" = true ]; then
  if is_companion_self_reinstall; then
    ui_print "- Companion app is in the foreground at version $installed_ver; skipping self-reinstall"
  else
    ui_print "- Installing the Companion app"
    APK_SIZE=$(wc -c <"$ZIPFILE") || abort "Unable to determine APK size"
    APK_SIZE=$(printf '%s' "$APK_SIZE" | tr -d '[:space:]')
    pm_rc=0
    pm_out=$(pm install -r -S "$APK_SIZE" <"$ZIPFILE" 2>&1) || pm_rc=$?
    case "$pm_rc:$pm_out" in
      0:Success*) ui_print "- Companion app installed" ;;
      *) abort "! Companion app install failed: $pm_out" ;;
    esac
  fi
fi

ui_print "- TailDroid installed; reboot to activate"
