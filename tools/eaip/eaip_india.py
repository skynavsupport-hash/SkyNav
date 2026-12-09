#!/usr/bin/env python3
"""
India airspace from the official eAIP (Airports Authority of India), as an OpenAir file for SkyNav.

Reads the eAIP HTML pages (ENR 2.1 control areas/zones, ENR 2.2 ATZs, ENR 5.1 prohibited/restricted/danger areas,
ENR 5.2 TRA/TSA, and AD 2.17 of every aerodrome) and writes OpenAir:
  AC class (P, R, Q = danger, D/C/E…, R for TRA/TSA), AN name, AH/AL limits, then DP points (arcs drawn as points
  every 3°) or V X= + DC for circles.

Areas whose boundary follows a national border, coastline or FIR boundary can't be drawn from the text and are
left out (they're the big FIR/ACC sectors high above), as are areas starting at FL195 or higher. Everything left out
is listed in the report.

Usage: eaip_india.py <folder with the eAIP pages> <out.txt> [edition]
"""
import math, os, re, sys, glob
sys.path.insert(0, os.path.dirname(__file__))
from rows import rows

C = r'(\d{6}(?:\.\d+)?)\s*([NS])\s*,?\s*(\d{6,7}(?:\.\d+)?)\s*([EW])?'
COORD = re.compile(C)
NM = 1852.0

def dms(v, deg_digits):
    d = int(v[:deg_digits]); m = int(v[deg_digits:deg_digits + 2]); s = float(v[deg_digits + 2:])
    return d + m / 60 + s / 3600

def coord(m):
    lat = dms(m.group(1), 2) * (1 if m.group(2) == 'N' else -1)
    lo = m.group(3)
    if len(lo.split('.')[0]) == 6: lo = '0' + lo          # "775356E" typed without the leading 0
    lon = dms(lo, 3) * (-1 if m.group(4) == 'W' else 1)
    return lat, lon

def dist_bearing(a, b):
    la1, lo1, la2, lo2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    d = 2 * math.asin(math.sqrt(math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2)) * 6371000
    y = math.sin(lo2 - lo1) * math.cos(la2)
    x = math.cos(la1) * math.sin(la2) - math.sin(la1) * math.cos(la2) * math.cos(lo2 - lo1)
    return d, (math.degrees(math.atan2(y, x)) + 360) % 360

def dest(c, r, brg):
    la1, lo1, b = math.radians(c[0]), math.radians(c[1]), math.radians(brg)
    dr = r / 6371000
    la2 = math.asin(math.sin(la1) * math.cos(dr) + math.cos(la1) * math.sin(dr) * math.cos(b))
    lo2 = lo1 + math.atan2(math.sin(b) * math.sin(dr) * math.cos(la1), math.cos(dr) - math.sin(la1) * math.sin(la2))
    return math.degrees(la2), math.degrees(lo2)

def arc(c, r, a, b, cw):
    """Points along the arc round c (radius r m) from a to b (both kept), every ~3°."""
    _, s = dist_bearing(c, a); _, e = dist_bearing(c, b)
    span = (e - s) % 360 if cw else (s - e) % 360
    n = max(1, int(span / 3))
    return [dest(c, r, (s + (span * k / n if cw else -span * k / n)) % 360) for k in range(1, n)] + [b]

ARC = re.compile(r'(counter[\s-]*clock\s*wise|anti[\s-]*clock\s*wise|clock\s*wise)\s+arc(?:\s+of)?(?:\s+a)?(?:\s+circle)?(?:\s+of)?'
                 r'(?:\s+radius)?(?:\s+of)?\s*([\d.]+)\s*(NM|KM|nm|km)(?:\s+radius)?\s*,?\s*cent(?:er|re|red|ered)\w*\s+(?:at|on)?\s*'
                 r'(?:ARP\s+\w+\s*)?\(?\s*' + C + r'\s*\)?', re.I)
CIRCLE = re.compile(r'(?:circ\w*|radius)', re.I)
RADIUS = re.compile(r'([\d.]+)\s*(NM|KM)\b', re.I)
BORDER = re.compile(r'border|boundar|coast|parallel|meridian|FIR\b|along\s+(?:the\s+)?(?:indo|india)', re.I)

LIM = r'(UNL\w*|GND|SFC|MSL|FL\s*\d+|\d[\d,]*\s*(?:FT|M)\b\.?(?:\s*(?:AGL|AMSL|MSL|ALT|SFC|GND))?)'
VPAIR = re.compile(LIM + r'\s*(?:AGL|AMSL)?\s*/\s*' + LIM, re.I)

