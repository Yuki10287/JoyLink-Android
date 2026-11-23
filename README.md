# JoyLink Android · 实验三

JoyLink 使用原生安卓界面，沿用暖白底、红色点缀和双列卡带页面。订单页参考 Web 端的卡片布局，按状态展示操作，并将费用与物流分组。0.4.2 版修复下单成功后打开订单详情时可能出现的闪退。

## 租赁流程

1. 从卡带详情进入「试算租赁费用」，选择 3–30 天的租期，默认 3 天。点「核对费用」查看预估租金、押金和合计。
2. 点「继续下单」，使用网页版 JoyLink 的顾客账号登录。选择已有收货地址，或添加收件人、手机号和详细地址。
3. 点「提交订单」后，服务端按当前价格计算订单金额并预占库存。订单详情显示实际金额、状态和支付截止时间。
4. 在底部「订单」查阅本人订单及详情。提交遇到断线时，可从「核对上一笔提交」使用原确认编号恢复。
5. 在订单详情中模拟支付或取消待支付订单。待发货订单也可取消，服务端会模拟退回租金和押金。支付超时后，详情会重新获取服务端状态。
6. 订单发货后可确认收货，开始计算租期。寄回卡带后填写快递单号，整笔订单进入归还中。管理员在网页版确认归还后，详情会显示已完成和模拟退款金额。

## 直接体验

安装 `JoyLink-0.4.2-debug.apk`，打开桌面上的 **JoyLink**。最低支持 Android 8.0（API 26）。这是课程开发用调试安装包，也可用 `:app:assembleDebug` 构建。

1. 在“发现”中浏览、搜索游戏或选择分类。
2. 点击封面查看详情，点击“加入心愿单”。列表的心形按钮也可以收藏或移除。
3. 在详情或心愿单中编辑想玩理由，最多 200 字；保存空白内容可清空备注。
4. 在“心愿单”查看收藏、打开详情或移出清单；移出后可通过短暂显示的“撤销”恢复收藏和原备注。
5. 关闭应用后重新打开，收藏与备注仍保存在设备中；断网时也能查看和编辑。

## 当前范围

- 原生 `Fragment + RecyclerView + XML` 页面，无网页套壳。
- 89 款卡带的初始目录来自 JoyLink 公开接口采集快照；启动或点击刷新时读取线上目录并保存到 Room。实际数量随线上目录变化。
- 详情展示封面、分类、人数、语言、介绍、参考日租、押金与库存，并标注资料保存时间。
- Room 负责目录缓存与心愿单增、查、改、删；收藏以“范围 + 卡带编号”唯一，重复收藏不覆盖原备注。
- 心愿单保留收藏时的游戏资料；目录刷新或卡带从目录消失时，原收藏与备注仍保留。
- 内置 10 张常用封面，其余封面联网加载并由图片库缓存。未加载过的封面在离线时显示占位图；文字资料仍可用。
- 心愿单保存在本机，卸载或清除应用数据会删除本机清单。账号和订单使用 JoyLink 网页版的服务端。
- 登录 Cookie 在应用进程中有效。待核对订单的确认编号与已提交的参数会保存在设备上，同一个顾客账号再次登录可以继续核对。
- 价格和库存仅作目录参考，实际租赁结果应由服务端确认。

## 打开工程

在 Android Studio 中选择 **Open**，打开本目录，等待 Gradle 同步完成，选择模拟器或 USB 调试设备后点击运行。

本机已使用 Android Studio 的 JBR 25、Android SDK 37、Gradle 9.5.0 和 AGP 9.3.2 完成构建。AGP 使用内置 Kotlin，KSP 为 2.3.10，Room 为 2.8.5。`compileSdk=37`、`targetSdk=35`、`minSdk=26`。首次同步需要下载依赖。源码包不包含个人 SDK 路径；Android Studio 会生成 `local.properties`。

在本机 PowerShell 中，也可在工程目录执行：

