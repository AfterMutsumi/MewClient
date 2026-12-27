# Mew Client（1.8.9）

面向 Minecraft 1.8.9 的客户端（原名 SoarClient-Custom），[Soar-Client/Legacy-SoarClient](https://github.com/Soar-Client/Legacy-SoarClient) 的个人维护衍生版。
非官方发布，与上游团队无关；上游版权归 EldoDebug 与 Soar Client 全体贡献者。

**运行环境**：原版 Minecraft 1.8.9 + LaunchWrapper + Mixin，不需要安装 Forge（ForgeGradle 只作为源码构建工具，不是运行依赖）。

- 许可：GNU LGPL v3（沿用上游，见 [LICENSE](LICENSE)）
- English: [README.en.md](README.en.md)
- 问题反馈请在本仓库 Issue 提出，不要打扰上游项目

## 安装

从 [Releases](https://github.com/AfterMutsumi/MewClient/releases/latest) 下载最新的 `MewClient-1.8.9-Lite.zip`，完整解压到任意目录，然后二选一：

### 方式一：手动拖入（最直接）
把要安装的 `.minecraft` 文件夹拖到 `install.bat` 图标上，安装器会直接安装到拖入的目录，不再自动改投 C 盘。

### 方式二：双击 `install.bat`，手动选择安装位置
双击后会扫描本机的 `.minecraft`，但**不会自动开始安装**，而是列出菜单让你选择：

- 检测到的 `.minecraft` 会全部列出来；
- 每一个可用磁盘（C、D、E、G…）也会列出来，即使该盘没有检测到 `.minecraft` 也可以选择，选中后会在该盘创建 `<盘符>:\.minecraft`；
- 也可以输入 `M` 手动填完整路径，输入 `R` 重新检测，输入 `Q` 退出。

选择后才会开始复制。安装脚本结束时会停住并显示 OptiFine 接入结果，按任意键才关闭窗口，不再一闪而过。装完彻底退出启动器并重新打开，选择版本 **`1.8.9-MewClient`** 启动，用你自己的正版账号登录。

需要 **Java 8**（PCL2 自带的 `jre-legacy` 即可）。客户端本体与 1.8 资源不随包提供，启动器会按版本清单自动补齐。

> `install.bat` 保存为 GBK（CP936），`install.ps1` / `ofadopt.ps1` 保存为带 BOM 的 UTF-8。请保持原编码，不要用记事本改乱中文。

## OptiFine 高清修复

安装包**不包含 OptiFine，也不会下载或代为分发**（其许可禁止公开再分发）。需要高清修复、光影或帧率提升时，请自行到 [optifine.net/downloads](https://optifine.net/downloads) 下载 1.8.9 的 HD U 版本。

OptiFine 在 1.8.9 上不是把安装器原文件放进目录就能生效，必须先运行它的安装器完成打补丁。安装器的真实流程是：

1. 先双击下载的 OptiFine jar，点 **Install**，目标目录选同一个 `.minecraft`，等它完成打补丁；
2. 再运行一次 `MewClient-1.8.9` 的 `install.bat`。

`install.bat` 会自动在本机的 `libraries\optifine`、`versions`、`libraries\soar\optifine` 里寻找**已经打补丁**的 OptiFine jar：

- 找到了：复制为 `libraries\soar\optifine\1.8.9\optifine-1.8.9.jar`，并在 `versions\1.8.9-MewClient\1.8.9-MewClient.json` 写入 `soar:optifine:1.8.9` 条目，核对大小与 SHA-1 后才提示成功；
- 只找到 OptiFine **安装器原文件**（含 `patch/`、尚未打补丁）：会明确提示还没打补丁，**不会假装接入成功**，也不会把安装器原文件塞进版本清单；
- 没找到：提示官网与安装步骤。

接入成功后彻底退出启动器再重新打开，启动 `1.8.9-MewClient` 即可随客户端一起加载 OptiFine。本项目的服务器和 GitHub Release 不提供 OptiFine 文件。

## 功能

### 音乐播放器
模组菜单的音乐分类与主菜单音乐岛接管 **DangoMusic 1.8.0**，本地与网易云两路都在里面：首页、搜索、歌单、队列、收藏、歌词、播放条拖动、统一音量滑条。快捷键 `M` 开关音乐界面；游戏内按 ESC 打开暂停菜单会自动暂停播放中的音乐，返回游戏自动恢复（不会复活你手动暂停的曲目）。

### 驾驶舱歌词

`1.8.9-MewClient` 的驾驶舱歌词不再铺亚克力模糊底，而是使用自适应文字样式：每约 120ms 采样歌词后方的真实背景平均亮度与平均色度/饱和度，再做时间平滑，分别驱动两件事：

- **字色对比**：暗背景、普通草地保留浅色/带主题色的文字；天空等高亮度背景自动切成更深的偏中性字色，保证亮底也有对比。
- **发光强度**：加色柔光只在暗且低饱和背景保留少量；高亮度或高饱和背景把 halo 关到接近 0，并压低 emission，避免加色叠加导致过曝。

旧的 64×64 风险图/冷色亚克力膜仍保留在渲染模块中供其他模糊路径使用，但驾驶舱歌词这一路已不再调用它们。实际观感仍需用当前版本实机画面确认。

> **视觉验收说明**：以上描述的是当前实现逻辑，不等于视觉质量已经通过验收。歌词在天空、草地与暗处的对比度、是否还有发光过强或字色切换不自然，需要当前版本的实机画面或录屏确认；当前尚未完成这项实机验收。

### 界面与渲染
- 重绘模组菜单：分类岛、标题辉光、图标体系、主题色统一，版本徽章显示 **Mew Client**；搜索结果按相关度重排，命中项飞到第一位、其余让位，新结果按排名逐层飞入。
- 模组设置、个人配置、设置三个二级页面统一使用可打断的阻尼弹簧动画，中途反向或重开从当前进度与速度连续过渡。
- 界面支持中/英/日切换，模组菜单主页、音乐页、账户登录状态等文案按当前语言显示。
- HUD 编辑器提供右侧层级面板：悬停放大提示、点击展开、点空白收起。
- 名称标签 / 目标信息面板绘制后同步 GL 状态，降低多人场景血条、饱食度 HUD 异常纯白的风险。
- HUD 每帧重置颜色与光照状态，切换视角不再把 HUD 压灰。
- 开启 F3 时自定义 HUD 自动让位，原版调试信息完整显示在最上层。
- 暂停菜单、容器、聊天背景实时模糊；自定义天空；主菜单滚动边界渐隐。
- Free Look 保持仓库原始实现，不再附加自定义相机动画。

模组总数 135。

## 从源码构建

需要 **JDK 8**。Gradle 4.7 在 JDK 9 及以上起不来。

```
gradlew.bat setupDecompWorkspace
gradlew.bat build --offline
```

产物在 `build/libs/SoarClient-Release.jar`。仓库自带 `libs/` 下七个 jar，靠 ForgeGradle 默认加入类路径，**不要删除该目录**。ForgeGradle 仅用于开发期映射与打包，运行时是原版 1.8.9 + LaunchWrapper + Mixin，不需要安装 Forge。

发版可用 `一键构建.bat`：构建 → 缝合 → 部署到启动器 → 同步版本清单。

## 许可

本项目代码沿用上游 **LGPL-3.0**。分发编译产物时须同时提供完全对应的源码，源码即本仓库当前提交，与 Release 资产一一对应。

第三方库、字体、音效的来源与许可见 [NOTICE.md](NOTICE.md)，全文在 [licenses/](licenses/)。

主菜单左下角标注 `Mew Client v<版本> · MiSans font © Xiaomi`，以满足 MiSans 字体许可的署名要求。
