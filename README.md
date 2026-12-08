# JoyLink Android · 课程设计

JoyLink 使用原生安卓界面，沿用暖白底、红色点缀和双列卡带页面。0.9.2 版支持多张卡带合并结算、顾客账号与地址管理，以及按状态筛选和原位展开订单；本版修复重新登录后结算地址选择被重置、归还快递单号草稿在页面重建后丢失的问题。

## 租赁流程

1. 在目录卡片右下角点购物车加号，或在卡带详情点「加入购物车」。到底部「购物车」勾选卡带并选择 3–30 天的统一租期，页面展示合计租金和押金。详情页的「立即租赁」可以单独租一张。
2. 点「去结算」，使用网页版 JoyLink 的顾客账号登录。选择已有收货地址，或添加收件人、手机号和详细地址。
3. 点「提交订单」后，服务端按当前价格计算订单金额并预占库存。新订单会在列表中自动展开，显示实际金额、状态和支付截止时间。
4. 在「我的」进入「我的订单」，按待付款、待发货、待收货、待寄回或归还中查看订单，也可筛选已完成、已取消和逾期订单。点击叠放卡带展开该笔订单，点击空白处收起。提交遇到断线时，可从「核对上一笔提交」使用原确认编号恢复。
5. 展开订单即可模拟支付或取消待支付订单。待发货订单也可取消，服务端会模拟退回租金和押金。支付超时后可刷新订单状态。
6. 订单发货后可确认收货，开始计算租期。寄回卡带后填写快递单号，整笔订单进入归还中。管理员在网页版确认归还后，详情会显示已完成和模拟退款金额。

## 直接体验

在 Android Studio 打开项目，选择模拟器或真机，运行 **app**。最低支持 Android 8.0（API 26）。如果要从手机文件管理器安装，可用 `:app:assembleDebug` 生成调试 APK。

1. 在“发现”中按名称搜索。从“筛选”组合选择库存、分类、同机人数和语言，或从“排序”按日租、押金升降序排列。
2. 点击封面查看详情，点击“加入心愿单”。列表的心形按钮也可以收藏或移除。
3. 收藏后在详情或心愿单中编辑想玩理由，最多 200 字；保存空白内容可清空备注。再次点击心形可取消收藏。
4. 在“心愿单”查看收藏、打开详情或移出清单；移出后可通过短暂显示的“撤销”恢复收藏和原备注。
5. 关闭应用后重新打开，收藏与备注仍保存在设备中；断网时也能查看和编辑。

## 当前范围

- 原生 `Fragment + RecyclerView + XML` 页面，无网页套壳。界面通过 ViewModel 发起业务操作并观察 StateFlow；Repository 统一访问 Room 或 Web 接口。
- 89 款卡带的初始目录来自 JoyLink 公开接口采集快照；启动或点击刷新时读取线上目录并保存到 Room。实际数量随线上目录变化。
- 详情展示封面、分类、人数、语言、介绍、参考日租、押金与库存，并标注资料保存时间。
- Room 负责目录缓存与心愿单增、查、改、删；收藏以“范围 + 卡带编号”唯一，重复收藏不覆盖原备注。
- 心愿单保留收藏时的游戏资料；目录刷新或卡带从目录消失时，原收藏与备注仍保留。
- 列表与卡带预览内置 91 张 512 × 512 方形封面，取自 JoyLink 网页工程 `order-details` 分支提交 `4f1157e` 中的任天堂香港 eShop 素材。卡带详情沿用横幅，其中 10 张随应用打包，其余横幅联网加载后缓存。图片版权归 Nintendo 及相应权利人所有。
- 订单卡带首次显示时按游戏编号匹配方形封面，展开与收起沿用同一张图。缺少专用方图时，备用封面会居中裁成方形。订单详情按游戏编号合并后端 `items` 的租赁快照与 `games` 的封面地址，新增游戏也能保留远端图片来源。
- 心愿单和购物车保存在本机，卸载或清除应用数据会删除本机清单。账号和订单使用 JoyLink 网页版的服务端。购物车结算成功后移除该笔订单已提交的卡带。
- 从“我的”注册或登录顾客账号，修改昵称、邮箱和密码。修改密码成功后重新登录。
- “我的”和结算都可以进入收货地址管理。地址支持新增、编辑、删除、设置和取消默认；地址与非密码账号草稿通过 `SavedStateHandle` 保存，页面重建后继续编辑。登录、结算和订单操作由 `viewModelScope` 执行，Activity 重建时继续等待原请求。密码只留在内存中，不写入保存状态。
- 登录 Cookie 在应用进程中有效。待核对订单的确认编号与已提交的参数会保存在设备上，同一个顾客账号再次登录可以继续核对。
- 结算保存所选地址的编号与所属顾客。恢复页面后重新登录同一顾客会核对并恢复选择；换账号或原地址已删除时，重新选用当前账号的有效地址。未登录时不显示旧账号地址。
- 归还弹窗与快递单号草稿由订单 ViewModel 和 `SavedStateHandle` 管理，页面重建后可以继续填写。草稿绑定顾客及订单；主动取消、切换订单或归还成功后清除，恢复弹窗不会自动提交。
- 价格和库存仅作目录参考，实际租赁结果应由服务端确认。

