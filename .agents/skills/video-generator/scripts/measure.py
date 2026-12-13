"""Measure a local song excerpt. No network, renders or changes to the source."""
import argparse
import json
import subprocess
from pathlib import Path

import numpy as np

RATE = 24000
HOP = 120
SIZE = 1200


def decode(path, start, duration):
    cmd = ['ffmpeg', '-v', 'error', '-ss', str(start), '-i', str(path),
           '-t', str(duration), '-vn', '-ac', '1', '-ar', str(RATE), '-f', 'f32le', '-']
    return np.frombuffer(subprocess.check_output(cmd), '<f4')


def spectrum(x):
    bins = np.fft.rfftfreq(SIZE, 1 / RATE)
    frames = np.lib.stride_tricks.sliding_window_view(x, SIZE)[::HOP]
    power = np.abs(np.fft.rfft(frames * np.hanning(SIZE)))**2
    # Spectral flux in 30 log-spaced bands, retaining percussive low-end hits.
    edges = np.unique(np.round(np.geomspace(2, SIZE // 2, 31)).astype(int))
    bands = np.add.reduceat(power, edges, axis=1)
    delta = np.diff(np.log1p(bands), axis=0).clip(min=0)
    flux = delta.sum(axis=1)
    times = (np.arange(len(flux)) * HOP + SIZE / 2 + HOP) / RATE
    mean = power.sum(axis=0)
    mass = mean.sum()
    if mass < 1e-7:
        raise ValueError('Silent excerpt')
    summary = dict(centroid_hz=round(float(mean @ bins / mass)),
                   bass_pct=round(float(100*mean[(bins >= 40) & (bins < 150)].sum()/mass), 1),
                   presence_pct=round(float(100*mean[(bins >= 2000) & (bins < 8000)].sum()/mass), 2))
    return times, flux, summary


def measure(path, start, bpm, beats, phase, tracker=None):
    period = 60 / bpm
    duration = beats * period
    x = decode(path, start, duration)
    if len(x) < int((duration-.03) * RATE):
        raise ValueError('Excerpt exceeds decoded duration')
    times, flux, stats = spectrum(x)
    # Correlation against its own shifted attack strength at one beat and four beats.
    corr = []
    for n in (1, 4, 8, 16):
        lag = round(period*n*RATE/HOP)
        if lag < len(flux)-2 and flux.std() > 1e-8:
            corr.append(round(float(np.corrcoef(flux[:-lag],flux[lag:])[0,1]),3))
    rms = np.sqrt(np.mean(x**2))
    grid = np.arange(0, beats, 1)*period + phase
    grid = grid[(grid >= 0) & (grid < duration - 1e-7)]
    local = []
    for a in grid:
        j = np.flatnonzero(abs(times-a) <= .060)
        if not len(j):
            continue
        hit = j[np.argmax(flux[j])]
        local.append([round(float(a+start),4),round(float(times[hit]+start),4),
                      round(float(flux[hit]/max(np.percentile(flux,95),1e-6)),2)])
    stats.update(start_s=round(start,5), end_s=round(start+duration,5),
                 bpm=bpm, hz=round(1/period,5), beats=beats,
                 duration_s=round(duration,5), rms_dbfs=round(float(20*np.log10(rms)),2),
                 flux_corr_1_4_8_16=corr)
    if not len(grid):
        raise ValueError("No beat falls in the selected interval")
    if tracker:
        tracked = np.asarray(json.loads(tracker.read_text(encoding='utf-8-sig'))['beatTimes'])
        if len(tracked):
            nearest = np.min(abs(tracked[:,None]-(grid+start)[None,:]),axis=0)
            stats.update(tracker_median_abs_ms=round(float(np.median(nearest)*1000),1),
                         tracker_within_50ms=int((nearest<=.05).sum()))
    return stats,local


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('song', type=Path)
    parser.add_argument('--start', type=float, required=True)
    parser.add_argument('--bpm', type=float, required=True)
    parser.add_argument('--beats', type=float, required=True)
    parser.add_argument('--phase', type=float, default=0)
    parser.add_argument('--tracker', type=Path)
    parser.add_argument('--out', type=Path)
    a=parser.parse_args()
    if min(a.bpm, a.beats)<=0 or a.start<0 or abs(a.phase)>60/a.bpm:
        parser.error('Use positive bpm/beats, a nonnegative start and phase within one beat.')
    stats,hits=measure(a.song,a.start,a.bpm,a.beats,a.phase,a.tracker)
    print(json.dumps(stats))
    if a.out:
        with a.out.open('x',encoding='utf8') as out:
            out.write('grid_source_s,local_flux_peak_source_s,strength_vs_p95\n')
            for row in hits:
                out.write(','.join(map(str,row))+'\n')


if __name__=='__main__':
    main()
