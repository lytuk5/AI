package vn.jovi.assistant;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipInputStream;

/** Stream into an unpublished directory. Never use a ZIP path, length or digest as authority. */
final class VoiceArchive {
    static final String INDEX = "jovi-voice-v1.tsv";
    static final String MARKER = "voice-v1";
    private static final long RESERVE = 16L * 1024 * 1024;

    static final class NoSpace extends IOException {}
    static final class Invalid extends IOException {}

    private static final class Part {
        final int size;
        final String sha;
        Part(int size, String sha) { this.size = size; this.sha = sha; }
    }

    private final Map<String, Part> expected = new LinkedHashMap<>();
    private final long bytes;

    VoiceArchive(InputStream index, String language) throws IOException {
        long sum = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(index, StandardCharsets.UTF_8))) {
            for (String row; (row = reader.readLine()) != null; ) {
                String[] fields = row.split("\t", -1);
                if (fields.length != 4) throw new Invalid();
                if (!language.equals(fields[0])) continue;
                String name = fields[1];
                if (!name.matches("[a-zA-Z0-9._-]+(/[a-zA-Z0-9._-]+)+") ||
                        Arrays.asList(name.split("/")).contains("..") || name.contains("/./") ||
                        name.startsWith("./") || name.endsWith("/.") || !fields[3].matches("[0-9a-f]{64}"))
                    throw new Invalid();
                int n;
                try { n = Integer.parseInt(fields[2]); }
                catch (NumberFormatException bad) { throw new Invalid(); }
                if (n <= 0 || expected.put(name, new Part(n, fields[3])) != null) throw new Invalid();
                sum += n;
            }
        }
        if (expected.isEmpty()) throw new Invalid();
        bytes = sum;
    }

    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static void verify(byte[] actual, String expected) throws Invalid {
        for (int i = 0; i < actual.length; i++) {
            if ((actual[i] & 255) != Integer.parseInt(expected.substring(i * 2, i * 2 + 2), 16))
                throw new Invalid();
        }
    }

    static void deleteTree(File folder) throws IOException {
        Path root = folder.toPath();
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return;
        try (var paths = Files.walk(root)) {
            var items = paths.sorted(Comparator.reverseOrder()).iterator();
            while (items.hasNext()) Files.deleteIfExists(items.next());
        }
    }

    // Called under the same per-language lock as extraction and removal.
    void install(File target, InputStream input, long free, BooleanSupplier active) throws IOException {
        File temp = new File(target.getParentFile(), target.getName() + ".incoming");
        File previous = new File(target.getParentFile(), target.getName() + ".previous");
        recover(target);
        if (free < bytes + RESERVE) throw new NoSpace();
        Files.createDirectory(temp.toPath());
        try {
            readParts(temp, input, active);
            if (!active.getAsBoolean()) throw new InterruptedIOException();
            Files.createFile(new File(temp, "ready").toPath());
            Files.createFile(new File(temp, MARKER).toPath());
            if (target.exists()) Files.move(target.toPath(), previous.toPath(), StandardCopyOption.ATOMIC_MOVE);
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
            } finally {
                recover(target);
            }
        } finally {
            deleteTree(temp);
        }
    }

    // Reclaim partial files on a retry, including after process death at the rename boundary.
    static void recover(File target) throws IOException {
        File previous = new File(target.getParentFile(), target.getName() + ".previous");
        if (previous.exists()) {
            if (!target.exists()) Files.move(previous.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
            else deleteTree(previous);
        }
        deleteTree(new File(target.getParentFile(), target.getName() + ".incoming"));
    }

    private void readParts(File temp, InputStream input, BooleanSupplier active) throws IOException {
        Map<String, Part> pending = new HashMap<>(expected);
        byte[] buffer = new byte[65536];
        try (var zip = new ZipInputStream(new BufferedInputStream(input, 65536))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                String name = entry.getName();
                Part part = pending.remove(name);
                if (part == null || entry.isDirectory() ||
                        (entry.getSize() >= 0 && entry.getSize() != part.size)) throw new Invalid();
                Path path = temp.toPath().resolve(name).normalize();
                if (!path.startsWith(temp.toPath())) throw new Invalid();
                Files.createDirectories(path.getParent());
                MessageDigest hash = digest();
                int left = part.size;
                try (OutputStream out = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
                    while (true) {
                        if (!active.getAsBoolean()) throw new InterruptedIOException();
                        int read = zip.read(buffer, 0, Math.min(buffer.length, left + 1));
                        if (read < 0) break;
                        if (read > left) throw new Invalid();
                        left -= read;
                        hash.update(buffer, 0, read);
                        out.write(buffer, 0, read);
                    }
                }
                if (left != 0) throw new Invalid();
                verify(hash.digest(), part.sha);
            }
        }
        if (!pending.isEmpty()) throw new Invalid();
    }
}
