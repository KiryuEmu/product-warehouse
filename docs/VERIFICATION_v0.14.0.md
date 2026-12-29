# v0.14.0 验证记录 — 拼多多关键词来源替换为移动网页版

> 日期：2026-12-24。当前版本 v0.14.0；上一版记录归档在 [VERIFICATION_v0.13.1.md](./VERIFICATION_v0.13.1.md)。本记录只陈述实际完成并核对过的内容。

## 1. 本次改动与边界

- 拼多多关键词查找的客户端已整体替换：不再调用 `pdd.ddk.goods.search`，不再计算 MD5 签名、不再使用 client_id/client_secret/access_token 或页码翻页游标；也不再向 `gw-api.pinduoduo.com` 请求。
- 新客户端向用户指定商城所在的 `mobile.yangkeduo.com/search_result.html?search_key=...` 发服务端 HTML GET，解析页面 SSR 的 `window.rawData.stores.store.data.ssrListData.list`。指定门户 URL 保留为结果卡片的展示来源/查看链接；实际搜索地址为移动网页版搜索页。
- 只读取服务端 HTML 首屏：不生成反爬参数、不调用私有分页 API、不自动破解验证码/安全验证/登录。拼多多结果 `hasMore=false`、`nextPageToken=null`、`total=null`，不提供动态加载更多；快手分页未改。
- 会话 Cookie 仅配置在后端 `APP_PINDUODUO_H5_COOKIE`。搜索响应、提供商状态与错误信息不回显 Cookie、不写日志。缺失会话返回 400 并给出配置变量名；遇到验证页面或重定向返回安全提示。

## 2. 真实站点核验（离线/人工，不等于服务端联调成功）

- 在用户已登录 Chrome 中打开 `mobile.yangkeduo.com/search_result.html?search_key=保温杯`，真实看到拼多多保温杯首屏商品。该浏览器实例未被破解、未绕过安全验证。
- 保存真实页面的 `window.rawData` 到临时研究目录，仅用于本机字段核对，不作为测试夹具提交；核对后删除临时文件。
- 真实 `ssrListData.list` 有 20 条首屏项，自然与推广混排；`needAdLogo=true` 为显式广告标识（该样例 4 条），当前只过滤这些显式广告。所有项 `logData.p_search` 都带 `m:"ads"` 的投放追踪字段，不能据此误删全部结果。
- 实际字段：`goodsID`（数值，映射为字符串）、`goodsName`、`imgUrl`、`price`（分）、`priceInfo`（页面展示价，元文本）、`salesTip`、`mallEntrance.mall_id`、`needAdLogo`；页面样例仅返回原图 URL、展示价与店铺 ID，不返回可确认的佣金率、图集、视频、品牌或类目文本。因此保持这些未返回字段为空/`null`，不编造。
- 只用浏览器 `document.cookie` 导出的非 HttpOnly Cookie 在隔离 Chrome、Node 或 curl 的服务端/无界面请求中只能得到登录壳，无法直接获得登录商品列表；完整登录状态存在 HttpOnly 会话凭据。默认服务未设置 `APP_PINDUODUO_H5_COOKIE`，所以最终运行的搜索接口返回缺会话提示（HTTP 400），不声称拼多多真实后端已联调成功。
- 后续真实使用需由用户在正常浏览器登录并完成站点要求的验证后，把有效会话配置到服务端 `.env` 的 `APP_PINDUODUO_H5_COOKIE`，重启再重试。若站点仍要求额外浏览器指纹，只能明确报错，不能保证仅凭该配置可用。

## 3. 自动化测试

最终后端打包命令：`mvn -B package`（JDK 21），结果 **59 tests / 17 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**。产物 `backend/target/product-warehouse-backend-0.14.0.jar`。测试分布：UuidV7 1、CredentialCipher 2、GoodsMediaDownloadConcurrency 4、GoodsMedia 3、HierarchyDistribution 3、HotSearch 4、OfficialProductParser 11、NetworkTransfer 1、OfficialHotProductLink 3、ProductMedia 3、PublishFlow 3、Security 5、ShopDistribution 1、WeChatAccountCatalog 1、WeChatCredential 5、WeChatProductSync 8、WechatSyncOutbox 1。

`HotSearchIntegrationTest` 针对拼多多的合同测试使用本地 HTTP 契约桩（不访问外网、不包含真实用户 Cookie/rawData）：

