import re, html
from bs4 import BeautifulSoup

def clean(t):
    return re.sub(r'\s+', ' ', html.unescape(t).replace('\xa0', ' ')).strip()

def rows(path):
    """Table rows as lists of cells; each cell a list of its non-empty paragraph texts (bold marked with **)."""
    soup = BeautifulSoup(open(path, encoding='utf-8', errors='replace').read(), 'lxml')
    out = []
    for tr in soup.find_all('tr'):
        cells = []
        for td in tr.find_all(['td', 'th'], recursive=False):
            ps = td.find_all('p') or [td]
            paras = []
            for p in ps:
                t = clean(p.get_text(' '))
                if not t: continue
                if p.find(['em', 'strong', 'b'], class_=lambda c: True) and clean(p.find(['em','strong','b']).get_text(' ')) == t:
                    t = '**' + t
                paras.append(t)
            cells.append(paras)
        out.append(cells)
    return out
