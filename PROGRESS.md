# BiliScanner 进度记录

最后更新: 2026-07-27

> 这个文件用来随时记录项目当前状态、已知问题和下一步计划，每次有实质性进展就更新，不用等大功能做完才写。

## 项目是什么

悬浮球截图工具：悬浮球点击 -> MediaProjection 截当前屏幕一帧 -> ML Kit OCR 识别文字 ->
判断 QQ/微信截图 -> 切出单张卡片 -> 解析出标题/UP主 -> 搜 B 站接口或直接解析链接 ->
悬浮长条展示结果 -> 点击复制 bvid 并跳转 B 站 App。

Kotlin 端是从一份 Python 原型（`bilibili/ocr/parser.py` 等）移植过来的，用 ML Kit 替代
移动端跑不动的 PaddleOCR，用原生 `HttpURLConnection` 替代 `bilibili_api`/`rapidfuzz`。

## 当前状态：功能链路已跑通，处于 OCR 识别质量调优阶段

### 已完成
- 悬浮球 + 前台服务截图（`ScreenCaptureService`，每次点击重建 VirtualDisplay 保证拿到最新帧）
- OCR：ML Kit 中文识别 + `TiledOcrEngine` 分条识别去重（见下方"OCR 优化"）
- QQ/微信截图判断、卡片切分、标题/UP主解析（正则清洗 OCR 噪声）
- BV号/av号/短链接直接识别走 `view` API，跳过搜索
- 否则标题、UP名分别搜 B 站公开搜索接口，按 bvid 合并去重，用自研 LCS 模糊匹配排序
- 点击结果复制 bvid 并跳转 B 站 App / 浏览器兜底
- 手动校准模式（`CalibrationActivity`，固定高度切卡片，应对 `LayoutParser` 自动切分不准的情况）

### 测试覆盖
- **2026-07-27 才发现：`./gradlew testDebugUnitTest` 一直没法真正跑起来**——host机唯一装的是
  Oracle JDK 25，`gradle/gradle-daemon-jvm.properties` 里 `toolchainVersion=25` 把 Gradle daemon
  锁死在 JDK25，而 Robolectric 4.14.1 内置的 ASM 解析不了 JDK25 编译出的 class 文件
  （`Unsupported class file major version 69`），导致所有 Robolectric 单测之前全部静默失败/
  没被真正执行过。已改成 `toolchainVersion=21` 并用本机 `C:\Users\admin\.jdk\jdk-21.0.8`
  跑通。**这意味着下面"通过"的说法在这次之前都没被验证过。**
- `TiledOcrEngineTest`（5个）、`UpscalingOcrEngineTest`（5个）：真正跑通，10/10 通过
- `BilibiliCardParserTest`（3个）：**首次真正跑起来后发现 2/3 失败**，暴露了
  `BilibiliCardParser.kt` 里两个之前完全没被测试覆盖到的真实 bug。**2026-07-27 已修复**：
  1. `UP_MARKER` 正则原为 `Regex("UP.{0,2}[:：]?")`（`BilibiliCardParser.kt:17`），在没有冒号分隔、
     UP名紧跟徽标文字之后时（如"UP主老番茄"）会贪婪多吃1-2个字符，把名字开头吞掉
     （"老番茄"→"番茄"）。改成 `{0,1}`（"主"或其误识别只占1个字符）。
  2. `parseQq()` 里用 `up.isEmpty()` 当作"名称是否借用自上一行"的判断依据（`BilibiliCardParser.kt:156`
     旧代码），但两者不等价——名称直接从徽标行取到时`up`同样非空，导致UP名和徽标同行、UP主行前
     只有一行标题的场景下把这唯一一行标题误判为空丢弃。改成显式的`borrowedFromPrevLine`布尔值
     而不是用`up`是否为空反推。
  3/3 全部通过。
- `LayoutParserTest`：之前是空文件没有任何 `@Test` 方法（之前一直没跑起来所以没报错，
  跑通JDK后才发现直接报 `InvalidTestClassError`）。**2026-07-27 已补上 4 个针对
  `findAnchors()` 三级兜底（logo→播放量→粉丝数）的测试**，全部通过
