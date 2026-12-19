"""GTG turbulence grid for the logbook app's Ride Outlook (runs on GitHub Actions, see .github/workflows/gtg.yml).

Every 2 hours: finds NOAA's newest complete GTG run on NOMADS (dafs.tCCz.gtg.3km.conus.fFFF.grib2, hourly runs,
forecast hours 0-18), downloads ONLY the altitude layers it needs (byte ranges from the .idx file, ~1 MB each) for the
next 14 hours every 2 hours, and shrinks the 3 km grid to a 0.5 degree grid keeping the peak EDR in each box.
Writes  out/gtg.json  (grid description, times, levels)  and  out/gtg.bin.gz  (bytes: EDR x 100, 0-254; 255 = no data),
laid out [time][level][row][col], rows south -> north, cols west -> east. The workflow publishes them to the wx branch,
where RideOutlook.gs (Apps Script) reads them.

    python wx/gtg_build.py out [--base URL] [--now 2026-12-19T18:00Z]
"""
import gzip, json, os, sys, time, urllib.request, urllib.error
from datetime import datetime, timedelta, timezone

import numpy as np

BASE = 'https://nomads.ncep.noaa.gov/pub/data/nccf/com/dafs/prod'
LEVELS_FT = [2000, 6000, 10000, 14000, 18000, 22000, 26000, 30000, 33000, 36000, 39000, 42000]
HOURS_AHEAD = 14          # valid times: now .. now + 14 h
STEP_H = 2                # every 2 hours
LAT0, LON0, D, NY, NX = 20.0, -135.0, 0.5, 70, 150    # 0.5 degree boxes, 20N-55N, 135W-60W
PAUSE = 0.35              # between requests (be gentle with NOMADS)
UA = 'outerreality-logbook-gtg/1.0 (personal pilot logbook; github.com/outerreality/logbook)'


def http(url, rng=None, tries=3):
    for k in range(tries):
        try:
            req = urllib.request.Request(url, headers={'User-Agent': UA})
            if rng:
                req.add_header('Range', 'bytes=%d-%s' % (rng[0], '' if rng[1] is None else rng[1]))
            with urllib.request.urlopen(req, timeout=60) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return None
            err = e
        except Exception as e:      # timeouts, resets
            err = e
        time.sleep(2 + 3 * k)
    raise RuntimeError('download failed: %s (%s)' % (url, err))


def file_url(base, cyc, fh, idx=False):
    return '%s/dafs.%s/dafs.t%02dz.gtg.3km.conus.f%03d.grib2%s' % (base, cyc.strftime('%Y%m%d'), cyc.hour, fh, '.idx' if idx else '')


def parse_idx(text):
    """NCEP .idx -> [(start, end_or_None, var, level_text)] in file order."""
    rows = []
    for line in text.splitlines():
        p = line.split(':')
        if len(p) < 6 or not p[1].isdigit():
            continue
        rows.append([int(p[1]), None, p[3], p[4]])
    for i in range(len(rows) - 1):
        rows[i][1] = rows[i + 1][0] - 1
    return [tuple(r) for r in rows]


def pick_levels(rows):
    """EDPARM messages for LEVELS_FT -> {ft: (start, end)}; levels are 'N m above mean sea level' (1 ft = 0.3048 m)."""
    out = {}
    for start, end, var, lev in rows:
        if var != 'EDPARM' or 'above mean sea level' not in lev:
            continue
        try:
            m = float(lev.split(' m ')[0])
        except ValueError:
            continue
        for ft in LEVELS_FT:
            if abs(m - ft * 0.3048) < 20 and ft not in out:
                out[ft] = (start, end)
    return out


def newest_cycle(base, now, need_fh):
    """Newest run (up to 9 h back) whose last needed forecast hour is posted."""
    for back in range(1, 10):
        cyc = (now - timedelta(hours=back)).replace(minute=0, second=0, microsecond=0)
        fh = need_fh(cyc)
        if fh is None:
            continue
        t = http(file_url(base, cyc, fh, idx=True))
        if t:
            return cyc
    return None


class Binner:
    """3 km points -> 0.5 degree boxes (peak). The index map is built once per grid shape."""
    def __init__(self):
        self.key = None

    def setup(self, lats, lons):
        lons = np.where(lons > 180, lons - 360, lons)
        iy = np.floor((lats - LAT0) / D).astype(np.int64)
        ix = np.floor((lons - LON0) / D).astype(np.int64)
        ok = (iy >= 0) & (iy < NY) & (ix >= 0) & (ix < NX)
        self.flat = (iy * NX + ix)[ok]
        self.ok = ok
        self.key = lats.shape

    def peak(self, vals):
        out = np.full(NY * NX, -1.0)
        v = np.asarray(vals, dtype=np.float64)[self.ok]
        good = np.isfinite(v)
        if np.ma.isMaskedArray(vals):
            good &= ~np.ma.getmaskarray(vals)[self.ok]
        np.maximum.at(out, self.flat[good], np.clip(v[good], 0, 2.54))
        b = np.full(NY * NX, 255, dtype=np.uint8)
        has = out >= 0
        b[has] = np.round(out[has] * 100).astype(np.uint8)
        return b


