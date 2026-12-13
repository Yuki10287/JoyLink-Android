# JoyLink Android 开发指南

[返回首页](../README.md) · [测试方法与验收记录](testing.md)

从 [JoyLinkApp][app] 看应用如何创建数据库、购物车和订单仓库，从 [MainActivity][activity] 看四个底部入口如何切换页面。排查某个操作时，可以从对应的 Fragment 跟到 ViewModel，再看数据最终写到了哪里。

## 构建环境

0.9.2 的构建使用 Android Studio 自带的 JBR 25。项目的 Java 源码兼容级别为 17，Gradle 运行时和源码兼容级别分别配置。

| 配置位置 | 项目配置 |
| --- | --- |
| [应用模块](../app/build.gradle.kts) | 编译 SDK 37，目标 SDK 35，最低 API 26。启用 View Binding，Room 2.8.5 通过 KSP 生成代码 |
| [根构建脚本](../build.gradle.kts) | Android Gradle Plugin 9.3.2，内置 Kotlin，KSP 2.3.10 |
| [Gradle Wrapper](../gradle/wrapper/gradle-wrapper.properties) | Gradle 9.5.0，首次同步需下载本机尚未缓存的依赖 |

在 Android Studio 中打开包含 `settings.gradle.kts` 的目录。命令行构建时，将 `JAVA_HOME` 指向 Gradle 使用的 JDK，并设置 `ANDROID_HOME` 或使用 Android Studio 生成的 `local.properties` 指定 SDK。不要提交个人 SDK 路径。

如果 Windows 批处理无法识别中文路径，可以在 PowerShell 中直接运行 Wrapper 的 JAR。

```powershell
& (Join-Path $env:JAVA_HOME 'bin/java.exe') -jar .\gradle\wrapper\gradle-wrapper.jar :app:assembleDebug
```

## 数据存在哪里

| 数据 | 保存位置 | 生命周期 |
| --- | --- | --- |
| 目录、更新时间、心愿单和备注 | [Room 数据库][db] `joylink.db` | 在本机保留。刷新目录不会删除收藏 |
| 购物车条目和勾选状态 | [RentalCart][cart] 写入 `rental-cart` | 本机共享，切换登录账号不会自动切换清单 |
| 待核对的提交 | [RentalOrdersRepository][repo] 写入 `rental-checkout` | 按顾客编号保存。原账号重新登录后可继续核对 |
| 登录 Cookie、密码输入 | [RentalApi][api] 和[账号表单][form]的内存状态 | 进程结束后需要重新登录，密码不进入保存状态 |
| 选中的收货地址、寄回单号草稿 | 页面 ViewModel 的 `SavedStateHandle` | 用于系统重建页面时恢复，按顾客或订单校验归属 |
| 账号、地址簿、订单、可用库存 | JoyLink 服务端 | 与网页版使用同一顾客账号，实际金额和库存以服务端确认为准 |

### 目录刷新与离线收藏

1. [JoyLinkViewModel][model] 启动时先调用 [JoyLinkRepository][catalog] 的 `initialize()`。若数据库还没有目录元数据，就从[内置快照][snapshot]导入游戏，再尝试联网刷新。
2. [CatalogApi][catalogApi] 每页取 50 条，核对页码、条数和游戏编号。所有分页通过校验后，仓库才在同一个 Room 事务中替换目录并写入更新时间。刷新失败时继续使用已有数据。
3. 收藏时，[WishlistEntry][models] 保存一份游戏资料，按本机范围和游戏编号去重。重复收藏不会覆盖原备注。备注最多 200 字，清空后保存即可删除备注。移除收藏后可在提示消失前撤销。
4. Room 通过 Flow 通知页面更新，目录、详情和心愿单共享收藏状态。即使目录中已找不到这款游戏，心愿单仍可显示收藏时的资料。

数据库当前为[版本 1][schema]。变更表结构时需要添加迁移并验证升级后收藏仍在，覆盖安装的检查方法见[测试指南](testing.md)。

### 登录与收货地址

「我的」支持注册、登录、退出，顾客可以修改昵称、邮箱和密码。修改密码后需重新登录。[RentalApi][api] 在发起写请求时附带会话 Cookie 和 CSRF 令牌。令牌失效时先刷新，再重试一次。

[地址簿][addresses]可从「我的」或结算页进入，支持新增、修改、删除和设置或取消默认地址。[地址表单][shipping]保存收件人、手机号和地址草稿，页面重建后可继续编辑。

### 从购物车到订单

[购物车页面][cartUi]按勾选项调用 [RentalEstimate][estimate]。单张卡带也能从详情页选择「立即租赁」。两条路径共用 3–30 天的限制，金额用 `BigDecimal` 计算。

[费用单元测试](../app/src/test/java/com/joylink/android/data/RentalEstimateTest.kt)里有一个双卡示例。两张卡带的日租分别为 1.20 元和 2.50 元，租 7 天的租金为 25.90 元。加上 228 元和 40 元的押金，预估总额为 293.90 元。改变天数只影响租金。

[CheckoutViewModel][checkout] 保存选中地址的编号和顾客编号。页面恢复时先隐藏旧账号地址。同一顾客重新登录后，优先采用仍有效的原地址，否则依次选默认地址、第一条地址。地址簿为空时需要新增地址。

