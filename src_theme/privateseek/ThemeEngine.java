package privateseek;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.IdentityHashMap;

/**
 * Native theme engine for the privateseek mod.
 * It overrides DeepSeek's Compose Material color scheme (obfuscated class "d53")
 * and the in-app custom palette (obfuscated class "us3" with its sub-palettes)
 * according to the theme chosen in the native ThemeActivity.
 */
public final class ThemeEngine {
    public static final String PREFS = "privateseek";
    public static final String KEY_THEME = "theme";
    public static final String DEFAULT_THEME = "dark_blur";
    private static final String TAG = "privateseek";

    private static final String[] RS3 = {"a", "b", "c", "d", "e", "f"};
    private static final String[] FX = {"a", "b", "c", "d"};
    private static final String[] QS3 = {"a", "b", "c", "d", "e", "f", "g", "h", "i", "j"};
    private static final String[] SS3 = {"a", "b", "c", "d", "e", "f", "g", "h"};
    private static final String[] U22 = {"a", "b", "c"};

    private static final IdentityHashMap<Object, String> APPLIED = new IdentityHashMap<Object, String>();
    private static Constructor<?> schemeCtor;
    private static String cachedSchemeId;
    private static Object cachedScheme;
    private static Context appContext;

    public static void setContext(Context ctx) {
        if (ctx != null) appContext = ctx.getApplicationContext();
    }

    public static final class ThemeSpec {
        public final String id;
        public final String name;
        public final String desc;
        public final boolean dark;
        public final int bg;
        public final int surface;
        public final int surfaceHigh;
        public final int primary;
        public final int primaryHover;
        public final int secondary;
        public final int tertiary;

        ThemeSpec(String id, String name, String desc, boolean dark,
                  int bg, int surface, int surfaceHigh,
                  int primary, int primaryHover, int secondary, int tertiary) {
            this.id = id;
            this.name = name;
            this.desc = desc;
            this.dark = dark;
            this.bg = bg;
            this.surface = surface;
            this.surfaceHigh = surfaceHigh;
            this.primary = primary;
            this.primaryHover = primaryHover;
            this.secondary = secondary;
            this.tertiary = tertiary;
        }
    }

    public static final ThemeSpec[] THEMES = new ThemeSpec[]{
            new ThemeSpec("dark_blur", "Полночь", "Тёмно-синий фон и мягкий синий акцент",
                    true, 0xFF0B0D12, 0xFF12151C, 0xFF1A1F2A, 0xFF4D6BFE, 0xFF6E88FF, 0xFF8B93A7, 0xFF7DD3FC),
            new ThemeSpec("oled", "AMOLED", "Чистый чёрный фон — экономит батарею на OLED",
                    true, 0xFF000000, 0xFF07080A, 0xFF101216, 0xFF4D6BFE, 0xFF7C93FF, 0xFF8A90A2, 0xFF22D3EE),
            new ThemeSpec("graphite", "Графит", "Нейтральные серые тона и светлый акцент",
                    true, 0xFF0E0F11, 0xFF16181C, 0xFF202329, 0xFFE8EBF0, 0xFFFFFFFF, 0xFF9BA1AE, 0xFFC4C9D4),
            new ThemeSpec("forest", "Хвоя", "Глубокий зелёный с мятным акцентом",
                    true, 0xFF0B1512, 0xFF10201B, 0xFF162B25, 0xFF4ECDA4, 0xFF74E3C0, 0xFF86A69B, 0xFFA7C4B8),
            new ThemeSpec("ocean", "Море", "Тёмно-синий с лазурным акцентом",
                    true, 0xFF07131F, 0xFF0B1F31, 0xFF112C44, 0xFF49B6F5, 0xFF7FD0FF, 0xFF7E9CB5, 0xFF5EE0C8),
            new ThemeSpec("rose", "Роза", "Пыльная роза на тёмном фоне",
                    true, 0xFF151014, 0xFF1E161C, 0xFF2B2028, 0xFFF28BA8, 0xFFFFB3C8, 0xFFB79AA6, 0xFFD9B48F),
            new ThemeSpec("paper", "Бумага", "Тёплый светлый фон, как бумага",
                    false, 0xFFF6F3EC, 0xFFFFFFFF, 0xFFECE7DC, 0xFF3B5BDB, 0xFF2F4BC4, 0xFF6B7280, 0xFF0F766E),
            new ThemeSpec("mist", "Туман", "Прохладный светлый интерфейс",
                    false, 0xFFF2F4F8, 0xFFFFFFFF, 0xFFE4E8F0, 0xFF1F2937, 0xFF111827, 0xFF6B7280, 0xFF2563EB),
            new ThemeSpec("plum", "Слива", "Тёмный аметист и персиковый акцент",
                    true, 0xFF120E18, 0xFF1A1422, 0xFF261E32, 0xFFC59BFF, 0xFFDCC0FF, 0xFFB0A2C0, 0xFFFFB59E),
            new ThemeSpec("glacier", "Лёд", "Светлое стекло и ледяной голубой",
                    false, 0xFFEFF4FA, 0xFFF8FBFF, 0xFFDDE8F5, 0xFF2563EB, 0xFF1D4ED8, 0xFF5B6B82, 0xFF0E9F9A)
    };

