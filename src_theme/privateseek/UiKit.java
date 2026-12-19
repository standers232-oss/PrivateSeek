package privateseek;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;

/**
 * Small native design kit shared by the privateseek screens:
 * springy interpolators, press feedback and the animated ambient backdrop that
 * makes the translucent Compose surfaces read as frosted glass.
 */
public final class UiKit {
    private UiKit() {
    }

    /** Critically-underdamped spring curve: 1 -> slight overshoot -> settles at 1. */
    public static final class SpringInterpolator implements Interpolator {
        private final float k;
        private final float w;

        public SpringInterpolator(float damping, float frequency) {
            this.k = damping;
            this.w = frequency;
        }

        @Override
        public float getInterpolation(float t) {
            if (t <= 0f) return 0f;
            if (t >= 1f) return 1f;
            double e = Math.exp(-k * t);
            double value = 1.0 - e * (Math.cos(w * t) + (k / w) * Math.sin(w * t));
            return (float) value;
        }
    }

    public static final Interpolator SPRING_FAST = new SpringInterpolator(6.5f, 11.5f);
    public static final Interpolator SPRING_SOFT = new SpringInterpolator(6.0f, 9.5f);
    public static final Interpolator EMPHASIZED = new DecelerateInterpolator(2.2f);

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable roundRect(int fill, int stroke, int strokePx, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(radiusPx);
        gd.setColor(fill);
        if (strokePx > 0) gd.setStroke(strokePx, stroke);
        return gd;
    }

