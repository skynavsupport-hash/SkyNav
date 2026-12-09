#!/usr/bin/env python3
"""The eAIP edition folders to try, newest first: one per AIRAC date up to today (AAI names them
eaip-v2-MM-YYYY after the month the amendment takes effect). Prints "folder effective-date" lines."""
import datetime as dt
ref = dt.date(2026, 11, 26)                 # an AIRAC effective date (eaip-v2-11-2026)
today = dt.date.today()
n = (today - ref).days // 28
for k in range(n, n - 4, -1):
    d = ref + dt.timedelta(days=28 * k)
    print('eaip-v2-%02d-%d %s' % (d.month, d.year, d.isoformat()))
