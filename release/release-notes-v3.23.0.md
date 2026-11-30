# StudyKit v3.23.0 — 全端验收收口

## 一句话

**拍一下错题，自动安排复习，完全离线、无广告、开源。**

> StudyKit · 错题本·背单词·打卡

## 这次改了什么

- 连续签到点击「签」立即点亮日历（不依赖日期对齐的增量同步修复）
- 番茄钟恢复坞提示文案三语言统一（中/英/西）
- 全端动画统一 spring 曲线，尊重系统 reduceMotion 设置
- 暖纸/暖黑双主题一致性完善
- 1789 单元测试 + 37 项 lint 规则 + 机检全绿

## 签名说明

本版 Android 沿用 v3.22.0 起的正式 release 签名。如果你还在用 debug 签名的旧版（v3.21.0 及更早），需先备份再卸载重装。

## 平台

- **Android**：`StudyKit-v3.23.0-release.apk`（release 签名，minSdk 26 / target 35）
- **HarmonyOS**：`entry-default-signed.hap`（API 26，需 HMS Core）
- **Windows**：见仓内 desktop/README.md（Electron，需自行构建）
- **Web**：见仓内 web/README.md（静态部署）

## 数据安全

- Room v16，无 schema 变更，覆盖升级不清数据
- `allowBackup=false`，学习数据不上云
- 完整备份/恢复 zip 流程可用

## 下载

- Android APK → Assets 中的 `.apk` 文件
- HarmonyOS HAP → Assets 中的 `.hap` 文件
- 源码 → 下方 Source code