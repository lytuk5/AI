package vn.jovi.assistant;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Objects;

/**
 * Short-lived identity for a page, not just its Android window. Never retain the screen text,
 * a node or an image between recording a request and receiving its confirmation.
 */
final class ScreenPage {
    private static final int MAX_NODES = 800;
    private static final long MAX_SCAN_MS = 900;
    private static final String YOUTUBE_ID = YouTubeSearch.PACKAGE + ":id/";
    private final byte[] page;
    private final byte[] player;

    private ScreenPage(byte[] page, byte[] player) {
        this.page = page;
        this.player = player;
    }

    boolean matches(ScreenPage current) {
        return current != null && Arrays.equals(page, current.page);
    }

    // Revealing playback controls is the only permitted change in this particular transition.
    boolean samePlayer(ScreenPage current) {
        return current != null && player != null && Arrays.equals(player, current.player);
    }

    static AccessibilityNodeInfo freshRoot(AccessibilityService service) {
        // Do not authorize a click from the tree the service cached before the prompt.
        if (Build.VERSION.SDK_INT >= 33) service.clearCache();
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        return root != null && root.refresh() ? root : null;
    }

    private record Entry(AccessibilityNodeInfo node, int depth, int position, boolean overlay) {}

    static ScreenPage capture(AccessibilityNodeInfo root) {
        return capture(root, 0);
    }

    static ScreenPage capture(AccessibilityNodeInfo root, int requiredResult) {
        if (root == null || root.getPackageName() == null || root.getWindowId() < 0) return null;
        var pending = new ArrayDeque<Entry>();
        pending.add(new Entry(root, 0, 0, false));
        String pkg = root.getPackageName().toString();
        boolean youtube = YouTubeSearch.PACKAGE.equals(pkg);
        boolean media = youtube || Arrays.asList(TikTokService.PACKAGES).contains(pkg);
        var signature = new Signature(pkg, root.getWindowId(), youtube);
        int visited = 1;
        Rect bounds = new Rect();
        long start = SystemClock.elapsedRealtime();
        while (!pending.isEmpty()) {
            Entry item = pending.remove();
            var node = item.node();
            if (item.depth() > 64 || SystemClock.elapsedRealtime() - start > MAX_SCAN_MS) return null;
            // Older platforms have no service.clearCache(). Refresh each child individually.
            if (Build.VERSION.SDK_INT < 33 && item.depth() != 0 && !node.refresh()) return null;
            if (!node.isVisibleToUser()) continue;
            if (!ScreenSafety.sameWindow(root.getWindowId(), pkg, node.getWindowId(),
                    Objects.toString(node.getPackageName(), null)) || ScreenCommands.sensitive(node)) return null;
            String id = node.getViewIdResourceName();
            boolean overlay = item.overlay() || (youtube && (YOUTUBE_ID + "player_overlays").equals(id));
            boolean progress = media && ("android.widget.SeekBar".contentEquals(
                    Objects.toString(node.getClassName(), "")) || (YOUTUBE_ID + "time_bar_current_time").equals(id));
            node.getBoundsInScreen(bounds);
            int flags = (node.isEditable() ? 1 : 0) | (node.isEnabled() ? 2 : 0)
                    | (node.isFocused() ? 4 : 0) | (node.isClickable() ? 8 : 0)
                    | (node.isSelected() ? 16 : 0) | (node.isChecked() ? 32 : 0)
                    | (node.isScrollable() ? 64 : 0) | (node.isShowingHintText() ? 128 : 0);
            int children = node.getChildCount();
            if (children < 0 || children > MAX_NODES - visited) return null;
            // NodeInfo.hashCode is based on the accessibility source ID and window. Include
            // labels as well because a list can reuse that same view for a different row.
            if (youtube && (flags & 10) == 10 && !bounds.isEmpty() && node.getContentDescription() != null) {
                String label = node.getContentDescription().toString().trim().toLowerCase(java.util.Locale.ROOT);
                if (YouTubeControls.videoTitle(label) != null) signature.videoRows++;
            }
            signature.node(overlay, item.depth(), item.position(), node.hashCode(), flags,
                    node.getClassName(), id, node.getPaneTitle(), progress ? null : node.getText(),
                    progress ? null : node.getContentDescription(), node.getHintText(),
                    bounds.flattenToString());
            visited += children;
            for (int i = 0; i < children; i++) {
                var child = node.getChild(i);
                if (child == null) return null; // Tree changed or could not be fully inspected.
                pending.add(new Entry(child, item.depth() + 1, i, overlay));
            }
        }
        if (SystemClock.elapsedRealtime() - start > MAX_SCAN_MS) return null;
        return signature.videoRows < requiredResult ? null : signature.finish();
    }

    /** Length-prefix every field so different labels or row boundaries cannot concatenate alike. */
    static final class Signature {
        private final MessageDigest full = digest();
        private final MessageDigest player;
        private int videoRows;
        private boolean hasContent;
        private boolean hasPlayerContext;

        Signature(String pkg, int window, boolean youtube) {
            player = youtube ? digest() : null;
            field(full, pkg);
            number(full, window);
            if (player != null) {
                field(player, pkg);
                number(player, window);
            }
        }

        void node(boolean overlay, int depth, int position, int source, int flags,
                  CharSequence type, CharSequence id, CharSequence pane, CharSequence text,
                  CharSequence description, CharSequence hint, CharSequence bounds) {
            for (MessageDigest out : new MessageDigest[]{full, overlay ? null : player}) {
                if (out == null) continue;
                number(out, depth);
                number(out, position);
                number(out, source);
                number(out, flags);
                field(out, type);
                field(out, id);
                field(out, pane);
                field(out, text);
                field(out, description);
                field(out, hint);
                field(out, bounds);
            }
            boolean labeled = present(pane) || present(text) || present(description);
            hasContent |= labeled || present(hint) || present(id);
            hasPlayerContext |= !overlay && labeled;
        }

        ScreenPage finish() {
            if (!hasContent) return null;
            return new ScreenPage(full.digest(), player == null || !hasPlayerContext ? null : player.digest());
        }

        private static boolean present(CharSequence text) {
            return text != null && text.length() > 0;
        }

        private static void number(MessageDigest digest, int value) {
            digest.update((byte) (value >>> 24));
            digest.update((byte) (value >>> 16));
            digest.update((byte) (value >>> 8));
            digest.update((byte) value);
        }

        private static void field(MessageDigest digest, CharSequence text) {
            if (text == null) {
                number(digest, -1);
                return;
            }
            byte[] bytes = text.toString().getBytes(StandardCharsets.UTF_8);
            number(digest, bytes.length);
            digest.update(bytes);
        }

        private static MessageDigest digest() {
            try {
                return MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException unavailable) {
                throw new AssertionError(unavailable); // Required on Android and the JVM.
            }
        }
    }
}
