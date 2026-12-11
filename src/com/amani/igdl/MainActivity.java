package com.amani.igdl;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * IG无水印 —— Instagram 视频/图集下载，自有算法实现，零第三方库、零外部解析接口。
 *
 * v1.2（2026-12-10）：Ty 明确要求——同一条已经下过了就别再下。
 *     改动：每次成功保存都把 shortcode 记进 SharedPreferences（重启不丢），
 *     入队前先按 shortcode 查记录、再去相册里核对文件还在不在；
 *     文件还在 = 重复，手动操作时弹选择框「这条已经下过了」：
 *     单条是「不用了 / 再下一次」，多条是一次性汇总框
 *     「跳过已下过的 / 全部再下一次」；剪贴板自动下载时不弹框，
 *     直接跳过并提示「这条已经下过了」。文件被删了就清掉记录、允许重下。
 *     保存时同名文件已在相册里也不再重复插一条（图集按整条帖子去重一次）。
 *     「再下一次」是用户亲手点的，保存时不再拦同名文件，照常重下一份。
 *
 * v1.1（2026-12-10）：Ty 手机上直连 instagram.com 解析不到
 *     （UnknownHostException），v1.0 的 doParse 在跟随跳转那一步抛异常就
 *     直接死了，通道 1–6 一条都没试。v1.1 改成：跟随跳转失败不 abort，
 *     按原链接提 shortcode 继续走通道；instagram.com 连不上时跳过同样
 *     依赖它的通道 3/6，提前试不用 instagram.com 的通道 5 Cobalt 与
 *     通道 4 ddinstagram；设置里新增 HTTP 代理（Ty 自己填），全部
 *     HttpURLConnection 都走该代理；DNS 失败时给白话提示（开 VPN / 填代理）。
 *
 * 原理（全部在手机本地完成，不登录、不传任何数据）：
 *  1. 从分享文案里提取链接（一次可提取多条，排队逐个处理），跟随跳转到
 *     canonical 地址，解析出 shortcode（instagram.com/reel|p|tv|share/<码>）；
 *  2. shortcode 按 Instagram 的 base64-64 字母表算出 numeric media ID（long）；
 *  3. 六条解析通道按顺序尝试（方法来源：GitHub Vette1123/social-media-downloader、
 *     parthmax2/parth-dl、AMREESHAYS/Mone 的公开实现，见 research/methods.md）：
 *     通道1 embed 页（/p/<码>/embed/captioned/ → contextJSON 的 shortcode_media，
 *       含 video_url / 图集 children）→ 通道2 爬虫视图（facebookexternalhit UA
 *       请求 /reel/<码>/，按 "pk":"<mediaId>" 锚点取 video_versions）→ 通道3
 *       Polaris 免登录 GraphQL（LSD token + get_ruling_for_content + doc_id
 *       27130156389949648）→ 通道4 ddinstagram 镜像（og:video）→ 通道5 Cobalt
 *       公共实例（POST /，tunnel/redirect/picker）→ 通道6 WebView 渲染兜底；
 *  4. Instagram 视频本身无水印，只做「含 watermark 一律拒绝」的安全检查；
 *     reel 只拿到封面图时判通道失败，绝不把封面当视频交出去；
 *  5. 保存走 MediaStore 进系统相册（视频在「Movies/Instagram下载」，
 *     图片在「Pictures/Instagram下载」），文件名用文案标题。
 * 不用的通道（已核实）：/api/v1/media/<id>/info/ 无 session 只返回登录墙；
 * 旧版 GraphQL doc_id 8845758582119845 已于 2026-08-15 被 Instagram 退役。
 *
 * 使用流程（与「Instagram无水印」v2.2 相同，Ty 已认可）：
 *  - 在 Instagram 复制链接 → 切回本应用，剪贴板监听会自动填入并（开关打开时）自动开下；
 *  - 一个下完自动回到待命状态，不用点任何「再来一个」；
 *  - 每条任务都进下方的下载记录列表，点已完成的条目即可打开播放；
 *  - 结果卡和每条记录都有「海报」「复制介绍」「播放地址」等动作；
 *    图集（多图/多视频）会把每一张/每一段都存下来。
 */
public class MainActivity extends Activity {