- `PipelineDiagnosticTest`（androidTest）：不是真正的测试，是跑 4 张真机样例图、把每一步
  中间结果打到 logcat 供人工核查的调试工具——目前调 OCR/搜索质量主要靠这个
- **2026-07-27 已补：搜索/网络层自动化测试。**
  - `FuzzyMatcherTest`（9个）：纯逻辑，覆盖`ratio()`的LCS公式和`rank()`的作者门槛过滤/退回全量/加权排序。
  - `BvidUrlDetectorTest`（6个）：纯逻辑，覆盖BV号/av号/短链接识别、跨行拼接、去重。
  - `BiliSearchClientTest`（6个）、`VideoUrlResolverTest`（6个）：给`BiliSearchClient`/
    `VideoUrlResolver`的构造函数加了`baseUrl`参数（默认仍是`https://api.bilibili.com`，
    生产代码调用处不用改），测试里用JDK内置`com.sun.net.httpserver.HttpServer`在本机起假接口，
    不打真实网络请求即可验证JSON解析、非200/非0 code/JSON格式错误的兜底、结果数上限10条、
    302跳转短链解析等分支。两个类都依赖`org.json.JSONObject`（Android SDK类，纯JVM无实现），
    故这两个测试类和`FuzzyMatcherTest`/`BvidUrlDetectorTest`不同，仍需要`@RunWith(RobolectricTestRunner::class)`。

### 已知问题
- ML Kit 对小字（B站 logo、粉丝数/播放数数字、"UP主"标记）识别噪声大，例如
  "哔哩哔哩"→"啤哩啤哩"，"UP主"→"UP国"，"7.8万播放"→"7.8万搔放"（详见 `raw_ocr_dump.txt`）
- 解析器（`LogoDetector` 用 Levenshtein 模糊匹配、`BilibiliCardParser` 用宽松正则）目前是
  针对已观察到的错误模式反应式写的，属于"绕过噪声"而不是"消除噪声"

## OCR 优化：分块避免压缩（已完成实验，已应用结论）

**思路（2026-07-26 想到的）**：整图直接扔给 ML Kit 之前，先切成不会被内部压缩的小条再分别识别，
这样小字能保留更多细节，不会在整图缩放时被压糊或压没。

**现状**：`TiledOcrEngine`（`app/src/main/java/com/example/biliscanner/ocr/TiledOcrEngine.kt`）
实现了这个思路：
- 高度方向切成横条分别识别（`stripHeight`/`overlapPx` 可配置）
- 重叠区域按 IoU 判定同一行文字，保留离裁切边界更远（margin 更大）的一份
- 已接入生产路径（`ScreenCaptureService`）和校准页面（`CalibrationActivity`）

新增 `UpscalingOcrEngine`（`app/src/main/java/com/example/biliscanner/ocr/UpscalingOcrEngine.kt`），
在送入 delegate 前把 bitmap 按 `scaleFactor` 放大（`Bitmap.createScaledBitmap`），识别完再把坐标
按同比例缩回，可以和 `TiledOcrEngine` 叠加使用。

**2026-07-27 实测结果**：用 `OcrTilingExperimentTest`（androidTest，跑在 `BiliScannerTest` 模拟器上）
对 4 张人工核对过"正确答案"的测试图，跑了 7 种配置，精确子串匹配统计命中数（不借助
`LogoDetector` 模糊纠错，避免掩盖差异）。汇总矩阵（满分均为 6）：

| 配置 | logo(哔哩哔哩) | UP主 | 播放 |
|---|---|---|---|
| baseline（不切条） | 0/6 | 3/6 | 3/6 |
| tiled_900_250（旧生产配置） | 0/6 | 3/6 | 4/6 |
| **tiled_500_150** | **0/6** | **5/6** | **6/6** |
| tiled_300_100 | 1/6 | 4/6 | 5/6 |
| tiled_900_250 + 放大2x | 0/6 | 3/6 | 5/6 |
| tiled_500_150 + 放大2x | 1/6 | 3/6 | 4/6 |
| tiled_300_100 + 放大2x | 0/6 | 3/6 | 6/6 |

