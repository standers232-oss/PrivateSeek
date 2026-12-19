package privateseek;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Grid tile that previews a theme as a miniature glass chat screen. */
public final class ThemeCardView extends View {
    private static final float HEIGHT_DP = 156f;
    private static final float RADIUS_DP = 26f;

    private final ThemeEngine.ThemeSpec spec;
    private final float density;
    private final boolean anim;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF card = new RectF();
    private final RectF r = new RectF();
    private final float[] radii = new float[8];
    private final Path bubblePath = new Path();
    private final Path check = new Path();
    private final Path cardPath = new Path();
    private final Typeface bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
    private final Typeface regular = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL);

    private boolean selected;
    private float selP;
    private float checkP;
    private ValueAnimator selAnim;
    private int accent = 0xFF4D6BFE;
    private int accentOn = 0xFFFFFFFF;
    private boolean pageDark = true;

    public ThemeCardView(Context context, ThemeEngine.ThemeSpec spec) {
        super(context);
        this.spec = spec;
        this.density = context.getResources().getDisplayMetrics().density;
        boolean a = true;
        try {
            a = android.provider.Settings.Global.getFloat(context.getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0.05f;
        } catch (Throwable ignored) {
        }
        anim = a;
        setClickable(true);
        setFocusable(true);
    }

    public ThemeEngine.ThemeSpec getSpec() {
        return spec;
    }

    public void setSelectionStyle(boolean selected, int accent, boolean pageDark) {
        boolean was = this.selected;
        this.selected = selected;
        this.accent = accent;
        this.accentOn = ThemeEngine.onColor(accent);
        this.pageDark = pageDark;
        setSelected(selected);
        setContentDescription(spec.name + (selected ? ", выбрана" : ""));
        float target = selected ? 1f : 0f;
        if (selAnim != null) selAnim.cancel();
        if (!anim || was == selected) {
            selP = target;
            checkP = target;
            invalidate();
            return;
        }
        selAnim = ValueAnimator.ofFloat(selP, target);
        selAnim.setDuration(selected ? 380L : 220L);
        selAnim.setInterpolator(selected ? UiKit.SPRING_SOFT : UiKit.EMPHASIZED);
        selAnim.addUpdateListener(a -> {
            selP = clamp01((Float) a.getAnimatedValue());
            checkP = selected ? clamp01(selP) : clamp01(1f - (1f - selP));
            invalidate();
        });
        selAnim.start();
        if (selected) {
            // gentle expressive bounce on the freshly chosen tile
            animate().cancel();
            animate().scaleX(1.04f).scaleY(1.04f).setDuration(130L)
                    .setInterpolator(new DecelerateInterpolator()).withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            animate().scaleX(1f).scaleY(1f).setDuration(340L)
                                    .setInterpolator(UiKit.SPRING_FAST).start();
                        }
                    }).start();
        }
    }

    private float dp(float v) {
        return v * density;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Math.round(dp(170f)) : MeasureSpec.getSize(widthSpec);
        int h = Math.round(dp(HEIGHT_DP));
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final float w = getWidth();
        final float h = getHeight();
        final float d = density;
        final boolean dark = spec.dark;
        final int previewText = dark ? 0xFFF2F4F8 : 0xFF15171C;
        final float radius = dp(RADIUS_DP);

        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeJoin(Paint.Join.MITER);

        // Card shell: miniature screen in the theme's own colours.
        final float inset = dp(1.5f);
        card.set(inset, inset, w - inset, h - inset);
        cardPath.reset();
        cardPath.addRoundRect(card, radius, radius, Path.Direction.CW);
        paint.setShader(null);
        paint.setColor(spec.bg);
        canvas.drawPath(cardPath, paint);

        // soft top sheen + accent tint that grows on selection
        paint.setShader(new LinearGradient(0f, card.top, 0f, card.bottom,
                new int[]{dark ? 0x18FFFFFF : 0x66FFFFFF, 0x00FFFFFF},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(cardPath, paint);
        paint.setShader(null);
        if (selP > 0.01f) {
            paint.setColor(accent);
            paint.setAlpha((int) (22 * selP));
            canvas.drawPath(cardPath, paint);
        }

        // subtle inner split so the preview reads as a glass sheet
        final float pad = dp(11f);
        final float x0 = card.left + pad;
        final float x1 = card.right - pad;
        final float iw = x1 - x0;

        // tiny tonal palette dots (signature M3 Expressive touch)
        float dotY = card.top + dp(14f);
        int[] dots = {spec.primary, spec.secondary, spec.tertiary};
        for (int i = 0; i < dots.length; i++) {
            paint.setColor(dots[i]);
            paint.setAlpha(235);
            canvas.drawCircle(x0 + dp(3.5f) + i * dp(9.5f), dotY, dp(2.8f), paint);
        }
        paint.setAlpha(255);

        // User message bubble (top right).
        final float bw = iw * 0.44f;
        final float bh = dp(18f);
        final float bt = card.top + dp(24f);
        r.set(x1 - dp(2f) - bw, bt, x1 - dp(2f), bt + bh);
        radii[0] = dp(11f); radii[1] = dp(11f);
        radii[2] = dp(11f); radii[3] = dp(11f);
        radii[4] = dp(5f); radii[5] = dp(5f);
        radii[6] = dp(11f); radii[7] = dp(11f);
        paint.setColor(spec.primary);
        bubblePath.reset();
        bubblePath.addRoundRect(r, radii, Path.Direction.CW);
        canvas.drawPath(bubblePath, paint);

        // Hint of text inside the bubble.
        paint.setColor(ThemeEngine.onColor(spec.primary));
        paint.setAlpha(220);
        float barL = r.left + dp(10f);
        float barT = r.top + (bh - dp(4f)) / 2f;
        tmpRound(canvas, barL, barT, barL + (r.right - r.left) * 0.5f, barT + dp(4f), dp(2.2f));
        paint.setAlpha(255);

        // Assistant answer: three soft lines with a tonal accent line.
        paint.setColor(previewText);
        paint.setAlpha(205);
        tmpRound(canvas, x0 + dp(2f), card.top + dp(53f), x0 + dp(2f) + iw * 0.62f, card.top + dp(58f), dp(2.6f));
        paint.setAlpha(115);
        tmpRound(canvas, x0 + dp(2f), card.top + dp(64f), x0 + dp(2f) + iw * 0.42f, card.top + dp(69f), dp(2.6f));
        paint.setColor(spec.primary);
        paint.setAlpha(150);
        tmpRound(canvas, x0 + dp(2f), card.top + dp(75f), x0 + dp(2f) + iw * 0.26f, card.top + dp(80f), dp(2.6f));
        paint.setAlpha(255);

        // Glass input field with placeholder and accent send button.
        final float inputTop = card.top + dp(92f);
        final float inputH = dp(26f);
        r.set(x0, inputTop, x1, inputTop + inputH);
        paint.setColor(ThemeEngine.withAlpha(spec.surfaceHigh, dark ? 0xD8 : 0xE8));
        canvas.drawRoundRect(r, dp(13f), dp(13f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1f)));
        paint.setColor(dark ? 0x26FFFFFF : 0x18000000);
        canvas.drawRoundRect(r, dp(13f), dp(13f), paint);
        paint.setStyle(Paint.Style.FILL);

        paint.setColor(previewText);
        paint.setAlpha(120);
        float phT = inputTop + (inputH - dp(4f)) / 2f;
        tmpRound(canvas, x0 + dp(11f), phT, x0 + dp(11f) + iw * 0.32f, phT + dp(4f), dp(2.2f));
        paint.setAlpha(255);

        paint.setColor(spec.primary);
        canvas.drawCircle(x1 - dp(13f), inputTop + inputH / 2f, dp(8.5f), paint);
        paint.setColor(ThemeEngine.onColor(spec.primary));
        canvas.drawCircle(x1 - dp(13f), inputTop + inputH / 2f, dp(2.2f), paint);

        // Theme name with expressive size/weight hierarchy.
        textPaint.setTypeface(bold);
        textPaint.setTextSize(15.5f * getResources().getDisplayMetrics().scaledDensity);
        textPaint.setColor(previewText);
        textPaint.setTextAlign(Paint.Align.LEFT);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float nameX = card.left + dp(13f);
        float nameBaseline = card.bottom - dp(10f) - fm.descent;
        canvas.drawText(spec.name, nameX, nameBaseline, textPaint);

        // Border: hairline when idle, accent ring when selected (no sudden jump).
        paint.setStyle(Paint.Style.STROKE);
        float ringW = dp(1f) + dp(1.4f) * selP;
        paint.setStrokeWidth(ringW);
        int idle = dark ? 0x22FFFFFF : 0x1C000000;
        int borderCol = ThemeEngine.blend(idle & 0xFFFFFF, accent, selP);
        paint.setColor(borderCol);
        paint.setAlpha((int) ((dark ? 0x22 : 0x1C) + ((dark ? 0xDD : 0xEE) - (dark ? 0x22 : 0x1C)) * selP));
        canvas.drawPath(cardPath, paint);
        paint.setAlpha(255);
        paint.setStyle(Paint.Style.FILL);

        // Selected badge pops in with a drawer-animated check mark.
        if (checkP > 0.01f) {
            float cx = card.right - dp(15f);
            float cy = card.top + dp(15f);
            float badgeScale = 0.5f + 0.5f * UiKit.SPRING_SOFT.getInterpolation(checkP);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(badgeScale, badgeScale);
            canvas.translate(-cx, -cy);
            paint.setColor(accent);
            paint.setAlpha(255);
            canvas.drawCircle(cx, cy, dp(10.5f), paint);
            check.reset();
            float p = clamp01((checkP - 0.25f) / 0.75f);
            float ax = cx - dp(4.4f), ay = cy + dp(0.2f);
            float bx = cx - dp(1.3f), by = cy + dp(3.2f);
            float dx = cx + dp(4.6f), dy = cy - dp(3.1f);
            if (p <= 0.45f) {
                float q = p / 0.45f;
                check.moveTo(ax, ay);
                check.lineTo(ax + (bx - ax) * q, ay + (by - ay) * q);
            } else {
                float q = (p - 0.45f) / 0.55f;
                check.moveTo(ax, ay);
                check.lineTo(bx, by);
                check.lineTo(bx + (dx - bx) * q, by + (dy - by) * q);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2.1f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(accentOn);
            canvas.drawPath(check, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStrokeJoin(Paint.Join.MITER);
            canvas.restore();
        }
    }

    private void tmpRound(Canvas canvas, float l, float t, float rgt, float b, float radius) {
        r.set(l, t, rgt, b);
        canvas.drawRoundRect(r, radius, radius, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                animate().cancel();
                animate().scaleX(0.955f).scaleY(0.955f).setDuration(100L)
                        .setInterpolator(UiKit.EMPHASIZED).start();
                break;
            case MotionEvent.ACTION_UP:
                animate().cancel();
                animate().scaleX(1f).scaleY(1f).setDuration(320L)
                        .setInterpolator(UiKit.SPRING_FAST).start();
                break;
            case MotionEvent.ACTION_CANCEL:
                animate().cancel();
                animate().scaleX(1f).scaleY(1f).setDuration(200L)
                        .setInterpolator(new DecelerateInterpolator()).start();
                break;
            default:
                break;
        }
        return super.onTouchEvent(event);
    }
}
