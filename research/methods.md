# Instagram Reel/帖子下载 — 解析方法调研（2026-12-10）

示例链接：https://www.instagram.com/reel/DgTp4c0hWK_/ （作者 @pollo.ai_jp，日语 AI 动画 reel）
shortcode `DgTp4c0hWK_` → media ID `4040757489825047231`（base64-64 字母表 `A-Za-z0-9-_` 逐位 ×64 累加；
注意 media ID 约 19 位，Java 里必须用 long，不能用 int/double）。

研读的 GitHub 仓库（2026-12-10 当天浅克隆，只读）：
- Vette1123/social-media-downloader（Next.js，多平台下载器；`src/lib/downloader.ts`）
- parthmax2/parth-dl（零依赖 Python；`parth_dl/extractors.py`，743 行）
- AMREESHAYS/Mone（Android + yt-dlp；`app/src/main/java/com/example/mone/Downloader.kt`）

## 本机实测（2026-12-10，本 VM 的 Cloudflare 数据中心出口，Python 直连）

| 通道 | 结果 |
|---|---|
| ① embed captioned | ✅ 200，231 KB，`contextJSON` 里 `gql_data.shortcode_media` 含 `video_url`；Range 探针 HTTP 206，`video/mp4`，`ftypisom` |
| ② 爬虫视图（crawler UA） | ✅ 200，824 KB，`"pk":"4040757489825047231"` 锚点后 `video_versions[0].url` 可取；Range 探针 HTTP 206，`video/mp4`，`ftypisom`（与①是同一视频的不同 CDN 节点） |
| ③ Polaris 免登录 GraphQL | 部分：首页 LSD token ✅、`get_ruling_for_content` 返回 `status: ok` ✅，但 `/api/graphql` POST 返回 HTML 登录壳（doc_id 可能已换/被拒）——App 内按 parth-dl 原样实现作尽力尝试，不依赖它 |
| ④ ddinstagram 镜像 | ❌ 本 VM 上连接被远端直接关闭（Remote end closed）；App 内保留作兜底，手机住宅 IP 上可能可用 |
| ⑤ Cobalt 公共实例 | ❌ `co.otomir23.me` 25 秒超时；`cobaltapi.cjs.nz` 400 `error.api.fetch.empty`（它自己拉不到 IG）。App 内保留作最后兜底 |
| ⑥ WebView 渲染 | 未在本 VM 实测（需安卓 WebView）；App 内实现，与抖音 App 的通道 4/5 同路 |

## 第二条测试 reel（Ty 2026-12-10 21:38 追加）

链接：https://www.instagram.com/reel/Dbs42SXBVWE/?dmpr=YTAyY2tscHBma2J6
shortcode `Dbs42SXBVWE` → media ID `3957788193721767300`；作者 @rz_ai_space（RZ_AI_SPACE），
文案「妳誰呀？！妳….. #搞笑 #ai #日常 #靠北」（AI 搞笑 reel）。

| 通道 | Reel 1 DgTp4c0hWK_ | Reel 2 Dbs42SXBVWE |
|---|---|---|
| ① embed captioned | ✅ video_url（scontent-mia5-2），206 video/mp4 ftypisom | ✅ video_url（scontent-sjc6-1），206 video/mp4 ftypisom |
| ② 爬虫视图 | ✅ video_versions（scontent-ord5-1），206 video/mp4 | ✅ video_versions（scontent-mia3-3），206 video/mp4 |
| ③ Polaris GraphQL | 部分通过（LSD + ruling ok，/api/graphql 返回 HTML 壳） | 未单独重测（与 reel 1 同一流程） |
| ④ ddinstagram | ❌ 连接被远端关闭 | ❌ 连接被远端关闭 |
| ⑤ Cobalt otomir23 | ❌ 超时/断开 | ❌ 400 error.api.fetch.empty |
| ⑤ Cobalt cjs.nz | ❌ 400 error.api.fetch.empty | ❌ 400 error.api.fetch.empty |

结论：两条示例 reel 在本 VM 上不登录都能拿到直链（①②均已验证为真 MP4），手机住宅 IP 预期更好。
④⑤在本 VM 上对两条 reel 全部失败，仅作兜底保留。

