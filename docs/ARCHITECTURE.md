# 加载与配置

ModuleEntry 保留包加载、就绪回调与插件 ClassLoader 去重。SystemUI 装载 NcLand、NcSpacing、NcBackground 和 SbSignalStack，插件类加载器供 NcHeader 使用。NcGlassBackdrop 将背景缓冲区交给原生合成器。SettingsActivity.Prop 通过 XposedProvider 连接 config 远程偏好，Conf 在作用域进程监听、分发。persist.land. 仅为上游键名前缀，读写前剥离。

|键|默认|
|---|---|
|nc_bigclock|1|
|nc_land_split|1|
|nc_background_mode|1|
|nc_background_sync_cc|1|
|nc_background_mask|20|
|sb_signal_stack|1|
|sb_signal_stack_hide_type|1|
