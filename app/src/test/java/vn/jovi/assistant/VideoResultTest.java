package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public class VideoResultTest {
    @Test public void skipAdRowsAndRejectUntaggedItems() {
        assertEquals("học python", YouTubeControls.videoTitle("Học Python – Phát video"));
        assertNull(YouTubeControls.videoTitle("Quảng cáo · Python - Phát video"));
        assertNull(YouTubeControls.videoTitle("Learn Python - Sponsored - Play video"));
        assertNull(YouTubeControls.videoTitle("Tài trợ - Phát video"));
        assertNull(YouTubeControls.videoTitle("Ad - Play video"));
        assertNull(YouTubeControls.videoTitle("Play video"));
        assertNull(YouTubeControls.videoTitle("123456 - Play video"));
    }

    @Test public void requireTitleAndPlayingStateInThePlayer() {
        assertTrue(YouTubeControls.confirmsPlayback("học python", "Học Python", "Tạm dừng"));
        assertTrue(YouTubeControls.confirmsPlayback("abc", "ABC", "Pause video"));
        assertFalse(YouTubeControls.confirmsPlayback("abc", "ABC", "Play"));
        assertFalse(YouTubeControls.confirmsPlayback("abc", "ABC Part 2", "Pause"));
        assertFalse(YouTubeControls.confirmsPlayback("abc", null, "Pause"));
        assertFalse(YouTubeControls.confirmsPlayback("abc", "abc", null));
    }
}
