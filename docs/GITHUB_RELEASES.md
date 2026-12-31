# GitHub 仓库基线、历史版本与发布资产

> **2026-12-31 v0.24.1 热修已本地提交但未上传**：v0.24.1 修复覆盖升级时管理员旧进程未停止、旧逻辑仍继续复制并导致双 JAR 闪退的问题。最终安装包 `ProductWarehouse-Setup-0.24.1.exe` **118,820,876 B / SHA-256 `a9c0f7945b3e30ffeaa8c32ce0badee8ffa3f50a66099d8e33972fdcad48a55e`**，仅存在本地 `dist\installer`。**按用户“暂停上传”要求，v0.22.0、v0.23.0、v0.24.0、v0.24.1 都尚未推送 GitHub，也不存在对应 tag/Release**；GitHub 上的源码、标签、Releases 资产仍是 v0.21.1 及更早历史。恢复上传前先核对本地与远端提交，勿把本地包哈希当作已上传资产。

> **2026-12-31 v0.24.0 本地变更尚未上传（历史；用户已暂停上传）**：v0.24.0 修复首次安装运行环境准备需要重启时被误报退出码1，并自动发现、修复与接入 Docker Desktop CLI；安装包 `ProductWarehouse-Setup-0.24.0.exe` **118,812,645B / SHA-256 `ee3bd83cc17a7880cb29397e321b6f83aa28ecd6d02701ec4cd7150d6018c8ec`**（仅本地）。此前 v0.22.0 首次安装环境准备、v0.23.0 数据库随机配置与端口自动选择（安装包 118,808,419B / SHA-256 `270c1d54cb6ae37fc5e19d140475c48e4a85fd46a2a09c1d06683c18ac365c70`）也都只存在于本地。三者均未推送到 GitHub，未创建 v0.22.0 / v0.23.0 / v0.24.0 tag 或 Release；下文资产表、标签指向与公开仓库状态仍是 v0.21.1 及更早的已上传历史。详见 [VERIFICATION.md](VERIFICATION.md) 顶部与 [README.md](../README.md) 顶部。恢复上传前先核对远端与本地提交，不得把这些本地安装包哈希当作已上传 Release 资产。

本文件说明产品仓库管理系统迁入 GitHub 时的代码基线、可追溯的版本资料和二进制资产归属，并记录 **v0.21.1 Windows 桌面启动器热修**的发布资产。

## 1. 源码基线

- 当前本地源码版本：**v0.24.1（覆盖升级热修；保留 v0.24.0 首次安装自动准备与 Docker Desktop CLI 配置、v0.23.0 数据库自动配置、端口自动选择与 v0.22.0 环境准备）**，位于本地 `main` 分支；GitHub 远端仍停在 v0.21.1 已上传历史。v0.21.0 源码是首次纳入 Git 的基线提交；v0.21.1 在其上修复启动器并更新版本、验证与交付文档，业务后端 / 数据库迁移不变。v0.22.0、v0.23.0、v0.24.0、v0.24.1 后续仅本地提交，未上传。
- 接手的原开发目录 `D:\Management Syetem` 此前没有 `.git`、提交、分支、标签或远端，因此不存在可直接迁移的旧版源码历史。本仓库不会把当前源码标记成旧版源码，也不会用旧版构建产物重建或伪造旧提交。
- **2026-12-30 工作区迁移**：本地工作副本已从原 D 盘目录最终整体迁至 `E:\DSH WorkState\Management Syetem`，Git 远端与提交历史保持不变；上句保留首次入库时的历史来源说明。
- 原项目保留的历史资料一并纳入基线：`docs/VERIFICATION_v0.8.0.md` 至 `VERIFICATION_v0.20.0.md`、`docs/WECHAT_KUAISHOU_WINDOW_PLUGIN_v0.18.0.md`、历史验证截图，以及 `README.md` 的版本沿革。
- 可执行产物放在 GitHub Releases，不写入 Git 对象库。**v0.16.0–v0.21.0** 的 Release 标签指向同一个 v0.21.0 基线提交，仅用于归档对应版本的构建包，**不代表对应版本的源码快照**。**v0.21.1** 的标签指向本次热修提交，与源码及文档版本一致；其旧版归档标签仍不改写。

## 2. 历史资产范围

Git 只跟踪源码、配置样例、构建脚本、文档与历史验证截图。以下内容按运行时数据处理，不进入 Git：

- `.env`、日志、数据库备份、上传素材、`Goods/` 下载素材、运行态数据；
- `target/`、`node_modules/`、前端构建缓存；
- `dist/` 中的安装器、JAR 与完整交付包。

