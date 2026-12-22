# 卫戍抓牌助手（GuardAuto）源码原型 0.1

## 重要说明
这是**可构建的 Android 源码原型**，不是已编译/验证的 APK 成品。当前仅实现：
- 保存自定义目标干员名单；
- 请求 Android 屏幕捕获授权；
- 使用 ML Kit 中文 OCR 识别当前屏幕；
- 当识别文本包含目标名单时，在持续通知和 Logcat 中提示；
- 停止识别服务。

**本版本不会自动点击、购买或刷新。** 详情页、购买按钮、不同分辨率与主题下的坐标还没有校准，贸然启用自动购买有误购风险。AccessibilityService 中只提供了手势点击辅助方法，尚未接入自动购买状态机。

## 手机构建（不需要电脑）
由于你之前不想安装 AndroidIDE，推荐用 GitHub Actions 云端构建：
1. 在手机浏览器登录 GitHub，创建一个新的空仓库（例如 `GuardAuto`）。
2. 解压本 ZIP，把里面的文件上传到仓库根目录。GitHub 网页端可逐个上传；更方便的方式是先在手机文件管理器中解压，再用仓库的 Add file / Upload files 上传全部文件。
3. 仓库中添加 `.github/workflows/android.yml`（内容见下方）。
4. 打开仓库的 Actions 页面，运行 `Build Android APK` 工作流。
5. 工作流成功后打开本次运行记录，在 Artifacts 区域下载 `GuardAuto-debug-apk`，解压得到 `app-debug.apk`。
6. 把 APK 下载到手机并安装。首次运行时需手动授权屏幕捕获；识别服务运行时系统会持续显示通知。

## GitHub Actions 工作流
把下面内容保存为 `.github/workflows/android.yml`：

```yaml
name: Build Android APK
on:
  workflow_dispatch:
  push:
    branches: [ main, master ]
permissions:
  contents: read
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - uses: gradle/actions/setup-gradle@v4
      - name: Build debug APK
        run: gradle assembleDebug
      - uses: actions/upload-artifact@v4
        with:
          name: GuardAuto-debug-apk
          path: app/build/outputs/apk/debug/app-debug.apk
          if-no-files-found: error
```

## 本地手机构建
如果使用支持 Android SDK 的移动开发 IDE，需要 JDK 17、Android SDK Platform 35 和 Gradle 8.9+。打开项目根目录并执行 `assembleDebug`。首次构建需要联网下载 Gradle 插件和 ML Kit 依赖。

## 权限和隐私
- 无需 Root。
- 屏幕捕获由 Android 系统授权对话框控制；停止服务后会释放捕获资源。
- OCR 在设备端处理，源码没有上传截图的逻辑。
- 无障碍服务目前未自动启用，也没有自动点击逻辑。
- 游戏是否允许自动化操作请自行确认相关规则；不要用于破坏其他玩家体验的用途。

## 下一阶段
要实现自动抓牌，需要进一步采集：
1. 商店页截图（不同 UI 主题各一张）；
2. 点中目标卡后详情页截图；
3. 第二次点击购买后的页面截图；
4. 刷新按钮和冻结按钮状态变化截图；
5. 资金不足、购买失败、目标牌不在牌库时的截图。

完成这些校准后，才适合加入“识别目标 → 点击卡牌 → 验证详情 → 再次点击购买 → 验证购买结果 → 无目标时刷新”的状态机。
