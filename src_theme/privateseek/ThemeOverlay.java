package privateseek;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.os.Build;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/**
 * Floating customization button over MainActivity.
 * It can be dragged, snaps to the nearest screen edge, remembers its position
 * and recreates the activity when the chosen theme changes.
 */
public final class ThemeOverlay {
    private static final String CHIP_TAG = "privateseek.theme.chip";
    private static final String KEY_SIDE = "fab_side";
    private static final String KEY_Y = "fab_y";
    private static final String TAG = "privateseek";
    private static String lastTheme;

    private ThemeOverlay() {
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static void attach(final Activity activity) {
        try {
            ThemeEngine.setContext(activity.getApplicationContext());
            PromptStore.setContext(activity.getApplicationContext());
            if (lastTheme == null) lastTheme = ThemeEngine.getThemeId(activity);
            final ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor.findViewWithTag(CHIP_TAG) != null) return;

            final ThemeEngine.ThemeSpec spec = ThemeEngine.getSpec(ThemeEngine.getThemeId(activity));
            final float d = activity.getResources().getDisplayMetrics().density;
            final int size = Math.round(46f * d);
            final int edge = Math.round(8f * d);
            final int topGap = Math.round(8f * d);
            final int bottomGap = Math.round(12f * d);

            // Frosted ambient layer behind the whole Compose UI: the palette keeps
            // translucent surfaces, so this becomes the glass base everywhere
            // (chat, drawer / chat list, bottom bar).
            try {
                if (decor.findViewWithTag("privateseek.backdrop") == null) {
                    UiKit.AmbientBackdropView backdrop = new UiKit.AmbientBackdropView(activity, spec);
                    backdrop.setTag("privateseek.backdrop");
                    FrameLayout.LayoutParams bdLp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                    decor.addView(backdrop, 0, bdLp);
                }
            } catch (Throwable t) {
                Log.w(TAG, "attach backdrop failed", t);
            }

            final SharedPreferences prefs = activity.getSharedPreferences(ThemeEngine.PREFS, Context.MODE_PRIVATE);
            final FabView fab = new FabView(activity, spec);
            fab.setTag(CHIP_TAG);
            fab.setContentDescription("Оформление");
            fab.setElevation(6f * d);
            fab.sideRight = !"L".equals(prefs.getString(KEY_SIDE, "R"));
            fab.yFraction = clamp(prefs.getFloat(KEY_Y, 0.36f), 0f, 1f);

            final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.leftMargin = -size;
            lp.topMargin = 0;
            decor.addView(fab, lp);

            // AI activity animation layer sits under the floating button so the
            // button stays clickable, and never intercepts touches.
            try {
                AiFxView fx = new AiFxView(activity, spec);
                fx.setTag("privateseek.aifx");
                FrameLayout.LayoutParams fxLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                decor.addView(fx, Math.max(0, decor.indexOfChild(fab)), fxLp);
                AiFx.attach(fx);
            } catch (Throwable t) {
                Log.w(TAG, "attach ai fx failed", t);
            }

            // First layout: place the button and fade it in.
            decor.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    if (fab.getParent() == null) {
                        removeGlobalLayout(decor, this);
                        return;
                    }
                    if (fab.placed) return;
                    int dw = decor.getWidth();
                    int dh = decor.getHeight();
                    if (dw <= 0 || dh <= 0) return;
                    removeGlobalLayout(decor, this);
                    fab.placed = true;
                    int minTop = statusInset(decor, d) + topGap;
                    int maxTop = Math.max(minTop, dh - size - bottomGap);
                    lp.leftMargin = fab.sideRight ? dw - size - edge : edge;
                    lp.topMargin = minTop + Math.round(fab.yFraction * (maxTop - minTop));
                    fab.setLayoutParams(lp);
                    fab.setAlpha(0f);
                    fab.setScaleX(0.55f);
                    fab.setScaleY(0.55f);
                    fab.animate().alpha(1f).setDuration(180L).start();
                    fab.animate().scaleX(1f).scaleY(1f).setDuration(460L)
                            .setInterpolator(UiKit.SPRING_SOFT).start();
                    // One-time welcome modal after a fresh install.
                    decor.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            WelcomeDialog.maybeShow(activity);
                        }
                    }, 260L);
                }
            });

            // Keep the button on screen after rotation or window resize.
            decor.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    if (!fab.placed) return;
                    int dw = r - l;
                    int dh = b - t;
                    if (dw <= 0 || dh <= 0) return;
                    if (dw == or - ol && dh == ob - ot) return;
                    int minTop = statusInset(decor, d) + topGap;
                    int maxTop = Math.max(minTop, dh - size - bottomGap);
                    int nl = fab.sideRight ? dw - size - edge : edge;
                    int nt = minTop + Math.round(clamp(fab.yFraction, 0f, 1f) * (maxTop - minTop));
                    if (lp.leftMargin == nl && lp.topMargin == nt) return;
                    lp.leftMargin = nl;
                    lp.topMargin = nt;
                    fab.setLayoutParams(lp);
                }
            });

            final ValueAnimator[] snapAnim = new ValueAnimator[1];
            fab.setOnTouchListener(new View.OnTouchListener() {
                float downRawX;
                float downRawY;
                int startLeft;
                int startTop;
                boolean moved;

                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downRawX = e.getRawX();
                            downRawY = e.getRawY();
                            startLeft = lp.leftMargin;
                            startTop = lp.topMargin;
                            moved = false;
                            if (snapAnim[0] != null) snapAnim[0].cancel();
                            v.animate().cancel();
                            v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(100L)
                                    .setInterpolator(UiKit.EMPHASIZED).start();
                            return true;
                        case MotionEvent.ACTION_MOVE: {
                            float dx = e.getRawX() - downRawX;
                            float dy = e.getRawY() - downRawY;
                            if (!moved && (Math.abs(dx) > 8f * d || Math.abs(dy) > 8f * d)) moved = true;
                            if (moved) {
                                int dw = decor.getWidth();
                                int dh = decor.getHeight();
                                int minTop = statusInset(decor, d) + topGap;
                                int maxTop = Math.max(minTop, dh - size - bottomGap);
                                int maxLeft = Math.max(0, dw - size);
                                lp.leftMargin = clampInt(startLeft + Math.round(dx), 0, maxLeft);
                                lp.topMargin = clampInt(startTop + Math.round(dy), minTop, maxTop);
                                v.setLayoutParams(lp);
                            }
                            return true;
                        }
                        case MotionEvent.ACTION_CANCEL:
                            v.animate().cancel();
                            v.animate().scaleX(1f).scaleY(1f).setDuration(300L)
                                    .setInterpolator(UiKit.SPRING_FAST).start();
                            if (moved) snap();
                            return true;
                        case MotionEvent.ACTION_UP:
                            v.animate().cancel();
                            v.animate().scaleX(1f).scaleY(1f).setDuration(340L)
                                    .setInterpolator(UiKit.SPRING_FAST).start();
                            if (!moved) {
                                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                                openPicker(activity);
                            } else {
                                snap();
                            }
                            return true;
                        default:
                            return false;
                    }
                }

                private void snap() {
                    int dw = decor.getWidth();
                    int dh = decor.getHeight();
                    if (dw <= 0 || dh <= 0) return;
                    int minTop = statusInset(decor, d) + topGap;
                    int maxTop = Math.max(minTop, dh - size - bottomGap);
                    boolean right = lp.leftMargin + size / 2f >= dw / 2f;
                    int targetLeft = right ? dw - size - edge : edge;
                    fab.sideRight = right;
                    fab.yFraction = maxTop > minTop
                            ? clamp((lp.topMargin - minTop) / (float) (maxTop - minTop), 0f, 1f) : 0f;
                    prefs.edit().putString(KEY_SIDE, right ? "R" : "L").putFloat(KEY_Y, fab.yFraction).apply();
                    int start = lp.leftMargin;
                    if (start == targetLeft) return;
                    ValueAnimator va = ValueAnimator.ofInt(start, targetLeft);
                    va.setDuration(360L);
                    va.setInterpolator(UiKit.SPRING_SOFT);
                    va.addUpdateListener(a -> {
                        lp.leftMargin = (Integer) a.getAnimatedValue();
                        fab.setLayoutParams(lp);
                    });
                    snapAnim[0] = va;
                    va.start();
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "attach overlay failed", t);
        }
    }

    private static void removeGlobalLayout(View view, ViewTreeObserver.OnGlobalLayoutListener listener) {
        try {
            ViewTreeObserver vto = view.getViewTreeObserver();
            if (vto.isAlive()) vto.removeOnGlobalLayoutListener(listener);
        } catch (Throwable ignored) {
        }
    }

    private static int statusInset(View decor, float d) {
        try {
            WindowInsets wi = decor.getRootWindowInsets();
            if (wi != null) {
                if (Build.VERSION.SDK_INT >= 30) {
                    return wi.getInsets(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top;
                }
                return wi.getSystemWindowInsetTop();
            }
        } catch (Throwable ignored) {
        }
        return Math.round(28f * d);
    }

    private static void openPicker(Activity activity) {
        try {
            activity.startActivity(new Intent(activity, ThemeActivity.class));
            int in = 0;
            try {
                in = activity.getResources().getIdentifier("ps_activity_in", "anim", activity.getPackageName());
            } catch (Throwable ignored) {
            }
            activity.overridePendingTransition(in != 0 ? in : android.R.anim.fade_in, android.R.anim.fade_out);
        } catch (Throwable t) {
            Log.w(TAG, "open theme picker failed", t);
        }
    }

    public static void onResume(Activity activity) {
        try {
            String cur = ThemeEngine.getThemeId(activity);
            if (lastTheme == null) {
                lastTheme = cur;
                return;
            }
            if (!cur.equals(lastTheme)) {
                lastTheme = cur;
                activity.recreate();
            }
        } catch (Throwable t) {
            Log.w(TAG, "onResume overlay failed", t);
        }
    }

    /** Round floating button with a sliders glyph drawn natively. */
    static final class FabView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private final int bgColor;
        private final int borderColor;
        private final int iconColor;
        private final int knobFill;

        boolean placed;
        boolean sideRight = true;
        float yFraction = 0.36f;

        FabView(Context context, ThemeEngine.ThemeSpec spec) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            boolean dark = spec.dark;
            int text = ThemeEngine.textColor(spec);
            bgColor = ThemeEngine.withAlpha(ThemeEngine.blend(spec.surfaceHigh, spec.primary, 0.07f),
                    dark ? 0xE8 : 0xF2);
            borderColor = ThemeEngine.withAlpha(ThemeEngine.blend(text, spec.bg, 0.18f), 0xFF);
            iconColor = ThemeEngine.blend(text, spec.primary, 0.12f);
            knobFill = ThemeEngine.withAlpha(ThemeEngine.blend(spec.bg, spec.primary, 0.10f), 0xFF);
            final float inset = density;
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    int i = Math.round(inset);
                    outline.setOval(i, i, Math.max(i, view.getWidth() - i), Math.max(i, view.getHeight() - i));
                }
            });
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float d = density;
            float cx = w / 2f;
            float cy = h / 2f;
            float radius = Math.min(w, h) / 2f - d;

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(bgColor);
            canvas.drawCircle(cx, cy, radius, paint);
            // subtle top highlight for a glassy edge
            paint.setShader(new android.graphics.LinearGradient(0f, cy - radius, 0f, cy + radius,
                    new int[]{0x22FFFFFF, 0x00FFFFFF, 0x14000000},
                    new float[]{0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, d));
            paint.setColor(borderColor);
            canvas.drawCircle(cx, cy, radius - d * 0.5f, paint);

            // Sliders glyph: three lines with knobs (slightly bolder, expressive).
            float half = 7.5f * d;
            float[] ys = {cy - 5f * d, cy, cy + 5f * d};
            float[] kx = {cx + 3.8f * d, cx - 3.2f * d, cx + 1.2f * d};
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.9f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(iconColor);
            for (int i = 0; i < 3; i++) {
                canvas.drawLine(cx - half, ys[i], cx + half, ys[i], paint);
            }
            for (int i = 0; i < 3; i++) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(knobFill);
                canvas.drawCircle(kx[i], ys[i], 2.6f * d, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(iconColor);
                canvas.drawCircle(kx[i], ys[i], 2.6f * d, paint);
            }
        }
    }
}
