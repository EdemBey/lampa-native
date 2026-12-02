# Опись online_mod.js

Весь `/Users/banan/Developer/lampa/plugin/online_mod.js` (23 960 строк на 2026-12-01), прочитанный целиком: каждая функция и метод — что делает, шаги, сеть, хранилище, экран, что уходит плееру, кто вызывает, где это в нативе. Правила, по которым писалось: [RULES.md](RULES.md).

| Файл | Строки плагина | Что внутри |
|---|---|---|
| [01](01-ddd-handover-watch-index.md) | 1–1198 | история изменений; передача в плеер DDD (качества, плейлист, `X-DDD-*`, позиции); привязка серий к TMDB: `watchIndex`, `watchProofs`, `watchRules`, `watchStores` |
| [02](02-watch-resume-skips-player.md) | 1198–2190 | `watchTimeline`, `watchResume` («Продолжить»), `watchMenu`, `similarTitles`, `animeSkip` (опенинги и эндинги), `browserSkip`, `startPlayer`, `playWithoutPreroll` |
| [03](03-utils-kp-lumex.md) | 2190–3997 | помощники, хосты, прокси, `Utils`, поиск id Кинопоиска (`KP`), lumex, lumex2, помощники HDrezka |
| [04](04-rezka2.md) | 3997–6290 | HDrezka (`rezka2`), вход и выход, проверка Anubis |
| [05](05-kinobase-collaps-cdnmovies-filmix.md) | 6290–8902 | kinobase, collaps, cdnmovies, filmix |
| [06](06-zetflix-fancdn-fanserials.md) | 8902–11391 | zetflix, fancdn, fancdn2, fanserials |
| [07](07-videoseed-vibix-redheadsound-cdnvideohub-anilibria.md) | 11391–14030 | videoseed, vibix, redheadsound, cdnvideohub, anilibria |
| [08](08-anilibria2-animelib-kodik-alloha.md) | 14030–16800 | anilibria2, animelib, kodik, alloha (качества, субтитры, дорожки, озвучки, пропуски, маршруты помощника) |
| [09](09-turbo-kinopub-narutobased.md) | 16800–19532 | turbo (озвучки как аудио), kinopub, narutobased, список балансеров, порядок |
| [10](10-component-lang-modss.md) | 19532–21926 | страница источника (`component`), строки локализации с русским текстом, шаблоны, Modss |
| [11](11-variants-screen-main-settings-trakt.md) | 21926–23960 | экран вариантов «Где смотреть», кнопки карточки, настройки, Trakt, TimeCode |

## Чему в описи верить, а чему нет

- Описание самого плагина писалось с чтением каждой строки; выборочная сверка (`resumeTarget`, файл 02) совпала с кодом. Остальное не перепроверялось.
- Строка «Натив:» у функций — поиск по характерным словам, не построчное сравнение. «Не найдено» значит «поиск ничего не дал»: у `resolveLazyPlaylist` это оказалось неверно. Перед работой проверяй.
- Функции из чужого диапазона каждый файл описывает только по вызову; тело ищи в файле того диапазона.
- В конце каждого файла раздел «Что не понял или не дочитал».
- Зашифрованные блоки (`Utils.decodeSecret`, `eval` в строках 6308 и 23434) не расшифровывались. Ключи и токены в опись не переписаны.

## Балансеры: плагин и натив

Включены в плагине (список в строках 19254–19483) и есть в нативе: rezka2, filmix, fanserials, cdnvideohub, anilibria2, kodik, alloha, turbo.

Включены в плагине, в нативе класса нет: **collaps, collaps-dash, fancdn, narutobased**.

Выключены в плагине (`disabled: true`), в нативе нет: lumex, lumex2, kinobase, cdnmovies, zetflix, fancdn2, videoseed, vibix, redheadsound, redheadsound-dash, anilibria (API v3), animelib, kinopub.