    // 手机 Safari 的 UA：分享页对移动端 UA 返回带数据的版本
    private static final String MOBILE_UA =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) "
                    + "AppleWebKit/605.1.15 (KHTML, like Gecko) "
                    + "Version/16.6 Mobile/15E148 Safari/604.1";

    private static final String ALBUM_DIR = "Instagram下载";

    // 按钮小图标的配色：主操作用深绿（与启动图标底色一致），次要操作用中性灰
    private static final int ICON_GREEN = 0xFF833AB4;
    private static final int ICON_GRAY = 0xFF666666;

    // 桌面 Chrome 的 UA：通道3 请求 www.instagram.com 视频页时用
    // 爬虫 UA：Instagram 只给链接爬虫返回带媒体数据的页面，浏览器 UA 拿到的是空壳
    private static final String CRAWLER_UA =
            "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)";

    // Instagram 网页客户端自己的公开 App ID（不是密钥），GraphQL / web API 都要带
    private static final String IG_APP_ID = "936619743392459";

    private static final String DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                    + "AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/126.0.0.0 Safari/537.36";

    private EditText inputBox;
    private TextView messageLabel;      // 白话提示
    private Switch autoClipSwitch;      // 复制新链接后自动下载
    private Switch autoPosterSwitch;    // 下载视频时自动带海报
    private Button primaryButton;       // 主按钮，文案随队列状态变化
    private ProgressBar progressBar;
    private LinearLayout resultCard;    // 最近解析结果卡：封面 + 标题 + 作者 + 播放/海报/分享/复制介绍/播放地址
    private ImageView coverView;
    private TextView cardBadge;         // 结果卡封面上的 ▶ 角标
    private TextView videoTitleView;
    private TextView authorView;
    private Button cardPlayBtn;
    private Button cardPosterBtn;
    private Button cardShareBtn;
    private Button cardCopyBtn;
    private Button cardPlayUrlBtn;
    private LinearLayout historyList;   // 下载记录列表
    private TextView historyEmptyView;  // 下载记录为空时的友好提示
    private RadioGroup saveLocGroup;    // 设置：保存位置
    private RadioGroup nameStyleGroup;  // 设置：文件名风格
    private ScrollView logScroll;
    private TextView logView;
    private WebView hiddenWebView;      // 备用通道用的离屏 WebView
    private final Handler ui = new Handler(Looper.getMainLooper());

    // ---------- 队列状态 ----------
    private final ArrayDeque<TaskItem> queue = new ArrayDeque<>();
    private final Set<String> activeUrls = new HashSet<>();  // 排队中+处理中，去重用
    private boolean processing = false;
    private TaskItem currentItem;
    private int totalEnqueued = 0;      // 本轮累计入队数（按钮进度文案用）
    private int finishedCount = 0;      // 本轮已完成数
    private ParseResult lastResult;     // 最近一次解析结果（结果卡动作用）
    private TaskItem lastResultItem;    // 产生最近一次解析结果的那条记录（结果卡「播放」/点封面用）
    private TaskItem lastCompletedItem; // 最近一条下载完成的记录

    // 已保存文件的去重键（MediaStore id / 文件名）：启动恢复与本轮下载合并时防重复
    private final Set<String> knownSavedKeys = new HashSet<>();
    private final Set<String> knownSavedNames = new HashSet<>();

    // v1.2 持久去重：成功保存过的 shortcode（重启不丢）+ shortcode → 文件名。
    // 只记 shortcode 不够——要核对相册里的文件还在不在，删了的允许重下。
    private static final String PREF_DOWNLOADED = "downloaded_shortcodes";
    private static final String PREF_FILES_PREFIX = "downloaded_files_";
    private final Set<String> downloadedShortcodes = new HashSet<>();
    // 最近一次入队的结果（调用方据此给不同的白话提示，不用猜）：
    private int lastSkippedDupCount = 0;   // 剪贴板自动路跳过的重复条数
    private int lastPromptedDupCount = 0;  // 手动路等用户选的重复条数（框已弹出）

    // 播放器在另一个 Activity 里出的错，先暂存，回到主界面时写进调试详情
    private static volatile String pendingPlayerError;

    static void notePlayerError(String s) {
        pendingPlayerError = s;
    }

    // ---------- 剪贴板 ----------
    private ClipboardManager clipboard;
    private ClipboardManager.OnPrimaryClipChangedListener clipListener;
    private String lastClipUrl;                    // 上次处理过的剪贴板链接，避免重复触发
    private volatile long ignoreClipUntil = 0;     // 本应用自己写剪贴板后的忽略窗口

    private SharedPreferences prefs;

    // 设置里的代理输入框（v1.1 新增）
    private EditText proxyHostView;
    private EditText proxyPortView;
    private RadioGroup proxyTypeGroup;
    private TextView proxyStatusView;

    // 本次解析是否撞上 instagram.com 的 DNS/连接失败（v1.1）：
    // 一旦为 true，说明直连 instagram.com 不通，通道 3/6（同样依赖它）跳过，
    // 改走不用 instagram.com 的通道 4/5；全失败时给「开 VPN / 填代理」的白话提示。
    private volatile boolean instagramDnsFailed = false;

    // DNS/连接失败时给用户的白话提示（v1.1，任务要求的原话）：
    // Ty 的官方 Instagram 能正常看，说明 instagram.com 本身没问题，
    // 是 VPN 只管了 Instagram、没管这个 App（按应用分流 / 出境易虚拟环境）。
    private static final String DNS_FAIL_MSG =
            "手机现在解析不到 instagram.com，但官方 Instagram 能正常看，"
                    + "说明 VPN 只管了 Instagram、没管这个 App：先把这个 App"
                    + "加进 VPN 的允许名单（或把 VPN 改成全局），再点一次重试；"
                    + "也可以在设置里的「代理」填代理地址和端口";

    // 解析过程中的 Cookie（Instagram分享页有时会下发 ttwid 等，直接回带即可）
    private final Map<String, String> cookies = new LinkedHashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("settings", Context.MODE_PRIVATE);
        // v1.2：把以前下过的 shortcode 读回内存，入队前不用再等相册恢复
        Set<String> saved = prefs.getStringSet(PREF_DOWNLOADED, null);
        if (saved != null) downloadedShortcodes.addAll(saved);
        buildUi();

        // 剪贴板监听：应用在前台时，复制到新Instagram链接就自动处理
        clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipListener = () -> handleClipboard("监听");
        if (clipboard != null) {
            clipboard.addPrimaryClipChangedListener(clipListener);
        }

        // 接收Instagram等 App 的「分享到本应用」
        Intent intent = getIntent();
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction())) {
            String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (shared != null && !shared.isEmpty()) {
                inputBox.setText(shared);
                showMessage("已收到分享内容，点下面的按钮就能保存到" + placeName() + "。");
                log("收到 ACTION_SEND 分享文案。");
            }
        }

        // 把以前下载到相册「Instagram下载」里的视频读回下载记录（重启不丢）
        restoreHistory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshProxyStatus();
        // 播放器那边留下的错误信息，回到主界面时补进调试详情
        String perr = pendingPlayerError;
        if (perr != null) {
            pendingPlayerError = null;
            log(perr);
        }
        // 回到前台时再查一次剪贴板（监听漏掉的这里补上，去重逻辑保证不会重复处理）
        handleClipboard("onResume");
    }

    @Override
    protected void onDestroy() {
        if (clipboard != null && clipListener != null) {
            clipboard.removePrimaryClipChangedListener(clipListener);
        }
        super.onDestroy();
    }

    // ---------- 界面（纯代码构建，不用布局文件） ----------

    private void buildUi() {
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);
        int gap = (int) (10 * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        // 标题行：左边是 App 标志（和启动图标同一个造型），右边是大标题
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logoView = new ImageView(this);
        // 用启动图标的 PNG 位图（全套 mipmap 密度都有）：和桌面图标长得一模一样，
        // 且在模拟器兼容模式等环境里也能正常渲染（之前的矢量版在那种环境下是空白的）
        logoView.setImageResource(R.mipmap.ic_launcher);
        int logoSize = (int) (30 * density);
        titleRow.addView(logoView, new LinearLayout.LayoutParams(logoSize, logoSize));
        TextView title = new TextView(this);
        title.setText("IG无水印");
        title.setTextSize(20);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        titleLp.leftMargin = (int) (8 * density);
        titleRow.addView(title, titleLp);
        root.addView(titleRow);

        TextView subtitle = new TextView(this);
        subtitle.setText("粘贴Instagram链接，视频、图集、海报保存到相册");
        subtitle.setTextSize(13);
        subtitle.setTextColor(0xFF666666);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = (int) (4 * density);
        root.addView(subtitle, subLp);

        inputBox = new EditText(this);
        inputBox.setHint("把Instagram的分享文案或链接粘贴到这里（可一次粘多条）");
        inputBox.setMinLines(3);
        inputBox.setMaxLines(6);
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        inputLp.topMargin = gap;
        root.addView(inputBox, inputLp);

        // 操作行：「粘贴链接」和主按钮并排一行（权重 45 / 55）
        // 「粘贴链接」：亲手点击触发的剪贴板读取任何系统都不拦
        // （华为鸿蒙常拦后台/静默读取，这是给用户留的稳妥入口）
        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = gap;
        root.addView(buttonRow, rowLp);

        Button pasteButton = new Button(this);
        pasteButton.setText("粘贴链接");
        pasteButton.setTextSize(16);
        // v1.1：两个按钮都强制单行（+ 超长省略），高度永远一致；
        // 之前主按钮忙碌文案太长换行变高，比旁边的按钮高出一截。
        pasteButton.setSingleLine(true);
        pasteButton.setEllipsize(TextUtils.TruncateAt.END);
        setBtnIcon(pasteButton, R.drawable.ic_paste, ICON_GRAY, 20);
        LinearLayout.LayoutParams pasteLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 45);
        pasteButton.setOnClickListener(v -> onPasteButton());
        buttonRow.addView(pasteButton, pasteLp);

        primaryButton = new Button(this);
        primaryButton.setText(primaryLabel());
        primaryButton.setTextSize(16);
        primaryButton.setSingleLine(true);
        primaryButton.setEllipsize(TextUtils.TruncateAt.END);
        setBtnIcon(primaryButton, R.drawable.ic_download, ICON_GREEN, 20);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 55);
        btnLp.leftMargin = (int) (8 * density);
        primaryButton.setOnClickListener(v -> onParseButton());
        buttonRow.addView(primaryButton, btnLp);

        messageLabel = new TextView(this);
        messageLabel.setTextSize(14);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        msgLp.topMargin = gap;
        root.addView(messageLabel, msgLp);

        // 开关一：复制新链接后自动下载
        autoClipSwitch = new Switch(this);
        autoClipSwitch.setText("复制新链接后自动下载");
        autoClipSwitch.setTextSize(14);
        autoClipSwitch.setChecked(prefs.getBoolean("auto_clip", true));
        autoClipSwitch.setOnCheckedChangeListener((v, checked) -> {
            prefs.edit().putBoolean("auto_clip", checked).apply();
            showMessage(checked ? "已打开：在Instagram复制新链接，切回来就会自动下载。"
                    : "已关闭：复制后只帮你填好链接，点按钮才开始。");
        });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        swLp.topMargin = gap;
        root.addView(autoClipSwitch, swLp);

        // 开关二：下载视频时自动带海报
        autoPosterSwitch = new Switch(this);
        autoPosterSwitch.setText("下载视频时自动带海报");
        autoPosterSwitch.setTextSize(14);
        autoPosterSwitch.setChecked(prefs.getBoolean("auto_poster", false));
        autoPosterSwitch.setOnCheckedChangeListener((v, checked) ->
                prefs.edit().putBoolean("auto_poster", checked).apply());
        LinearLayout.LayoutParams sw2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        root.addView(autoPosterSwitch, sw2Lp);

        // 代理状态行（v1.1）：不用进设置也看得见当前走不走代理
        proxyStatusView = new TextView(this);
        proxyStatusView.setTextSize(12);
        proxyStatusView.setTextColor(0xFF666666);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        psLp.topMargin = (int) (4 * density);
        root.addView(proxyStatusView, psLp);
        refreshProxyStatus();

        // 设置：折叠区（保存位置 / 文件名 / 清空记录 / 关于），默认收起
        root.addView(buildSettingsPanel(density, gap));

        // （主按钮已并入输入框下方的操作行，见上方 buttonRow）

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        pbLp.topMargin = gap;
        root.addView(progressBar, pbLp);

        // 结果卡：最近一次解析的封面 + 标题 + 作者，下面带「海报」「复制介绍」
        resultCard = new LinearLayout(this);
        resultCard.setOrientation(LinearLayout.VERTICAL);
        resultCard.setVisibility(View.GONE);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = gap;
        LinearLayout cardTop = new LinearLayout(this);
        cardTop.setOrientation(LinearLayout.HORIZONTAL);
        int coverSize = (int) (72 * density);
        FrameLayout coverWrap = new FrameLayout(this);
        coverView = new ImageView(this);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverWrap.addView(coverView, new FrameLayout.LayoutParams(coverSize, coverSize));
        cardBadge = makePlayBadge((int) (26 * density));
        cardBadge.setVisibility(View.GONE);
        coverWrap.addView(cardBadge, new FrameLayout.LayoutParams(
                (int) (26 * density), (int) (26 * density), Gravity.CENTER));
        // 点封面（海报）就播放：上面的 ▶ 不是摆设——已保存的播本地文件，
        // 还没保存的直接在线播那条无水印播放地址
        coverView.setOnClickListener(v -> playFromCard());
        coverWrap.setOnClickListener(v -> playFromCard());
        cardTop.addView(coverWrap);
        LinearLayout cardText = new LinearLayout(this);
        cardText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ctLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ctLp.leftMargin = gap;
        videoTitleView = new TextView(this);
        videoTitleView.setTextSize(15);
        cardText.addView(videoTitleView);
        authorView = new TextView(this);
        authorView.setTextSize(13);
        cardText.addView(authorView);
        cardTop.addView(cardText, ctLp);
        resultCard.addView(cardTop);
        // 按钮分两行（和下载记录的行保持一致）：第一行看/存/分享，第二行复制类；
        // 一行塞四个会把「复制介绍」「播放地址」挤成两行字
        LinearLayout cardBtnRow = new LinearLayout(this);
        cardBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        cardPlayBtn = new Button(this);
        cardPlayBtn.setText("播放");
        cardPlayBtn.setTextSize(13);
        cardPlayBtn.setSingleLine(true);
        cardPlayBtn.setEnabled(false);
        setBtnIcon(cardPlayBtn, R.drawable.ic_play, ICON_GREEN, 18);
        cardPlayBtn.setOnClickListener(v -> playFromCard());
        cardBtnRow.addView(cardPlayBtn, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cardPosterBtn = new Button(this);
        cardPosterBtn.setText("海报");
        cardPosterBtn.setTextSize(13);
        cardPosterBtn.setSingleLine(true);
        setBtnIcon(cardPosterBtn, R.drawable.ic_image, ICON_GRAY, 18);
        cardPosterBtn.setOnClickListener(v -> {
            if (lastResult != null) savePoster(lastResult, true);
        });
        cardBtnRow.addView(cardPosterBtn, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cardShareBtn = new Button(this);
        cardShareBtn.setText("分享");
        cardShareBtn.setTextSize(13);
        cardShareBtn.setSingleLine(true);
        cardShareBtn.setEnabled(false);
        setBtnIcon(cardShareBtn, R.drawable.ic_share, ICON_GRAY, 18);
        cardShareBtn.setOnClickListener(v -> {
            if (lastResultItem != null) shareItem(lastResultItem);
        });
        cardBtnRow.addView(cardShareBtn, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        resultCard.addView(cardBtnRow);
        LinearLayout cardBtnRow2 = new LinearLayout(this);
        cardBtnRow2.setOrientation(LinearLayout.HORIZONTAL);
        cardCopyBtn = new Button(this);
        cardCopyBtn.setText("复制介绍");
        cardCopyBtn.setTextSize(13);
        cardCopyBtn.setSingleLine(true);
        setBtnIcon(cardCopyBtn, R.drawable.ic_copy, ICON_GRAY, 18);
        cardCopyBtn.setOnClickListener(v -> {
            if (lastResult != null) copyDesc(lastResult.desc);
        });
        cardBtnRow2.addView(cardCopyBtn, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cardPlayUrlBtn = new Button(this);
        cardPlayUrlBtn.setText("播放地址");
        cardPlayUrlBtn.setTextSize(13);
        cardPlayUrlBtn.setSingleLine(true);
        cardPlayUrlBtn.setEnabled(false);
        setBtnIcon(cardPlayUrlBtn, R.drawable.ic_link, ICON_GRAY, 18);
        cardPlayUrlBtn.setOnClickListener(v -> {
            if (lastResult != null) copyPlayUrl(lastResult.videoUrl);
        });
        cardBtnRow2.addView(cardPlayUrlBtn, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        resultCard.addView(cardBtnRow2);
        root.addView(resultCard, cardLp);

        // 下载记录
        TextView historyTitle = new TextView(this);
        historyTitle.setText("下载记录");
        historyTitle.setTextSize(16);
        LinearLayout.LayoutParams htLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        htLp.topMargin = (int) (16 * density);
        root.addView(historyTitle, htLp);
        historyList = new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);
        root.addView(historyList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        // 空状态：一条记录都没有时给一句友好的提示
        historyEmptyView = new TextView(this);
        historyEmptyView.setText("还没有下载记录。去Instagram复制一条链接，回来就自动开始。");
        historyEmptyView.setTextSize(13);
        LinearLayout.LayoutParams emptyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        emptyLp.topMargin = gap;
        root.addView(historyEmptyView, emptyLp);

        // 调试详情：默认折叠，点一下展开/收起
        final TextView debugToggle = new TextView(this);
        debugToggle.setText("调试详情 ▸");
        debugToggle.setTextSize(13);
        LinearLayout.LayoutParams dbgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        dbgLp.topMargin = (int) (18 * density);
        root.addView(debugToggle, dbgLp);
        logView = new TextView(this);
        logView.setTextSize(11);
        logScroll = new ScrollView(this);
        logScroll.addView(logView);
        logScroll.setVisibility(View.GONE);
        root.addView(logScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (260 * density)));
        debugToggle.setOnClickListener(v -> {
            boolean show = logScroll.getVisibility() != View.VISIBLE;
            logScroll.setVisibility(show ? View.VISIBLE : View.GONE);
            debugToggle.setText(show ? "调试详情 ▾" : "调试详情 ▸");
        });

        // 离屏 WebView：一像素大小、不可见，仅作备用解析通道
        hiddenWebView = new WebView(this);
        hiddenWebView.setVisibility(View.INVISIBLE);
        WebSettings ws = hiddenWebView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setUserAgentString(MOBILE_UA);
        root.addView(hiddenWebView, new LinearLayout.LayoutParams(1, 1));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    // ---------- 设置（基本配置，全部存 SharedPreferences，重启不丢） ----------

    /** 保存位置：true = 下载文件夹，false = 相册（Instagram下载，默认）。 */
    private boolean useDownloads() {
        return prefs != null && prefs.getInt("save_loc", 0) == 1;
    }

    /** 保存位置的白话名，提示文案里用。 */
    private String placeName() {
        return useDownloads() ? "下载文件夹" : "相册";
    }

    /** 文件名风格：0 = 用视频标题（默认），1 = 标题＋作者。 */
    private int nameStyle() {
        return prefs != null ? prefs.getInt("name_style", 0) : 0;
    }

    /** 主按钮文案：和「粘贴链接」并排一行、宽度有限，用短版；保存到哪儿由副标题和状态文案说明。 */
    private String primaryLabel() {
        return "解析并保存";
    }

    /** 下载记录为空时显示友好提示，有记录就藏起来。 */
    private void updateEmptyState() {
        ui.post(() -> {
            if (historyEmptyView != null && historyList != null) {
                historyEmptyView.setVisibility(
                        historyList.getChildCount() == 0 ? View.VISIBLE : View.GONE);
            }
        });
    }

    /** 「设置」折叠区：保存位置、文件名、清空下载记录、关于。默认收起，点标题展开。 */
    private View buildSettingsPanel(float density, int gap) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setVisibility(View.GONE);

        final TextView toggle = new TextView(this);
        toggle.setText("设置 ▸");
        toggle.setTextSize(14);
        setTextIcon(toggle, R.drawable.ic_settings, ICON_GRAY, 18);
        LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        tgLp.topMargin = gap;
        wrap.addView(toggle, tgLp);
        toggle.setOnClickListener(v -> {
            boolean show = panel.getVisibility() != View.VISIBLE;
            panel.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText(show ? "设置 ▾" : "设置 ▸");
        });

        // —— 保存位置 ——
        TextView locTitle = new TextView(this);
        locTitle.setText("保存位置");
        locTitle.setTextSize(15);
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        secLp.topMargin = gap;
        panel.addView(locTitle, secLp);

        saveLocGroup = new RadioGroup(this);
        saveLocGroup.setOrientation(RadioGroup.VERTICAL);
        RadioButton rbAlbum = new RadioButton(this);
        rbAlbum.setId(View.generateViewId());
        rbAlbum.setText("相册（Instagram下载）");
        rbAlbum.setTextSize(14);
        RadioButton rbDl = new RadioButton(this);
        rbDl.setId(View.generateViewId());
        rbDl.setText("下载文件夹");
        rbDl.setTextSize(14);
        saveLocGroup.addView(rbAlbum);
        saveLocGroup.addView(rbDl);
        if (useDownloads()) rbDl.setChecked(true); else rbAlbum.setChecked(true);
        final int albumId = rbAlbum.getId();
        saveLocGroup.setOnCheckedChangeListener((group, checkedId) -> {
            boolean dl = checkedId != albumId;
            prefs.edit().putInt("save_loc", dl ? 1 : 0).apply();
            log("设置：保存位置改为" + (dl ? "下载文件夹" : "相册（Instagram下载）") + "。");
            showMessage(dl ? "保存位置已改为「下载文件夹」，之后下载的会存到那里。"
                    : "保存位置已改为「相册（Instagram下载）」，之后下载的会存到那里。");
            refreshChrome();
        });
        panel.addView(saveLocGroup);

        TextView locHint = new TextView(this);
        locHint.setText("只影响之后新下载的文件，之前存好的不会搬家。");
        locHint.setTextSize(12);
        panel.addView(locHint);

        // —— 文件名 ——
        TextView nameTitle = new TextView(this);
        nameTitle.setText("文件名");
        nameTitle.setTextSize(15);
        LinearLayout.LayoutParams sec2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        sec2Lp.topMargin = gap;
        panel.addView(nameTitle, sec2Lp);

        nameStyleGroup = new RadioGroup(this);
        nameStyleGroup.setOrientation(RadioGroup.VERTICAL);
        RadioButton rbTitle = new RadioButton(this);
        rbTitle.setId(View.generateViewId());
        rbTitle.setText("用视频标题");
        rbTitle.setTextSize(14);
        RadioButton rbTitleAuthor = new RadioButton(this);
        rbTitleAuthor.setId(View.generateViewId());
        rbTitleAuthor.setText("标题＋作者");
        rbTitleAuthor.setTextSize(14);
        nameStyleGroup.addView(rbTitle);
        nameStyleGroup.addView(rbTitleAuthor);
        if (nameStyle() == 1) rbTitleAuthor.setChecked(true); else rbTitle.setChecked(true);
        final int titleId = rbTitle.getId();
        nameStyleGroup.setOnCheckedChangeListener((group, checkedId) -> {
            int style = (checkedId == titleId) ? 0 : 1;
            prefs.edit().putInt("name_style", style).apply();
            log("设置：文件名改为" + (style == 1 ? "标题＋作者" : "用视频标题") + "。");
            showMessage(style == 1 ? "文件名已改为「标题＋作者」，之后下载的会带上作者名。"
                    : "文件名已改为「用视频标题」。");
        });
        panel.addView(nameStyleGroup);

        // —— 代理（v1.1 新增，关键设置：官方 Instagram 能看、这里下不了时先看这里）——
        TextView proxyTitle = new TextView(this);
        proxyTitle.setText("代理（Instagram 打不开时先看这里）");
        proxyTitle.setTextSize(15);
        LinearLayout.LayoutParams secProxyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        secProxyLp.topMargin = gap;
        panel.addView(proxyTitle, secProxyLp);

        TextView proxyHint = new TextView(this);
        proxyHint.setText("如果官方 Instagram 能正常看、这个 App 却说解析不到 instagram.com，说明 VPN 只管了 Instagram、没管这个 App（按应用分流，或 Instagram 在出境易虚拟环境里、这个 App 在主系统里）：把这个 App 加进 VPN 的允许名单，或把 VPN 改成全局；也可以在这里填代理地址和端口，例如 127.0.0.1:7890（Clash 默认），填好后重试。留空就是直连，不用代理。");
        proxyHint.setTextSize(12);
        panel.addView(proxyHint);

        // 代理类型：HTTP（Clash 等常用）或 SOCKS（v2rayN 等常用）
        proxyTypeGroup = new RadioGroup(this);
        proxyTypeGroup.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton rbHttp = new RadioButton(this);
        rbHttp.setId(View.generateViewId());
        rbHttp.setText("HTTP");
        rbHttp.setTextSize(14);
        RadioButton rbSocks = new RadioButton(this);
        rbSocks.setId(View.generateViewId());
        rbSocks.setText("SOCKS");
        rbSocks.setTextSize(14);
        proxyTypeGroup.addView(rbHttp);
        proxyTypeGroup.addView(rbSocks);
        if ("socks".equals(prefs.getString("proxy_type", "http"))) {
            rbSocks.setChecked(true);
        } else {
            rbHttp.setChecked(true);
        }
        panel.addView(proxyTypeGroup);

        proxyHostView = new EditText(this);
        proxyHostView.setHint("代理地址，例如 127.0.0.1");
        proxyHostView.setTextSize(14);
        proxyHostView.setInputType(InputType.TYPE_CLASS_TEXT);
        proxyHostView.setText(prefs.getString("proxy_host", ""));
        panel.addView(proxyHostView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        proxyPortView = new EditText(this);
        proxyPortView.setHint("代理端口，例如 7890");
        proxyPortView.setTextSize(14);
        proxyPortView.setInputType(InputType.TYPE_CLASS_NUMBER);
        int savedPort = prefs.getInt("proxy_port", 0);
        proxyPortView.setText(savedPort > 0 ? String.valueOf(savedPort) : "");
        panel.addView(proxyPortView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        Button proxySaveBtn = new Button(this);
        proxySaveBtn.setText("保存代理");
        LinearLayout.LayoutParams proxyBtnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        proxyBtnLp.topMargin = gap;
        proxySaveBtn.setOnClickListener(v -> saveProxySettings());
        panel.addView(proxySaveBtn, proxyBtnLp);

        // —— 清空下载记录 ——
        Button clearBtn = new Button(this);
        clearBtn.setText("清空下载记录");
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        clrLp.topMargin = gap;
        clearBtn.setOnClickListener(v -> confirmClearHistory());
        panel.addView(clearBtn, clrLp);

        // —— 关于 ——
        TextView aboutTitle = new TextView(this);
        aboutTitle.setText("关于");
        aboutTitle.setTextSize(15);
        LinearLayout.LayoutParams sec3Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        sec3Lp.topMargin = gap;
        panel.addView(aboutTitle, sec3Lp);

        TextView about = new TextView(this);
        about.setTextSize(13);
        about.setText("IG无水印 · 版本 1.2\n"
                + "粘贴Instagram分享链接，在本机解析出无水印视频，保存到相册或下载文件夹。\n"
                + "解析全部在本机完成，只连接Instagram官方页面；无账号、无广告、不上传任何数据。\n"
                + "内置 6 条解析通道，一条不通自动换下一条；不登录、不传数据。\n"
                + "同一条已经下过的不会重复下：再贴会问你是「不用了」还是「再下一次」；\n"
                + "相册里的文件删了之后再贴，就会重新下载。\n"
                + "官方 Instagram 能看、这个 App 却解析不到 instagram.com 时，"
                + "说明 VPN 只管了 Instagram、没管这个 App：把这个 App 加进 VPN"
                + " 的允许名单（或把 VPN 改成全局），或在设置里的「代理」填你自己的"
                + "代理地址和端口（HTTP 或 SOCKS）再重试。");
        panel.addView(about);

        wrap.addView(panel);
        return wrap;
    }

    /** 清空下载记录前先确认：只清列表，不删已保存的视频。 */
    private void confirmClearHistory() {
        new AlertDialog.Builder(this)
                .setTitle("清空下载记录？")
                .setMessage("只清列表，不删已保存的视频。")
                .setPositiveButton("清空", (dialog, which) -> {
                    historyList.removeAllViews();
                    knownSavedKeys.clear();
                    knownSavedNames.clear();
                    updateEmptyState();
                    log("设置：已清空下载记录列表（文件都还在，没有删任何视频）。");
                    toast("下载记录已清空，视频都还在");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 保存代理设置（v1.1）：地址留空 = 直连；地址非空时端口必须是 1–65535。 */
    private void saveProxySettings() {
        String host = proxyHostView == null ? ""
                : proxyHostView.getText().toString().trim();
        String portText = proxyPortView == null ? ""
                : proxyPortView.getText().toString().trim();
        if (host.isEmpty()) {
            prefs.edit().remove("proxy_host").putInt("proxy_port", 0).apply();
            log("设置：代理已清空，之后直连。");
            showMessage("代理已清空，之后直连。");
            refreshProxyStatus();
            return;
        }
        int port = 0;
        try {
            port = Integer.parseInt(portText);
        } catch (Exception ignored) {
        }
        if (port < 1 || port > 65535) {
            showMessage("端口不对，填 1–65535 的数字，例如 7890。");
            log("设置：代理端口无效（" + portText + "），未保存。");
            return;
        }
        String type = "http";
        if (proxyTypeGroup != null) {
            int checked = proxyTypeGroup.getCheckedRadioButtonId();
            // 第一个单选是 HTTP：选中它就是 HTTP，否则是 SOCKS
            View first = proxyTypeGroup.getChildAt(0);
            type = (first != null && checked == first.getId()) ? "http" : "socks";
        }
        prefs.edit().putString("proxy_host", host).putInt("proxy_port", port)
                .putString("proxy_type", type).apply();
        log("设置：代理已保存为 " + type.toUpperCase() + " " + host + ":" + port
                + "，之后解析和下载都走这个代理。");
        showMessage("代理已保存：" + type.toUpperCase() + " " + host + ":" + port
                + "，之后解析和下载都走这个代理。");
        refreshProxyStatus();
    }

    /** 主界面上代理状态那一行（v1.1）：让代理设置在设置外面也看得见。 */
    private void refreshProxyStatus() {
        ui.post(() -> {
            if (proxyStatusView == null) return;
            String host = proxyHost();
            if (host.isEmpty()) {
                proxyStatusView.setText("未设代理：直连 Instagram。官方 Instagram 能看、"
                        + "这里却下不了时，先看设置里的代理。");
            } else {
                String type = prefs.getString("proxy_type", "http");
                proxyStatusView.setText("代理：" + type.toUpperCase() + " "
                        + host + ":" + proxyPort() + "，解析和下载都走它。");
            }
        });
    }

    // ---------- 代理与网络失败判断（v1.1） ----------

    /** 设置里保存的代理地址（空 = 直连）。 */
    private String proxyHost() {
        return prefs == null ? "" : prefs.getString("proxy_host", "").trim();
    }

    /** 设置里保存的代理端口（0 = 未设置）。 */
    private int proxyPort() {
        return prefs == null ? 0 : prefs.getInt("proxy_port", 0);
    }

    /** 当前代理：地址为空或端口无效时返回 NO_PROXY（直连，与 v1.0 行为一致）。 */
    private Proxy currentProxy() {
        String host = proxyHost();
        int port = proxyPort();
        if (host.isEmpty() || port < 1 || port > 65535) return Proxy.NO_PROXY;
        Proxy.Type type = "socks".equals(prefs.getString("proxy_type", "http"))
                ? Proxy.Type.SOCKS : Proxy.Type.HTTP;
        return new Proxy(type, new InetSocketAddress(host, port));
    }

    /** 本应用所有 HttpURLConnection 的统一入口：走设置里的代理（或直连）。 */
    private HttpURLConnection openConnection(String url) throws Exception {
        return (HttpURLConnection) new URL(url).openConnection(currentProxy());
    }

    /** 异常（连同 cause 链）是不是 DNS 解析失败或连接失败。 */
    private static boolean isNetworkFailure(Throwable e) {
        while (e != null) {
            if (e instanceof UnknownHostException || e instanceof ConnectException) {
                return true;
            }
            String m = e.getMessage();
            if (m != null && (m.contains("Unable to resolve host")
                    || m.contains("No address associated with hostname")
                    || m.contains("failed to connect"))) {
                return true;
            }
            e = e.getCause();
        }
        return false;
    }

    /** 该 URL 是不是 Instagram 自家域名（instagram.com / i.instagram.com）。 */
    private static boolean isInstagramUrl(String url) {
        if (url == null) return false;
        String host = "";
        try {
            host = new URL(url).getHost().toLowerCase(Locale.US);
        } catch (Exception ignored) {
            return url.contains("instagram.com");
        }
        return host.equals("instagram.com") || host.endsWith(".instagram.com");
    }

    /**
     * 记一条通道失败日志（带异常类名 + 信息），并在「连 instagram.com 都
     * 解析/连接不上」时立起 instagramDnsFailed 旗：后续通道里同样依赖
     * instagram.com 的跳过，改走不用它的通道；全失败时给白话提示。
     */
    private void noteChannelFailure(String channel, String url, Exception e) {
        String cls = e == null ? "?" : e.getClass().getSimpleName();
        String msg = e == null ? "" : String.valueOf(e.getMessage());
        log(channel + "：请求失败：" + cls + ": " + msg);
        if (isInstagramUrl(url) && isNetworkFailure(e)) {
            if (!instagramDnsFailed) {
                instagramDnsFailed = true;
                log("直连 instagram.com 解析/连接不上（可能是没走 VPN），"
                        + "后面跳过同样依赖它的通道，改走 Cobalt / ddinstagram。");
            }
        }
    }

    /** 全失败时的白话原因：DNS 失败就给「开 VPN / 填代理」，否则给通用原因。 */
    private String finalFailReason() {
        return instagramDnsFailed ? DNS_FAIL_MSG
                : "没能拿到这个视频，可能是要登录才能看（私密/受限）或链接不对";
    }

    // ---------- UI 辅助（都切回主线程） ----------

    /** 给按钮配一个小图标（向量图，放在文字左边），图标和文字并存、不互相替代。 */
    private void setBtnIcon(Button b, int resId, int color, int sizeDp) {
        Drawable d = tintedIcon(resId, color, sizeDp);
        if (d == null) return;
        b.setCompoundDrawables(d, null, null, null);
        b.setCompoundDrawablePadding(
                (int) (4 * getResources().getDisplayMetrics().density));
    }

    /** 给文本视图（如「设置」入口）配一个小图标，放在文字左边。 */
    private void setTextIcon(TextView t, int resId, int color, int sizeDp) {
        Drawable d = tintedIcon(resId, color, sizeDp);
        if (d == null) return;
        t.setCompoundDrawables(d, null, null, null);
        t.setCompoundDrawablePadding(
                (int) (4 * getResources().getDisplayMetrics().density));
    }

    /** 取一个向量图标，着色并定好尺寸（复合 drawable 要先设 bounds 才画得出来）。 */
    private Drawable tintedIcon(int resId, int color, int sizeDp) {
        Drawable d = getDrawable(resId);
        if (d == null) return null;
        d = d.mutate();
        d.setTint(color);
        int s = (int) (sizeDp * getResources().getDisplayMetrics().density);
        d.setBounds(0, 0, s, s);
        return d;
    }

    /** 视频缩略图正中的 ▶ 角标（半透明黑圆底白字），一眼看出能播。 */
    private TextView makePlayBadge(int sizePx) {
        TextView badge = new TextView(this);
        badge.setText("▶");
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(12);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xA6000000);
        badge.setBackground(bg);
        return badge;
    }

    private void showMessage(String s) {
        ui.post(() -> messageLabel.setText(s == null ? "" : s));
    }

    private void toast(String s) {
        ui.post(() -> Toast.makeText(this, s, Toast.LENGTH_SHORT).show());
    }

    private void log(String s) {
        ui.post(() -> logView.append(s + "\n"));
    }

    /** 主按钮与进度条按队列状态刷新：忙碌时显示短文案「下载中 1/3」。
     *  v1.1：旧文案「正在处理第 1/3 个…」太长，在 55% 宽的按钮里换行变高，
     *  和旁边的「粘贴链接」高低不齐；短文案 + 单行 + 省略号保证一行放得下。 */
    private void refreshChrome() {
        ui.post(() -> {
            if (processing || !queue.isEmpty()) {
                primaryButton.setText("下载中 " + (finishedCount + 1) + "/"
                        + totalEnqueued);
                progressBar.setVisibility(View.VISIBLE);
            } else {
                primaryButton.setText(primaryLabel());
                progressBar.setVisibility(View.GONE);
            }
        });
    }

    private void setProgressIndeterminate() {
        ui.post(() -> {
            progressBar.setIndeterminate(true);
        });
    }

    private void setProgressPercent(int percent) {
        ui.post(() -> {
            progressBar.setIndeterminate(false);
            progressBar.setProgress(percent);
        });
    }

    // ---------- 剪贴板：发现新Instagram链接就自动填入（开关开时自动开下） ----------

    private void handleClipboard(String from) {
        try {
            if (System.currentTimeMillis() < ignoreClipUntil) {
                // 刚才是本应用自己往剪贴板写了「介绍」，别把自己触发的事件当新任务
                log("忽略本应用自己写入的剪贴板变化（来源：" + from + "）。");
                return;
            }
            if (clipboard == null || !clipboard.hasPrimaryClip()) return;
            ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return;
            CharSequence t = clip.getItemAt(0).getText();
            if (t == null) return;
            String s = t.toString();
            if (!s.contains("instagram.com") && !s.contains("instagram")) return;
            List<String> urls = extractAllUrls(s);
            if (urls.isEmpty()) return;
            String key = urls.get(0);
            if (key.equals(lastClipUrl)) return;   // 同一条链接不重复处理
            lastClipUrl = key;
            log("剪贴板发现新链接（来源：" + from + "）：" + key);
            ui.post(() -> {
                if (!s.equals(inputBox.getText().toString())) {
                    inputBox.setText(s);
                }
            });
            if (autoClipSwitch != null && autoClipSwitch.isChecked()) {
                int added = enqueueText(s, false, false);
                if (added > 0) {
                    showMessage("发现新链接，已自动开始下载，去下面的记录里看进度。");
                } else if (lastSkippedDupCount > 0) {
                    // v1.2：剪贴板自动路不弹框，重复的直接跳过，只给一句话
                    showMessage("这条已经下过了，去相册「Instagram下载」里看。");
                } else {
                    log("剪贴板链接已在队列中或已处理过，跳过。");
                }
            } else {
                showMessage("已填入剪贴板里的链接，点按钮开始下载。");
            }
        } catch (Exception e) {
            log("读剪贴板失败：" + e.getMessage());
        }
    }

    /**
     * 「粘贴链接」按钮：用户亲手点击触发的读取不被系统拦截（华为鸿蒙尤其如此）。
     * 有Instagram链接就填入输入框；自动下载开关打开时立刻走和自动路径一样的入队流程；
     * 没有Instagram链接就白话提示先去Instagram复制。
     */
    private void onPasteButton() {
        try {
            CharSequence t = null;
            if (clipboard != null && clipboard.hasPrimaryClip()) {
                ClipData clip = clipboard.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0) {
                    t = clip.getItemAt(0).getText();
                }
            }
            String s = t == null ? "" : t.toString();
            boolean hasInstagram = s.contains("instagram.com") || s.contains("instagr.am");
            if (!hasInstagram || extractAllUrls(s).isEmpty()) {
                showMessage("剪贴板里没有Instagram链接，先去Instagram复制一条");
                log("粘贴按钮：剪贴板里没有Instagram链接。");
                return;
            }
            // 标记为已处理，免得剪贴板监听随后又把同一条当新链接再触发一次
            lastClipUrl = extractAllUrls(s).get(0);
            inputBox.setText(s);
            log("粘贴按钮：已填入剪贴板内容。");
            if (autoClipSwitch != null && autoClipSwitch.isChecked()) {
                int added = enqueueText(s, false, true);
                if (added > 0) {
                    showMessage("已粘贴，开始下载了，去下面的记录里看进度。");
                } else if (lastPromptedDupCount > 0) {
                    // v1.2：重复的已弹选择框，等用户选「不用了 / 再下一次」，这里不再覆写提示
                } else if (lastSkippedDupCount > 0) {
                    showMessage("这条已经下过了，去相册里看。");
                } else {
                    showMessage("这条链接已经在下载了，看下面记录的进度。");
                }
            } else {
                showMessage("已粘贴好链接，点下面的按钮开始下载。");
            }
        } catch (Exception e) {
            log("粘贴按钮读剪贴板失败：" + e.getMessage());
            showMessage("没读到剪贴板，先去Instagram复制一条链接再点。");
        }
    }

    /**
     * 同步读一次剪贴板文本。读不到（系统限制时通常是静默返回空，不抛异常）
     * 或内容为空时返回 null，调用方按「没读到」处理，不打扰用户。
     */
    private String peekClipboardText() {
        try {
            if (clipboard == null || !clipboard.hasPrimaryClip()) return null;
            ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence t = clip.getItemAt(0).getText();
            if (t == null) return null;
            String s = t.toString();
            return s.isEmpty() ? null : s;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 主按钮「解析并保存」：点击这一下是应用在前台 + 用户亲手手势，
     * 是所有安卓/厂商系统都允许读剪贴板的时刻，所以先同步读最新剪贴板：
     *  - 剪贴板里有「新」Instagram链接（不是上次处理过的那条，也不在排队/处理中）
     *    → 剪贴板优先：把剪贴板内容填进输入框并入队（多条就批量排队），
     *      盖过输入框里可能残留的旧内容；
     *  - 剪贴板里没有Instagram链接、或只有已经处理过的那条 → 回落到输入框，
     *    和以前版本完全一致；
     *  - 剪贴板根本没读到（多半是被系统限制，静默返回空）→ 也按输入框处理，
     *    不弹任何吓人的错误，只在调试详情里记一笔。
     */
    private void onParseButton() {
        String clipText = peekClipboardText();
        if (clipText == null) {
            log("本次点击未读到剪贴板（可能被系统限制），已按输入框内容处理");
        } else if (clipText.contains("instagram.com") || clipText.contains("instagr.am")) {
            List<String> clipUrls = extractAllUrls(clipText);
            if (!clipUrls.isEmpty()) {
                String key = clipUrls.get(0);
                boolean anyNotActive = false;
                for (String u : clipUrls) {
                    if (!activeUrls.contains(u)) {
                        anyNotActive = true;
                        break;
                    }
                }
                if (!key.equals(lastClipUrl) && anyNotActive) {
                    // 剪贴板优先：填入输入框并入队；enqueueText 会同步更新
                    // lastClipUrl，监听/onResume 不会对同一条二次触发
                    inputBox.setText(clipText);
                    log("点击解析：剪贴板里有新链接，按剪贴板处理：" + key);
                    int added = enqueueText(clipText, true, true);
                    if (added > 0) return;
                    if (lastPromptedDupCount > 0) return;  // v1.2：重复的已弹框等选择，别再按输入框走一遍
                } else {
                    log("点击解析：剪贴板里没有新链接（已处理过或正在处理），按输入框内容处理");
                }
            } else {
                log("点击解析：剪贴板里没有Instagram链接，按输入框内容处理");
            }
        } else {
            log("点击解析：剪贴板里没有Instagram链接，按输入框内容处理");
        }
        int added = enqueueText(inputBox.getText().toString(), true, true);
        if (added == 0) {
            if (lastPromptedDupCount > 0) {
                // v1.2：重复的已弹选择框，等用户选，不再说「没找到链接」
            } else if (lastSkippedDupCount > 0) {
                showMessage("这条已经下过了。");
            } else {
                showMessage("没找到新的Instagram链接，把分享文案完整粘贴进来试试。");
            }
        }
    }

    // ---------- 队列：入队 → 逐个处理 → 完成自动接下一个 ----------

    /**
     * 把一段文案里的全部Instagram链接入队（批量粘贴一次多条也支持）。
     * 与正在排队/处理中的链接自动去重。返回新入队条数。
     *
     * v1.2 重复判断（在入队前、不联网，先提 shortcode）：
     *  - shortcode 在已下载记录里，且相册里的文件还在
     *    → interactive（用户亲手点的粘贴/解析）：不直接入队，先收进重复清单，
     *      最后一次性弹一个选择框（单条「不用了 / 再下一次」，多条
     *      「跳过已下过的 / 全部再下一次」）；新链接照常先入队开下。
     *    → 非 interactive（剪贴板自动下载）：不弹框，直接跳过，记一条
     *      「已下过」的记录，提示「这条已经下过了」。
     *  - shortcode 在记录里、但相册里的文件已经不在了（用户删了）：
     *    清掉这条记录，按新链接正常下载。
     *  - shortcode 不在记录里：正常入队（v1.0/v1.1 下过的没有记录，
     *    靠保存时的同名文件检查兜底，见 saveFlow）。
     */
    private int enqueueText(String text, boolean fromButton, boolean interactive) {
        if (text == null) return 0;
        List<String> urls = extractAllUrls(text);
        int added = 0;
        lastSkippedDupCount = 0;
        lastPromptedDupCount = 0;
        List<String> dupUrls = new ArrayList<>();
        List<ExistingFile> dupFiles = new ArrayList<>();
        Set<String> seenDupShortcodes = new HashSet<>();
        for (String u : urls) {
            if (activeUrls.contains(u)) continue;
            String sc = extractShortcode(u);
            if (sc != null && downloadedShortcodes.contains(sc)) {
                if (seenDupShortcodes.contains(sc)) continue;  // 同一条帖子的两个链接只问一次
                ExistingFile ex = findExistingSaved(sc);
                if (ex == null) {
                    // 记录里有，但相册里的文件已经不在了：清掉记录，允许重新下载
                    log("记录里有 " + sc + "，但相册里的文件已经不在了，允许重新下载。");
                    forgetDownloaded(sc);
                } else if (interactive) {
                    seenDupShortcodes.add(sc);
                    dupUrls.add(u);
                    dupFiles.add(ex);
                    log("已下过，等用户选（" + sc + "）：" + ex.name);
                    continue;
                } else {
                    seenDupShortcodes.add(sc);
                    lastSkippedDupCount++;
                    log("已下过，自动跳过（" + sc + "）：" + ex.name);
                    showAlreadyDownloadedRow(u, sc, ex);
                    continue;
                }
            }
            activeUrls.add(u);
            TaskItem item = new TaskItem(u);
            queue.add(item);
            totalEnqueued++;
            added++;
            addHistoryRow(item);
            log("入队：" + u);
        }
        if (added > 0 || lastSkippedDupCount > 0 || !dupUrls.isEmpty()) {
            // 共享去重标记：不管这批链接是从剪贴板、粘贴按钮还是输入框进来的，
            // 都把首条记为「最近处理过」，剪贴板监听/onResume 不会再把同一条重复触发
            if (!urls.isEmpty()) {
                lastClipUrl = urls.get(0);
            }
        }
        if (added > 0) {
            if (fromButton) {
                showMessage("已加入 " + added + " 条，正在逐个下载，看下面记录的进度。");
            }
            refreshChrome();
            pumpQueue();
        } else if (lastSkippedDupCount > 0) {
            showMessage("这条已经下过了，在相册里能找到。");
        }
        if (!dupUrls.isEmpty()) {
            lastPromptedDupCount = dupUrls.size();
            showDuplicateDialog(dupUrls, dupFiles);
        }
        return added;
    }

    /**
     * v1.2：用户在选择框里点了「再下一次 / 全部再下一次」——亲手点的重下，
     * 不再走去重检查（TaskItem.forceRedownload=true，保存时也不再拦同名文件）。
     */
    private void forceEnqueue(List<String> urls) {
        int added = 0;
        for (String u : urls) {
            if (activeUrls.contains(u)) continue;
            activeUrls.add(u);
            TaskItem item = new TaskItem(u);
            item.forceRedownload = true;
            item.shortcode = extractShortcode(u);
            queue.add(item);
            totalEnqueued++;
            added++;
            addHistoryRow(item);
            log("再下一次（用户点的强制重下）：" + u);
        }
        if (added > 0) {
            if (!urls.isEmpty()) lastClipUrl = urls.get(0);
            showMessage("好，正在再下一次。");
            refreshChrome();
            pumpQueue();
        }
    }

    /** v1.2：重复选择框。单条问「不用了 / 再下一次」；多条一次汇总问「跳过已下过的 / 全部再下一次」。 */
    private void showDuplicateDialog(final List<String> dupUrls,
                                     final List<ExistingFile> dupFiles) {
        final boolean single = dupUrls.size() == 1;
        String title = single ? "这条已经下过了"
                : "有 " + dupUrls.size() + " 条已经下过了";
        String msg = duplicateDialogMessage(namesOf(dupFiles));
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton(single ? "再下一次" : "全部再下一次",
                        (dialog, which) -> forceEnqueue(dupUrls))
                .setNegativeButton(single ? "不用了" : "跳过已下过的",
                        (dialog, which) -> skipDuplicates(dupUrls, dupFiles))
                .setOnCancelListener(dialog -> skipDuplicates(dupUrls, dupFiles))
                .show();
    }

    /** v1.2：用户选了「不用了 / 跳过已下过的」（或直接关掉框）：把已有的那条亮出来，不下载。 */
    private void skipDuplicates(List<String> dupUrls, List<ExistingFile> dupFiles) {
        for (int i = 0; i < dupUrls.size(); i++) {
            String sc = extractShortcode(dupUrls.get(i));
            showAlreadyDownloadedRow(dupUrls.get(i), sc, dupFiles.get(i));
        }
        showMessage(dupUrls.size() == 1
                ? "这条已经下过了，在相册里能找到。"
                : "已跳过已下过的，" + dupUrls.size() + " 条都在相册里了。");
        log("用户选了跳过已下过的：" + dupUrls.size() + " 条。");
    }

    private void pumpQueue() {
        if (processing) return;
        final TaskItem item = queue.poll();
        if (item == null) {
            // 队列清空：本轮计数归零，界面自动回到待命状态，不用点任何按钮
            totalEnqueued = 0;
            finishedCount = 0;
            refreshChrome();
            return;
        }
        processing = true;
        currentItem = item;
        refreshChrome();
        setProgressIndeterminate();
        item.setStatus("解析中…");
        new Thread(() -> {
            try {
                doParse(item);
            } catch (Exception e) {
                log("出错：" + e.getClass().getSimpleName() + ": " + e.getMessage());
                // doParse 正常情况下自己收尾；走到这里是未预料的异常：
                // 若是 instagram.com 的 DNS/连接失败，给「开 VPN / 填代理」的白话提示
                if (isNetworkFailure(e) && isInstagramUrl(item.url)) {
                    instagramDnsFailed = true;
                    failTask(item, DNS_FAIL_MSG);
                } else if (instagramDnsFailed) {
                    failTask(item, DNS_FAIL_MSG);
                } else {
                    failTask(item, "解析时出了点问题");
                }
            }
        }, "parse").start();
    }

    /** 当前任务收尾：更新计数、放行队列里的下一条。 */
    private void finishTask(TaskItem item) {
        activeUrls.remove(item.url);
        finishedCount++;
        processing = false;
        if (currentItem == item) currentItem = null;
        refreshChrome();
        pumpQueue();
    }

    private void failTask(TaskItem item, String plainReason) {
        log("任务失败：" + plainReason + "（" + item.url + "）");
        item.setStatus("没下成：" + plainReason);
        showMessage("有一条没下成：" + plainReason + "，其余的会继续。");
        finishTask(item);
    }

    // ---------- v1.2 重复下载判断（持久记录 + 相册核对） ----------

    /** v1.2：记下一次成功保存（图集按整条帖子记一次）。重启不丢。 */
    private void recordDownloaded(String shortcode, List<String> names) {
        if (shortcode == null || shortcode.isEmpty()
                || names == null || names.isEmpty()) return;
        downloadedShortcodes.add(shortcode);
        Set<String> set = new HashSet<>(
                prefs.getStringSet(PREF_DOWNLOADED, new HashSet<String>()));
        set.add(shortcode);
        prefs.edit().putStringSet(PREF_DOWNLOADED, set)
                .putString(PREF_FILES_PREFIX + shortcode, joinNames(names))
                .apply();
        log("已记录去重：短码 " + shortcode + " → " + names.size() + " 个文件。");
    }

    /** v1.2：记录里有、但相册里的文件已经不在了——清掉记录，允许重新下载。 */
    private void forgetDownloaded(String shortcode) {
        if (shortcode == null) return;
        downloadedShortcodes.remove(shortcode);
        Set<String> set = new HashSet<>(
                prefs.getStringSet(PREF_DOWNLOADED, new HashSet<String>()));
        set.remove(shortcode);
        prefs.edit().putStringSet(PREF_DOWNLOADED, set)
                .remove(PREF_FILES_PREFIX + shortcode)
                .apply();
    }

    /** v1.2：读出某条短码记下的文件名（v1.0/v1.1 下过的没有这条记录，返回空）。 */
    private List<String> recordedNames(String shortcode) {
        if (shortcode == null) return new ArrayList<>();
        return splitNames(prefs.getString(PREF_FILES_PREFIX + shortcode, null));
    }

    /** 文件名列表 ↔ 一个字符串（\n 拼接；文件名里本来就没有换行符）。 */
    static String joinNames(List<String> names) {
        StringBuilder sb = new StringBuilder();
        for (String n : names) {
            if (n == null || n.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(n);
        }
        return sb.toString();
    }

    static List<String> splitNames(String joined) {
        List<String> out = new ArrayList<>();
        if (joined == null || joined.isEmpty()) return out;
        for (String s : joined.split("\n")) {
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    /**
     * v1.2 重复决策（纯函数，可单元测试，不碰安卓 API）：
     *  recorded=在已下载记录里，fileExists=相册里的文件还在，interactive=用户亲手操作。
     *  返回 "download"（正常下）/ "redownload"（记录有但文件没了，清记录重下）
     *  / "prompt"（手动时弹选择框）/ "skip"（剪贴板自动时直接跳过）。
     */
    static String dedupAction(boolean recorded, boolean fileExists,
                              boolean interactive) {
        if (!recorded) return "download";
        if (!fileExists) return "redownload";
        return interactive ? "prompt" : "skip";
    }

    /** v1.2 选择框文案（纯函数，可单元测试）：单条给文件名，多条给汇总清单（最多列 5 条）。 */
    static String duplicateDialogMessage(List<String> names) {
        if (names == null || names.isEmpty()) {
            return "这条已经下过了，要再下一次，还是不用了？";
        }
        if (names.size() == 1) {
            return "这条已经下过了：\n" + names.get(0) + "\n\n要再下一次，还是不用了？";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("以下 ").append(names.size()).append(" 条已经下过了：\n");
        int show = Math.min(names.size(), 5);
        for (int i = 0; i < show; i++) sb.append("• ").append(names.get(i)).append("\n");
        if (names.size() > 5) sb.append("等 ").append(names.size()).append(" 条\n");
        sb.append("\n要全部再下一次，还是跳过已下过的？");
        return sb.toString();
    }

    private static List<String> namesOf(List<ExistingFile> files) {
        List<String> out = new ArrayList<>();
        if (files != null) {
            for (ExistingFile f : files) {
                if (f != null && f.name != null) out.add(f.name);
            }
        }
        return out;
    }

    /** v1.2：相册里找到的一条已存文件（去重核对用）。 */
    private static class ExistingFile {
        Uri uri;
        String name;
        boolean isVideo;
    }

    /** v1.2：按记录里的文件名去相册核对，任一文件还在就返回它；全不在返回 null（允许重下）。 */
    private ExistingFile findExistingSaved(String shortcode) {
        for (String name : recordedNames(shortcode)) {
            boolean isVideo = name.toLowerCase(Locale.US).endsWith(".mp4");
            Uri uri = existingAlbumUri(name, isVideo);
            if (uri != null) {
                ExistingFile ex = new ExistingFile();
                ex.uri = uri;
                ex.name = name;
                ex.isVideo = isVideo;
                return ex;
            }
        }
        return null;
    }

    /**
     * v1.2：按 DISPLAY_NAME 在相册「Instagram下载」里找文件。
     * 只认 Movies/Pictures/Download 三个目录下的 Instagram下载 子目录，
     * 其它地方同名文件不算；还在写入中（IS_PENDING=1）的半成品不算。
     * 找不到返回 null（不抛异常，调用方按「没下过」处理）。
     */
    private Uri existingAlbumUri(String displayName, boolean isVideo) {
        if (displayName == null || displayName.isEmpty()) return null;
        ContentResolver resolver = getContentResolver();
        boolean modern = Build.VERSION.SDK_INT >= 29;
        Uri collection = modern
                ? (isVideo
                        ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY))
                : (isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        : MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        String[] proj = modern
                ? new String[]{MediaStore.MediaColumns._ID,
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        MediaStore.MediaColumns.IS_PENDING}
                : new String[]{MediaStore.MediaColumns._ID,
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.DATA};
        Cursor c = null;
        try {
            c = resolver.query(collection, proj,
                    MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                    new String[]{displayName}, null);
            if (c == null) return null;
            int idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int locCol = modern
                    ? c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                    : c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA);
            int pendCol = modern
                    ? c.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_PENDING) : -1;
            while (c.moveToNext()) {
                if (pendCol >= 0 && c.getInt(pendCol) == 1) continue;
                String loc = c.getString(locCol);
                if (loc == null) continue;
                boolean inAlbum = modern
                        ? loc.startsWith(Environment.DIRECTORY_MOVIES + "/" + ALBUM_DIR)
                                || loc.startsWith(Environment.DIRECTORY_PICTURES + "/" + ALBUM_DIR)
                                || loc.startsWith(Environment.DIRECTORY_DOWNLOADS + "/" + ALBUM_DIR)
                        : loc.contains("/" + ALBUM_DIR + "/");
                if (!inAlbum) continue;
                return ContentUris.withAppendedId(collection, c.getLong(idCol));
            }
        } catch (Exception e) {
            log("查相册是否已有 " + displayName + " 失败（按没下过处理）：" + e.getMessage());
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    /**
     * v1.2：把已在相册里的那条亮出来（点它就能播已存的文件），状态是「已下过」，
     * 绝不是「没下成」。列表里已有同一条（启动恢复刚加过）时不再重复加行。
     */
    private void showAlreadyDownloadedRow(final String url, final String shortcode,
                                          final ExistingFile ex) {
        if (ex == null || ex.name == null) return;
        if (knownSavedNames.contains(ex.name)) return;  // 列表里已经有它了
        final TaskItem item = new TaskItem(url);
        item.shortcode = shortcode;
        item.savedUri = ex.uri;
        item.savedMime = ex.isVideo ? "video/*" : "image/*";
        item.savedName = ex.name;
        item.savedKey = mediaKeyOf(ex.uri);
        if (item.savedKey != null) knownSavedKeys.add(item.savedKey);
        knownSavedNames.add(ex.name);
        addHistoryRow(item);
        ui.post(() -> {
            String title = ex.name;
            String low = title.toLowerCase(Locale.US);
            if (low.endsWith(".mp4") || low.endsWith(".jpg")) {
                title = title.substring(0, title.length() - 4);
            }
            if (item.titleView != null) item.titleView.setText(title);
            item.setStatus("✓ 已经在相册里了");
            if (item.badgeView != null && ex.isVideo) {
                item.badgeView.setVisibility(View.VISIBLE);
            }
            if (item.playBtn != null) item.playBtn.setEnabled(true);
            if (item.shareBtn != null) item.shareBtn.setEnabled(true);
            // 没有解析数据：海报/复制介绍/播放地址保持禁用（和启动恢复的旧记录一样）
        });
    }

    // ---------- 下载记录列表行 ----------

    /** 新任务的行插到列表最上面（最新在上）；启动恢复的旧记录用 append 接到下面。 */
    private void addHistoryRow(final TaskItem item) {
        addHistoryRow(item, false);
    }

    private void addHistoryRow(final TaskItem item, final boolean append) {
        ui.post(() -> {
            float density = getResources().getDisplayMetrics().density;
            int gap = (int) (8 * density);
            int thumbSize = (int) (54 * density);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            rowLp.topMargin = gap;
            row.setPadding(0, gap, 0, gap);

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            FrameLayout thumbWrap = new FrameLayout(this);
            item.thumbView = new ImageView(this);
            item.thumbView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbWrap.addView(item.thumbView,
                    new FrameLayout.LayoutParams(thumbSize, thumbSize));
            int badgeSize = (int) (24 * density);
            item.badgeView = makePlayBadge(badgeSize);
            item.badgeView.setVisibility(View.GONE);
            thumbWrap.addView(item.badgeView, new FrameLayout.LayoutParams(
                    badgeSize, badgeSize, Gravity.CENTER));
            // 点缩略图（海报）就播放，和封面上的 ▶ 角标一个意思
            item.thumbView.setOnClickListener(v -> openItem(item));
            thumbWrap.setOnClickListener(v -> openItem(item));
            top.addView(thumbWrap);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tLp.leftMargin = gap;
            item.titleView = new TextView(this);
            item.titleView.setTextSize(14);
            item.titleView.setText("Instagram视频（解析中）");
            texts.addView(item.titleView);
            item.statusView = new TextView(this);
            item.statusView.setTextSize(12);
            item.statusView.setText("排队中…");
            texts.addView(item.statusView);
            top.addView(texts, tLp);
            row.addView(top);

            // 按钮分两行：第一行是看/存/分享，第二行是复制类，免得一行五个挤不下
            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            item.playBtn = new Button(this);
            item.playBtn.setText("播放");
            item.playBtn.setTextSize(13);
            item.playBtn.setSingleLine(true);
            item.playBtn.setEnabled(false);
            setBtnIcon(item.playBtn, R.drawable.ic_play, ICON_GREEN, 18);
            item.playBtn.setOnClickListener(v -> openItem(item));
            btnRow.addView(item.playBtn, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            item.posterBtn = new Button(this);
            item.posterBtn.setText("海报");
            item.posterBtn.setTextSize(13);
            item.posterBtn.setSingleLine(true);
            item.posterBtn.setEnabled(false);
            setBtnIcon(item.posterBtn, R.drawable.ic_image, ICON_GRAY, 18);
            item.posterBtn.setOnClickListener(v -> {
                if (item.result != null) savePoster(item.result, true);
            });
            btnRow.addView(item.posterBtn, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            item.shareBtn = new Button(this);
            item.shareBtn.setText("分享");
            item.shareBtn.setTextSize(13);
            item.shareBtn.setSingleLine(true);
            item.shareBtn.setEnabled(false);
            setBtnIcon(item.shareBtn, R.drawable.ic_share, ICON_GRAY, 18);
            item.shareBtn.setOnClickListener(v -> shareItem(item));
            btnRow.addView(item.shareBtn, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(btnRow);

            LinearLayout btnRow2 = new LinearLayout(this);
            btnRow2.setOrientation(LinearLayout.HORIZONTAL);
            item.copyBtn = new Button(this);
            item.copyBtn.setText("复制介绍");
            item.copyBtn.setTextSize(13);
            item.copyBtn.setSingleLine(true);
            item.copyBtn.setEnabled(false);
            setBtnIcon(item.copyBtn, R.drawable.ic_copy, ICON_GRAY, 18);
            item.copyBtn.setOnClickListener(v -> copyDesc(item.result != null
                    ? item.result.desc : null));
            btnRow2.addView(item.copyBtn, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            item.playUrlBtn = new Button(this);
            item.playUrlBtn.setText("播放地址");
            item.playUrlBtn.setTextSize(13);
            item.playUrlBtn.setSingleLine(true);
            item.playUrlBtn.setEnabled(false);
            setBtnIcon(item.playUrlBtn, R.drawable.ic_link, ICON_GRAY, 18);
            item.playUrlBtn.setOnClickListener(v -> copyPlayUrl(item.result != null
                    ? item.result.videoUrl : null));
            btnRow2.addView(item.playUrlBtn, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(btnRow2);

            // 点整条记录：下好了就打开播放
            row.setOnClickListener(v -> openItem(item));
            item.row = row;
            if (append) {
                historyList.addView(row);
            } else {
                // 最新在上：新记录一律插到列表顶部，之后的状态更新只改这一行、不挪位
                historyList.addView(row, 0);
            }
            updateEmptyState();
        });
    }

    /**
     * 打开一条记录的播放：
     *  - 已保存的视频 → 应用内播放器播本地文件；
     *  - 还没保存好、但已解析出无水印播放地址 → 同一个播放器直接在线播这个
     *    地址（结果卡点封面、记录点缩略图走的都是这条路）；
     *  - 已保存的图文 → 交给系统查看器；
     *  - 什么都还没有 → 白话提示。
     */
    private void openItem(TaskItem item) {
        String t = (item.titleView != null) ? item.titleView.getText().toString() : "";
        if (item.savedUri != null && item.savedMime != null
                && item.savedMime.startsWith("video")) {
            openPlayer(item.savedUri.toString(), t);
            return;
        }
        if (item.result != null && item.result.videoUrl != null) {
            log("这条还没保存好，改用播放地址在线播放：" + item.result.videoUrl);
            openPlayer(item.result.videoUrl, t);
            return;
        }
        if (item.savedUri == null) {
            toast("这条还没下载好。");
            return;
        }
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(item.savedUri,
                item.savedMime != null ? item.savedMime : "*/*");
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(view);
        } catch (Exception e) {
            log("打开失败：" + e.getMessage());
            toast("没有找到能打开它的应用，去相册里看吧。");
        }
    }

    /** 打开应用内播放器：本地文件的 content:// 地址和在线的 http(s) 地址都收。 */
    private void openPlayer(String uriStr, String title) {
        try {
            Intent player = new Intent(this, PlayerActivity.class);
            player.putExtra(PlayerActivity.EXTRA_URI, uriStr);
            player.putExtra(PlayerActivity.EXTRA_TITLE, title != null ? title : "");
            startActivity(player);
        } catch (Exception e) {
            log("打开应用内播放器失败：" + e.getMessage());
            toast("播放器没打开，去相册里看吧。");
        }
    }

    /** 结果卡的封面和「播放」按钮共用：播最近一次解析出的那条。 */
    private void playFromCard() {
        if (lastResultItem != null) {
            openItem(lastResultItem);
        } else if (lastResult != null && lastResult.videoUrl != null) {
            openPlayer(lastResult.videoUrl,
                    videoTitleView != null ? videoTitleView.getText().toString() : "");
        } else {
            toast("还没有可以播放的视频。");
        }
    }

    private void shareItem(TaskItem item) {
        if (item.savedUri == null) {
            toast("这条还没下载好，没法分享。");
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(item.savedMime != null ? item.savedMime : "*/*");
        send.putExtra(Intent.EXTRA_STREAM, item.savedUri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(send, "分享"));
        } catch (Exception e) {
            log("分享失败：" + e.getMessage());
            toast("分享没打开，去相册里手动分享吧。");
        }
    }

    // ---------- 海报 / 复制介绍 / 播放地址 ----------

    /**
     * 保存封面海报到相册（Pictures/Instagram下载），文件名 <标题>-海报.jpg。
     * manual=true 时给明确反馈（点按钮触发）；自动带海报时不弹提示、只记日志。
     */
    private void savePoster(final ParseResult r, final boolean manual) {
        if (r == null || r.coverUrl == null || r.coverUrl.isEmpty()) {
            if (manual) toast("这个作品没有海报。");
            log("海报：没有可用的封面地址，跳过。");
            return;
        }
        final String name = makeBaseName(r) + "-海报.jpg";
        // v1.2：海报已在相册里就不再重复存一张
        if (existingAlbumUri(name, false) != null) {
            log("海报已在相册里，跳过重复保存：" + name);
            if (manual) toast("海报已经在相册里了");
            return;
        }
        new Thread(() -> {
            try {
                Uri uri = saveMedia(r.coverUrl, name, "image/jpeg", false, null);
                log("海报已保存到相册：" + name + " → " + uri);
                if (manual) toast("海报已保存到" + placeName());
            } catch (Exception e) {
                log("海报保存失败：" + e.getMessage());
                if (manual) toast("海报没存上，去调试详情看原因。");
            }
        }, "poster").start();
    }

    /** 把完整介绍文案（原文，含话题标签）复制到剪贴板。 */
    private void copyDesc(String desc) {
        if (desc == null || desc.isEmpty()) {
            toast("这个作品没有介绍文字。");
            return;
        }
        try {
            // 先立忽略窗口：这次写入是本应用自己干的，剪贴板监听别误当成新链接
            ignoreClipUntil = System.currentTimeMillis() + 2500;
            ClipboardManager cm = (ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("介绍", desc));
            }
            toast("介绍已复制，去粘贴就行");
            log("已复制介绍到剪贴板（已设置 2.5 秒自拷贝忽略窗口）。");
        } catch (Exception e) {
            log("复制介绍失败：" + e.getMessage());
            toast("复制没成功，再试一次。");
        }
    }

    /**
     * 把播放地址复制到剪贴板——就是海报上那个 ▶
     * 点开后真正播放的地址，明明白白给出来。同「复制介绍」一样先立
     * 自拷贝忽略窗口，免得剪贴板监听把刚复制的地址误当成新任务。
     */
    private void copyPlayUrl(String playUrl) {
        if (playUrl == null || playUrl.isEmpty()) {
            toast("这条还没有播放地址。");
            return;
        }
        try {
            ignoreClipUntil = System.currentTimeMillis() + 2500;
            ClipboardManager cm = (ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("播放地址", playUrl));
            }
            toast("播放地址已复制");
            log("已复制播放地址到剪贴板（已设置 2.5 秒自拷贝忽略窗口）：" + playUrl);
        } catch (Exception e) {
            log("复制播放地址失败：" + e.getMessage());
            toast("复制没成功，再试一次。");
        }
    }

    // ---------- 解析主流程（单条任务） ----------

    private void doParse(TaskItem item) throws Exception {
        cookies.clear();
        instagramDnsFailed = false;
        String url = item.url;
        log("链接：" + url);
        // ?lqvp= / ?knvt= 这类分享参数不影响 shortcode：extractShortcode
        // 只看 /reel|p|tv|share/<码> 这一段，query 部分本来就被忽略；
        // extractAllUrls 的正则也包含 '='，不会在参数处截断链接。

        // 手动跟随跳转（/share/<码>、instagr.am 短链会跳到 canonical 地址），解析短码。
        // v1.1：跟随跳转失败不再 abort——Ty 的手机上它抛 UnknownHostException
        // （直连解析不到 instagram.com），v1.0 在这里就死了，通道一条都没试。
        // 失败时按原链接提 shortcode，继续走各通道。
        List<String> chain = new ArrayList<>();
        String finalUrl = url;
        try {
            finalUrl = followRedirects(url, chain);
        } catch (Exception e) {
            noteChannelFailure("跟随跳转", url, e);
            log("跟随跳转失败，按原链接继续（短码从原链接里提）。");
            chain.add(url);
            finalUrl = url;
        }
        String shortcode = extractShortcode(finalUrl);
        if (shortcode == null) {
            for (String u : chain) {
                shortcode = extractShortcode(u);
                if (shortcode != null) break;
            }
        }
        if (shortcode == null) {
            shortcode = extractShortcode(url);
        }
        if (shortcode == null) {
            log("跳转走完仍未找到短码。最终地址：" + finalUrl);
            failTask(item, instagramDnsFailed ? DNS_FAIL_MSG : "链接打不开或已失效");
            return;
        }
        log("短码：" + shortcode + "，媒体 ID：" + shortcodeToMediaId(shortcode));
        item.shortcode = shortcode;
        String canonical = "https://www.instagram.com/reel/" + shortcode + "/";

        // 通道1：embed 页（captioned 版）→ contextJSON 的 shortcode_media
        ParseResult r1 = null;
        try {
            String html = httpGetEmbed(
                    "https://www.instagram.com/p/" + shortcode + "/embed/captioned/");
            r1 = parseEmbedHtml(html);
        } catch (Exception e) {
            noteChannelFailure("通道1", "https://www.instagram.com/p/" + shortcode
                    + "/embed/captioned/", e);
        }
        if (acceptResult(r1, "通道1", item)) return;

        // 通道1b：embed 页（不带 captioned）
        ParseResult r1b = null;
        try {
            String html = httpGetEmbed(
                    "https://www.instagram.com/p/" + shortcode + "/embed/");
            r1b = parseEmbedHtml(html);
        } catch (Exception e) {
            noteChannelFailure("通道1b", "https://www.instagram.com/p/" + shortcode
                    + "/embed/", e);
        }
        if (acceptResult(r1b, "通道1b", item)) return;

        // 通道2：爬虫视图（facebookexternalhit UA）→ 按 media ID 锚点取 video_versions
        ParseResult r2 = null;
        try {
            String html = httpGetCrawler(canonical);
            r2 = parseCrawlerHtml(html, shortcode);
        } catch (Exception e) {
            noteChannelFailure("通道2", canonical, e);
        }
        if (acceptResult(r2, "通道2", item)) return;

        if (instagramDnsFailed) {
            // v1.1：instagram.com 直连不通（Ty 的手机就是这种情况：官方
            // Instagram 能看，是 VPN 只管了 Instagram 这个 App）。通道 3
            // Polaris 和通道 6 WebView 同样要连 instagram.com，试了也白试，
            // 跳过；先试完全不用 instagram.com 的通道 5 Cobalt，再试通道 4
            // ddinstagram 镜像。两条都走设置里的代理（见 openConnection）。
            log("instagram.com 直连不通，跳过通道3（Polaris）和通道6（WebView），"
                    + "改走不用 instagram.com 的通道。");
            ParseResult r5 = null;
            try {
                r5 = tryCobalt(canonical);
            } catch (Exception e) {
                noteChannelFailure("通道5", "https://co.otomir23.me/", e);
            }
            if (acceptResult(r5, "通道5", item)) return;
            ParseResult r4 = tryMirrorChannel(shortcode);
            if (acceptResult(r4, "通道4", item)) return;
            log("通道6：跳过（instagram.com 解析不到，WebView 也打不开）。");
            failTask(item, DNS_FAIL_MSG);
            return;
        }

        // instagram.com 通的时候保持原顺序：3 → 4 → 5 → 6
        // 通道3：Polaris 免登录 GraphQL（LSD token + ruling + doc_id）
        ParseResult r3 = null;
        try {
            r3 = tryPolaris(shortcode);
        } catch (Exception e) {
            noteChannelFailure("通道3", "https://www.instagram.com/api/graphql", e);
        }
        if (acceptResult(r3, "通道3", item)) return;

        // 通道4：ddinstagram 镜像（og:video），仅兜底
        ParseResult r4 = tryMirrorChannel(shortcode);
        if (acceptResult(r4, "通道4", item)) return;

        // 通道5：Cobalt 公共实例（最后兜底）
        ParseResult r5 = null;
        try {
            r5 = tryCobalt(canonical);
        } catch (Exception e) {
            noteChannelFailure("通道5", "https://co.otomir23.me/", e);
        }
        if (acceptResult(r5, "通道5", item)) return;

        // 通道6：WebView 渲染（异步，在主线程继续；任务仍算处理中）
        ui.post(() -> startWebViewChannel(6, item));
    }

    /** 通道4：ddinstagram 镜像（og:video），仅兜底；不连 instagram.com。 */
    private ParseResult tryMirrorChannel(String shortcode) {
        try {
            String html = httpGetDesktop(
                    "https://www.ddinstagram.com/reel/" + shortcode + "/");
            ParseResult r = parseMirrorHtml(html);
            if (r == null) {
                String html2 = httpGetDesktop(
                        "https://www.ddinstagram.com/p/" + shortcode + "/");
                r = parseMirrorHtml(html2);
            }
            return r;
        } catch (Exception e) {
            noteChannelFailure("通道4",
                    "https://www.ddinstagram.com/reel/" + shortcode + "/", e);
            return null;
        }
    }

    // ---------- HTTP 基础 ----------

    /** 手动跟随跳转（最多 10 跳），返回最终地址，chain 里记录每一跳。 */
    private String followRedirects(String start, List<String> chain) throws Exception {
        String current = start;
        for (int i = 0; i < 10; i++) {
            chain.add(current);
            HttpURLConnection conn = openConn(current, start);
            conn.setInstanceFollowRedirects(false);
            int code = conn.getResponseCode();
            collectCookies(conn);
            if (code >= 300 && code < 400) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null) return current;
                current = new URL(new URL(current), loc).toString();
            } else {
                conn.disconnect();
                return current;
            }
        }
        return current;
    }

    /** 普通 GET，返回响应正文（自动处理 gzip）。 */
    private String httpGet(String url, String referer) throws Exception {
        HttpURLConnection conn = openConn(url, referer);
        conn.setInstanceFollowRedirects(true);
        int code = conn.getResponseCode();
        collectCookies(conn);
        InputStream in = (code >= 200 && code < 400)
                ? conn.getInputStream() : conn.getErrorStream();
        if (in == null) throw new Exception("HTTP " + code + " 无响应内容");
        if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) {
            in = new GZIPInputStream(in);
        }
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) > 0) buf.write(tmp, 0, n);
        in.close();
        conn.disconnect();
        return new String(buf.toByteArray(), "UTF-8");
    }

    /** 用桌面 UA 的 GET（通道3 请求 www.instagram.com 视频页用）。 */
    private String httpGetDesktop(String url) throws Exception {
        HttpURLConnection conn = openConnUa(url, "https://www.instagram.com/", DESKTOP_UA);
        conn.setInstanceFollowRedirects(true);
        int code = conn.getResponseCode();
        collectCookies(conn);
        InputStream in = (code >= 200 && code < 400)
                ? conn.getInputStream() : conn.getErrorStream();
        if (in == null) throw new Exception("HTTP " + code + " 无响应内容");
        if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) {
            in = new GZIPInputStream(in);
        }
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) > 0) buf.write(tmp, 0, n);
        in.close();
        conn.disconnect();
        return new String(buf.toByteArray(), "UTF-8");
    }

    private HttpURLConnection openConn(String url, String referer) throws Exception {
        return openConnUa(url, referer, MOBILE_UA);
    }

    private HttpURLConnection openConnUa(String url, String referer, String ua) throws Exception {
        HttpURLConnection conn = openConnection(url);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("User-Agent", ua);
        conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
        if (referer != null) conn.setRequestProperty("Referer", referer);
        String cookieHeader = cookieHeader();
        if (!cookieHeader.isEmpty()) conn.setRequestProperty("Cookie", cookieHeader);
        return conn;
    }

    private void collectCookies(HttpURLConnection conn) {
        for (Map.Entry<String, List<String>> e : conn.getHeaderFields().entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase("Set-Cookie")) {
                for (String v : e.getValue()) {
                    String pair = v.split(";", 2)[0];
                    int eq = pair.indexOf('=');
                    if (eq > 0) {
                        cookies.put(pair.substring(0, eq).trim(),
                                pair.substring(eq + 1).trim());
                    }
                }
            }
        }
    }

    private String cookieHeader() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : cookies.entrySet()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    // ---------- 提取工具 ----------

    private static final Pattern URL_PATTERN =
            Pattern.compile("https?://[^\\s，。；、）】」]+");

    /** 提取文案里的全部链接（按出现顺序去重）。 */
    private static List<String> extractAllUrls(String text) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (text == null) return new ArrayList<>(out);
        Matcher m = URL_PATTERN.matcher(text);
        while (m.find()) {
            String u = m.group();
            while (u.endsWith(".") || u.endsWith(")") || u.endsWith(",")) {
                u = u.substring(0, u.length() - 1);
            }
            if (!u.isEmpty()) out.add(u);
        }
        return new ArrayList<>(out);
    }

    private static String extractFirstUrl(String text) {
        List<String> all = extractAllUrls(text);
        return all.isEmpty() ? null : all.get(0);
    }

    // 包可见（不加 private）：v1.2 测试 DedupTest 直接调它，不经过安卓运行时
    static String extractShortcode(String s) {
        if (s == null) return null;
        String[] patterns = {
                "(?:reel|reels|p|tv|share)/([A-Za-z0-9_-]{5,})",
                "instagr\\.am/([A-Za-z0-9_-]{5,})",
        };
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(s);
            if (m.find()) return m.group(1);
        }
        return null;
    }

    /** Instagram shortcode → numeric media ID（base64-64 字母表，long，约 19 位）。 */
    private static final String IG_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    private static String shortcodeToMediaId(String code) {
        if (code == null) return null;
        long id = 0;
        for (int i = 0; i < code.length(); i++) {
            int v = IG_ALPHABET.indexOf(code.charAt(i));
            if (v < 0) return null;
            id = id * 64 + v;
        }
        return String.valueOf(id);
    }

    private static List<String> singleList(String u) {
        List<String> l = new ArrayList<>();
        l.add(u);
        return l;
    }

    private static String regexGroup(String text, String pattern) {
        if (text == null) return null;
        Matcher m = Pattern.compile(pattern).matcher(text);
        return m.find() ? m.group(1) : null;
    }

    // ---------- Instagram 提取器（通道 1 / 2 / 4 共用） ----------

    /**
     * 通道1：解析 embed 页。首选 contextJSON 双重编码的 shortcode_media；
     * 没有时用正则兜底（video_url / display_url / data-media-type）。
     * 注意：reel 的 embed 常常只给 is_video:true 而无 video_url，此时返回
     * expectsVideo=true 但无视频的结果，acceptResult 会判通道失败，绝不把
     * 封面图当视频交出去。
     */
    private ParseResult parseEmbedHtml(String html) {
        if (html == null || html.isEmpty()) return null;
        int key = html.indexOf("\"contextJSON\":");
        if (key >= 0) {
            try {
                Object v = new JSONTokener(
                        html.substring(key + "\"contextJSON\":".length())).nextValue();
                if (v instanceof String) {
                    JSONObject ctx = new JSONObject(new JSONTokener((String) v));
                    JSONObject gql = ctx.optJSONObject("gql_data");
                    JSONObject media = gql != null
                            ? gql.optJSONObject("shortcode_media") : null;
                    if (media != null) {
                        log("通道1：embed 页拿到 shortcode_media。");
                        return parseShortcodeMedia(media);
                    }
                }
            } catch (Exception e) {
                log("通道1：contextJSON 解析失败：" + e.getMessage());
            }
        }
        ParseResult r = new ParseResult();
        String vu = firstQuotedUrl(html, "\"video_url\"");
        if (vu != null) r.videoUrls = singleList(vu);
        String du = firstQuotedUrl(html, "\"display_url\"");
        if (du != null) r.coverUrl = du;
        String mt = regexGroup(html, "data-media-type=\"([^\"]+)\"");
        r.expectsVideo = "GraphVideo".equals(mt) || vu != null;
        if (!r.hasVideo() && du != null && !r.expectsVideo) {
            r.imageUrls = singleList(du);
        }
        fillOgTitle(r, html);
        if (!r.hasVideo() && !r.hasImages() && r.coverUrl == null) {
            log("通道1：embed 页里没有可用的媒体数据。");
            return null;
        }
        return r;
    }

    /** 把 shortcode_media（embed / GraphQL 共用结构）转成 ParseResult。 */
    private ParseResult parseShortcodeMedia(JSONObject media) {
        ParseResult r = new ParseResult();
        JSONObject owner = media.optJSONObject("owner");
        if (owner != null) r.authorName = owner.optString("username", null);
        JSONObject cap = media.optJSONObject("edge_media_to_caption");
        if (cap != null) {
            JSONArray edges = cap.optJSONArray("edges");
            if (edges != null && edges.length() > 0) {
                JSONObject node = edges.optJSONObject(0).optJSONObject("node");
                if (node != null) r.desc = node.optString("text", null);
            }
        }
        String typename = media.optString("__typename", "");
        r.expectsVideo = media.optBoolean("is_video", false)
                || "GraphVideo".equals(typename);
        String display = media.optString("display_url", null);
        if (display != null && !display.isEmpty()) r.coverUrl = display;
        JSONObject sidecar = media.optJSONObject("edge_sidecar_to_children");
        JSONArray children = sidecar != null ? sidecar.optJSONArray("edges") : null;
        if (children != null && children.length() > 0) {
            for (int i = 0; i < children.length(); i++) {
                JSONObject node = children.optJSONObject(i).optJSONObject("node");
                if (node != null) addShortcodeNode(r, node);
            }
        } else {
            addShortcodeNode(r, media);
        }
        if (r.coverUrl == null && r.hasImages()) r.coverUrl = r.imageUrls.get(0);
        return r;
    }

    /** shortcode_media 的一个节点：有 video_url 收视频；只有视频标记无地址时不收图。 */
    private void addShortcodeNode(ParseResult r, JSONObject node) {
        String vu = node.optString("video_url", null);
        if (vu != null && !vu.isEmpty()) {
            if (r.videoUrls == null) r.videoUrls = new ArrayList<>();
            r.videoUrls.add(vu);
            return;
        }
        boolean isVideo = node.optBoolean("is_video", false)
                || "GraphVideo".equals(node.optString("__typename", ""));
        if (isVideo) {
            r.expectsVideo = true;
            return;
        }
        String du = node.optString("display_url", null);
        if (du != null && !du.isEmpty()) {
            if (r.imageUrls == null) r.imageUrls = new ArrayList<>();
            r.imageUrls.add(du);
        }
    }

    /**
     * 通道2：解析爬虫视图。先按 "pk":"<mediaId>" 锚定本帖，再在锚点后取
     * video_versions 的第一条 url（JSON 转义一次解开）；锚点找不到时全页
     * 搜 video_url / og:video 兜底。
     */
    private ParseResult parseCrawlerHtml(String html, String shortcode) {
        if (html == null || html.isEmpty()) return null;
        ParseResult r = new ParseResult();
        r.expectsVideo = true;   // 爬虫视图只对 reel/视频链接调用
        String mediaId = shortcodeToMediaId(shortcode);
        int anchor = mediaId != null ? html.indexOf("\"pk\":\"" + mediaId + "\"") : -1;
        if (anchor >= 0) {
            String vu = urlAfterKey(html, anchor, "video_versions");
            if (vu != null) r.videoUrls = singleList(vu);
            String poster = urlAfterKey(html, anchor, "image_versions2");
            if (poster != null) r.coverUrl = poster;
        } else {
            log("通道2：页面里没有本帖的 media ID 锚点。");
        }
        if (!r.hasVideo()) {
            String vu = firstQuotedUrl(html, "\"video_url\"");
            if (vu != null) r.videoUrls = singleList(vu);
        }
        if (r.coverUrl == null) {
            String ogImg = metaContent(html, "og:image");
            if (ogImg != null) r.coverUrl = ogImg;
        }
        fillOgTitle(r, html);
        if (!r.hasVideo() && r.coverUrl == null) {
            log("通道2：爬虫视图里没找到视频。");
            return null;
        }
        return r;
    }

    /** 通道4：解析 ddinstagram 镜像页（og:video / video_url）。 */
    private ParseResult parseMirrorHtml(String html) {
        if (html == null || html.isEmpty()) return null;
        ParseResult r = new ParseResult();
        r.expectsVideo = true;
        String ogv = metaContent(html, "og:video:secure_url");
        if (ogv == null) ogv = metaContent(html, "og:video");
        if (ogv == null) ogv = firstQuotedUrl(html, "\"video_url\"");
        if (ogv != null && !ogv.isEmpty()) r.videoUrls = singleList(ogv);
        String ogi = metaContent(html, "og:image");
        if (ogi != null) r.coverUrl = ogi;
        fillOgTitle(r, html);
        if (!r.hasVideo()) {
            log("通道4：镜像页里没有视频地址。");
            return null;
        }
        return r;
    }

    /** 在 from 之后找 key，再取其后 9000 字符内第一个 "url":"https:…"（JSON 解转义）。 */
    private String urlAfterKey(String html, int from, String key) {
        int at = html.indexOf(key, from);
        if (at < 0 || at - from > 80000) return null;
        int end = Math.min(html.length(), at + 9000);
        Matcher m = Pattern.compile("\"url\":\"(https:[^\"]*)\"")
                .matcher(html.substring(at, end));
        if (!m.find()) return null;
        return jsonUnescape(m.group(1));
    }

    /** 在 key 之后 200 字符内找第一个 "https:…" 值（JSON 解转义）。 */
    private String firstQuotedUrl(String html, String key) {
        int at = html.indexOf(key);
        if (at < 0) return null;
        int u = html.indexOf("\"https:", at);
        if (u < 0 || u - at > 200) return null;
        int e = html.indexOf('"', u + 1);
        if (e < 0) return null;
        return jsonUnescape(html.substring(u + 1, e));
    }

    /** 把 JSON 字符串里的斜杠转义、Unicode 转义等还原。 */
    private String jsonUnescape(String raw) {
        try {
            Object v = new JSONTokener("\"" + raw + "\"").nextValue();
            if (v instanceof String) return (String) v;
        } catch (Exception ignored) {
        }
        return raw.replace("\\/", "/");
    }

    /** 取 <meta property="<prop>" content="…"> 的值。 */
    private String metaContent(String html, String prop) {
        if (html == null) return null;
        Matcher m = Pattern.compile("property=\"" + Pattern.quote(prop)
                + "\" content=\"([^\"]*)\"").matcher(html);
        return m.find() ? decodeHtmlEntities(m.group(1)) : null;
    }

    /** og:title 形如「作者 on Instagram: "文案…"」，由此取作者与标题。 */
    private void fillOgTitle(ParseResult r, String html) {
        String og = metaContent(html, "og:title");
        if (og == null || og.isEmpty()) return;
        String t = og;
        int on = t.indexOf(" on Instagram");
        if (on > 0 && r.authorName == null) r.authorName = t.substring(0, on).trim();
        Matcher q = Pattern.compile("on Instagram:\\s*\"([\\s\\S]*)\"\\s*$").matcher(t);
        if (q.find() && r.desc == null) r.desc = q.group(1).trim();
        if ((r.desc == null || r.desc.isEmpty()) && r.authorName == null) r.desc = t;
    }

    /** 解 HTML 实体（&quot; &amp; &#x..; &#..;）。 */
    private String decodeHtmlEntities(String s) {
        if (s == null) return null;
        String out = s.replace("&quot;", "\"").replace("&amp;", "&")
                .replace("&#39;", "'").replace("&#x27;", "'").replace("&lt;", "<")
                .replace("&gt;", ">");
        Matcher m = Pattern.compile("&#x([0-9a-fA-F]+);").matcher(out);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            try {
                m.appendReplacement(sb, Matcher.quoteReplacement(
                        String.valueOf((char) Integer.parseInt(m.group(1), 16))));
            } catch (Exception ignored) {
                m.appendReplacement(sb, "");
            }
        }
        m.appendTail(sb);
        out = sb.toString();
        Matcher m2 = Pattern.compile("&#([0-9]+);").matcher(out);
        StringBuffer sb2 = new StringBuffer();
        while (m2.find()) {
            try {
                m2.appendReplacement(sb2, Matcher.quoteReplacement(
                        String.valueOf((char) Integer.parseInt(m2.group(1)))));
            } catch (Exception ignored) {
                m2.appendReplacement(sb2, "");
            }
        }
        m2.appendTail(sb2);
        return sb2.toString();
    }

    // ---------- 无水印校验门（所有通道的结果都必须过这一关） ----------

    /**
     * 验收一条通道的结果：
     *  - 有视频候选时，逐条过「无水印检查」（含 watermark 一律拒绝），
     *    全部被拒则整条通道判失败；
     *  - 只有图片时直接通过（单图/图集）；
     *  - 这是视频但只拿到封面图时判失败，绝不把封面当视频交出去；
     *  - 什么都没有判失败，换下一条通道。
     * 通过后把结果挂到任务上并进入保存流程，返回 true。
     * （Instagram 视频本身无水印，没有抖音那样的 playwm 校验门。）
     */
    private boolean acceptResult(ParseResult r, String channel, TaskItem item) {
        if (r == null) {
            log(channel + "：无数据，通道失败。");
            return false;
        }
        if (r.videoUrls != null && !r.videoUrls.isEmpty()) {
            List<String> clean = new ArrayList<>();
            for (String u : r.videoUrls) {
                String c = cleanVideoUrl(u);
                if (c != null) clean.add(c);
            }
            if (clean.isEmpty()) {
                log(channel + "：视频候选全部未通过检查，通道失败。");
                return false;
            }
            r.videoUrls = clean;
            r.videoUrl = clean.get(0);
            log(channel + "：解析成功，拿到视频 " + clean.size() + " 个。");
            onParsed(item, r);
            return true;
        }
        if (r.expectsVideo) {
            log(channel + "：这是视频，但只拿到封面图，通道失败。");
            return false;
        }
        if (r.hasImages()) {
            log(channel + "：图片作品，共 " + r.imageUrls.size() + " 张，通道成功。");
            onParsed(item, r);
            return true;
        }
        log(channel + "：未找到视频或图片，通道失败。");
        return false;
    }

    /** 无水印安全检查：含 watermark 标记的地址一律拒绝。 */
    private String cleanVideoUrl(String u) {
        if (u == null || u.isEmpty()) return null;
        String low = u.toLowerCase(Locale.US);
        if (low.contains("watermark")) {
            log("拒绝候选（含 watermark 标记）：" + u);
            return null;
        }
        return u;
    }

    /** WebView 兜底：video 元素地址只收 Instagram CDN 域名、不含 watermark 的。 */
    private boolean isCleanPlaySrc(String u) {
        if (u == null || u.isEmpty()) return false;
        String low = u.toLowerCase(Locale.US);
        if (low.contains("watermark")) return false;
        return low.contains("cdninstagram.com") || low.contains("fbcdn.net")
                || low.contains("scontent");
    }

    // ---------- 通道 3：Polaris 免登录 GraphQL ----------

    /**
     * 首页取 LSD token → get_ruling_for_content → /api/graphql（doc_id
     * 27130156389949648，PolarisLoggedOutDesktopWWWPostRootContentQuery）。
     * GraphQL 返回 HTML 登录壳时判失败。来源：parthmax2/parth-dl。
     */
    private ParseResult tryPolaris(String shortcode) {
        try {
            String home = httpGetDesktop("https://www.instagram.com/");
            String lsd = regexGroup(home, "\\[\"LSD\",\\[\\],\\{\"token\":\"([^\"]+)\"");
            if (lsd == null) {
                lsd = regexGroup(home, "\"LSD\",\\[\\],\\{\"token\":\"([^\"]+)\"");
            }
            if (lsd == null) {
                log("通道3：首页没拿到 LSD token。");
                return null;
            }
            String mediaId = shortcodeToMediaId(shortcode);
            if (mediaId == null) return null;
            Map<String, String> h = new LinkedHashMap<>();
            h.put("X-IG-App-ID", IG_APP_ID);
            h.put("X-ASBD-ID", "198387");
            h.put("X-IG-WWW-Claim", "0");
            String ruling = httpGetWithHeaders(
                    "https://i.instagram.com/api/v1/web/get_ruling_for_content/"
                            + "?content_type=MEDIA&target_id=" + mediaId,
                    "https://www.instagram.com/", DESKTOP_UA, h);
            if (ruling == null || !ruling.contains("\"status\"")) {
                log("通道3：ruling 请求失败。");
                return null;
            }
            if (!ruling.contains("\"status\":\"ok\"")
                    && !ruling.contains("\"status\": \"ok\"")) {
                log("通道3：ruling 未通过（可能要登录才能看）。");
                return null;
            }
            String csrf = cookies.get("csrftoken");
            if (csrf == null || csrf.isEmpty()) {
                log("通道3：没有 csrftoken。");
                return null;
            }
            JSONObject vars = new JSONObject();
            vars.put("media_id", mediaId);
            String body = "lsd=" + URLEncoder.encode(lsd, "UTF-8")
                    + "&fb_api_caller_class=" + URLEncoder.encode("RelayModern", "UTF-8")
                    + "&fb_api_req_friendly_name=" + URLEncoder.encode(
                            "PolarisLoggedOutDesktopWWWPostRootContentQuery", "UTF-8")
                    + "&server_timestamps=" + URLEncoder.encode("true", "UTF-8")
                    + "&variables=" + URLEncoder.encode(vars.toString(), "UTF-8")
                    + "&doc_id=" + URLEncoder.encode("27130156389949648", "UTF-8");
            Map<String, String> ph = new LinkedHashMap<>();
            ph.put("X-IG-App-ID", IG_APP_ID);
            ph.put("X-ASBD-ID", "198387");
            ph.put("X-IG-WWW-Claim", "0");
            ph.put("X-FB-Friendly-Name",
                    "PolarisLoggedOutDesktopWWWPostRootContentQuery");
            ph.put("X-CSRFToken", csrf);
            ph.put("X-FB-LSD", lsd);
            ph.put("X-Requested-With", "XMLHttpRequest");
            String resp = httpPostForm("https://www.instagram.com/api/graphql",
                    body, "https://www.instagram.com/reel/" + shortcode + "/", ph);
            if (resp == null || resp.trim().startsWith("<")) {
                log("通道3：GraphQL 返回了 HTML（登录壳），通道失败。");
                return null;
            }
            JSONObject root = new JSONObject(new JSONTokener(resp));
            JSONObject data = root.optJSONObject("data");
            JSONObject media = data != null
                    ? data.optJSONObject("xig_polaris_media") : null;
            JSONObject prod = media != null
                    ? media.optJSONObject("if_not_gated_logged_out") : null;
            if (prod == null) {
                log("通道3：GraphQL 没有返回可用媒体。");
                return null;
            }
            return parseMediaInfoItem(prod);
        } catch (Exception e) {
            // Polaris 全程连 instagram.com：这里的 DNS/连接失败也要立旗，
            // 否则 doParse 不知道直连已死（tryPolaris 自己吞掉了异常）。
            noteChannelFailure("通道3", "https://www.instagram.com/api/graphql", e);
            return null;
        }
    }

    /** 解析 Polaris / media-info 格式的一个媒体项（video_versions + image_versions2）。 */
    private ParseResult parseMediaInfoItem(JSONObject item) {
        ParseResult r = new ParseResult();
        JSONObject user = item.optJSONObject("user");
        if (user != null) r.authorName = user.optString("username", null);
        Object cap = item.opt("caption");
        if (cap instanceof JSONObject) {
            r.desc = ((JSONObject) cap).optString("text", null);
        } else if (cap instanceof String) {
            r.desc = (String) cap;
        }
        JSONArray carousel = item.optJSONArray("carousel_media");
        if (carousel != null && carousel.length() > 0) {
            for (int i = 0; i < carousel.length(); i++) {
                addMediaInfoChild(r, carousel.optJSONObject(i));
            }
        } else {
            addMediaInfoChild(r, item);
        }
        if (r.coverUrl == null && r.hasImages()) r.coverUrl = r.imageUrls.get(0);
        return r;
    }

    /** media-info 的一个子项：video_versions 取最宽的一条；图片取首个候选。 */
    private void addMediaInfoChild(ParseResult r, JSONObject child) {
        if (child == null) return;
        JSONArray vv = child.optJSONArray("video_versions");
        if (vv != null && vv.length() > 0) {
            String best = null;
            int bestW = -1;
            for (int i = 0; i < vv.length(); i++) {
                JSONObject v = vv.optJSONObject(i);
                if (v == null) continue;
                String u = v.optString("url", "");
                int w = v.optInt("width", 0);
                if (!u.isEmpty() && w >= bestW) {
                    bestW = w;
                    best = u;
                }
            }
            if (best != null) {
                if (r.videoUrls == null) r.videoUrls = new ArrayList<>();
                r.videoUrls.add(best);
                r.expectsVideo = true;
            }
        }
        JSONObject iv2 = child.optJSONObject("image_versions2");
        JSONArray cand = iv2 != null ? iv2.optJSONArray("candidates") : null;
        if (cand != null && cand.length() > 0) {
            String u = cand.optJSONObject(0).optString("url", "");
            if (!u.isEmpty()) {
                if (r.coverUrl == null) r.coverUrl = u;
                if (vv == null || vv.length() == 0) {
                    if (r.imageUrls == null) r.imageUrls = new ArrayList<>();
                    r.imageUrls.add(u);
                }
            }
        }
    }

    // ---------- 通道 5：Cobalt 公共实例 ----------

    private static final String[] COBALT_INSTANCES = {
            "https://co.otomir23.me/",
            "https://cobaltapi.cjs.nz/",
    };

    /**
     * POST 实例根地址 {url, videoQuality:"max", filenameStyle:"basic"}。
     * tunnel/redirect → url；picker → 每项 url；error → 换下一家。
     * 注意 Cobalt 有时会用封面 JPEG 冒充视频（tunnel 但文件名是 .jpg），
     * reel 链接拿到图片时判失败，绝不把 JPEG 存成 .mp4。
     * 来源：Vette1123/social-media-downloader 当前公共实例列表。
     */
    private ParseResult tryCobalt(String canonicalUrl) {
        for (String inst : COBALT_INSTANCES) {
            try {
                JSONObject body = new JSONObject();
                body.put("url", canonicalUrl);
                body.put("videoQuality", "max");
                body.put("filenameStyle", "basic");
                String resp = httpPostJson(inst, body.toString());
                if (resp == null) {
                    log("通道5：" + inst + " 无响应。");
                    continue;
                }
                JSONObject root = new JSONObject(new JSONTokener(resp));
                String status = root.optString("status", "");
                if ("error".equals(status)) {
                    log("通道5：" + inst + " 返回错误："
                            + root.optJSONObject("error"));
                    continue;
                }
                if ("tunnel".equals(status) || "redirect".equals(status)) {
                    String u = root.optString("url", "");
                    String fn = root.optString("filename", "");
                    if (u.isEmpty()) continue;
                    if (isImageFile(fn) || isImageFile(u)) {
                        log("通道5：" + inst + " 只给了封面图（" + fn + "），不是视频。");
                        continue;
                    }
                    ParseResult r = new ParseResult();
                    r.expectsVideo = true;
                    r.videoUrls = singleList(u);
                    return r;
                }
                if ("picker".equals(status)) {
                    JSONArray items = root.optJSONArray("picker");
                    if (items == null || items.length() == 0) continue;
                    ParseResult r = new ParseResult();
                    r.expectsVideo = true;
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject it = items.optJSONObject(i);
                        if (it == null) continue;
                        String u = it.optString("url", "");
                        if (u.isEmpty()) continue;
                        if (isImageFile(u)) {
                            if (r.imageUrls == null) r.imageUrls = new ArrayList<>();
                            r.imageUrls.add(u);
                        } else {
                            if (r.videoUrls == null) r.videoUrls = new ArrayList<>();
                            r.videoUrls.add(u);
                        }
                    }
                    if (r.hasVideo() || r.hasImages()) return r;
                }
            } catch (Exception e) {
                log("通道5：" + inst + " 请求失败："
                        + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        log("通道5：两个 Cobalt 实例都没拿到。");
        return null;
    }

    private static boolean isImageFile(String s) {
        if (s == null) return false;
        String low = s.toLowerCase(Locale.US);
        int q = low.indexOf('?');
        if (q >= 0) low = low.substring(0, q);
        return low.endsWith(".jpg") || low.endsWith(".jpeg")
                || low.endsWith(".png") || low.endsWith(".webp")
                || low.endsWith(".gif");
    }

    // ---------- 通道 1/2/3/5 共用的 HTTP 工具 ----------

    /** 带自定义头（Sec-Fetch、爬虫 UA、X-IG-App-ID 等）的 GET，收 Cookie、解 gzip。 */
    private String httpGetWithHeaders(String url, String referer, String ua,
                                      Map<String, String> extra) throws Exception {
        HttpURLConnection conn = openConnection(url);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", ua);
        conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
        conn.setRequestProperty("Accept-Encoding", "gzip");
        if (referer != null) conn.setRequestProperty("Referer", referer);
        String cookieHeader = cookieHeader();
        if (!cookieHeader.isEmpty()) conn.setRequestProperty("Cookie", cookieHeader);
        if (extra != null) {
            for (Map.Entry<String, String> e : extra.entrySet()) {
                conn.setRequestProperty(e.getKey(), e.getValue());
            }
        }
        conn.setInstanceFollowRedirects(true);
        int code = conn.getResponseCode();
        collectCookies(conn);
        if (code < 200 || code >= 400) {
            conn.disconnect();
            throw new Exception("HTTP " + code);
        }
        return readBody(conn);
    }

    private String readBody(HttpURLConnection conn) throws Exception {
        InputStream in = conn.getInputStream();
        if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) {
            in = new GZIPInputStream(in);
        }
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) > 0) buf.write(tmp, 0, n);
        in.close();
        conn.disconnect();
        return new String(buf.toByteArray(), "UTF-8");
    }

    /** 通道1：embed 页（桌面 UA + Sec-Fetch 头，缺了会被 403）。 */
    private String httpGetEmbed(String url) throws Exception {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Accept",
                "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        h.put("Sec-Fetch-Dest", "document");
        h.put("Sec-Fetch-Mode", "navigate");
        h.put("Sec-Fetch-Site", "none");
        return httpGetWithHeaders(url, "https://www.instagram.com/", DESKTOP_UA, h);
    }

    /** 通道2：爬虫视图（facebookexternalhit UA 才能拿到带媒体数据的页面）。 */
    private String httpGetCrawler(String url) throws Exception {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Accept", "text/html,application/xhtml+xml");
        return httpGetWithHeaders(url, null, CRAWLER_UA, h);
    }

    /** POST JSON（Cobalt 用）：无论成功失败都返回正文（失败时正文里有 error）。 */
    private String httpPostJson(String url, String jsonBody) throws Exception {
        HttpURLConnection conn = openConnection(url);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("User-Agent", DESKTOP_UA);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("Content-Type", "application/json");
        byte[] data = jsonBody.getBytes("UTF-8");
        conn.setRequestProperty("Content-Length", String.valueOf(data.length));
        OutputStream os = conn.getOutputStream();
        os.write(data);
        os.flush();
        os.close();
        int code = conn.getResponseCode();
        collectCookies(conn);
        InputStream in = (code >= 200 && code < 400)
                ? conn.getInputStream() : conn.getErrorStream();
        if (in == null) {
            conn.disconnect();
            return null;
        }
        if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) {
            in = new GZIPInputStream(in);
        }
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) > 0) buf.write(tmp, 0, n);
        in.close();
        conn.disconnect();
        return new String(buf.toByteArray(), "UTF-8");
    }

    /** POST 表单（Polaris GraphQL 用）：非 2xx 返回 null。 */
    private String httpPostForm(String url, String formBody, String referer,
                                Map<String, String> extra) throws Exception {
        HttpURLConnection conn = openConnection(url);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("User-Agent", DESKTOP_UA);
        conn.setRequestProperty("Accept", "*/*");
        conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
        conn.setRequestProperty("Accept-Encoding", "gzip");
        conn.setRequestProperty("Content-Type",
                "application/x-www-form-urlencoded");
        if (referer != null) conn.setRequestProperty("Referer", referer);
        String cookieHeader = cookieHeader();
        if (!cookieHeader.isEmpty()) conn.setRequestProperty("Cookie", cookieHeader);
        if (extra != null) {
            for (Map.Entry<String, String> e : extra.entrySet()) {
                conn.setRequestProperty(e.getKey(), e.getValue());
            }
        }
        byte[] data = formBody.getBytes("UTF-8");
        conn.setRequestProperty("Content-Length", String.valueOf(data.length));
        OutputStream os = conn.getOutputStream();
        os.write(data);
        os.flush();
        os.close();
        int code = conn.getResponseCode();
        collectCookies(conn);
        if (code < 200 || code >= 400) {
            conn.disconnect();
            log("通道3：GraphQL 请求返回 HTTP " + code + "。");
            return null;
        }
        return readBody(conn);
    }

    // ---------- 通道6：WebView 渲染 ----------

    private int webViewStage = 0;
    private boolean webViewDone = false;
    private TaskItem webViewItem;

    private void startWebViewChannel(final int stage, final TaskItem item) {
        webViewStage = stage;
        webViewItem = item;
        webViewDone = false;
        String url = "https://www.instagram.com/reel/" + item.shortcode + "/";
        log("通道6：WebView 加载 " + url);
        if (!proxyHost().isEmpty()) {
            log("通道6：注意 WebView 走系统网络，不走设置里的代理；"
                    + "若它也解析不到 instagram.com，请把 VPN 改成全局。");
        }
        hiddenWebView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String u) {
                // 只允许 http(s)，拦住跳去 Instagram App 的自定义协议
                return u == null || !u.startsWith("http");
            }

            @Override
            public void onPageFinished(WebView view, String u) {
                if (webViewDone || webViewStage != stage) return;
                webViewDone = true;
                // 页面加载完再等 2 秒，让内嵌数据有机会渲染进 DOM
                ui.postDelayed(() -> extractFromWebView(stage), 2000);
            }
        });
        hiddenWebView.loadUrl(url);
        // 25 秒超时保护
        ui.postDelayed(() -> {
            if (!webViewDone && webViewStage == stage) {
                webViewDone = true;
                log("通道6：WebView 超时。");
                allChannelsFailed();
            }
        }, 25000);
    }

    private void extractFromWebView(final int stage) {
        hiddenWebView.evaluateJavascript(
                "(function(){return document.documentElement.outerHTML})()",
                value -> {
                    String html = null;
                    try {
                        Object v = new JSONTokener(value).nextValue();
                        if (v instanceof String) html = (String) v;
                    } catch (Exception ignored) {
                    }
                    if (html != null) {
                        ParseResult r = parseEmbedHtml(html);
                        if (r == null || (!r.hasVideo() && !r.hasImages())) {
                            r = parseCrawlerHtml(html, webViewItem.shortcode);
                        }
                        if (acceptResult(r, "通道6", webViewItem)) return;
                    } else {
                        log("通道6：没取到页面内容。");
                    }
                    tryVideoElementSrc();
                });
    }

    /** 通道6 兜底：读页面里 video 元素的真实地址，只收 Instagram CDN 的干净地址。 */
    private void tryVideoElementSrc() {
        log("通道6：尝试读取页面 video 元素地址…");
        hiddenWebView.evaluateJavascript(
                "(function(){var v=document.querySelector('video');"
                        + "return v?(v.currentSrc||v.src||''):''})()",
                value -> {
                    String src = null;
                    try {
                        Object v = new JSONTokener(value).nextValue();
                        if (v instanceof String) src = (String) v;
                    } catch (Exception ignored) {
                    }
                    if (src != null && !src.isEmpty() && isCleanPlaySrc(src)) {
                        ParseResult r = new ParseResult();
                        r.videoUrls = singleList(src);
                        r.expectsVideo = true;
                        if (acceptResult(r, "通道6", webViewItem)) return;
                    } else {
                        log("通道6：video 元素地址为空或不在白名单域名：" + src);
                    }
                    allChannelsFailed();
                });
    }

    private void allChannelsFailed() {
        log("全部 6 条通道均失败（无数据或只拿到封面图），已停止，未下载任何文件。");
        failTask(webViewItem, finalFailReason());
    }

    // ---------- 保存到相册 ----------

    private void onParsed(final TaskItem item, final ParseResult r) {
        item.result = r;
        lastResult = r;
        lastResultItem = item;
        ui.post(() -> {
            if (item.posterBtn != null) item.posterBtn.setEnabled(r.coverUrl != null);
            if (item.copyBtn != null) {
                item.copyBtn.setEnabled(r.desc != null && !r.desc.isEmpty());
            }
            if (item.playUrlBtn != null) item.playUrlBtn.setEnabled(r.videoUrl != null);
            // 解析一成功就能播（在线播无水印地址），不用等保存完
            if (item.playBtn != null && r.videoUrl != null) item.playBtn.setEnabled(true);
            if (cardPlayUrlBtn != null) cardPlayUrlBtn.setEnabled(r.videoUrl != null);
            if (cardPlayBtn != null && r.videoUrl != null) cardPlayBtn.setEnabled(true);
        });
        new Thread(() -> {
            try {
                saveFlow(item, r);
            } catch (Exception e) {
                log("保存出错：" + e);
                failTask(item, "保存时出了点问题");
            }
        }, "save").start();
    }

    private void saveFlow(TaskItem item, ParseResult r) throws Exception {
        // 先加载封面图：结果卡和记录条目都展示出来，让用户先看到拿到的是什么
        Bitmap cover = (r.coverUrl != null) ? fetchBitmap(r.coverUrl) : null;
        final Bitmap coverFinal = cover;
        ui.post(() -> {
            videoTitleView.setText(
                    r.desc != null && !r.desc.isEmpty() ? r.desc : "（无标题）");
            authorView.setText(r.authorName != null ? "作者：" + r.authorName : "");
            coverView.setImageBitmap(coverFinal);
            cardBadge.setVisibility(r.hasVideo() ? View.VISIBLE : View.GONE);
            resultCard.setVisibility(View.VISIBLE);
            if (item.thumbView != null && coverFinal != null) {
                item.thumbView.setImageBitmap(coverFinal);
            }
            if (item.titleView != null) {
                item.titleView.setText(
                        r.desc != null && !r.desc.isEmpty() ? r.desc : "（无标题）");
            }
        });

        item.lastPercent = -1;
        String base = makeBaseName(r);
        int totalParts = (r.hasVideo() ? r.videoUrls.size() : 0)
                + (r.hasImages() ? r.imageUrls.size() : 0);
        int doneParts = 0;
        // v1.2：本轮实际存下的文件名（图集全记，整条帖子只记一个 shortcode）；
        // skippedParts=相册里已有的、没重复存的分段数。
        List<String> savedNames = new ArrayList<>();
        int skippedParts = 0;
        Uri firstUri = null;
        String firstMime = null;
        String firstName = null;
        // 视频：图集里有多个视频就逐个存（_1、_2…），单个视频不加后缀
        if (r.hasVideo()) {
            for (int i = 0; i < r.videoUrls.size(); i++) {
                String name = base + (r.videoUrls.size() > 1 ? "_" + (i + 1) : "")
                        + ".mp4";
                // v1.2 保存时安全网：同名文件已在相册里就不重复插一条。
                // （用户亲手点的「再下一次」除外：forceRedownload 时照常重下一份。）
                // 这也是 v1.0/v1.1 下过的兜底：它们没有 shortcode 记录，
                // 文件名能对上就认作已下过。
                if (!item.forceRedownload) {
                    Uri existing = existingAlbumUri(name, true);
                    if (existing != null) {
                        log("视频已在相册里（" + name + "），跳过重复保存。");
                        if (firstUri == null) {
                            firstUri = existing;
                            firstMime = "video/*";
                            firstName = name;
                        }
                        savedNames.add(name);
                        skippedParts++;
                        doneParts++;
                        continue;
                    }
                }
                log("开始保存视频：" + name + "，地址：" + r.videoUrls.get(i));
                final int idx = doneParts;
                Uri uri = saveMedia(r.videoUrls.get(i), name, "video/mp4", true,
                        (done, total) -> reportItemProgress(item, done, total,
                                idx, totalParts));
                if (firstUri == null) {
                    firstUri = uri;
                    firstMime = "video/*";
                    firstName = name;
                }
                savedNames.add(name);
                log("视频已保存到相册：" + name + " → " + uri);
                doneParts++;
            }
        }
        // 图片：图集里的每张图都存下来
        if (r.hasImages()) {
            for (int j = 0; j < r.imageUrls.size(); j++) {
                String name = base + "_" + (j + 1) + ".jpg";
                if (!item.forceRedownload) {
                    Uri existing = existingAlbumUri(name, false);
                    if (existing != null) {
                        log("图片已在相册里（" + name + "），跳过重复保存。");
                        if (firstUri == null) {
                            firstUri = existing;
                            firstMime = "image/*";
                            firstName = name;
                        }
                        savedNames.add(name);
                        skippedParts++;
                        doneParts++;
                        continue;
                    }
                }
                final int idx = doneParts;
                Uri uri = saveMedia(r.imageUrls.get(j), name, "image/jpeg", false,
                        (done, total) -> reportItemProgress(item, done, total,
                                idx, totalParts));
                if (firstUri == null) {
                    firstUri = uri;
                    firstMime = "image/*";
                    firstName = name;
                }
                savedNames.add(name);
                log("图片已保存到相册：" + name + " → " + uri);
                doneParts++;
            }
        }
        item.savedUri = firstUri;
        item.savedMime = firstMime;
        item.savedName = firstName;
        item.savedKey = mediaKeyOf(firstUri);
        if (item.savedKey != null) knownSavedKeys.add(item.savedKey);
        if (firstName != null) knownSavedNames.add(firstName);
        // v1.2：记下这条帖子已下过（供下次入队前判断；全是已存在的文件也记，
        // 这样 v1.0/v1.1 的旧下载下次再贴也能走 shortcode 记录，不只靠文件名）
        if (item.shortcode != null) recordDownloaded(item.shortcode, savedNames);
        lastCompletedItem = item;
        int vCount = r.hasVideo() ? r.videoUrls.size() : 0;
        int iCount = r.hasImages() ? r.imageUrls.size() : 0;
        StringBuilder tail = new StringBuilder();
        if (vCount > 0) tail.append("视频").append(vCount).append("个");
        if (iCount > 0) {
            if (tail.length() > 0) tail.append("、");
            tail.append("图片").append(iCount).append("张");
        }

        // 自动带海报：开关打开且有封面时，把海报也存进相册
        boolean posterOk = false;
        if (autoPosterSwitch != null && autoPosterSwitch.isChecked()
                && r.coverUrl != null && !r.coverUrl.isEmpty()) {
            try {
                String posterName = base + "-海报.jpg";
                // v1.2：海报已在相册里也不重复存（用户亲手点的「再下一次」除外）
                if (!item.forceRedownload && existingAlbumUri(posterName, false) != null) {
                    log("自动带海报已在相册里，跳过重复保存：" + posterName);
                } else {
                    Uri pUri = saveMedia(r.coverUrl, posterName, "image/jpeg", false, null);
                    posterOk = true;
                    log("自动带海报已保存：" + posterName + " → " + pUri);
                }
            } catch (Exception e) {
                log("自动带海报失败（不影响视频）：" + e.getMessage());
            }
        }
        // v1.2：分段全是相册里已有的（v1.0/v1.1 旧下载靠文件名认出来时），
        // 状态写「已经在相册里了」，绝不写成「没下成」或假装刚下好。
        boolean allExisted = totalParts > 0 && skippedParts == totalParts;
        if (allExisted) {
            item.setStatus("✓ 已经在相册里了");
        } else {
            item.setStatus("✓ 已保存到" + placeName() + "（" + tail
                    + (posterOk ? "、海报" : "") + "）");
        }
        ui.post(() -> {
            if (item.shareBtn != null) item.shareBtn.setEnabled(true);
            if (item.playBtn != null && r.hasVideo()) item.playBtn.setEnabled(true);
            if (item.badgeView != null && r.hasVideo()) {
                item.badgeView.setVisibility(View.VISIBLE);
            }
            if (cardPlayBtn != null && r.hasVideo()) cardPlayBtn.setEnabled(true);
            if (cardShareBtn != null) cardShareBtn.setEnabled(true);
            // 纯图片没有「播放」，把播放按钮藏掉，角标也不显示
            if (!r.hasVideo() && item.playBtn != null) {
                item.playBtn.setVisibility(View.GONE);
            }
        });
        showMessage(allExisted
                ? "这条已经下过了，没重复保存。"
                : "已保存到" + placeName() + "：" + tail + "。");
        finishTask(item);
    }

    private interface ProgressCb {
        void onProgress(long done, long total);
    }

    /** 保存进度同时写进记录条目的状态和顶部进度条。 */
    private void reportItemProgress(TaskItem item, long done, long total,
                                    int index, int count) {
        if (total <= 0) {
            item.setStatus("保存中…");
            setProgressIndeterminate();
            return;
        }
        int percent = (int) (((index + (double) done / total) / count) * 100);
        if (percent != item.lastPercent) {
            item.lastPercent = percent;
            item.setStatus("保存中 " + percent + "%");
            setProgressPercent(percent);
        }
    }

    private Bitmap fetchBitmap(String url) {
        try {
            HttpURLConnection conn = openConn(url, "https://www.instagram.com/");
            conn.setInstanceFollowRedirects(true);
            if (conn.getResponseCode() != 200) return null;
            InputStream in = conn.getInputStream();
            Bitmap bmp = BitmapFactory.decodeStream(in);
            in.close();
            conn.disconnect();
            return bmp;
        } catch (Exception e) {
            log("封面图加载失败：" + e.getMessage());
            return null;
        }
    }

    /** 下载一个媒体文件并存入相册，返回它的 content Uri。带真实进度回调。 */
    private Uri saveMedia(String url, String fileName, String mime, boolean isVideo,
                          ProgressCb cb) throws Exception {
        HttpURLConnection conn = openConn(url, "https://www.instagram.com/");
        conn.setInstanceFollowRedirects(true);
        int code = conn.getResponseCode();
        if (code != 200) {
            conn.disconnect();
            throw new Exception("下载请求返回 HTTP " + code);
        }
        long total = conn.getContentLength();
        InputStream in = conn.getInputStream();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                return saveViaMediaStore(in, fileName, mime, isVideo, total, cb);
            }
            return saveViaFile(in, fileName, mime, isVideo, total, cb);
        } finally {
            in.close();
            conn.disconnect();
        }
    }

    /** Android 10+：MediaStore 写入，先 IS_PENDING 占位，写完再发布。 */
    private Uri saveViaMediaStore(InputStream in, String fileName, String mime,
                                  boolean isVideo, long total, ProgressCb cb)
            throws Exception {
        ContentResolver resolver = getContentResolver();
        Uri collection = isVideo
                ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
        cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        // 保存位置设置：相册 → Movies/Pictures；下载文件夹 → Download（都放在「Instagram下载」子目录里）
        String parent = useDownloads()
                ? Environment.DIRECTORY_DOWNLOADS
                : (isVideo ? Environment.DIRECTORY_MOVIES
                        : Environment.DIRECTORY_PICTURES);
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, parent + "/" + ALBUM_DIR);
        cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri item = resolver.insert(collection, cv);
        if (item == null) throw new Exception("MediaStore 建档失败");
        try {
            OutputStream out = resolver.openOutputStream(item);
            if (out == null) throw new Exception("MediaStore 打不开输出流");
            try {
                copyStream(in, out, total, cb);
            } finally {
                out.close();
            }
        } catch (Exception e) {
            resolver.delete(item, null, null);
            throw e;
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        resolver.update(item, done, null, null);
        return item;
    }

    /** Android 8–9：写公共 Movies/Pictures 目录，再让媒体扫描器登记进相册。 */
    private Uri saveViaFile(InputStream in, String fileName, String mime,
                            boolean isVideo, long total, ProgressCb cb) throws Exception {
        File baseDir = Environment.getExternalStoragePublicDirectory(
                useDownloads() ? Environment.DIRECTORY_DOWNLOADS
                        : (isVideo ? Environment.DIRECTORY_MOVIES
                                : Environment.DIRECTORY_PICTURES));
        File dir = new File(baseDir, ALBUM_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new Exception("建不了相册目录：" + dir.getAbsolutePath());
        }
        String stem = fileName;
        String ext = "";
        int dot = fileName.lastIndexOf('.');
        if (dot > 0) {
            stem = fileName.substring(0, dot);
            ext = fileName.substring(dot);
        }
        File f = new File(dir, fileName);
        int i = 1;
        while (f.exists()) {
            f = new File(dir, stem + " (" + i + ")" + ext);
            i++;
        }
        FileOutputStream out = new FileOutputStream(f);
        try {
            copyStream(in, out, total, cb);
        } finally {
            out.close();
        }
        // 让相册立刻能看到，并拿回 content Uri 供打开/分享
        final Uri[] scanned = new Uri[1];
        final java.util.concurrent.CountDownLatch latch =
                new java.util.concurrent.CountDownLatch(1);
        MediaScannerConnection.scanFile(this, new String[]{f.getAbsolutePath()},
                new String[]{mime},
                (path, uri) -> {
                    scanned[0] = uri;
                    latch.countDown();
                });
        try {
            latch.await(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        if (scanned[0] != null) return scanned[0];
        log("媒体扫描未及时返回 Uri，打开/分享可能受限，但文件已存好：" + f.getAbsolutePath());
        return Uri.fromFile(f);
    }

    private void copyStream(InputStream in, OutputStream out, long total, ProgressCb cb)
            throws Exception {
        byte[] buf = new byte[64 * 1024];
        long done = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            done += n;
            if (cb != null) cb.onProgress(done, total);
        }
        out.flush();
    }

    // ---------- 启动恢复：把相册里以前下过的视频读回下载记录 ----------

    /** 从 content Uri 里取 MediaStore id 作为去重键；取不到就退回用最后一段路径。 */
    private static String mediaKeyOf(Uri uri) {
        if (uri == null) return null;
        try {
            long id = ContentUris.parseId(uri);
            if (id > 0) return "id:" + id;
        } catch (Exception ignored) {
        }
        String seg = uri.getLastPathSegment();
        return seg != null ? "seg:" + seg : null;
    }

    private void restoreHistory() {
        new Thread(() -> {
            List<RestoredItem> found;
            try {
                found = querySavedVideos();
            } catch (Exception e) {
                log("恢复下载记录失败（不影响新下载）：" + e.getMessage());
                return;
            }
            if (found.isEmpty()) {
                log("启动恢复：相册「Instagram下载」里暂时没有以前的视频。");
                return;
            }
            log("启动恢复：从相册读回 " + found.size() + " 个以前下载的视频。");
            for (RestoredItem ri : found) {
                addRestoredRow(ri);
            }
        }, "restore").start();
    }

    /**
     * 查相册「Movies/Instagram下载」里的全部视频（按时间从新到旧，最多 100 个），
     * 连缩略图一起取回来。API 29+ 按 RELATIVE_PATH 查；26–28 按文件路径查。
     */
    private List<RestoredItem> querySavedVideos() {
        List<RestoredItem> out = new ArrayList<>();
        ContentResolver resolver = getContentResolver();
        boolean modern = Build.VERSION.SDK_INT >= 29;
        Uri collection = modern
                ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
        };
        // 按当前「保存位置」设置查对应的目录：相册查 Movies，下载文件夹查 Download
        String parentDir = useDownloads()
                ? Environment.DIRECTORY_DOWNLOADS : Environment.DIRECTORY_MOVIES;
        String selection;
        String[] args;
        if (modern) {
            selection = MediaStore.Video.Media.RELATIVE_PATH + " LIKE ?";
            args = new String[]{parentDir + "/" + ALBUM_DIR + "%"};
        } else {
            String dir = Environment.getExternalStoragePublicDirectory(parentDir)
                    .getAbsolutePath() + "/" + ALBUM_DIR + "/";
            selection = MediaStore.Video.Media.DATA + " LIKE ?";
            args = new String[]{dir + "%"};
        }
        Cursor c = null;
        try {
            c = resolver.query(collection, proj, selection, args,
                    MediaStore.Video.Media.DATE_ADDED + " DESC");
            if (c == null) return out;
            int idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
            int nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
            while (c.moveToNext() && out.size() < 100) {
                long id = c.getLong(idCol);
                String name = c.getString(nameCol);
                if (name == null || !name.toLowerCase(Locale.US).endsWith(".mp4")) continue;
                Uri uri = ContentUris.withAppendedId(collection, id);
                Bitmap thumb = null;
                try {
                    if (modern) {
                        thumb = resolver.loadThumbnail(uri, new Size(192, 192), null);
                    } else {
                        thumb = MediaStore.Video.Thumbnails.getThumbnail(
                                resolver, id,
                                MediaStore.Video.Thumbnails.MINI_KIND, null);
                    }
                } catch (Exception e) {
                    log("恢复记录：取缩略图失败（不影响播放）：" + name);
                }
                RestoredItem ri = new RestoredItem();
                ri.uri = uri;
                ri.displayName = name;
                ri.key = "id:" + id;
                ri.thumb = thumb;
                out.add(ri);
            }
        } catch (SecurityException e) {
            // API 26–28 没拿到读相册权限时走到这里：跳过恢复，不影响新下载
            log("恢复记录：没有读取相册的权限，跳过（新下载不受影响）。");
            return new ArrayList<>();
        } finally {
            if (c != null) c.close();
        }
        return out;
    }

    /** 把一条恢复出来的旧视频挂进下载记录列表（与本轮新下载按 id / 文件名去重）。 */
    private void addRestoredRow(final RestoredItem ri) {
        final TaskItem item = new TaskItem("");
        item.savedUri = ri.uri;
        item.savedMime = "video/*";
        item.savedKey = ri.key;
        item.savedName = ri.displayName;
        // 旧记录按查询顺序（从新到旧）接到列表下面，会话里的新记录永远在它们上面
        addHistoryRow(item, true);
        // addHistoryRow 的建行代码先入队，这段定制紧随其后执行
        ui.post(() -> {
            if ((ri.key != null && knownSavedKeys.contains(ri.key))
                    || knownSavedNames.contains(ri.displayName)) {
                // 本轮已经下过同一个视频，列表里已有新的一行，这条旧的就不重复显示
                if (item.row != null) historyList.removeView((View) item.row);
                updateEmptyState();
                return;
            }
            if (ri.key != null) knownSavedKeys.add(ri.key);
            knownSavedNames.add(ri.displayName);
            String title = ri.displayName;
            if (title.toLowerCase(Locale.US).endsWith(".mp4")) {
                title = title.substring(0, title.length() - 4);
            }
            if (item.titleView != null) item.titleView.setText(title);
            item.setStatus("✓ 已保存到" + placeName());
            if (item.thumbView != null && ri.thumb != null) {
                item.thumbView.setImageBitmap(ri.thumb);
            }
            if (item.badgeView != null) item.badgeView.setVisibility(View.VISIBLE);
            if (item.playBtn != null) item.playBtn.setEnabled(true);
            if (item.shareBtn != null) item.shareBtn.setEnabled(true);
            // 旧记录没有解析数据，海报/复制介绍/播放地址保持禁用（点了也没数据可用）
        });
    }

    /** 启动恢复时从相册查到的一条旧视频。 */
    private static class RestoredItem {
        Uri uri;
        String displayName;
        String key;
        Bitmap thumb;
    }

    // ---------- 文件名 ----------

    /**
     * 文件名主干：默认用视频标题（去掉话题标签和非法字符，过长截断）；
     * 设置里选了「标题＋作者」时，在标题后面加上作者名；
     * 没有标题就用时间兜底。
     */
    private String makeBaseName(ParseResult r) {
        String desc = (r != null) ? r.desc : null;
        String base = null;
        if (desc != null) {
            base = desc.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
            int hash = base.indexOf('#');
            if (hash > 0) base = base.substring(0, hash);
            base = base.replaceAll("[\\\\/:*?\"<>|]", " ").trim();
            base = base.replaceAll("\\s+", " ");
            if (base.length() > 50) base = base.substring(0, 50).trim();
            if (base.isEmpty()) base = null;
        }
        if (base == null) {
            base = "Instagram视频_" + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA)
                    .format(new Date());
        }
        if (nameStyle() == 1 && r != null && r.authorName != null
                && !r.authorName.trim().isEmpty()) {
            String author = r.authorName
                    .replaceAll("[\\\\/:*?\"<>|#\n\r\t]", " ").trim();
            if (!author.isEmpty()) base = base + "-" + author;
        }
        return base;
    }

    // ---------- 数据类 ----------

    private static class ParseResult {
        List<String> videoUrls;   // 原始候选直链
        String videoUrl;          // 选定的直链地址
        List<String> imageUrls;
        String desc;              // 介绍原文（完整，含话题标签）——「复制介绍」就复制它
        String coverUrl;          // 海报地址
        String authorName;
        boolean expectsVideo;     // 这条链接是视频：只拿到封面图时不算成功

        boolean hasVideo() {
            return videoUrls != null && !videoUrls.isEmpty();
        }

        boolean hasImages() {
            return imageUrls != null && !imageUrls.isEmpty();
        }
    }

    /** 下载记录里的一条任务：链接、解析结果、保存结果和它自己的那一行界面。 */
    private class TaskItem {
        final String url;
        String shortcode;
        boolean forceRedownload = false;  // v1.2：用户在选择框里点的「再下一次」，跳过去重检查
        ParseResult result;
        Uri savedUri;
        String savedMime;
        int lastPercent = -1;

        // 这一行里的控件（在主线程建好后填进来）
        View row;
        ImageView thumbView;
        TextView badgeView;
        TextView titleView;
        TextView statusView;
        Button playBtn;
        Button posterBtn;
        Button copyBtn;
        Button shareBtn;
        Button playUrlBtn;
        String savedKey;    // MediaStore 去重键
        String savedName;   // 保存后的文件名

        TaskItem(String url) {
            this.url = url;
        }

        void setStatus(final String s) {
            ui.post(() -> {
                if (statusView != null) statusView.setText(s);
            });
        }
    }
}
