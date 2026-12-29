# 电商链接测试样本库

用途：给衣橱管家做 AI 识别 / 链接入库测试，不含任何真实家庭数据。采集于 2026-12-29，来源为京东公开商品页，共 **30 件**，30 个标题与 30 张主图均抓取成功。覆盖男装、女装、童装、鞋、羽绒服、针织开衫、毛衣、裤装、睡衣、西装等。

- `links.json`：机器可读清单（index / category / itemId / url / title / imageUrl / localImage）。
- `images/`：30 张主图，仅作本地测试用，**不提交仓库**（已在 `.gitignore` 忽略；版权归原平台/品牌）。
- `../artifacts/sample-library/`：同一次抓取的本地副本（artifacts/ 同样不入库）。

## 怎么用于测试

1. **图片入库**：把 `images/` 里的图片推到手机相册，例如
   ```bash
   adb shell mkdir -p /sdcard/Pictures/WardrobeSamples
   adb push samples/images/. /sdcard/Pictures/WardrobeSamples/
   ```
   然后在 App 里用相册/拍照入口选图，或在 AI 输入里发送图片。
2. **链接入库**：在 AI 输入里粘贴商品链接并说明要入库，例如 `https://item.jd.com/100166270790.html`。App 会先抓取商品标题与主图，再把主图作为当前消息附件交给现有 AI 识别和入库流程。
3. 也可以把 `links.json` 当人工核对表，记录模型识别出的品类、颜色、季节、厚薄、品牌和价格。

## 实测记录与限制

- 2026-12-29 在 Redmi K70（HyperOS 4.0）真机上，京东链接 `https://item.jd.com/10080539602940.html` 成功抓取主图并自动入库“黑色立领轻薄羽绒服”，随后在 App 内撤销成功。
- 淘宝/天猫商品页多依赖 JavaScript 或登录，纯 HTTP 抓取只能得到壳页（例如 `https://e.tb.cn/...` 短链最终跳到 `pages-fast.m.taobao.com` 的通用页，标题/主图为空）。当前 App 会明确提示“未能读取商品信息，请保存商品图后发图或使用手动录入”，不会误入库；后续如要完整支持淘宝，需要 WebView 渲染或授权数据源。
- 优衣库商品详情页同样是 JS 壳页，当前不作为链接入库样本。
- 样本库目前提供 30 件商品主图/链接，**尚不含 M0-3 要求的 10 张购物截图**；截图可由这些商品页人工截取，或继续由用户提供真实购物截图。
- 部分商品标题含平台营销词/规格信息，模型入库时会做清洗；`links.json` 的标题保留页面原文以便核对。
