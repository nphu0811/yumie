package com.example.yumie.utils;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Nhật ký cục bộ (cô lập hoàn toàn theo userId) để theo dõi:
 * 1. Ảnh đang upload / vừa upload chưa gắn thành công vào công thức (Storage recovery journal).
 * 2. Thao tác lưu công thức đang chạy / chưa xác định kết quả (idempotency & reconciliation).
 * Tuyệt đối không lưu token, mật khẩu hay dữ liệu nhạy cảm.
 */
public class UserMediaJournal {

    public static final String PREF_JOURNAL = "yumie_user_media_journal";

    public static final String STATE_UPLOADING = "uploading";
    public static final String STATE_UPLOAD_UNCERTAIN = "uncertain";
    public static final String STATE_UPLOADED = "uploaded";
    public static final String STATE_RETIRED = "retired";

    public static final String SAVE_STATE_SAVING = "saving";
    public static final String SAVE_STATE_AMBIGUOUS = "ambiguous";

    public static class UploadEntry {
        public final String path;
        public final String publicUrl;
        public final String state;
        public final long createdAtMs;

        public UploadEntry(String path, String publicUrl, String state, long createdAtMs) {
            this.path = path;
            this.publicUrl = publicUrl;
            this.state = state;
            this.createdAtMs = createdAtMs;
        }
    }

    public static class PendingSaveOp {
        public final String recipeId;
        public final boolean isCreate;
        public final String expectedUpdatedAt;
        public final String targetStatus;
        public final String pendingImagePath;
        public final String replacedImagePath;
        public final String state;
        public final long updatedAtMs;

        public PendingSaveOp(
                String recipeId,
                boolean isCreate,
                String expectedUpdatedAt,
                String targetStatus,
                String pendingImagePath,
                String state,
                long updatedAtMs
        ) {
            this(recipeId, isCreate, expectedUpdatedAt, targetStatus, pendingImagePath, null, state, updatedAtMs);
        }

        public PendingSaveOp(
                String recipeId,
                boolean isCreate,
                String expectedUpdatedAt,
                String targetStatus,
                String pendingImagePath,
                String replacedImagePath,
                String state,
                long updatedAtMs
        ) {
            this.recipeId = recipeId;
            this.isCreate = isCreate;
            this.expectedUpdatedAt = expectedUpdatedAt;
            this.targetStatus = targetStatus;
            this.pendingImagePath = pendingImagePath;
            this.replacedImagePath = replacedImagePath;
            this.state = state;
            this.updatedAtMs = updatedAtMs;
        }
    }

    private static final Object JOURNAL_LOCK = new Object();
    private final SharedPreferences prefs;

    public UserMediaJournal(Context context) {
        this(context.getApplicationContext().getSharedPreferences(PREF_JOURNAL, Context.MODE_PRIVATE));
    }

    public UserMediaJournal(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    public static boolean isValidUserOwnedPath(String userId, String storagePath) {
        if (userId == null || storagePath == null) {
            return false;
        }
        String cleanUid = userId.trim().toLowerCase(Locale.ROOT);
        String cleanPath = storagePath.trim();
        if (cleanUid.isEmpty() || cleanPath.isEmpty()) {
            return false;
        }
        return cleanPath.matches(
                "^users/"
                        + java.util.regex.Pattern.quote(cleanUid)
                        + "/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)$"
        );
    }

    private static String uploadsKey(String userId) {
        return "uploads_" + userId.trim().toLowerCase(Locale.ROOT);
    }

    private static String pendingSaveKey(String userId) {
        return "saveop_" + userId.trim().toLowerCase(Locale.ROOT);
    }

    public boolean rememberUpload(String userId, UploadEntry entry) {
        if (userId == null || entry == null || !isValidUserOwnedPath(userId, entry.path)) {
            return false;
        }
        synchronized (JOURNAL_LOCK) {
            ArrayList<UploadEntry> list = readUploadsLocked(userId);
            for (int i = list.size() - 1; i >= 0; i--) {
                if (entry.path.equals(list.get(i).path)) {
                    list.remove(i);
                }
            }
            list.add(entry);
            return writeUploadsLocked(userId, list);
        }
    }

    public UploadEntry findUpload(String userId, String storagePath) {
        if (userId == null || storagePath == null) {
            return null;
        }
        synchronized (JOURNAL_LOCK) {
            ArrayList<UploadEntry> list = readUploadsLocked(userId);
            for (int i = 0; i < list.size(); i++) {
                if (storagePath.equals(list.get(i).path)) {
                    return list.get(i);
                }
            }
            return null;
        }
    }

    public boolean forgetUpload(String userId, String storagePath) {
        if (userId == null || storagePath == null) {
            return true;
        }
        synchronized (JOURNAL_LOCK) {
            ArrayList<UploadEntry> list = readUploadsLocked(userId);
            boolean removed = false;
            for (int i = list.size() - 1; i >= 0; i--) {
                if (storagePath.equals(list.get(i).path)) {
                    list.remove(i);
                    removed = true;
                }
            }
            if (!removed) {
                return true;
            }
            return writeUploadsLocked(userId, list);
        }
    }

    public ArrayList<UploadEntry> getUploadsForUser(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return new ArrayList<>();
        }
        synchronized (JOURNAL_LOCK) {
            return readUploadsLocked(userId);
        }
    }