## 第三条测试 reel（Ty 2026-12-10 21:40 追加）

链接：https://www.instagram.com/reel/Dfw9uCih1uG/?knvt=MWZqbmZnc3c3ODV6dw==
shortcode `Dfw9uCih1uG` → media ID `4030993111156480902`；作者 @rz_ai_space（RZ_AI_SPACE），
文案「一愣之下 愣了一下😵‍💫 #搞笑 #ai #日常」（与 reel 2 同一作者的 AI 搞笑 reel）。

| 通道 | Reel 3 Dfw9uCih1uG |
|---|---|
| ① embed captioned | ✅ video_url（scontent-atl3-1），206 video/mp4 ftypisom |
| ② 爬虫视图 | ✅ video_versions（scontent-sjc3-1），206 video/mp4 ftypisom |
| ④ ddinstagram | ❌ 连接被远端关闭 |
| ⑤ Cobalt otomir23 / cjs.nz | ❌ 两家均 RemoteDisconnected（远端断开） |

三条 reel 总表（本 VM，2026-12-10 当晚三次复测）：① embed 3/3 ✅，② crawler 3/3 ✅，
④ ddinstagram 0/3，⑤ Cobalt 0/3。③ Polaris 只在 reel 1 上测过（LSD + ruling 通过，GraphQL 返回 HTML 壳）。
Instagram 视频本身无水印（与抖音不同），所以没有 playwm 校验门；只做「含 watermark 一律拒绝」的安全检查。

## v1.1 变更（2026-12-10 晚，Ty 手机实测后）

### 触发 bug（Ty 的调试日志截图，21:55）
`出错：java.net.UnknownHostException: Unable to resolve host "www.instagram.com": No address associated with hostname`，
随后 `任务失败：解析时出了点问题`。v1.0 的 `doParse()` 先调 `followRedirects(url)`，
一抛异常整个任务直接死，通道 1–6 一条都没试——包括根本不用 instagram.com 的
Cobalt 与 ddinstagram。

### 关键新信息（Ty 22:01 前后确认）
- 官方 Instagram App 在他手机上能正常看 reel——instagram.com 本身可达，
  只是没覆盖到 IG无水印这个 App：VPN/代理是按应用分流的，或 Instagram 在
  出境易虚拟环境里、IG无水印装在主系统里。这是按应用分的网络出口差异，
  不是链接问题、不是解析逻辑 bug。
- Ty 把代理关掉重开后，下载就通了（v1.0 也能下）。所以 v1.1 不再紧急，
  按原计划做成 robustness 改进。

### v1.1 改动（versionCode 2 / versionName 1.1，同包名同签名，可覆盖安装 v1.0）
1. **跟随跳转不再判死**：`followRedirects` 抛异常时记日志、按原链接提 shortcode
   继续走通道（`?lqvp=` / `?knvt=` 分享参数本来就不影响 shortcode 提取，
   已用 Ty 的三条实链验证：shortcode 与 media ID 均正确提出）。
2. **DNS 失败时改走非 Instagram 通道**：instagram.com 解析/连接不上时，
   跳过同样依赖它的通道 3（Polaris）与通道 6（WebView），先试通道 5 Cobalt、
   再试通道 4 ddinstagram；instagram.com 通的时候保持原顺序 1→1b→2→3→4→5→6。
   每条通道失败日志现带异常类名 + 信息。
3. **代理设置（关键修复）**：设置里新增「代理（Instagram 打不开时先看这里）」：
   类型 HTTP / SOCKS 单选 + 地址 + 端口，存 SharedPreferences（重启不丢），
   空 = 直连。全部 `HttpURLConnection`（跟随跳转、各通道、Cobalt、下载）
   都经 `openConnection()` 走该代理；主界面开关下方另有一行代理状态，
   不用进设置也看得见。设置与关于里用白话写明：官方 Instagram 能看、
   这个 App 却解析不到时，说明 VPN 只管了 Instagram、没管这个 App——
   把这个 App 加进 VPN 允许名单（或改全局），或在这里填代理。
   注意：通道 6 WebView 走系统网络，不走设置里的代理（App 内已记日志提醒）。
   不 hardcode 任何代理地址/端口——Ty 自己填。
