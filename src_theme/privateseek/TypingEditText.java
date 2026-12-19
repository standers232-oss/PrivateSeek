package privateseek;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.Editable;
import android.text.Layout;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;

/**
 * EditText with living details: a softly glowing animated caret, a spring
 * focus ring, a little ripple on every typed character and an optional
 * typewriter reveal used when the prompt pane opens.
 */
public final class TypingEditText extends EditText {
    private final float d;
    private final boolean anim;
    private final Paint caret = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    private int accent = 0xFF4D6BFE;
    private float cornerRadius;
    private float focusProgress;
    private ValueAnimator focusAnimator;

    private long pulseStart = -10000L;
    private long charAnimStart = -10000L;
    private long lastFrameMs;
    private boolean looping;

    private String typeFull;
    private long typeStartMs;
    private long typeDurMs;
    private Runnable typeDone;
    private Runnable typeEndListener;
    private boolean typewriting;
    private boolean touchDown;

    public TypingEditText(Context context) {
        super(context);
        d = context.getResources().getDisplayMetrics().density;
        boolean a = true;
        try {
            a = android.provider.Settings.Global.getFloat(context.getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0.05f;
        } catch (Throwable ignored) {
        }
        anim = a;
        cornerRadius = 22f * d;
        setCursorVisible(false);
        setBackground(null);
        caret.setStyle(Paint.Style.FILL);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        ring.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setAccent(int color) {
        accent = color;
        invalidate();
    }

    public void setCornerRadius(float px) {
        cornerRadius = px;
        invalidate();
    }

    public boolean isTypewriting() {
        return typewriting;
    }

    public void setTypeEndListener(Runnable listener) {
        typeEndListener = listener;
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, android.graphics.Rect previouslyFocusedRect) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect);
        if (focusAnimator != null) focusAnimator.cancel();
        float target = focused ? 1f : 0f;
        if (!anim) {
            focusProgress = target;
            invalidate();
            updateLoop();
            return;
        }
        focusAnimator = ValueAnimator.ofFloat(focusProgress, target);
        focusAnimator.setDuration(focused ? 340L : 200L);
        focusAnimator.setInterpolator(focused ? UiKit.SPRING_SOFT : UiKit.EMPHASIZED);
        focusAnimator.addUpdateListener(a -> {
            focusProgress = (Float) a.getAnimatedValue();
            invalidate();
        });
        focusAnimator.start();
        if (!focused && typewriting) finishTypewriter();
        updateLoop();
    }