    public boolean rememberPendingSave(String userId, PendingSaveOp op) {
        if (userId == null || userId.trim().isEmpty() || op == null || op.recipeId == null) {
            return false;
        }
        synchronized (JOURNAL_LOCK) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("recipeId", op.recipeId);
                obj.put("isCreate", op.isCreate);
                obj.put("expectedUpdatedAt", op.expectedUpdatedAt != null ? op.expectedUpdatedAt : JSONObject.NULL);
                obj.put("targetStatus", op.targetStatus != null ? op.targetStatus : "draft");
                obj.put("pendingImagePath", op.pendingImagePath != null ? op.pendingImagePath : JSONObject.NULL);
                obj.put("replacedImagePath", op.replacedImagePath != null ? op.replacedImagePath : JSONObject.NULL);
                obj.put("state", op.state != null ? op.state : SAVE_STATE_SAVING);
                obj.put("updatedAtMs", op.updatedAtMs);
                return prefs.edit().putString(pendingSaveKey(userId), obj.toString()).commit();
            } catch (JSONException e) {
                return false;
            }
        }
    }

    public PendingSaveOp getPendingSave(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return null;
        }
        synchronized (JOURNAL_LOCK) {
            String raw = prefs.getString(pendingSaveKey(userId), null);
            if (raw == null || raw.trim().isEmpty()) {
                return null;
            }
            try {
                JSONObject obj = new JSONObject(raw);
                String recipeId = obj.optString("recipeId", "");
                if (recipeId.isEmpty()) {
                    return null;
                }
                String rawReplaced = obj.isNull("replacedImagePath") ? null : obj.optString("replacedImagePath", null);
                String safeReplaced = isValidUserOwnedPath(userId, rawReplaced) ? rawReplaced : null;
                return new PendingSaveOp(
                        recipeId,
                        obj.optBoolean("isCreate", false),
                        obj.isNull("expectedUpdatedAt") ? null : obj.optString("expectedUpdatedAt", null),
                        obj.optString("targetStatus", "draft"),
                        obj.isNull("pendingImagePath") ? null : obj.optString("pendingImagePath", null),
                        safeReplaced,
                        obj.optString("state", SAVE_STATE_AMBIGUOUS),
                        obj.optLong("updatedAtMs", 0L)
                );
            } catch (JSONException e) {
                return null;
            }
        }
    }

    public boolean clearPendingSave(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return true;
        }
        synchronized (JOURNAL_LOCK) {
            return prefs.edit().remove(pendingSaveKey(userId)).commit();
        }
    }

    public boolean clearAllForUser(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return true;
        }
        synchronized (JOURNAL_LOCK) {
            return prefs.edit()
                    .remove(pendingSaveKey(userId))
                    .remove(uploadsKey(userId))
                    .commit();
        }
    }

    private ArrayList<UploadEntry> readUploadsLocked(String userId) {
        ArrayList<UploadEntry> list = new ArrayList<>();
        String raw = prefs.getString(uploadsKey(userId), "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String path = obj.optString("path", "");
                if (!isValidUserOwnedPath(userId, path)) {
                    continue;
                }
                list.add(new UploadEntry(
                        path,
                        obj.optString("publicUrl", ""),
                        obj.optString("state", STATE_UPLOAD_UNCERTAIN),
                        obj.optLong("createdAtMs", 0L)
                ));
            }
        } catch (JSONException ignored) {
            return new ArrayList<>();
        }
        return list;
    }

    private boolean writeUploadsLocked(String userId, ArrayList<UploadEntry> list) {
        try {
            JSONArray array = new JSONArray();
            for (int i = 0; i < list.size(); i++) {
                UploadEntry entry = list.get(i);
                JSONObject obj = new JSONObject();
                obj.put("path", entry.path);
                obj.put("publicUrl", entry.publicUrl != null ? entry.publicUrl : "");
                obj.put("state", entry.state != null ? entry.state : STATE_UPLOAD_UNCERTAIN);
                obj.put("createdAtMs", entry.createdAtMs);
                array.put(obj);
            }
            return prefs.edit().putString(uploadsKey(userId), array.toString()).commit();
        } catch (JSONException e) {
            return false;
        }
    }
}