def limit(t):
    """OpenAir limit text and a height in feet for comparing (FL: ×100; AGL counted as MSL from 0)."""
    u = t.upper().replace(',', '').replace('.', '').strip()
    if u.startswith('UNL'): return 'UNL', 1e9
    if u in ('GND', 'SFC', 'MSL'): return 'GND', 0
    m = re.match(r'FL\s*(\d+)', u)
    if m: return 'FL%d' % int(m.group(1)), int(m.group(1)) * 100
    m = re.match(r'(\d+)\s*(FT|M)', u)
    if m:
        v = int(m.group(1)); ft = v if m.group(2) == 'FT' else v / 0.3048
        ref = 'AGL' if ('AGL' in u or 'GND' in u[m.end():] or 'SFC' in u) else 'MSL'
        return ('%d ft %s' % (round(ft), ref)), ft
    return None, None

def vpairs(text):
    out = []
    for m in VPAIR.finditer(text):
        u, uf = limit(m.group(1)); l, lf = limit(m.group(2))
        # "FL 255 / 155FT AMSL" next to "FL 255/ FL 155" (Delhi): a missing "FL", not a floor of 155 ft
        if l and lf is not None and lf < 1000 and l.endswith('MSL') and re.search(r'FL\s*0*%d\b' % round(lf), text):
            l, lf = 'FL%d' % round(lf), round(lf) * 100
        if u is not None and l is not None: out.append(((u, uf), (l, lf), m))
    return out

def verticals(text):
    """All "upper / lower" pairs in the text: the highest upper and the lowest lower (the safe side: many areas step
    down with distance, "FL165 within 50 NM, FL65 from 50 to 60 NM…"; the steps go into the remarks)."""
    ps = vpairs(text)
    if not ps: return None, None
    return max((p[0] for p in ps), key=lambda x: x[1]), min((p[1] for p in ps), key=lambda x: x[1])

def steps_note(text):
    """Where the limits differ inside the area: the sentences that give them, for the remarks."""
    ps = vpairs(text)
    if len({(p[0][0], p[1][0]) for p in ps}) < 2: return ''
    out = []
    for _, _, m in ps:
        a = max(text.rfind('.', 0, m.start()) + 1, m.start() - 160)
        e = text.find('.', m.end()); e = len(text) if e < 0 else min(e + 1, m.end() + 160)
        sent = text[a:e].strip()
        if sent and sent not in out: out.append(sent)
    return 'Limits: ' + ' '.join(out)

def single_upper(text):
    """ENR 2.1 / AD 2.17 sometimes give one limit only ("FL 150", "Vertical limits FL 80"): from GND up to it."""
    m = re.search(r'(?:Vertical limits?\s*)?\b(FL\s*\d+|\d[\d,]*\s*FT\b(?:\s*(?:AMSL|AGL))?)\s*(?:$|\.|\s+(?:Airspace|[A-G]\b|3\s))', text, re.I)
    if not m: return None
    u, uf = limit(m.group(1))
    return (u, uf) if u else None

def geometry(text):
    """('circle', centre, radius m) or ('poly', [points]) or (None, reason)."""
    # the lateral part: from the first coordinate to "point of origin" / "excluding" (what follows describes other areas)
    m0 = COORD.search(text)
    if not m0: return None, 'no coordinates'
    start = max(0, text.rfind('Area', 0, m0.start()) if text.rfind('Area', 0, m0.start()) > m0.start() - 120 else m0.start() - 120)
    t = text[start:]
    cut = re.search(r'point\s+of\s+origin|\bexclud\w*|\bexcept\b', t, re.I)
    body = t[:cut.end()] if cut and cut.group(0).lower().startswith('point') else (t[:cut.start()] if cut else t)
    coords = list(COORD.finditer(body))
    arcs = list(ARC.finditer(body))
    if len(coords) == 1 and CIRCLE.search(body):
        r = RADIUS.search(body)
        if r:
            rad = float(r.group(1)) * (NM if r.group(2).upper() == 'NM' else 1000)
            return ('circle', coord(coords[0]), rad), None
    # a circle given with its centre inside an arc phrase ("area bounded by circle of radius 25NM centred at …")
    if len(coords) == 1:
        return None, 'one point, no radius'
    # the part used must not follow a border/coast (unless that bit is only in text after the polygon)
    approx = bool(BORDER.search(body))   # a border/coast bit: drawn as a straight line between its end points
    spans = [(a.start(), a.end()) for a in arcs]
    ev = [(a.start(), 'arc', a) for a in arcs]
    ev += [(m.start(), 'pt', coord(m)) for m in coords if not any(s0 <= m.start() < e0 for s0, e0 in spans)]
    ev.sort(key=lambda e: e[0])
    pts, pending = [], None
    def arc_pts(a, to):
        cw = not re.match(r'(counter|anti)', a.group(1), re.I)
        r = float(a.group(2)) * (NM if a.group(3).upper() == 'NM' else 1000)
        return arc(coord_from_arc(a), r, pts[-1], to, cw)
    for _, k, v in ev:
        if k == 'arc': pending = v; continue
        if pending is not None and pts: pts += arc_pts(pending, v)
        else: pts.append(v)
        pending = None
    if pending is not None and len(pts) >= 2: pts += arc_pts(pending, pts[0])[:-1]   # an arc back to the origin
    if len(pts) < 3: return None, 'fewer than 3 points'
    return ('poly', pts, approx), None

