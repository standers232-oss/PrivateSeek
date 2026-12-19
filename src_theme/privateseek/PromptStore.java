package privateseek;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.lang.reflect.Field;

/**
 * Stores the user's system prompt and injects it into outgoing chat requests.
 *
 * DeepSeek's chat completion API has no separate system field, so the prompt is
 * prepended to the user prompt inside a tiny marker block. The same markers are
 * stripped from decoded messages (SSE payloads and history fragments), so the
 * user only ever sees their own message in the UI.
 */
public final class PromptStore {
    public static final String PREFS = "privateseek";
    public static final String KEY_PROMPT = "system_prompt";
    public static final String KEY_WELCOME_SEEN = "welcome_seen";
    public static final int MAX_LEN = 4000;
    private static final String TAG = "privateseek";
    private static final String START = "<ps_system>";
    private static final String END = "</ps_system>";

    private static volatile Context appContext;
    private static volatile String cachedPrompt;
    private static volatile boolean cacheLoaded;

    private PromptStore() {
    }

    public static void setContext(Context ctx) {
        if (ctx != null) {
            appContext = ctx.getApplicationContext();
            cacheLoaded = false;
        }
    }

    private static Context resolve(Context ctx) {
        if (ctx != null) {
            Context app = ctx.getApplicationContext();
            return app != null ? app : ctx;
        }
        Context c = appContext;
        if (c != null) return c;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            try {
                Object app = at.getMethod("currentApplication").invoke(null);
                if (app instanceof Context) {
                    appContext = ((Context) app).getApplicationContext();
                    return appContext;
                }
            } catch (Throwable ignored) {
            }
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            try {
                Object app = at.getMethod("getApplication").invoke(thread);
                if (app instanceof Context) {
                    appContext = ((Context) app).getApplicationContext();
                    return appContext;
                }
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String clean(String value) {
        if (value == null) return "";
        String v = value.replace(START, "").replace(END, "").trim();
        if (v.length() > MAX_LEN) v = v.substring(0, MAX_LEN);
        return v;
    }

    public static String get(Context ctx) {
        try {
            if (cacheLoaded) {
                String cp = cachedPrompt;
                if (cp != null) return cp;
            }
            Context c = resolve(ctx);
            if (c == null) return "";
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String v = clean(sp.getString(KEY_PROMPT, ""));
            cachedPrompt = v;
            cacheLoaded = true;
            return v;
        } catch (Throwable t) {
            return "";
        }
    }

    public static boolean hasPrompt(Context ctx) {
        return get(ctx).length() > 0;
    }

    public static void set(Context ctx, String value) {
        try {
            String v = clean(value);
            cachedPrompt = v;
            cacheLoaded = true;
            Context c = resolve(ctx);
            if (c == null) return;
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_PROMPT, v).apply();
        } catch (Throwable t) {
            Log.w(TAG, "save prompt failed", t);
        }
    }

    public static boolean isWelcomeSeen(Context ctx) {
        try {
            Context c = resolve(ctx);
            if (c == null) return true;
            return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getBoolean(KEY_WELCOME_SEEN, false);
        } catch (Throwable t) {
            return true;
        }
    }

    public static void markWelcomeSeen(Context ctx) {
        try {
            Context c = resolve(ctx);
            if (c == null) return;
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_WELCOME_SEEN, true).apply();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Hooked at the start of the chat request dispatcher (n04.e). Receives
     * Ln12 (new chat / retry) or Le02 (edit message) and prefixes their prompt
     * field when a system prompt is configured.
     */
    public static void apply(Object request) {
        if (request == null) return;
        try {
            String name = request.getClass().getName();
            if (!"n12".equals(name) && !"e02".equals(name)) return;
            String sys = get(null);
            if (sys.length() == 0) return;
            Field promptField = request.getClass().getDeclaredField("c");
            promptField.setAccessible(true);
            Object raw = promptField.get(request);
            if (!(raw instanceof String)) return;
            String prompt = (String) raw;
            if (prompt.trim().length() == 0) return;
            if (prompt.startsWith(START)) return;
            String wrapped = START + "\n" + sys + "\n" + END + "\n\n" + prompt;
            promptField.set(request, wrapped);
        } catch (Throwable t) {
            Log.w(TAG, "prompt apply failed", t);
        }
    }

    private static int skipNewlines(String s, int from, int max, boolean escaped) {
        int i = from;
        int len = s.length();
        int count = 0;
        while (count < max && i < len) {
            char c = s.charAt(i);
            if (escaped && c == '\\' && i + 1 < len) {
                char n = s.charAt(i + 1);
                if (n == 'n') {
                    i += 2;
                    count++;
                    continue;
                }
                if (n == 'r' && i + 3 < len && s.charAt(i + 2) == '\\' && s.charAt(i + 3) == 'n') {
                    i += 4;
                    count++;
                    continue;
                }
                break;
            }
            if (c == '\r') {
                i++;
                if (i < len && s.charAt(i) == '\n') i++;
                count++;
            } else if (c == '\n') {
                i++;
                count++;
            } else {
                break;
            }
        }
        return i;
    }

    private static String removeBlocks(String text, boolean escaped) {
        if (text == null) return null;
        if (text.indexOf(START) < 0) return text;
        try {
            StringBuilder out = null;
            int i = 0;
            int len = text.length();
            while (true) {
                int a = text.indexOf(START, i);
                if (a < 0) break;
                int e = text.indexOf(END, a + START.length());
                if (e < 0) break;
                if (out == null) out = new StringBuilder(len);
                out.append(text, i, a);
                i = skipNewlines(text, e + END.length(), 2, escaped);
            }
            if (out == null) return text;
            out.append(text, i, len);
            return out.toString();
        } catch (Throwable t) {
            return text;
        }
    }

    /**
     * Removes injected system-prompt blocks from a raw JSON document before it
     * is parsed. Markers are plain ASCII, so they stay literal inside JSON
     * strings; everything up to the closing marker plus the two line breaks
     * that followed it is skipped, keeping the JSON valid.
     */
    public static String sanitizeJson(String json) {
        return removeBlocks(json, true);
    }

    /** Same marker removal for already decoded strings (history fragments). */
    public static String strip(String text) {
        return removeBlocks(text, false);
    }
}
