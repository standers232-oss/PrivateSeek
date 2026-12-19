package privateseek;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.Toast;

/**
 * One-time welcome modal shown after a fresh install: the app behind it is
 * softly blurred and dimmed, and a calm rounded window invites the user to the
 * Telegram channel. Deliberately plain: no moving glows, sparks or sheen.
 */
public final class WelcomeDialog {
    private static final String TAG = "privateseek";
    private static final String CHANNEL_HANDLE = "@PrivateSeek_Mode";
    private static final String CHANNEL_URL = "https://t.me/PrivateSeek_Mode";
    private static final String WELCOME_TAG = "privateseek.welcome";
    private static boolean shownThisProcess;

    private WelcomeDialog() {
    }

    public static void maybeShow(final Activity activity) {
        if (activity == null || shownThisProcess) return;
        try {
            if (activity.isFinishing()) return;
            if (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed()) return;
            if (PromptStore.isWelcomeSeen(activity)) return;
            final ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null || decor.getWidth() <= 0 || decor.getHeight() <= 0) return;
            shownThisProcess = true;
            PromptStore.markWelcomeSeen(activity);
            Bitmap backdrop = captureBackdrop(decor);
            ThemeEngine.ThemeSpec spec = ThemeEngine.getSpec(ThemeEngine.getThemeId(activity));
            WelcomeView view = new WelcomeView(activity, backdrop, spec);
            view.setTag(WELCOME_TAG);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            decor.addView(view, lp);
            view.start();
        } catch (Throwable t) {
            Log.w(TAG, "welcome dialog failed", t);
        }
    }

    /** Grabs a small snapshot of the screen and box-blurs it; upscaling softens it further. */
    private static Bitmap captureBackdrop(View decor) {
        try {
            int w = decor.getWidth();
            int h = decor.getHeight();
            if (w <= 0 || h <= 0) return null;
            int bw = Math.max(24, Math.min(150, Math.round(w / 11f)));
            int bh = Math.max(24, Math.min(280, Math.round(h / 11f)));
            Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.scale(bw / (float) w, bh / (float) h);
            decor.draw(c);
            int pixel = bmp.getPixel(bw / 2, bh / 2);
            if ((pixel >>> 24) == 0) {
                bmp.recycle();
                return null;
            }
            blurSmall(bmp, 3);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Cheap separable box blur on a tiny bitmap; three passes approximate a gaussian. */
    private static void blurSmall(Bitmap bmp, int radius) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int[] src = new int[w * h];
        int[] dst = new int[w * h];
        bmp.getPixels(src, 0, w, 0, 0, w, h);
        int span = radius * 2 + 1;
        for (int pass = 0; pass < 3; pass++) {
            // horizontal: src -> dst
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int a = 0, r = 0, g = 0, b = 0;
                    for (int k = -radius; k <= radius; k++) {
                        int xx = x + k;
                        if (xx < 0) xx = 0;
                        if (xx >= w) xx = w - 1;
                        int col = src[row + xx];
                        a += (col >>> 24);
                        r += (col >> 16) & 0xFF;
                        g += (col >> 8) & 0xFF;
                        b += col & 0xFF;
                    }
                    dst[row + x] = ((a / span) << 24) | ((r / span) << 16)
                            | ((g / span) << 8) | (b / span);
                }
            }
            // vertical: dst -> src
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int a = 0, r = 0, g = 0, b = 0;
                    for (int k = -radius; k <= radius; k++) {
                        int yy = y + k;
                        if (yy < 0) yy = 0;
                        if (yy >= h) yy = h - 1;
                        int col = dst[yy * w + x];
                        a += (col >>> 24);
                        r += (col >> 16) & 0xFF;
                        g += (col >> 8) & 0xFF;
                        b += col & 0xFF;
                    }
                    src[y * w + x] = ((a / span) << 24) | ((r / span) << 16)
                            | ((g / span) << 8) | (b / span);
                }
            }
        }
        bmp.setPixels(src, 0, w, 0, 0, w, h);
    }

    private static final class WelcomeView extends View {
        private static final int HIT_NONE = 0;
        private static final int HIT_PRIMARY = 1;
        private static final int HIT_LATER = 2;
        private static final int HIT_CLOSE = 3;
        private static final int HIT_OUTSIDE = 4;
        private static final int HIT_INSIDE = 5;

        private final float d;
        private final Bitmap backdrop;
        private final boolean dark;
        private final boolean animEnabled;
        private final Interpolator decelerate = new DecelerateInterpolator(1.8f);

        private final int cBg;
        private final int cCard;
        private final int cCardBorder;
        private final int cText;
        private final int cMuted;
        private final int cPrimary;
        private final int cOnPrimary;
        private final int cTonal;
        private final int cTonalText;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Path cardPath = new Path();
        private final Path handlePath = new Path();
        private final Path primaryPath = new Path();
        private final Path glyphPath = new Path();
        private final RectF primary = new RectF();
        private final RectF later = new RectF();
        private final RectF close = new RectF();
        private final RectF handle = new RectF();
        private final RectF cardRect = new RectF();

        private float cardL, cardT, cardR, cardB;
        private float badgeCx, badgeCy, badgeR;
        private float titleY, sub1Y, sub2Y, overlineY;
        private Paint.FontMetrics fm;

        private long startMs;
        private long primaryPressAt = -10000L;
        private boolean introRunning;
        private boolean dismissing;
        private boolean removed;
        private int pressedHit = HIT_NONE;
        private float downX, downY;
        private long downAt;

        private final Runnable removeRunnable = new Runnable() {
            @Override
            public void run() {
                removeNow();
            }
        };

        private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
            @Override
            public void doFrame(long frameTimeNanos) {
                if (!introRunning || dismissing) return;
                invalidate();
                if (SystemClock.uptimeMillis() - startMs < 420L) {
                    Choreographer.getInstance().postFrameCallback(this);
                } else {
                    introRunning = false;
                }
            }
        };

        WelcomeView(Context context, Bitmap backdrop, ThemeEngine.ThemeSpec spec) {
            super(context);
            this.backdrop = backdrop;
            this.dark = spec.dark;
            d = context.getResources().getDisplayMetrics().density;
            boolean anim = true;
            try {
                anim = Settings.Global.getFloat(context.getContentResolver(),
                        Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0.05f;
            } catch (Throwable ignored) {
            }
            animEnabled = anim;

            int textCol = dark ? 0xFFF2F4F8 : 0xFF15171C;
            cBg = spec.bg;
            cCard = dark ? 0xF21A1E28 : 0xF7FFFFFF;
            cCardBorder = dark ? 0x24FFFFFF : 0x16000000;
            cText = textCol;
            cMuted = ThemeEngine.blend(textCol, spec.bg, 0.42f);
            cPrimary = spec.primary;
            cOnPrimary = ThemeEngine.onColor(spec.primary);
            cTonal = ThemeEngine.withAlpha(spec.primary, dark ? 0x26 : 0x1C);
            cTonalText = dark ? ThemeEngine.blend(spec.primary, 0xFFFFFFFF, 0.35f)
                    : ThemeEngine.blend(spec.primary, 0xFF000000, 0.18f);

            shadow.setColor(0x00000000);
            try {
                shadow.setMaskFilter(new BlurMaskFilter(18f * d, BlurMaskFilter.Blur.NORMAL));
            } catch (Throwable ignored) {
            }
            setClickable(true);
            setFocusable(true);
            setFocusableInTouchMode(true);
            setContentDescription("Подпишитесь на Telegram-канал " + CHANNEL_HANDLE);
            text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        }

        void start() {
            startMs = SystemClock.uptimeMillis();
            introRunning = animEnabled;
            if (animEnabled) Choreographer.getInstance().postFrameCallback(frame);
            invalidate();
            try {
                requestFocus();
            } catch (Throwable ignored) {
            }
        }

        private void dismiss() {
            if (dismissing || removed) return;
            dismissing = true;
            introRunning = false;
            Choreographer.getInstance().removeFrameCallback(frame);
            removeCallbacks(removeRunnable);
            if (!animEnabled) {
                removeNow();
                return;
            }
            try {
                animate().alpha(0f).scaleX(0.985f).scaleY(0.985f)
                        .setDuration(170L)
                        .setInterpolator(decelerate)
                        .withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                removeNow();
                            }
                        }).start();
            } catch (Throwable ignored) {
            }
            postDelayed(removeRunnable, 380L);
        }

        private void removeNow() {
            if (removed) return;
            removed = true;
            introRunning = false;
            Choreographer.getInstance().removeFrameCallback(frame);
            removeCallbacks(removeRunnable);
            try {
                ViewGroup parent = (ViewGroup) getParent();
                if (parent != null) parent.removeView(this);
            } catch (Throwable ignored) {
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            introRunning = false;
            Choreographer.getInstance().removeFrameCallback(frame);
            removeCallbacks(removeRunnable);
            super.onDetachedFromWindow();
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    dismiss();
                }
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        private int statusInset() {
            try {
                WindowInsets wi = getRootWindowInsets();
                if (wi != null) {
                    if (Build.VERSION.SDK_INT >= 30) {
                        return wi.getInsets(WindowInsets.Type.statusBars()
                                | WindowInsets.Type.displayCutout()).top;
                    }
                    return wi.getSystemWindowInsetTop();
                }
            } catch (Throwable ignored) {
            }
            return Math.round(28f * d);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0 && h > 0) layoutGeometry(w, h);
        }

        private void layoutGeometry(int w, int h) {
            float inset = statusInset();
            float cardH = 396f * d;
            float cw = Math.min(w - 44f * d, 344f * d);
            float left = (w - cw) / 2f;
            float top = (h - cardH) / 2f;
            float minTop = inset + 10f * d;
            float maxTop = h - cardH - 12f * d;
            if (top < minTop) top = minTop;
            if (maxTop >= minTop && top > maxTop) top = maxTop;
            cardL = left;
            cardT = top;
            cardR = left + cw;
            cardB = top + cardH;
            cardRect.set(cardL, cardT, cardR, cardB);

            badgeCx = w / 2f;
            badgeCy = cardT + 64f * d;
            badgeR = 26f * d;
            overlineY = cardT + 118f * d;
            titleY = cardT + 155f * d;
            sub1Y = cardT + 252f * d;
            sub2Y = cardT + 274f * d;

            text.setTextSize(15.5f * d);
            text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            float handleW = Math.max(176f * d, text.measureText(CHANNEL_HANDLE) + 40f * d);
            handle.set(w / 2f - handleW / 2f, cardT + 176f * d,
                    w / 2f + handleW / 2f, cardT + 214f * d);

            primary.set(cardL + 22f * d, cardT + 294f * d,
                    cardR - 22f * d, cardT + 346f * d);
            later.set(w / 2f - 78f * d, cardT + 350f * d,
                    w / 2f + 78f * d, cardT + 384f * d);
            close.set(cardR - 46f * d, cardT + 6f * d,
                    cardR - 6f * d, cardT + 46f * d);

            cardPath.reset();
            cardPath.addRoundRect(cardL, cardT, cardR, cardB, 28f * d, 28f * d, Path.Direction.CW);
            handlePath.reset();
            handlePath.addRoundRect(handle.left, handle.top, handle.right, handle.bottom,
                    handle.height() / 2f, handle.height() / 2f, Path.Direction.CW);
            primaryPath.reset();
            primaryPath.addRoundRect(primary.left, primary.top, primary.right, primary.bottom,
                    primary.height() / 2f, primary.height() / 2f, Path.Direction.CW);

            // Telegram paper plane glyph in a 24-unit box centred on the origin.
            float u = badgeR * 1.24f / 21f;
            float ox = 12.5f;
            float oy = 12f;
            glyphPath.reset();
            glyphPath.moveTo((2f - ox) * u, (21f - oy) * u);
            glyphPath.lineTo((23f - ox) * u, (12f - oy) * u);
            glyphPath.lineTo((2f - ox) * u, (3f - oy) * u);
            glyphPath.lineTo((2f - ox) * u, (10f - oy) * u);
            glyphPath.lineTo((17f - ox) * u, (12f - oy) * u);
            glyphPath.lineTo((2f - ox) * u, (14f - oy) * u);
            glyphPath.close();

            text.setTextSize(24f * d);
            text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            fm = text.getFontMetrics();
        }

        private float clamp01(float v) {
            return v < 0f ? 0f : (v > 1f ? 1f : v);
        }

        private float smooth(float v) {
            v = clamp01(v);
            return v * v * (3f - 2f * v);
        }

        private int hitTest(float x, float y) {
            if (primary.contains(x, y)) return HIT_PRIMARY;
            if (later.contains(x, y)) return HIT_LATER;
            if (close.contains(x, y)) return HIT_CLOSE;
            if (!cardRect.contains(x, y)) return HIT_OUTSIDE;
            return HIT_INSIDE;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (dismissing) return true;
            float x = e.getX();
            float y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x;
                    downY = y;
                    downAt = SystemClock.uptimeMillis();
                    pressedHit = hitTest(x, y);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (pressedHit != HIT_NONE
                            && (Math.abs(x - downX) > 14f * d || Math.abs(y - downY) > 14f * d)) {
                        pressedHit = HIT_NONE;
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    pressedHit = HIT_NONE;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    int hit = hitTest(x, y);
                    int was = pressedHit;
                    pressedHit = HIT_NONE;
                    if (was != HIT_NONE && hit == was
                            && SystemClock.uptimeMillis() - downAt < 8000L) {
                        performClick();
                        handleTap(was);
                    }
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }

        private void handleTap(int hit) {
            if (hit == HIT_PRIMARY) {
                primaryPressAt = SystemClock.uptimeMillis();
                try {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                } catch (Throwable ignored) {
                }
                openChannel();
                dismiss();
            } else if (hit == HIT_LATER || hit == HIT_CLOSE) {
                try {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                } catch (Throwable ignored) {
                }
                dismiss();
            } else if (hit == HIT_OUTSIDE) {
                dismiss();
            }
        }

        private void openChannel() {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(CHANNEL_URL));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(intent);
            } catch (Throwable t) {
                try {
                    Toast.makeText(getContext(), CHANNEL_HANDLE, Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0 || fm == null) return;
            long now = SystemClock.uptimeMillis();
            float ms = animEnabled ? (now - startMs) : 2000f;

            // 1. Blurred backdrop + calm dim layer (fades in gently).
            float bgA = animEnabled ? smooth(clamp01(ms / 180f)) : 1f;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(cBg);
            paint.setAlpha(255);
            canvas.drawRect(0f, 0f, w, h, paint);

            if (backdrop != null) {
                float bw = backdrop.getWidth();
                float bh = backdrop.getHeight();
                float sc = Math.max(w / bw, h / bh);
                float dw = bw * sc;
                float dh = bh * sc;
                float l = (w - dw) / 2f;
                float tp = (h - dh) / 2f;
                paint.setFilterBitmap(true);
                paint.setAlpha((int) (255 * bgA));
                canvas.drawBitmap(backdrop, null, new RectF(l, tp, l + dw, tp + dh), paint);
                paint.setFilterBitmap(false);
            }
            paint.setColor(dark ? 0xFF05070C : 0xFF0B0E14);
            paint.setAlpha((int) (255 * (dark ? 0.44f : 0.30f) * bgA));
            canvas.drawRect(0f, 0f, w, h, paint);

            // 2. Card: single fade + tiny lift, no overshoot.
            float cardP = animEnabled ? decelerate.getInterpolation(clamp01((ms - 40f) / 250f)) : 1f;
            float cardA = animEnabled ? smooth(clamp01((ms - 30f) / 180f)) : 1f;
            if (cardA <= 0.001f) return;
            float cx = (cardL + cardR) / 2f;
            float cy = (cardT + cardB) / 2f;
            float cardScale = 0.965f + 0.035f * cardP;
            float cardDy = (1f - cardP) * 12f * d;

            canvas.save();
            canvas.translate(cx, cy + cardDy);
            canvas.scale(cardScale, cardScale);
            canvas.translate(-cx, -cy);

            // soft plain shadow underneath
            shadow.setStyle(Paint.Style.FILL);
            shadow.setColor(dark ? 0x99000000 : 0x40000000);
            shadow.setAlpha((int) ((dark ? 0x99 : 0x40) * cardA));
            canvas.save();
            canvas.translate(0f, 10f * d);
            canvas.drawPath(cardPath, shadow);
            canvas.restore();

            // card body
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(cCard);
            paint.setAlpha((int) (0xF2 * cardA));
            canvas.drawPath(cardPath, paint);

            // border
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(1f * d);
            stroke.setShader(null);
            stroke.setColor(cCardBorder);
            stroke.setAlpha((int) (0x24 * cardA));
            canvas.drawPath(cardPath, stroke);

            drawBadge(canvas, cardA);
            drawTexts(canvas, cardA);
            drawButtons(canvas, now, cardA);

            canvas.restore();
        }

        private void drawBadge(Canvas canvas, float cardA) {
            float r = badgeR;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(cPrimary);
            paint.setAlpha((int) (255 * cardA));
            canvas.drawCircle(badgeCx, badgeCy, r, paint);

            canvas.save();
            canvas.translate(badgeCx, badgeCy);
            paint.setColor(cOnPrimary);
            paint.setAlpha((int) (255 * cardA));
            canvas.drawPath(glyphPath, paint);
            canvas.restore();
        }

        private void drawTexts(Canvas canvas, float cardA) {
            float cx = (cardL + cardR) / 2f;
            text.setTextAlign(Paint.Align.CENTER);

            // quiet overline
            text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            text.setTextSize(10.5f * d);
            text.setLetterSpacing(0.22f);
            text.setColor(cTonalText);
            text.setAlpha((int) (210 * cardA));
            canvas.drawText("PRIVATESEEK", cx, overlineY, text);
            text.setLetterSpacing(0f);

            // title
            text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            text.setTextSize(24f * d);
            text.setColor(cText);
            text.setAlpha((int) (255 * cardA));
            canvas.drawText("Telegram-канал", cx, titleY, text);

            // handle pill (flat tonal fill, no shimmer)
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(cTonal);
            paint.setAlpha((int) ((dark ? 0x26 : 0x1C) * cardA));
            canvas.drawPath(handlePath, paint);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(1f * d);
            stroke.setColor(cPrimary);
            stroke.setAlpha((int) ((dark ? 0x3A : 0x30) * cardA));
            canvas.drawPath(handlePath, stroke);

            text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            text.setTextSize(15.5f * d);
            text.setColor(cTonalText);
            text.setAlpha((int) (255 * cardA));
            float hcy = handle.centerY();
            float hBase = hcy - (text.ascent() + text.descent()) / 2f;
            canvas.drawText(CHANNEL_HANDLE, cx, hBase, text);

            // subtitle
            text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            text.setTextSize(13.2f * d);
            text.setColor(cMuted);
            text.setAlpha((int) (255 * cardA));
            canvas.drawText("Обновления, новые функции и новости", cx, sub1Y, text);
            canvas.drawText("мода — первыми в канале.", cx, sub2Y, text);
        }

        private void drawButtons(Canvas canvas, long now, float cardA) {
            float cx = (cardL + cardR) / 2f;

            // primary pill button (flat fill)
            float press = 1f;
            long dt = now - primaryPressAt;
            if (dt >= 0 && dt < 150L) {
                press = 1f - 0.025f * (float) Math.sin(Math.PI * (dt / 150f));
            }
            float scale = (pressedHit == HIT_PRIMARY ? 0.97f : 1f) * press;
            float pcx = primary.centerX();
            float pcy = primary.centerY();
            canvas.save();
            canvas.translate(pcx, pcy);
            canvas.scale(scale, scale);
            canvas.translate(-pcx, -pcy);

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(cPrimary);
            paint.setAlpha((int) (255 * cardA));
            canvas.drawPath(primaryPath, paint);

            text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            text.setTextSize(16f * d);
            text.setLetterSpacing(0f);
            text.setColor(cOnPrimary);
            text.setAlpha((int) (255 * cardA));
            text.setTextAlign(Paint.Align.CENTER);
            float base = pcy - (text.ascent() + text.descent()) / 2f;
            canvas.drawText("Подписаться", pcx, base, text);
            canvas.restore();

            // secondary text button
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            text.setTextSize(14.5f * d);
            text.setTextAlign(Paint.Align.CENTER);
            text.setLetterSpacing(0f);
            text.setColor(cMuted);
            text.setAlpha((int) ((pressedHit == HIT_LATER ? 255 : 215) * cardA));
            float lcy = later.centerY();
            float lbase = lcy - (text.ascent() + text.descent()) / 2f;
            canvas.drawText("Позже", cx, lbase, text);

            // close X
            float ccx = (close.left + close.right) / 2f;
            float ccy = (close.top + close.bottom) / 2f;
            float r = 14f * d;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(cText);
            paint.setAlpha((int) ((pressedHit == HIT_CLOSE ? 0x26 : 0x0D) * cardA));
            canvas.drawCircle(ccx, ccy, r, paint);
            float q = 4.6f * d;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeWidth(1.8f * d);
            stroke.setColor(cText);
            stroke.setAlpha((int) (205 * cardA));
            canvas.drawLine(ccx - q, ccy - q, ccx + q, ccy + q, stroke);
            canvas.drawLine(ccx + q, ccy - q, ccx - q, ccy + q, stroke);

            paint.setAlpha(255);
            stroke.setAlpha(255);
            text.setAlpha(255);
        }
    }
}