4. **DNS 失败白话提示**：全失败时显示「手机现在解析不到 instagram.com，
   但官方 Instagram 能正常看，说明 VPN 只管了 Instagram、没管这个 App：
   先把这个 App 加进 VPN 的允许名单（或把 VPN 改成全局），再点一次重试；
   也可以在设置里的「代理」填代理地址和端口」。
5. **按钮变形修复**：忙碌文案由「正在处理第 1/3 个…」缩短为「下载中 1/3」；
   「粘贴链接」与主按钮都设单行 + 超长省略，字号统一 16sp，两按钮在
   空闲/忙碌状态下高度永远一致。
6. **新图标**：圆角方底 + 对角线渐变（左上紫 #833AB4 → 粉 #E1306C →
   红 #FD1D1D → 右下橙 #FCAF45），白色相机图形（圆角方框描边 + 中央圆形
   镜头描边 + 右上角小圆点），全部自己用 make_icon.py 画（非官方素材）。
   各密度 PNG + 圆形版 + 自适应前景已重生成并验过像素：角落紫、右下橙、
   描边/镜头/圆点纯白、圆角透明、自适应前景图形包围盒 84..347 落在
   中央 66dp 安全区（79..353）内。

### v1.1 本 VM 验证（2026-12-10 晚）
- 构建通过：aapt2 → javac → d8 → zipalign → apksigner，`apksigner verify` OK，
  签名 SHA-256 `7bf2d1ac…61b29d`（与 v1.0/抖音/夸克同一密钥），
  `aapt2 dump badging`：`com.amani.igdl v1.1`，APK 170,461 字节。
- 交付 APK 内核查：新图标像素在包内（角落紫、描边白、圆点白、右下橙），
  dex 含「下载中」「版本 1.1」「proxy_type」「SOCKS」，旧文案「正在处理第」已消失。
- 辅助方法实测（从源码逐字抽取的静态方法编译运行）：三条实链 shortcode
  均正确（`?lqvp=` 链接不截断，media ID 4040757489825047231 正确）；
  Ty 日志里的 UnknownHostException 被 `isNetworkFailure` 正确识别，
  Cobalt 域名不误判；跳转失败回落到原链接后 shortcode 照常提出。
- 代理 plumbing：本地测试代理经 curl `--noproxy '' -x` 验证返回 `VIA-PROXY`
  （直连返回 `DIRECT`），证明代理服务器本身工作；但本 VM 的沙箱会拦截
  Java 的原始 TCP（返回 "Other TCP connections is turned off"），所以
  Java 侧的 `URL.openConnection(Proxy)` 未能在这台 VM 上跑通——这是
  VM 沙箱限制，不是 App 代码问题（用的就是 Android 标准 API，手机端
  不受此限）。手机端代理实测仍待 Ty 试。
- 未变：6 通道解析、剪贴板/队列/记录/播放器、保存目录
  Movies/Pictures/Instagram下载、零第三方库、无登录、无 key。

## v1.2 变更（2026-12-10 晚，Ty 明确要求：下过的别再重复下）

### 之前的状态（代码核实过，如实写）
- v1.1 只在链接排队/处理中去重（`activeUrls`）和剪贴板即时去重
  （`lastClipUrl`）；`finishTask()` 会把链接从 `activeUrls` 里删掉。
- 所以下完之后再贴同一条链接，会重新解析、重新插一条 MediaStore
  记录，相册里出现重复文件。`knownSavedKeys/knownSavedNames` 只用来
  在启动恢复时不让历史列表出现重复行，从来不拦重下。

### v1.2 改动（versionCode 3 / versionName 1.2，同包名同签名，可覆盖安装 v1.1）
Ty 中途把要求从「直接跳过」改成了「弹框让用户选」，以下按最终要求实现：
1. **持久记录**：每次成功保存都把 shortcode 记进 SharedPreferences
   （`downloaded_shortcodes` StringSet + `downloaded_files_<短码>` =
   文件名列表，`\n` 拼接；图集按整条帖子记一次）。启动时读回内存，
   重启不丢。删了记录的文件不会留僵尸：见第 3 条。