## 打开工程

在 Android Studio 中选择 **Open**，打开本目录，等待 Gradle 同步完成，选择模拟器或 USB 调试设备后点击运行。

本机已使用 Android Studio 的 JBR 25、Android SDK 37、Gradle 9.5.0 和 AGP 9.3.2 完成构建。AGP 使用内置 Kotlin，KSP 为 2.3.10，Room 为 2.8.5。`compileSdk=37`、`targetSdk=35`、`minSdk=26`。首次同步需要下载依赖。源码包不包含个人 SDK 路径；Android Studio 会生成 `local.properties`。

在本机 PowerShell 中，也可在工程目录执行：

```powershell
& 'D:\Android Studio\jbr\bin\java.exe' -jar '.\gradle\wrapper\gradle-wrapper.jar' --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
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
| `ui/CheckoutFragment.kt`、`ui/OrdersFragment.kt`、`ui/OrderAdapter.kt` | 结算、订单筛选、列表内展开和订单操作 |
| `ui/OrderCartridgeMotion.kt`、`ui/UiSupport.kt` | 卡带叠放与展开动画，订单封面选择与加载 |
| `data/RentalApi.kt`、`data/RentalOrdersRepository.kt` | JoyLink 会话与 CSRF、结算确认、订单查询和履约接口 |
| `ui/WishlistFragment.kt`、`WishlistAdapter.kt` | 心愿单列表、详情、移除和备注入口 |
| `ui/CartFragment.kt`、`data/RentalCart.kt` | 购物车、勾选状态与本机保存 |
| `ui/NoteDialogFragment.kt` | 备注编辑面板 |
| `ui/JoyLinkViewModel.kt` | 目录、心愿单、购物车状态，搜索条件、异步操作与撤销 |
| `ui/AccountViewModel.kt`、`ui/LoginViewModel.kt` | 账号展示、退出、登录请求与结果 |
| `ui/AccountFormViewModel.kt` | 注册、资料及密码表单的校验、草稿和提交状态 |
| `ui/ShippingAddressViewModel.kt`、`ui/AddressBookViewModel.kt` | 地址草稿、载入和保存，地址簿及默认地址操作 |
| `ui/CheckoutViewModel.kt` | 地址选择、多卡结算、提交与断线恢复 |
| `ui/OrdersViewModel.kt` | 订单筛选、分页、展开详情、操作及确认已展示订单 |
| `ui/RentalViewModelFactory.kt` | 注入应用级 Repository，并为页面建立 SavedStateHandle |
| `data/Models.kt` | 目录、心愿单与目录更新时间实体 |
| `data/JoyLinkDatabase.kt` | Room 数据库及 DAO |
| `data/JoyLinkRepository.kt` | 数据读写、初始化与刷新事务 |
| `data/CatalogApi.kt` | 只读的公开目录请求和分页校验 |
| `app/schemas/` | Room 第 1 版数据库结构 |
| `app/src/androidTest/` | 真实 Android 环境中的数据库和界面测试 |

上述 Kotlin 文件位于 `app/src/main/java/com/joylink/android/` 下。目录更新必须完整获取并校验全部分页，之后才在事务中替换缓存；失败时保留旧目录。心愿单独立保存游戏资料，不依赖目录表的删除级联。数据库当前版本为 1，未来更改结构时应新增迁移，不能通过清库处理用户收藏。

## 复现验证

验证使用 Android `Medium_Phone` 模拟器（API 37.1），不代表已经覆盖所有真机和系统版本。

本轮验证日期为 2026-12-08；构建、单元测试、Android Lint、页面流程、断网冷启动、真实后端本地联调和覆盖安装的实际结果统一记录在随包的 `验收记录.txt`，原始日志与校验值随技术交付包保存。常规网络写操作使用模拟 HTTP 响应验证；额外的联调使用独立临时 MySQL 和真实 Spring Boot 后端，邮件发送使用本地替身。本轮未操作线上真实顾客订单，也未覆盖真机和全部 Android 系统版本。

构建并安装应用和测试 APK 后，执行：

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5554 install -r '.\app\build\outputs\apk\debug\app-debug.apk'
& $adb -s emulator-5554 install -r -t '.\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk'
& $adb -s emulator-5554 shell am instrument -w -r -e class com.joylink.android.DatabaseContractTest,com.joylink.android.AppFlowTest,com.joylink.android.CartFlowTest,com.joylink.android.RentalFlowTest,com.joylink.android.RentalOrdersContractTest,com.joylink.android.OrderDetailPresentationTest,com.joylink.android.OrderArtworkContractTest,com.joylink.android.RentalLifecycleTest,com.joylink.android.RentalStateRecoveryTest com.joylink.android.test/androidx.test.runner.AndroidJUnitRunner
```

