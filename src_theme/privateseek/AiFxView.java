package privateseek;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.View;
import android.view.WindowInsets;

/**
 * Full-screen, non-interactive animation layer that visualises the assistant's
 * state: thinking orb, writing waveform or web-search radar inside a glass
 * chip at the top, plus soft edge glow and drifting sparks.
 */
final class AiFxView extends View {
    static final int PHASE_NONE = 0;
    static final int PHASE_THINK = 1;
    static final int PHASE_WRITE = 2;
    static final int PHASE_SEARCH = 3;

    private static final int C_THINK = 0xFF58D6FF;
    private static final int C_SEARCH = 0xFF4BE0A8;

    private final float d;
    private final int colorThink;
    private final int colorWrite;
    private final int colorSearch;
    private final boolean animEnabled;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path chipPath = new Path();
    private final float[] px;
    private final float[] py;
    private final float[] pspeed;
    private final float[] pphase;
    private final float[] pdepth;
    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!looping) return;
            float dt = lastFrameNanos == 0L ? 16f : (frameTimeNanos - lastFrameNanos) / 1000000f;
            lastFrameNanos = frameTimeNanos;
            if (dt < 0f) dt = 16f;
            if (dt > 50f) dt = 50f;
            timeMs += dt;
            if (animEnabled) {
                float target = active ? 1f : 0f;
                float delta = dt / (active ? 210f : 320f);
                if (presence < target) presence = Math.min(target, presence + delta);
                else if (presence > target) presence = Math.max(target, presence - delta);
            } else {
                presence = active ? 1f : 0f;
            }
            if (!active && presence <= 0.004f) {
                presence = 0f;
                looping = false;
                invalidate();
                return;
            }
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private boolean active;
    private float presence;
    private boolean looping;
    private float timeMs;
    private long lastFrameNanos;

    private int phase = PHASE_NONE;
    private int prevPhase = PHASE_NONE;
    private float switchAtMs = -10000f;
    private int accentDraw = C_THINK;
    private int accentTarget = C_THINK;
    private int accentFrom = C_THINK;

    private float topGlowR;
    private float topGlowCy;
    private Shader edgeTop;
    private Shader edgeBottom;
    private Shader edgeLeft;
    private Shader edgeRight;
    private Shader halo;
    private Shader chipFill;
    private Shader chipBorder;
    private Shader accentBar;
    private float chipShaderWidth = -1f;
    private int chipShaderColor;
    private int shaderW;
    private int shaderH;
    private int shaderTopInset;

    AiFxView(Context context, ThemeEngine.ThemeSpec spec) {
        super(context);
        d = context.getResources().getDisplayMetrics().density;
        colorThink = ThemeEngine.blend(C_THINK, spec.primary, 0.10f);
        int write = spec.primary;
        int lum = (int) ((0.299f * ((write >> 16) & 0xFF) + 0.587f * ((write >> 8) & 0xFF)
                + 0.114f * (write & 0xFF)));
        if (lum < 115 || lum > 230) write = 0xFF8C96FF;
        colorWrite = write;
        colorSearch = ThemeEngine.blend(C_SEARCH, spec.primary, 0.08f);
        accentDraw = colorWrite;
        accentTarget = colorWrite;
        accentFrom = colorWrite;
        boolean anim = true;
        try {
            anim = Settings.Global.getFloat(context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0.05f;
        } catch (Throwable ignored) {
        }
        animEnabled = anim;
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        final int n = 26;
        px = new float[n];
        py = new float[n];
        pspeed = new float[n];
        pphase = new float[n];
        pdepth = new float[n];
        java.util.Random rnd = new java.util.Random(0x50534656L);
        for (int i = 0; i < n; i++) {
            px[i] = rnd.nextFloat();
            py[i] = rnd.nextFloat();
            pspeed[i] = 0.35f + rnd.nextFloat() * 0.9f;
            pphase[i] = rnd.nextFloat() * 6.2831853f;
            pdepth[i] = rnd.nextFloat();
        }
    }

    private int colorFor(int ph) {
        switch (ph) {
            case PHASE_THINK:
                return colorThink;
            case PHASE_SEARCH:
                return colorSearch;
            case PHASE_WRITE:
            default:
                return colorWrite;
        }
    }

    void show(int newPhase) {
        if (newPhase == PHASE_NONE) return;
        if (newPhase != phase) {
            prevPhase = phase == PHASE_NONE ? newPhase : phase;
            phase = newPhase;
            switchAtMs = timeMs;
            accentFrom = accentDraw;
            accentTarget = colorFor(newPhase);
            rebuildShaders();
        }
        active = true;
        if (!animEnabled) {
            presence = 1f;
            invalidate();
            return;
        }
        ensureLoop();
        invalidate();
    }

    void hide() {
        if (!active) return;
        active = false;
        if (!animEnabled) {
            presence = 0f;
            invalidate();
            return;
        }
        ensureLoop();
    }

    private void ensureLoop() {
        if (looping || !animEnabled) return;
        looping = true;
        lastFrameNanos = 0L;
        Choreographer.getInstance().postFrameCallback(frame);
    }

    @Override
    protected void onDetachedFromWindow() {
        looping = false;
        Choreographer.getInstance().removeFrameCallback(frame);
        AiFx.detach(this);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) rebuildShaders();
    }

    private float insetTop() {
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
        return 28f * d;
    }

    private void rebuildShaders() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        int inset = Math.round(insetTop());
        if (w == shaderW && h == shaderH && inset == shaderTopInset
                && accentTarget == chipShaderColor) {
            return;
        }
        shaderW = w;
        shaderH = h;
        shaderTopInset = inset;
        chipShaderColor = accentTarget;
        int ac = accentTarget;
        int bright = ThemeEngine.blend(ac, 0xFFFFFFFF, 0.18f);

        float edgeH = 118f * d;
        edgeTop = new LinearGradient(0f, 0f, 0f, edgeH,
                new int[]{withAlpha(ac, 0.34f), withAlpha(ac, 0.10f), withAlpha(ac, 0f)},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        edgeBottom = new LinearGradient(0f, h, 0f, h - edgeH,
                new int[]{withAlpha(ac, 0.26f), withAlpha(ac, 0.08f), withAlpha(ac, 0f)},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        float edgeW = 64f * d;
        edgeLeft = new LinearGradient(0f, 0f, edgeW, 0f,
                new int[]{withAlpha(ac, 0.20f), withAlpha(ac, 0.05f), withAlpha(ac, 0f)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        edgeRight = new LinearGradient(w, 0f, w - edgeW, 0f,
                new int[]{withAlpha(ac, 0.20f), withAlpha(ac, 0.05f), withAlpha(ac, 0f)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);

        topGlowCy = inset + 46f * d;
        topGlowR = 250f * d;
        halo = new RadialGradient(w / 2f, topGlowCy, topGlowR,
                new int[]{withAlpha(bright, 0.30f), withAlpha(ac, 0.12f), withAlpha(ac, 0f)},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
        chipShaderWidth = -1f;
    }

    private void ensureChipShaders(float chipW) {
        if (Math.abs(chipW - chipShaderWidth) < 0.5f && chipShaderColor == accentTarget) return;
        chipShaderWidth = chipW;
        chipShaderColor = accentTarget;
        int ac = accentTarget;
        chipFill = new LinearGradient(0f, 0f, 0f, 42f * d,
                new int[]{0xF5192030, 0xF10D121D},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP);
        chipBorder = new LinearGradient(0f, 0f, chipW, 0f,
                new int[]{0x2BFFFFFF, withAlpha(ThemeEngine.blend(ac, 0xFFFFFFFF, 0.25f), 0.85f),
                        0x2BFFFFFF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        accentBar = new LinearGradient(0f, 0f, chipW, 0f,
                new int[]{withAlpha(ac, 0.0f), withAlpha(ac, 0.9f), withAlpha(ac, 0.0f)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    }

    private static int withAlpha(int color, float a) {
        int alpha = Math.max(0, Math.min(255, Math.round(a * 255f)));
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static float smooth(float v) {
        if (v <= 0f) return 0f;
        if (v >= 1f) return 1f;
        return v * v * (3f - 2f * v);
    }

    private String labelFor(int ph) {
        switch (ph) {
            case PHASE_THINK:
                return "Думает";
            case PHASE_SEARCH:
                return "Ищет в интернете";
            case PHASE_WRITE:
            default:
                return "Пишет";
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (presence <= 0.001f) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float eased = smooth(presence);
        float t = timeMs / 1000f;

        int inset = Math.round(insetTop());
        if (w != shaderW || h != shaderH || inset != shaderTopInset) rebuildShaders();

        // --- phase accent cross-fade ---
        float k = 1f;
        if (prevPhase != phase && phase != PHASE_NONE) {
            k = Math.max(0f, Math.min(1f, (timeMs - switchAtMs) / 280f));
        }
        accentDraw = ThemeEngine.blend(accentFrom == 0 ? colorFor(phase) : accentFrom, accentTarget, smooth(k));
        int ac = accentDraw;
        int bright = ThemeEngine.blend(ac, 0xFFFFFFFF, 0.2f);

        // --- edge glow ---
        float pulse = 0.62f + 0.24f * (float) Math.sin(t * 1.9f);
        paint.setShader(halo);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha((int) (255 * eased * (0.62f + 0.20f * (float) Math.sin(t * 2.3f + 0.8f))));
        canvas.drawCircle(w / 2f, topGlowCy, topGlowR, paint);
        paint.setShader(edgeTop);
        paint.setAlpha((int) (255 * eased * pulse));
        canvas.drawRect(0f, 0f, w, 118f * d, paint);
        paint.setShader(edgeBottom);
        paint.setAlpha((int) (255 * eased * (0.62f + 0.24f * (float) Math.sin(t * 1.9f + 1.2f))));
        canvas.drawRect(0f, h - 118f * d, w, h, paint);
        paint.setShader(edgeLeft);
        canvas.drawRect(0f, 0f, 64f * d, h, paint);
        paint.setShader(edgeRight);
        canvas.drawRect(w - 64f * d, 0f, w, h, paint);
        paint.setShader(null);
        paint.setAlpha(255);

        // --- drifting sparks ---
        int sparkColor = ThemeEngine.blend(0xFFFFFFFF, bright, 0.45f);
        for (int i = 0; i < px.length; i++) {
            float sp = pspeed[i];
            float x = px[i] + 0.018f * (float) Math.sin(t * 0.35f * sp + pphase[i]);
            float y = py[i] - t * 0.012f * sp;
            y = y - (float) Math.floor(y);
            float tw = 0.5f + 0.5f * (float) Math.sin(t * (0.9f + sp * 1.3f) + pphase[i]);
            float a = eased * (0.08f + 0.42f * tw * pdepth[i]);
            float rad = (0.75f + 1.55f * pdepth[i]) * d;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(sparkColor);
            paint.setAlpha((int) (255 * a));
            canvas.drawCircle(x * w, y * h, rad, paint);
            if (pdepth[i] > 0.82f && a > 0.12f) {
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setStrokeCap(Paint.Cap.ROUND);
                stroke.setStrokeWidth(1.1f * d);
                stroke.setColor(sparkColor);
                stroke.setAlpha((int) (255 * a * 0.6f));
                float len = rad * 3.4f;
                canvas.drawLine(x * w - len, y * h, x * w + len, y * h, stroke);
                canvas.drawLine(x * w, y * h - len, x * w, y * h + len, stroke);
            }
        }

        // --- top glass chip ---
        float chipH = 42f * d;
        float chipTop = inset + 10f * d + (1f - eased) * -9f * d;
        float chipCy = chipTop + chipH / 2f;
        float labelSize = 14f * d;
        text.setTextSize(labelSize);
        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        text.setTypeface(medium);

        int fromPh = prevPhase == PHASE_NONE ? phase : prevPhase;
        float fromW = chipWidthFor(fromPh, labelSize);
        float toW = chipWidthFor(phase, labelSize);
        float oldW = fromW + (toW - fromW) * (prevPhase == phase ? 1f : smooth(k));
        float chipW = oldW;
        float chipLeft = (w - chipW) / 2f;
        float chipScale = 0.92f + 0.08f * eased;

        canvas.save();
        canvas.translate(w / 2f, chipCy);
        canvas.scale(chipScale, chipScale);
        canvas.translate(-w / 2f, -chipCy);

        // soft shadow under the chip
        chipPath.reset();
        chipPath.addRoundRect(chipLeft, chipTop + 3f * d, chipLeft + chipW, chipTop + chipH + 3f * d,
                chipH / 2f, chipH / 2f, Path.Direction.CW);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(0x55000000);
        paint.setAlpha((int) (85 * eased));
        canvas.drawPath(chipPath, paint);

        // outer glow
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setShader(null);
        stroke.setColor(ac);
        stroke.setAlpha((int) (255 * eased * (0.10f + 0.05f * (float) Math.sin(t * 2.6f))));
        stroke.setStrokeWidth(11f * d);
        canvas.drawPath(chipPath, stroke);
        stroke.setStrokeWidth(2f * d);
        stroke.setAlpha((int) (255 * eased * (0.22f + 0.08f * (float) Math.sin(t * 2.6f + 0.7f))));
        canvas.drawPath(chipPath, stroke);

        // glass body
        chipPath.reset();
        chipPath.addRoundRect(chipLeft, chipTop, chipLeft + chipW, chipTop + chipH,
                chipH / 2f, chipH / 2f, Path.Direction.CW);
        ensureChipShaders(chipW);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(chipFill);
        paint.setAlpha((int) (246 * eased));
        canvas.drawPath(chipPath, paint);

        // border
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.1f * d);
        stroke.setShader(chipBorder);
        stroke.setAlpha((int) (255 * eased));
        canvas.drawPath(chipPath, stroke);
        stroke.setShader(null);

        // moving accent underline inside the chip
        float sweep = ((t * 0.55f) % 1f);
        float barW = chipW * 0.42f;
        float barX = chipLeft + (chipW + barW) * sweep - barW;
        canvas.save();
        canvas.clipPath(chipPath);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(accentBar);
        paint.setAlpha((int) (140 * eased));
        canvas.drawRect(barX, chipTop + chipH - 2.2f * d, barX + barW, chipTop + chipH, paint);
        paint.setShader(null);
        canvas.restore();

        // icon (cross-fade between the previous and the new phase)
        float iconCx = chipLeft + 14f * d + 13f * d;
        float iconCy = chipCy;
        if (prevPhase != phase && k < 1f) {
            drawIcon(canvas, fromPh, iconCx, iconCy, t, eased * (1f - smooth(k)), bright);
        }
        drawIcon(canvas, phase, iconCx, iconCy, t, eased * (prevPhase != phase ? smooth(k) : 1f), bright);

        // label (cross-fade)
        float labelX = chipLeft + 14f * d + 26f * d + 8f * d;
        float baseline = chipCy - (text.ascent() + text.descent()) / 2f;
        if (prevPhase != phase && k < 1f) {
            drawLabel(canvas, fromPh, labelX, baseline, labelSize, eased * (1f - smooth(k)), ac);
        }
        drawLabel(canvas, phase, labelX, baseline, labelSize, eased * (prevPhase != phase ? smooth(k) : 1f), ac);

        canvas.restore();
    }

    private float chipWidthFor(int ph, float labelSize) {
        text.setTextSize(labelSize);
        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        text.setTypeface(medium);
        return 14f * d + 26f * d + 8f * d + text.measureText(labelFor(ph)) + 17f * d + 14f * d;
    }

    private void drawLabel(Canvas canvas, int ph, float x, float baseline, float size,
                           float alpha, int accent) {
        if (alpha <= 0.002f) return;
        String label = labelFor(ph);
        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        text.setTypeface(medium);
        text.setTextSize(size);
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(0xFFF3F6FB);
        text.setAlpha((int) (255 * alpha));
        canvas.drawText(label, x, baseline, text);
        float dotsX = x + text.measureText(label) + 3f * d;
        text.setColor(ThemeEngine.blend(accent, 0xFFFFFFFF, 0.35f));
        float t = timeMs / 1000f;
        for (int i = 0; i < 3; i++) {
            float ping = 0.5f + 0.5f * (float) Math.sin(t * 5.0f - i * 0.95f);
            text.setAlpha((int) (255 * alpha * (0.22f + 0.78f * ping)));
            canvas.drawText(".", dotsX + i * 4.6f * d, baseline, text);
        }
    }

    private void drawIcon(Canvas canvas, int ph, float cx, float cy, float t, float alpha,
                          int bright) {
        if (alpha <= 0.002f) return;
        int ac = colorFor(ph);
        int col = ThemeEngine.blend(ac, 0xFFFFFFFF, 0.3f);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        if (ph == PHASE_THINK) {
            // pulsing core + orbit ring + three orbiting beads
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(1f * d);
            stroke.setColor(withAlpha(col, 1f));
            stroke.setAlpha((int) (255 * alpha * 0.28f));
            canvas.drawCircle(cx, cy, 8.4f * d, stroke);
            float core = (3.1f + 0.9f * (float) Math.sin(t * 4.2f)) * d;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(withAlpha(bright, 0.28f));
            paint.setAlpha((int) (255 * alpha));
            canvas.drawCircle(cx, cy, core * 2.1f, paint);
            paint.setColor(col);
            canvas.drawCircle(cx, cy, core, paint);
            for (int i = 0; i < 3; i++) {
                double an = t * 2.7 + i * 2.0943951;
                float ox = cx + (float) Math.cos(an) * 8.4f * d;
                float oy = cy + (float) Math.sin(an) * 8.4f * d;
                paint.setColor(col);
                paint.setAlpha((int) (255 * alpha * (i == 0 ? 0.95f : (i == 1 ? 0.7f : 0.5f))));
                canvas.drawCircle(ox, oy, (i == 0 ? 2.3f : (i == 1 ? 1.9f : 1.6f)) * d, paint);
            }
        } else if (ph == PHASE_WRITE) {
            // five-bar waveform
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeWidth(2.5f * d);
            for (int i = 0; i < 5; i++) {
                float env = 1f - 0.30f * Math.abs(i - 2) / 2f;
                float wave = 0.5f + 0.5f * (float) Math.sin(t * 7.8f + i * 1.15f);
                float half = (1.6f + 8.6f * wave * env) * d;
                float x = cx + (i - 2) * 4.3f * d;
                stroke.setColor(col);
                stroke.setAlpha((int) (255 * alpha * (0.72f + 0.28f * wave)));
                canvas.drawLine(x, cy - half, x, cy + half, stroke);
            }
        } else {
            // radar ping + rotating satellite
            float coreR = (2.0f + 0.5f * (float) Math.sin(t * 4.5f)) * d;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(col);
            paint.setAlpha((int) (255 * alpha));
            canvas.drawCircle(cx, cy, coreR, paint);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setColor(col);
            for (int i = 0; i < 2; i++) {
                float p = ((t * 0.62f + i * 0.5f) % 1f + 1f) % 1f;
                float r = (2.8f + p * 9.6f) * d;
                stroke.setStrokeWidth(1.5f * d);
                stroke.setAlpha((int) (255 * alpha * (1f - p) * 0.8f));
                canvas.drawCircle(cx, cy, r, stroke);
            }
            double an = t * 2.3;
            float sx = cx + (float) Math.cos(an) * 9.2f * d;
            float sy = cy + (float) Math.sin(an) * 9.2f * d;
            paint.setColor(bright);
            paint.setAlpha((int) (255 * alpha));
            canvas.drawCircle(sx, sy, 1.9f * d, paint);
        }
        paint.setAlpha(255);
        stroke.setAlpha(255);
    }
}
