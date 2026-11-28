-- lampa-native's For you (the hourly cron, refreshForYou): TMDB recommendations of every graded film, kept a week,
-- and each account's ranked cards. Applied with:
--   npx wrangler@4 d1 execute <database> --remote --file foryou.sql
CREATE TABLE IF NOT EXISTS recs (
  key TEXT PRIMARY KEY,  -- "movie_603": a graded film
  list TEXT NOT NULL,    -- TMDB's, best first: [[type, id, votes, rating 0-100, animated 0/1], ...]
  t INTEGER NOT NULL,
  name TEXT              -- the graded film's English name (For you's "because you loved …")
);
CREATE TABLE IF NOT EXISTS foryou (
  who TEXT PRIMARY KEY,  -- CUB account:profile, as the grades
  cards TEXT NOT NULL,   -- the top 60 as Home cards
  t INTEGER NOT NULL,
  why TEXT               -- JSON {"movie_603": "loved Inception"}: the graded film that gave each card most
);
-- why and name: added 2026-11-28; setup.sh's ALTERs add them to tables made before (this file alone doesn't)
