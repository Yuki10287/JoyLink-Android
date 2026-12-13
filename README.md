# JoyLink Android

**Nintendo Switch 实体卡带租赁客户端**　·　Kotlin　·　Android 8.0+　·　v0.9.2

在「发现」按同机人数挑游戏，一次可以租多张卡带。选好天数就能看到租金和押金，确认收货后才开始计算租期。在「我的订单」里点开叠放的卡带，就能直接查看游戏和费用明细。

<p align="center">
  <img src="docs/images/catalog.png" width="30%" alt="卡带库，按人数、语言和库存筛选游戏">
  <img src="docs/images/estimate.png" width="30%" alt="选择七天租期，分别查看租金和押金">
  <img src="docs/images/orders.png" width="30%" alt="订单列表，三张卡带叠放在同一笔订单中">
</p>

## 快速运行

用 Android Studio 打开仓库根目录，安装 Android SDK Platform 37。等 Gradle 同步完成，选择 Android 8.0（API 26）或更高版本的模拟器或真机，运行 **app**。

- **无需登录**即可在「发现」里搜索游戏，加入购物车后统一选择 3–30 天的租期。把游戏加入心愿单，断网后重新打开应用，仍能查看和编辑收藏备注。
- **下单时**可用 JoyLink 网页版顾客账号登录，或在「我的」注册。选好地址后提交订单，在「我的订单」里模拟支付、确认收货。寄回卡带时填写快递单号，由网页端管理员确认归还。

> 支付和退款采用模拟流程。提交订单会写入 JoyLink 服务端并预占库存。只想体验界面时，停在费用试算页即可。

<details>
<summary>命令行构建与测试</summary>

配置好 Android SDK 和 Gradle JDK 后，在项目根目录运行。0.9.2 的构建环境使用 Android Studio 自带的 JBR 25。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

macOS 和 Linux 可用 `sh gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`。调试包生成在 `app/build/outputs/apk/debug/app-debug.apk`。

上面的命令不会操作设备。部分[设备测试][device]会改写本机收藏，请在专用模拟器上按[测试指南](docs/testing.md)运行。

</details>

## 代码导读

页面用 Fragment、XML 和 RecyclerView 构建。ViewModel 通过 StateFlow 提供页面状态，Repository 负责读写本地数据和调用 JoyLink 接口。

| 场景 | 处理方式 |
| --- | --- |
| 刷新目录时断网 | [目录仓库][catalog]先显示已保存的游戏，等所有分页校验通过后再替换 Room 缓存。心愿单独立保存，游戏下架后仍能看到原备注。 |
| 下单后没收到响应 | [订单仓库][checkout]在发请求前保存确认编号。用同一账号点「核对上一笔提交」，客户端会沿用原编号核对结果，成功后只移除本次结算的购物车条目。 |
| 寄回时页面重建 | [订单页的 ViewModel][orders]按顾客和订单恢复快递单号。弹窗重新出现时不会自动提交。 |
| 点开叠放的卡带 | [卡带动画][motion]记录展开前后的封面位置，让每张卡带从叠放位置移动到对应的游戏明细上。 |

心愿单、备注及购物车仅保存在本机，清除应用数据或卸载会删除这些内容。地址和订单保存在服务端，实际价格与库存以提交时的服务端结果为准。

[开发指南与源码入口](docs/development.md) · [测试方法与 0.9.2 验收记录](docs/testing.md)

## 项目说明

本项目为 Android 课程设计。初始目录来自 [JoyLink 公开接口][api]，封面素材来自 JoyLink 网页项目及任天堂香港 eShop，图片版权归 Nintendo 及相应权利人所有。以上截图来自模拟器，订单为测试数据。

开发过程中使用 Codex 辅助界面实现、数据建模、接口适配、重构、测试和问题修复。

[catalog]: app/src/main/java/com/joylink/android/data/JoyLinkRepository.kt
[checkout]: app/src/main/java/com/joylink/android/data/RentalOrdersRepository.kt
[orders]: app/src/main/java/com/joylink/android/ui/OrdersViewModel.kt
[motion]: app/src/main/java/com/joylink/android/ui/OrderCartridgeMotion.kt
[device]: app/src/androidTest/java/com/joylink/android/
[api]: https://joylink.trueisdui.online/api/games?page=1&pageSize=50
