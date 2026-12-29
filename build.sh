#!/usr/bin/env bash
# 无 Gradle 构建：javac -> d8 -> aapt2 -> 注入 META-INF/xposed -> zipalign -> apksigner
set -euo pipefail
umask 077
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-$HOME/android-sdk}
BT=$SDK/build-tools/${BUILD_TOOLS:-35.0.0}
AJAR=$SDK/platforms/android-35/android.jar
API=libs/libxposed-api-102.jar
# 模块界面进程用的 LSPosed 服务库（远程偏好，无需 root），打进 dex
SVC=libs/libxposed-service-102.jar:libs/libxposed-interface-102.jar
OUT=build
rm -rf $OUT && mkdir -p $OUT/classes $OUT/dex
echo '[1/6] javac'
# stubs/：隐藏 API 的编译期桩，只放进 classpath，不进 dex（运行时用 framework 里的真类）
mkdir -p $OUT/stubs
javac -nowarn -Xlint:-options -source 17 -target 17 -encoding UTF-8 \
  -cp "$AJAR" -d $OUT/stubs $(find stubs -name '*.java')
javac -nowarn -Xlint:-options -source 17 -target 17 -encoding UTF-8 \
  -cp "$OUT/stubs:$AJAR:$API:$SVC" -d $OUT/classes $(find src -name '*.java')

echo '[2/6] d8'
"$BT"/d8 --release --min-api 31 --lib "$AJAR" --classpath "$API" \
  --output $OUT/dex $(find $OUT/classes -name '*.class') ${SVC//:/ }
ls $OUT/dex | grep -qx classes2.dex && { echo 'd8 产生了多个 dex，打包步骤只处理 classes.dex'; exit 1; }

echo '[3/6] aapt2'
"$BT"/aapt2 compile --dir res -o $OUT/res.zip
"$BT"/aapt2 link -I "$AJAR" --manifest AndroidManifest.xml -o $OUT/base.apk $OUT/res.zip

echo '[4/6] pack dex + META-INF/xposed'
python3 - "$OUT" <<'PY'
import sys, zipfile, shutil
out = sys.argv[1]
shutil.copy(f"{out}/base.apk", f"{out}/unsigned.apk")
with zipfile.ZipFile(f"{out}/unsigned.apk", "a", zipfile.ZIP_DEFLATED) as z:
    z.write(f"{out}/dex/classes.dex", "classes.dex")
    for legal in ("LICENSE", "LICENSES/Apache-2.0.txt", "THIRD_PARTY_NOTICES.md"):
        z.write(legal, "META-INF/" + legal)
    for n in ("module.prop", "java_init.list", "scope.list"):
        z.write(f"xposed/{n}", f"META-INF/xposed/{n}")
PY

echo '[5/6] zipalign'
"$BT"/zipalign -p -f 4 $OUT/unsigned.apk $OUT/aligned.apk

echo '[6/6] apksigner'
# 2026-12-23 Origin Lite：未配置正式签名时只生成一次性测试密钥。
if [[ -n "${KEYSTORE_PATH:-}" ]]; then
  KS="$KEYSTORE_PATH"
  [[ -f "$KS" ]] || { echo "指定的密钥库不存在" >&2; exit 1; }
  export KEYSTORE_PASSWORD="${KEYSTORE_PASSWORD:?Missing KEYSTORE_PASSWORD}"
  export KEY_PASSWORD="${KEY_PASSWORD:-$KEYSTORE_PASSWORD}"
  KEY_ALIAS="${KEY_ALIAS:-origin}"
else
  [[ -z "${KEYSTORE_PASSWORD:-}${KEY_PASSWORD:-}${KEY_ALIAS:-}" ]] || { echo "签名配置不完整，请设置 KEYSTORE_PATH" >&2; exit 1; }
  echo "使用临时签名，仅供测试，无法覆盖正式版"
  KS="$OUT/temporary.p12"
  trap 'rm -f -- "$KS"' EXIT
  KEY_ALIAS=test
  KEYSTORE_PASSWORD=$(python3 -c 'import secrets; print(secrets.token_hex(24))')
  export KEYSTORE_PASSWORD KEY_PASSWORD="$KEYSTORE_PASSWORD"
  keytool -genkeypair -keystore "$KS" -storetype PKCS12 -storepass:env KEYSTORE_PASSWORD \
    -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=Origin Lite Test'
fi
"$BT"/apksigner sign --ks "$KS" --ks-pass env:KEYSTORE_PASSWORD --ks-key-alias "$KEY_ALIAS" --key-pass env:KEY_PASSWORD \
  --out $OUT/OriginLite-v2.0.1.apk $OUT/aligned.apk
"$BT"/apksigner verify $OUT/OriginLite-v2.0.1.apk
unzip -l $OUT/OriginLite-v2.0.1.apk | grep -E 'classes.dex|META-INF/xposed|\.so$'
echo "OK -> $(pwd)/$OUT/OriginLite-v2.0.1.apk"
