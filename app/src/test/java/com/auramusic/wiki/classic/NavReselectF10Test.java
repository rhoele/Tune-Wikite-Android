package com.auramusic.wiki.classic;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * F-10 回归契约单测：Classic 底栏 / 侧栏复点回顶（4 个 Tab、2 列网格、嵌套滚动、防误触/防编程递归）。
 */
public class NavReselectF10Test {

    @Test
    public void expressiveNavBar_reselectFiresOnlyOnUserTapOfCurrentItem() throws Exception {
        String navBar = readSource("app/src/main/java/com/auramusic/wiki/classic/ExpressiveNavBar.java");
        assertContains(navBar, "public interface OnItemReselectedListener",
                "ExpressiveNavBar 缺少 OnItemReselectedListener 接口");
        assertContains(navBar, "public void setOnItemReselectedListener",
                "ExpressiveNavBar 缺少 setOnItemReselectedListener 注册方法");
        assertContains(navBar,
                "else if (notify && !changed && !fromDrag && reselectListener != null)",
                "复点回调必须排除切换 Tab、拖动松手以及 setSelectedItemId 编程同步");
        assertContains(navBar, "select(i, false);",
                "setSelectedItemId 必须以 notify=false 调用 select，防止触发复点回顶");
    }

    @Test
    public void mainActivity_wiresBothBottomNavAndNavRailReselectToAllFourTabs() throws Exception {
        String main = readSource("app/src/main/java/com/auramusic/wiki/classic/MainActivity.java");
        assertContains(main, "navRail.setOnItemReselectedListener(itemId ->",
                "侧栏 navRail 缺少复点回顶监听");
        assertContains(main, "bottomNav.setOnItemReselectedListener(itemId ->",
                "底栏 bottomNav 缺少复点回顶监听");
        assertContains(main, "if (!syncingNavSelection)",
                "复点监听必须受 syncingNavSelection 保护");
        assertContains(main, "private void scrollCurrentDestinationToTop(int dest)",
                "MainActivity 缺少统一回顶分发方法");
        assertContains(main, "if (dest == DEST_CONTRIBUTIONS)",
                "回顶分发缺少贡献页分支");
        assertContains(main, "resetScrollChrome();",
                "贡献页回顶前必须复位滚动显隐状态与吸顶状态栏");
        assertContains(main, "if (contribScroll != null) contribScroll.smoothScrollTo(0, 0);",
                "贡献页必须平滑滚动 NestedScrollView 至顶部");
        assertContains(main, "else if (dest == DEST_WIKI && wikiView != null)",
                "回顶分发缺少歌曲百科页分支");
        assertContains(main, "else if (dest == DEST_DOWNLOAD && downloadView != null)",
                "回顶分发缺少声云下载页分支");
        assertContains(main, "else if (dest == DEST_ALBUM_UPLOAD && albumUploadView != null)",
                "回顶分发缺少专辑上传页分支");
    }

    @Test
    public void tabViews_scrollToTopCoversPrimaryAndTwoPaneContainers() throws Exception {
        String wiki = readSource("app/src/main/java/com/auramusic/wiki/classic/WikiQueryView.java");
        assertContains(wiki, "public void scrollToTop()", "WikiQueryView 缺少 scrollToTop()");
        assertContains(wiki, "smoothScrollViewToTop(contentScroll);", "WikiQueryView 必须回顶主内容容器");
        assertContains(wiki, "smoothScrollViewToTop(leftPaneScroll);", "WikiQueryView 必须同步回顶双栏左栏");

        String download = readSource("app/src/main/java/com/auramusic/wiki/classic/SoundCloudDownloadView.java");
        assertContains(download, "public void scrollToTop()", "SoundCloudDownloadView 缺少 scrollToTop()");
        assertContains(download, "if (scroll != null) scroll.smoothScrollTo(0, 0);",
                "SoundCloudDownloadView 必须回顶主滚动容器");
        assertContains(download, "if (rightScroll != null) rightScroll.smoothScrollTo(0, 0);",
                "SoundCloudDownloadView 必须同步回顶双栏右栏");

        String upload = readSource("app/src/main/java/com/auramusic/wiki/classic/AlbumUploadView.java");
        assertContains(upload, "public void scrollToTop()", "AlbumUploadView 缺少 scrollToTop()");
        assertContains(upload, "if (scroll != null) scroll.smoothScrollTo(0, 0);",
                "AlbumUploadView 必须回顶主滚动容器");
        assertContains(upload, "if (rightScroll != null) rightScroll.smoothScrollTo(0, 0);",
                "AlbumUploadView 必须同步回顶双栏右栏");
    }

    @Test
    public void contributionsTwoColumnGridDelegatesScrollingToContribScroll() throws Exception {
        String layout = readSource("app/src/main/res/layout/activity_main.xml");
        assertContains(layout, "android:id=\"@+id/contrib_scroll\"", "缺少贡献页主滚动容器");
        assertContains(layout, "android:id=\"@+id/recycler_view\"", "缺少贡献列表 RecyclerView");
        assertContains(layout, "android:nestedScrollingEnabled=\"false\"",
                "2 列网格 RecyclerView 必须禁用独立嵌套滚动，统一由 contrib_scroll 承载回顶");
    }

    @Test
    public void rapidReselectChromeReset_isIdempotentAndRestoresAtTop() {
        ScrollChromeState chrome = new ScrollChromeState(100, 20, 60, 20);
        chrome.update(450, true);
        chrome.update(540, true);
        assertTrue(chrome.state().navHidden);
        assertTrue(chrome.state().chipsHidden);

        // 连续快速复点回顶：skipTo + 到达顶部 y=0 后底栏与状态标签必须保持可见
        chrome.skipTo(540);
        chrome.skipTo(220);
        ScrollChromeState.State atTop = chrome.update(0, false);
        assertFalse(atTop.navHidden);
        assertFalse(atTop.chipsHidden);
    }

    private static void assertContains(String haystack, String needle, String message) {
        if (!haystack.contains(needle)) {
            throw new AssertionError(message + "（未找到：" + needle + "）");
        }
    }

    private static String readSource(String relativePath) throws Exception {
        File dir = new File(".").getAbsoluteFile();
        while (dir != null) {
            File candidate = new File(dir, relativePath);
            if (candidate.isFile()) {
                return new String(Files.readAllBytes(candidate.toPath()), StandardCharsets.UTF_8);
            }
            dir = dir.getParentFile();
        }
        throw new IllegalStateException("找不到文件：" + relativePath);
    }
}
