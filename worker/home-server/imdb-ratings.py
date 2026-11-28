#!/usr/bin/env python3
"""Every episode's IMDb rating of the series worth it, for the app's episode ratings page (worker /ratings, D1 ratings).

IMDb's non-commercial datasets (https://developer.imdb.com/non-commercial-datasets/: personal, non-commercial use only):
title.episode (an episode's series, season and number) and title.ratings. Runs weekly on a Mac at home (launchd,
imdb-ratings.plist), the standard library only: downloads the two (65 MB, deleted after), keeps the series with at least
MIN_VOTES votes of their own and RATED_EPISODES rated episodes (no specials), and posts one row a series to the worker,
which writes those that changed: [[season, [rating x 10 of episode 1, 2, ...; 0: none]]]. Files in ~/.lampa-intros:
play_token (the TV's, never printed), worker (the worker's address), as intro-detect.py's.
--dry-run: print the counts, post nothing. --data DIR: the two files are there already.
"""
import argparse
import gzip
import json
import os
import sys
import tempfile
import time
import urllib.request

HOME = os.path.expanduser('~/.lampa-intros')
BASE = 'https://datasets.imdbws.com/'
EPISODES, RATINGS = FILES = ('title.episode.tsv.gz', 'title.ratings.tsv.gz')
MIN_VOTES = 1000       # a series' own votes: 12,400 series, 2.1 MB (5,000: 4,700 and 1 MB; measured 2026-11-29)
RATED_EPISODES = 3     # fewer is no grid
MAX_EPISODE = 2000     # a season's last episode kept (daily shows number past it)
SANE = (1000, 30000)   # series a run: outside it the files aren't what they were (D1's free plan: 100,000 writes a day)
CHUNK = 100            # series a POST, and
CHUNK_BYTES = 100_000  # their bytes: the worker checks each (10 ms of CPU on the free plan)
UA = 'episode-ratings/1'  # Cloudflare turns Python-urllib away (403)


def log(*a):
    print(time.strftime('%Y-%m-%d %H:%M:%S'), *a, flush=True)


def download(to):
    for name in FILES:
        req = urllib.request.Request(BASE + name, headers={'User-Agent': UA})
        with urllib.request.urlopen(req, timeout=600) as r, open(os.path.join(to, name), 'wb') as f:
            while chunk := r.read(1 << 20):
                f.write(chunk)  # one cut short fails as gzip below: nothing posted


def rows(path):
    """A dataset's lines as lists of fields, the header skipped."""
    with gzip.open(path, 'rt', encoding='utf-8') as f:
        next(f)
        for line in f:
            yield line.rstrip('\n').split('\t')


def series_rows(data):
    """{series id: [[season, [rating x 10, ...]]]} of the series worth it."""
    rating, worth = {}, set()  # numbers, not ids: 1.7 million titles
    for t, r, v in rows(os.path.join(data, RATINGS)):
        rating[int(t[2:])] = round(float(r) * 10)
        if int(v) >= MIN_VOTES:
            worth.add(t)
    seasons = {}  # series id -> {season: {episode: rating x 10}}
    for t, parent, s, e in rows(os.path.join(data, EPISODES)):
        if parent not in worth or not (s.isdigit() and e.isdigit()):  # \N: unknown
            continue
        s, e, score = int(s), int(e), rating.get(int(t[2:]), 0)
        if score and 1 <= s <= 9999 and 1 <= e <= MAX_EPISODE:  # no season 0: specials
            seasons.setdefault(parent, {}).setdefault(s, {})[e] = score
    return {parent: [[s, [by[s].get(e, 0) for e in range(1, max(by[s]) + 1)]] for s in sorted(by)]
            for parent, by in seasons.items() if sum(map(len, by.values())) >= RATED_EPISODES}


def chunks(series):
    """The worker's POST bodies."""
    part, size = [], 0
    for k in sorted(series):
        part.append({'imdb': k, 'd': series[k]})
        size += len(json.dumps(series[k], separators=(',', ':')))
        if len(part) == CHUNK or size >= CHUNK_BYTES:
            yield part
            part, size = [], 0
    if part:
        yield part


def post(part):
    with open(os.path.join(HOME, 'play_token'), encoding='utf-8') as f:
        token = f.read().strip()
    with open(os.path.join(HOME, 'worker'), encoding='utf-8') as f:
        worker = f.read().strip()
    req = urllib.request.Request(worker + '/ratings', data=json.dumps({'series': part}, separators=(',', ':')).encode(),
                                 headers={'X-Play-Token': token, 'Content-Type': 'application/json', 'User-Agent': UA})
    with urllib.request.urlopen(req, timeout=60):
        pass


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--dry-run', action='store_true')
    ap.add_argument('--data')
    args = ap.parse_args()
    with tempfile.TemporaryDirectory() as tmp:
        if not args.data:
            download(tmp)
        series = series_rows(args.data or tmp)
    parts = list(chunks(series))
    sizes = sorted(len(json.dumps(v, separators=(',', ':'))) for v in series.values()) or [0]
    log('series:', len(series), 'bytes:', sum(sizes), 'median:', sizes[len(sizes) // 2], 'largest:', sizes[-1], 'posts:', len(parts))
    if not SANE[0] <= len(series) <= SANE[1]:
        raise ValueError('not the number of series expected: nothing posted')
    if not args.dry_run:
        for part in parts:
            post(part)
        log('posted')


if __name__ == '__main__':
    try:
        main()
    except Exception as e:  # the log says why; next week tries again
        log('failed:', repr(e))
        sys.exit(1)
