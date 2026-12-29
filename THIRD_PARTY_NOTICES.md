# 来源与许可

## FucSuperX

基于 [LuZe0y / FucSuperX 4.3.2](https://github.com/LuZe0y/FucSuperX/tree/ecb1fa24ce142a2ea9c6f186474ac1441b6f1651)，遵循 [GNU GPL 第三版](LICENSE)。原项目代码权利归原作者 LuZe0y 和相应贡献者所有。上游鸣谢 [lhsjwz](https://github.com/lhsjwz) 对状态栏等功能的贡献，以及 [一二三四三伍陆染](https://www.coolapk.com/u/36563359) 对白名单适配与 Hook 稳定性的贡献。上游的白名单与桌面等功能未随本版发布。

Origin Lite 维护者于 2026-12-23 基于上述提交精简模块注册、作用域、配置和界面，调整时钟附加分支、信号默认值、双面板壁纸和遮罩，修改清单、资源、编译脚本及文档。保留原有类命名空间。此分支独立维护。图标由维护者指导 AI 生成，维护者确认有权按 GPLv3 提供图标及其各密度版本。

## libxposed

以下库由 [libxposed](https://github.com/libxposed) 发布，均为 102.0.0，适用 [Apache License 2.0](LICENSES/Apache-2.0.txt)。JAR 为官方 AAR 内未修改的 classes.jar，仅文件名不同。API 只用于编译，service 和 interface 经 D8 转为 DEX 随 APK 分发。对应的 AAR、POM 和源码包可在下列 Maven Central 目录取得。

|构件与源码|官方发布目录|本地 JAR SHA-256|
|---|---|---|
|[libxposed-api-102.jar](https://github.com/libxposed/api)|[api](https://repo.maven.apache.org/maven2/io/github/libxposed/api/102.0.0/)|a515dd7a53cd7a47c05e101dff77d61acb3091a97b20a885b9ea3494412db985|
|[libxposed-interface-102.jar](https://github.com/libxposed/service)|[interface](https://repo.maven.apache.org/maven2/io/github/libxposed/interface/102.0.0/)|08711eceb0ffb64cbade3536fa7bb48a5fe3420dfdb1e3edde12cea006ae207f|
|[libxposed-service-102.jar](https://github.com/libxposed/service)|[service](https://repo.maven.apache.org/maven2/io/github/libxposed/service/102.0.0/)|b07bc86b9da1e9adc4fd967d5f27a37f1907e8234594a20e6928c78981f0f37f|

## 外部环境

[LSPosed](https://github.com/LSPosed/LSPosed) 由用户独立安装。Android SDK、JDK、厂商系统及插件不随包提供。上游曾使用 [DexKit](https://github.com/LuckyPray/DexKit)，此分支已移除 DexKit、Kotlin 标准库和 FlatBuffers。stubs 仅用于编译，不打入应用。再分发 APK 时请一并提供对应完整源码、许可和修改说明。
