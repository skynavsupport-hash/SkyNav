"""Pictures for the guide's "What's on the map" tables: [[sym:key]] in guide.md becomes the small drawing here (each
the way the app draws it), with its old words as the picture's label for screen readers and the hover text."""

W, H = 72, 40

SYM = {
    # ---- you and your flight
    "you": ("Blue arrow with a white edge: you",
            '<path d="M36 6 L47 32 L36 26 L25 32 Z" fill="#1f4fd1" stroke="#fff" stroke-width="2.5" stroke-linejoin="round"/>'),
    "track": ("Your track, coloured by climb",
              '<defs><linearGradient id="gtr" x1="0" x2="1"><stop offset="0" stop-color="#1e50ff"/><stop offset=".25" stop-color="#2eb4ff"/>'
              '<stop offset=".45" stop-color="#2fcb5c"/><stop offset=".65" stop-color="#ffe135"/><stop offset=".82" stop-color="#ff9a1f"/>'
              '<stop offset="1" stop-color="#e8231a"/></linearGradient></defs>'
              '<path d="M6 30 C20 30 22 10 36 12 S54 30 66 10" fill="none" stroke="url(#gtr)" stroke-width="6" stroke-linecap="round"/>'),
    "ring": ("Compass ring with a red N",
             '<circle cx="36" cy="20" r="16" fill="#8a94a6" fill-opacity=".18" stroke="#8a94a6" stroke-width="3" stroke-opacity=".7"/>'
             '<line x1="36" y1="34" x2="36" y2="6" stroke="#333" stroke-width="1.4"/><text x="36" y="10" font-size="9" font-weight="700" fill="#e02424" text-anchor="middle" font-family="sans-serif">N</text>'
             '<path d="M36 15 L40 25 L36 22.5 L32 25 Z" fill="#1f4fd1" stroke="#fff" stroke-width="1.2"/>'),
    "wind": ("Wind arrows: measured (bright blue) and forecast (navy, fcst)",
             '<path d="M8 28 L24 12 M24 12 L15 13 M24 12 L23 21" fill="none" stroke="#1e90ff" stroke-width="3.5" stroke-linecap="round" stroke-linejoin="round"/>'
             '<path d="M40 28 L56 12 M56 12 L47 13 M56 12 L55 21" fill="none" stroke="#1a2a55" stroke-width="3.5" stroke-linecap="round" stroke-linejoin="round"/>'
             '<text x="60" y="36" font-size="8" fill="#1a2a55" text-anchor="middle" font-family="sans-serif">fcst</text>'),
    "rings": ("Distance rings",
              '<circle cx="36" cy="20" r="8" fill="none" stroke="#24303d" stroke-width="1.2" stroke-dasharray="3 2"/>'
              '<circle cx="36" cy="20" r="17" fill="none" stroke="#24303d" stroke-width="1.2" stroke-dasharray="3 2"/>'
              '<text x="52" y="9" font-size="8" fill="#24303d" font-family="sans-serif">1 km</text>'),
    "home": ("Dashed line back to takeoff: green (you'd make it) or red",
             '<line x1="6" y1="14" x2="52" y2="14" stroke="#22a05a" stroke-width="3" stroke-dasharray="6 4"/>'
             '<line x1="6" y1="30" x2="52" y2="30" stroke="#e02424" stroke-width="3" stroke-dasharray="6 4"/>'
             '<circle cx="58" cy="14" r="5" fill="#fff" stroke="#333" stroke-width="1.5"/><circle cx="58" cy="30" r="5" fill="#fff" stroke="#333" stroke-width="1.5"/>'),
    "goto": ("Thick green dashed line to a green ring: Go to",
             '<line x1="6" y1="28" x2="46" y2="18" stroke="#0a9d58" stroke-width="4.5" stroke-dasharray="7 4" stroke-linecap="round"/>'
             '<circle cx="56" cy="16" r="8" fill="none" stroke="#0a9d58" stroke-width="3"/>'),
    # ---- thermalling
    "bubbles": ("Thermal bubbles: coloured dots around your circles",
                '<circle cx="36" cy="20" r="14" fill="none" stroke="#bbb" stroke-width="1" stroke-dasharray="2 2"/>'
                '<circle cx="36" cy="6" r="5" fill="#e8231a"/><circle cx="49" cy="14" r="4" fill="#ff9a1f"/><circle cx="48" cy="28" r="3" fill="#ffe135"/>'
                '<circle cx="36" cy="34" r="2.5" fill="#2fcb5c"/><circle cx="23" cy="28" r="2.5" fill="#2eb4ff"/><circle cx="23" cy="13" r="3.5" fill="#ffe135"/>'),
    "core": ("Magenta ring and dashed line: the thermal core",
             '<path d="M6 13 L22 20 L6 27 L10 20 Z" fill="#1f4fd1" stroke="#fff" stroke-width="1.5" stroke-linejoin="round"/>'
             '<line x1="26" y1="20" x2="50" y2="20" stroke="#b4119b" stroke-width="2" stroke-dasharray="4 3"/>'
             '<circle cx="56" cy="20" r="7" fill="none" stroke="#b4119b" stroke-width="3"/>'),
    # ---- task
    "cyl": ("Turnpoint cylinders: thin black, thick purple (next), thin grey (skipped)",
            '<circle cx="14" cy="20" r="10" fill="none" stroke="#111" stroke-width="1.4"/>'
            '<circle cx="36" cy="20" r="10" fill="#7c3aed" fill-opacity=".15" stroke="#7c3aed" stroke-width="3.5"/>'
            '<circle cx="58" cy="20" r="10" fill="none" stroke="#9aa0a6" stroke-width="1.4"/>'),
    "start": ("Start window band: red CLOSED, green OPEN",
              '<circle cx="36" cy="20" r="15" fill="none" stroke="#e02424" stroke-width="6" stroke-opacity=".35"/>'
              '<rect x="14" y="14" width="44" height="12" rx="3" fill="#e02424"/><text x="36" y="23.5" font-size="8.5" font-weight="700" fill="#fff" text-anchor="middle" font-family="sans-serif">CLOSED</text>'),
    "leg": ("Thick purple line: the leg to fly now",
            '<line x1="8" y1="30" x2="58" y2="12" stroke="#7c3aed" stroke-width="5" stroke-linecap="round"/>'
            '<circle cx="62" cy="11" r="7" fill="none" stroke="#7c3aed" stroke-width="2"/>'),
    "route": ("Thin dashed blue line: the rest of the task",
              '<polyline points="6,30 26,12 46,28 66,10" fill="none" stroke="#2563eb" stroke-width="2" stroke-dasharray="5 4"/>'),
    "wpt": ("Blue dot with a white ring and a name: waypoint",
            '<circle cx="18" cy="20" r="6" fill="#2563eb" stroke="#fff" stroke-width="2.5"/>'
            '<text x="28" y="24" font-size="10" font-weight="600" fill="#1a2a55" font-family="sans-serif">TOWR</text>'),
    # ---- XC and FAI
    "fai": ("Light orange FAI areas with a dashed edge",
            '<path d="M8 34 Q20 4 36 8 Q30 24 8 34 Z" fill="#ff8a1f" fill-opacity=".22" stroke="#e06800" stroke-width="1.5" stroke-dasharray="4 3"/>'
            '<path d="M64 34 Q52 4 36 8 Q42 24 64 34 Z" fill="#ff8a1f" fill-opacity=".22" stroke="#e06800" stroke-width="1.5" stroke-dasharray="4 3"/>'),
    "tribest": ("Faint dark-orange triangle: your best so far",
                '<polygon points="12,32 60,30 34,6" fill="none" stroke="#c45500" stroke-width="2" stroke-opacity=".55" stroke-linejoin="round"/>'),
    "triclose": ("Faint dashed orange triangle and dot: closing it now",
                 '<polyline points="54,8 34,6 12,32 54,32" fill="none" stroke="#ff8a1f" stroke-width="2" stroke-opacity=".7" stroke-dasharray="5 3"/>'
                 '<circle cx="12" cy="32" r="3.5" fill="#ff8a1f" fill-opacity=".7"/>'
                 '<path d="M54 4 L59 14 L54 11.5 L49 14 Z" fill="#1f4fd1" stroke="#fff" stroke-width="1.2"/>'),
    # ---- landing
    "lz": ("Landing zone: green into wind, amber downwind; dashed inner ring",
           '<path d="M36 20 L36 2 A18 18 0 0 1 36 38 Z" fill="#22a05a" fill-opacity=".35"/>'
           '<path d="M36 20 L36 38 A18 18 0 0 1 36 2 Z" fill="#f59e0b" fill-opacity=".35"/>'
           '<circle cx="36" cy="20" r="18" fill="none" stroke="#22a05a" stroke-width="2"/>'
           '<circle cx="36" cy="20" r="10" fill="none" stroke="#22a05a" stroke-width="1.5" stroke-dasharray="3 2"/>'),
    "touch": ("Dark line to a dot: where you'd touch down",
              '<path d="M6 13 L22 20 L6 27 L10 20 Z" fill="#1f4fd1" stroke="#fff" stroke-width="1.5" stroke-linejoin="round"/>'
              '<line x1="22" y1="22" x2="58" y2="20" stroke="#263238" stroke-width="2.5"/>'
              '<circle cx="60" cy="20" r="5" fill="#22a05a" stroke="#263238" stroke-width="1.5"/>'),
    # ---- other pilots and aircraft
    "buddy": ("Coloured dot with a code: SkyNav Buddy",
              '<circle cx="10" cy="20" r="6" fill="#e11d48" stroke="#fff" stroke-width="2.5"/>'
              '<text x="19" y="17" font-size="8.5" font-weight="700" fill="#111" font-family="sans-serif">ROH 1450</text>'
              '<text x="19" y="28" font-size="8.5" fill="#16a34a" font-family="sans-serif">+1.2</text>'),
    "ogn": ("White dot with a grey ring, PG/HG: other pilots (OGN)",
            '<circle cx="18" cy="20" r="6" fill="#fff" stroke="#37474f" stroke-width="2.5"/>'
            '<text x="28" y="24" font-size="10" font-weight="700" fill="#37474f" font-family="sans-serif">PG</text>'),
    "plane": ("Navy plane with height and callsign: air traffic",
              '<path d="M16 6 L18 6 L19 16 L28 21 L28 24 L19 21 L18.5 30 L22 33 L22 35 L17 34 L12 35 L12 33 L15.5 30 L15 21 L6 24 L6 21 L15 16 Z" fill="#1a237e"/>'
              '<text x="31" y="17" font-size="8.5" font-weight="700" fill="#1a237e" font-family="sans-serif">+450 m ↑</text>'
              '<text x="31" y="29" font-size="8" fill="#1a237e" font-family="sans-serif">VT-ABC</text>'),
    "alert": ("Black dashed line to an aircraft: flight alert",
              '<path d="M10 28 L18 8 L26 28 Z" transform="translate(-4 0) scale(.7) translate(4 8)" fill="#1f4fd1" stroke="#fff" stroke-width="1.5"/>'
              '<line x1="18" y1="22" x2="54" y2="14" stroke="#111" stroke-width="2" stroke-dasharray="5 3"/>'
              '<path d="M58 6 L59.5 6 L60 12 L66 15 L66 17 L60 15.5 L59.8 21 L62 23 L62 24 L58.8 23.5 L55.5 24 L55.5 23 L57.8 21 L57.5 15.5 L51.5 17 L51.5 15 L57.5 12 Z" fill="#1a237e"/>'),
    "thermalT": ("Golden circle with a T: live thermal",
                 '<circle cx="36" cy="20" r="13" fill="#ffb300" fill-opacity=".85" stroke="#4a2f00" stroke-width="2"/>'
                 '<text x="36" y="25" font-size="14" font-weight="800" fill="#3a2400" text-anchor="middle" font-family="sans-serif">T</text>'),
    "thermalL": ("Smaller golden circle with an L: lift",
                 '<circle cx="36" cy="20" r="9" fill="#ffb300" fill-opacity=".7" stroke="#4a2f00" stroke-width="2"/>'
                 '<text x="36" y="24" font-size="10" font-weight="800" fill="#3a2400" text-anchor="middle" font-family="sans-serif">L</text>'),
    "trigger": ("Brown dot with a dashed line up to the thermal: trigger",
                '<circle cx="16" cy="32" r="4" fill="#8a5a00"/>'
                '<line x1="18" y1="30" x2="48" y2="14" stroke="#8a5a00" stroke-width="2" stroke-dasharray="4 3"/>'
                '<circle cx="54" cy="11" r="9" fill="#ffb300" fill-opacity=".85" stroke="#fff" stroke-width="2"/>'),
    "triggerH": ("Teal dot with a dotted line: trigger by height",
                 '<circle cx="16" cy="32" r="4" fill="#00897b"/>'
                 '<polyline points="18,30 30,24 40,20 48,14" fill="none" stroke="#00897b" stroke-width="2" stroke-dasharray="1.5 3" stroke-linecap="round"/>'
                 '<circle cx="54" cy="11" r="9" fill="#ffb300" fill-opacity=".85" stroke="#fff" stroke-width="2"/>'),
    # ---- weather, terrain and airspace
    "lee": ("Red tint on the slopes away from the wind: lee side",
            '<path d="M4 36 L30 8 L44 20 L52 12 L68 36 Z" fill="#c8d8b0"/>'
            '<path d="M30 8 L44 20 L52 12 L68 36 L40 36 Z" fill="#e02424" fill-opacity=".45"/>'
            '<path d="M4 6 L18 6 M18 6 L13 2 M18 6 L13 10" stroke="#1e90ff" stroke-width="2.2" fill="none" stroke-linecap="round"/>'),
    "kk7": ("Coloured patches and lines: kk7 hotspots and skyways",
            '<path d="M6 30 C18 22 30 26 40 18 S60 10 66 8" fill="none" stroke="#f59e0b" stroke-width="4" stroke-opacity=".7"/>'
            '<circle cx="20" cy="14" r="7" fill="#e02424" fill-opacity=".55"/><circle cx="48" cy="28" r="6" fill="#ffe135" fill-opacity=".7"/>'
            '<circle cx="58" cy="16" r="4" fill="#ff9a1f" fill-opacity=".7"/>'),
    "conv": ("Small purple arrows (rings where calm): forecast wind",
             '<g stroke="#4a148c" stroke-width="2" fill="none" stroke-linecap="round">'
             '<path d="M8 12 L20 12 M20 12 L16 9 M20 12 L16 15"/><path d="M8 30 L20 30 M20 30 L16 27 M20 30 L16 33"/>'
             '<path d="M62 12 L50 12 M50 12 L54 9 M50 12 L54 15"/><path d="M62 30 L50 30 M50 30 L54 27 M50 30 L54 33"/></g>'
             '<circle cx="35" cy="21" r="3" fill="none" stroke="#4a148c" stroke-width="1.8"/>'),
    "wash": ("Purple wash: forecast wind much calmer",
             '<ellipse cx="36" cy="20" rx="28" ry="14" fill="#6a1b9a" fill-opacity=".3"/>'),
    "convline": ("Purple line: forecast winds blowing together",
                 '<path d="M6 30 C22 26 30 14 66 10" fill="none" stroke="#6a1b9a" stroke-width="3" stroke-linecap="round"/>'),
    "convmeas": ("Orange line: convergence from measured winds",
                 '<path d="M6 30 C22 26 30 14 66 10" fill="none" stroke="#ff6d00" stroke-width="3.5" stroke-linecap="round"/>'
                 '<line x1="14" y1="12" x2="56" y2="32" stroke="#ff6d00" stroke-width="1.5" stroke-dasharray="3 3" stroke-opacity=".7"/>'),
    "airspace": ("Lightly filled shapes with a solid edge: airspace (red, blue, grey, violet)",
                 '<rect x="3" y="8" width="15" height="24" rx="3" fill="#e02424" fill-opacity=".18" stroke="#e02424" stroke-width="2"/>'
                 '<rect x="20" y="8" width="15" height="24" rx="3" fill="#2563eb" fill-opacity=".18" stroke="#2563eb" stroke-width="2"/>'
                 '<rect x="37" y="8" width="15" height="24" rx="3" fill="#6b7280" fill-opacity=".18" stroke="#6b7280" stroke-width="2"/>'
                 '<rect x="54" y="8" width="15" height="24" rx="3" fill="#8b5cf6" fill-opacity=".18" stroke="#8b5cf6" stroke-width="2"/>'),
    "offline": ("Green dashed outline with a name: offline area",
                '<rect x="6" y="8" width="60" height="26" rx="2" fill="none" stroke="#2a7d4f" stroke-width="2" stroke-dasharray="5 3"/>'
                '<text x="10" y="18" font-size="8" fill="#2a7d4f" font-weight="600" font-family="sans-serif">Kamshet</text>'),
    "relief": ("Height colours: pale green lowlands to brown, grey and white peaks",
               '<defs><linearGradient id="grf" x1="0" x2="1"><stop offset="0" stop-color="#cfe8b8"/><stop offset=".3" stop-color="#7fbf6a"/>'
               '<stop offset=".5" stop-color="#f2e27a"/><stop offset=".7" stop-color="#b07a42"/><stop offset=".88" stop-color="#9aa0a6"/>'
               '<stop offset="1" stop-color="#ffffff"/></linearGradient></defs>'
               '<rect x="4" y="10" width="64" height="20" rx="4" fill="url(#grf)" stroke="#ccc"/>'),
}


def svg(key):
    label, body = SYM[key]
    esc = label.replace("&", "&amp;").replace('"', "&quot;")
    return (f'<svg class="sym" viewBox="0 0 {W} {H}" width="{W}" height="{H}" role="img" aria-label="{esc}">'
            f'<title>{esc}</title>{body}</svg>')