def coord_from_arc(a):
    m = COORD.search(a.group(0))
    return coord(m)

def wrap_remarks(t, width=160):
    out, cur = [], ''
    for w in t.split(' '):
        if len(cur) + len(w) + 1 > width and cur: out.append(cur); cur = w
        else: cur = (cur + ' ' + w).strip()
    if cur: out.append(cur)
    return out[:6]

def oa_coord(p):
    def f(v, pos, neg, w):
        h = pos if v >= 0 else neg; v = abs(v)
        d = int(v); mm = (v - d) * 60; m = int(mm); s = round((mm - m) * 60)
        if s == 60: s = 0; m += 1
        if m == 60: m = 0; d += 1
        return '%0*d:%02d:%02d %s' % (w, d, m, s, h)
    return f(p[0], 'N', 'S', 2) + ' ' + f(p[1], 'E', 'W', 3)

def area_class(name, given):
    n = name.upper().replace(' ', '')
    m = re.match(r'V[AEIO]([PRD])\d', n)
    if m: return {'P': 'P', 'R': 'R', 'D': 'Q'}[m.group(1)]
    if n.startswith(('TRA', 'TSA')): return 'R'
    if 'CTR' in n: return 'CTR'
    return given or 'D'

def main(folder, out, edition=''):
    areas, skipped = [], []
    seen = set()

    def add(name, cls, text, src, remarks=''):
        name = re.sub(r'\s+', ' ', name.replace('**', '')).strip(' -:')
        if not name: return
        if name.upper().startswith('ADIZ') or 'OCEANIC' in name.upper() or re.search(r'\bFIR\b', name) and 'Control' not in name:
            skipped.append((src, name, 'FIR/ADIZ')); return
        g, why = geometry(text)
        if not g: skipped.append((src, name, why)); return
        up, lo = verticals(text)
        if lo is None:
            su = single_upper(text)
            if su: up, lo = su, ('GND', 0)
        if lo is None: skipped.append((src, name, 'no vertical limits')); return
        if lo[1] >= 19500: skipped.append((src, name, 'starts at %s' % lo[0])); return
        if g[0] == 'poly' and g[2]:
            # along a border or coast: the eAIP gives no points there, so it's a straight line here. Kept only where
            # the area itself (its first limits) reaches low (restricted areas, CTRs); the big ACC sectors are left out
            first = vpairs(text)
            main_lo = first[0][1] if first else lo
            if main_lo[1] >= 10000: skipped.append((src, name, 'follows a border/coast and starts at %s' % main_lo[0])); return
            name += ' (border part approx.)'
        key = (round(g[1][0], 3), round(g[1][1], 3)) if g[0] == 'circle' else tuple((round(a, 3), round(b, 3)) for a, b in g[1][:4])
        if key in seen: return
        seen.add(key)
        note = steps_note(text)
        areas.append((area_class(name, cls), name, up[0], lo[0], g, src, re.sub(r'\s+', ' ', (note + ' ' if note else '') + remarks).strip()))

    def ptxt(cells):
        return ' '.join(p.replace('**', '') for c in cells for p in c)

    # ENR 2.1: name (bold), lateral, vertical, class letter in the first cell
    for r in rows(os.path.join(folder, 'IN-ENR 2.1.html')):
        if not r or not r[0]: continue
        cell = r[0]
        if not any(COORD.search(p) for p in cell): continue
        name = cell[0] if cell[0].startswith('**') else cell[0][:60]
        cls = next((p for p in reversed(cell) if re.fullmatch(r'[A-G]', p)), None)
        rest = [' '.join(c) for c in r[1:]]
        rem = ''
        if len(rest) >= 3: rem = 'Unit: %s. Call sign: %s. Frequency: %s.' % (rest[0], rest[1], rest[2]) + (' ' + ' '.join(rest[3:]) if len(rest) > 3 else '')
        add(name, cls, ' '.join(p.replace('**', '') for p in cell[1:]), 'ENR 2.1', rem)
    # ENR 2.2: ATZs (name, unit, lateral, upper, language, remarks)
    for r in rows(os.path.join(folder, 'IN-ENR 2.2.html')):
        if len(r) < 4 or not any(COORD.search(p) for c in r for p in c): continue
        txt = ptxt(r[2:3]); up = ' '.join(r[3])
        add(' '.join(r[0]) + ' ATZ', 'D', txt + ' ' + up + ' / GND', 'ENR 2.2', ' '.join(' '.join(c) for c in r[5:6]))
    # ENR 5.1 and 5.2: name, lateral, vertical, remarks (5.2 has name and lateral in one cell)
    for f in ('IN-ENR 5.1.html', 'IN-ENR 5.2.html'):
        for r in rows(os.path.join(folder, f)):
            if not r or not any(COORD.search(p) for c in r for p in c): continue
            first = r[0]
            name = ' '.join(p for p in first if not COORD.search(p) and not p.lower().startswith('area'))[:70]
            add(name, None, ptxt(r[:3]), f[3:-5], ' '.join(' '.join(c) for c in r[3:]) if len(r) > 3 else '')
    # AD 2.17 of each aerodrome (most are in ENR 2.1 already: the same shape is kept once)
    for f in sorted(glob.glob(os.path.join(folder, 'IN-AD 2.1*-en-GB.html'))):
        icao = re.search(r'2\.1([A-Z]{4})', f).group(1)
        txt = re.sub(r'\s+', ' ', re.sub(r'<[^>]+>', ' ', open(f, encoding='utf-8', errors='replace').read()))
        import html as _h; txt = _h.unescape(txt).replace('\xa0', ' ')
        m = re.search(r'AD 2\.17\s+AIR TRAFFIC SERVICE[S]? AIRSPACE(.*?)AD 2\.18', txt, re.I)
        if not m: continue
        sec = m.group(1)
        lat = re.search(r'lateral limits\s*(.*?)\s*2\s+Vertical limits\s*(.*?)\s*3\s+Airspace classification\s*([A-G])?', sec, re.I)
        if not lat: continue
        mname = re.match(r'\s*([A-Z][\w ]{1,20}?):', lat.group(1))
        name = '%s %s' % (icao, (mname.group(1) if mname else 'CTR'))
        rm = re.search(r'7\s+Remarks\s*(.*)$', sec)
        add(name, lat.group(3), lat.group(1) + ' ' + lat.group(2), 'AD 2.17', rm.group(1)[:400] if rm else '')

    with open(out, 'w') as o:
        o.write('* India airspace from the eAIP of the Airports Authority of India (aim-india.aai.aero.in) %s\n' % edition)
        o.write('* Converted for SkyNav. Not for navigation on its own: check the eAIP, AIP supplements and NOTAMs.\n')
        o.write('* TRA/TSA (AC R) apply only when activated (AUP/UUP); danger areas are AC Q.\n\n')
        for cls, name, up, lo, g, src, rem in areas:
            o.write('AC %s\nAN %s\nAH %s\nAL %s\n' % (cls, name, up, lo))
            # SkyNav's own AR lines: the eAIP's remarks (other apps skip unknown lines); '*' starts a comment in OpenAir
            for line in wrap_remarks((rem + ' (eAIP %s)' % src).strip().replace('*', '')):
                o.write('AR %s\n' % line)
            if g[0] == 'circle':
                o.write('V X=%s\nDC %.2f\n' % (oa_coord(g[1]), g[2] / NM))
            else:
                for p in g[1]: o.write('DP %s\n' % oa_coord(p))
            o.write('\n')
    print('%d areas written to %s' % (len(areas), out))
    by = {}
    for s, n, w in skipped: by.setdefault(w, []).append('%s: %s' % (s, n))
    for w, l in sorted(by.items(), key=lambda x: -len(x[1])):
        print('left out (%s): %d  e.g. %s' % (w, len(l), '; '.join(l[:4])))

if __name__ == '__main__':
    main(*sys.argv[1:])
