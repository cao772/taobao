#!/usr/bin/env bash
# macOS Bash 3.2 compatible. No system package installation or SDK license acceptance.
set -euo pipefail
cd "$(dirname "$0")"
MODE=${1:-check}
case "$MODE" in
  check|build|install) ;;
  *) printf '用法：bash android-mac.sh [check|build|install]\n' >&2; exit 2 ;;
esac
fail() { printf '停止：%s\n' "$*" >&2; exit 1; }
issue() { printf '缺少：%s\n' "$*" >&2; errors=$((errors+1)); }
errors=0
VERSION=8.10.2
SHA=31c55713e40233a8303827ceb42ca48a47267a0ad4bab9177123121e71524c26
CACHE_DIR="${XDG_CACHE_HOME:-$HOME/Library/Caches}/cn.fanbibi.local"
GRADLE="$CACHE_DIR/gradle-$VERSION/bin/gradle"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
if [ -f local.properties ]; then
  hint="$(sed -n 's/^sdk\.dir=//p' local.properties | head -n 1)"
  if [ -n "$hint" ]; then SDK="$hint"; fi
fi
export ANDROID_HOME="$SDK" ANDROID_SDK_ROOT="$SDK"
ADB="$SDK/platform-tools/adb"
printf 'Android SDK  %s\n' "$SDK"
[ -f "$SDK/platforms/android-35/android.jar" ] || issue 'Android SDK Platform 35'
[ -x "$SDK/build-tools/35.0.0/aapt2" ] || issue 'Android SDK Build-Tools 35.0.0'
if [ ! -x "$ADB" ]; then
  if [ "$MODE" = build ]; then printf '提示：构建后如需安装，请补齐 Android SDK Platform-Tools。\n'
  else issue 'Android SDK Platform-Tools（adb）'; fi
fi

JDK=''
for candidate in "${JAVA_HOME:-}" "/Applications/Android Studio.app/Contents/jbr/Contents/Home" \
    "$HOME/Applications/Android Studio.app/Contents/jbr/Contents/Home" \
    "$(/usr/libexec/java_home -v 21 2>/dev/null || true)" \
    "$(/usr/libexec/java_home -v 17 2>/dev/null || true)" \
    "$(/usr/libexec/java_home 2>/dev/null || true)"; do
  [ -n "$candidate" ] && [ -x "$candidate/bin/javac" ] && [ -x "$candidate/bin/java" ] || continue
  major="$("$candidate/bin/java" -XshowSettings:properties -version 2>&1 | awk '/java.specification.version =/ {print $3}' || true)"
  case "$major" in
    17|18|19|20|21|22|23) JDK="$candidate"; break ;;
  esac
done
if [ -z "$JDK" ]; then
  issue 'JDK 17 或 21，可使用 Android Studio 自带 JBR，或设置 JAVA_HOME'
else
  export JAVA_HOME="$JDK" PATH="$JDK/bin:$PATH"
  printf 'JDK  %s\n' "$JAVA_HOME"
fi
[ -s app/src/main/assets/index.html ] || issue 'app/src/main/assets/index.html，解压时请保留完整目录'
if [ -n "$JDK" ] && command -v gradle >/dev/null 2>&1 \
   && gradle --version 2>/dev/null | grep -Fx "Gradle $VERSION" >/dev/null; then
  GRADLE="$(command -v gradle)"
fi
if [ -x "$GRADLE" ]; then
  printf 'Gradle  %s\n' "$GRADLE"
else
  printf '首次构建时将下载 Gradle %s 到用户缓存，并核对官方 SHA-256。\n' "$VERSION"
  for util in curl shasum unzip mktemp; do command -v "$util" >/dev/null 2>&1 || issue "$util"; done
fi
if [ "$errors" -gt 0 ]; then
  fail '请用 Android Studio 的 SDK Manager 补齐上述项目，再重新运行。'
fi
if [ "$MODE" = check ]; then
  printf '本地工具检查通过。未下载依赖、构建或连接设备。\n'
  exit 0
fi

if [ ! -x "$GRADLE" ]; then
  mkdir -p "$CACHE_DIR"
  TEMP="$(mktemp -d "$CACHE_DIR/tmp.XXXXXX")"
  trap 'rm -rf -- "$TEMP"' EXIT
  curl --fail --location --show-error --retry 2 --connect-timeout 25 \
    --proto '=https' --proto-redir '=https' \
    "https://services.gradle.org/distributions/gradle-$VERSION-bin.zip" --output "$TEMP/dist.zip"
  actual="$(shasum -a 256 "$TEMP/dist.zip" | awk '{print $1}')"
  [ "$actual" = "$SHA" ] || fail 'Gradle 校验失败，未运行下载文件。'
  unzip -q "$TEMP/dist.zip" -d "$TEMP"
  [ ! -e "$CACHE_DIR/gradle-$VERSION" ] || fail '已有不完整的 Gradle 缓存，请检查缓存目录。'
  mv "$TEMP/gradle-$VERSION" "$CACHE_DIR/"
fi

"$GRADLE" --no-daemon --console=plain :app:assembleDebug
APK="$PWD/app/build/outputs/apk/debug/app-debug.apk"
[ -s "$APK" ] || fail '未找到调试 APK。'
printf '已构建  %s\n' "$APK"
if [ "$MODE" = build ]; then exit 0; fi

# Do not target a Wi-Fi device, emulator, unauthorised phone or ambiguous list.
devices="$("$ADB" devices)"
count="$(printf '%s\n' "$devices" | awk 'NR>1 && NF>=2 {n++} END {print n+0}')"
[ "$count" = 1 ] || fail '请只连接一台已授权的安卓手机，并关闭模拟器或其他调试连接。'
serial="$(printf '%s\n' "$devices" | awk 'NR>1 && $2=="device" {print $1}')"
case "$serial" in
  ''|emulator-*|*:*|*._adb-tls-connect._tcp*) fail '请解锁手机，通过 USB 连接并确认此 Mac 的调试授权。' ;;
esac
usb="$("$ADB" -d get-serialno 2>/dev/null || true)"
[ "$usb" = "$serial" ] || fail '唯一设备未通过 USB 校验。'
"$ADB" -s "$serial" install -r "$APK"
printf '已安装饭比比调试版，请从手机桌面打开。\n'
