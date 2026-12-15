package com.auramusic.wiki.classic;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.navigationevent.NavigationEventDispatcherOwner;

import com.auramusic.wiki.classic.coui.CouiCoverCropHelper;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

import kotlin.Unit;

/** 封面裁剪页：返回裁剪后的本地文件路径（双 UI 共用同一裁剪与导出算法）。 */
public class CoverCropActivity extends BaseActivity {

    public static final String EXTRA_SOURCE = "source_uri";
    public static final String EXTRA_RESULT = "result_path";
    private static final int OUTPUT_SIZE = 1024;

    private SquareCropView cropView;
    private Uri source;
    @Nullable
    private NavigationEventDispatcherOwner couiNavEvents;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String raw = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_SOURCE);
        if (raw == null) {
            finish();
            return;
        }
        source = Uri.parse(raw);

        if (AppearanceManager.isCoui(this)) {
            Bitmap bitmap = decodeSourceBitmap();
            if (bitmap == null) {
                Feedback.show(this, getString(R.string.au_cover_pick_failed));
                finish();
                return;
            }
            couiNavEvents = CouiCoverCropHelper.install(
                    this,
                    bitmap,
                    view -> {
                        cropView = view;
                        return Unit.INSTANCE;
                    },
                    () -> {
                        export();
                        return Unit.INSTANCE;
                    },
                    () -> {
                        finish();
                        return Unit.INSTANCE;
                    }
            );
            return;
        }

        setContentView(R.layout.activity_cover_crop);
        bindToolbar(R.string.crop_title);
        cropView = findViewById(R.id.crop_view);
        MaterialButton done = findViewById(R.id.btn_crop_done);

        Bitmap bitmap = decodeSourceBitmap();
        if (bitmap == null) {
            Feedback.show(this, getString(R.string.au_cover_pick_failed));
            finish();
            return;
        }
        cropView.setBitmap(bitmap);
        done.setOnClickListener(v -> export());
    }

    @Override
    protected void onDestroy() {
        if (couiNavEvents != null) {
            couiNavEvents.getNavigationEventDispatcher().dispose();
            couiNavEvents = null;
        }
        super.onDestroy();
    }

    @Nullable
    private Bitmap decodeSourceBitmap() {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(source)) {
                BitmapFactory.decodeStream(in, null, options);
            }
            int sample = 1;
            while (options.outWidth / sample > 2048 || options.outHeight / sample > 2048) {
                sample *= 2;
            }
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            try (InputStream in = getContentResolver().openInputStream(source)) {
                return BitmapFactory.decodeStream(in, null, options);
            }
        } catch (Exception e) {
            return null;
        }
    }

    private void export() {
        if (cropView == null || !cropView.hasBitmap()) {
            finish();
            return;
        }
        try {
            Bitmap cropped = cropView.export(OUTPUT_SIZE);
            File out = new File(getCacheDir(), "cover-square-" + System.currentTimeMillis() + ".jpg");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                cropped.compress(Bitmap.CompressFormat.JPEG, 92, fos);
            }
            cropped.recycle();
            Intent data = new Intent();
            data.putExtra(EXTRA_RESULT, out.getAbsolutePath());
            setResult(RESULT_OK, data);
            finish();
        } catch (Exception e) {
            Feedback.show(this, getString(R.string.au_cover_pick_failed));
        }
    }
}
