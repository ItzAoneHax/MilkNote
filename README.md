# MilkNote

MilkNote 是一款面向 Android 平板的手写笔记应用，重点适配小米平板和小米焦点触控笔。可以用它记课堂笔记、批注 PDF，或边看课边把视频画面记到纸上。

[下载 APK](https://github.com/ItzAoneHax/MilkNote/releases/download/latest/app-debug.apk) · [查看版本更新](https://github.com/ItzAoneHax/MilkNote/releases/tag/latest)

当前提供调试版 APK，适用于 Android 12（API 31）及以上版本。

## 主要功能

- **手写与批注** — 支持压感笔迹、荧光笔、整笔擦除、套索和撤销重做。可以调整纸张样式，也可以把 PDF 导入书架后直接在页面上标注。
- **边看边记** — 在书写页打开「学习视频」，用悬浮播放器观看 B 站课程，框选视频画面后直接插入笔记。
- **AI 教师** — 框选笔记中的题目、公式或图表，发给 AI 教师讲解，再把回答贴回纸面。
- **整理与备份** — 在书架中用文件夹整理笔记本，按页导出 PDF、PNG 或 JPG，也可以导出 `.milk.zip` 备份并从书架导入。

## 配置 AI 教师

在「设置 → 模型与隐私」中添加模型服务，填写服务地址和 API Key，再选择要使用的模型。框选讲解需要支持图片输入的模型，并在模型配置里启用「图片」输入类型。手写、批注和本地导出无需配置模型。

## 从源码构建

项目使用 Kotlin 和 Jetpack Compose。构建需要 JDK 17、Android SDK Platform 35 和 Build Tools 34.0.0。用 Android Studio 打开仓库根目录并同步 Gradle，或在根目录运行以下命令。

```bash
./gradlew :app:assembleDebug
./gradlew test
```

Windows 下使用 `gradlew.bat` 执行相同任务。构建生成的 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

| 模块 | 职责 |
| --- | --- |
| [`app`](app/) | 书架、书写页、设置、导入和导出 |
| [`ink-engine`](ink-engine/) | 笔迹采样、压感映射、渲染与序列化 |
| [`note-domain`](note-domain/) | 笔记本与页面模型、`.milk` 存储及备份导入 |
| [`device-mi`](device-mi/) | 小米触控笔输入、按键映射与诊断 |
| [`agent`](agent/) | 模型服务、会话与工具调用 |

开发文档见 [初版设计](docs/DESIGN-V0.md)、[触控笔适配](docs/PEN-ADAPTATION.md)、[AI 教师实现](docs/AGENT-BACKEND.md)、[AI 视觉创作(示意图/出卷)](docs/AGENT-VISUAL.md) 和 [PenEngine 集成调研](docs/PENENGINE-APPLY.md)。

## 反馈

欢迎通过 [GitHub Issues](https://github.com/ItzAoneHax/MilkNote/issues) 报告问题或提出建议。反馈书写或笔键问题时，请附上应用版本、平板型号、系统版本和触控笔型号。
