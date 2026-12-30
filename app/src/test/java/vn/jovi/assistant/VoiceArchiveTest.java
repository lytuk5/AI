package vn.jovi.assistant;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

public class VoiceArchiveTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    private static final String HASH = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final String INDEX = "vi\tvoice/a\t3\t" + HASH + "\nvi\tasr/b\t3\t" + HASH +
            "\nen\tenglish/a\t3\t" + HASH + "\n";
    private static VoiceArchive archive() throws IOException {
        return new VoiceArchive(new ByteArrayInputStream(INDEX.getBytes(StandardCharsets.UTF_8)), "vi");
    }

    private static InputStream zip(String... pairs) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (int i = 0; i < pairs.length; i += 2) {
                zip.putNextEntry(new ZipEntry(pairs[i]));
                zip.write(pairs[i + 1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    private static InputStream valid() throws IOException {
        return zip("asr/b", "abc", "voice/a", "abc");
    }

    @Test public void publishesBothDecodersAndRemovesStaging() throws IOException {
        File dir = new File(tmp.getRoot(), "vn");
        archive().install(dir, valid(), Long.MAX_VALUE, () -> true);
        assertTrue(new File(dir, "ready").isFile());
        assertTrue(new File(dir, VoiceArchive.MARKER).isFile());
        assertEquals(3, new File(dir, "voice/a").length());
        assertEquals(3, new File(dir, "asr/b").length());
        assertFalse(new File(dir, "english").exists());
        assertEquals(1, tmp.getRoot().list().length);
    }

    @Test public void rejectsBadContentWrongLanguageMissingExtraOrEscapingFiles() throws IOException {
        File dir = tmp.newFolder("vn");
        File old = new File(dir, "old");
        assertTrue(old.createNewFile());
        for (InputStream in : new InputStream[] {
                zip("voice/a", "abc"), zip("english/a", "abc"), zip("../outside", "abc"),
                zip("voice/a", "abc", "asr/b", "xyz"), zip("voice/a", "abc", "asr/b", "abc", "extra", "abc"),
                zip("voice/a", "abc", "asr/b", "a"), zip("voice/a", "abc", "asr/b", "abcx"),
                new ByteArrayInputStream(new byte[] {0, 1, 2})
        }) {
            assertThrows(IOException.class, () -> archive().install(dir, in, Long.MAX_VALUE, () -> true));
            assertTrue(old.exists());
            assertFalse(new File(dir, "ready").exists());
            assertEquals(1, tmp.getRoot().list().length);
        }
    }

    @Test public void noSpaceOrCancellationKeepsExistingData() throws IOException {
        File dir = tmp.newFolder("vn");
        File old = new File(dir, "old");
        assertTrue(old.createNewFile());
        assertThrows(VoiceArchive.NoSpace.class, () -> archive().install(dir, valid(), 32, () -> true));
        assertThrows(InterruptedIOException.class, () -> archive().install(dir, valid(), Long.MAX_VALUE, () -> false));
        assertTrue(old.isFile());
        assertEquals(1, tmp.getRoot().list().length);
        archive().install(dir, valid(), Long.MAX_VALUE, () -> true);
        assertFalse(old.exists());
        assertEquals(1, tmp.getRoot().list().length);
    }

    @Test public void recoversAcrossRenameBoundary() throws IOException {
        File target = new File(tmp.getRoot(), "vn");
        File previous = tmp.newFolder("vn.previous");
        assertTrue(new File(previous, "old").createNewFile());
        tmp.newFolder("vn.incoming");
        VoiceArchive.recover(target);
        assertTrue(new File(target, "old").isFile());
        Files.createDirectory(previous.toPath());
        VoiceArchive.recover(target);
        assertFalse(previous.exists());
        assertEquals(1, tmp.getRoot().list().length);
    }
}
