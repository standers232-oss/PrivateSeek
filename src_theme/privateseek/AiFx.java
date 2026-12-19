package privateseek;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.lang.reflect.Field;
import java.util.Locale;

/**
 * Tracks chat-request progress from the smali hooks (request start + SSE
 * events) and drives the AiFxView animation layer.
 */
public final class AiFx {
    private static final String TAG = "privateseek";
    private static final int PHASE_NONE = 0;
    private static final int PHASE_THINK = 1;
    private static final int PHASE_WRITE = 2;
    private static final int PHASE_SEARCH = 3;

    private static final long CONNECT_TIMEOUT_MS = 9000L;
    private static final long IDLE_TIMEOUT_MS = 45000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static AiFxView view;

    private static boolean active;
    private static boolean finishing;
    private static boolean gotSse;
    private static int phase = PHASE_NONE;
    private static int basePhase = PHASE_THINK;
    private static long lastEventAt;

    private static final Runnable hideNow = new Runnable() {
        @Override
        public void run() {
            hideView();
        }
    };

    private static final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            long idle = SystemClock.uptimeMillis() - lastEventAt;
            long limit = gotSse ? IDLE_TIMEOUT_MS : CONNECT_TIMEOUT_MS;
            if (idle >= limit) {
                hideView();
            } else {
                MAIN.postDelayed(this, Math.max(250L, limit - idle + 60L));
            }
        }
    };

    private AiFx() {
    }

    public static void attach(final AiFxView v) {
        view = v;
        if (active && phase != PHASE_NONE) v.show(phase);
    }

    public static void detach(final AiFxView v) {
        if (view == v) view = null;
    }

    private static boolean onMain() {
        return Looper.myLooper() == Looper.getMainLooper();
    }

    /** Hooked at the start of n04.e: a chat request is about to be sent. */
    public static void onRequest(final Object request) {
        if (onMain()) {
            handleRequest(request);
        } else {
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    handleRequest(request);
                }
            });
        }
    }

    private static boolean readThinking(Object request) {
        if (request == null) return true;
        try {
            Field f = request.getClass().getDeclaredField("e");
            if (f.getType() == boolean.class) {
                f.setAccessible(true);
                return f.getBoolean(request);
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private static void handleRequest(Object request) {
        try {
            MAIN.removeCallbacks(hideNow);
            MAIN.removeCallbacks(watchdog);
            boolean thinking = readThinking(request);
            basePhase = thinking ? PHASE_THINK : PHASE_WRITE;
            phase = basePhase;
            active = true;
            finishing = false;
            gotSse = false;
            lastEventAt = SystemClock.uptimeMillis();
            if (view != null) view.show(phase);
            MAIN.postDelayed(watchdog, CONNECT_TIMEOUT_MS);
        } catch (Throwable t) {
            Log.w(TAG, "onRequest failed", t);
        }
    }

    /** Hooked in wza.<init>(eventName, dataJson): every incoming SSE event. */
    public static void onSse(final String name, final String data) {
        if (onMain()) {
            handleSse(name, data);
        } else {
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    handleSse(name, data);
                }
            });
        }
    }

    private static void handleSse(String name, String data) {
        try {
            if (!active || finishing) return;
            long now = SystemClock.uptimeMillis();
            boolean delta = name == null || name.length() == 0;
            if (delta) {
                gotSse = true;
                lastEventAt = now;
                int next = classifyDelta(data);
                if (next != PHASE_NONE && next != phase) {
                    phase = next;
                    if (view != null) view.show(phase);
                }
                scheduleWatchdog();
                return;
            }
            if ("ready".equals(name)) {
                gotSse = true;
                lastEventAt = now;
                if (phase == PHASE_NONE) phase = basePhase;
                if (view != null) view.show(phase);
                scheduleWatchdog();
            } else if ("finish".equals(name) || "close".equals(name)) {
                finishing = true;
                MAIN.removeCallbacks(watchdog);
                MAIN.removeCallbacks(hideNow);
                MAIN.postDelayed(hideNow, "finish".equals(name) ? 520L : 240L);
            } else if ("error".equals(name)) {
                finishing = true;
                MAIN.removeCallbacks(watchdog);
                MAIN.removeCallbacks(hideNow);
                MAIN.postDelayed(hideNow, 900L);
            } else {
                // title, toast, hint, update_chat_status, update_session, ...
                gotSse = true;
                lastEventAt = now;
                scheduleWatchdog();
            }
        } catch (Throwable t) {
            Log.w(TAG, "onSse failed", t);
        }
    }

    private static void scheduleWatchdog() {
        MAIN.removeCallbacks(watchdog);
        long idle = SystemClock.uptimeMillis() - lastEventAt;
        long limit = gotSse ? IDLE_TIMEOUT_MS : CONNECT_TIMEOUT_MS;
        MAIN.postDelayed(watchdog, Math.max(250L, limit - idle + 60L));
    }

    private static void hideView() {
        active = false;
        finishing = false;
        phase = PHASE_NONE;
        MAIN.removeCallbacks(watchdog);
        MAIN.removeCallbacks(hideNow);
        if (view != null) view.hide();
    }

    private static int phaseForToken(String token) {
        if ("THINK".equals(token)) return PHASE_THINK;
        if ("RESPONSE".equals(token) || "TEMPLATE_RESPONSE".equals(token)) return PHASE_WRITE;
        if ("SEARCH".equals(token) || "TOOL_SEARCH".equals(token)
                || "TOOL_FIND".equals(token) || "READ_LINK".equals(token)) return PHASE_SEARCH;
        return PHASE_NONE;
    }

    /**
     * Inspects a delta event payload ({"p": path, "o": op, "v": value}) and
     * picks the fragment type that was most recently introduced, so phases
     * follow THINK -> SEARCH -> WRITE transitions.
     */
    private static int classifyDelta(String data) {
        if (data == null || data.length() == 0) return PHASE_NONE;
        try {
            JSONObject obj = new JSONObject(data);
            String path = obj.optString("p", "");
            Object v = obj.opt("v");
            String val = v == null ? "" : String.valueOf(v);
            StringBuilder hay = new StringBuilder(val.length() + 16);
            hay.append(path).append(' ').append(val);
            String s = hay.toString();
            String[] tokens = {"REQUEST", "THINK", "TEMPLATE_RESPONSE", "RESPONSE",
                    "TOOL_SEARCH", "TOOL_FIND", "READ_LINK", "SEARCH"};
            int bestIdx = -1;
            int bestPhase = PHASE_NONE;
            for (int i = 0; i < tokens.length; i++) {
                int idx = lastQuotedToken(s, tokens[i]);
                if (idx > bestIdx) {
                    bestIdx = idx;
                    bestPhase = phaseForToken(tokens[i]);
                }
            }
            if (bestIdx < 0 && path != null) {
                String low = path.toLowerCase(Locale.US);
                if (low.contains("search")) return PHASE_SEARCH;
            }
            return bestPhase;
        } catch (Throwable t) {
            return PHASE_NONE;
        }
    }

    /** Finds the last occurrence of "TOKEN" that is not an escaped JSON string. */
    private static int lastQuotedToken(String s, String token) {
        String needle = "\"" + token + "\"";
        int from = 0;
        int found = -1;
        while (true) {
            int idx = s.indexOf(needle, from);
            if (idx < 0) break;
            boolean escaped = idx > 0 && s.charAt(idx - 1) == '\\';
            if (!escaped) found = idx;
            from = idx + needle.length();
        }
        return found;
    }
}
