"""Radar echo tops for the logbook app's Enroute Map (runs on GitHub Actions, see .github/workflows/radar.yml).

About every 10 minutes: downloads NOAA's newest MRMS 18 dBZ echo-top mosaic (lower 48 + coastal waters, 0.01 degree,
~0.4 MB gzipped GRIB2), shrinks it to 0.1 degree boxes keeping the HIGHEST top in each box, and keeps only boxes with
tops of 10,000 ft or more. Writes  out/radar.json:
  {v: 1, at: valid time (ms), made (ms), lat0, lon0, d: 0.1, ny, nx, c: [row, col, top in hundreds of ft, ...]}
rows counted south -> north from lat0, cols west -> east from lon0. The workflow publishes it to the "radar" branch,
where RideOutlook.gs (Apps Script) reads it and keeps the boxes near your route.

    python wx/radar_build.py out [--url URL]
"""
import gzip, json, os, sys, time, urllib.request, urllib.error
from datetime import timezone

import numpy as np
import pygrib

URL = 'https://mrms.ncep.noaa.gov/data/2D/EchoTop_18/MRMS_EchoTop_18.latest.grib2.gz'
D = 0.1                   # output box size (degrees)
MIN_FT = 10000            # lower tops are left out
KM_FT = 3280.84
UA = 'outerreality-logbook-radar/1.0 (personal pilot logbook; github.com/outerreality/logbook)'


def http(url, tries=3):
    err = None
    for k in range(tries):
        try:
            req = urllib.request.Request(url, headers={'User-Agent': UA})
            with urllib.request.urlopen(req, timeout=60) as r:
                return r.read()
        except Exception as e:      # HTTP errors, timeouts, resets
            err = e
        time.sleep(3 + 4 * k)
    raise RuntimeError('download failed: %s (%s)' % (url, err))


def build(raw):
    """gzipped (or plain) GRIB2 bytes -> the radar.json dict"""
    if raw[:2] == b'\x1f\x8b':
        raw = gzip.decompress(raw)
    if raw[:4] != b'GRIB':
        raise RuntimeError('not a GRIB file')
    tmp = 'mrms_tmp.grib2'
    with open(tmp, 'wb') as f:
        f.write(raw)
    try:
        g = pygrib.open(tmp)
        m = g.message(1)
        ni, nj = m['Ni'], m['Nj']
        di, dj = m['iDirectionIncrementInDegrees'], m['jDirectionIncrementInDegrees']
        la1, lo1 = m['latitudeOfFirstGridPointInDegrees'], m['longitudeOfFirstGridPointInDegrees']
        if lo1 > 180:
            lo1 -= 360
        north_first = not m['jScansPositively']
        v = np.ma.filled(m.values.astype(np.float32), -999.0)
        valid = m.validDate.replace(tzinfo=timezone.utc)
        g.close()
    finally:
        os.remove(tmp)
    if v.shape != (nj, ni):
        raise RuntimeError('unexpected grid shape %s' % (v.shape,))
    if north_first:                       # rows south -> north
        v = v[::-1]
        la_s = la1 - (nj - 1) * dj
    else:
        la_s = la1
    ft = np.where(v > 0, v * KM_FT, 0.0)  # km MSL -> ft; no echo / missing (<= 0) -> 0
    fy, fx = max(1, int(round(D / dj))), max(1, int(round(D / di)))
    ny, nx = -(-nj // fy), -(-ni // fx)
    pad = np.zeros((ny * fy, nx * fx), np.float32)
    pad[:nj, :ni] = ft
    box = pad.reshape(ny, fy, nx, fx).max(axis=(1, 3))
    ys, xs = np.nonzero(box >= MIN_FT)
    c = []
    for y, x in zip(ys.tolist(), xs.tolist()):
        c += [y, x, int(min(999, round(box[y, x] / 100.0)))]
    lat0 = round(la_s - dj / 2, 3)
    lon0 = round(lo1 - di / 2, 3)
    return {'v': 1, 'at': int(valid.timestamp() * 1000), 'made': int(time.time() * 1000),
            'lat0': lat0, 'lon0': lon0, 'd': round(fy * dj, 4), 'ny': ny, 'nx': nx, 'c': c}


def main():
    args = sys.argv[1:]
    if not args:
        print(__doc__)
        sys.exit(2)
    out = args[0]
    url = args[args.index('--url') + 1] if '--url' in args else URL
    j = build(http(url))
    os.makedirs(out, exist_ok=True)
    with open(os.path.join(out, 'radar.json'), 'w') as f:
        json.dump(j, f, separators=(',', ':'))
    age = (time.time() * 1000 - j['at']) / 60000
    print('radar: valid %d min ago, %d boxes with tops >= %d ft, grid %d x %d at %.2f deg' % (age, len(j['c']) // 3, MIN_FT, j['ny'], j['nx'], j['d']))


if __name__ == '__main__':
    main()
