# -*- coding: utf-8 -*-
"""Patches native_decoded smali: login filter, theme engine hooks, overlay hooks,
system prompt injection/cleanup, AI animation SSE hooks, manifest activity.
Idempotent: a pair whose replacement is already present is skipped."""
import io, os, sys

ROOT = r'C:\Users\vederl\Desktop\privateseek\work'
DEC = os.path.join(ROOT, 'native_decoded')

def patch(path, pairs):
    s = io.open(path, encoding='utf-8').read()
    for i, (old, new, count, label) in enumerate(pairs):
        if new in s:
            print('skip (already patched)', os.path.relpath(path, DEC), label)
            continue
        n = s.count(old)
        if n != count:
            raise SystemExit('PATCH FAIL %s %s expected %d found %d\nOLD:\n%s' % (path, label, count, n, old))
        s = s.replace(old, new)
        print('patched', os.path.relpath(path, DEC), label, 'x', count)
    io.open(path, 'w', encoding='utf-8', newline='\n').write(s)

# 1. id0.smali: filter login buttons to password + sign up right after list construction loop ends
p = os.path.join(DEC, 'smali', 'id0.smali')
old = '''    :cond_2a
    move-object/from16 v20, v6
'''
new = '''    :cond_2a
    invoke-static {v2}, Lprivateseek/LoginFilter;->filter(Ljava/util/List;)Ljava/util/ArrayList;

    move-result-object v2

    move-object/from16 v20, v6
'''
patch(p, [(old, new, 1, 'login filter')])

# 2. ugb.smali: force theme mode, apply palette, apply Material color scheme
p = os.path.join(DEC, 'smali', 'ugb.smali')
old_dark = '''    :cond_28
    if-eqz v6, :cond_29
'''
new_dark = '''    :cond_28
    invoke-static {v6}, Lprivateseek/ThemeEngine;->forceDark(Z)Z

    move-result v6

    if-eqz v6, :cond_29
'''
old_pal = '''    :goto_1a
    sget-object v1, Ltgb;->a:Ld53;
'''
new_pal = '''    :goto_1a
    invoke-static {v0}, Lprivateseek/ThemeEngine;->applyPalette(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Lus3;

    sget-object v1, Ltgb;->a:Ld53;
'''
old_cs = '''    invoke-direct/range {v8 .. v104}, Ld53;-><init>(JJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJ)V
'''
new_cs = '''    invoke-direct/range {v8 .. v104}, Ld53;-><init>(JJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJ)V

    invoke-static {v8}, Lprivateseek/ThemeEngine;->applyColorScheme(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v8

    check-cast v8, Ld53;
'''
patch(p, [(old_dark, new_dark, 1, 'forceDark'), (old_pal, new_pal, 1, 'applyPalette'), (old_cs, new_cs, 1, 'applyColorScheme')])

# 3. MainActivity: attach overlay on create and refresh/recreate on resume
p = os.path.join(DEC, 'smali', 'com', 'deepseek', 'chat', 'MainActivity.smali')
old_create = '''    .line 109
    .line 110
    .line 111
    return-void
.end method

.method public final onNewIntent(Landroid/content/Intent;)V'''
new_create = '''    .line 109
    .line 110
    .line 111
    invoke-static {p0}, Lprivateseek/ThemeOverlay;->attach(Landroid/app/Activity;)V

    return-void
.end method

.method public final onNewIntent(Landroid/content/Intent;)V'''
old_resume = '''    .line 30
    .line 31
    .line 32
    return-void
.end method

.method public final q(ILx75;)V'''
new_resume = '''    .line 30
    .line 31
    .line 32
    invoke-static {p0}, Lprivateseek/ThemeOverlay;->onResume(Landroid/app/Activity;)V

    return-void
.end method

.method public final q(ILx75;)V'''
patch(p, [(old_create, new_create, 1, 'attach'), (old_resume, new_resume, 1, 'onResume')])