    /** Spring press scale for any clickable view (does not steal the click). */
    public static void attachPress(final View v, final float pressedScale) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        view.animate().cancel();
                        view.animate().scaleX(pressedScale).scaleY(pressedScale)
                                .setDuration(110L).setInterpolator(EMPHASIZED).start();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        view.animate().cancel();
                        view.animate().scaleX(1f).scaleY(1f).setDuration(260L)
                                .setInterpolator(SPRING_FAST).start();
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }

    /** One-shot spring pop (scale from `from` up to 1). */
    public static void popIn(View v, float from, long delayMs, long durationMs) {
        v.setScaleX(from);
        v.setScaleY(from);
        v.animate().scaleX(1f).scaleY(1f).setStartDelay(delayMs).setDuration(durationMs)
                .setInterpolator(SPRING_SOFT).start();
    }

    /**
     * Full-screen animated tonal backdrop: a soft gradient base with a few
     * slowly drifting blurred light fields derived from the active theme.
     * It paints behind the app content so translucent surfaces look like glass.
     */
    public static final class AmbientBackdropView extends View {
        private static final int BLOB_COUNT = 4;
        private static final float[] BX = {0.16f, 0.90f, 0.12f, 0.86f};
        private static final float[] BY = {0.06f, 0.88f, 0.74f, 0.16f};
        private static final float[] BR = {0.95f, 1.00f, 0.72f, 0.66f};
        private static final float[] BPHASE = {0.0f, 1.9f, 3.4f, 4.8f};

        private final float density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean anim;
        private ThemeEngine.ThemeSpec spec;
        private Layer front;
        private Layer back;
        private float fade = 1f;
        private ValueAnimator fadeAnimator;
        private int w, h;
        private long startMs;
        private long lastFrameMs;
        private boolean looping;
        private int layerCounter;

        public AmbientBackdropView(Context context, ThemeEngine.ThemeSpec spec) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            boolean a = true;
            try {
                a = android.provider.Settings.Global.getFloat(context.getContentResolver(),
                        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0.05f;
            } catch (Throwable ignored) {
            }
            anim = a;
            this.spec = spec;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        public void setSpec(ThemeEngine.ThemeSpec next, boolean animate) {
            if (next == null) return;
            if (this.spec != null && this.spec.id.equals(next.id) && front != null) return;
            this.spec = next;
            if (front == null || !animate || !anim) {
                front = buildLayer(next);
                back = null;
                fade = 1f;
                invalidate();
                return;
            }
            if (fadeAnimator != null) fadeAnimator.cancel();
            back = front;
            front = buildLayer(next);
            fade = 0f;
            fadeAnimator = ValueAnimator.ofFloat(0f, 1f);
            fadeAnimator.setDuration(460L);
            fadeAnimator.setInterpolator(EMPHASIZED);
            fadeAnimator.addUpdateListener(a -> {
                fade = (Float) a.getAnimatedValue();
                invalidate();
            });
            fadeAnimator.start();
        }

        private Layer buildLayer(ThemeEngine.ThemeSpec sp) {
            Layer l = new Layer();
            boolean dark = sp.dark;
            l.base = sp.bg;
            l.blobColors = new int[]{
                    ThemeEngine.blend(sp.primary, sp.bg, dark ? 0.36f : 0.30f),
                    ThemeEngine.blend(sp.tertiary, sp.bg, dark ? 0.44f : 0.40f),
                    ThemeEngine.blend(sp.secondary, sp.bg, dark ? 0.48f : 0.40f),
                    ThemeEngine.blend(sp.primaryHover, sp.bg, dark ? 0.30f : 0.24f)
            };
            l.alphas = dark ? new int[]{0x58, 0x48, 0x40, 0x38} : new int[]{0x50, 0x46, 0x3A, 0x34};
            if (w > 0 && h > 0) buildShaders(l);
            return l;
        }

        private void buildShaders(Layer l) {
            for (int i = 0; i < BLOB_COUNT; i++) {
                float radius = Math.max(1f, Math.max(w, h) * BR[i]);
                int c = l.blobColors[i];
                int a = (c >>> 24) & 0xFF;
                int core = ThemeEngine.withAlpha(c, Math.min(255, (a * 2 + l.alphas[i]) / 3));
                int mid = ThemeEngine.withAlpha(c, Math.max(1, l.alphas[i]));
                int edge = ThemeEngine.withAlpha(c, 0);
                l.shaders[i] = new RadialGradient(0f, 0f, radius,
                        new int[]{core, mid, edge},
                        new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP);
                l.radii[i] = radius;
            }
            l.builtForW = w;
            l.builtForH = h;
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldw, int oldh) {
            super.onSizeChanged(width, height, oldw, oldh);
            w = width;
            h = height;
            if (front != null) buildShaders(front);
            if (back != null) buildShaders(back);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startMs = SystemClock.uptimeMillis();
            updateLoop();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopLoop();
            if (fadeAnimator != null) {
                fadeAnimator.cancel();
                fadeAnimator = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            updateLoop();
        }

        private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
            @Override
            public void doFrame(long frameTimeNanos) {
                if (!looping) return;
                long now = SystemClock.uptimeMillis();
                if (now - lastFrameMs >= 32L) {
                    lastFrameMs = now;
                    invalidate();
                }
                Choreographer.getInstance().postFrameCallback(this);
            }
        };

        private void updateLoop() {
            boolean shouldLoop = anim && isAttachedToWindow() && getWindowVisibility() == View.VISIBLE;
            if (shouldLoop && !looping) {
                looping = true;
                lastFrameMs = 0L;
                Choreographer.getInstance().postFrameCallback(frame);
            } else if (!shouldLoop) {
                stopLoop();
            }
        }

        private void stopLoop() {
            looping = false;
            try {
                Choreographer.getInstance().removeFrameCallback(frame);
            } catch (Throwable ignored) {
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;
            if (w != width || h != height) {
                w = width;
                h = height;
                if (front != null) buildShaders(front);
                if (back != null) buildShaders(back);
            }
            float t = anim ? (SystemClock.uptimeMillis() - startMs) / 1000f : 12f;
            if (back != null && fade < 1f) drawLayer(canvas, back, width, height, t, 1f - fade);
            if (front != null) drawLayer(canvas, front, width, height, t, back != null ? fade : 1f);
        }

        private void drawLayer(Canvas canvas, Layer l, int width, int height, float t, float layerAlpha) {
            if (l.builtForW != width || l.builtForH != height) buildShaders(l);
            int alpha = Math.round(255f * layerAlpha);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(l.base);
            paint.setAlpha(alpha);
            canvas.drawRect(0f, 0f, width, height, paint);
            if (layerAlpha <= 0.002f) return;

            for (int i = 0; i < BLOB_COUNT; i++) {
                float phase = BPHASE[i];
                float drift = anim ? 0.065f : 0f;
                float cx = (BX[i] + drift * (float) Math.sin(t * 0.21f + phase)) * width;
                float cy = (BY[i] + drift * 0.7f * (float) Math.cos(t * 0.17f + phase * 1.3f)) * height;
                paint.setShader(l.shaders[i]);
                paint.setAlpha(alpha);
                canvas.save();
                canvas.translate(cx, cy);
                canvas.drawCircle(0f, 0f, l.radii[i], paint);
                canvas.restore();
            }
            paint.setShader(null);
            // soft top-down shade for depth
            paint.setColor(0xFF000000);
            paint.setAlpha(Math.round((spec != null && spec.dark ? 0x24 : 0x10) * layerAlpha));
            canvas.drawRect(0f, height * 0.55f, width, height, paint);
            paint.setAlpha(255);
        }

        private static final class Layer {
            int base;
            int[] blobColors;
            int[] alphas;
            Shader[] shaders = new Shader[BLOB_COUNT];
            float[] radii = new float[BLOB_COUNT];
            int builtForW, builtForH;
        }
    }
}