公开的 `.env.example` 与配置中出现的口令/密钥均为本地开发默认值；部署时必须替换。仓库不包含本地真实商户凭据、拼多多 Cookie、微信数据目录或浏览器登录态。

当前保留的可分发历史构建包：

| 版本 | 后端 JAR | Windows 安装器 | 完整交付包 / 其他 |
| --- | --- | --- | --- |
| v0.16.0 | 有 | 未找到 | — |
| v0.17.0 | 有 | 有 | — |
| v0.17.1 | 有 | 有 | — |
| v0.18.0 | 有 | 有 | — |
| v0.19.0 | 有 | 有 | — |
| v0.20.0 | 有 | 有 | — |
| v0.21.0 | 有 | 有 | `ProductWarehouse-v0.21.0-Bundle.zip` |
| v0.21.1 | 有 | 有 | `ProductWarehouse-v0.21.1-Bundle.zip`（热修版） |
| v0.22.0 | 有（仅本地未发布） | 有（仅本地未发布） | — |
| v0.23.0 | 有（仅本地未发布） | 有（仅本地未发布） | — |
| v0.24.0 | 有（仅本地未发布） | 有（仅本地未发布） | — |

未找到 v0.15.0 及更早版本的可用构建包；更早版本目前只能通过上述历史验证文档和版本沿革追溯。v0.21.0 的完整交付包内含主安装包、`产品仓库管理系统使用说明.md`、`mdview-setup-2.0.45.exe`、来源说明、manifest、`SHA256SUMS.txt` 和打包说明。v0.21.1 的完整交付包沿用同一结构和第三方 mdview 原件，更新主安装包、启动器说明与使用指南；总包解压后顶层目录为 `ProductWarehouse-v0.21.1-Bundle\`。

## 3. 资产校验值

以下为 2026-12-29 在本地重新计算的历史结果，以及 2026-12-30 构建 v0.21.1 后重新计算的当前结果。安装器与交付包的 SHA-256 和同目录 `.sha256` 文件一致；各 JAR 没有原 `.sha256` 旁文件，以下值为归档时计算。

| 版本 | Release 资产 | 字节数 | SHA-256 |
| --- | --- | ---: | --- |
| v0.16.0 | `product-warehouse-backend-0.16.0.jar` | 69,223,393 | `f953be0c81a3ad406ac8a88da7ec87c4f24c00bd778088dd14c9e95a8cd5c0a9` |
| v0.17.0 | `product-warehouse-backend-0.17.0.jar` | 69,242,497 | `b6b4a5c49f1e0f3d6d100e2cb2bf8566cb028621fa69a8bb163f3e1f54959858` |
| v0.17.0 | `ProductWarehouse-Setup-0.17.0.exe` | 118,748,975 | `041f5b7414e70e38d138ed77a2338da1501b862f52a79d7f6716fcc8cd9de4f2` |
| v0.17.1 | `product-warehouse-backend-0.17.1.jar` | 69,247,234 | `3f66b2a6b4bbf0d5a41d8bbb11d3fc37c9e4ab24827d763e6f4566ddaeccaf29` |
| v0.17.1 | `ProductWarehouse-Setup-0.17.1.exe` | 118,758,750 | `4286a2460aade0ed34c54e94077f12f74006bd5c69b7e78e2693e76024040246` |
| v0.18.0 | `product-warehouse-backend-0.18.0.jar` | 69,266,060 | `18fbd6bd6d2d6e8c750a68313b9f3bb3a9999b5857c72e031b243a6b52da2b64` |
| v0.18.0 | `ProductWarehouse-Setup-0.18.0.exe` | 118,773,042 | `9445bfb54e1fc01ab7e27320608cf823093ef23b69096bc38e58d62fa9ea10ca` |
| v0.19.0 | `product-warehouse-backend-0.19.0.jar` | 69,282,922 | `4a3c86655b5b4414223c3e94fc5fcdf2faebf2e909757f90eff1e8c066812e9d` |
| v0.19.0 | `ProductWarehouse-Setup-0.19.0.exe` | 118,791,041 | `6ee71e15209bd42dfcd724984ef6e2159b4c19f5409db3778658ccdb943afda0` |
| v0.20.0 | `product-warehouse-backend-0.20.0.jar` | 69,288,612 | `068b90334926b4492075b23607c4001aa2a301a56f3ca22f2be2e7a74dc02fb1` |
| v0.20.0 | `ProductWarehouse-Setup-0.20.0.exe` | 118,792,538 | `f0aca4a7ce2c728a6fc5d5d842e7cac0e1c881304a19263947da1b2c9c751b21` |
| v0.21.0 | `product-warehouse-backend-0.21.0.jar` | 69,293,837 | `4f49195092fb39638ca24a304f2d48632e6734cc03e093faf2a1ac4487bc6727` |
| v0.21.0 | `ProductWarehouse-Setup-0.21.0.exe` | 118,794,680 | `8277f8df13b73f854230d8c338c314af4a56a353d7956c138c25ff279db2d3c7` |
| v0.21.0 | `ProductWarehouse-v0.21.0-Bundle.zip` | 120,838,851 | `5497a699e3a8695de77638475a38373a020221f36c312c6557585debcc8ce37d` |
| v0.21.0 | `mdview-setup-2.0.45.exe`（也位于交付包内） | 2,031,400 | `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433` |
| v0.21.1 | `product-warehouse-backend-0.21.1.jar` | 69,293,839 | `fdc15daebb36c04801a800b1f0a58b6d7feb1712b228b864488264e410691cee` |
| v0.21.1 | `ProductWarehouse-Setup-0.21.1.exe` | 118,802,578 | `185b370693da272acde79ebaf143138b7d18956622c3e10d389c41a94cb621bb` |
| v0.21.1 | `ProductWarehouse-v0.21.1-Bundle.zip` | 120,848,356 | `d0eee3115e5d1496b47d02de51cba0cacb6b48b4d17b4dc059d0f7cbf13e8ee6` |
| v0.21.1 | `mdview-setup-2.0.45.exe`（也位于交付包内，原件复用） | 2,031,400 | `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433` |

每个可用安装器的旁文件 `ProductWarehouse-Setup-<版本>.exe.sha256` 以及 v0.21.0 / v0.21.1 交付包的 `.sha256` 随对应 Release 一并上传。v0.21.1 同时归档 JAR、主安装包、exe 校验文件、完整交付包与 zip 校验文件。校验命令示例（PowerShell）：

```powershell
Get-FileHash -Algorithm SHA256 .\ProductWarehouse-Setup-0.21.0.exe
```

## 4. 下载、安装与验收边界

- 普通的仓库下载（Clone / ZIP）得到 **v0.21.1** 源码、脚本与文档；可执行版本请从 Releases 下载。`v0.21.1` 标签与源码一致，不能将 v0.16.0–v0.21.0 的旧版二进制标签误当作旧版源码。
- v0.21.1 主安装器仍是 Windows x64 自包含安装程序，运行时需本机 Docker Desktop 或兼容的 Docker Compose v2 启动 PostgreSQL / Redis。它修复安装版图形桌面启动器在无控制台时设置 `Console.Title` 抛异常、双击无反应的问题，并更新自身版本资料；业务代码、接口与数据库迁移不变。
- **v0.21.1 验收边界（2026-12-30 实装补充）**：官方安装包、JAR、前端、启动器已构建并核对 SHA-256/manifest；92 tests、26 类与前端生产构建通过。最初从较深原路径的图形向导曾遇到 TEMP/目标 exe 写入失败，先用同次构建产物手工等价更新恢复；**随后把原包复制到短 ASCII 本地路径并执行标准 NSIS `/S` 静默覆盖成功（exit 0）**，实际替换官方启动器/JAR/前端/脚本并重建快捷方式。从已停止状态运行桌面快捷方式后，自带 JRE/Node 真实启动：前端 200、健康 UP、`app.version=0.21.1`，Chrome 可见系统管理员工作概览与侧栏 v0.21.1；`.env`、数据库卷与日志保留。**之前交互向导写入失败未重测；卸载/重装、干净新机及安装版内整轮业务 E2E 未完成**。证据见 [VERIFICATION.md](VERIFICATION.md) §4 与 [HANDOFF.md](HANDOFF.md) §3.0；v0.21.0 功能基线归档在 [VERIFICATION_v0.21.0.md](VERIFICATION_v0.21.0.md)。安装与升级步骤见 [USER_GUIDE.md](USER_GUIDE.md)、[INSTALLER.md](INSTALLER.md) 和 [README-INSTALL.txt](../installer/README-INSTALL.txt)。
- v0.21.0 / v0.21.1 交付包中的 `mdview-setup-2.0.45.exe` 为同一原件，来自 mdview.cn 官网；其实际 SHA-256 与下载页公示值不一致，且未签名。来源、哈希差异与处理边界见交付包内 `mdview-installer-source.json` 和 README；它未在本次归档中运行或重新安装。
- 历史安全、功能与安装验收的范围各不相同，详见 [VERIFICATION.md](VERIFICATION.md) 和 [README.md](../README.md) 各版本说明。GitHub 归档只原样保存已有构建包，不表示旧版本被重新测试、重建或签名。
