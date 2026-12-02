# Опись online_mod.js, строки 1–1198: шапка, передача в DDD, индекс «просмотрено» (watch)

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`, строки 1–1198 (строка 1198 — начало `watchTimeline`, он не мой, дальше не читал).
Натив: `/Users/banan/Developer/lampa-native-fork/app/src/local/lampanative`.

## Оглавление
- Шапка-журнал изменений — 1–53
- Обёртка `(function(){ 'use strict';` — 55–56
- isExternalAndroidPlayer — 63–73
- attachQualityHeader — 80–96
- buildQualityList (+ normalize, add) — 102–158
- attachExternalQualities — 160–170
- sanitizePlaylist — 172–202
- resolveLazyPlaylist (+ update, doneLoading, finish, next) — 204–294
- attachQualitySources — 302–342
- setDddHeader — 344–358
- attachResumeData — 365–389
- watchIndex (id, key, canon, at, before, ends, whole, firstOf, runOn, tmdb, absolute) — 399–480
- watchProofs (bounds, stacked, armed, chain, spanOf, kodikPart, nbParts, byParts, agree, kodik) — 484–691
- watchRules (answerKey, order, rule, decide.*, place) — 695–771
- watchStores (changed, splitOf, isSplit, prefetch, counts, tmdbOf, lampaOf, armOf, arm, altOf, alt, api, groups, runs, yummy, map, stands, save, answered, server, merge, sync) — 775–1194

---

## 1. Шапка: журнал изменений (строки 1–53)
Только комментарии, кода нет. Каждая запись одной строкой (дата в шапке — как написана, порядок не по датам):
- 1 (25.10.2026) Fix
- 2 (08.11) Добавлен балансер Naruto Based (anime.home.kopenkin.tech)
- 3 (08.11) Качества по URL передаются в DDD для всех балансеров
- 4 (08.11) Качества в DDD идут через заголовок X-DDD-Quality
- 5 (21.11) Alloha через onomovie.ru + helper-сервер (server/), поиск по kp/imdb id
- 6 (08.11) Ленивое разрешение плейлиста, зеркало HDrezka
- 7 (08.11) Предпочитать быстрых провайдеров источника, откат прямого CDN
- 8 (08.11) Список качеств DDD держит 1080p и настоящие более низкие
- 9 (08.11) Карты качеств по сериям в плеере Lampa и DDD
- 10 (08.11) Хранить каждый подписанный URL качества (варианты Dzen)
- 11 (08.11) Решение Anubis proof-of-work для зеркал HDrezka
- 12 (08.11) Вход в HDrezka через нативный мост (без CORS)
- 13 (08.11) Сохранять куку Anubis вместе с куками входа
- 14 (08.11) HDrezka использует user agent OkHttp (белый список Anubis)
- 15 (09.11) Наши балансеры в списке источников MODS (modss.tv)
- 16 (09.11) Источники MODS остаются видимыми в нашем списке
- 17 (09.11) Источники MODS переключаются через его компонент, VIP заблокированы
- 18 (12.11) HDrezka: устойчивый разбор списка озвучек (CRLF, другая разметка)
- 19 (12.11) Распаковка JSON-конверта Android-моста (озвучки HDrezka)
- 20 (12.11) HDrezka: убрать HTML из подписей качеств (1080p Ultra)
- 21 (12.11) HDrezka: убрать Premium-заглушки качеств, отказ от premium-озвучек
- 22 (12.11) HDrezka: скрыть озвучки b-prem_translator (настройка для показа)
- 23 (12.11) DDD: встроенные качества по сериям для разрешённых плейлистов (HDrezka)
- 24 (12.11) DDD: стабильные ключи элементов и позиции Lampa для продолжения по сериям
- 25 (22.11) Alloha: реальный список качеств по серии, 4K по умолчанию если есть
- 26 (23.11) Alloha: внутренние дорожки озвучки (Украинский: 1+1 / HDREZKA / English) в отдельном фильтре «Дорожка»
- 27 (23.11) Alloha: субтитры (все дорожки файла) в плеере
- 28 (23.11) Alloha: переключение внутренних дорожек из меню звуковых дорожек плеера
- 29 (23.11) Alloha: дорожки и субтитры по сериям (следующие серии могут быть другим файлом)
- 30 (23.11) Внешний Android-плеер: элементы плейлиста сохраняют субтитры
- 31 (23.11) Alloha: озвучки для DDD (X-DDD-Voiceover-Path)
- 32 (23.11) Alloha: метка 4K и диапазон серий рядом с озвучкой; диапазон общий с Kodik и Turbo
- 33 (23.11) HDrezka в браузере: вход и страницы через helper Alloha (нет CORS, пропускает только app user agent)
- 34 (23.11) HDrezka в браузере без сервера: мост Tampermonkey (plugin/rezka-bridge.user.js)
- 35 (23.11) Поле адреса сервера также в настройках Turbo и HDrezka (то же значение, что в Alloha)
- 36 (23.11) HDrezka: сначала сезоны (каждый, что есть у любой озвучки), озвучки после сезона с диапазоном серий (один запрос на озвучку)
- 37 (23.11) Фильтр: ряд сезонов перед рядом озвучек во всех балансерах
- 38 (24.11) Открытия/концовки аниме для кнопки Skip в DDD (X-DDD-Segments): тайминги YummyAnime, запасной AniSkip
- 39 (24.11) Skip: AniSkip первым при известном MAL id, YummyAnime только без него; Naruto Based получает свой url skip-times
- 40 (24.11) Skip: YummyAnime и AniSkip вместе для каждого балансера (и Naruto Based); DDD сливает
- 41 (24.11) Skip для обычных сериалов: url TheIntroDB и IntroDB для DDD (intro, recap, credits)
- 42 (24.11) Skip в собственном плеере Lampa: своя кнопка и метки на таймлайне, AniSkip подбирается по длине загруженного видео
- 43 (24.11) Skip для аниме: AniSkip для серии и соседних, DDD берёт по длине видео; YummyAnime только для загрузки Kodik с выбранной озвучкой
- 44 (25.11) Skip на Alloha: собственные метки открытия/концовки плеера (bnsi skipTime) через /skips helper
- 45 (25.11) Единое «просмотрено» для балансеров и TorBox: ключ TMDB сезон/серия с Timeline.link (синхронизация сервера TimeCode); непроверенная нумерация держит свой ключ
- 46 (25.11) Просмотрено: аниме с одним сезоном TMDB делится по датам выхода как список серий Lampa; старые отметки получают ссылку на карточку один раз (только TimeCode, не CUB)
- 47 (25.11) Просмотрено: непроверенные сезоны аниме сверяются с YummyAnime и группой «Seasons» TMDB, иначе спрашивают один раз перед воспроизведением (записи Kodik: из меню элемента); ответы синхронизируются через Lampac Storage
- 48 (25.11) Просмотрено: KinoPub входит в общий ключ; релизы AniLibria, AniLiberty и AnimeLib сопоставляются из меню элемента
- 49 (25.11) Просмотрено: записи Kodik ставятся по YummyAnime (TV-часть франшизы с shikimori id записи)
- 50 (25.11) Кнопка «По сериям»: сезон → серия (нумерация Lampa, с прогрессом) → источник; источник открывается на этой серии
- 51 (25.11) URL-параметры плагина ?lampac=…&alloha=… заполняют пустые адреса серверов при старте
- 52 (25.11) Настройка «Адрес Lampac»: грузит его timecode.js (серверная синхронизация «просмотрено»), выключена если пусто
- 53 (22.11) Naruto Based: замена музыки концовки Steel Ball Run, как в плеере сайта

Строки 54 — пусто; 55–56: `(function () { 'use strict';` — вся логика плагина внутри одного IIFE (закрывается дальше, не в моём диапазоне).

---

## 2. Передача во внешний плеер DDD

Над `isExternalAndroidPlayer` (58–62) висит комментарий «Start playback without Lampa's CUB preroll… continue_play + PlayerPlaylist перед Player.play()» — к самой функции он не относится (остаток старого кода); про preroll в моём диапазоне ничего не делается.

### isExternalAndroidPlayer (строки 63–73)
- Что делает: говорит, выбран ли внешний Android-плеер.
- Шаги: 1. Есть `window.Lampa`, `Lampa.Platform.is` — функция, `Lampa.Platform.is('android')` истинно. 2. Есть `Lampa.Storage.field`, и `Lampa.Storage.field('player') === 'android'`. Возвращает Boolean.
- Хранилище: читает настройку `player` через Storage.field.
- Кто вызывает: attachExternalQualities (162), дальше по файлу много мест: 1836, 2112–2131, 2159, 16681, 17180–17181, 17325, 18387, 19011, 22479.
- Натив: не найдено как функция (в нативе плеер один — DDD, проверки нет).

### attachQualityHeader(first) (80–96)
- Что делает: кладёт карту качеств в заголовки интента `X-DDD-Quality`.
- Шаги: 1. Если нет `first` или `first.ddd_quality` — выход. 2. Копирует `first.headers`: объект — `Object.assign`, массив — пары [имя, значение, …]. 3. `headers['X-DDD-Quality'] = first.ddd_quality`; пишет назад в `first.headers`.
- Плеер: заголовок X-DDD-Quality (JSON-строка списка `[{name,url}]`).
- Кто вызывает: attachExternalQualities (168); строка 18838 (другой код).
- Натив: `DddExtras.java` — `withQuality(headers, json)`, константа `QUALITY`.

### buildQualityList(item) (102–158)
- Что делает: из карты `item.quality` собирает список DDD `[{name, url}]`; «Auto» — собственный url элемента, если его нет в карте.
- Шаги: 1. Нет `item.quality` — `[]`. 2. Вложенная `normalize(url)`: пусто → `''`; `//…` → `https:` + url; не начинается с `http` → `''`. 3. Вложенная `add(name,url)`: нормализует, пропускает пустые и уже виденные url (`seen`), имя = `String(name||'Quality')` без символов ​. 4. Массив `quality`: строка → «Quality N»; объект → `label || name || 'Quality N'`, url = `url || file`. 5. Объект-карта: для каждого собственного ключа значение — строка или `.url`/`.file`; имя — `value.label` если есть, иначе ключ. 6. `currentUrl = normalize(item.url)` (если строка). Список пуст — возвращает пустой. 7. Если текущего url нет в списке и он есть — вставляет в начало `{name:'Auto', url:currentUrl}`.
- Кто вызывает: attachExternalQualities (164), attachQualitySources (319).
- Натив: `DddExtras.java` — `qualityJson(qualities, current)` (строка 23).

### attachExternalQualities(first) (160–170)
- Что делает: для внешнего плеера превращает карту качеств элемента в `ddd_quality` и заголовок.
- Шаги: 1. Выход, если нет first, уже есть `ddd_quality` или нет `quality`. 2. Выход, если не внешний Android-плеер. 3. `list = buildQualityList(first)`. 4. Если `list.length > 1` — `first.ddd_quality = JSON.stringify(list)` и `attachQualityHeader(first)`.
- Кто вызывает: строка 2112 (в моём диапазоне нет).
- Натив: `DddExtras.qualityJson` (одно качество не передаётся — не проверял условие >1 в Java).

### sanitizePlaylist(first, playlist) (172–202)
- Что делает: чистит плейлист для intent: оставляет url, title, timeline, субтитры.
- Шаги: 1. Для каждого элемента: `{url, title, timeline}`. 2. Субтитры: из `item.subtitles` оставляет объекты с `url` (непустая строка) и `label != null`; превращает в `{label:String, url}`. 3. Если есть — `out.subs = subs` и `out.subtitles = subs` (Lampa Android читает `video_list.subtitles`; без url/label её парсер роняет весь плейлист). 4. Убирает элементы без url. 5. Считает `size` = сумма длин `JSON.stringify(item.subs)`; если `size > 200000` — у всех элементов, кроме у которого `url === first.url`, удаляет `subtitles` (лимит интента ~1 МБ).
- Плеер: playlist `[{url, title, timeline, subs, subtitles}]`.
- Кто вызывает: строка 2124.
- Натив: `DddExtras.java` — `dropsOtherSubs(subs)` (порог 200000, строки 99–103).

### resolveLazyPlaylist(playlist, callback) (204–294)
- Что делает: элементы, у которых `url` — функция (ленивое разрешение), по очереди разрешает; показывает прогресс; возвращает плейлист только с готовыми url.
- Шаги: 1. `lazy` — элементы с `typeof item.url === 'function'`. Нет ни одного — сразу `callback(playlist)`. 2. `limit = min(lazy.length, 120)`. 3. Вложенная `update()`: пишет в `.loading-layer .loading-layer__text` текст `online_mod_playlist_prepare` + `done / limit`. 4. `doneLoading()`: `Lampa.Loading.stop()`. 5. `finish()`: один раз; стоп загрузки; `callback(playlist.filter(url — непустая строка))`. 6. `next()`: если отмена или `index >= limit` — finish. Берёт `lazy[index++]`, ставит таймер 15000 мс: по таймеру url = `''`, done++, update, next. Вызывает `item.url(cb)`: в cb (если не вызван) очищает таймер, done++, update, next. При исключении — url = `''`, done++, next. 7. Перед стартом `Lampa.Loading.start(cb)` — отмена по кнопке ставит `cancelled = true`; затем update(), next().
- Экран: ключ строки `online_mod_playlist_prepare` — «Подготовка плейлиста: » (ru), «Preparing playlist: » (en; определён на строке 21128).
- Кто вызывает: строка 2163.
- Натив: не найдено (grep по «Подготовка плейлиста», 15000 в Playback/Online/PlayProxy ничего не дал).

### attachQualitySources(first, playlist) (302–342)
- Что делает: описания качеств по каждой серии — заголовок `X-DDD-Quality-Sources`.
- Шаги: 1. Выход, если нет first/playlist/пуст. 2. Для каждого элемента с индексом: есть `qualitySourceUrl` — `sources[index] = url`; иначе `buildQualityList(item)`, если длина > 1 — `sources[index] = list` (встроенный список). 3. Нет записей — выход. 4. Копирует headers как в attachQualityHeader, ставит `X-DDD-Quality-Sources = JSON.stringify(sources)`.
- Кто вызывает: 2122.
- Натив: `DddExtras.java`, константа `SOURCES`, `headers(base, items, first, voiceover)`.

### setDddHeader(first, name, value) (344–358)
- Что делает: добавляет один заголовок в `first.headers` (копирует объект/массив пар как выше).
- Кто вызывает: attachResumeData (387–388), 2104, 2118. Натив: `DddExtras.headers`.

### attachResumeData(first, playlist) (365–389)
- Что делает: даёт DDD стабильные ключи серий и позиции продолжения.
- Шаги: 1. По каждому элементу: если `item.ddd_key` — `keys[index] = ddd_key`. 2. `view = item.timeline`: если `view.time > 5` и не `view.percent >= 95` — `positions[index] = Math.round(view.time*1000)` (мс). 3. Есть ключи — `setDddHeader('X-DDD-Item-Keys', JSON)`; есть позиции — `'X-DDD-Positions'`.
- Плеер: заголовки X-DDD-Item-Keys, X-DDD-Positions.
- Кто вызывает: 2123, 2131 (с `[first]`).
- Натив: `DddExtras.java` (KEYS, POSITIONS в `headers()`); `Timeline.java:248` — то же правило (>5 с и <95%); `Online.java:149` — ключ строки.

---

## 3. «Просмотрено»: общий блок (комментарий 391–395)
Один «просмотрено» для всех источников: канонический эпизод = TMDB сезон/серия карточки (ключ собственной карточки Lampa), с `Timeline.link`, чтобы сервер TimeCode различал серию. Источник с недоказанной нумерацией держит свой ключ — догадочная отметка не пишется. Теги `@module watch`, `@module watch-index` (396–397) — только маркеры.

Натив для всего блока watch: `WatchPlace.java` (чистые правила), `WatchPlaceStore.java` (хранилища и сеть), `WatchPlaceRow.java`; общая запись проверена по названиям методов (ниже указаны соответствия).

## 4. watchIndex (399–480): числа сезонов TMDB, чистые функции
Объект; `// @end watch-index` на 481.

- **id(card)** (400–402) — `(card.source && card.source != 'cub' ? card.source : 'tmdb') + '_' + card.id`. Натив: `WatchCard.idOf(source,id)` (WatchPlaceStore:32).
- **key(card, season, episode)** (404–406) — ключ таймлайна Lampa: `[season, season>10 ? ':' : '', episode, card.original_title].join('')`. Натив: `WatchPlace.key(originalTitle, season, episode)` (135).
- **canon(anchor, episode, counts)** (409–418) — якорь `[e0,S,E]`: эпизод источника e0 = S:E, остальные идут дальше по сезонам. Шаги: s=S; e = E + (episode − e0); e<1 → null; пока есть counts[s] и counts[s+1] и e>counts[s]: e −= counts[s], s++; результат `{season:s, episode:e}` если counts[s] есть, иначе null. Последний сезон принимает переполнение (TMDB отстаёт). Натив: `WatchPlace.canon` (140).
- **at(n, counts)** (421–423) — n-й эпизод шоу по всем сезонам: `canon([1,1,1], n, counts)`. Натив: `WatchPlace.at` (152).
- **before(counts, season)** (425–429) — сумма эпизодов сезонов до данного. Натив: `before` (157).
- **ends(counts)** (431–438) — `{0:true, …}` для каждой накопленной суммы концов сезонов. Натив: `ends` (164).
- **whole(n, counts)** (440–446) — n равно точной сумме целых первых сезонов. Натив: `whole` (176).
- **firstOf(runs, season)** (448–454) — наименьший `r[2]` для сезона в `runs` (Absolute alt.a); 0 если нет. Натив: `firstOf` (186).
- **runOn(runs, season, counts)** (457–460) — если первый номер сезона больше числа его серий — вернуть этот номер (сквозная нумерация, One Piece S22 = 1089..1155), иначе 0. Комментарий: shortcut — сезон со сквозным стартом ≤ своего счёта не замечается. Натив: `runOn` (195).
- **tmdb(alt, r, counts)** (465–468) — последний шаг: число «с 1» → номер TMDB при сквозной нумерации (`episode + first − 1`), только если `r.episode < first` и (`≤ counts[season]` или нет следующего сезона). Натив: `tmdb` (202).
- **absolute(a, n, counts)** (471–479) — абсолютный номер n источника → номер TMDB по запускам `a`; false при n<1 или пустом; null если у TMDB есть сезоны после последней группы (группа устарела); номер за концом идёт в последнем сезоне. Натив: `absolute` (210).

## 5. watchProofs (484–691): что доказывает нумерацию
Чисто, кроме `armOf()`. `// @end watch-proofs` на 692.

- **bounds(parts)** (486–492) — накопленные границы `[12,13]→[0,12,25]`. Натив: `bounds` (223).
- **stacked(part, episode, counts)** (495–512) — франшизная часть Kodik по сериям TV-частей до неё. Шаги: part.index −2 → null; index<0 или episode<1 → false; from = bounds[index]; hi = любая последующая граница совпала с концом сезона TMDB; если !hi и !ends[from] → null; part.first>1 и ≠ from+1 → null; at = at(first>1 ? episode : from+episode), start = at(from+1); нет одного — false; start.episode > counts[start.season] → null; результат `hi || at.season === start.season ? at : null`. Натив: `stacked` (230).
- **armed(part, q, counts)** (516–547) — часть Kodik, которой нет в YummyAnime: сезон из arm. Шаги: false, если нет me, q.split, нет q.tmdb>0, episode<1, me.first>1, или другая часть с тем же shiki; `mine = armOf(me.shiki)` — нет → null (ждём); mine.d ≠ q.tmdb или s<1 → false; по всем частям: нет ответа → ждать; предыдущая часть с ошибкой без `u` → lost; части того же сезона: before += n (до себя), sum += n; wait → null; lost → false; total = counts[mine.s]; false если нет total, sum>total, sum<total и (есть следующий сезон или before), или episode > me.n; иначе `{season:mine.s, episode:before+q.episode}`. Shortcuts в комментариях: сезон-разбивка Lampa, сквозные номера, запись из нескольких сезонов не ставятся; часть без отображения (u) пропускается; порядок внутри сезона — Kodik/YummyAnime, не по aired_at. Натив: `armed(part,q,counts,armOf)` (250).
- **chain(span, seasons)** (550–555) — сезоны источника — последовательные куски одной абсолютной нумерации: первый с 1, каждый следующий начинается там же, где закончился предыдущий (±1). false при `seasons<=1` или длине ≠ seasons. Натив: `chain` (281).
- **spanOf(ids, lists)** (557–571) — [min,max] номеров серий по season_id в списках голосов (`episode_id` через parseInt, ≥0); null для сезона без серий. Натив: `spanOf` (306, `jsInt` 295 — аналог parseInt).
- **kodikPart(seasons, items, tv, season_id)** (575–608) — где слитый сезон Kodik стоит среди TV-частей франшизы. Шаги: bounds=[0]; для каждого сезона кроме `single` и `kodik_key==='0'`: собирает номера серий ≥1 по всем items, shiki = первый `shikimori_id`; без shiki — пропуск; low = минимальный; если season.id == season_id — at = индекс в all; в all кладёт `{shiki,n,first}`; если tv не знает shiki — пропуск (ONA/спецвыпуск не считаются TV); для своего сезона index = текущий, first = low; bounds += n. Результат: `{index: tv ? index : -2, bounds: tv ? bounds : [0], first, all, at}`. −2 — YummyAnime ещё не ответил; −1 — не TV-часть. Натив: `kodikPart` (330).
- **nbParts(episodes)** (611–628) — Naruto Based: записи MAL; для каждого malId `{shiki: malId, n (макс номер), first (мин номер)}` (только цифровые episodeNumber); возвращает по malId `{index:-1, at:i, bounds:[0], first, all}`. Натив: `nbParts` (379).
- **byParts(parts, counts, q)** (631–640) — список сезонов, выбранный в меню сопоставления: null если нет parts, есть q.src, длина ≠ q.seasons или нет parts[season−1]. from = bounds[season−1], n = parts[season−1], run = season>1 && q.min>from; top = (season<длины) ? (run?from:0)+n : ∞; null при q.max>top или run && q.max<=n (сквозная нумерация, подходящая и «с 1», не различается); иначе `at(run ? episode : from+episode)`. Натив: `byParts` (401).
- **agree(alt, counts, q)** (644–672) — списки сезонов других источников доказывают этот сезон. Шаги: confirmed = alt.g и alt.y длиной >1, равной, все кроме последнего совпадают; если g и y оба длины q.seasons и не confirmed — null (источники считают по-разному); для [alt.y, alt.g]: parts длины q.seasons, n = parts[season−1]; bounds; run = q.min>1; пропуск если q.min ≠ (run? from+1 : 1) или q.max ≠ (run?from:0)+n; для y без run и без confirmed требует `ends[from] && ends[from+n]`; take(stacked({index:season−1,bounds,first:q.min}, episode, counts)); take фиксирует clash при расхождении. Если собственные сезоны TMDB те же (q.seasons == число counts, min==1, max==counts[season]) — тоже take. Результат `out && !clash ? out : null`. Натив: `agree` (416).
- **kodik(alt, counts, q)** (676–690) — запись Kodik (один shikimori id) = TV-часть YummyAnime с этим id. Шаги: q.src вида `shiki:N`; k = индекс N в alt.ys; null если k<0, q.part, season≠1, нет alt.y, q.min≠1 или q.max≠alt.y[k]; если alt.g и не равна alt.y — null; bounds(alt.y); без alt.g требуется `ends[bounds[k]] && ends[bounds[k+1]]`; r = stacked({index:k,bounds,first:1}, episode, counts); `r === false ? null : r` (только пользователь решает «не связывать»). Натив: `kodik` (454).

## 6. watchRules (695–771): порядок решений
Результат: `{season,episode}` — доказано/ответ; false — никогда не связывать; null — не доказано (спросить). `// @end watch-rules` на 772.

- **answerKey(q)** (698–700) — ключ ответа меню: есть src → (part ? `src:season` : `src`); иначе `balancer:season`. Натив: `answerKey` (472).
- **order** (705) — `['answer','listed','part','group','release','season']`.
- **rule(map, counts, anime, q, alt)** (706–714) — по порядку зовёт `decide[name]`; первый ответ не-undefined записывается в `q.by` и возвращается. Натив: `rule` (477).
- **decide.answer** (717–722) — ответ пользователя: own = map[answerKey]; saved = (q.src или own определён) ? own : map['std:'+season]; 0 → false; есть якорь → `canon(saved, episode, counts) || false`.
- **decide.listed** (724–726) — `byParts(map.parts, counts, q) || undefined`.
- **decide.part** (729–731) — если q.part: при `part.index === -1 && part.all` — `armed`, иначе `stacked`.
- **decide.group** (735–738) — абсолютная нумерация (One Piece): one = q.seasons===1 && (season==1 или <0) && (max > counts[1]+(counts[2]||0) или (min===1 && max>counts[1] && whole(max))); если есть alt.a, нет q.split, (one или chain(q.span,q.seasons)) и (нет q.src или `alt.ys && q.src === 'shiki:'+alt.ys[0]`) — `absolute(alt.a, episode, counts)`.
- **decide.release** (740–742) — есть q.src → null (нумерация по релизам не угадывается).
- **decide.season** (744–759) — собственный сезон/серия против TMDB: same={season,episode}; нет counts[1] → same; нет counts[season] → anime ? null : same; before = before(counts, season); last = нет следующего сезона; если before и q.min>before → (max>counts[season] && (last || max<=before+counts[season])) ? at(episode) : null; если max>counts[season] и не last → (season==1 && whole(max)) ? at(episode) : null; alike = !q.seasons || q.seasons === число сезонов counts; итог `!anime || season==1 || map.std && alike || (q.split && q.seasons===число сезонов && min===1 && max===counts[season]) ? same : null`.
  Натив всех decide: внутри `WatchPlace.rule` (477–546).
- **place(map, counts, anime, q, alt)** (762–770) — r = rule(); если r===null и есть alt — `q.src ? kodik(...) : agree(...)`, при успехе `q.by = 'entry'`/`'agree'`; в конце `tmdb(alt, r, counts)`. Натив: `place` (547).

## 7. watchStores (775–1194): что берётся из сети и хранится
`// @end watch-stores` на 1195.

- **onPlaces** (777) — слушатель (null); **changed(id)** (778–780) — вызывает onPlaces(id), если задан (сбрасывает строки «По сериям»). Натив: не искал.
- **splits** (782) / **splitOf(card)** (783–789) — кэш разбиения единственного сезона TMDB по датам выхода (как список серий Lampa). Шаги: если нет — читает `Lampa.Storage.get('online_mod_watch_split','{}')`; не объект — {}; возвращает значение для `id(card)` только если `Lampa.Utils.countSeasons(card) === 1` (TMDB может позже разбить на настоящие сезоны). Хранилище: `online_mod_watch_split`. Натив: `WatchPlaceStore.splitOf(card)` (49) — ключ `online_mod_watch_split` в нативе не найден по grep.
- **isSplit(card)** (792–795) — в разбиении ≥2 частей. Натив: `isSplit` (54).
- **prefetch(card, force)** (795–816) — подгружает разбиение. Шаги: выход если нет card.id/original_name/Lampa.Api.seasons/Lampa.Utils.splitEpisodesIntoSeasons; known = splitOf (заодно грузит кэш); выход если countSeasons ≠ 1 или (!force && known). `Lampa.Api.seasons(card,[1],cb)`: eps = `episodes_original || episodes` сезона 1; parts = `Lampa.Utils.splitEpisodesIntoSeasons(eps)`; out[k] = длина; сохраняет `splits[id]`; если ключей >200 — удаляет самый старый; `Storage.set('online_mod_watch_split')`. Сеть: через API Lampa (TMDB), без прямого запроса. Натив: `splitCounts(partSizes)` (91) — только подсчёт, загрузки не нашёл.
- **counts(card)** (818–832) — номер сезона TMDB → число серий: при разбиении — из split (ключи числами); иначе из `card.seasons` (`season_number>0 && episode_count>0`). Натив: `counts` (60).
- **tmdbOf(card, season, episode)** (834–840) — серия Lampa → номер TMDB: без разбиения `{season, number: episode}`; с разбиением сумма предыдущих частей, сезон 1.
- **lampaOf(card, season, number)** (842–849) — обратно; последняя часть берёт переполнение. Натив обоих: не найдено по имени (не искал глубже).
- **arms** (851), **armWait** (852), **armOf(mal)** (853–860) — кэш ответов arm: читает `online_mod_watch_arm` ('{}'); ключ `'m'+mal` (чтобы сохранить порядок вставки); ответ годен 7 суток (604800000 мс), ошибочный `e` — 10 минут (600000 мс); иначе null. Натив: `WatchPlace.Arm`, «armOf, line 853» в комментарии `WatchPlace.java:46`; хранилище `online_mod_watch_arm` не найдено grep-ом.
- **arm(card, all)** (861–898) — спрашивает arm про каждый MAL-id частей. Шаги: только карточки `tmdb_…`; todo — части без свежего ответа и не в ожидании; для каждого: `armWait[mal]=true`; `Lampa.Reguest`, timeout 5000, `net.silent` GET `https://arm.haglund.dev/api/v2/ids?source=myanimelist&id=<mal>`; из ответа `themoviedb` (d) и `themoviedb-season` (s): с d — `{t:now,d,s}`, без отображения — `{t,e:1,u:1,d:0,s:0}`; ошибка — `{t,e:1,d:0,s:0}`. Когда все ответили: хранит 500 последних, `Storage.set('online_mod_watch_arm')`, если есть s>=1 — `changed(id)`. Сеть: arm.haglund.dev, без прокси. Натив: `WatchPlaceStore.armTodo` (108), `armUrl` (118, тот же URL), `armPut` (132), `armTrim` (137).
- **alts** (900), **waits** (901), **altOf(card)** (902–906) — кэш списков других источников по карточке (`online_mod_watch_alt`): `{t, k (kp id), y (части TV YummyAnime|0), ys (shiki-id), g (группа Seasons TMDB|0), a (Absolute TMDB|0)}`. Натив: `WatchPlace.Alt`.
- **alt(card, call)** (907–958) — собирает alt. Шаги: id (нужны card.id и original_name); kp = `kinopoisk_id || kp_id`; свежесть: `have` моложе 43200000 мс (12 ч) и (`have.k` или нет kp) и есть ключ `a` и (`have.y` или kp или нет `yani_order_urls` или моложе 600000 мс) — сразу call; идёт ожидание — добавляет call в очередь; иначе left=3, `settle(key, parts)`: пишет `out[key] = parts || have[key] || 0`, при завершении всех трёх — `alts[id]=out`, 200 последних, `Storage.set('online_mod_watch_alt')`, если y/ys/g/a изменились — `changed(id)`, вызывает ожидающих. Запросы: yummy(), затем (если карточка `tmdb_` и есть `Lampa.TMDB.api`) `tv/<id>/episode_groups` → groups() и runs(); иначе listed([]). Натив: `WatchPlaceStore.altFresh` (147), `altChanged` (153).
- **api(path, ok, fail)** (959–963) — `Lampa.Reguest`, timeout 5000, `net.silent(Lampa.TMDB.api(path + '?api_key=' + Lampa.TMDB.key()))`. Ключ TMDB берётся у Lampa. Натив: не искал.
- **groups(card, all, call)** (966–1012) — группа «Seasons» (type 6) TMDB. Шаги: before[сезон] = накопленные серии по `card.seasons`; list = группы type==6; если не одна — call(0) (комментарий: несколько — никакой); запрос `tv/episode_group/<id>`; каждая группа — абсолютные номера серий (`before[s]+episode_number`), спецсерии (seasons 0) пропускаются; целостность: непрерывный отрезок без повторов; runs сортируются; каждая начинается в `next`; результат — массив длин, иначе 0. Натив: `groupsPick` (159), `groupsOf` (173).
- **runs(card, all, call)** (1016–1051) — группа Absolute (type 2, с наименьшим `episode_count`, без спецсерий). Шаги: если у карточки <2 сезонов с сериями — 0; запрос `tv/episode_group/<id>`; все серии с season>0 и episode>0; сортировка по `order` (при равенстве — по исходному порядку); сворачивает в `[n, season, firstEp, len]`; пусто — 0. Натив: `runsPick` (217), `runsOf` (237).
- **yummy(card, call)** (1053–1096) — эпизоды TV-частей франшизы по порядку просмотра. Шаги: kp; fail → call(0); `one(v, ok)`: `animeSkip.get('/anime/<anime_url||anime_id>?need_videos=false')`; без kp — страница `card.yani_order_urls[0]`, иначе fail; с kp — `animeSkip.get('/anime?limit=1&kp_ids=<kp>')`, нет `list[0]` — fail; `walk`: TV = `viewing_order` с `type.alias=='tv'` (нет — первая); для каждого `eps.aired === 0 ? 0 : eps.aired || eps.count || 0`; id = `remote_ids.shikimori_id || myanimelist_id`; лишние нули в конце снимаются; `call(parts.every(Boolean)? parts : 0, ids)`. Сеть: через объект `animeSkip` (определён вне моего диапазона). Натив: `WatchPlaceStore.yummyTv` (264), `yummyPath` (277), `yummyPart` (283), `yummyParts` (299); `OnlineSkips.java` содержит `kp_ids=`.
- **store** (1097) `'online_mod_watch_map'` — ключ ответов пользователя; **map(card)** (1098–1100) — `Storage.get(store)[id(card)] || {}`. Натив: ключ не найден grep-ом.
- **stands(c, counts)** (1102–1107) — ответы стоят, пока сезоны те же (последний может расти): для i<последнего `counts[i+1] === c[i]`, для последнего `>=`. Натив: `stands` (314).
- **save(card, patch)** (1110–1128) — записывает ответ меню: cur из all[id] (если patch не null и `c` не стоит — сбрасывает); null в patch удаляет ключ; `cur.t=Date.now()`, `cur.c` = размеры сезонов; `Storage.set(store, all)`; `cached=null`; `changed()`; `sync()`. Натив: `save` (371).
- **answered(card)** (1130–1137) — есть ответы (кроме `t`, `c`), если они ещё стоят. Натив: `answered` (358).
- **uid** (1138) — `''`.
- **server()** (1140–1143) — адрес Lampac из `online_mod_lampac_server`: убирает пробелы и хвостовые `/`, добавляет `http://` если нет схемы. Хранилище: `online_mod_lampac_server`. Натив: не найдено.
- **merge(mine, theirs)** (1145–1154) — по каждой карточке побеждает запись с большим `t` (при равенстве — моя); запись только на одной стороне сохраняется. Натив: `merge` (392).
- **sync(call)** (1157–1193) — делится ответами через Storage-модуль Lampac. Шаги: без адреса — done. `net.timeout(3000)`. `run()`: GET `<server>/storage/get?path=onlinemod&pathfile=watchmap&uid=<uid>`; из `json.success && json.data` парсит JSON; слияние с локальным; если локальное изменилось — `Storage.set(store)`; если итог ≠ чужому — `$.ajax POST <server>/storage/set?path=onlinemod&pathfile=watchmap&uid=…`, тело — JSON-текст, `contentType:false, processData:false, timeout:3000`. Если uid есть — run; если `uid === false` — done; иначе GET `<server>/timecode.js` (dataType text, без прокси) и вытаскивает `server_uid = '…'` регуляркой, иначе `Lampa.Storage.get('lampac_unic_id')`, иначе `false`; нашёлся uid — run. Shortcut в комментарии: все записи хранятся (~100 байт), чистка по `t`, если файл дойдёт до 10 МиБ. Натив: не найдено (grep по `storage/get`, `timecode.js`, `watchmap` пусто).

---

## Что не понял или не дочитал
- Прочитал все строки 1–1198 целиком. Дальше (1198+) не читал.
- Комментарий над isExternalAndroidPlayer (58–62) про «CUB preroll / continue_play / PlayerPlaylist» относится к коду, которого в моём диапазоне нет; не понял, где он используется.
- `animeSkip` (в yummy) определён вне диапазона: его адрес и прокси не записал.
- `Lampa.Reguest`, `Lampa.TMDB.api/key`, `Lampa.Api.seasons` — внутренности Lampa; запросы идут через них (прокси Lampa/TMDB), точный адрес TMDB не виден в моём коде.
- Натив для `changed/onPlaces`, `tmdbOf/lampaOf`, `api`, `server`, `sync`, ключей хранилища `online_mod_watch_*` и `online_mod_lampac_server` — не найден по grep (не гадаю). Для `WatchPlace/WatchPlaceStore` совпадение проверено только по названиям методов и комментариям, не по построчному сравнению логики.
- «Натив» для resolveLazyPlaylist: `OnlinePicker.link` (подготовка плейлиста, 15 с на серию, не больше 120) — исправлено при сверке.