```powershell
& 'D:\Android Studio\jbr\bin\java.exe' -jar '.\gradle\wrapper\gradle-wrapper.jar' --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

其他电脑请将 Java 路径换成本机 Android Studio 的 Gradle JDK 路径。直接调用 wrapper JAR 可以避免部分 Windows 环境中中文目录的批处理编码问题。

生成的应用：`app/build/outputs/apk/debug/app-debug.apk`。

## 代码与数据流程

以“收藏塞尔达、写备注”为例：界面把收藏操作交给 `JoyLinkViewModel`，再由 `JoyLinkRepository` 写入 Room。Room 的 Flow 发出新数据，列表心形、底部数量和心愿单自动更新。备注直接写入本机数据库；重启后从数据库读取。

| 位置 | 职责 |
| --- | --- |
| `ui/CatalogFragment.kt`、`GameAdapter.kt` | 双列列表、搜索、分类和收藏状态 |
| `ui/DetailFragment.kt` | 游戏详情与收藏入口 |
| `ui/RentalFragment.kt`、`data/RentalEstimate.kt` | 租期选择、费用试算和确认页 |
| `ui/CheckoutFragment.kt`、`ui/OrdersFragment.kt`、`ui/OrderDetailFragment.kt` | 结算、订单列表及详情、按状态提供订单操作 |
| `data/RentalApi.kt`、`data/RentalOrdersRepository.kt` | JoyLink 会话与 CSRF、结算确认、订单查询和履约接口 |
| `ui/WishlistFragment.kt`、`WishlistAdapter.kt` | 心愿单列表、详情、移除和备注入口 |
| `ui/NoteDialogFragment.kt` | 备注编辑面板 |
| `ui/JoyLinkViewModel.kt` | 界面状态、搜索条件、异步操作与撤销 |
| `data/Models.kt` | 目录、心愿单与目录更新时间实体 |
| `data/JoyLinkDatabase.kt` | Room 数据库及 DAO |
| `data/JoyLinkRepository.kt` | 数据读写、初始化与刷新事务 |
| `data/CatalogApi.kt` | 只读的公开目录请求和分页校验 |
| `app/schemas/` | Room 第 1 版数据库结构 |
| `app/src/androidTest/` | 真实 Android 环境中的数据库和界面测试 |

上述 Kotlin 文件位于 `app/src/main/java/com/joylink/android/` 下。目录更新必须完整获取并校验全部分页，之后才在事务中替换缓存；失败时保留旧目录。心愿单独立保存游戏资料，不依赖目录表的删除级联。数据库当前版本为 1，未来更改结构时应新增迁移，不能通过清库处理用户收藏。

## 复现验证

验证使用 Android `Medium_Phone` 模拟器（API 37.1），不代表已经覆盖所有真机和系统版本。

2026-11-09 的最终验证结果：应用与测试 APK 构建成功，Android Lint 无错误；7 项数据库测试、1 项完整页面流程测试、1 项断网冷启动与页面编辑测试全部通过。模拟器断网时没有活动默认网络，验证后已恢复网络。联网运行日志确认成功更新 89 款卡带；离线日志确认刷新失败时保留缓存。当前未完成真机兼容性与应用商店发布验证。

构建并安装应用和测试 APK 后，执行：

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5554 install -r '.\app\build\outputs\apk\debug\app-debug.apk'
& $adb -s emulator-5554 install -r '.\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk'
& $adb -s emulator-5554 shell am instrument -w -r -e class com.joylink.android.DatabaseContractTest,com.joylink.android.AppFlowTest com.joylink.android.test/androidx.test.runner.AndroidJUnitRunner
```

`DatabaseContractTest` 包含 7 项数据库验证，使用独立临时数据库。`AppFlowTest` 操作测试设备上的应用心愿单，会重建编号 1 的塞尔达收藏作为测试数据，应在专用测试模拟器中运行。

`RentalFlowTest` 覆盖从费用试算到顾客登录入口。`RentalOrdersContractTest` 使用模拟 HTTP 响应，覆盖下单后跳转到订单详情、会话和 CSRF、下单断线恢复、库存不足、模拟支付、取消退款、确认收货、归还和支付超时。`OrderDetailPresentationTest` 验证费用行、物流和操作随订单状态更新。

断网冷启动验证必须接在 `AppFlowTest` 成功之后，在模拟器设置中关闭 Wi-Fi 和移动数据，再强制停止应用并运行：

```powershell
& $adb -s emulator-5554 shell am force-stop com.joylink.android
& $adb -s emulator-5554 shell am instrument -w -r -e class com.joylink.android.ColdStartTest -e offlineColdStart true com.joylink.android.test/androidx.test.runner.AndroidJUnitRunner
```

该测试检查上一步保存到磁盘的备注，重新打开应用，通过页面修改备注，再从数据库核对结果，最后移除测试收藏。验证后恢复模拟器网络。没有 `offlineColdStart=true` 参数时，该用例自动跳过，避免普通全套测试误用它的前置条件。

## 数据来源与 AI 使用

公开目录接口为 `https://joylink.trueisdui.online/api/games?page=1&pageSize=50`。初始目录采集于 2026-11-09，快照文件中记录了采集时间。封面来自同站点的公开媒体路径，保留原始内容，用于现有 JoyLink 项目的课程原型。顾客登录和租赁订单沿用该站点的接口。

本阶段使用 Codex 辅助界面实现、Room 数据建模、接口适配、自动化验证和问题修正。实验报告可据此如实说明 AI 使用范围，配合自行理解与演示数据流。

开发参考：[Android 内置 Kotlin](https://developer.android.com/build/migrate-to-built-in-kotlin)、[Room 发布说明](https://developer.android.com/jetpack/androidx/releases/room)、[KSP 文档](https://kotlinlang.org/docs/ksp-quickstart.html)。
