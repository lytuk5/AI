package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public final class ScreenPageTest {
    private ScreenPage page(String pkg, int window, String title, String button, int id, int flags) {
        var tree = new ScreenPage.Signature(pkg, window, false);
        tree.node(false, 1, 0, 1, 2, "TextView", "title", null, title, null, null, "0 0 80 24");
        tree.node(false, 1, 1, id, flags, "Button", "action", null, button, null, null, "0 25 80 70");
        return tree.finish();
    }

    @Test public void sameButtonInDifferentPageIsNotAuthorized() {
        ScreenPage before = page("review", 7, "Trang 1", "Bài viết", 2, 10);
        assertTrue(before.matches(page("review", 7, "Trang 1", "Bài viết", 2, 10)));
        assertFalse(before.matches(page("review", 7, "Trang 2", "Bài viết", 2, 10)));
        assertFalse(before.matches(page("review", 8, "Trang 1", "Bài viết", 2, 10)));
        assertFalse(before.matches(page("other", 7, "Trang 1", "Bài viết", 2, 10)));
        assertFalse(before.matches(null));
    }

    @Test public void rejectsReusedRowsAndChangedActionOrFocus() {
        ScreenPage before = page("review", 7, "An", "Bài viết", 2, 10);
        assertFalse(before.matches(page("review", 7, "An", "Bài viết", 3, 10)));
        assertFalse(before.matches(page("review", 7, "An", "Bài viết", 2, 14)));
        assertFalse(before.matches(page("review", 7, "An", "Gửi", 2, 10)));
        assertFalse(before.matches(page("review", 7, "Bình", "Bài viết", 2, 10)));
        assertNull(new ScreenPage.Signature("review", 7, false).finish());
    }

    private ScreenPage player(String title, boolean revealed) {
        var tree = new ScreenPage.Signature("video", 7, true);
        tree.node(false, 1, 0, 1, 2, "TextView", "title", null, title, null, null, "0 0 80 24");
        if (revealed) tree.node(true, 2, 0, 3, 10, "Button", "play", null, null, "Play", null, "0 25 80 70");
        return tree.finish();
    }

    @Test public void onlyExplicitRevealMayChangePlayerControls() {
        var before = player("Video A", false);
        assertFalse(before.matches(player("Video A", true)));
        assertTrue(before.samePlayer(player("Video A", true)));
        assertFalse(before.samePlayer(player("Video B", true)));
        assertFalse(before.samePlayer(null));
        assertFalse(player(null, false).samePlayer(player(null, true)));
    }

    @Test public void labelsKeepFieldBoundariesAndAccents() {
        var first = new ScreenPage.Signature("review", 7, false);
        first.node(false, 0, 0, 1, 2, "Button", null, null, "An", "Bình", null, "");
        var second = new ScreenPage.Signature("review", 7, false);
        second.node(false, 0, 0, 1, 2, "Button", null, null, "AnB", "ình", null, "");
        assertFalse(first.finish().matches(second.finish()));
        assertFalse(page("review", 1, "Tú", "Mở", 2, 10).matches(page("review", 1, "Tư", "Mở", 2, 10)));
    }
}