`DatabaseContractTest` 包含 7 项数据库验证，使用独立临时数据库。`AppFlowTest` 操作测试设备上的应用心愿单，会重建编号 1 的塞尔达收藏作为测试数据，应在专用测试模拟器中运行。

`RentalFlowTest` 覆盖从费用试算到顾客登录入口。`CartFlowTest` 在测试模拟器上验证两张卡带入车、勾选与合并结算。`RentalOrdersContractTest` 使用模拟 HTTP 响应，覆盖下单后自动展开订单、按状态查询分页、会话和 CSRF、购物车订单断线恢复、库存不足、模拟支付、取消退款、确认收货、归还和支付超时。`OrderDetailPresentationTest` 验证卡带原位展开、横幅地址对应的方形封面，以及随订单状态更新的费用、物流和操作。`OrderArtworkContractTest` 验证真实后端字段分离、乱序关联、无编号游戏与旧响应兼容；`RentalLifecycleTest` 验证地址和资料草稿重建、登录请求重建以及保存状态不包含密码。结算与分页测试同时验证重建期间不会重复提交或丢失选中地址、筛选和页码。

`RentalStateRecoveryTest` 补充 7 项验证：保存状态重建后重新登录的地址选择、不同顾客隔离、地址删除与空地址簿、归还弹窗重建后只提交一次、主动取消，以及归还草稿仅对原顾客恢复。上述常规回归共 39 项。

`LocalBackendFlowTest` 必须显式提供 `localBackend` 和 `localBackendPin` 参数，只接受模拟器到本机的 `https://10.0.2.2:端口` 地址及匹配的证书指纹。它验证注册、资料和密码、地址管理、多卡下单、原确认编号核对、支付、管理员发货、收货、归还、押金退款、支付后取消全额退款、库存恢复和订单筛选。缺少参数时跳过；测试所用临时管理员仅存在于独立测试数据库。测试的连接注入不改变正式应用的 HTTPS 地址或证书验证。

`UpgradePersistenceTest` 分两步运行：旧版应用执行 `-e upgradePhase seed`，使用同包名同签名的新版 APK 普通覆盖安装，再执行 `-e upgradePhase verify`；验证收藏备注、购物车条目编号和未勾选状态保留。此测试需专用测试安装，不应在个人数据上执行 seed。

断网冷启动验证必须接在 `AppFlowTest` 成功之后，在模拟器设置中关闭 Wi-Fi 和移动数据，再强制停止应用并运行：

```powershell
& $adb -s emulator-5554 shell am force-stop com.joylink.android
& $adb -s emulator-5554 shell am instrument -w -r -e class com.joylink.android.ColdStartTest -e offlineColdStart true com.joylink.android.test/androidx.test.runner.AndroidJUnitRunner
```

该测试检查上一步保存到磁盘的备注，重新打开应用，通过页面修改备注，再从数据库核对结果，最后移除测试收藏。验证后恢复模拟器网络。没有 `offlineColdStart=true` 参数时，该用例自动跳过，避免普通全套测试误用它的前置条件。

## 数据来源与 AI 使用

公开目录接口为 `https://joylink.trueisdui.online/api/games?page=1&pageSize=50`。初始目录采集于 2026-11-09，快照文件中记录了采集时间。封面来自同站点的公开媒体路径，保留原始内容，用于现有 JoyLink 项目的课程原型。顾客登录和租赁订单沿用该站点的接口。

本阶段使用 Codex 辅助界面实现、Room 数据建模、接口适配、ViewModel 重构、自动化验证和问题修正。课程报告应据实际参与情况说明 AI 使用范围、个人贡献及参考资料，并自行理解与演示数据流。

开发参考：[Android 内置 Kotlin](https://developer.android.com/build/migrate-to-built-in-kotlin)、[Room 发布说明](https://developer.android.com/jetpack/androidx/releases/room)、[KSP 文档](https://kotlinlang.org/docs/ksp-quickstart.html)。