**提交后断线怎么办？** 点「核对上一笔提交」。订单仓库会串行处理请求，沿用原确认编号和参数。

1. 发请求前，`placeOrder()` 将确认编号、卡带、租期、地址和购物车条目标识保存到本机。
2. `resumeOrder()` 和首次提交都进入 `completeAttempt()`。已有订单编号时直接查询详情，否则先向服务端核对确认编号。只有尚未关联订单时才用这个编号创建订单。
3. 核对订单归属后，客户端保存订单编号，只移除本次提交的购物车条目。页面确认已展示订单后，`acknowledgeOrder()` 清理本次提交记录。

### 履约和页面恢复

[订单页][ordersUi]支持按状态筛选、分页和原位展开。逾期是单独的筛选条件。[订单模型][orderModel]规定每种状态下允许的操作。

| 状态 | 后续操作 |
| --- | --- |
| 待付款 | 顾客模拟支付或取消。若已超过支付截止时间，可刷新查看服务端状态 |
| 待发货 | 管理员发货，或由顾客取消并模拟退回租金与押金 |
| 待收货 | 顾客确认收货，开始计算租期 |
| 待寄回 | 顾客寄回整笔订单的卡带并填写快递单号 |
| 归还中 | 网页端管理员确认归还后，顾客可查看已完成的订单及模拟退款金额 |

[OrdersViewModel][orders] 同时保存弹窗状态、快递单号、订单编号和顾客编号。仅当顾客和订单都匹配、订单仍可寄回时才恢复弹窗。恢复不会触发提交，取消、切换订单或成功提交后清掉草稿。

## 封面和卡带动画

[订单适配器][adapter]在列表内展开订单。[OrderCartridgeMotion][motion] 记录最多三张封面的起始位置，在重新布局后取得终点并完成移动。关掉系统动画时，列表仍可直接切换状态。

订单响应里的 `items` 和 `games` 可能顺序不同。[RentalApi][api] 按游戏编号合并租赁快照和封面地址。[图片加载代码][art]优先匹配方形封面，缺少专用方图时对备用图居中裁切。

- 初始目录来自 2026 年 11 月 9 日的 JoyLink 公开接口快照，内含 89 款游戏。在线目录数量会变化。
- [91 张方形封面][squares]来自 JoyLink 网页项目 `order-details` 分支的 `4f1157e`，原素材来自任天堂香港 eShop。详情页另有 [10 张内置横幅][banners]，其余横幅联网加载后缓存。图片版权归 Nintendo 及相应权利人所有。

开发参考包括 [Android 内置 Kotlin](https://developer.android.com/build/migrate-to-built-in-kotlin)、[Room 发布说明](https://developer.android.com/jetpack/androidx/releases/room)和 [KSP 文档](https://kotlinlang.org/docs/ksp-quickstart.html)。

[app]: ../app/src/main/java/com/joylink/android/JoyLinkApp.kt
[activity]: ../app/src/main/java/com/joylink/android/ui/MainActivity.kt
[db]: ../app/src/main/java/com/joylink/android/data/JoyLinkDatabase.kt
[cart]: ../app/src/main/java/com/joylink/android/data/RentalCart.kt
[repo]: ../app/src/main/java/com/joylink/android/data/RentalOrdersRepository.kt
[api]: ../app/src/main/java/com/joylink/android/data/RentalApi.kt
[form]: ../app/src/main/java/com/joylink/android/ui/AccountFormViewModel.kt
[model]: ../app/src/main/java/com/joylink/android/ui/JoyLinkViewModel.kt
[catalog]: ../app/src/main/java/com/joylink/android/data/JoyLinkRepository.kt
[catalogApi]: ../app/src/main/java/com/joylink/android/data/CatalogApi.kt
[models]: ../app/src/main/java/com/joylink/android/data/Models.kt
[cartUi]: ../app/src/main/java/com/joylink/android/ui/CartFragment.kt
[estimate]: ../app/src/main/java/com/joylink/android/data/RentalEstimate.kt
[checkout]: ../app/src/main/java/com/joylink/android/ui/CheckoutViewModel.kt
[ordersUi]: ../app/src/main/java/com/joylink/android/ui/OrdersFragment.kt
[orderModel]: ../app/src/main/java/com/joylink/android/data/RentalOrders.kt
[orders]: ../app/src/main/java/com/joylink/android/ui/OrdersViewModel.kt
[adapter]: ../app/src/main/java/com/joylink/android/ui/OrderAdapter.kt
[motion]: ../app/src/main/java/com/joylink/android/ui/OrderCartridgeMotion.kt
[art]: ../app/src/main/java/com/joylink/android/ui/UiSupport.kt
[addresses]: ../app/src/main/java/com/joylink/android/ui/AddressBookViewModel.kt
[shipping]: ../app/src/main/java/com/joylink/android/ui/ShippingAddressViewModel.kt
[snapshot]: ../app/src/main/assets/catalog-snapshot.json
[schema]: ../app/schemas/com.joylink.android.data.JoyLinkDatabase/1.json
[squares]: ../app/src/main/assets/square-covers/
[banners]: ../app/src/main/assets/covers/
