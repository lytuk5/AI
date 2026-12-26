package vn.jovi.assistant;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

public class SpeechModelTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    private static InputStream archive(String... files) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String file : files) {
                zip.putNextEntry(new ZipEntry("model/" + file));
                zip.write(1);
                zip.closeEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    private static InputStream validArchive() throws IOException {
        return archive("am/final.mdl", "conf/model.conf", "conf/mfcc.conf", "graph/HCLr.fst", "graph/Gr.fst",
                "graph/disambig_tid.int", "graph/phones/word_boundary.int", "ivector/final.ie", "ivector/final.mat",
                "ivector/final.dubm", "ivector/splice.conf", "ivector/global_cmvn.stats", "ivector/online_cmvn.conf");
    }

    @Test public void repairsMissingAndEmptyFilesWithoutReopeningAHealthyCache() throws Exception {
        File root = temporary.newFolder().getCanonicalFile();
        AtomicInteger opened = new AtomicInteger();
        SpeechModel.Archive source = () -> { opened.incrementAndGet(); return validArchive(); };
        File model = SpeechModel.extract(root, "model", source, () -> true);
        SpeechModel.extract(root, "model", source, () -> true);
        assertEquals(1, opened.get());
        File acoustic = new File(model, "am/final.mdl");
        for (boolean missing : new boolean[]{false, true}) {
            if (missing) Files.delete(acoustic.toPath());
            else Files.write(acoustic.toPath(), new byte[0]);
            SpeechModel.extract(root, "model", source, () -> true);
            assertEquals(1, acoustic.length());
        }
        assertEquals(3, opened.get());
    }

    @Test public void rejectsIncompleteModelsAndEscapingEntries() throws Exception {
        File root = temporary.newFolder().getCanonicalFile();
        for (String file : new String[]{"am/final.mdl", "../ready"}) {
            assertThrows(IOException.class, () -> SpeechModel.extract(root, "model", () -> archive(file), () -> true));
            assertFalse(new File(root, "ready").exists());
        }
    }

    @Test public void cancellationAllowsANewAttempt() throws Exception {
        File root = temporary.newFolder().getCanonicalFile();
        AtomicInteger remaining = new AtomicInteger(4);
        assertThrows(InterruptedException.class, () -> SpeechModel.extract(root, "model",
                SpeechModelTest::validArchive, () -> remaining.decrementAndGet() > 0));
        assertFalse(new File(root, "ready").exists());
        SpeechModel.extract(root, "model", SpeechModelTest::validArchive, () -> true);
        assertTrue(new File(root, "ready").isFile());
    }
}
