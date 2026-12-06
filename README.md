# 阿维塔无感签到

一个用于 **阿维塔 App** 的自动签到模块，通过 LSPosed 注入，实现**无感后台签到**：不打开 App、不亮屏、不需要 root。

## 功能

- **无感定时签到**：到点由阿维塔 App 自己的 `AlarmReceiver` 唤醒进程，模块在进程内用无头 WebView 完成签到，全程无界面。
- **账号与状态展示**：手机号（脱敏）、平台、登录有效期、今日签到状态、连续签到天数、总/今日 E 值、7 天盲盒、下次定时。
- **7 天盲盒**：签到成功后自动调用页面自己的 `receive7DayRewardFn()`，并尝试点击「开盒/领取」。
- **服务开关**：可随时关闭自动签到，关闭时取消定时任务。
- **状态码枚举**：按 `SUCCESS / ALREADY / MIDDLE_RISK / HIGH_RISK` 判断签到结果。
- **不复刻协议**：签名、数美黑盒、登录态全部由阿维塔 H5 页面自己的 JS 完成，模块只负责触发页面方法。

## 环境要求

- Android 8.1+（minSdk 27）
- LSPosed（Zygisk / KernelSU）
- 阿维塔 App `com.avatar.buyer.client`（适配 4.9.2+）

## 安装

1. 从 [Releases](../../releases) 下载 APK 并安装。
2. 在 LSPosed 管理器中启用模块，作用域勾选 **阿维塔**。
3. 强制停止并重新打开阿维塔 App 一次（让模块完成登录态捕获）。
4. 打开「阿维塔无感签到」查看状态、设置签到时间。

## 使用

- 打开模块 App 可查看账号、签到状态、E 值、日志。
- 「立即签到」只发送广播，不会打开阿维塔 App。
- 每天 09:00（可修改）自动在后台签到。

## 构建

```bash
# JDK 17 + Android SDK 34
./gradlew assembleDebug
```

APK 输出：`app/build/outputs/apk/debug/app-debug.apk`

## 发布

- Release tag 格式：`VersionCode-VersionName`，例如 `1-1.0.0`
- 推送 tag 后 GitHub Actions 自动构建并上传 APK
- 提交到 LSPosed 模块仓库：<https://modules.lsposed.org/submission>

## 免责声明

本项目仅用于个人学习与账号自动化研究，请使用本人账号，遵守相关服务条款。作者不对使用后果负责。

## License

MIT
