package privateseek;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Native privateseek settings screen: theme gallery + system prompt.
 * Styled with Material 3 Expressive ideas: big rounded shapes, tonal surfaces,
 * springy spatial motion, a sliding segmented control, staggered entrances
 * and a living prompt editor.
 */
interface TabListener {
    void onTabSelected(int index);
}

public final class ThemeActivity extends Activity implements TabListener {
    private static final String CHANNEL_HANDLE = "@PrivateSeek_Mode";
    private static final String CHANNEL_URL = "https://t.me/PrivateSeek_Mode";

    private final List<ThemeCardView> cards = new ArrayList<ThemeCardView>();
    private final List<View> themesIntroViews = new ArrayList<View>();
    private final List<View> promptIntroViews = new ArrayList<View>();
    private final List<LinearLayout> gridRows = new ArrayList<LinearLayout>();

    private ThemeEngine.ThemeSpec spec;
    private String currentId;
    private boolean anim;

    private FrameLayout pageRoot;
    private UiKit.AmbientBackdropView backdrop;
    private ScrollView scroll;
    private LinearLayout root;
    private TextView title;
    private TextView subtitle;
    private TextView lead;
    private TextView secDark;
    private TextView secLight;
    private TextView footer;
    private BackButton back;
    private PaletteBadge paletteBadge;
    private SegmentedTabs tabs;

    private FrameLayout paneHost;
    private LinearLayout themesPane;
    private LinearLayout promptPane;

    private TextView promptHeading;
    private TextView promptBody;
    private TypingEditText editor;
    private TextView counter;
    private TextView savedState;
    private TextView btnSave;
    private TextView btnClear;
    private TextView promptNote;

    private int activeTab = 0;
    private boolean promptDirty = false;
    private boolean promptWatcherReady = false;
    private boolean suppressWatcher = false;
    private boolean promptTypedOnce = false;
    private Boolean lastSavedDirty = null;
    private boolean finishing;

    private int colorBg = 0xFF0E1117;
    private int colorText = 0xFFF2F4F8;
    private int colorMuted = 0xFF9AA3B2;
    private int colorFaint = 0xFF6E7685;

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private boolean animationsEnabled() {
        try {
            return Settings.Global.getFloat(getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0.05f;
        } catch (Throwable t) {
            return true;
        }
    }

    private void haptic() {
        try {
            getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeEngine.setContext(getApplicationContext());
        PromptStore.setContext(getApplicationContext());
        spec = ThemeEngine.getSpec(ThemeEngine.getThemeId(this));
        currentId = spec.id; // unknown/removed ids fall back to the default theme
        anim = animationsEnabled();
        buildUi();
        applyColors();
        animateIn();
        try {
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        } catch (Throwable ignored) {
        }
    }

    /* ------------------------------------------------------------------ */
    /* UI construction                                                    */
    /* ------------------------------------------------------------------ */

    private void buildUi() {
        final int padH = dp(20);
        pageRoot = new FrameLayout(this);
        pageRoot.setBackgroundColor(spec.bg);

        backdrop = new UiKit.AmbientBackdropView(this, spec);
        pageRoot.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(Color.TRANSPARENT);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padH, dp(14), padH, dp(28));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Keep content clear of status/navigation bars on classic and edge-to-edge Android.
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            int top;
            int bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                top = bars.top;
                bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            root.setPadding(padH, dp(12) + top, padH, dp(28) + bottom);
            return insets;
        });

