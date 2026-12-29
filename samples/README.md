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
- 另提供 10 张京东移动端商品页截图（`samples/screenshots/`，本地不入库；清单 `samples/screenshot-samples.json`），覆盖羽绒服、针织开衫、运动鞋、童装棉服、儿童运动裤、卫衣、风衣、夹克、睡衣、童裤；截图由无头 Edge 以 Android 移动 UA 抓取（780×1800 PNG），已通过 ADB 推送到手机 `/sdcard/Pictures/WardrobeScreenshots/`。这些是测试样本，不是用户个人购物截图。
- 部分商品标题含平台营销词/规格信息，模型入库时会做清洗；`links.json` 的标题保留页面原文以便核对。

## 真实模型评测

- 2026-12-29 使用 Debug 评测入口（0.2.6，复用了 App 的真实链接抓取与 `wardrobe_ingest` 工具 schema，只记录参数、不写衣橱数据库）对 30 件样本调用 `hy4-flash`：
  - 链接/主图抓取 30/30；原生工具调用 29/30，另 1 件正文 JSON 参数由新增兜底恢复；
  - 品类可接受匹配 30/30（无歧义 26/26）；名称/合法品类/颜色/正式度/置信度完整率 30/30，合法季节/厚薄 29/30，品牌 23/30；
  - 按自动入库字段条件估算 24/30 可自动入库；平均调用耗时约 17.2 秒（中位数 15.0 秒）。
- 完整报告：[eval-report-2026-12-29.md](eval-report-2026-12-29.md)；原始模型结果：[eval-results-2026-12-29.json](eval-results-2026-12-29.json)。

## 10 张购物截图真实模型评测

- 2026-12-29 使用 0.2.7 Debug 评测入口的 `mode=screenshots`，对 10 张京东移动端商品页截图调用 `hy4-flash`（同一 `wardrobe_ingest` schema，只记录参数、不写衣橱数据库）：
  - 截图加载/解码 10/10；原生工具调用 10/10；品类可接受匹配 10/10（无歧义 8/8）；名称/品类/颜色/季节/厚薄/正式度/品牌/置信度完整率均 10/10；自动入库资格估算 8/10；平均 19.7 秒（中位数 18.3 秒）。
- 报告：[eval-report-screenshots-2026-12-29.md](eval-report-screenshots-2026-12-29.md)；原始结果：[eval-results-screenshots-2026-12-29.json](eval-results-screenshots-2026-12-29.json)。

## 自动入库阈值校准

- 合并 30 件商品 + 10 张截图共 40 件真实评测结果做离线统计（[eval-threshold-analysis-2026-12-29.md](eval-threshold-analysis-2026-12-29.md)）：
  - 阈值 0.70–0.85 时自动入库资格均为 32/40（80.0%），0.90 时为 29/40（72.5%）；自动入库样本最低置信度 0.88、中位数 0.95。
  - 保持 0.80 时其余 8 件均因不确定项、品类 OTHER 或追问进入待确认；**结论：保持 `AUTO_THRESHOLD = 0.80`，不为提高自动率而下调阈值**。
