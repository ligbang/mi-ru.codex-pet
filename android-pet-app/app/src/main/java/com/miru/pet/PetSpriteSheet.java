package com.miru.pet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.InputStream;

final class PetSpriteSheet {
    private static final int COLS = 8;
    private static final int ROWS = 9;

    private final Bitmap[][] frames = new Bitmap[ROWS][COLS];

    private PetSpriteSheet(Bitmap sheet) {
        sheet.setHasAlpha(true);
        int frameWidth = sheet.getWidth() / COLS;
        int frameHeight = sheet.getHeight() / ROWS;
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                Bitmap frame = Bitmap.createBitmap(
                        sheet,
                        col * frameWidth,
                        row * frameHeight,
                        frameWidth,
                        frameHeight
                );
                frame.setHasAlpha(true);
                frame.prepareToDraw();
                frames[row][col] = frame;
            }
        }
    }

    static PetSpriteSheet fromAsset(Context context, String path) throws Exception {
        try (InputStream input = context.getAssets().open(path)) {
            Bitmap bitmap = BitmapFactory.decodeStream(input, null, decodeOptions());
            return bitmap == null ? null : new PetSpriteSheet(bitmap);
        }
    }

    static PetSpriteSheet fromResource(Context context, int resourceId) {
        Bitmap bitmap = BitmapFactory.decodeResource(context.getResources(), resourceId, decodeOptions());
        return bitmap == null ? null : new PetSpriteSheet(bitmap);
    }

    void draw(Canvas canvas, int row, int col, RectF dst, Paint paint) {
        if (row < 0 || row >= ROWS || col < 0 || col >= COLS) {
            return;
        }
        canvas.drawBitmap(frames[row][col], null, dst, paint);
    }

    private static BitmapFactory.Options decodeOptions() {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inDither = true;
        options.inScaled = false;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.KITKAT) {
            options.inPremultiplied = true;
        }
        return options;
    }
}
