-- lampa-native's episode ratings page: IMDb's rating of every episode of a series, one row a series (12,400 series,
-- 2.1 MB on 2026-11-29), posted by home-server/imdb-ratings.py (weekly, a Mac at home; IMDb's non-commercial datasets).
-- data: [[season, [rating x 10 of episode 1, 2, ...; 0: none]]]. No rowid: a row is one D1 write. Applied with:
--   npx wrangler@4 d1 execute <database> --remote --file ratings.sql
CREATE TABLE IF NOT EXISTS ratings (
  imdb TEXT PRIMARY KEY, -- the series' IMDb id: tt0903747
  data TEXT NOT NULL,
  t INTEGER NOT NULL
) WITHOUT ROWID;
