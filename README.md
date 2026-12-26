# 按键增强 · HyperOS 4

面向 HyperOS 4（Android 17 / API 37）的 libxposed API 102 模块，参考 `Xiaomi18Fold_FullAOD_LSPosed` 的工程结构。设置界面使用 Miuix Compose，包名为 `com.redstar.hyperos.vkenh`。当前测试机为 Xiaomi 18 Fold（lhasa）。

## 使用

在 LSPosed 中启用模块并选择 **系统框架（`system`）**。`android` 不能替代这个作用域。打开“按键增强”，点顶部状态卡查看系统框架、音量键和指纹双击的加载情况。右上角可以刷新状态或打开使用说明。设置自动保存，不用手动重载。

首页沿用 [WiFi 交互增强](https://github.com/RedSTARO/HyperOSWiFiEnhance_LSPosed) 的 Miuix 布局，宽屏时自动分栏。“更多 → 外观”可选跟随系统、浅色或深色，仅影响本应用。关闭总开关会保留分项配置。“关于模块”中的诊断信息仅在手动点击时复制，不会自动上传。

- **音量键**：播放器正在播放且支持对应切歌命令时，默认长按音量＋下一曲、音量－上一曲，可反转。时长可设为 300–1200 毫秒，默认 500 毫秒。一次长按只切一首，短按在松开时调节一次音量。暂停、通话或会话不支持对应操作时交给系统处理。
- **切歌触感**：默认开启，发送上一曲或下一曲命令时轻震一次。短按调音量和播放 / 暂停不震。遵循系统触感开关。lhasa 使用硬件的 `EFFECT_TICK`，支持组合振动的设备使用低强度 `PRIMITIVE_TICK`。
- **侧边指纹**：只支持双击。选择“侧边指纹 → 双击触摸 → 播放 / 暂停”，解锁后在指纹区轻触两次即可控制播放，不要按下电源键。也可选相机、手电筒、下一曲、上一曲、静音切换、清除通知或通知面板。双击与音量键独立，选择“不接管”即保留系统操作。
- **双击无响应时**：点顶部状态卡，检查“模块状态”中的指纹双击记录。部分固件需要先在 HyperOS 设置中给指纹双击指定一项原生操作，才会发出双触事件。模块不修改系统设置。

## 实现与权限

支持 RedSTAR 管理器 v1 接口。同签名管理器可以调整音量键、触感、双击动作与模块外观，不触发任何按键动作或框架重启。通过“显示桌面图标”可隐藏或恢复子模块入口，隐藏后仍可通过 RedSTAR 或 LSPosed 打开。原来的系统状态接口不向管理器开放。

`HyperKeysModule` 在系统启动时使用 `onSystemServerStarting` 的类加载器，热重载时使用系统上下文的类加载器。`autoHotReload=true` 允许已加载且同意热更新的旧版在覆盖安装时替换；不能保证首次安装就能注入已运行的进程。更新时注销旧版的观察者和媒体、输入监听器，并清理定时任务。

- 音量键优先拦截 `MiuiPhoneWindowManager.interceptKeyBeforeQueueing`，回退到 `PhoneWindowManager`。按键线程只读取缓存并判定事件。`MediaKeys` 跟踪实际接收媒体按键的会话，通过 `AudioManager` 发送完整 DOWN / UP，不操作系统的广播唤醒锁。
- 指纹双击优先接入 `MiuiFingerPrintTapListener$H.handleMessage`，处理通过系统防误触检查的 `fingerprint_double_tap` 消息。系统快捷入口不可用时，只接受厂商、产品和设备名匹配的 `uinput-xiaomi` 发出的 `BTN_C`（306）双触事件。动作只在主用户完成设置、亮屏、解锁后派发。不访问指纹模板或认证数据。
- `ModuleContentProvider` 校验 UID。只有设置应用可改配置，只有系统可上报运行状态；ADB 仅提供只读诊断。`ContentObserver` 通知工作线程读取配置快照，状态页同时核对 LSPosed 运行目标、进程 PID 和实际手势上报。

## 构建与验证

需要 JDK 21、Gradle 9.4.1、Android SDK 37 和 Build Tools 37.0.0。可用 `JAVA_HOME` 和 `GRADLE` 指定本地 JDK 和 Gradle 可执行文件。

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
scripts/deploy.sh "$TEST_SERIAL"
adb -s "$TEST_SERIAL" shell content call --uri content://com.redstar.hyperos.vkenh.provider --method get_hook_active
adb -s "$TEST_SERIAL" shell logcat -d -s HyperKeys
```

请用 `adb devices` 选择测试设备并设置 `TEST_SERIAL`。部署脚本也接受 `ANDROID_SERIAL`，不指定设备则退出。脚本只构建和安装，不改作用域，不重启设备、系统框架或 LSPosed，不读写 LSPosed 数据库。设备操作约定见 [AGENTS.md](AGENTS.md)。

`volume` 和 `doubleTap` 表示对应入口是否可用，`nativeTap` 表示系统双击操作是否已设置，`seenTap` 表示本次加载后是否收到过双击。`outcome=stock` 表示交由系统处理，`outcome=sent` 表示自定义请求已发出，最终效果还需结合播放器或系统界面验证。

### lhasa 验证记录

- 设置页能双向滚动，横屏可打开单选框、选择和还原动作，未再出现旧弹层的导航分发器异常。
- 网易云音乐播放时，长按两种方向和反转设置均实际改变曲目，媒体音量不变。短按只调音量，歌曲不变。四次切歌命令各对应一条已完成的硬件 `TICK` 记录。
- 双击已验证实际控制播放 / 暂停，系统铃声模式未随之切换。其余快捷动作需要逐项实测。