**结论**：
1. **`stripHeight=500, overlapPx=150` 完胜旧生产配置**（UP主 5/6 vs 3/6，播放 6/6 vs 4/6，logo 打平），
   证明 900px 确实切得太粗，验证了"分块避免压缩"这个思路本身是对的，只是参数没调够细。
   已应用到生产：`ScreenCaptureService.kt` 和 `CalibrationActivity.kt` 的 `TiledOcrEngine` 构造
   都改成了 `stripHeight = 500, overlapPx = 150`。
2. **2x 放大没有稳定收益，甚至会拖累效果**（叠加到 500/150 上反而把 UP主命中从 5/6 拉低到 3/6），
   插值放大换分辨率这个假设没有被数据支持，**不采用**。
3. **B站 logo（"哔哩哔哩"）在所有配置下都几乎认不出来**（最高只有 1/6），说明这不是分辨率/压缩
   问题，是 ML Kit 中文模型对这个 logo 字体本身的识别短板——`LogoDetector` 的 Levenshtein 模糊
   匹配这层容错**仍然必要**，不会被切条参数调优取代。

实验代码（`OcrTilingExperimentTest.kt`）保留在 androidTest 里，后续换测试图或再调参数可以复用。

**2026-07-27 补充：logo指标要用生产实际的模糊匹配重新看，不能只看精确子串。**
上面表格里的logo命中数是"哔哩哔哩"精确子串匹配，只反映ML Kit原始输出，脱离了生产环境
`LogoDetector`本来就有的Levenshtein编辑距离容错（见"已知问题"）。把 `OcrTilingExperimentTest`
的logo打分换成 `LogoDetector.isLogo()`（生产实际用的判定逻辑）重跑一遍，结果差异巨大：

| 配置 | logo(精确子串) | logo(LogoDetector模糊匹配) |
|---|---|---|
| baseline（不切条） | 0/6 | 5/6 |
| tiled_900_250（旧生产配置） | 0/6 | 6/6 |
| tiled_500_150（当前生产配置） | 0/6 | **6/6** |
| tiled_300_100 | 1/6 | 6/6 |

**结论：生产环境实际的logo识别准确率早就是满分/接近满分，之前"哔哩哔哩几乎认不出来"
的结论是测量方式的假象，不是真实的产品问题。** `LogoDetector`的模糊匹配已经把ML Kit的
噪声兜得很干净，不需要再为logo这块单独调 `LOGO_KEYS`/Levenshtein阈值。

## 结果切分：新增粉丝数三级兜底锚点（2026-07-27）

**背景**：`LayoutParser.findAnchors()`原来是logo→播放量的两级兜底（logo识别失败时退到"播放"
文字锚点）。用户提出粉丝数（如"9.9万粉丝"）在4张测试图里识别都很稳定，可以作为再往下一级
的兜底，防止极端情况下logo和播放量文字都没识别出来、导致整张卡片切不出来。

**实现**：`LayoutParser.kt` `findAnchors()` 加了第三级——logo和播放量锚点都为空时，退到
"包含'粉丝'"的文字块。三级之间互不混用（同一张截图只用其中一级的锚点集合），避免同一张
卡片的logo+播放量+粉丝数被当成3个不同锚点切裂成多张卡片。

**注意**：粉丝数锚点相对卡片边界的像素偏移不如logo/播放量稳定（`raw_ocr_dump.txt`里
img1第一张卡片logo→粉丝Δy≈260，img3logo→粉丝Δy≈197，浮动较大），所以粉丝数只作为
"兜底的兜底"参与已校准模式的 `splitQqCalibrated`/`splitWechatCalibrated`（复用固定`height`
+30偏移，会比logo锚点更容易切偏），未校准模式的启发式 `splitQq`/`splitWechat` 同样会用到它。
这是"有锚点总比切不出卡片好"的权衡，不是精确切分方案。

`LayoutParserTest.kt`（之前是空文件）补了4个测试覆盖这三级兜底优先级和"完全没有锚点返回
空列表"的情况，全部通过。

## 待办清单
- [ ] 如果实测发现粉丝数兜底锚点切出的卡片边界偏差较大，考虑单独校准它的固定偏移量
      （而不是复用logo/播放量的 `height`/`+30`），见上方"结果切分"

# Development Environment

Use JDK 21 for Android development.

JDK path:
C:\Users\admin\.jdk\jdk-21.0.8

Do not use system Java 25.
Use this JDK for Gradle:
C:\Users\admin\.jdk\jdk-21.0.8