# 4. n04.e: inject system prompt into outgoing requests + notify AI animation layer.
p = os.path.join(DEC, 'smali', 'n04.smali')
old_e = '''.method public e(Lkx1;Ljava/lang/Long;)Ld80;
    .locals 9

    .line 1
'''
new_e = '''.method public e(Lkx1;Ljava/lang/Long;)Ld80;
    .locals 9

    invoke-static {p1}, Lprivateseek/PromptStore;->apply(Ljava/lang/Object;)V

    invoke-static {p1}, Lprivateseek/AiFx;->onRequest(Ljava/lang/Object;)V

    .line 1
'''
patch(p, [(old_e, new_e, 1, 'PromptStore.apply + AiFx.onRequest')])

# 5. wza.<init>(eventName, dataJson): every incoming SSE event.
p = os.path.join(DEC, 'smali', 'wza.smali')
old_wza = '''    .line 5
    .line 6
    iput-object p2, p0, Lwza;->b:Ljava/lang/String;

    .line 7
    .line 8
    return-void
.end method
'''
new_wza = '''    .line 5
    .line 6
    iput-object p2, p0, Lwza;->b:Ljava/lang/String;

    .line 7
    invoke-static {p1, p2}, Lprivateseek/AiFx;->onSse(Ljava/lang/String;Ljava/lang/String;)V

    .line 8
    return-void
.end method
'''
patch(p, [(old_wza, new_wza, 1, 'AiFx.onSse')])

# 6. eb6.b(serializer, rawJson): strip injected prompt block before JSON decoding.
p = os.path.join(DEC, 'smali_classes2', 'eb6.smali')
old_eb = '''.method public final b(Lal6;Ljava/lang/String;)Ljava/lang/Object;
    .locals 6

    .line 1
    new-instance v3, Lx0b;
'''
new_eb = '''.method public final b(Lal6;Ljava/lang/String;)Ljava/lang/Object;
    .locals 6

    invoke-static {p2}, Lprivateseek/PromptStore;->sanitizeJson(Ljava/lang/String;)Ljava/lang/String;

    move-result-object p2

    .line 1
    new-instance v3, Lx0b;
'''
patch(p, [(old_eb, new_eb, 1, 'PromptStore.sanitizeJson')])

# 7. hxa (REQUEST history fragment): strip marker block from the user content field.
p = os.path.join(DEC, 'smali', 'hxa.smali')
old_h1 = '''.method public synthetic constructor <init>(IILjava/lang/String;Ljava/lang/String;)V
    .locals 2

    .line 1
'''
new_h1 = '''.method public synthetic constructor <init>(IILjava/lang/String;Ljava/lang/String;)V
    .locals 2

    invoke-static {p4}, Lprivateseek/PromptStore;->strip(Ljava/lang/String;)Ljava/lang/String;

    move-result-object p4

    .line 1
'''
old_h2 = '''.method public constructor <init>(Ljava/lang/String;ILjava/lang/String;)V
    .locals 0

    .line 36
'''
new_h2 = '''.method public constructor <init>(Ljava/lang/String;ILjava/lang/String;)V
    .locals 0

    invoke-static {p3}, Lprivateseek/PromptStore;->strip(Ljava/lang/String;)Ljava/lang/String;

    move-result-object p3

    .line 36
'''
patch(p, [(old_h1, new_h1, 1, 'hxa synthetic strip'), (old_h2, new_h2, 1, 'hxa real strip')])

# 8. sxa (THINK fragment) and kxa (RESPONSE fragment): strip marker block if it ever
#    ends up in stored model text.
p = os.path.join(DEC, 'smali', 'sxa.smali')
old_s1 = '''.method public constructor <init>(ILjava/lang/String;ILjava/lang/String;Ljava/lang/Float;Ljava/util/List;Ljava/lang/Integer;)V
    .locals 3

    .line 1
'''
new_s1 = '''.method public constructor <init>(ILjava/lang/String;ILjava/lang/String;Ljava/lang/Float;Ljava/util/List;Ljava/lang/Integer;)V
    .locals 3

    invoke-static {p4}, Lprivateseek/PromptStore;->strip(Ljava/lang/String;)Ljava/lang/String;

    move-result-object p4

    .line 1
'''
old_s2 = '''.method public constructor <init>(Ljava/lang/String;ILjava/lang/String;Ljava/lang/Float;Ljava/util/List;Ljava/lang/Integer;)V
    .locals 0

    .line 68
'''
new_s2 = '''.method public constructor <init>(Ljava/lang/String;ILjava/lang/String;Ljava/lang/Float;Ljava/util/List;Ljava/lang/Integer;)V
    .locals 0

    invoke-static {p3}, Lprivateseek/PromptStore;->strip(Ljava/lang/String;)Ljava/lang/String;

    move-result-object p3

    .line 68
'''
patch(p, [(old_s1, new_s1, 1, 'sxa synthetic strip'), (old_s2, new_s2, 1, 'sxa real strip')])

