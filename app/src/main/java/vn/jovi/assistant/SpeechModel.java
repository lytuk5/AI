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

    static File directory(Context context, String cache, String asset, String modelName,
                                       BooleanSupplier active) throws IOException, InterruptedException {
        File folder = new File(context.getNoBackupFilesDir(), cache).getCanonicalFile();
        synchronized (EXTRACTION_LOCKS.computeIfAbsent(folder, ignored -> new Object())) {
            return extract(context, folder, asset, modelName, active);
        }
    }

    private static File extract(Context context, File folder, String asset, String modelName,
                                BooleanSupplier active) throws IOException, InterruptedException {
        if (!active.getAsBoolean()) throw new InterruptedException();
        File ready = new File(folder, "ready");
        File model = new File(folder, modelName);
        if (ready.isFile()) return model;
        Files.createDirectories(folder.toPath());
        try (var zip = new ZipInputStream(context.getAssets().open(asset))) {
            byte[] buffer = new byte[64 * 1024];
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (!active.getAsBoolean()) throw new InterruptedException();
                File target = new File(folder, entry.getName()).getCanonicalFile();
                if (!target.toPath().startsWith(folder.toPath())) throw new IOException("Invalid model path");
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
        Files.createFile(ready.toPath());
        return model;
    }
}
