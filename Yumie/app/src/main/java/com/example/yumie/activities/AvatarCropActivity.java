package com.example.yumie.activities;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.yumie.R;
import com.example.yumie.dao.ProfileDAO;
import com.example.yumie.models.User;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.network.StorageHelper;
import com.example.yumie.utils.SessionHelper;
import com.example.yumie.views.SquareCropImageView;
import com.google.android.material.button.MaterialButton;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Màn hình xem trước & cắt vuông ảnh đại diện trước khi nén và tải lên bucket user-avatars:
 * 1) Giải mã ảnh an toàn + tự động xoay đúng EXIF.
 * 2) Kéo / phóng to thu nhỏ căn khung vuông.
 * 3) Upload lên user-avatars -> lưu avatar_url qua RPC update_my_avatar -> dọn ảnh cũ sau khi commit.
 * 4) Nếu lỗi upload hoặc lỗi cập nhật profiles, tự dọn bản upload dở (nếu có) và giữ nguyên avatar cũ.
 */
public class AvatarCropActivity extends AppCompatActivity {

    public static final String EXTRA_IMAGE_URI = "extra_image_uri";
    public static final String EXTRA_OLD_AVATAR_URL = "extra_old_avatar_url";
    public static final String EXTRA_NEW_AVATAR_URL = "extra_new_avatar_url";

    private static final String REQUEST_TAG = "AvatarCropActivity";
    private static final int AVATAR_OUTPUT_SIZE_PX = 512;

    private SquareCropImageView cropImageView;
    private View layoutUploading;
    private MaterialButton btnCancel;
    private MaterialButton btnSave;

    private SessionHelper sessionHelper;
    private StorageHelper storageHelper;
    private ProfileDAO profileDAO;

    private final ExecutorService decodeExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private Bitmap loadedBitmap;
    private String oldAvatarUrl;
    private boolean isBusy = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionHelper = new SessionHelper(this);
        if (!sessionHelper.hasSavedSession()) {
            finish();
            return;
        }

        setContentView(R.layout.activity_avatar_crop);
        storageHelper = new StorageHelper(this);
        profileDAO = new ProfileDAO(this);

        cropImageView = findViewById(R.id.squareCropImageView);
        layoutUploading = findViewById(R.id.layoutCropUploading);
        btnCancel = findViewById(R.id.btnCropCancel);
        btnSave = findViewById(R.id.btnCropSave);