        // Header: back button, title block, palette badge.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        back = new BackButton(this);
        back.setOnClickListener(v -> finishExpressive());
        UiKit.attachPress(back, 0.86f);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        backLp.leftMargin = -dp(6);
        header.addView(back, backLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        title = new TextView(this);
        title.setText("Оформление");
        title.setTextSize(29f);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setLetterSpacing(-0.02f);
        title.setIncludeFontPadding(false);
        titleCol.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        subtitle = new TextView(this);
        subtitle.setText("стекло · M3 Expressive");
        subtitle.setTextSize(12f);
        subtitle.setLetterSpacing(0.02f);
        subtitle.setIncludeFontPadding(false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(3);
        titleCol.addView(subtitle, subLp);
        LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleColLp.leftMargin = dp(4);
        header.addView(titleCol, titleColLp);

        paletteBadge = new PaletteBadge(this);
        header.addView(paletteBadge, new LinearLayout.LayoutParams(dp(46), dp(46)));
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Segmented tabs with a sliding, springy indicator.
        tabs = new SegmentedTabs(this);
        tabs.setListener(this);
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        tabsLp.topMargin = dp(18);
        tabsLp.bottomMargin = dp(18);
        root.addView(tabs, tabsLp);

        // Pane host lets the two panes overlap and cross-animate.
        paneHost = new FrameLayout(this);
        root.addView(paneHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- Themes pane ---
        themesPane = new LinearLayout(this);
        themesPane.setOrientation(LinearLayout.VERTICAL);
        lead = new TextView(this);
        lead.setText("Выберите тему — она применится сразу");
        lead.setTextSize(13.5f);
        lead.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams leadLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        leadLp.topMargin = dp(0);
        leadLp.bottomMargin = dp(18);
        leadLp.leftMargin = dp(4);
        themesPane.addView(lead, leadLp);
        themesIntroViews.add(lead);

        secDark = sectionLabel("Тёмные");
        LinearLayout.LayoutParams secDarkLp = sectionLp(0, dp(10));
        themesPane.addView(secDark, secDarkLp);
        themesIntroViews.add(secDark);
        addGrid(true);

        secLight = sectionLabel("Светлые");
        LinearLayout.LayoutParams secLightLp = sectionLp(dp(6), dp(10));
        themesPane.addView(secLight, secLightLp);
        themesIntroViews.add(secLight);
        addGrid(false);

        footer = new TextView(this);
        footer.setText("Telegram-канал  ·  " + CHANNEL_HANDLE + "  →");
        footer.setTextSize(13f);
        footer.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(18), dp(11), dp(18), dp(11));
        footer.setClickable(true);
        footer.setFocusable(true);
        footer.setOnClickListener(v -> openChannel());
        UiKit.attachPress(footer, 0.96f);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.gravity = Gravity.CENTER_HORIZONTAL;
        footLp.topMargin = dp(4);
        themesPane.addView(footer, footLp);
        themesIntroViews.add(footer);
        paneHost.addView(themesPane, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- Prompt pane ---
        promptPane = new LinearLayout(this);
        promptPane.setOrientation(LinearLayout.VERTICAL);
        promptPane.setVisibility(View.GONE);

        promptHeading = new TextView(this);
        promptHeading.setText("Системный промпт");
        promptHeading.setTextSize(20f);
        promptHeading.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        promptHeading.setLetterSpacing(-0.01f);
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phLp.leftMargin = dp(4);
        promptPane.addView(promptHeading, phLp);
        promptIntroViews.add(promptHeading);

        promptBody = new TextView(this);
        promptBody.setText("Модель получит эти инструкции вместе с каждым вашим сообщением.");
        promptBody.setTextSize(13.5f);
        promptBody.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbLp.topMargin = dp(6);
        pbLp.bottomMargin = dp(14);
        pbLp.leftMargin = dp(4);
        promptPane.addView(promptBody, pbLp);
        promptIntroViews.add(promptBody);

        editor = new TypingEditText(this);
        editor.setTextSize(15f);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editor.setSingleLine(false);
        editor.setMinLines(8);
        editor.setMaxLines(13);
        editor.setHorizontallyScrolling(false);
        editor.setHint("Например: Отвечай кратко и по делу, без лишних вступлений. Не используй канцелярит.");
        editor.setPadding(dp(16), dp(15), dp(16), dp(15));
        editor.setLineSpacing(dp(3), 1f);
        editor.setFilters(new InputFilter[]{new InputFilter.LengthFilter(PromptStore.MAX_LEN)});
        editor.setFocusable(true);
        editor.setFocusableInTouchMode(true);
        editor.setCornerRadius(dp(24));
        editor.setAccent(spec.primary);
        editor.setText(PromptStore.get(this));
        editor.setSelection(editor.getText().length());
        editor.setOnFocusChangeListener((v, hasFocus) -> {
            styleEditor(hasFocus);
            if (hasFocus) {
                scroll.post(() -> {
                    try {
                        scroll.smoothScrollTo(0, Math.max(0, promptPane.getTop() + editor.getTop() + dp(64)));
                    } catch (Throwable ignored) {
                    }
                });
            }
        });
        editor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressWatcher) return;
                if (editor.isTypewriting()) {
                    updatePromptStatus();
                    return;
                }
                promptDirty = true;
                updatePromptStatus();
                if (anim && counter != null) {
                    counter.animate().cancel();
                    counter.setScaleX(1.08f);
                    counter.setScaleY(1.08f);
                    counter.animate().scaleX(1f).scaleY(1f).setDuration(260L)
                            .setInterpolator(UiKit.SPRING_FAST).start();
                }
            }
        });
        editor.setTypeEndListener(new Runnable() {
            @Override
            public void run() {
                updatePromptStatus();
            }
        });
        promptWatcherReady = true;
        LinearLayout.LayoutParams edLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        promptPane.addView(editor, edLp);
        promptIntroViews.add(editor);

        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        counter = new TextView(this);
        counter.setTextSize(12.5f);
        savedState = new TextView(this);
        savedState.setTextSize(11.5f);
        savedState.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        savedState.setPadding(dp(10), dp(4), dp(10), dp(4));
        savedState.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.leftMargin = dp(4);
        metaRow.addView(counter, cLp);
        metaRow.addView(savedState, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = dp(10);
        metaLp.bottomMargin = dp(16);
        promptPane.addView(metaRow, metaLp);
        promptIntroViews.add(metaRow);

        LinearLayout buttonsRow = new LinearLayout(this);
        buttonsRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonsRow.setGravity(Gravity.CENTER_VERTICAL);
        btnSave = new TextView(this);
        btnSave.setText("Сохранить");
        btnSave.setTextSize(15.5f);
        btnSave.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btnSave.setLetterSpacing(0.01f);
        btnSave.setGravity(Gravity.CENTER);
        btnSave.setPadding(dp(14), dp(16), dp(14), dp(16));
        btnSave.setClickable(true);
        btnSave.setFocusable(true);
        btnSave.setOnClickListener(v -> savePrompt(true));
        UiKit.attachPress(btnSave, 0.955f);
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        buttonsRow.addView(btnSave, saveLp);

        btnClear = new TextView(this);
        btnClear.setText("Очистить");
        btnClear.setTextSize(15.5f);
        btnClear.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btnClear.setLetterSpacing(0.01f);
        btnClear.setGravity(Gravity.CENTER);
        btnClear.setPadding(dp(20), dp(16), dp(20), dp(16));
        btnClear.setClickable(true);
        btnClear.setFocusable(true);
        btnClear.setOnClickListener(v -> clearPrompt());
        UiKit.attachPress(btnClear, 0.955f);
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clearLp.leftMargin = dp(10);
        buttonsRow.addView(btnClear, clearLp);
        promptPane.addView(buttonsRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        promptIntroViews.add(buttonsRow);

        promptNote = new TextView(this);
        promptNote.setText("Промпт добавляется к тексту нового сообщения или правки. В истории чата он не отображается, а сам вопрос остаётся прежним.");
        promptNote.setTextSize(12.5f);
        promptNote.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteLp.topMargin = dp(16);
        noteLp.leftMargin = dp(4);
        noteLp.rightMargin = dp(4);
        promptPane.addView(promptNote, noteLp);
        promptIntroViews.add(promptNote);

        paneHost.addView(promptPane, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        pageRoot.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(pageRoot);
        updatePromptStatus();
    }

    private TextView sectionLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setAllCaps(true);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setLetterSpacing(0.14f);
        return tv;
    }

    private LinearLayout.LayoutParams sectionLp(int top, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        lp.bottomMargin = bottom;
        lp.leftMargin = dp(4);
        return lp;
    }

    private void addGrid(boolean dark) {
        List<ThemeEngine.ThemeSpec> list = new ArrayList<ThemeEngine.ThemeSpec>();
        for (ThemeEngine.ThemeSpec t : ThemeEngine.THEMES) {
            if (t.dark == dark) list.add(t);
        }
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setClipChildren(false);
                row.setClipToPadding(false);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.bottomMargin = dp(12);
                themesPane.addView(row, rowLp);
                themesIntroViews.add(row);
                gridRows.add(row);
            }
            final ThemeEngine.ThemeSpec t = list.get(i);
            ThemeCardView card = new ThemeCardView(this, t);
            card.setSelectionStyle(t.id.equals(currentId), spec.primary, spec.dark);
            card.setOnClickListener(v -> selectTheme(t));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % 2 == 0) cardLp.rightMargin = dp(6);
            else cardLp.leftMargin = dp(6);
            row.addView(card, cardLp);
            cards.add(card);
        }
        if (row != null && list.size() % 2 == 1) {
            View spacer = new View(this);
            LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, dp(1), 1f);
            spacerLp.leftMargin = dp(6);
            row.addView(spacer, spacerLp);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Motion                                                             */
    /* ------------------------------------------------------------------ */

    private void staggerIn(final View v, long delayMs, float tyDp, float scaleFrom, long durationMs) {
        if (v == null) return;
        v.animate().cancel();
        if (!anim) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dp(tyDp));
        v.setScaleX(scaleFrom);
        v.setScaleY(scaleFrom);
        ObjectAnimator move = ObjectAnimator.ofPropertyValuesHolder(v,
                PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, dp(tyDp), 0f),
                PropertyValuesHolder.ofFloat(View.SCALE_X, scaleFrom, 1f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, scaleFrom, 1f));
        move.setStartDelay(delayMs);
        move.setDuration(durationMs);
        move.setInterpolator(UiKit.SPRING_SOFT);
        move.start();
        ObjectAnimator fade = ObjectAnimator.ofFloat(v, View.ALPHA, 0f, 1f);
        fade.setStartDelay(delayMs);
        fade.setDuration(Math.min(durationMs, 280L));
        fade.setInterpolator(UiKit.EMPHASIZED);
        fade.start();
    }

    private void animateIn() {
        if (!anim) return;
        // Back button pops like a little M3 Expressive hero.
        staggerIn(back, 50L, 0f, 0.55f, 420L);
        staggerIn(title, 70L, 14f, 0.96f, 420L);
        staggerIn(subtitle, 120L, 10f, 1f, 380L);
        staggerIn(paletteBadge, 140L, 0f, 0.6f, 420L);
        staggerIn(tabs, 150L, 16f, 0.96f, 440L);

        animateThemesChildren(210L, 1f);
    }

    private void animateThemesChildren(long baseDelay, float stepScale) {
        if (!anim) return;
        long delay = baseDelay;
        for (int i = 0; i < themesIntroViews.size(); i++) {
            View v = themesIntroViews.get(i);
            boolean isRow = gridRows.contains(v);
            if (isRow) {
                staggerIn(v, delay, 16f, 0.985f, 420L);
                delay += (long) (46 * stepScale);
            } else {
                staggerIn(v, delay, 14f, 0.97f, 400L);
                delay += (long) (44 * stepScale);
            }
        }
        for (int i = 0; i < cards.size(); i++) {
            View card = cards.get(i);
            int row = i / 2;
            long d = baseDelay + (long) ((row * 46 + (i % 2) * 18) * stepScale);
            staggerIn(card, d, 18f, 1f, 440L);
        }
    }

    private void animatePromptChildren(long baseDelay) {
        if (!anim) return;
        long delay = baseDelay;
        for (int i = 0; i < promptIntroViews.size(); i++) {
            View v = promptIntroViews.get(i);
            staggerIn(v, delay, 16f, i == 0 ? 0.96f : 0.985f, 420L);
            delay += (int) (42 * (i == 0 ? 1.0f : 1.0f - Math.min(0.35f, i * 0.05f)));
        }
    }

    /* ------------------------------------------------------------------ */
    /* Tabs                                                               */
    /* ------------------------------------------------------------------ */

    @Override
    public void onTabSelected(int index) {
        switchTab(index);
    }

    private void switchTab(int index) {
        if (index == activeTab) return;
        if (activeTab == 1 && promptWatcherReady && editor != null) {
            if (editor.isTypewriting()) editor.completeTyping();
            if (promptDirty) persistPrompt(false);
        }
        final int prev = activeTab;
        activeTab = index;
        hideKeyboard();
        tabs.setActive(index, true);

        final View out = prev == 0 ? themesPane : promptPane;
        final View in = index == 0 ? themesPane : promptPane;

        if (!anim) {
            out.setVisibility(View.GONE);
            in.setVisibility(View.VISIBLE);
            in.setAlpha(1f);
            in.setTranslationY(0f);
            in.setScaleX(1f);
            in.setScaleY(1f);
        } else {
            // Hide the outgoing pane immediately so the scroll height never jumps;
            // the incoming pane brings its own springy, staggered entrance.
            out.animate().cancel();
            out.setVisibility(View.GONE);
            out.setAlpha(1f);
            out.setTranslationY(0f);
            out.setScaleX(1f);
            out.setScaleY(1f);

            in.animate().cancel();
            in.setVisibility(View.VISIBLE);
            in.setAlpha(0f);
            in.setTranslationY(dp(18));
            in.setScaleX(0.985f);
            in.setScaleY(0.985f);
            in.animate().alpha(1f).setStartDelay(70L).setDuration(220L)
                    .setInterpolator(UiKit.EMPHASIZED).start();
            in.animate().translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(70L)
                    .setDuration(420L).setInterpolator(UiKit.SPRING_SOFT).start();

            if (index == 0) {
                // light re-stagger of the theme content each time the tab is entered
                for (int i = 0; i < themesIntroViews.size(); i++) {
                    View v = themesIntroViews.get(i);
                    staggerIn(v, 130L + i * 28L, 12f, 0.99f, 360L);
                }
                for (int i = 0; i < cards.size(); i++) {
                    staggerIn(cards.get(i), 140L + i * 26L, 12f, 1f, 380L);
                }
            } else {
                animatePromptChildren(150L);
            }
        }

        if (index == 1) {
            scroll.postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        scroll.smoothScrollTo(0, Math.max(0, promptPane.getTop() - dp(4)));
                    } catch (Throwable ignored) {
                    }
                }
            }, anim ? 90L : 0L);
            if (anim && !promptTypedOnce && editor != null) {
                promptTypedOnce = true;
                final String full = editor.getText().toString();
                if (full.length() > 0) {
                    long dur = Math.max(520L, Math.min(1500L, 380L + full.length() * 7L));
                    editor.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (activeTab != 1 || editor == null) return;
                            editor.typewrite(full, dur, new Runnable() {
                                @Override
                                public void run() {
                                    updatePromptStatus();
                                }
                            });
                        }
                    }, 260L);
                }
            }
        } else {
            scroll.postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        scroll.smoothScrollTo(0, 0);
                    } catch (Throwable ignored) {
                    }
                }
            }, anim ? 90L : 0L);
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && editor != null) {
                imm.hideSoftInputFromWindow(editor.getWindowToken(), 0);
            }
            if (editor != null) editor.clearFocus();
        } catch (Throwable ignored) {
        }
    }

    /* ------------------------------------------------------------------ */
    /* Prompt                                                             */
    /* ------------------------------------------------------------------ */

    private void clearPrompt() {
        if (editor == null) return;
        if (editor.isTypewriting()) editor.completeTyping();
        if (editor.getText().length() == 0) return;
        suppressWatcher = true;
        editor.setText("");
        suppressWatcher = false;
        promptDirty = true;
        updatePromptStatus();
        editor.requestFocus();
        haptic();
        if (anim) {
            editor.animate().cancel();
            editor.setScaleX(0.985f);
            editor.setScaleY(0.985f);
            editor.animate().scaleX(1f).scaleY(1f).setDuration(320L)
                    .setInterpolator(UiKit.SPRING_FAST).start();
        }
    }

    private void persistPrompt(boolean fromButton) {
        if (editor == null) return;
        if (editor.isTypewriting()) editor.completeTyping();
        String value = editor.getText().toString();
        PromptStore.set(this, value);
        promptDirty = false;
        updatePromptStatus();
        if (fromButton) {
            try {
                haptic();
                if (anim) {
                    savedState.animate().cancel();
                    savedState.setScaleX(0.82f);
                    savedState.setScaleY(0.82f);
                    savedState.animate().scaleX(1f).scaleY(1f).setDuration(460L)
                            .setInterpolator(UiKit.SPRING_SOFT).start();
                    btnSave.animate().cancel();
                    btnSave.animate().scaleX(0.95f).scaleY(1.03f).setDuration(110L)
                            .withEndAction(new Runnable() {
                                @Override
                                public void run() {
                                    btnSave.animate().scaleX(1f).scaleY(1f).setDuration(360L)
                                            .setInterpolator(UiKit.SPRING_FAST).start();
                                }
                            }).start();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void savePrompt(boolean fromButton) {
        persistPrompt(fromButton);
        if (fromButton) hideKeyboard();
    }

    private void updatePromptStatus() {
        if (counter == null || savedState == null || editor == null) return;
        int len = editor.getText().length();
        counter.setText(len + " / " + PromptStore.MAX_LEN);
        boolean dirty = promptDirty && !editor.isTypewriting();
        int col;
        if (dirty) {
            savedState.setText("Не сохранено");
            col = spec != null && spec.dark ? 0xFFF0B85A : 0xFFA86400;
        } else {
            savedState.setText("Сохранено");
            col = savedAccent();
        }
        savedState.setTextColor(col);
        if (lastSavedDirty == null || lastSavedDirty != dirty) {
            boolean animatePop = lastSavedDirty != null && anim;
            lastSavedDirty = dirty;
            int fill = ThemeEngine.withAlpha(col, dirty ? 0x26 : 0x2A);
            int stroke = ThemeEngine.withAlpha(col, dirty ? 0x50 : 0x55);
            savedState.setBackground(UiKit.roundRect(fill, stroke, dp(1f), dp(12)));
            if (animatePop) {
                savedState.animate().cancel();
                savedState.setScaleX(0.84f);
                savedState.setScaleY(0.84f);
                savedState.animate().scaleX(1f).scaleY(1f).setDuration(440L)
                        .setInterpolator(UiKit.SPRING_SOFT).start();
            }
        }
    }

    private int savedAccent() {
        int base = spec != null ? spec.primary : 0xFF5FD4FF;
        if (spec != null && spec.dark) return ThemeEngine.blend(base, 0xFFFFFFFF, 0.28f);
        return base;
    }

    private void styleEditor(boolean focused) {
        if (editor == null || spec == null) return;
        int primary = spec.primary;
        int fill = ThemeEngine.withAlpha(
                ThemeEngine.blend(spec.surfaceHigh, primary, spec.dark ? 0.05f : 0.03f),
                spec.dark ? 0xBC : 0xCE);
        int strokeCol = focused
                ? ThemeEngine.blend(primary, spec.bg, 0.35f)
                : ThemeEngine.blend(colorText, colorBg, 0.50f);
        GradientDrawable gd = UiKit.roundRect(fill, strokeCol, dp(1.2f), dp(24));
        editor.setBackground(gd);
        editor.setTextColor(colorText);
        editor.setHintTextColor(ThemeEngine.blend(colorText, colorBg, 0.52f));
        editor.setAccent(primary);
    }

    /* ------------------------------------------------------------------ */
    /* Colours                                                            */
    /* ------------------------------------------------------------------ */

    private void selectTheme(ThemeEngine.ThemeSpec next) {
        if (next.id.equals(currentId)) return;
        currentId = next.id;
        spec = next;
        ThemeEngine.setThemeId(this, currentId);
        applyColors();
        haptic();
        if (anim) {
            // a tiny celebratory pulse on the header
            title.animate().cancel();
            title.setScaleX(0.97f);
            title.setScaleY(0.97f);
            title.animate().scaleX(1f).scaleY(1f).setDuration(420L)
                    .setInterpolator(UiKit.SPRING_SOFT).start();
        }
    }

    private void applyColors() {
        final int bg = spec.bg;
        final int text = ThemeEngine.textColor(spec);
        final int muted = ThemeEngine.mutedColor(spec);
        final int faint = ThemeEngine.faintColor(spec);
        final int primary = spec.primary;
        final int accentText = spec.dark ? ThemeEngine.blend(primary, 0xFFFFFFFF, 0.22f) : primary;
        colorBg = bg;
        colorText = text;
        colorMuted = muted;
        colorFaint = faint;

        pageRoot.setBackgroundColor(bg);
        backdrop.setSpec(spec, anim && lastSavedDirty != null);
        scroll.setBackgroundColor(Color.TRANSPARENT);
        root.setBackgroundColor(Color.TRANSPARENT);

        title.setTextColor(text);
        subtitle.setTextColor(ThemeEngine.blend(muted, primary, 0.35f));
        lead.setTextColor(muted);
        int secCol = ThemeEngine.blend(muted, primary, 0.45f);
        secDark.setTextColor(secCol);
        secLight.setTextColor(secCol);
        back.setColor(text);
        paletteBadge.setPalette(spec, anim && lastSavedDirty != null);

        // footer link pill
        footer.setTextColor(ThemeEngine.blend(text, primary, 0.28f));
        footer.setBackground(UiKit.roundRect(
                ThemeEngine.withAlpha(ThemeEngine.blend(spec.surfaceHigh, primary, 0.05f), spec.dark ? 0x9E : 0xB4),
                ThemeEngine.withAlpha(ThemeEngine.blend(text, bg, 0.16f), 0xFF),
                dp(1f), dp(26)));

        tabs.setPalette(spec);
        tabs.setActive(activeTab, false);

        promptHeading.setTextColor(text);
        promptBody.setTextColor(muted);
        counter.setTextColor(faint);
        promptNote.setTextColor(faint);
        styleEditor(editor != null && editor.hasFocus());

        if (btnSave != null) {
            btnSave.setBackground(UiKit.roundRect(primary, 0, 0, dp(26)));
            btnSave.setTextColor(ThemeEngine.onColor(primary));
        }
        if (btnClear != null) {
            int fill = ThemeEngine.withAlpha(
                    ThemeEngine.blend(spec.surfaceHigh, text, spec.dark ? 0.07f : 0.04f),
                    spec.dark ? 0xB8 : 0xCC);
            btnClear.setBackground(UiKit.roundRect(fill,
                    ThemeEngine.withAlpha(ThemeEngine.blend(text, bg, 0.20f), 0xFF), dp(1f), dp(26)));
            btnClear.setTextColor(text);
        }
        lastSavedDirty = null;
        updatePromptStatus();

        try {
            Window window = getWindow();
            window.setBackgroundDrawable(new ColorDrawable(bg));
            window.setStatusBarColor(bg);
            window.setNavigationBarColor(bg);
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController c = window.getInsetsController();
                if (c != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    c.setSystemBarsAppearance(spec.dark ? 0 : mask, mask);
                }
            } else {
                View decor = window.getDecorView();
                int flags = decor.getSystemUiVisibility();
                int lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                decor.setSystemUiVisibility(spec.dark ? (flags & ~lightFlags) : (flags | lightFlags));
            }
        } catch (Throwable ignored) {
        }

        for (ThemeCardView card : cards) {
            card.setSelectionStyle(card.getSpec().id.equals(currentId), primary, spec.dark);
        }
        if (editor != null) editor.setHintTextColor(ThemeEngine.blend(text, bg, 0.52f));
    }

    /* ------------------------------------------------------------------ */
    /* Lifecycle & transitions                                            */
    /* ------------------------------------------------------------------ */

    @Override
    protected void onPause() {
        super.onPause();
        if (editor != null && editor.isTypewriting()) {
            editor.completeTyping();
        }
        if (promptDirty && promptWatcherReady && editor != null) {
            PromptStore.set(this, editor.getText().toString());
            promptDirty = false;
            updatePromptStatus();
        }
    }

    private void openChannel() {
        haptic();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(CHANNEL_URL)));
        } catch (Throwable t) {
            Toast.makeText(this, CHANNEL_HANDLE, Toast.LENGTH_SHORT).show();
        }
    }

    private int animRes(String name) {
        try {
            return getResources().getIdentifier(name, "anim", getPackageName());
        } catch (Throwable t) {
            return 0;
        }
    }

    private void finishExpressive() {
        if (finishing) return;
        finishing = true;
        if (editor != null && editor.isTypewriting()) editor.completeTyping();
        if (promptDirty && promptWatcherReady && editor != null) {
            PromptStore.set(this, editor.getText().toString());
            promptDirty = false;
        }
        final boolean doAnim = anim;
        if (doAnim) {
            try {
                int out = animRes("ps_activity_out");
                pageRoot.animate().cancel();
                pageRoot.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f)
                        .setDuration(180L).setInterpolator(UiKit.EMPHASIZED)
                        .withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                reallyFinish(out);
                            }
                        }).start();
                pageRoot.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing()) reallyFinish(out);
                    }
                }, 360L);
                return;
            } catch (Throwable ignored) {
            }
        }
        reallyFinish(animRes("ps_activity_out"));
    }

    private void reallyFinish(int outAnim) {
        if (isFinishing()) return;
        finish();
        try {
            int out = outAnim != 0 ? outAnim : android.R.anim.fade_out;
            overridePendingTransition(0, out);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onBackPressed() {
        finishExpressive();
    }

    /* ------------------------------------------------------------------ */
    /* Custom widgets                                                     */
    /* ------------------------------------------------------------------ */

    /** Minimal back chevron drawn natively (no emoji, no icon assets). */
    private static final class BackButton extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float density;
        private int color = 0xFFF2F4F8;
        private boolean pressed;

        BackButton(Context context) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(2.1f * density);
            setClickable(true);
            setFocusable(true);
            setContentDescription("Назад");
        }

        void setColor(int c) {
            color = c;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int a = event.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                pressed = true;
                invalidate();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                pressed = false;
                invalidate();
            }
            return super.onTouchEvent(event);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w / 2f;
            float cy = h / 2f;
            float d = density;
            if (pressed) {
                bg.setStyle(Paint.Style.FILL);
                bg.setColor(color);
                bg.setAlpha(28);
                canvas.drawCircle(cx, cy, Math.min(w, h) * 0.42f, bg);
            }
            path.reset();
            path.moveTo(cx + 3f * d, cy - 7f * d);
            path.lineTo(cx - 4f * d, cy);
            path.lineTo(cx + 3f * d, cy + 7f * d);
            paint.setColor(color);
            canvas.drawPath(path, paint);
        }
    }

    /** Three tonal dots in a glass badge that bounce when the theme changes. */
    private final class PaletteBadge extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private int c1, c2, c3, cGlass, cBorder;
        private float bounce = 1f;

        PaletteBadge(Context context) {
            super(context);
            d = context.getResources().getDisplayMetrics().density;
            ThemeEngine.ThemeSpec sp = spec != null ? spec : ThemeEngine.THEMES[0];
            setPalette(sp, false);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setPalette(ThemeEngine.ThemeSpec sp, boolean animate) {
            c1 = sp.primary;
            c2 = ThemeEngine.blend(sp.tertiary, sp.surface, 0.25f);
            c3 = ThemeEngine.blend(sp.primary, sp.secondary, 0.5f);
            cGlass = ThemeEngine.withAlpha(ThemeEngine.blend(sp.surfaceHigh, sp.primary, 0.04f), sp.dark ? 0xA8 : 0xB8);
            cBorder = ThemeEngine.withAlpha(ThemeEngine.blend(ThemeEngine.textColor(sp), sp.bg, 0.15f), 0xFF);
            if (animate && anim) pulse();
            invalidate();
        }

        void pulse() {
            if (!anim) return;
            ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
            va.setDuration(620L);
            va.addUpdateListener(a -> {
                bounce = (Float) a.getAnimatedValue();
                invalidate();
            });
            va.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w / 2f;
            float cy = h / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(cGlass);
            canvas.drawCircle(cx, cy, Math.min(w, h) / 2f - d, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, d));
            paint.setColor(cBorder);
            canvas.drawCircle(cx, cy, Math.min(w, h) / 2f - d * 1.5f, paint);

            int[] cols = {c1, c2, c3};
            float baseX = cx - 10.5f * d;
            for (int i = 0; i < 3; i++) {
                float local = Math.max(0f, Math.min(1f, bounce * 1.5f - i * 0.14f));
                float s = 0.78f + 0.22f * UiKit.SPRING_SOFT.getInterpolation(local);
                if (bounce >= 1f || bounce <= 0f) s = 1f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(cols[i]);
                canvas.drawCircle(baseX + i * 10.5f * d, cy, 4.6f * d * s, paint);
            }
        }
    }

    /** Rounded segmented control with a spring-driven sliding indicator. */
    private final class SegmentedTabs extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final String[] labels = {"Темы", "Промпт"};
        private final Typeface bold = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final float d;
        private final float scaledDensity;
        private TabListener listener;
        private int active = 0;
        private float pos = 0f;
        private ValueAnimator animator;
        private int pressedIndex = -1;
        private int cFill, cStroke, cIndicator, cOnIndicator, cIdle;

        SegmentedTabs(Context context) {
            super(context);
            d = context.getResources().getDisplayMetrics().density;
            scaledDensity = context.getResources().getDisplayMetrics().scaledDensity;
            setClickable(true);
            setFocusable(true);
            setContentDescription("Разделы: Темы, Промпт");
            ThemeEngine.ThemeSpec sp = spec != null ? spec : ThemeEngine.THEMES[0];
            setPalette(sp);
        }

        void setListener(TabListener l) {
            listener = l;
        }

        void setPalette(ThemeEngine.ThemeSpec sp) {
            boolean dark = sp.dark;
            int text = ThemeEngine.textColor(sp);
            cFill = ThemeEngine.withAlpha(ThemeEngine.blend(sp.surfaceHigh, sp.primary, 0.04f), dark ? 0xA6 : 0xBC);
            cStroke = ThemeEngine.withAlpha(ThemeEngine.blend(text, sp.bg, 0.16f), 0xFF);
            cIndicator = sp.primary;
            cOnIndicator = ThemeEngine.onColor(sp.primary);
            cIdle = ThemeEngine.mutedColor(sp);
            textPaint.setTypeface(bold);
            invalidate();
        }

        void setActive(int index, boolean animate) {
            active = Math.max(0, Math.min(1, index));
            float target = active;
            if (animator != null) animator.cancel();
            if (!animate || !anim) {
                pos = target;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(pos, target);
            animator.setDuration(520L);
            animator.setInterpolator(UiKit.SPRING_SOFT);
            animator.addUpdateListener(a -> {
                float v = (Float) a.getAnimatedValue();
                pos = v < 0f ? 0f : (v > 1f ? 1f : v);
                invalidate();
            });
            animator.start();
        }

        private int indexAt(float x) {
            return x >= getWidth() / 2f ? 1 : 0;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec);
            int h = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(heightSpec) : Math.round(54f * d);
            setMeasuredDimension(w, h);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressedIndex = indexAt(event.getX());
                    animate().cancel();
                    animate().scaleX(0.985f).scaleY(0.985f).setDuration(100L)
                            .setInterpolator(UiKit.EMPHASIZED).start();
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (pressedIndex >= 0 && indexAt(event.getX()) != pressedIndex) {
                        pressedIndex = -1;
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    int idx = indexAt(event.getX());
                    int was = pressedIndex;
                    pressedIndex = -1;
                    animate().cancel();
                    animate().scaleX(1f).scaleY(1f).setDuration(320L)
                            .setInterpolator(UiKit.SPRING_FAST).start();
                    if (was == idx) {
                        performClick();
                        try {
                            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        } catch (Throwable ignored) {
                        }
                        if (listener != null) listener.onTabSelected(idx);
                    }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    pressedIndex = -1;
                    animate().cancel();
                    animate().scaleX(1f).scaleY(1f).setDuration(220L)
                            .setInterpolator(UiKit.EMPHASIZED).start();
                    invalidate();
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h / 2f;
            float inset = 0.75f * d;

            // container
            rect.set(inset, inset, w - inset, h - inset);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(cFill);
            canvas.drawRoundRect(rect, r, r, fillPaint);
            fillPaint.setStyle(Paint.Style.STROKE);
            fillPaint.setStrokeWidth(Math.max(1f, d));
            fillPaint.setColor(cStroke);
            canvas.drawRoundRect(rect, r, r, fillPaint);

            // sliding indicator
            float pad = 4.5f * d;
            float segW = (w - pad * 2f) / 2f;
            float left = pad + pos * segW;
            rect.set(left, pad, left + segW, h - pad);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(cIndicator);
            canvas.drawRoundRect(rect, (h - pad * 2f) / 2f, (h - pad * 2f) / 2f, fillPaint);

            // labels with colour cross-fade
            textPaint.setTextSize(15f * scaledDensity);
            textPaint.setTypeface(bold);
            textPaint.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float base = h / 2f - (fm.ascent + fm.descent) / 2f;
            for (int i = 0; i < 2; i++) {
                float closeness = 1f - Math.min(1f, Math.abs(pos - i));
                int col = ThemeEngine.blend(cIdle, cOnIndicator, closeness);
                textPaint.setColor(col);
                textPaint.setAlpha((int) (255 * (0.72f + 0.28f * closeness)));
                float cx = pad + segW * (i + 0.5f);
                float lift = (i == active) ? -0.4f * d : 0f;
                canvas.drawText(labels[i], cx, base + lift, textPaint);
            }
            fillPaint.setStyle(Paint.Style.FILL);
            textPaint.setAlpha(255);
        }
    }
}