p = os.path.join(DEC, 'smali', 'kxa.smali')
old_k1 = '''.method public constructor <init>(ILjava/lang/String;ILjava/lang/String;Ljava/util/List;Ljava/lang/Integer;)V
    .locals 3

    .line 1
'''
new_k1 = '''.method public constructor <init>(ILjava/lang/String;ILjava/lang/String;Ljava/util/List;Ljava/lang/Integer;)V
    .locals 3

    invoke-static {p4}, Lprivateseek/PromptStore;->strip(Ljava/lang/String;)Ljava/lang/String;

    move-result-object p4

    .line 1
'''
old_k2 = '''.method public constructor <init>(Ljava/lang/String;ILjava/lang/String;Ljava/util/List;Ljava/lang/Integer;)V
    .locals 0

    .line 59
'''
new_k2 = '''.method public constructor <init>(Ljava/lang/String;ILjava/lang/String;Ljava/util/List;Ljava/lang/Integer;)V
    .locals 0

    invoke-static {p3}, Lprivateseek/PromptStore;->strip(Ljava/lang/String;)Ljava/lang/String;

    move-result-object p3

    .line 59
'''
patch(p, [(old_k1, new_k1, 1, 'kxa synthetic strip'), (old_k2, new_k2, 1, 'kxa real strip')])

# 9b. Streaming AI text fade (StreamingTextFade.kt): slower per-chunk fade-in and
#     more overlap between overlapping fade ranges -> smoother, more animated reveal.
p = os.path.join(DEC, 'smali', 'dka.smali')
pairs = [
    ('    const/16 v2, 0x12c\n\n    .line 1597\n    .line 1598\n    sget-object v4, Lbb4;->b:Lll3;',
     '    const/16 v2, 0x1f4\n\n    .line 1597\n    .line 1598\n    sget-object v4, Lbb4;->b:Lll3;', 1, 'stream fade duration 300->500ms'),
]
s_dka = io.open(p, encoding='utf-8').read()
if '    const/16 v2, 0x1f4\n\n    .line 1597\n    .line 1598\n    sget-object v4, Lbb4;->b:Lll3;' in s_dka:
    print('skip (already patched)', 'smali/dka.smali', 'stream fade duration')
else:
    patch(p, pairs)

p = os.path.join(DEC, 'smali', 'c1a.smali')
pairs = [
    ('    const v11, 0x3eaaaaab', '    const v11, 0x3ecccccd', 1, 'stream fade merge threshold 0.33->0.40'),
]
s_c1a = io.open(p, encoding='utf-8').read()
if '    const v11, 0x3ecccccd' in s_c1a:
    print('skip (already patched)', 'smali/c1a.smali', 'stream fade threshold')
else:
    patch(p, pairs)

# 9. Manifest: register theme picker activity
p = os.path.join(DEC, 'AndroidManifest.xml')
s = io.open(p, encoding='utf-8').read()
act = '        <activity android:exported="false" android:label="privateseek Themes" android:name="privateseek.ThemeActivity" android:theme="@android:style/Theme.Material.NoActionBar"/>\n'
anchor = '        <activity android:configChanges="keyboardHidden|orientation|screenLayout|uiMode|screenSize|smallestScreenSize|density|fontScale" android:exported="true" android:label="@string/app_name"'
if 'privateseek.ThemeActivity' not in s:
    if anchor not in s:
        raise SystemExit('manifest anchor not found')
    s = s.replace(anchor, act + anchor, 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('manifest updated')
else:
    print('manifest already has ThemeActivity')
print('ALL SMALI PATCHED')
