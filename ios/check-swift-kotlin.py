#!/usr/bin/env python3
"""Checks the iPhone app's Swift calls into SkyNavCore against the Kotlin sources (names, argument labels, order).
   Run: python3 ios/check-swift-kotlin.py"""
import re, glob, sys, os
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
KT = glob.glob(os.path.join(ROOT, 'shared/src/*Main/kotlin/com/skynav/core/**/*.kt'), recursive=True)
SW = glob.glob(os.path.join(ROOT, 'ios/SkyNav/*.swift'))
src = {f: open(f).read() for f in KT}
allkt = '\n'.join(src.values())

def params(sig):
    """parameter names of a Kotlin parameter list text"""
    sig = re.sub(r'/\*.*?\*/', '', sig, flags=re.S)
    sig = re.sub(r'//[^\n]*', '', sig)
    out, depth, cur = [], 0, ''
    for ch in sig:
        if ch in '(<[{': depth += 1
        if ch in ')>]}': depth -= 1
        if ch == ',' and depth == 0: out.append(cur); cur = ''
        else: cur += ch
    if cur.strip(): out.append(cur)
    names = []
    for p in out:
        p = re.sub(r'@\w+(\([^)]*\))?', '', p).strip()
        p = re.sub(r'^(private |internal |override |val |var |vararg )+', '', p).strip()
        m = re.match(r'(\w+)\s*:', p)
        if m: names.append(m.group(1))
    return names

def block_of(name, kind):
    """text of `object name {` / `class name(` ... (rough: to the end of the file or next top-level decl)"""
    pat = {'object': r'\bobject %s\b' % name, 'class': r'\bclass %s\b' % name, 'companion': r'\bclass %s\b' % name}[kind]
    for f, t in src.items():
        m = re.search(pat, t)
        if m: return t[m.start():]
    return None

def fun_params(text, fname):
    res = []
    for m in re.finditer(r'\bfun\s+(?:<[^>]*>\s*)?(?:[\w.<>?]+\.)?%s\s*\(' % re.escape(fname), text):
        i = m.end(); depth = 1; j = i
        while depth: 
            if text[j] == '(': depth += 1
            if text[j] == ')': depth -= 1
            j += 1
        res.append(params(text[i:j-1]))
    return res

def ctor_params(cls):
    t = block_of(cls, 'class')
    if t is None: return None
    m = re.match(r'class %s\s*(?:<[^>]*>)?\s*(?:\w+\s+)*(?:constructor\s*)?\(' % cls, t)
    if not m: return [[]]
    i = m.end(); depth = 1; j = i
    while depth:
        if t[j] == '(': depth += 1
        if t[j] == ')': depth -= 1
        j += 1
    out = [params(t[i:j-1])]
    for sm in re.finditer(r'\bconstructor\s*\(', t[:5000]):
        k = sm.end(); depth = 1; l = k
        while depth:
            if t[l] == '(': depth += 1
            if t[l] == ')': depth -= 1
            l += 1
        out.append(params(t[k:l-1]))
    return out

def labels(argtext):
    out, depth, cur = [], 0, ''
    for ch in argtext:
        if ch in '([{': depth += 1
        if ch in ')]}': depth -= 1
        if ch == ',' and depth == 0: out.append(cur); cur = ''
        else: cur += ch
    if cur.strip(): out.append(cur)
    return [ (re.match(r'\s*(\w+)\s*:', a).group(1) if re.match(r'\s*(\w+)\s*:(?!:)', a) else '_') for a in out]

def call_args(text, start):
    depth = 1; j = start
    while depth:
        if text[j] == '(': depth += 1
        if text[j] == ')': depth -= 1
        j += 1
    return text[start:j-1]

problems = 0; checked = 0
SWIFT_TYPES = set(re.findall(r'\b(?:class|struct|enum)\s+(\w+)', '\n'.join(open(f).read() for f in SW)))
SWIFT_ONLY = {'shared'}
for f in SW:
    t = open(f).read()
    name = f.split('/')[-1]
    # Object.shared.member(...) and Class.Companion.shared.member(...)
    for m in re.finditer(r'\b([A-Z]\w+)\.(Companion\.)?shared\.(\w+)(\()?', t):
        obj, comp, member, paren = m.group(1), m.group(2), m.group(3), m.group(4)
        if obj in SWIFT_TYPES: continue
        if obj in ('AppSettings', 'MLNOfflineStorage', 'AVAudioSession', 'UIApplication', 'URLSession', 'NotificationCenter', 'FileManager'): continue
        body = block_of(obj, 'class' if comp else 'object')
        if body is None: print(f'{name}: no Kotlin {"class" if comp else "object"} {obj}'); problems += 1; continue
        if comp:
            cm = re.search(r'companion object\s*\{', body); body = body[cm.end():] if cm else ''
        checked += 1
        if paren:
            got = labels(call_args(t, m.end()))
            cands = fun_params(body, member)
            if not cands: print(f'{name}: {obj}.{member}() not found in Kotlin'); problems += 1
            elif got not in cands: print(f'{name}: {obj}.{member}({", ".join(x+":" for x in got)}) – Kotlin has {cands}'); problems += 1
        else:
            if not re.search(r'\b(val|var|const val)\s+%s\b' % member, body) and not fun_params(body, member):
                print(f'{name}: {obj}.{member} property not found'); problems += 1
    # constructors of Kotlin classes (incl. nested Outer.Inner)
    for m in re.finditer(r'(?<![\w.])((?:[A-Z]\w+\.)?[A-Z]\w+)\(', t):
        cls = m.group(1).split('.')[-1]
        if not re.search(r'\b(data class|class) %s\b' % cls, allkt): continue
        if cls in ('Task',): continue
        got = labels(call_args(t, m.end()))
        cands = ctor_params(cls)
        checked += 1
        if cands is not None and got not in cands and not (got == ['_'] and False):
            print(f'{name}: {m.group(1)}({", ".join(x+":" for x in got)}) – Kotlin constructor {cands}'); problems += 1
print(f'checked {checked} calls, {problems} problems')