2. **入队前核对（不联网）**：`enqueueText()` 里先提 shortcode
   （`extractShortcode` 已有，`?lqvp=`/`?knvt=` 参数不影响），
   在记录里就去相册按记下的文件名查 MediaStore
   （只认 Movies/Pictures/Download 下的 `Instagram下载` 子目录，
   其它地方同名文件不算；`IS_PENDING=1` 的半成品不算）：
   - 文件还在 = 重复；
   - 文件不在了 = 清掉这条记录，按新链接正常下载（用户删了就是想重下）。
3. **手动操作弹选择框（不静默跳过、不限死重下）**：
   - 单条重复：标题「这条已经下过了」+ 文件名，按钮「不用了 / 再下一次」；
   - 多条重复：**一次**汇总框（列出文件名，最多 5 条，多的写「等 N 条」），
     按钮「跳过已下过的 / 全部再下一次」；绝不一条弹一个框；
   - 新链接照常先入队开下，选择框只管重复的那几条；
   - 关掉框（返回键/点外面）按「跳过」处理。
4. **剪贴板自动下载不弹框**：复制新链接后自动触发时，重复的直接跳过，
   只给一句话「这条已经下过了」，并把已有的那条亮出来（点它播已存文件）。
   想选「再下一次」就手动点「解析并保存」，会弹框。
5. **跳过的绝不显示为失败**：状态写「✓ 已经在相册里了」，
   提示写「这条已经下过了」，不写「没下成」。
6. **「再下一次」是用户亲手点的**：走强制入队（`forceRedownload`），
   入队检查和保存时的同名检查都绕过，照常重下一份；重下完记录更新为新文件名。
7. **保存时安全网**：每个分段存入 MediaStore 前，先查同名文件是否已在
   相册里——在就不重复插一条，用已有的那条；图集逐段判断。
   这也是 v1.0/v1.1 旧下载的兜底：它们没有 shortcode 记录，文件名能对上
   就认作已下过（状态同样写「已经在相册里了」），并顺手补记 shortcode，
   下次再贴就能走 shortcode 记录。海报（手动/自动）同样先查同名，已有就不重复存。
8. **已知限制（手机实测时注意）**：
   - 旧下载的文件名兜底依赖「文件名算出来一模一样」：标题变了、
     「文件名」设置从「标题」换成「标题＋作者」（或反过来）、
     或无标题时用的时间戳文件名（`Instagram视频_yyyyMMdd_HHmm`，
     分钟不同名就不同），都对不上，就会重复下一份——这是文件名本身的
     局限，只能靠 v1.2 之后的新记录（shortcode）根治；
   - 两条不同的帖子文案标题完全一样时，文件名会撞车，保存时安全网会
     把后一条认作已下过而不重下（概率低，文案+作者都相同的帖子才撞）；
   - 手动再贴同一条、每次都选「不用了」，每次都会再弹一次框
     （没有做「本次不再问」——Ty 要的就是每次都让他选）。

### v1.2 本 VM 验证（2026-12-10 晚）
- 构建通过：aapt2 → javac → d8 → zipalign → apksigner，`apksigner verify` OK，
  签名 SHA-256 `7bf2d1ac…61b29d`（与 v1.0/v1.1/抖音/夸克同一密钥），
  `aapt2 dump badging`：`com.amani.igdl v1.2`，APK 174,557 字节。
- 交付 APK 内核查：dex 含「再下一次」「不用了」「跳过已下过的」
  「全部再下一次」「这条已经下过了」「已经在相册里了」
  「downloaded_shortcodes」「downloaded_files_」「版本 1.2」；
  旧文案「正在处理第」已消失（「下载中 1/3」是运行时拼接的，只查到「下载中」）。
- 单元测试 `test/DedupTest.java`（纯 JVM，直接调 MainActivity 真正的
  static 方法，不碰安卓运行时）：**26/26 通过**——三条实链 + /p/ +
  instagr.am + /share/ 的 shortcode 均正确；去重决策表 6 种组合全对
  （没记录→下；记录有但文件没了→清记录重下；记录有且文件在→手动弹框/
  自动跳过）；文件名映射拼合/拆分往返（单视频、图集 3 段、空）全对；
  选择框文案（单条含文件名、多条汇总计数与「等 7 条」截断）全对。
