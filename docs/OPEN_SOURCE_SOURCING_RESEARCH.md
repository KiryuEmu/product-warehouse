# 网店平台热门商品采集中间件调研

> 调研日期：2026-12-24。目标：寻找能够通过网页检索网店平台热门/关键词商品，并把结果整理为本系统可存储格式的开源项目。本文记录候选、验证程度与接入建议，不代表已接入本系统或已经通过真实平台验收。

## 1. 本系统需要的输出

现有「官方商城采集」的关键词流程使用 `HotSearchItem`：原始商品 ID、标题、原价/参考价、主图、详情图、视频、店铺/销量等元数据。前端多选后调用 `POST /api/hot-products/search/collect`，由后端下载素材到 `Goods/<标题_来源哈希>/`，再带入新建商品表单；库存、SKU 和上架资料仍由运营核对。商品仓库的 `listingPlatform` 与采集来源 `sourcePlatform` 相互独立。

因此，外部项目的价值排序是：能取得真实网页搜索列表 → 覆盖多个常用网店平台 → 返回结构化数据/可编程 CLI → 授权与维护风险可接受。只有「热门榜单」而不支持输入关键词的项目，不能直接替代当前 `POST /api/hot-products/search`。

## 2. 候选项目

以下为 GitHub 仓库搜索结果及 API 元数据的调研快照；项目自述与星标会变化，接入前应固定提交版本并重新审计。

| 项目 | 许可 | 观察到的定位 | 与本系统的匹配度 |
|---|---|---|---|
| [jackwener/OpenCLI](https://github.com/jackwener/OpenCLI) | Apache-2.0 | 将网站操作包装成 CLI，自述包含 170+ 站点适配器并支持复用已登录 Chrome。已在本机临时安装 `@jackwener/opencli@2.2.0`；`opencli pinduoduo search <关键词> --limit <数量>` 提供拼多多搜索适配器，另有 `opencli doctor` 检查浏览器桥接状态。 | **最接近通用候选**。Node 外部进程、JSON/表格输出，可考虑做「可选浏览器采集工作进程」。但本机诊断返回 `extensionConnected=false` / `Browser connectivity test failed: Browser Bridge extension not connected`，未连接扩展时不能实际取数；本次没有把该 CLI 作为系统运行依赖接入。 |
| [wfgsss/pinduoduo-scraper-example](https://github.com/wfgsss/pinduoduo-scraper-example) | MIT | 面向拼多多的 JavaScript 抓取示例，提取商品、价格、销量、图片与卖家数据。 | 仅单一平台，且是示例项目；可借鉴字段映射，不宜直接作为多平台生产服务。 |
| [tmnfjk6m-max/pdd-relay](https://github.com/tmnfjk6m-max/pdd-relay) | MIT | 拼多多比价中继，自述通过 ego-browser 驱动已登录浏览器读取 SSR 商品数据，提供 CLI 和本机只读 HTTP 接口。 | 与本系统 v0.14 的「移动网页版 SSR → 结构化商品」方向相近，但仓库很新、体量小，并依赖额外的 ego-browser 运行时；不直接并入 Java 后端。适合观察其页面字段与中继设计。 |
| [StartFullSky/pdd-product-search](https://github.com/StartFullSky/pdd-product-search) | MIT | Python CLI/skill，搜索拼多多商品并按价格、销量、评价等排序。 | 查询与排序思路可参考；只有拼多多且依赖外部运行环境，不负责本系统所需的商品模型或素材落盘。 |
| [SunlitCrack/dsh-price-compare](https://github.com/SunlitCrack/dsh-price-compare) | MIT | DSH 插件，面向淘宝/京东/拼多多/抖音商城的跨平台同款比价；负责 SKU 归一化、到手价和历史价格，抓取交给 BrowserSkill。 | 不是独立后端。SKU 归一化与「同款聚合」可在未来扩展热门选品时借鉴，不能直接替代我们的商品仓库 API。 |
| [ximo888ok-netizen/pdd-httpAPI](https://github.com/ximo888ok-netizen/pdd-httpAPI) | 未确认 | 拼多多商家后台 HTTP 端点封装。 | 服务对象是商家后台，不是买家端公开商品发现；本次不采用。 |
| [ucmao/media-parser](https://github.com/ucmao/media-parser) | MIT | 多平台短视频去水印/解析 REST 服务。 | 媒体下载能力与目标部分相关，但不提供网店关键词搜索与商品资料，不能作为选品搜索组件。 |

## 3. 评估结论与边界

1. **首选评估对象是 OpenCLI**：其「CLI + 已登录浏览器 + 多站点适配器」的形态最符合继续扩展到淘宝、京东、抖音等网页来源的长期方向。适配器清单、平台权限与接口稳定性必须以所用版本实测为准，而不是把项目自述当成已经可用。
2. **本系统没有加载 OpenCLI 作为默认搜索实现**。原因：本机缺少其浏览器扩展连接；将它加入启动依赖会引入 Node/浏览器外进程、登录态管理与额外的失败模式。它也未提供我们的 `HotSearchItem` 四类素材与 Goods 落点，仍需适配层完成字段映射、安全校验、分页、去重与下载。
3. **现阶段的自主实现仍然有效**：拼多多继续由后端读取用户指定移动网页版的 SSR 搜索结果；快手保留其开放平台接口边界。两者产出同一种 `HotSearchItem`，在统一入口完成多选、采集和带入表单，不绑定第三方 CLI。
4. **候选的后续接入方式**：如要接入 OpenCLI，应新增独立、可禁用的浏览器采集 worker，以固定版本的 CLI JSON 输出为协议；Java 服务只接受规范化后的字段，并对 URL 白名单、大小、凭据、登录过期、超时和失败降级做验证。不能从后端直接暴露任意命令执行或读取用户浏览器 Cookie。
5. **本次未对上述第三方项目做全面安全审计，也未取得真实拼多多账号的自动化输出**。表中「候选」仅表示值得继续评估，不代表生产推荐或兼容性保证。

## 4. 复现调研线索

- GitHub 搜索与仓库元数据原始记录在 `logs/verification/github-pdd-candidates-metadata.jsonl`。
- OpenCLI 的本机命令仅为临时探测：安装包在 npm 临时缓存中，未写入本项目 `package.json` 或后端依赖。
- 本系统的数据契约与接口见 [HOT_RANKING.md](./HOT_RANKING.md)、[API_LIST.md](./API_LIST.md) 与 [ARCHITECTURE.md](./ARCHITECTURE.md)。
