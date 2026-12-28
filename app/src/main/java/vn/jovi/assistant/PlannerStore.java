package vn.jovi.assistant;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class PlannerStore {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final String ALIAS = "jovi.planner.v1";
    private final AtomicFile file;

    static final class Item {
        final String id, body;
        final PlannerSchedule schedule;
        final boolean done, remind;
        long delivered;

        Item(String id, String body, PlannerSchedule schedule, boolean done, boolean remind, long delivered) {
            this.id = id;
            this.body = body;
            this.schedule = schedule;
            this.done = done;
            this.remind = remind;
            this.delivered = delivered;
        }

        boolean sameContent(Item other) {
            return body.equals(other.body) && schedule.start.equals(other.schedule.start)
                    && schedule.repeat == other.schedule.repeat && done == other.done && remind == other.remind;
        }
    }

    PlannerStore(Context context) {
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "planner.v1"));
    }

    private SecretKey key(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(ALIAS, null);
        if (key != null) return key;
        if (!create) throw new java.security.KeyStoreException();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    List<Item> read() throws Exception {
        List<Item> items = new ArrayList<>();
        if (!file.getBaseFile().exists()) return items;
        byte[] bytes = file.readFully();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, bytes, 0, 12));
        byte[] json = cipher.doFinal(bytes, 12, bytes.length - 12);
        JSONArray array = new JSONArray(new String(json, StandardCharsets.UTF_8));
        for (int i = 0; i < array.length(); i++) {
            JSONObject row = array.getJSONObject(i);
            PlannerSchedule schedule = new PlannerSchedule(LocalDateTime.parse(row.getString("start")),
                    PlannerSchedule.Repeat.valueOf(row.getString("repeat")));
            items.add(new Item(row.getString("id"), row.getString("body"), schedule,
                    row.getBoolean("done"), row.getBoolean("remind"), row.getLong("delivered")));
        }
        return items;
    }

    void write(List<Item> items) throws Exception {
        JSONArray array = new JSONArray();
        for (Item item : items) {
            array.put(new JSONObject().put("id", item.id).put("body", item.body)
                    .put("start", item.schedule.start.toString()).put("repeat", item.schedule.repeat.name())
                    .put("done", item.done).put("remind", item.remind).put("delivered", item.delivered));
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(true));
        byte[] data = cipher.doFinal(array.toString().getBytes(StandardCharsets.UTF_8));
        FileOutputStream stream = file.startWrite();
        try {
            stream.write(cipher.getIV());
            stream.write(data);
            file.finishWrite(stream);
        } catch (Exception failure) {
            file.failWrite(stream);
            throw failure;
        }
    }
}