- **VM 上验证不了的部分（诚实写）**：SharedPreferences 存取、
  MediaStore 查相册、弹框本身、入队→弹框→重下的整条 UI 流程，
  都要安卓运行时，只能手机实测；排队中去重（`activeUrls`）是 v1.1
  原样代码，只靠走查，没单独跑——它在 v1.1 的手机实测里已工作过
  （三条链接批量入队时没有重复行）。
- 未变：6 通道解析、代理设置、Instagram 风格图标、「下载中 1/3」按钮、
  保存目录 Movies/Pictures/Instagram下载、零第三方库、无登录、无 key。

## 各通道精确规格（App 实现顺序）

### 通道 1 — embed 页（parth-dl 首选；smd 用于 /p/ 链接的首选）
- URL：`https://www.instagram.com/p/<shortcode>/embed/captioned/`（也试不带 captioned 的 `/embed/`）
- 头：桌面 Chrome UA（`Mozilla/5.0 (Windows NT 10.0; Win64; x64) … Chrome/126.0.0.0`），
  `Accept: text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8`，
  `Accept-Language: en-US,en;q=0.9`，`Sec-Fetch-Dest: document` / `Sec-Fetch-Mode: navigate` / `Sec-Fetch-Site: none`
- 解析：找 `"contextJSON":`，其值是 JSON 字符串（双重编码），解码两次 →
  `gql_data.shortcode_media`：`video_url`（单视频）、`display_url`（封面/单图）、
  `edge_sidecar_to_children.edges[].node`（图集：每 child 的 `video_url` 或 `display_url`）、
  `edge_media_to_caption.edges[0].node.text`（文案）、`owner.username`、`is_video`、`data-media-type`
  （`GraphVideo`/`GraphImage`/`GraphSidecar`）。注意：reel 的 embed 有时只给 `is_video:true` 而无 `video_url`，
  此时本通道判失败（绝不把封面图当视频交出去），交给通道 2。
- 旧式备用键（同一页内）：`window.__additionalDataLoaded(…, {items:[…] / graphql:{shortcode_media}})`、
  `window._sharedData.entry_data.PostPage[0].graphql.shortcode_media`。

### 通道 2 — 爬虫视图（smd 的 reel 主力：embed 拒绝 reel 时唯一免登录真视频源）
- URL：`https://www.instagram.com/reel/<shortcode>/`（/p/ 链接也可用同一页）
- 头：爬虫 UA `facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)`，
  `Accept: text/html,application/xhtml+xml`。浏览器 UA 拿到的壳里没有媒体数据，必须用爬虫 UA。
- 解析：先定位锚点 `"pk":"<mediaId>"`（mediaId 由 shortcode 算出），锚点后 80,000 字符内找
  `video_versions`，再取其后 9,000 字符内第一个 `"url":"https:…"`，按 JSON 字符串解码
  （URL 带 `\/` 和 `\u00253D` 等转义，直接当 JSON 字符串 parse 一次即还原）。
  同理取 `image_versions2` 首个 `candidates[].url` 作封面；`og:title` 形如 `作者 on Instagram: "文案…"`，
  由此取作者与标题。429 时 Instagram 在限流该 IP，App 内记日志、不硬重试。
- 兜底：锚点找不到时，全页搜 `"video_url":"https:…"` 与 `og:video` meta。

### 通道 3 — Polaris 免登录 GraphQL（parth-dl 第二通道；本 VM 未验证通过）
- ① GET `https://www.instagram.com/`（桌面 UA），从首页取 LSD token：
  正则 `\["LSD",\[\],\{"token":"([^"]+)"`，并收集 `csrftoken` cookie。
- ② GET `https://i.instagram.com/api/v1/web/get_ruling_for_content/?content_type=MEDIA&target_id=<mediaId>`
  头 `X-IG-App-ID: 936619743392459`、`X-ASBD-ID: 198387`、`X-IG-WWW-Claim: 0`；需 `status: ok`。
