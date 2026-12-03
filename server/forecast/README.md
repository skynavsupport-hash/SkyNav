# SkyNav forecast tiles

ECMWF's free forecast (IFS, 0.25°, CC BY 4.0) for India, made into small tiles four times a day, so the website (and
later the app) don't each ask Open-Meteo: no per-user limits, the same forecast for everyone.

    ECMWF open data ──(GitHub Actions, 02:40, 08:40, 14:40 and 20:40 UTC)──▶ "forecast" branch of skynav-maps ──▶ SkyNav server ──▶ pages

* `build_forecast.py` downloads the latest run (4 days, every 3 h: winds at 10 m, 925, 850 and 700 hPa, 2 m
  temperature and dew point, low cloud, sunshine) and works out the **lift top** (ECMWF's free data has no boundary
  layer height): a parcel 1 °C warmer than the 2 m air, rising dry-adiabatically until it's no warmer than the air
  around, from the temperatures at 925–500 hPa.
* It keeps them by day, every 3 hours, in `d/<day>/<lat>_<lon>.json.gz` (2° × 2° tiles, 9 × 9 points): each run
  fills the days ahead, and an hour is replaced only by a forecast made closer to it. Days gone by stay 30 days, so
  the replay of recent flights comes from here too (about 15 KB a tile-day, some 130 MB in all). `index.json` says
  which days are kept and the latest run. The workflow clones the branch first and pushes one commit replacing it.
* The server (`src/fctiles.js`) answers `/om/forecast?…` requests in Open-Meteo's format from these tiles when they
  cover the request: model `ecmwf_ifs025` or `ecmwf_ifs`, those fields, hours of the latest run, places between
  6–38 °N and 66–98 °E. Anything else goes to Open-Meteo as before (with the shared cache). The answer has a header
  `x-om-source: skynav-ecmwf <run>`.

## Setting it up (once)

1. In the **skynav-maps** repository on GitHub add two files:
   * `forecast/build_forecast.py` (this folder's file),
   * `.github/workflows/forecast.yml` (from `github/forecast.yml` here).
2. Repository **Settings → Actions → General → Workflow permissions → Read and write permissions → Save**.
3. **Actions → forecast → Run workflow** for a first run (about 10–20 min). It then runs by itself four times a day.
4. Check: `https://raw.githubusercontent.com/skynavsupport-hash/skynav-maps/forecast/index.json` shows the run.
   On the website, the Task Builder's forecast request then has `x-om-source: skynav-ecmwf …` (browser F12 → Network).

Attribution (required by the licence): "Adapted from ECMWF IFS Forecast Data by ECMWF, licensed under CC BY 4.0,
available at https://data.ecmwf.int/forecasts/" — in the site footer and in `index.json`.