def decode(blob):
    """One GRIB2 message (bytes) -> (lats, lons, values). Uses pygrib (ecCodes inside)."""
    import pygrib
    import tempfile
    with tempfile.NamedTemporaryFile(suffix='.grib2', delete=False) as f:
        f.write(blob)
        name = f.name
    try:
        g = pygrib.open(name)
        msg = g.message(1)
        vals = msg.values
        lats, lons = msg.latlons()
        g.close()
        return lats, lons, vals
    finally:
        os.unlink(name)


def build(out_dir, base=BASE, now=None):
    now = now or datetime.now(timezone.utc)
    start = now.replace(minute=0, second=0, microsecond=0)
    valid = [start + timedelta(hours=h) for h in range(0, HOURS_AHEAD + 1, STEP_H)]

    def fhs(cyc):
        f = [int((v - cyc).total_seconds() // 3600) for v in valid]
        f = [x for x in f if 0 <= x <= 18]
        return f

    cyc = newest_cycle(base, now, lambda c: (max(fhs(c)) if fhs(c) else None))
    if not cyc:
        raise RuntimeError('no complete GTG run found')
    binner, grids, times, lev_used = Binner(), [], [], None
    print('GTG run', cyc.isoformat())
    for v in valid:
        fh = int((v - cyc).total_seconds() // 3600)
        if not 0 <= fh <= 18:
            continue
        idx = http(file_url(base, cyc, fh, idx=True))
        if not idx:
            print('  f%03d: no idx, skipped' % fh)
            continue
        levels = pick_levels(parse_idx(idx.decode('utf-8', 'replace')))
        if lev_used is None:
            lev_used = [ft for ft in LEVELS_FT if ft in levels]
        if not lev_used or any(ft not in levels for ft in lev_used):
            print('  f%03d: levels missing, skipped' % fh)
            continue
        layer = []
        for ft in lev_used:
            s, e = levels[ft]
            blob = http(file_url(base, cyc, fh), (s, e))
            time.sleep(PAUSE)
            if e is not None and len(blob) > e - s + 1:     # a server that ignored the range sent the whole file
                blob = blob[s:e + 1]
            if blob[:4] != b'GRIB':
                raise RuntimeError('not a GRIB message at f%03d %d ft' % (fh, ft))
            lats, lons, vals = decode(blob)
            if binner.key != lats.shape:
                binner.setup(lats, lons)
            layer.append(binner.peak(vals))
        grids.append(np.stack(layer))
        times.append(int(v.timestamp() * 1000))
        print('  f%03d valid %s: %d levels, max EDR %.2f' % (fh, v.strftime('%d %H:%MZ'), len(layer),
              max(float(np.max(np.where(g < 255, g, 0))) for g in layer) / 100))
    if not grids:
        raise RuntimeError('no GTG data downloaded')
    data = np.stack(grids).astype(np.uint8)          # [t][lvl][y*x]
    os.makedirs(out_dir, exist_ok=True)
    with gzip.open(os.path.join(out_dir, 'gtg.bin.gz'), 'wb', compresslevel=9) as f:
        f.write(data.tobytes())
    meta = {'v': 1, 'src': 'NOAA GTG (dafs, NOMADS)', 'cycle': int(cyc.timestamp() * 1000), 'made': int(now.timestamp() * 1000),
            'times': times, 'fts': lev_used, 'lat0': LAT0, 'lon0': LON0, 'd': D, 'ny': NY, 'nx': NX,
            'scale': 100, 'none': 255, 'order': 'time,level,row(S->N),col(W->E)', 'file': 'gtg.bin.gz'}
    with open(os.path.join(out_dir, 'gtg.json'), 'w') as f:
        json.dump(meta, f, separators=(',', ':'))
    print('wrote %d times x %d levels, %d bytes gz' % (len(times), len(lev_used), os.path.getsize(os.path.join(out_dir, 'gtg.bin.gz'))))
    return meta


if __name__ == '__main__':
    args = sys.argv[1:]
    out = args[0] if args else 'out'
    base = args[args.index('--base') + 1] if '--base' in args else BASE
    now = None
    if '--now' in args:
        now = datetime.strptime(args[args.index('--now') + 1], '%Y-%m-%dT%H:%MZ').replace(tzinfo=timezone.utc)
    build(out, base, now)
