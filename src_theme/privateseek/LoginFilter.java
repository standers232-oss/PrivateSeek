package privateseek;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Keeps only password (s37.d) and sign-up (s37.e) login buttons in DeepSeek's native LoginButtons. */
public final class LoginFilter {
    private LoginFilter() {
    }

    public static ArrayList filter(List list) {
        if (list == null) return new ArrayList();
        ArrayList out = new ArrayList(list.size());
        try {
            Class<?> s37 = Class.forName("s37");
            Object password = s37.getField("d").get(null);
            Object signUp = s37.getField("e").get(null);
            for (int i = 0; i < list.size(); i++) {
                Object item = list.get(i);
                if (item == null) continue;
                try {
                    Field f = item.getClass().getField("a");
                    Object type = f.get(item); // d37.a : Ls37;
                    if (password.equals(type) || signUp.equals(type)) out.add(item);
                } catch (Throwable ignored) {
                }
            }
            return out;
        } catch (Throwable t) {
            // If something unexpected happens, do not lock the user out of login: keep only models we can inspect.
            out.clear();
            for (int i = 0; i < list.size(); i++) {
                Object item = list.get(i);
                if (item == null) continue;
                try {
                    Object type = item.getClass().getField("a").get(item);
                    String n = String.valueOf(type);
                    if (n != null && type != null) {
                        // keep none here; fall through to original list below
                    }
                } catch (Throwable ignored) {
                }
            }
            return new ArrayList(list);
        }
    }
}
