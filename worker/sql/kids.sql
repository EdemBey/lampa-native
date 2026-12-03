-- lampa-native's Kids mode: the films and series it may show. Listed and asked by the hourly cron (GET /kids/refresh;
-- more a run while it fills), read by /kids/home, /kids/check and /kids/search; a title not here, not asked yet, not
-- rated for kids or without a dub in the chosen languages is not shown. Applied with:
--   npx wrangler@4 d1 execute <database> --remote --file kids.sql
CREATE TABLE IF NOT EXISTS kids_titles (
  type TEXT NOT NULL,
  id INTEGER NOT NULL,
  card TEXT NOT NULL,       -- the Home card as JSON
  words TEXT NOT NULL,      -- its English and original names normalized as in titles, for search
  named TEXT,               -- its Bulgarian name, the same
  pop REAL NOT NULL,        -- TMDB's popularity when last listed: the order of the rows
  ok INTEGER,               -- 1: every US rating it has is G, PG, TV-Y, TV-Y7, TV-G or TV-PG; 0: not, or unrated; null: not asked
  bg INTEGER,               -- 1: a release with a Bulgarian dub, cached or seeded; 0: none; null: not asked
  ru INTEGER,               -- the same for Russian
  checked INTEGER NOT NULL DEFAULT 0, -- rating and dubs last asked (ms)
  t INTEGER NOT NULL,       -- last listed (ms, renewed weekly): off the lists for 60 days it leaves (purgeOld)
  PRIMARY KEY (type, id)
);