    private ThemeEngine() {
    }

    public static ThemeSpec getSpec(String id) {
        if (id != null) {
            for (int i = 0; i < THEMES.length; i++) {
                if (THEMES[i].id.equals(id)) return THEMES[i];
            }
        }
        return THEMES[0];
    }

    public static String getThemeId(Context ctx) {
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            return sp.getString(KEY_THEME, DEFAULT_THEME);
        } catch (Throwable t) {
            return DEFAULT_THEME;
        }
    }

    public static void setThemeId(Context ctx, String id) {
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_THEME, id).apply();
        } catch (Throwable t) {
            Log.w(TAG, "setThemeId failed", t);
        }
    }

    private static ThemeSpec currentSpec() {
        try {
            Context ctx = appContext != null ? appContext : currentContext();
            if (ctx != null) return getSpec(getThemeId(ctx));
        } catch (Throwable ignored) {
        }
        return THEMES[0];
    }

    private static Context currentContext() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            try {
                Object app = at.getMethod("currentApplication").invoke(null);
                if (app instanceof Context) return (Context) app;
            } catch (Throwable ignored) {
            }
            try {
                Object app = at.getMethod("getApplication").invoke(thread);
                if (app instanceof Context) return (Context) app;
            } catch (Throwable ignored) {
            }
            Field bound = at.getDeclaredField("mBoundApplication");
            bound.setAccessible(true);
            Object bind = bound.get(thread);
            if (bind != null) {
                Field appField = bind.getClass().getDeclaredField("app");
                appField.setAccessible(true);
                Object app = appField.get(bind);
                if (app instanceof Context) return (Context) app;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Hooked into DeepSeekTheme: chooses dark/light mode according to the selected theme. */
    public static boolean forceDark(boolean original) {
        try {
            return currentSpec().dark;
        } catch (Throwable t) {
            return original;
        }
    }

    public static int blend(int c1, int c2, float t) {
        float u = 1f - t;
        int r = (int) (((c1 >> 16) & 255) * u + ((c2 >> 16) & 255) * t + 0.5f);
        int g = (int) (((c1 >> 8) & 255) * u + ((c2 >> 8) & 255) * t + 0.5f);
        int b = (int) ((c1 & 255) * u + (c2 & 255) * t + 0.5f);
        return 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static int luminance(int c) {
        return (int) (0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255));
    }

    public static int onColor(int c) {
        return luminance(c) > 150 ? 0xFF0A0C10 : 0xFFFFFFFF;
    }

    /** Replaces only the alpha channel of an ARGB colour. */
    public static int withAlpha(int c, int alpha) {
        return ((alpha & 0xFF) << 24) | (c & 0x00FFFFFF);
    }

    /** M3 "container" tone for an accent: saturated accent softened toward the background. */
    public static int container(ThemeSpec sp, int accent) {
        return blend(accent, sp.bg, sp.dark ? 0.72f : 0.80f);
    }

    public static int onContainer(ThemeSpec sp, int accent) {
        return sp.dark ? blend(accent, 0xFFFFFFFF, 0.78f) : blend(accent, 0xFF000000, 0.30f);
    }

    /** Primary text colour that sits on a theme background. */
    public static int textColor(ThemeSpec sp) {
        return sp.dark ? 0xFFF2F4F8 : 0xFF15171C;
    }

    public static int mutedColor(ThemeSpec sp) {
        return blend(textColor(sp), sp.bg, 0.40f);
    }

    public static int faintColor(ThemeSpec sp) {
        return blend(textColor(sp), sp.bg, 0.58f);
    }

    private static long color(int argb) {
        return ((long) argb) << 32;
    }

    /* ---------------- custom DeepSeek palette (us3) ---------------- */

    /** Hooked into DeepSeekTheme: mutates the shared us3 palette object in place. */
    public static Object applyPalette(Object palette) {
        if (palette == null) return null;
        try {
            ThemeSpec sp = currentSpec();
            synchronized (APPLIED) {
                if (sp.id.equals(APPLIED.get(palette))) return palette;
            }
            Class<?> c = palette.getClass();
            Object rs3 = getField(c, "a").get(palette);
            Object u22 = getField(c, "c").get(palette);
            Object qs3 = getField(c, "d").get(palette);
            Object fx = getField(c, "e").get(palette);
            Object ss3 = getField(c, "g").get(palette);

            boolean dark = sp.dark;
            int text = textColor(sp);
            int muted = blend(text, sp.bg, 0.38f);
            int outlineStrong = blend(sp.surfaceHigh, text, dark ? 0.24f : 0.22f);
            int inset = blend(sp.surfaceHigh, text, dark ? 0.08f : 0.07f);
            int primaryContainer = blend(sp.primary, sp.bg, dark ? 0.72f : 0.80f);
            // Glass: backgrounds and surfaces keep a slice of transparency so the
            // blurred ambient backdrop behind the Compose tree shows through them.
            int aBg = dark ? 0xD6 : 0xE2;
            int aSurface = dark ? 0xC4 : 0xCF;
            int aSurfaceHigh = dark ? 0xD2 : 0xDE;
            int glassBg = withAlpha(blend(sp.bg, sp.primary, dark ? 0.035f : 0.02f), aBg);
            int glassSurface = withAlpha(blend(sp.surface, sp.primary, dark ? 0.03f : 0.015f), aSurface);
            int glassSurfaceHigh = withAlpha(blend(sp.surfaceHigh, sp.primary, dark ? 0.04f : 0.02f), aSurfaceHigh);

            write(rs3, RS3, new int[]{
                    muted,
                    blend(text, sp.bg, 0.52f),
                    blend(text, sp.bg, 0.64f),
                    blend(text, sp.bg, 0.14f),
                    text,
                    blend(text, sp.bg, 0.70f)
            });
            write(fx, FX, new int[]{
                    sp.primary,
                    sp.primaryHover,
                    primaryContainer,
                    blend(sp.primary, sp.bg, 0.58f)
            });
            write(qs3, QS3, new int[]{
                    glassSurfaceHigh,
                    glassSurface,
                    glassBg,
                    outlineStrong,
                    inset,
                    outlineStrong,
                    withAlpha(blend(sp.bg, sp.surface, 0.65f), dark ? 0xCC : 0xD8),
                    glassSurfaceHigh,
                    inset,
                    glassSurface
            });
            write(ss3, SS3, new int[]{
                    inset,
                    outlineStrong,
                    outlineStrong,
                    0x00FFFFFF,
                    outlineStrong,
                    outlineStrong,
                    dark ? 0x29FFFFFF : 0x14000000,
                    dark ? 0x14FFFFFF : 0x0A000000
            });
            write(u22, U22, new int[]{
                    dark ? 0x99000000 : 0x3D000000,
                    dark ? 0x0AFFFFFF : 0x05000000,
                    dark ? 0x1AFFFFFF : 0x0D000000
            });
            synchronized (APPLIED) {
                APPLIED.put(palette, sp.id);
            }
        } catch (Throwable t) {
            Log.w(TAG, "applyPalette failed", t);
        }
        return palette;
    }

    private static Field getField(Class<?> c, String name) throws Exception {
        try {
            Field f = c.getField(name);
            f.setAccessible(true);
            return f;
        } catch (NoSuchFieldException e) {
            Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        }
    }

    private static void write(Object target, String[] names, int[] argb) {
        Class<?> c = target.getClass();
        for (int i = 0; i < names.length; i++) {
            try {
                Field f = getField(c, names[i]);
                f.setLong(target, color(argb[i]));
            } catch (Throwable t) {
                // Keep going: a single unexpected field must not leave the whole palette half-applied.
                Log.w(TAG, "write " + names[i] + " failed", t);
            }
        }
    }

    /* ---------------- Material3 ColorScheme (d53) ---------------- */

    /** Hooked into DeepSeekTheme after d53 is created: returns the themed color scheme. */
    public static Object applyColorScheme(Object original) {
        ThemeSpec sp = currentSpec();
        synchronized (ThemeEngine.class) {
            if (cachedScheme != null && sp.id.equals(cachedSchemeId)) return cachedScheme;
            try {
                Object built = buildScheme(sp);
                if (built != null) {
                    cachedScheme = built;
                    cachedSchemeId = sp.id;
                    return built;
                }
            } catch (Throwable t) {
                Log.w(TAG, "applyColorScheme failed", t);
            }
        }
        return original;
    }

    private static Constructor<?> schemeCtor() throws Exception {
        if (schemeCtor == null) {
            Class<?> cls = Class.forName("d53");
            Class<?>[] sig = new Class<?>[48];
            for (int i = 0; i < 48; i++) sig[i] = Long.TYPE;
            Constructor<?> ctor = cls.getDeclaredConstructor(sig);
            ctor.setAccessible(true);
            schemeCtor = ctor;
        }
        return schemeCtor;
    }

    private static Object buildScheme(ThemeSpec sp) throws Exception {
        boolean dark = sp.dark;
        int text = textColor(sp);
        int onPrimary = onColor(sp.primary);
        int onSecondary = onColor(sp.secondary);
        int onTertiary = onColor(sp.tertiary);
        int primaryContainer = blend(sp.primary, sp.bg, dark ? 0.70f : 0.80f);
        int onPrimaryContainer = dark ? blend(sp.primary, 0xFFFFFFFF, 0.78f) : blend(sp.primary, 0xFF000000, 0.30f);
        int secondaryContainer = blend(sp.secondary, sp.bg, dark ? 0.72f : 0.80f);
        int onSecondaryContainer = dark ? blend(sp.secondary, 0xFFFFFFFF, 0.78f) : blend(sp.secondary, 0xFF000000, 0.30f);
        int tertiaryContainer = blend(sp.tertiary, sp.bg, dark ? 0.72f : 0.80f);
        int onTertiaryContainer = dark ? blend(sp.tertiary, 0xFFFFFFFF, 0.74f) : blend(sp.tertiary, 0xFF000000, 0.30f);
        int error = dark ? 0xFFFF6B6B : 0xFFB3261E;
        int errorContainer = blend(error, sp.bg, dark ? 0.74f : 0.84f);
        int highest = blend(sp.surfaceHigh, text, 0.06f);

        // M3 Expressive tonal surface ramp: levels are subtly tinted by the accent
        // and carry glass alpha so the ambient backdrop reads through the UI.
        int aBg = dark ? 0xD6 : 0xE2;
        int aSurf = dark ? 0xC4 : 0xCF;
        int aSurfHigh = dark ? 0xD2 : 0xDE;
        int aBright = dark ? 0xE8 : 0xF2;
        int aCont = dark ? 0xB8 : 0xC4;
        int aContHigh = dark ? 0xC6 : 0xD2;
        int aContHighest = dark ? 0xD6 : 0xE0;
        int aContLow = dark ? 0xB0 : 0xBC;
        int aContLowest = dark ? 0xCC : 0xD8;
        int bgGlass = withAlpha(blend(sp.bg, sp.primary, dark ? 0.035f : 0.02f), aBg);
        int surfGlass = withAlpha(blend(sp.surface, sp.primary, dark ? 0.03f : 0.015f), aSurf);
        int surfHighGlass = withAlpha(blend(sp.surfaceHigh, sp.primary, dark ? 0.04f : 0.02f), aSurfHigh);
        int surfaceBright = withAlpha(blend(sp.surfaceHigh, text, dark ? 0.07f : 0.0f), aBright);
        int surfaceContainer = withAlpha(blend(sp.surface, sp.primary, dark ? 0.05f : 0.03f), aCont);
        int surfaceContainerHigh = withAlpha(blend(sp.surfaceHigh, sp.primary, dark ? 0.06f : 0.035f), aContHigh);
        int surfaceContainerHighest = withAlpha(blend(highest, sp.primary, dark ? 0.07f : 0.04f), aContHighest);
        int surfaceContainerLow = withAlpha(blend(sp.surface, sp.bg, 0.45f), aContLow);
        int surfaceContainerLowest = withAlpha(blend(sp.bg, sp.surface, 0.35f), aContLowest);

        int[] c = new int[]{
                sp.primary, onPrimary, primaryContainer, onPrimaryContainer, sp.primaryHover,
                sp.secondary, onSecondary, secondaryContainer, onSecondaryContainer,
                sp.tertiary, onTertiary, tertiaryContainer, onTertiaryContainer,
                bgGlass, text, surfGlass, text,
                surfHighGlass, blend(text, sp.bg, 0.35f), sp.primary,
                text, bgGlass,
                error, 0xFFFFFFFF, errorContainer, dark ? 0xFFFFDAD6 : 0xFF410002,
                blend(text, sp.bg, 0.55f), blend(text, sp.bg, 0.72f), 0xFF000000,
                surfaceBright, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest,
                surfaceContainerLow, surfaceContainerLowest,
                sp.primary, sp.primaryHover, onPrimary, onPrimary,
                sp.secondary, blend(sp.secondary, text, 0.15f), onSecondary, onSecondary,
                sp.tertiary, blend(sp.tertiary, text, 0.15f), onTertiary, onTertiary
        };
        Object[] boxed = new Object[48];
        for (int i = 0; i < 48; i++) boxed[i] = Long.valueOf(color(c[i]));
        return schemeCtor().newInstance(boxed);
    }
}
