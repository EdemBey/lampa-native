# LampaX

A native Android TV app in the spirit of [Lampa](https://github.com/yumata/lampa): browse films and series from
TMDB, pick a release from TorBox or one of the online sources Lampa's plugins use, and play it in
[DDD player](https://github.com/usmanec/dddplayer). Built for a Fire TV Stick 4K (Android 11, 1.7 GB RAM), so it
uses as little memory and CPU as it can: plain Java views, no Gradle, and only two small libraries (okhttp and okio).

<p>
  <img src="docs/home.jpg" width="98%" alt="Home: the featured title over its backdrop and the Continue browsing row">
</p>
<p>
  <img src="docs/film.jpg" width="49%" alt="A series page: scores and its buttons">
  <img src="docs/episodes.jpg" width="49%" alt="Choosing an episode, with the resume point">
  <img src="docs/where.jpg" width="49%" alt="Where to watch: every source asked for the episode at once">
  <img src="docs/sources.jpg" width="49%" alt="A source's voices, with the balancer menu open">
</p>

Measured on the stick (the same 39 remote presses; details in [docs/measurements.md](docs/measurements.md)):

| | Lampa (web app) | LampaX |
|---|---|---|
| Memory on Home | 386–417 MB | 55–80 MB (GPU drawing, the default), 25–32 MB (software drawing) |
| CPU while scrolling | 6–14 % | 3–11 % |
| CPU idle on a screen | 3–8 % | 0 % |

## What it does

- **Home** like Lampa's: Continue browsing, My list, For you, New in 4K, Netflix's Top 10 for your country, what's
  popular on the streaming services, TMDB's rows; Search, Coming up and Settings at the top.
- **Film and series pages**: TMDB, IMDb, Kinopoisk, Rotten Tomatoes, Metacritic and Letterboxd scores, cast,
  trailer, seasons and episodes with watch marks, every episode's IMDb rating on one grid, More like this.
- **Sources**: TorBox's cached releases from a Torrentio-style addon, filtered by audio language; and online sources
  (Alloha, Kodik, HDrezka, Collaps, Filmix, FanCDN, FanSerials and more, picked per title like Lampa's balancers). ▶ Play picks the biggest
  cached release in your languages.
- **Plays in DDD player** with the resume point, kept in sync with Lampa through a CUB account (history, My list,
  marks, grades).
- **Voice search** with the remote's mic button, and themed picks from your grades and history.
- **Kids mode**: a simple Home of family titles with a daily time limit, left only with a PIN.
- **With a home server**: Did you know, The ending, explained, Story so far, and Ask about this moment in the player.
- **Settings**: GPU or software drawing, a memory and CPU overlay, a speed test, audio languages, and an Update row
  when GitHub has a newer release.

## How it works

```
TV: LampaX ──https──▶ your worker (Cloudflare Workers, free plan) ──▶ TMDB, MDBList, CUB, TorBox,
        │                     KV + D1, cron jobs, keys kept as secrets        a streams addon
        └── intent ──▶ DDD player ──▶ the stream
```

The TV does as little as it can: the worker you deploy to your own Cloudflare account merges each screen into one
small JSON answer and holds the API keys. Without a worker the app asks TMDB directly.

## Getting started

- **Install and set up**: [docs/setup.md](docs/setup.md): what you need, the worker, the app, connecting them,
  updating, and every host the app talks to.
- **Build and contribute**: [CONTRIBUTING.md](CONTRIBUTING.md).
- **Why it's built this way**: [docs/design.md](docs/design.md) (budgets and design rules) and
  [docs/measurements.md](docs/measurements.md) (every measurement on the stick).

## Disclaimer

LampaX is not made by, affiliated with or endorsed by Lampa, CUB, TorBox, Stremio, Torrentio, DDD player or
TMDB. It hosts no media and hosts no built-in stream list: it shows what the services you configure and its source plugins (Alloha, Kodik,
HDrezka, Collaps, Filmix, FanCDN, FanSerials, …) return, through a
worker you deploy yourself. You are responsible for what you watch and for following the law where you live and the
terms of the services you use. CUB's API is undocumented and may change; the app signs in to it as Lampa's device
login does.

<img src="docs/tmdb.svg" height="14" alt="TMDB"> This application uses TMDB and the TMDB APIs but is not
endorsed, certified, or otherwise approved by TMDB.

Episode ratings: Information courtesy of IMDb (https://www.imdb.com). Used with permission. IMDb's datasets are for
personal, non-commercial use.

## License

[MIT](LICENSE)

## Third-party software

Every APK carries [okhttp](https://square.github.io/okhttp/) 3.12.13 and [okio](https://github.com/square/okio)
1.17.5, both Apache-2.0 (Copyright Square, Inc.); `tools/check.sh` downloads and checks them into `tools/lib`
(git-ignored).

