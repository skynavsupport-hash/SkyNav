import re
COORD = r'(\d{6}(?:\.\d+)?)\s*([NS])\s*(\d{7}(?:\.\d+)?)\s*([EW])'
LIM = r'(?:UNL|UNLIMITED|GND|SFC|MSL|FL\s*\d+|\d[\d,]*\s*(?:FT|M)\b(?:\s*(?:AGL|AMSL|MSL|ALT|SFC|GND))?)'
VERT = re.compile(r'^\s*' + LIM + r'\s*(?:AGL|AMSL)?\s*/\s*' + LIM + r'\s*(?:AGL|AMSL)?\s*\.?\s*$', re.I)
def kind(p):
    if re.search(COORD, p): return 'G'
    if VERT.match(p): return 'V'
    if re.fullmatch(r'[A-G]', p.strip()): return 'C'
    return 'N'