    @Override
    protected void onTextChanged(CharSequence text, int start, int lengthBefore, int lengthAfter) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter);
        if (anim && !typewriting && (lengthAfter > 0 || lengthBefore > 0)) {
            long now = SystemClock.uptimeMillis();
            pulseStart = now;
            charAnimStart = now;
            updateLoop();
            invalidate();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event != null) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                touchDown = true;
                if (typewriting) finishTypewriter();
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                touchDown = false;
            }
        }
        return super.onTouchEvent(event);
    }

    /** Reveals `full` character by character; any touch or focus loss completes it instantly. */
    public void typewrite(String full, long durationMs, Runnable done) {
        cancelTypewriter();
        if (!anim || full == null || full.length() == 0 || touchDown) {
            setText(full == null ? "" : full);
            setSelection(getText().length());
            if (done != null) done.run();
            if (typeEndListener != null) typeEndListener.run();
            return;
        }
        typeFull = full;
        typeDurMs = Math.max(320L, durationMs);
        typeDone = done;
        typewriting = true;
        typeStartMs = SystemClock.uptimeMillis();
        pulseStart = typeStartMs;
        charAnimStart = typeStartMs;
        setText("");
        updateLoop();
        invalidate();
    }

    public void cancelTypewriter() {
        typewriting = false;
        typeFull = null;
        typeDone = null;
    }

    /** Ends a running typewriter reveal immediately, keeping the full text. */
    public void completeTyping() {
        finishTypewriter();
    }

    private void finishTypewriter() {
        if (!typewriting) return;
        String full = typeFull;
        Runnable done = typeDone;
        typeFull = null;
        typeDone = null;
        // Keep `typewriting` true while writing the final text so the host's
        // TextWatcher does not mistake the completion for a user edit.
        if (full != null) {
            setText(full);
            setSelection(full.length());
        }
        typewriting = false;
        if (done != null) done.run();
        if (typeEndListener != null) typeEndListener.run();
        invalidate();
    }

    private void tickTypewriter(long now) {
        if (!typewriting || typeFull == null) return;
        long elapsed = now - typeStartMs;
        float t = Math.max(0f, Math.min(1f, elapsed / (float) typeDurMs));
        // Slight ease-out so the reveal decelerates naturally instead of stopping abruptly.
        float eased = 1f - (float) Math.pow(1f - t, 1.5);
        int n = Math.min(typeFull.length(), Math.max(1, Math.round(typeFull.length() * eased)));
        if (n != getText().length()) {
            String sub = typeFull.substring(0, n);
            setText(sub);
            setSelection(n);
            pulseStart = now;
        }
        if (t >= 1f) finishTypewriter();
    }

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!looping) return;
            long now = SystemClock.uptimeMillis();
            if (typewriting) tickTypewriter(now);
            if (now - lastFrameMs >= 32L || typewriting) {
                lastFrameMs = now;
                invalidate();
            }
            if (isAttachedToWindow() && needsFrames()) {
                Choreographer.getInstance().postFrameCallback(this);
            } else {
                looping = false;
            }
        }
    };

    private boolean needsFrames() {
        return anim && isAttachedToWindow() && (isFocused() || SystemClock.uptimeMillis() - pulseStart < 420L);
    }

    private void updateLoop() {
        boolean need = needsFrames();
        if (need && !looping) {
            looping = true;
            lastFrameMs = 0L;
            Choreographer.getInstance().postFrameCallback(frame);
        } else if (!need) {
            looping = false;
            try {
                Choreographer.getInstance().removeFrameCallback(frame);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateLoop();
    }

    @Override
    protected void onDetachedFromWindow() {
        looping = false;
        cancelTypewriter();
        if (focusAnimator != null) focusAnimator.cancel();
        try {
            Choreographer.getInstance().removeFrameCallback(frame);
        } catch (Throwable ignored) {
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        if (typewriting) tickTypewriter(now);
        super.onDraw(canvas);

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Animated focus ring drawn over the container background.
        if (focusProgress > 0.01f) {
            float inset = 0.75f * d;
            box.set(inset, inset, w - inset, h - inset);
            float fp = Math.max(0f, Math.min(1.2f, focusProgress));
            ring.setColor(accent);
            ring.setAlpha((int) (Math.min(1f, fp) * 40));
            ring.setStrokeWidth((5f + 3f * fp) * d);
            canvas.drawRoundRect(box, cornerRadius, cornerRadius, ring);
            ring.setAlpha((int) (Math.min(1f, fp) * 235));
            ring.setStrokeWidth(1.6f * d);
            canvas.drawRoundRect(box, cornerRadius, cornerRadius, ring);
        }

        // Caret with smooth blink, typing boost and a small expanding ripple.
        if (isFocused()) {
            Layout layout = getLayout();
            int sel = getSelectionStart();
            if (layout != null && sel >= 0) {
                canvas.save();
                canvas.clipRect(0f, 0f, (float) w, (float) h);
                int line = layout.getLineForOffset(sel);
                float cx = getTotalPaddingLeft() + layout.getPrimaryHorizontal(sel) - getScrollX();
                float top = getExtendedPaddingTop() + layout.getLineTop(line) - getScrollY();
                float bottom = getExtendedPaddingTop() + layout.getLineBottom(line) - getScrollY();
                float lineH = Math.max(16f * d, bottom - top);
                top = top + (bottom - top - lineH) / 2f;
                float pulse = 1f - clamp01((now - pulseStart) / 300f);
                float charP = 1f - clamp01((now - charAnimStart) / 260f);

                float blink = anim ? 0.45f + 0.55f * (0.5f + 0.5f * (float) Math.cos((now % 1060L) / 1060f * 6.2831853f)) : 1f;
                float alpha = Math.max(blink, pulse);
                float caretW = (2f + 1.1f * pulse + 0.5f * charP) * d;

                // soft glow around the caret while typing
                if (pulse > 0.01f) {
                    caret.setColor(accent);
                    caret.setAlpha((int) (70 * pulse));
                    canvas.drawRoundRect(cx - caretW * 1.6f, top - 1f * d,
                            cx + caretW * 2.6f, bottom + 1f * d, caretW * 2.2f, caretW * 2.2f, caret);
                }
                caret.setColor(accent);
                caret.setAlpha((int) (255 * alpha));
                canvas.drawRoundRect(cx - caretW / 2f, top, cx + caretW / 2f, bottom,
                        caretW / 2f, caretW / 2f, caret);

                if (charP > 0.01f) {
                    float q = 1f - charP;
                    float rad = (5f + 16f * q) * d;
                    ring.setColor(accent);
                    ring.setAlpha((int) (150 * charP * charP));
                    ring.setStrokeWidth(1.5f * d);
                    canvas.drawCircle(cx, top + lineH / 2f, rad, ring);
                }
                canvas.restore();
            }
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
