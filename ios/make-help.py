#!/usr/bin/env python3
"""Copies the Android app's Help topics (app/.../ui/settings/HelpScreen.kt) into ios/SkyNav/help.json, so both apps
show the same Help. Run it after changing the Android Help: python3 ios/make-help.py"""
import re, json, os
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
src = open(os.path.join(root, 'app/src/main/java/com/skynav/ui/settings/HelpScreen.kt'), encoding='utf-8').read()
body = src[src.index('private val TOPICS = listOf('):]
body = body[:body.index('\n)\n')]
topics, cur = [], None
for m in re.finditer(r'Topic\(|"((?:[^"\\]|\\.)*)"(\s*\+\s*\n?\s*)?', body):
    if m.group(0).startswith('Topic('):
        if cur: topics.append(cur)
        cur = []; continue
    if cur is None: continue
    cur.append((m.group(1).replace('\\"', '"').replace('\\n', '\n').replace('\\$', '$'), bool(m.group(2))))
if cur: topics.append(cur)
# iPhone wording where Android's differs
SWAP = [("Android settings", "iPhone Settings"), ("Android's settings", "iPhone Settings"), ("Android", "the phone"), ("Google Play", "the App Store")]
out = []
for t in topics:
    parts, buf = [], ""
    for s, plus in t:
        buf += s
        if not plus: parts.append(buf); buf = ""
    if buf: parts.append(buf)
    if len(parts) < 3: continue
    fix = lambda x: [x := x.replace(a, b) for a, b in SWAP][-1]
    out.append({"title": parts[0], "summary": fix(parts[1]), "lines": [fix(l) for l in parts[2:]]})
json.dump(out, open(os.path.join(root, 'ios/SkyNav/help.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
print(len(out), "topics")
