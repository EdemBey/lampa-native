-- lampa-native's notes on a film from its Wikipedia article (Did you know, The ending, explained, the parents' note),
-- written once by Claude on the home server (film_notes.py) and read from here after (GET /notes). Applied with:
--   npx wrangler@4 d1 execute <database> --remote --file notes.sql
CREATE TABLE IF NOT EXISTS notes (
  type TEXT NOT NULL,    -- movie or tv
  id INTEGER NOT NULL,   -- TMDB's
  kind TEXT NOT NULL,    -- facts, ending or parents
  lang TEXT NOT NULL,    -- written in: the first audio language picked ("RU"), else "EN"
  value TEXT NOT NULL,   -- film_notes.py's JSON, with the quotes it rests on; {"none": true}: nothing in the article
                         -- (article "": no article), asked again a month later
  t INTEGER NOT NULL,    -- written at (ms)
  PRIMARY KEY (type, id, kind, lang)
);
