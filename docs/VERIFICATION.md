# 产品仓库管理系统 — 验证报告（v0.21.1，2026-12-30）

> 本报告是当前版本的验证口径。v0.21.0 的功能/浏览器验收原文已归档到 [VERIFICATION_v0.21.0.md](VERIFICATION_v0.21.0.md)，仅追溯时阅读。v0.21.1 是**桌面启动热修**：业务代码、接口（仍 64 个）、数据库（仍 V1–V9）与 v0.21.0 相同。

## 1. 目标、根因与修复

- **问题**：Windows 安装版双击桌面/开始菜单快捷方式无界面。v0.21.0 图形启动器 `launcher/OneClickLauncher.cs` 用 `/target:winexe` 编译；直接启动没有控制台，入口无保护设置 `Console.Title` 会抛 `IOException`，导致后续启动逻辑没有执行。开发机从带控制台的 shell 运行不能复现真实快捷方式路径。
- **修复**：仅在启动器入口将装饰性的 `Console.Title = ...` 放入 `try { ... } catch (IOException) { } catch (PlatformNotSupportedException) { }`；设置标题失败时静默跳过，其余单实例/停止/启动逻辑未改。
- **版本与范围**：`backend/pom.xml`、`application.yml` 的 `app.version`、`backend/Dockerfile` jar 名、`frontend/package.json`、三处页面/布局版本显示统一到 **0.21.1**；构建脚本、业务源码/测试和数据库脚本未改。说明文档同步补充热修与安装版使用入口。

## 2. 自动化验证

| 检查 | 结果 | 原始记录 |
| --- | --- | --- |
| 后端测试，内存限制下 `mvn -B test` | **92 tests / 26 类，0 failures / 0 errors / 0 skipped；BUILD SUCCESS，Total time 00:48.685s** | [backend-v0211-test.log](../logs/verification/backend-v0211-test.log) |
| 后端可执行 JAR | `product-warehouse-backend-0.21.1.jar`，**69,293,839 字节**；SHA-256 `fdc15daebb36c04801a800b1f0a58b6d7feb1712b228b864488264e410691cee` | [backend-v0211-package.log](../logs/verification/backend-v0211-package.log) |
| 前端生产构建 | **1759 modules，built in 6.87s**；仅有既有 chunk >500kB 提示 | [frontend-v0211-build.log](../logs/verification/frontend-v0211-build.log) |
| 安装包构建 | exit 0；exe/.sha256/manifest 三方一致，PE ProductName `产品仓库管理系统`、ProductVersion/FileVersion `0.21.1` | [installer-v0211-build.log](../logs/verification/installer-v0211-build.log) |

本轮未修改业务逻辑，因此沿用 v0.21.0 的 92 个后端测试/浏览器 E2E/冒烟证据作回归；本轮未重跑旧真实微信窗口媒体采集或 mdview 指南渲染审美验收。

## 3. 构建产物与哈希

| 产物 | 大小 / 校验 |
| --- | --- |
| `backend/target/product-warehouse-backend-0.21.1.jar` | 69,293,839 B；SHA-256 `fdc15daebb36c04801a800b1f0a58b6d7feb1712b228b864488264e410691cee` |
| `dist/installer/ProductWarehouse-Setup-0.21.1.exe` | **118,802,578 B（约 113.3 MiB）**；SHA-256 `185b370693da272acde79ebaf143138b7d18956622c3e10d389c41a94cb621bb` |
| `ProductWarehouse-Setup-0.21.1.exe.sha256` / `ProductWarehouse-Setup-manifest.json` | `.sha256` 与实测哈希一致；manifest version `0.21.1`、bytes `118802578`、stagedPayloadBytes `226413324`、builtAtUtc `2026-12-30T11:54:13Z`，与实测 exe 哈希/大小一致 |
| 图形启动器（安装根 `ProductWarehouse.exe`） | 由当前 `launcher/OneClickLauncher.cs` 编译，**25,600 B**；SHA-256 `da71785f7ddf2a8c44b89f8ee8cea8cddd968b457af2580f91a470aa63b1e4f3` |

安装包未进行代码签名。旧版本安装包（0.20.0 及更早）原样保留作历史，不重写其归档记录。

## 4. 实装运行验证

### 4.1 更新方式与限制（必须如实说明）

在本机原安装目录 **`E:\ProductWarehouse`**（原 v0.21.0）更新为 v0.21.1 后实测。标准的 NSIS 图形向导在该 DSH 宿主机上下文**没有完成**：向导能启动，但写入目标 `E:\ProductWarehouse\ProductWarehouse.exe` 时持续提示“无法打开要写入的文件”；设置独立 TEMP 目录排除了 NSIS 临时目录问题；手动向导、不同目标（新/旧目录）以及**旧的 v0.21.0 安装包**均出现同一表现。构建出的标准安装包本身已完整构建并通过哈希/manifest/PE 版本核对。