        oldAvatarUrl = getIntent().getStringExtra(EXTRA_OLD_AVATAR_URL);
        Uri sourceUri = getIntent().getParcelableExtra(EXTRA_IMAGE_URI);
        if (sourceUri == null) {
            Toast.makeText(this, R.string.avatar_invalid_image, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        findViewById(R.id.btnCropBack).setOnClickListener(v -> {
            if (!isBusy) {
                finish();
            }
        });
        btnCancel.setOnClickListener(v -> {
            if (!isBusy) {
                finish();
            }
        });
        btnSave.setOnClickListener(v -> handleSaveClicked());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!isBusy) {
                    finish();
                }
            }
        });

        loadPreviewBitmapAsync(sourceUri);
    }

    @Override
    protected void onDestroy() {
        if (storageHelper != null) {
            storageHelper.cancelRequests(REQUEST_TAG);
        }
        if (profileDAO != null) {
            profileDAO.cancelRequests(REQUEST_TAG);
        }
        decodeExecutor.shutdownNow();
        if (loadedBitmap != null && !loadedBitmap.isRecycled()) {
            loadedBitmap.recycle();
            loadedBitmap = null;
        }
        super.onDestroy();
    }

    private void loadPreviewBitmapAsync(Uri uri) {
        setBusyState(true);
        decodeExecutor.execute(() -> {
            Bitmap decoded = decodeAndOrientSafely(uri);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    if (decoded != null && !decoded.isRecycled()) {
                        decoded.recycle();
                    }
                    return;
                }
                if (decoded == null) {
                    setBusyState(false);
                    Toast.makeText(this, R.string.avatar_invalid_image, Toast.LENGTH_SHORT).show();
                    finish();
                    return;
                }
                loadedBitmap = decoded;
                cropImageView.setBitmap(loadedBitmap);
                setBusyState(false);
            });
        });
    }

    @Nullable
    private Bitmap decodeAndOrientSafely(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) {
                    return null;
                }
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }

            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            int sampleSize = 1;
            while (maxDim / sampleSize > 1600) {
                sampleSize *= 2;
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = sampleSize;
            Bitmap raw;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) {
                    return null;
                }
                raw = BitmapFactory.decodeStream(is, null, decodeOpts);
            }
            if (raw == null) {
                return null;
            }

            int orientation = ExifInterface.ORIENTATION_NORMAL;
            try (InputStream exifIn = getContentResolver().openInputStream(uri)) {
                if (exifIn != null) {
                    ExifInterface exif = new ExifInterface(exifIn);
                    orientation = exif.getAttributeInt(
                            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                    );
                }
            } catch (IOException ignored) {
            }

            Matrix rot = new Matrix();
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    rot.postRotate(90f);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    rot.postRotate(180f);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    rot.postRotate(270f);
                    break;
                default:
                    return raw;
            }
            Bitmap oriented = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), rot, true);
            if (oriented != raw && !raw.isRecycled()) {
                raw.recycle();
            }
            return oriented;
        } catch (IOException | SecurityException | OutOfMemoryError e) {
            return null;
        }
    }

    private void handleSaveClicked() {
        if (isBusy || loadedBitmap == null) {
            return;
        }
        setBusyState(true);

        final Bitmap croppedSquare = cropImageView.exportCroppedSquareBitmap(AVATAR_OUTPUT_SIZE_PX);
        if (croppedSquare == null) {
            setBusyState(false);
            Toast.makeText(this, R.string.avatar_invalid_image, Toast.LENGTH_SHORT).show();
            return;
        }

        decodeExecutor.execute(() -> {
            byte[] compressedBytes;
            try {
                compressedBytes = StorageHelper.compressSquareAvatarBitmap(croppedSquare, AVATAR_OUTPUT_SIZE_PX);
            } finally {
                if (!croppedSquare.isRecycled()) {
                    croppedSquare.recycle();
                }
            }

            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (compressedBytes == null) {
                    setBusyState(false);
                    Toast.makeText(this, R.string.avatar_too_large_after_compress, Toast.LENGTH_SHORT).show();
                    return;
                }
                uploadAndCommitAvatar(compressedBytes);
            });
        });
    }

    private void uploadAndCommitAvatar(byte[] compressedBytes) {
        final String ownerId = sessionHelper.getUserId();
        final String oldOwnedPath = StorageHelper.extractOwnedUserAvatarPath(ownerId, oldAvatarUrl);

        storageHelper.uploadUserAvatarBytes(
                sessionHelper,
                compressedBytes,
                "image/jpeg",
                "jpg",
                REQUEST_TAG,
                new StorageHelper.UploadCallback() {
                    @Override
                    public void onSuccess(String uploadedPath, String uploadedUrl) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        commitProfileAvatarUrl(uploadedPath, uploadedUrl, oldOwnedPath);
                    }

                    @Override
                    public void onUncertainError(String storagePath, String publicImageUrl, String errorMessage) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        setBusyState(false);
                        Toast.makeText(AvatarCropActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onSessionExpired(String errorMessage) {
                        if (!isFinishing() && !isDestroyed()) {
                            setBusyState(false);
                            Toast.makeText(AvatarCropActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                            finish();
                        }
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (!isFinishing() && !isDestroyed()) {
                            setBusyState(false);
                            Toast.makeText(AvatarCropActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                        }
                    }
                }
        );
    }

    private void commitProfileAvatarUrl(
            String newStoragePath,
            String newAvatarUrl,
            @Nullable String oldOwnedPath
    ) {
        profileDAO.updateMyAvatar(sessionHelper, newAvatarUrl, REQUEST_TAG, new ProfileDAO.UpdateAvatarCallback() {
            @Override
            public void onSuccess(User updatedUser, String message) {
                PicassoHelper.invalidateImage(AvatarCropActivity.this, oldAvatarUrl);
                PicassoHelper.invalidateImage(AvatarCropActivity.this, newAvatarUrl);

                // Chỉ xóa object cũ thuộc sở hữu SAU KHI database đã commit thành công avatar mới
                if (oldOwnedPath != null && !oldOwnedPath.equalsIgnoreCase(newStoragePath)) {
                    storageHelper.cleanupReplacedUserAvatar(
                            sessionHelper,
                            oldOwnedPath,
                            "AvatarOldCleanup",
                            new StorageHelper.DiscardCallback() {
                                @Override
                                public void onResult(boolean removed, boolean retainedReferenced, String msg) {
                                }

                                @Override
                                public void onError(String errMsg) {
                                }
                            }
                    );
                }

                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusyState(false);
                Toast.makeText(AvatarCropActivity.this, message, Toast.LENGTH_SHORT).show();
                Intent resultIntent = new Intent();
                resultIntent.putExtra(EXTRA_NEW_AVATAR_URL, newAvatarUrl);
                setResult(RESULT_OK, resultIntent);
                finish();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                // Dọn bản vừa upload dở nếu phiên hết hạn trước khi lưu vào profiles
                storageHelper.cleanupReplacedUserAvatar(
                        sessionHelper,
                        newStoragePath,
                        "AvatarRollbackCleanup",
                        new StorageHelper.DiscardCallback() {
                            @Override
                            public void onResult(boolean removed, boolean retainedReferenced, String msg) {
                            }

                            @Override
                            public void onError(String errMsg) {
                            }
                        }
                );
                if (!isFinishing() && !isDestroyed()) {
                    setBusyState(false);
                    Toast.makeText(AvatarCropActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                    finish();
                }
            }

            @Override
            public void onError(String errorMessage) {
                // RPC thất bại: giữ nguyên avatar cũ trên profiles và dọn ảnh mới upload dở
                storageHelper.cleanupReplacedUserAvatar(
                        sessionHelper,
                        newStoragePath,
                        "AvatarRollbackCleanup",
                        new StorageHelper.DiscardCallback() {
                            @Override
                            public void onResult(boolean removed, boolean retainedReferenced, String msg) {
                            }

                            @Override
                            public void onError(String errMsg) {
                            }
                        }
                );
                if (!isFinishing() && !isDestroyed()) {
                    setBusyState(false);
                    Toast.makeText(AvatarCropActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void setBusyState(boolean busy) {
        isBusy = busy;
        btnSave.setEnabled(!busy && loadedBitmap != null);
        btnCancel.setEnabled(!busy);
        layoutUploading.setVisibility(busy ? View.VISIBLE : View.GONE);
    }
}
