package com.miru.pet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class OverlayPetView extends View {
    interface MoveHost {
        int[] getOverlayPosition();
        void moveOverlayTo(int x, int y);
    }

    private static final int PET_WIDTH_DP = 160;
    private static final long AUTO_MIN_DELAY_MS = 900;
    private static final long AUTO_RANDOM_DELAY_MS = 2200;

    private static final Animation IDLE = new Animation(new int[][]{
            {0, 0, 280}, {0, 1, 110}, {0, 2, 110}, {0, 3, 140}, {0, 4, 140}, {0, 5, 320}
    });
    private static final Animation RUN_RIGHT = range(1, 8, 120, 220);
    private static final Animation RUN_LEFT = range(2, 8, 120, 220);
    private static final Animation WAVE = range(3, 4, 140, 280);
    private static final Animation JUMP = range(4, 5, 140, 280);
    private static final Animation FAILED = range(5, 8, 140, 240);
    private static final Animation WAIT = range(6, 6, 150, 260);
    private static final Animation RUN = range(7, 6, 120, 220);
    private static final Animation REVIEW = range(8, 6, 150, 280);

    private final MoveHost host;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();
    private final Random random = new Random();
    private final List<PetPackage> pets = new ArrayList<>();
    private PetSpriteSheet spritesheet;
    private Animation animation = IDLE;
    private long animationUntilMs = 0;
    private int frameIndex = 0;
    private long nextFrameAtMs = 0;
    private long nextAutoActionAtMs = 0;
    private float downRawX = 0;
    private float downRawY = 0;
    private int downWindowX = 0;
    private int downWindowY = 0;
    private boolean dragged = false;
    private int activePetIndex = 0;

    public OverlayPetView(Context context, MoveHost host) {
        super(context);
        this.host = host;
        setBackgroundColor(0x00000000);
        loadPetPackages();
        if (!pets.isEmpty()) {
            loadPet(0);
        } else {
            spritesheet = PetSpriteSheet.fromResource(context, getResources().getIdentifier("spritesheet", "drawable", context.getPackageName()));
        }
        bitmapPaint.setAntiAlias(true);
        bitmapPaint.setFilterBitmap(true);
        bitmapPaint.setDither(true);
    }

    int getDesiredWidth() {
        return Math.round(dp(PET_WIDTH_DP));
    }

    int getDesiredHeight() {
        return Math.round(dp(PET_WIDTH_DP) * 208f / 192f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        updateAutoAction();
        updateFrame();
        drawPet(canvas);
        postInvalidateOnAnimation();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                int[] pos = host.getOverlayPosition();
                downWindowX = pos[0];
                downWindowY = pos[1];
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                dragged = false;
                nextAutoActionAtMs = SystemClock.uptimeMillis() + 2500;
                return true;
            case MotionEvent.ACTION_MOVE:
                int dx = Math.round(event.getRawX() - downRawX);
                int dy = Math.round(event.getRawY() - downRawY);
                if (Math.abs(dx) > 4 || Math.abs(dy) > 4) {
                    dragged = true;
                }
                host.moveOverlayTo(downWindowX + dx, downWindowY + dy);
                return true;
            case MotionEvent.ACTION_UP:
                if (!dragged) {
                    triggerRandomManualAction();
                }
                return true;
            default:
                return true;
        }
    }

    private void drawPet(Canvas canvas) {
        if (spritesheet == null) {
            return;
        }
        Frame frame = animation.frames[frameIndex % animation.frames.length];
        dst.set(0, 0, getWidth(), getHeight());
        spritesheet.draw(canvas, frame.row, frame.col, dst, bitmapPaint);
    }

    private void updateFrame() {
        long now = SystemClock.uptimeMillis();
        if (animation != IDLE && animationUntilMs > 0 && now >= animationUntilMs) {
            setAnimation(IDLE, 0);
        }
        if (now >= nextFrameAtMs) {
            Frame frame = animation.frames[frameIndex % animation.frames.length];
            nextFrameAtMs = now + frame.durationMs;
            frameIndex = (frameIndex + 1) % animation.frames.length;
        }
    }

    private void updateAutoAction() {
        long now = SystemClock.uptimeMillis();
        if (now < nextAutoActionAtMs) {
            return;
        }
        int action = random.nextInt(11);
        if (action <= 2) {
            setAnimation(RUN_LEFT, 700);
        } else if (action <= 5) {
            setAnimation(RUN_RIGHT, 700);
        } else {
            triggerRandomManualAction();
        }
        nextAutoActionAtMs = now + AUTO_MIN_DELAY_MS + random.nextInt((int) AUTO_RANDOM_DELAY_MS);
    }

    private void triggerRandomManualAction() {
        switch (random.nextInt(8)) {
            case 0:
                nextPet();
                break;
            case 1:
                setAnimation(WAVE, 1400);
                break;
            case 2:
                setAnimation(JUMP, 1400);
                break;
            case 3:
                setAnimation(WAIT, 1800);
                break;
            case 4:
                setAnimation(RUN, 1800);
                break;
            case 5:
                setAnimation(FAILED, 1800);
                break;
            case 6:
                setAnimation(REVIEW, 1800);
                break;
            default:
                setAnimation(IDLE, 0);
                break;
        }
    }

    private void setAnimation(Animation next, long durationMs) {
        if (animation != next) {
            frameIndex = 0;
            nextFrameAtMs = 0;
        }
        animation = next;
        animationUntilMs = durationMs > 0 ? SystemClock.uptimeMillis() + durationMs : 0;
    }

    private void nextPet() {
        if (pets.size() <= 1) {
            return;
        }
        loadPet((activePetIndex + 1) % pets.size());
    }

    private void loadPetPackages() {
        try {
            String[] packageNames = getContext().getAssets().list("pets");
            if (packageNames == null) {
                return;
            }
            for (String packageName : packageNames) {
                String root = "pets/" + packageName;
                JSONObject data = new JSONObject(readAssetText(root + "/pet.json"));
                String spritesheetPath = data.optString("spritesheetPath", "spritesheet.webp");
                pets.add(new PetPackage(root + "/" + spritesheetPath));
            }
        } catch (Exception ignored) {
            pets.clear();
        }
    }

    private void loadPet(int index) {
        if (index < 0 || index >= pets.size()) {
            return;
        }
        try {
            PetSpriteSheet next = PetSpriteSheet.fromAsset(getContext(), pets.get(index).spritesheetAssetPath);
            if (next != null) {
                spritesheet = next;
                activePetIndex = index;
                frameIndex = 0;
                nextFrameAtMs = 0;
                setAnimation(IDLE, 0);
            }
        } catch (Exception ignored) {
        }
    }

    private String readAssetText(String path) throws Exception {
        try (InputStream input = getContext().getAssets().open(path)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private static Animation range(int row, int count, int durationMs, int lastDurationMs) {
        int[][] frames = new int[count][3];
        for (int col = 0; col < count; col++) {
            frames[col][0] = row;
            frames[col][1] = col;
            frames[col][2] = col == count - 1 ? lastDurationMs : durationMs;
        }
        return new Animation(frames);
    }

    private static final class Animation {
        final Frame[] frames;

        Animation(int[][] data) {
            frames = new Frame[data.length];
            for (int i = 0; i < data.length; i++) {
                frames[i] = new Frame(data[i][0], data[i][1], data[i][2]);
            }
        }
    }

    private static final class Frame {
        final int row;
        final int col;
        final int durationMs;

        Frame(int row, int col, int durationMs) {
            this.row = row;
            this.col = col;
            this.durationMs = durationMs;
        }
    }

    private static final class PetPackage {
        final String spritesheetAssetPath;

        PetPackage(String spritesheetAssetPath) {
            this.spritesheetAssetPath = spritesheetAssetPath;
        }
    }
}