- ③ POST `https://www.instagram.com/api/graphql`（`application/x-www-form-urlencoded`）：
  `lsd`、`fb_api_caller_class=RelayModern`、
  `fb_api_req_friendly_name=PolarisLoggedOutDesktopWWWPostRootContentQuery`、
  `server_timestamps=true`、`variables={"media_id":"<mediaId>"}`、`doc_id=27130156389949648`；
  另加头 `X-FB-Friendly-Name`（同名）、`X-CSRFToken`、`X-FB-LSD`、`X-Requested-With: XMLHttpRequest`、
  `Referer: https://www.instagram.com/reel/<shortcode>/`。
- 解析：`data.xig_polaris_media.if_not_gated_logged_out`：
  `video_versions[]`（取宽高最大者）、`image_versions2.candidates[0]`、单图/图集 `carousel_media[]`、
  `caption.text`、`user.username`。返回 HTML 而非 JSON 时判失败。

### 通道 4 — ddinstagram 镜像（仅兜底）
- URL：`https://www.ddinstagram.com/reel/<shortcode>/`（/p/ 形式同理），桌面 UA。
- 解析：`og:video` / `og:video:secure_url` meta 与 `"video_url"`。本 VM 上连接被拒，手机端可能可用。
  （同类 vxinstagram.com 对示例返回 404，未采用。）

### 通道 5 — Cobalt 公共实例（仅最后兜底；smd 当前公共实例列表）
- 实例（按序）：`https://co.otomir23.me/`、`https://cobaltapi.cjs.nz/`
  （`co.wukko.com` 不在 smd 当前列表中；`rue-cobalt.xenon.zone` 已于 2026-09-06 下线，返回 530，勿加）。
- 请求：POST 实例根地址，`Accept: application/json`，`Content-Type: application/json`，
  body `{"url":"<原链接>","videoQuality":"max","filenameStyle":"basic"}`，12 秒超时。
- 响应：`status: tunnel|redirect` → `url` 即直链（tunnel 可直接下载）；
  `status: picker` → `picker[]` 每项的 `url`（图集）；
  `status: error` → 失败，换下一实例。注意：Cobalt 有时会用封面 JPEG 冒充视频
  （`status: tunnel` 但文件名是 .jpg）——App 内按文件名后缀判断，reel 链接拿到图片时判失败，
  绝不把 JPEG 存成 .mp4。

### 通道 6 — WebView 渲染（兜底；与抖音 App 通道 4/5 同路）
- 隐藏 WebView（手机 UA）加载 `https://www.instagram.com/reel/<shortcode>/`，加载完等 2 秒，
  JS 取 `document.documentElement.outerHTML`，用通道 1/2 的解析器重跑；
  再取 `document.querySelector('video')` 的 `currentSrc/src`，只收
  `cdninstagram.com` / `fbcdn.net` / `scontent*` 域名且不含 watermark 的地址。

## 明确不用的通道
- `/api/v1/media/<id>/info/`（i.instagram.com）：无 session 时返回约 600 KB 登录墙，无媒体数据；
  smd 与 parth-dl 均只在有 `IG_SESSIONID` 时用。App 不登录，所以不发此请求。
- 旧版 GraphQL `/graphql/query/?doc_id=8845758582119845`（`xdt_shortcode_media`）：
  Instagram 于 2026-08-15 退役该 persisted query，登录/未登录一律返回
  `{"errors":[{"message":"execution error"}],"data":null}`。smd 已于 2026-08-15 删除该提取器。
- Stories / Highlights：只对登录账号开放，不支持（App 不登录）。

## 其它要点
- `/share/<code>` 与 `instagr.am/<code>` 分享短链：先跟随跳转到 canonical `/reel/<code>/` 或 `/p/<code>/` 再解析。
- Cookie：全程收集 `Set-Cookie`（`csrftoken`、`mid`、`ig_nrcb` 等）并在同次解析的后续通道里回带。
- 直链域名均为 `*.cdninstagram.com`（`scontent-*.cdninstagram.com`）；下载时 Referer 用
  `https://www.instagram.com/`，UA 用桌面 Chrome。
- 公共头常量：`X-IG-App-ID: 936619743392459` 是 Instagram 网页客户端自己的公开 ID，不是密钥。
