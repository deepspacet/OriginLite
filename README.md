# Origin Lite

针对 vivo OriginOS 7 的 LSPosed 系统界面模块。基于 [LuZe0y/FucSuperX](https://github.com/LuZe0y/FucSuperX) 精简，保留通知中心、控制中心和状态栏的七项设置。当前版本 **2.0.1**（201），包名为 `io.originlite.module`。本项目由分支维护者独立维护。

## 功能

|区域|功能|默认值|
|---|---|---|
|通知中心|大号居中时钟、横屏左右分栏、使用桌面壁纸|全部开启|
|控制中心|使用桌面壁纸，开关与通知中心独立|开启|
|背景|两面板共用黑色遮罩，0% 至 35%，每档 5%|20%|
|状态栏|双卡信号堆叠、隐藏网络制式|全部开启|

隐藏网络制式依赖信号堆叠。遮罩仅作用于启用了桌面壁纸的面板，0% 关闭模块额外遮罩。动态壁纸可能显示静态画面。配置通过 LSPosed 远程偏好传递，界面提供连接状态、保存状态、运行诊断和恢复默认设置。

## 环境与安装

适配目标为 OriginOS 7、Android 17（API 37）、SystemUI 17.0.9.40、SystemUIPlugin 17.0.9.50 和 LSPosed 2.2.3（API 102）。清单最低 API 31，模块最低框架 API 101。最低 API 不代表其他 ROM 或系统版本已经适配。厂商更新可能导致系统界面异常，请先确认有途径禁用模块。

1. 准备已正常运行的 LSPosed 环境，安装自行编译或来自可信来源的 APK。
2. 在 LSPosed 中启用 Origin Lite，作用域仅勾选 **系统界面**（`com.android.systemui`）。插件类通过该进程内的类加载器获取，无需单独勾选插件。
3. 停用原版或功能重复的模块，按自己的 Root 环境重新加载 SystemUI。临时 Root 用户注意重启可能丢失当前环境。
4. 打开 Origin Lite，确认框架已连接后调整设置。异常时先禁用模块并重新加载作用域进程。排查问题可查看 LSPosed 日志中的 FucSuperX 标签，分享日志前请移除个人信息。

## 从源码编译

推荐 Linux 或 WSL，使用 Linux 版 JDK 17 和 Android SDK。还需要 Bash、Python 3、unzip 及 Android SDK Command-line Tools。三个 libxposed JAR 已随源码提供。无需 Android Studio、Gradle 或维护者的签名文件。

在工程根目录执行以下命令。按实际安装位置设置 ANDROID_HOME，确保 java、javac、keytool 均来自 JDK 17。

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-35" "build-tools;35.0.0"
bash build.sh
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose --print-certs build/OriginLite-v2.0.1.apk
```

每次构建清空 build 目录。默认自动生成一次性测试密钥，完成后删除。不同测试构建之间通常无法覆盖安装。仓库提供的 GitHub Actions 也只用临时签名，不自动发布。

### 使用自己的长期签名

需要保留升级能力时，将密钥存放在工程外。下面示例只在第一次生成密钥，密钥库和私钥使用同一密码。

```bash
export KEYSTORE_PATH="$HOME/.config/origin-lite/release.p12"
export KEY_ALIAS=origin
mkdir -p "$(dirname "$KEYSTORE_PATH")"
if [ ! -f "$KEYSTORE_PATH" ]; then
  keytool -genkeypair -storetype PKCS12 -keystore "$KEYSTORE_PATH" -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Origin Lite"
fi
read -rsp "Keystore password: " KEYSTORE_PASSWORD
export KEYSTORE_PASSWORD
bash build.sh
unset KEYSTORE_PASSWORD KEY_PASSWORD KEYSTORE_PATH KEY_ALIAS
```

已有密钥可直接指定路径和别名，私钥密码不同时另设 KEY_PASSWORD。不要将密码写入源码或命令历史。自行签名的 APK 无法直接覆盖不同签名的安装包。请安全备份自己的密钥及密码。

## 致谢与许可

感谢 [LuZe0y](https://github.com/LuZe0y)、[lhsjwz](https://github.com/lhsjwz) 及上游贡献者，感谢 [LSPosed](https://github.com/LSPosed/LSPosed) 和 [libxposed](https://github.com/libxposed)。图标由维护者指导 AI 生成，获维护者授权随项目按 GPLv3 发布。

本项目按 [GNU GPL 第三版](LICENSE) 发布，不提供担保。第三方库保留其原有许可。详见[来源、修改及第三方声明](THIRD_PARTY_NOTICES.md)与[架构说明](docs/ARCHITECTURE.md)。分发 APK 时请在同一发布页面提供对应版本的完整源码和许可。
