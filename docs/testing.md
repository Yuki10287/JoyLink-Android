# 测试方法与验收记录

[返回首页](../README.md) · [开发指南](development.md)

## 0.9.2 验证结果

应用版本为 0.9.2（versionCode 15），对应源码 [923e7bd](https://github.com/Yuki10287/JoyLink-Android/commit/923e7bd85f04b6ecc0bd33342e55a7535ccb60f9)。

| 日期 | 验证项目 | 结果 |
| --- | --- | --- |
| 2026-12-13 | 独立源码副本，使用缓存离线构建 | 调试 APK 和测试 APK 构建成功，6 项单元测试全部通过。Lint 无错误，保留 47 条警告 |
| 2026-12-08 | Android 模拟器常规回归 | 9 个测试类共 39 项，全部通过 |
| 2026-12-08 | 断网冷启动 | 1 项通过，重新启动后可读写本机备注 |
| 2026-12-08 | 独立本地后端联调 | 1 项通过，覆盖多卡下单、寄回退款和已付款取消两条路径 |
| 2026-12-08 | 0.9.1 覆盖安装到 0.9.2 | 写入与验证两个阶段均通过，收藏备注、购物车条目标识和未勾选状态保持不变 |

设备结果来自 Medium Phone 模拟器（API 37，1080 × 2400）。12 月 8 日的回归在独立测试安装上运行。常规订单写操作使用模拟 HTTP 响应，本地联调使用隔离的 Spring Boot 与 MySQL。未在真实顾客账号上提交线上订单，也未覆盖真机和其他 Android 版本。

## 本机构建和单元测试

先按[开发指南](development.md)配置 JDK 和 Android SDK。在仓库根目录运行下面的 PowerShell 命令，macOS 和 Linux 可将 `.\gradlew.bat` 换成 `sh gradlew`。

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
```

- [CatalogOptionsTest][options] 检查组合筛选和价格排序。[RentalEstimateTest][estimate] 检查租期、金额和多张卡带的费用计算。
- 单元测试报告在 `app/build/reports/tests/testDebugUnitTest/index.html`，Lint 报告在 `app/build/reports/lint-results-debug.html`。
- 已知的 47 条 Lint 警告中有 19 条 `UnusedResources` 和 17 条 `UnusedAttribute`，其他类别合计 11 条。

## 模拟器常规回归

> 使用没有个人数据的专用模拟器。[AppFlowTest][flow] 会移除并重建编号 1 的收藏，覆盖其备注。购物车测试会改动本机清单。以下命令使用仓库默认包名。

把 Android SDK 的 `platform-tools` 加入 PATH。在同一 PowerShell 窗口中确认目标设备，再安装上一步生成的两个 APK。

```powershell
adb devices
$serial = Read-Host '输入专用模拟器的序列号'
$pkg = 'com.joylink.android'
$runner = "$pkg.test/androidx.test.runner.AndroidJUnitRunner"

adb -s $serial install -r .\app\build\outputs\apk\debug\app-debug.apk
adb -s $serial install -r -t .\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
```

两次安装都显示 `Success` 后执行以下命令。按类名选择常规测试，可以单独安排需要切换网络、启动后端或安装旧版本的用例。

```powershell
$classes = @(
    'DatabaseContractTest', 'AppFlowTest', 'CartFlowTest', 'RentalFlowTest',
    'RentalOrdersContractTest', 'OrderDetailPresentationTest', 'OrderArtworkContractTest',
    'RentalLifecycleTest', 'RentalStateRecoveryTest'
)
$cases = ($classes | ForEach-Object { "$pkg.$_" }) -join ','
adb -s $serial shell am instrument -w -r -e class $cases $runner
```

0.9.2 的预期结果为 `OK (39 tests)`。如果购物车测试在选游戏时失败，先检查目录里是否至少有三款可租、可按名称唯一搜索且尚未加入购物车的游戏。

| 用例 | 项数 | 检查内容 |
| --- | ---: | --- |
| [DatabaseContractTest][db] | 7 | 在独立临时数据库中验证目录和收藏读写 |
| [AppFlowTest][flow] | 2 | 列表位置、搜索、详情、收藏、备注和页面重建 |
| [CartFlowTest][cart] | 2 | 心愿单加购、三张卡带切换勾选、租期边界和合并结算预览 |
| [RentalFlowTest][rent] | 1 | 从单卡费用试算进入登录入口 |
| [RentalOrdersContractTest][contracts] | 12 | 账号、地址、会话、CSRF、订单分页、库存不足、断线恢复、支付和归还 |
| [OrderDetailPresentationTest][present] | 2 | 在订单列表中展开卡带，随状态更新费用、物流和操作 |
| [OrderArtworkContractTest][art] | 2 | 封面按游戏编号匹配，兼容乱序和旧响应 |
| [RentalLifecycleTest][lifecycle] | 4 | 地址与账号资料草稿、登录请求重建、密码不写入保存状态 |
| [RentalStateRecoveryTest][recovery] | 7 | 重新登录后恢复地址、切换顾客、失效地址和归还草稿 |

页面重建用例使用 `ActivityScenario.recreate()`。重新登录恢复地址的用例通过新建 Repository 和恢复 `SavedStateHandle` 模拟进程重建，未覆盖系统回收进程的所有方式。

## 需要单独运行的用例

以下命令沿用上面的 `$serial`、`$pkg` 和 `$runner`。未传入对应启用参数时，这些用例会跳过。

### 断网冷启动

先运行 [AppFlowTest][flow] 并确认通过。若刚完成常规回归，可以直接继续。保留应用数据，在模拟器中关闭 Wi-Fi 和移动数据并确认没有可用网络，再执行以下命令。

```powershell
adb -s $serial shell am force-stop $pkg
adb -s $serial shell am instrument -w -r -e class "$pkg.ColdStartTest" -e offlineColdStart true $runner
```

[ColdStartTest][cold] 从磁盘读取上一步保存的备注，在界面上修改，再从数据库核对并移除测试收藏。完成后恢复模拟器原来的网络设置。

### 本地后端联调

[LocalBackendFlowTest][local] 需要单独准备 JoyLink 后端、临时数据库、测试管理员和本地邮件替身。Android 仓库不包含这套后端环境。测试数据需要满足用例中的游戏编号、价格和库存断言。

仅接受 `https://10.0.2.2:端口` 形式的模拟器宿主机地址。把地址放入环境变量 `JOYLINK_TEST_URL`，将服务端叶证书的 SHA-256 指纹（64 位小写十六进制，无分隔符）放入 `JOYLINK_TEST_PIN`。测试单独注入连接，不会改动应用的正式服务地址。

```powershell
adb -s $serial shell am instrument -w -r -e class "$pkg.LocalBackendFlowTest" `
    -e localBackend $env:JOYLINK_TEST_URL -e localBackendPin $env:JOYLINK_TEST_PIN $runner
```

12 月 8 日联调用真实后端接口完成管理员发货和归还确认，邮件由本地替身处理。原确认编号再次核对时返回同一订单，未结算的购物车条目仍然存在。

| 测试订单 | 结果 | 数据库核对 |
| --- | --- | --- |
| 两张卡带租 7 天 | 已完成，合计 171.50 元 | 退回押金 140.00 元 |
| 一张卡带，支付后取消 | 已取消，合计 61.00 元 | 全额退回 61.00 元 |

最终两款游戏各有 2 份库存，占用量均为 0。金额仅对应本轮测试数据。

### 覆盖安装

[UpgradePersistenceTest][upgrade] 需要另一个干净的测试安装。准备 [0.9.1](https://github.com/Yuki10287/JoyLink-Android/commit/8d47bd892f752d8b51c25288175f779b393d29da) 和 0.9.2 两份同包名、同签名的应用 APK，以及包含此测试类的 **0.9.2 测试 APK**。两个阶段使用同一台模拟器。

1. 在该模拟器上先安装 0.9.1 应用和 0.9.2 测试 APK，并更新 `$serial`。
2. 在 0.9.2 工程根目录依次运行下面三条命令。写入测试数据后直接覆盖安装，期间保留应用数据。

```powershell
adb -s $serial shell am instrument -w -r -e class "$pkg.UpgradePersistenceTest#seedPreviousVersion" -e upgradePhase seed $runner
adb -s $serial install -r .\app\build\outputs\apk\debug\app-debug.apk
adb -s $serial shell am instrument -w -r -e class "$pkg.UpgradePersistenceTest#installedUpgradeKeepsNotesCartAndSelection" -e upgradePhase verify $runner
```

每个阶段应各通过 1 项测试。验证阶段还会打开升级后的心愿单，检查原备注是否可见。

[options]: ../app/src/test/java/com/joylink/android/data/CatalogOptionsTest.kt
[estimate]: ../app/src/test/java/com/joylink/android/data/RentalEstimateTest.kt
[db]: ../app/src/androidTest/java/com/joylink/android/DatabaseContractTest.kt
[flow]: ../app/src/androidTest/java/com/joylink/android/AppFlowTest.kt
[cart]: ../app/src/androidTest/java/com/joylink/android/CartFlowTest.kt
[rent]: ../app/src/androidTest/java/com/joylink/android/RentalFlowTest.kt
[contracts]: ../app/src/androidTest/java/com/joylink/android/RentalOrdersContractTest.kt
[present]: ../app/src/androidTest/java/com/joylink/android/OrderDetailPresentationTest.kt
[art]: ../app/src/androidTest/java/com/joylink/android/OrderArtworkContractTest.kt
[lifecycle]: ../app/src/androidTest/java/com/joylink/android/RentalLifecycleTest.kt
[recovery]: ../app/src/androidTest/java/com/joylink/android/RentalStateRecoveryTest.kt
[cold]: ../app/src/androidTest/java/com/joylink/android/ColdStartTest.kt
[local]: ../app/src/androidTest/java/com/joylink/android/LocalBackendFlowTest.kt
[upgrade]: ../app/src/androidTest/java/com/joylink/android/UpgradePersistenceTest.kt
