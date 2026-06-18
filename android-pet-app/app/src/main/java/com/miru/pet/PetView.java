package com.miru.pet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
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

public class PetView extends View {
    private static final int MOVE_STEP_DP = 48;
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

    private PetSpriteSheet spritesheet;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint buttonPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final RectF[] buttons = new RectF[10];
    private final String[] labels = {"Pet", "Left", "Right", "Idle", "Wave", "Jump", "Wait", "Run", "Fail", "Review"};
    private final Random random = new Random();
    private final List<PetPackage> pets = new ArrayList<>();

    private Animation animation = IDLE;
    private long animationUntilMs = 0;
    private int frameIndex = 0;
    private long nextFrameAtMs = 0;
    private long nextAutoActionAtMs = 0;
    private float petX = 0;
    private float petY = 0;
    private float petWidth = 0;
    private float petHeight = 0;
    private float dragOffsetX = 0;
    private float dragOffsetY = 0;
    private boolean draggingPet = false;
    private int activePetIndex = 0;

    public PetView(Context context) {
        super(context);
        loadPetPackages();
        if (pets.isEmpty()) {
            spritesheet = PetSpriteSheet.fromResource(context, getResources().getIdentifier("spritesheet", "drawable", context.getPackageName()));
        } else {
            loadPet(0);
        }
        bitmapPaint.setAntiAlias(true);
        bitmapPaint.setFilterBitmap(true);
        bitmapPaint.setDither(true);
        setBackgroundColor(Color.rgb(17, 19, 24));
        panelPaint.setColor(Color.rgb(30, 33, 40));
        buttonPaint.setColor(Color.rgb(61, 89, 180));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(13));
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        petWidth = Math.min(dp(224), width * 0.5f);
        petHeight = petWidth * 208f / 192f;
        if (petX == 0 && petY == 0) {
            petX = (width - petWidth) / 2f;
            petY = height * 0.22f;
        }
        layoutButtons(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        updateAutoAction();
        updateFrame();
        drawPet(canvas);
        drawControls(canvas);
        postInvalidateOnAnimation();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();

        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            int button = hitButton(x, y);
            if (button >= 0) {
                trigger(button);
                return true;
            }

            if (dst.contains(x, y)) {
                draggingPet = true;
                dragOffsetX = x - petX;
                dragOffsetY = y - petY;
                return true;
            }
        }

        if (event.getActionMasked() == MotionEvent.ACTION_MOVE && draggingPet) {
            petX = clamp(x - dragOffsetX, 0, getWidth() - petWidth);
            petY = clamp(y - dragOffsetY, 0, getHeight() - petHeight - dp(180));
            return true;
        }

        if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            draggingPet = false;
            return true;
        }

        return true;
    }

    private void drawPet(Canvas canvas) {
        if (spritesheet == null) {
            return;
        }
        Frame frame = animation.frames[frameIndex % animation.frames.length];
        dst.set(petX, petY, petX + petWidth, petY + petHeight);
        spritesheet.draw(canvas, frame.row, frame.col, dst, bitmapPaint);
    }

    private void drawControls(Canvas canvas) {
        float top = getHeight() - dp(172);
        canvas.drawRoundRect(dp(12), top, getWidth() - dp(12), getHeight() - dp(12), dp(14), dp(14), panelPaint);
        Paint.FontMetrics metrics = textPaint.getFontMetrics();
        float textOffset = -(metrics.ascent + metrics.descent) / 2f;
        for (int i = 0; i < buttons.length; i++) {
            RectF rect = buttons[i];
            canvas.drawRoundRect(rect, dp(10), dp(10), buttonPaint);
            String label = i == 0 && !pets.isEmpty() ? shortPetName(pets.get(activePetIndex).displayName) : labels[i];
            canvas.drawText(label, rect.centerX(), rect.centerY() + textOffset, textPaint);
        }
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
        if (draggingPet || now < nextAutoActionAtMs) {
            return;
        }

        int action = random.nextInt(12);
        if (action <= 2) {
            move(-MOVE_STEP_DP);
        } else if (action <= 5) {
            move(MOVE_STEP_DP);
        } else {
            trigger(3 + random.nextInt(7));
        }

        nextAutoActionAtMs = now + AUTO_MIN_DELAY_MS + random.nextInt((int) AUTO_RANDOM_DELAY_MS);
    }

    private void trigger(int button) {
        nextAutoActionAtMs = SystemClock.uptimeMillis() + 2200;
        switch (button) {
            case 0:
                nextPet();
                break;
            case 1:
                move(-MOVE_STEP_DP);
                break;
            case 2:
                move(MOVE_STEP_DP);
                break;
            case 3:
                setAnimation(IDLE, 0);
                break;
            case 4:
                setAnimation(WAVE, 1400);
                break;
            case 5:
                setAnimation(JUMP, 1400);
                break;
            case 6:
                setAnimation(WAIT, 1800);
                break;
            case 7:
                setAnimation(RUN, 1800);
                break;
            case 8:
                setAnimation(FAILED, 1800);
                break;
            case 9:
                setAnimation(REVIEW, 1800);
                break;
            default:
                break;
        }
    }

    private void move(int stepDp) {
        petX = clamp(petX + dp(stepDp), 0, getWidth() - petWidth);
        setAnimation(stepDp >= 0 ? RUN_RIGHT : RUN_LEFT, 700);
    }

    private void setAnimation(Animation next, long durationMs) {
        if (animation != next) {
            frameIndex = 0;
            nextFrameAtMs = 0;
        }
        animation = next;
        animationUntilMs = durationMs > 0 ? SystemClock.uptimeMillis() + durationMs : 0;
    }

    private int hitButton(float x, float y) {
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i].contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private void layoutButtons(int width, int height) {
        float margin = dp(18);
        float gap = dp(8);
        float buttonHeight = dp(32);
        float panelTop = height - dp(160);
        float buttonWidth = (width - margin * 2 - gap * 2) / 3f;
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 3; col++) {
                int index = row * 3 + col;
                if (index >= buttons.length) {
                    continue;
                }
                float left = margin + col * (buttonWidth + gap);
                float top = panelTop + row * (buttonHeight + gap);
                buttons[index] = new RectF(left, top, left + buttonWidth, top + buttonHeight);
            }
        }
    }

    private void loadPetPackages() {
        try {
            String[] packageNames = getContext().getAssets().list("pets");
            if (packageNames == null) {
                return;
            }
            for (String packageName : packageNames) {
                String root = "pets/" + packageName;
                String json = readAssetText(root + "/pet.json");
                JSONObject data = new JSONObject(json);
                String spritesheetPath = data.optString("spritesheetPath", "spritesheet.webp");
                String displayName = data.optString("displayName", packageName);
                pets.add(new PetPackage(packageName, displayName, root + "/" + spritesheetPath));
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

    private void nextPet() {
        if (pets.size() <= 1) {
            return;
        }
        loadPet((activePetIndex + 1) % pets.size());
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

    private String shortPetName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "Pet";
        }
        String trimmed = name.trim();
        return trimmed.length() > 8 ? trimmed.substring(0, 8) : trimmed;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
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
        final String key;
        final String displayName;
        final String spritesheetAssetPath;

        PetPackage(String key, String displayName, String spritesheetAssetPath) {
            this.key = key;
            this.displayName = displayName;
            this.spritesheetAssetPath = spritesheetAssetPath;
        }
    }
}
