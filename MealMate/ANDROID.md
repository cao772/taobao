# 饭比比 · 安卓本地安装

## 配置 Mac

安装 Android Studio，选择 JDK 17 或 21。用 SDK Manager 安装 Android SDK Platform 35、Build-Tools 35.0.0、Platform-Tools。非默认路径可设置 ANDROID_HOME。应用要求 Android 6.0 或更高版本和支持现代 JavaScript 的 Android System WebView。定制系统、兼容 APK 的鸿蒙系统需分别实测。

在 MealMate 目录执行以下命令。

```sh
bash android-mac.sh check
bash android-mac.sh build
```

第一条只做环境检查。第二条使用 Android Gradle Plugin 8.8.2、Gradle 8.10.2，缺少时自动下载固定版 Gradle 并核对 SHA-256。首次构建需访问 Gradle、Google Maven 和 Maven Central。调试包位于 app/build/outputs/apk/debug/app-debug.apk。

## 在已连接手机安装

仅连接一台安卓真机，由设备所有者确认 USB 调试授权。执行 `bash android-mac.sh install`，脚本会先构建再核对 USB 目标，使用 adb install -r 安装 cn.fanbibi.local。若签名冲突，请核对已有版本，不要自动卸载。安装后可断开 USB 并关闭调试。

首次打开填菜名与收货点短语，由本人决定是否开启无障碍服务。下次只需在饭比比输入今天想吃的菜名。常点餐和开屏自动查是可选项。只针对淘宝、美团外卖及美团。无需持续连接 Mac、无需后台监控、不需要用户截图。若厂商限制无障碍或平台未暴露必需控件，必须如实显示未能查询。

## 权限与数据

- 查询时按固定规则读取前台可见文字，可能包含收货信息。只为核对当前报价使用，不把其他应用页面、手机号或地址写入日志。配置的收货点短语保存在本机。未选中空车加购时，不执行加购。搜索阶段只读候选，临时加购授权只针对本次查价。搜餐关键词会按用户发起的搜索输入两家客户端，平台可能保留搜索历史。
- 系统设置可随时停用服务。“更改收货点”可清除搜餐地址短语，常查餐页可暂停自动查价和删除常查配置，记录页可另行清空比价记录。应用清单移除联网权限，屏幕截图和手势模拟能力未启用。
- 可选补录路径使用用户明确分享的图片和内置中文识别模型，不代替自动化路径。打开平台按钮只启动应用，是否恢复原结算页取决于平台。
- 仅为个人本地实验工程。未完成应用商店审核或平台适用性验证。涉及分发时需单独核对官方政策。

[Android 服务生命周期](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) · [Google Play 相关政策](https://support.google.com/googleplay/android-developer/answer/10964491) · [Android Gradle Plugin](https://developer.android.com/build/releases/past-releases/agp-8-8-0-release-notes) · [Gradle 校验](https://gradle.org/release-checksums/)

## 临时构建产物

GitHub Actions 中的 FanBiBi Android 工作流验证签名、检查合并后的敏感权限，成功后短期保留 fanbibi-debug 调试产物 14 天。它包含调试 APK、SHA256SUMS 和权限列表。请先核对分支与提交，再用 `shasum -a 256 -c SHA256SUMS` 校验。持续调试优先用同一台 Mac 本地构建，以便以后用相同签名更新。不同运行环境的临时调试签名可能不同，不能用来覆盖已有安装；不要为此直接卸载应用。
