# GitHub 仓库基线、历史版本与发布资产

> **2027-01-02：近期版本已正式上传 GitHub。** 公开仓库 [KiryuEmu/product-warehouse](https://github.com/KiryuEmu/product-warehouse) 的发布源码基线 `main` 已更新为 `9db754dc1c3ed26d138e955a5a32f4ab0634458f`（v0.25.5）；已推送 v0.22.0、v0.23.0、v0.24.0、v0.24.1、v0.25.0、v0.25.2、v0.25.3、v0.25.4、v0.25.5 共 9 个版本标签，并发布 9 个正式 Release。**GitHub Latest 为 [v0.25.5](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.5)。** v0.25.1 是没有单独交付的中间实测版，不上传。此前“仅本地交付/未上传/暂停上传”的记录是当时状态，已由本节取代。随后提交的发布记录只更新文档，不改变任何标签或发布资产。

## 1. 源码基线

- 当前公开源码：**v0.25.5**，发布源码提交 = `9db754dc1c3ed26d138e955a5a32f4ab0634458f`。本轮 9 个 annotated tags 各自指向其版本提交，标签与已推送源码/文档一致。
- 接手时的原开发目录 `D:\Management Syetem` 没有 `.git` 或旧提交；更早版本由同一仓库的基线提交与归档构建包追溯。**v0.16.0–v0.21.0** 的标签沿用历史基线，不应当作旧版源码快照；v0.21.1 起为对应版本提交。
- 本地工作副本为 `E:\DSH WorkState\Management Syetem`（真实目录名 Syetem）；GitHub 为唯一上传目标 `https://github.com/KiryuEmu/product-warehouse.git`。归档只使用已经构建、验证的原始文件，不重建旧版二进制、不伪造旧提交。
- 历史资料仍保留在 `docs/VERIFICATION_v0.8.0.md` 至 `docs/VERIFICATION_v0.20.0.md`、`docs/WECHAT_KUAISHOU_WINDOW_PLUGIN_v0.18.0.md`、历史验证截图与 `README.md` 的版本沿革中。

## 2. 发布范围与资产

Git 跟踪源码、配置样例、构建脚本、文档与历史验证截图；`.env`、真实凭据、日志、数据库备份、上传素材、`Goods/` 下载素材、运行态数据以及 `target/`、`node_modules/`、`dist/` 构建产物不进源码库。公开产物在 GitHub Releases。

本次新增 **9 个 Release × 3 项资产 = 27 项**；旧 v0.16.0–v0.21.1 Release 及其历史资产保持不变：

| 版本 | Release 标签 / 安装器原始文件 | 独立后端归档 | 其他 / 状态 |
| --- | --- | --- | --- |
| v0.16.0 | 未找到安装器 | `product-warehouse-backend-0.16.0.jar` | 旧归档 |
| v0.17.0 | `ProductWarehouse-Setup-0.17.0.exe` | `product-warehouse-backend-0.17.0.jar` | 旧归档 |
| v0.17.1 | `ProductWarehouse-Setup-0.17.1.exe` | `product-warehouse-backend-0.17.1.jar` | 旧归档 |
| v0.18.0 | `ProductWarehouse-Setup-0.18.0.exe` | `product-warehouse-backend-0.18.0.jar` | 旧归档 |
| v0.19.0 | `ProductWarehouse-Setup-0.19.0.exe` | `product-warehouse-backend-0.19.0.jar` | 旧归档 |
| v0.20.0 | `ProductWarehouse-Setup-0.20.0.exe` | `product-warehouse-backend-0.20.0.jar` | 旧归档 |
| v0.21.0 | `ProductWarehouse-Setup-0.21.0.exe` | `product-warehouse-backend-0.21.0.jar` | `ProductWarehouse-v0.21.0-Bundle.zip`、mdview 等旧资产 |
| v0.21.1 | `ProductWarehouse-Setup-0.21.1.exe` | `product-warehouse-backend-0.21.1.jar` | `ProductWarehouse-v0.21.1-Bundle.zip`、mdview 等旧资产 |
| [v0.22.0](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.22.0) | `ProductWarehouse-Setup-0.22.0.exe` + `.sha256` | `product-warehouse-backend-0.22.0.jar` | 已发布；首次安装自动环境准备，Docker/WSL 架构历史版 |
| [v0.23.0](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.23.0) | `ProductWarehouse-Setup-0.23.0.exe` + `.sha256` | `product-warehouse-backend-0.23.0.jar` | 已发布；随机数据库配置/端口自动选择，Docker/WSL 架构历史版 |
| [v0.24.0](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.24.0) | `ProductWarehouse-Setup-0.24.0.exe` + `.sha256` | `product-warehouse-backend-0.24.0.jar` | 已发布；Docker Desktop CLI/重启续接修复，历史版 |
| [v0.24.1](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.24.1) | `ProductWarehouse-Setup-0.24.1.exe` + `.sha256` | `product-warehouse-backend-0.24.1.jar` | 已发布；Docker/WSL 路线最后归档版，覆盖升级停止进程热修 |
| [v0.25.0](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.0) | `ProductWarehouse-Setup-0.25.0.exe` + `.sha256` | `product-warehouse-backend-0.25.0.jar` | 已发布；原生 MySQL 架构基线，但干净新机首启缺随包 VC++，请使用新版 |
| [v0.25.2](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.2) | `ProductWarehouse-Setup-0.25.2.exe` + `.sha256` | `product-warehouse-backend-0.25.2.jar` | 已发布；补齐随包 VC++ 后干净 Win10 首装通过，原生 MySQL 基线 |
| [v0.25.3](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.3) | `ProductWarehouse-Setup-0.25.3.exe` + `.sha256` | `product-warehouse-backend-0.25.3.jar` | 已发布；JWT 即时失效、上传内容校验、已有测试 VM 覆盖升级通过 |
| [v0.25.4](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.4) | `ProductWarehouse-Setup-0.25.4.exe` + `.sha256` | `product-warehouse-backend-0.25.4.jar` | 已发布；LAN 认证助手随包与 JRE 模块修复，两套独立 VM 的 mTLS 协同实测 |
| [v0.25.5](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.5) | `ProductWarehouse-Setup-0.25.5.exe` + `.sha256` | `product-warehouse-backend-0.25.5.jar` | **GitHub Latest / 当前推荐**；小程序重复抓取为每次新建日期+完整标题 Goods 快照 |

v0.21.0 / v0.21.1 的旧完整交付包包含主安装包、使用说明、`mdview-setup-2.0.45.exe`、来源说明、manifest 与校验文件。本次不重建完整 Bundle，也不把无关 mdview 安装器或历史完整包附加到新版本；新 Release 只含上表的 3 项原始资产，不修改任何本地或远端归档文件。

## 3. 资产校验值

以下字节数与 SHA-256 为本地归档计算；已上传的新版资产逐项核对 GitHub 返回的大小和 `digest`，并在上传完成后确认 Release 公开。安装器旁的同名 `.exe.sha256` 与下列哈希一致；独立 JAR 没有旁文件，以 Release 页/此表为准。

| 版本 | 资产 | 字节数 | SHA-256 |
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
| v0.21.0 | `mdview-setup-2.0.45.exe` | 2,031,400 | `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433` |
| v0.21.1 | `product-warehouse-backend-0.21.1.jar` | 69,293,839 | `fdc15daebb36c04801a800b1f0a58b6d7feb1712b228b864488264e410691cee` |
| v0.21.1 | `ProductWarehouse-Setup-0.21.1.exe` | 118,802,578 | `185b370693da272acde79ebaf143138b7d18956622c3e10d389c41a94cb621bb` |
| v0.21.1 | `ProductWarehouse-v0.21.1-Bundle.zip` | 120,848,356 | `d0eee3115e5d1496b47d02de51cba0cacb6b48b4d17b4dc059d0f7cbf13e8ee6` |
| v0.21.1 | `mdview-setup-2.0.45.exe` | 2,031,400 | `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433` |
| v0.22.0 | `ProductWarehouse-Setup-0.22.0.exe` | 118,816,978 | `dd461d5399c476ff3ee090ce0f2ba905091d0386e594ef37ca62e6425300720b` |
| v0.22.0 | `product-warehouse-backend-0.22.0.jar` | 69,293,838 | `fb6fcb84f2be8983b09b5bf3da49ac5f98d3c2ad16845cc3fe21c22a58bf9ab0` |
| v0.23.0 | `ProductWarehouse-Setup-0.23.0.exe` | 118,808,419 | `270c1d54cb6ae37fc5e19d140475c48e4a85fd46a2a09c1d06683c18ac365c70` |
| v0.23.0 | `product-warehouse-backend-0.23.0.jar` | 69,293,839 | `73aafa4024c10dbf0a8fa22448be742223c253ab7de2b0ea8f7727b56ef070cf` |
| v0.24.0 | `ProductWarehouse-Setup-0.24.0.exe` | 118,812,645 | `ee3bd83cc17a7880cb29397e321b6f83aa28ecd6d02701ec4cd7150d6018c8ec` |
| v0.24.0 | `product-warehouse-backend-0.24.0.jar` | 69,293,839 | `e03463d7a74aeb9e2d4dff7325e134fd7b8fd5a8308a61d22f6c65030a787610` |
| v0.24.1 | `ProductWarehouse-Setup-0.24.1.exe` | 118,820,876 | `a9c0f7945b3e30ffeaa8c32ce0badee8ffa3f50a66099d8e33972fdcad48a55e` |
| v0.24.1 | `product-warehouse-backend-0.24.1.jar` | 69,293,838 | `cb7b62b4fe0cd36c6be70401478a3aa74fc1caaa7afe23db0027fcb2505ccf69` |
| v0.25.0 | `ProductWarehouse-Setup-0.25.0.exe` | 132,767,691 | `689764bbd534f20d07942fb3b06acdf95a69173cb392bd36dbfd9f594798a546` |
| v0.25.0 | `product-warehouse-backend-0.25.0.jar` | 68,138,071 | `cfa80c98afa0182461efa6fa0a4ca14e2eebe30ac80f7c0e48a166a1003150a7` |
| v0.25.2 | `ProductWarehouse-Setup-0.25.2.exe` | 132,899,348 | `9ecdc144f569fc887ae5f90de8259972c4baea71d03629387669ea3543be814e` |
| v0.25.2 | `product-warehouse-backend-0.25.2.jar` | 68,138,070 | `8a9be90ad66ad8bef22b1f066fb042e56728c7406357fab2b3fabe2d5cc4b76d` |
| v0.25.3 | `ProductWarehouse-Setup-0.25.3.exe` | 132,915,519 | `9135398bc4637bc32431ca8d6b41c4c2f3cde15285d17f79f1cb8a674e4512f1` |
| v0.25.3 | `product-warehouse-backend-0.25.3.jar` | 68,139,400 | `a3c7da34f3df692cdd2c9c9c4295513a11d2b90da578e23b0c7a19a0edb2a881` |
| v0.25.4 | `ProductWarehouse-Setup-0.25.4.exe` | 141,452,294 | `6362725c5dc189fb13ff926bc23c5b4c0af7df353109be9a3e9ad72a6cde272c` |
| v0.25.4 | `product-warehouse-backend-0.25.4.jar` | 68,139,398 | `558b6a1acc7c2f54d18c62483a3ba5cf5001bda3b11f51bdd0d1eff3aca9a98d` |
| v0.25.5 | `ProductWarehouse-Setup-0.25.5.exe` | 141,463,459 | `ede1fd9797698232b535a8c028ed513a8748f4b612f8f016b3593322433f3269` |
| v0.25.5 | `product-warehouse-backend-0.25.5.jar` | 68,140,871 | `e8f301143aa315ee85a12e2400c593a27fc5d39d4f6a3d4517ea2256193ac1ad` |

校验示例（PowerShell）：

```powershell
Get-FileHash -Algorithm SHA256 .\ProductWarehouse-Setup-0.25.5.exe
Get-FileHash -Algorithm SHA256 .\product-warehouse-backend-0.25.5.jar
```

## 4. 下载、安装与验收边界

- 新部署优先从 [v0.25.5](https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.5) 下载安装器及 `.exe.sha256`。需要独立后端或迁移/排查时下载同版 JAR；普通用户无需另外下载 JAR。源码 `main` 与 v0.25.5 一致。
- 从 **v0.25.2** 起为原生 MySQL 8.4.11 路线，内置 Java 21/Node/MySQL 与随包 VC++ 库，不依赖 Docker Desktop、WSL、Redis 或全局管理员安装。v0.25.3–v0.25.5 在此基础上迭代并保留对应能力。
- **v0.22.0、v0.23.0、v0.24.0、v0.24.1** 为 Docker Desktop / WSL 时期的不可变历史归档；仍可能在首次准备时请求管理员权限/重启，或依赖本机已有运行环境。它们不是当前推荐下载，后续版本的修复不回溯改写这些旧包。
- **v0.25.0** 是原生 MySQL 架构的首个归档构建；真实干净 Win10 首次启动暴露缺少 `MSVCP140.dll`、`VCRUNTIME140.dll`、`VCRUNTIME140_1.dll` 的问题，已由 v0.25.2 随包 VC++ 修复。除非复现历史问题，请勿把它作为新机部署包。
- **v0.25.5** 的实际验证为定向 9 tests 通过、前端构建和后端打包成功；未重新执行真实微信窗口重抓、全量 101 tests 或本版安装/升级烟测。它继承 v0.25.2 的干净 Win10 首装、v0.25.3 的旧 VM 升级安全、v0.25.4 的双 VM LAN 证据，但不能把历史结果改写为本版新实测。详见 [VERIFICATION.md](VERIFICATION.md)、[HANDOFF.md](HANDOFF.md)、[INSTALLER.md](INSTALLER.md) 与 [USER_GUIDE.md](USER_GUIDE.md)。
- 所有安装器均**未签名**，可能触发 Windows SmartScreen；本仓库没有真实商户凭据、Cookie、微信缓存或真实用户数据。归档旧版本仅用于追溯，不表示它们被重新测试或推荐使用。真实平台生产业务、公网零信任与任意 NAT 穿透不在这些版本的验收承诺内。
