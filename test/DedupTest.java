package com.amani.igdl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * v1.2 去重逻辑测试（纯 JVM，不碰安卓运行时）：
 * 直接调 MainActivity 里真正的 static 方法——extractShortcode、
 * dedupAction（重复决策表）、joinNames/splitNames（文件名映射拼合）、
 * duplicateDialogMessage（选择框文案）。凡是碰安卓 API 的部分
 * （SharedPreferences 存取、MediaStore 查相册、弹框本身）在这里跑不了，
 * 只能靠代码走查 + 手机实测，见 methods.md v1.2 一节。
 *
 * 跑法（在 instagram-apk 目录下，build.sh 已跑过一次、build/gen 里有 R.java）：
 *   JDK=~/workspace/tools/jdk; SDK=~/workspace/tools/android-sdk
 *   $JDK/bin/javac -encoding UTF-8 -source 8 -target 8 \
 *       -cp $SDK/android-34/android.jar -d /tmp/dedup-test \
 *       src/com/amani/igdl/MainActivity.java src/com/amani/igdl/PlayerActivity.java \
 *       test/DedupTest.java $(find build/gen -name 'R.java')
 *   $JDK/bin/java -cp /tmp/dedup-test:$SDK/android-34/android.jar \
 *       com.amani.igdl.DedupTest
 */
public class DedupTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean cond) {
        if (cond) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    public static void main(String[] args) {
        // (1) shortcode 提取：三条实链 + /p/ + 短链 + 分享参数不截断
        check("shortcode reel1",
                "DgTp4c0hWK_".equals(MainActivity.extractShortcode(
                        "https://www.instagram.com/reel/DgTp4c0hWK_/?knvt=a2Eyd3RzdW1wa3A=")));
        check("shortcode reel2 ?dmpr=",
                "Dbs42SXBVWE".equals(MainActivity.extractShortcode(
                        "https://www.instagram.com/reel/Dbs42SXBVWE/?dmpr=YTAyY2tscHBma2J6")));
        check("shortcode reel3 ?lqvp=",
                "Dfw9uCih1uG".equals(MainActivity.extractShortcode(
                        "https://www.instagram.com/reel/Dfw9uCih1uG/?lqvp=a2Eyd3RzdW1wa3A=")));
        check("shortcode /p/ form",
                "DgTp4c0hWK_".equals(MainActivity.extractShortcode(
                        "https://www.instagram.com/p/DgTp4c0hWK_/")));
        check("shortcode instagr.am",
                "Dbs42SXBVWE".equals(MainActivity.extractShortcode(
                        "https://instagr.am/Dbs42SXBVWE/")));
        check("shortcode /share/ form",
                "Dfw9uCih1uG".equals(MainActivity.extractShortcode(
                        "https://www.instagram.com/share/Dfw9uCih1uG/")));
        check("shortcode none",
                MainActivity.extractShortcode("https://www.instagram.com/") == null);

        // (2) 重复决策表：没记录→下；记录有但文件没了→清记录重下；
        //     记录有且文件在→手动弹框 / 自动跳过
        check("dedup not-recorded -> download",
                "download".equals(MainActivity.dedupAction(false, false, true)));
        check("dedup not-recorded (file exists?) -> download",
                "download".equals(MainActivity.dedupAction(false, true, false)));
        check("dedup recorded + file gone -> redownload",
                "redownload".equals(MainActivity.dedupAction(true, false, true)));
        check("dedup recorded + file gone (auto) -> redownload",
                "redownload".equals(MainActivity.dedupAction(true, false, false)));
        check("dedup recorded + file exists + manual -> prompt",
                "prompt".equals(MainActivity.dedupAction(true, true, true)));
        check("dedup recorded + file exists + auto -> skip",
                "skip".equals(MainActivity.dedupAction(true, true, false)));

        // (3) 文件名映射拼合/拆分往返：单视频、图集多段、空
        List<String> single = Arrays.asList("动画死神.mp4");
        check("join/split single",
                MainActivity.splitNames(MainActivity.joinNames(single)).equals(single));
        List<String> carousel = Arrays.asList("标题_1.mp4", "标题_2.mp4", "标题_3.jpg");
        check("join/split carousel",
                MainActivity.splitNames(MainActivity.joinNames(carousel)).equals(carousel));
        check("join/split empty",
                MainActivity.splitNames(MainActivity.joinNames(new ArrayList<String>())).isEmpty());
        check("split null -> empty",
                MainActivity.splitNames(null).isEmpty());
        check("split blank -> empty",
                MainActivity.splitNames("").isEmpty());

        // (4) 选择框文案：单条含文件名和「再下一次 / 不用了」；
        //     多条汇总列出文件名；超过 5 条只列 5 条 +「等 N 条」
        String one = MainActivity.duplicateDialogMessage(
                Arrays.asList("动画死神.mp4"));
        check("dialog single has filename", one.contains("动画死神.mp4"));
        check("dialog single asks again-or-not",
                one.contains("再下一次") && one.contains("不用了"));
        List<String> three = Arrays.asList("A.mp4", "B.mp4", "C.mp4");
        String batch = MainActivity.duplicateDialogMessage(three);
        check("dialog batch counts 3",
                batch.contains("以下 3 条已经下过了"));
        check("dialog batch lists all",
                batch.contains("A.mp4") && batch.contains("B.mp4") && batch.contains("C.mp4"));
        check("dialog batch asks skip-or-all",
                batch.contains("全部再下一次") && batch.contains("跳过已下过的"));
        List<String> seven = new ArrayList<>();
        for (int i = 1; i <= 7; i++) seven.add("V" + i + ".mp4");
        String big = MainActivity.duplicateDialogMessage(seven);
        check("dialog 7 lists first 5 only",
                big.contains("V5.mp4") && !big.contains("V6.mp4"));
        check("dialog 7 says 等 7 条", big.contains("等 7 条"));
        check("dialog empty names still asks",
                MainActivity.duplicateDialogMessage(new ArrayList<String>())
                        .contains("已经下过了"));

        System.out.println("----");
        System.out.println("passed=" + passed + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }
}
