# GitHub 仓库基线、历史版本与发布资产

本文件说明产品仓库管理系统迁入 GitHub 时的代码基线、可追溯的版本资料和二进制资产归属。

## 1. 源码基线

- 当前源码快照：**v0.21.0**，首次 Git 提交位于 `main` 分支。
- 接手的原开发目录 `D:\Management Syetem` 此前没有 `.git`、提交、分支、标签或远端，因此不存在可直接迁移的旧版源码历史。本仓库不会把当前源码标记成旧版源码，也不会用旧版构建产物重建或伪造旧提交。
- **2026-12-30 工作区迁移**：本地工作副本已从原 D 盘目录整体迁至 `C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem`，Git 远端与提交历史保持不变；上句保留首次入库时的历史来源说明。
- 原项目保留的历史资料一并纳入基线：`docs/VERIFICATION_v0.8.0.md` 至 `VERIFICATION_v0.20.0.md`、`docs/WECHAT_KUAISHOU_WINDOW_PLUGIN_v0.18.0.md`、历史验证截图，以及 `README.md` 的版本沿革。
- 旧版可执行产物放在 GitHub Releases，不写入 Git 对象库。各版本的 Release 标签指向同一个 v0.21.0 基线提交，仅用于归档该版本的构建包，**不代表对应版本的源码快照**。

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

未找到 v0.15.0 及更早版本的可用构建包；更早版本目前只能通过上述历史验证文档和版本沿革追溯。v0.21.0 的完整交付包内含主安装包、`产品仓库管理系统使用说明.md`、`mdview-setup-2.0.45.exe`、来源说明、manifest、`SHA256SUMS.txt` 和打包说明。

## 3. 资产校验值

以下为 2026-12-29 在本地重新计算的结果。安装器与 v0.21.0 交付包的 SHA-256 和同目录 `.sha256` 文件一致；各 JAR 没有原 `.sha256` 旁文件，以下值为本次归档时计算。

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

每个可用的安装器旁文件 `ProductWarehouse-Setup-<版本>.exe.sha256` 以及 v0.21.0 交付包的 `.sha256` 随对应 Release 一并上传。校验命令示例（PowerShell）：

```powershell
Get-FileHash -Algorithm SHA256 .\ProductWarehouse-Setup-0.21.0.exe
```

## 4. 下载、安装与验收边界

- 普通的仓库下载（Clone / ZIP）得到 v0.21.0 源码、脚本与文档；可执行版本请从 Releases 下载。
- v0.21.0 主安装器是 Windows x64 自包含安装程序，但运行时仍需本机 Docker Desktop 或兼容的 Docker Compose v2 来启动 PostgreSQL / Redis。安装与升级步骤见 [USER_GUIDE.md](USER_GUIDE.md)、[INSTALLER.md](INSTALLER.md) 和 [README-INSTALL.txt](../installer/README-INSTALL.txt)。
- v0.21.0 `mdview-setup-2.0.45.exe` 来自 mdview.cn 官网；其实际 SHA-256 与下载页公示值不一致，且未签名。来源、哈希差异与处理边界见交付包内 `mdview-installer-source.json` 和 README；它未在本次归档中运行或重新安装。
- 历史安全、功能与安装验收的范围各不相同，详见 [VERIFICATION.md](VERIFICATION.md) 和 [README.md](../README.md) 各版本说明。GitHub 归档只原样保存已有构建包，不表示旧版本被重新测试、重建或签名。
