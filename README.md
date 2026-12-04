# LampaX

A native Android TV app in the spirit of [Lampa](https://github.com/yumata/lampa): browse films and series from
TMDB, pick a release from TorBox or one of the online sources Lampa's plugins use, and play it in
[DDD player](https://github.com/usmanec/dddplayer). Built for a Fire TV Stick 4K (Android 11, 1.7 GB RAM), so it
uses as little memory and CPU as it can: plain Java views, no Gradle, and only two small libraries (okhttp and okio).

> **Required: [DDD Player Plus](https://github.com/EdemBey/dddplayer/releases) 1.11.0 or later.** LampaX has no
> player of its own: every film and episode, from any source, plays in DDD. Install it on the TV before LampaX.
> Torrents without a TorBox key need 1.11.0 or later: its built-in torrent engine plays the magnet LampaX hands it.
> DDD Player Plus 1.12.1 and later has its own package, `io.github.edembey.dddplayer`; LampaX finds it or the older
> `top.rootu.dddplayer`. With other players installed it asks which one plays; another player gets the link alone, and
> LampaX offers to install DDD Player Plus from there.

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
- **Sources**: releases from Torrentio, filtered by audio language: through TorBox with your key, or with no key as
  a torrent DDD streams itself; and online sources
  (Alloha, Kodik, HDrezka, Collaps, Filmix, FanCDN, FanSerials and more, picked per title like Lampa's balancers). ▶ Play picks the biggest
  cached release in your languages.
- **Plays in DDD player** with the resume point, kept in sync with Lampa through a CUB account (history, My list,
  marks, grades).
- **Voice search** with the remote's mic button, and themed picks from your grades and history.
- **Kids mode**: a simple Home of family titles with a daily time limit, left only with a PIN.
- **Settings**: GPU or software drawing, a memory and CPU overlay, a speed test, audio languages, and an Update row
  when GitHub has a newer release.

## How it works

```
TV: LampaX ──https──▶ TMDB, CUB, TorBox, Torrentio, the online sources
        └── intent ──▶ DDD player ──▶ the stream
```

The app asks every service itself; nothing has to be deployed. It can still talk to a Cloudflare worker if one is
set, but the worker's code is not in this repository: it lives in the original project, [fedossayenko/lampa-native](https://github.com/fedossayenko/lampa-native).

## Getting started

- **Install and set up**: [docs/setup.md](docs/setup.md): what you need, the app,
  updating, and every host the app talks to.
- **Build and contribute**: [CONTRIBUTING.md](CONTRIBUTING.md).
- **Why it's built this way**: [docs/design.md](docs/design.md) (budgets and design rules) and
  [docs/measurements.md](docs/measurements.md) (every measurement on the stick).

## Disclaimer

LampaX is not made by, affiliated with or endorsed by Lampa, CUB, TorBox, Stremio, Torrentio, DDD player or
TMDB. It hosts no media and hosts no built-in stream list: it shows what the services you configure and its source plugins (Alloha, Kodik,
HDrezka, Collaps, Filmix, FanCDN, FanSerials, …) return. You are responsible for what you watch and for following the law where you live and the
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

