package vn.jovi.assistant;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipInputStream;

final class SpeechModel {
    private static final ConcurrentHashMap<File, Object> EXTRACTION_LOCKS = new ConcurrentHashMap<>();
    // Both bundled Vosk models use this layout. A marker alone can outlive missing cache files.
    private static final String[] CORE_FILES = {
            "am/final.mdl", "conf/model.conf", "conf/mfcc.conf", "graph/HCLr.fst", "graph/Gr.fst",
            "graph/disambig_tid.int", "graph/phones/word_boundary.int", "ivector/final.ie", "ivector/final.mat",
            "ivector/final.dubm", "ivector/splice.conf", "ivector/global_cmvn.stats", "ivector/online_cmvn.conf"
    };

    @FunctionalInterface
    interface Archive { java.io.InputStream open() throws IOException; }

    static File directory(Context context, String cache, String asset, String modelName,
                                       BooleanSupplier active) throws IOException, InterruptedException {
        File folder = new File(context.getNoBackupFilesDir(), cache).getCanonicalFile();
        synchronized (EXTRACTION_LOCKS.computeIfAbsent(folder, ignored -> new Object())) {
            if (BuildConfig.MINI) {
                File model = new File(folder, modelName);
                if (!active.getAsBoolean()) throw new InterruptedException();
                if (!new File(folder, "ready").isFile() || !complete(model))
                    throw new IOException("Missing speech pack");
                return model;
            }
            return extract(folder, modelName, () -> context.getAssets().open(asset), active);
        }
    }

    static void install(Context context, VoicePack pack, java.io.InputStream stream, BooleanSupplier active)
            throws IOException {
        File base = context.getNoBackupFilesDir().getCanonicalFile();
        File dir = new File(base, pack.cache).getCanonicalFile();
        if (!base.equals(dir.getParentFile()) || !dir.getName().equals(pack.cache)) throw new IOException();
        synchronized (EXTRACTION_LOCKS.computeIfAbsent(dir, ignored -> new Object())) {
            if (WakeService.enabled() || WakeService.offlineInUse() || VoiceInput.inUse()) throw new IOException();
            VoiceArchive.recover(dir);
            VoiceArchive archive = new VoiceArchive(context.getAssets().open(VoiceArchive.INDEX),
                    pack == VoicePack.VI ? "vi" : "en");
            archive.install(dir, stream, new android.os.StatFs(base.getPath()).getAvailableBytes(),
                    () -> active.getAsBoolean() && !WakeService.enabled() && !WakeService.offlineInUse());
        }
    }

    static void remove(Context context, VoicePack pack) throws IOException {
        File base = context.getNoBackupFilesDir().getCanonicalFile();
        File dir = new File(base, pack.cache).getCanonicalFile();
        if (!base.equals(dir.getParentFile()) || !dir.getName().equals(pack.cache)) throw new IOException();
        synchronized (EXTRACTION_LOCKS.computeIfAbsent(dir, ignored -> new Object())) {
            if (WakeService.enabled() || WakeService.offlineInUse()) throw new IOException();
            VoiceArchive.recover(dir);
            Files.deleteIfExists(new File(dir, "ready").toPath());
            VoiceArchive.deleteTree(dir);
        }
    }

    private static boolean complete(File model) {
        for (String name : CORE_FILES) {
            File file = new File(model, name);
            if (!file.isFile() || file.length() == 0) return false;
        }
        return true;
    }

    static File extract(File folder, String modelName, Archive archive,
                        BooleanSupplier active) throws IOException, InterruptedException {
        if (!active.getAsBoolean()) throw new InterruptedException();
        File ready = new File(folder, "ready");
        File model = new File(folder, modelName);
        if (ready.isFile() && complete(model)) return model;
        Files.deleteIfExists(ready.toPath());
        Files.createDirectories(folder.toPath());
        try (var zip = new ZipInputStream(archive.open())) {
            byte[] buffer = new byte[64 * 1024];
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (!active.getAsBoolean()) throw new InterruptedException();
                File target = new File(folder, entry.getName()).getCanonicalFile();
                if (!target.toPath().startsWith(model.toPath())) throw new IOException("Invalid model path");
                if (entry.isDirectory()) {
                    Files.createDirectories(target.toPath());
                } else {
                    Files.createDirectories(target.toPath().getParent());
                    try (var output = Files.newOutputStream(target.toPath())) {
                        for (int bytes; (bytes = zip.read(buffer)) != -1; ) {
                            if (!active.getAsBoolean()) throw new InterruptedException();
                            output.write(buffer, 0, bytes);
                        }
                    }
                }
            }
        }
        if (!active.getAsBoolean()) throw new InterruptedException();
        if (!complete(model)) throw new IOException("Incomplete speech model: " + modelName);
        Files.createFile(ready.toPath());
        return model;
    }
}