- 返回移动网页形状的 `window.rawData`，检查请求为拼多多搜索页并携带配置 Cookie/UA；映射 `goodsID` 字符串、`priceInfo` 展示价、较高分为原价、`salesTip`、`mallEntrance.mall_id`，佣金/图集/视频为空、来源 URL 为用户门户。
- `needAdLogo=true` 的显式广告被过滤；两件结果可批量采集到独立 Goods 目录并得到各自主图，第二次采集复用已保存素材。
- 缺 Cookie 报 400 并列出 `APP_PINDUODUO_H5_COOKIE`、不请求上游；安全验证重定向给 502 提示、不包含 Cookie；登录页报会话过期；无 rawData 给 502 可读错误；所有情形均不泄漏 Cookie/旧凭据。
- 类中另三例保持快手开放平台分页、签名、候选映射、会话归属和输入校验回归；旧 DDK 签名/搜索断言已移除。

首次全量测试 `backend-v014-tests.log` 通过（59/59）。同时运行前端构建与 Maven 回归时发生一次 Windows 测试 fork 的 JVM 本机内存不足（`hs_err_pid5816.log`，`Chunk::new` 分配失败，非断言失败）；停止旧服务并单独运行 Maven 后全部通过。修正 `providerStatuses()` 的拼多多 `accessTokenRequired=false` 后再次执行 `mvn -B package`：**59 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS，53.479 s**，全部通过，最终日志 **`logs/verification/backend-v014-final-package.log`**，jar `backend/target/product-warehouse-backend-0.14.0.jar`（69,215,557 字节，2026-12-24 20:12:04）。

## 4. 前端与运行

- 最终 `pnpm.cmd run build`：**1756 modules，built in 6.30 s**，成功；更新了拼多多数据源说明、H5 Cookie 提示、提供商名“拼多多网页版/移动网页版”及 `apiList.ts` 接口一览。仅保留既有大 chunk 提示。日志 `logs/verification/frontend-v014-build.log`。
- 最终用 `一键启动.exe -NoBrowser -NoPause` 冷启动 v0.14.0 成功（13 秒）：后端 PID 31508、前端 PID 30140；`/actuator/info` 版本 `0.14.0`，健康 UP，前端 HTTP 200，`/api/auth/login` 成功，`GET /api/hot-products/search/providers` 返回拼多多 provider=`拼多多移动网页版`、configured=false、accessTokenRequired=false、base=`https://mobile.yangkeduo.com`、storefront=用户指定门户 URL、仅缺少 `APP_PINDUODUO_H5_COOKIE`；`POST /api/hot-products/search`（PINDUODUO）返回 HTTP 400 的明确配置提示。最终 smoke **退出码 0**，证据 `logs/verification/runtime-v014-final-smoke.json` / `.log`，服务启动日志 `logs/one-click/launcher.log` 与 `logs/one-click/backend.out.log`；早先 `runtime-v014-smoke.log` / `launcher-v014-smoke.log` 是修正前的运行记录。
- 默认环境没有配置真实拼多多网页会话，因此没有以真实登录结果完成 UI 搜索验收；不把离线真实页面字段核验或本地契约桩当作线上联调成功。快手真实凭据同样未配置。

## 5. 改动/证据地图

- 后端：`PinduoduoProductSearchClient`（HTML/rawData 解析与映射）、`ProductKeywordSearchService`（providers 状态与采集会话）、`AppProperties` / `application.yml`（H5 base/Cookie/UA）、`HotSearchIntegrationTest`、`pom.xml`（JDK21 Mockito agent）。
- 前端：`HotSearchPanel.vue`、`HotCollectDialog.vue`、`types.ts`、`apiList.ts`、版本标识文件、`.env.example`。
- 文档：`README.md` v0.14.0 更新、`docs/ARCHITECTURE.md`、`docs/HOT_RANKING.md`、`docs/API_LIST.md` 更新；旧版说明保留为历史基线。
- 日志：`logs/verification/backend-v014-final-package.log`、`frontend-v014-build.log`、`runtime-v014-final-smoke.json` / `.log`、`logs/one-click/launcher.log`、`hot-search-h5-focused.log`；早期 `backend-v014-package.log` / `backend-v014-tests.log` / `runtime-v014-smoke.log` 为过程记录。