为恢复本机桌面使用，最终把**同次构建产物**覆盖到原安装目录：图形启动器、v0.21.1 JAR、`frontend/dist`（30 文件，逐文件 SHA-256 与源码构建产物一致）、`README`（与根 README 同哈希）和 `VERSION`；`HKCU:\Software\ProductWarehouse` 的 Version 与卸载项 DisplayVersion 更新为 `0.21.1`。这属于**等价产物更新**，不是“NSIS 向导覆盖验收通过”。原启动器/JAR/旧前端与旧说明备份在 `E:\DSH WorkState\v0211-overlay-backup`。不要据此声称已做完整的新机向导安装、标准卸载或安装版内全部 CRUD 交互验收。

### 4.2 保留项与真实启动结果

- 保留 `.env`（**1,569 B**，SHA-256 `b070ec35c0642095cf72e10eb2a8f1d04057966ab34fd287050fd7aff461a2d8`）、`data`、原安装 `logs`、专属 Docker 卷与 `runtime`（**176 文件 / 155,066,200 字节**）。安装版容器项目为 `product-warehouse-installed`（PostgreSQL 25432、Redis 26379），检查时 healthy；不要与源码开发 Docker 栈（8088 前端，`ms-*` 容器）混淆。
- 通过实际安装根 `E:\ProductWarehouse\ProductWarehouse.exe` 无参数启动；`E:\ProductWarehouse\logs\launcher.log` 新记录：`2026-12-30 20:05:17 [INFO] READY v0.21.1: http://127.0.0.1:5173/ (backend 17008, frontend 24084)`。启动器自身随后退出，后台是安装目录自带运行时的 `java.exe#17008` 与 `node.exe#24084`。
- **前端**：GET <http://127.0.0.1:5173/> → HTTP **200**，标题产品仓库，入口 `/assets/index-CYvWrBux.js`；Chrome 实际打开登录页，显示版本 **v0.21.1**。
- **后端**：GET <http://127.0.0.1:8080/actuator/health> → HTTP **200**、`{"status":"UP"}`；GET <http://127.0.0.1:8080/actuator/info> → HTTP **200**、`app.version=0.21.1`。未带凭据的 `/api/products` → HTTP **401**（符合鉴权预期，不是把 401 当通过业务功能）。
- 结构化证据：[v0211-installed-runtime-evidence.json](../logs/verification/v0211-installed-runtime-evidence.json)；最终截图：[v0.21.1-installed-desktop-login.png](screenshots/v0.21.1-installed-desktop-login.png)（实际安装版在 Chrome 打开的 v0.21.1 登录页）。
- 后续若安装版服务未运行：运行 `E:\ProductWarehouse\ProductWarehouse.exe`（同桌面快捷方式目标）等待就绪后打开 <http://127.0.0.1:5173/>。它读取的是安装目录，不是源码树。

## 5. 交付与使用口径

- 主安装包：`dist/installer/ProductWarehouse-Setup-0.21.1.exe` 及同名 `.sha256`、当前 manifest；说明文档三处同步：`docs/USER_GUIDE.md`、根 `使用说明.md`、`dist/installer/产品仓库管理系统使用说明.md`。
- 分发归档：见 `dist/ProductWarehouse-v0.21.1-Bundle.zip` 与其 `.sha256`（包含同次安装包、使用说明、mdview、校验/来源说明与打包说明）；包内 `SHA256SUMS.txt` 用于逐项核对。旧的 v0.21.0 Bundle 保留。
- 默认账号/人员管理/商品/分享导入等使用说明见 [USER_GUIDE.md](USER_GUIDE.md) 与 [PRODUCT_SUMMARY.md](PRODUCT_SUMMARY.md)。初始 `admin / 123456` 仅限可信本机/内网；当前页面不提供管理员自身修改/删除，正式对外使用前请按运维流程重置默认密码并限制访问。

## 6. 结论与边界

1. **本次目标已解决**：v0.21.1 修复无控制台启动器的异常；安装目录版本与运行中的后端/前端均实测为 0.21.1，登录界面可见、健康 UP，用户 `.env`、数据、日志、运行卷保留。
2. **验收不是全绿全实机**：标准 NSIS 向导在本机环境覆盖失败（旧包同样），未完成向导覆盖/卸载与安装版内全部业务交互回归。用户若使用新机标准安装，建议在正常交互桌面以管理员或可写权限先核对哈希，必要时按 INSTALLER 排障；安装失败时不应声称成功。
3. **未改变业务基线**：单管理员初始/清理数据、用户逐级新增/修改/重置/删除、无演示快捷登录、微信快手采集、本地副本、发布任务等仍以 v0.21.0 验证和用户指南为准；本轮没有触碰网络模式账号限制、微信真实 API 验证或 mdview 供应链边界。
