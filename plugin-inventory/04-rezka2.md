# Опись online_mod.js: строки 3997–6290 (балансер rezka2 / HDrezka)

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`. Натив: `/Users/banan/Developer/lampa-native-fork/app/src/local/lampanative` (главное: `Rezka.java`, `RezkaSite.java`; настройки входа в `Settings.java` ~172–180).
Диапазон прочитан целиком (3997–6290), кусками по 450–510 строк.

Общее: `rezka2(component, _object, config)` — конструктор балансера, регистрируется на строке 19275 (`module: rezka2`); `rezka2.initSettings` и `rezka2.hideSettings` — методы на самой функции. Во всех сетевых запросах значения ключей/кук/паролей не переписываю. Хелперы вне диапазона (описаны в других файлах описи): `rezkaPageIds` 3870, `rezkaParts` 3888, `rezkaCardIds` 3908, `rezkaNear` 3917, `rezkaIdMatches` 3931, `rezkaIds` 3947 (кэш id по ссылке), `rezkaBest` 3951, `rezkaOffered` 3958, `rezkaTitleMax` 3980, `rezkaTitleSave` 3986, `skipOf` 1699, `playWithoutPreroll` 2152, `startsWith` 2190, `episodeRanges` 2201.

## Оглавление

- rezka2 (конструктор, переменные) — 3997–4049
- checkErrorForm — 4051–4084
- this.search (+ query_more, search_more, display, settle, query_search, query_title_search) — 4091–4373
- this.extendChoice — 4375
- this.reset — 4383
- this.filter — 4404
- this.destroy — 4421
- this.qualityProbe — 4430
- ids_gen, byIds — 4446–4488
- parts, part_index, merged_season_id, page_chosen; mergeParts — 4492–4563
- usePart — 4565; partOfChoice — 4578; gotPage — 4590; getPage — 4601; success — 4616
- extractData — 4627–4773
- getEpisodes (+ next, load) — 4775–4825
- extractEpisodes — 4827
- filter — 4863–4945
- getStream — 4953–5012
- decode — 5014–5042
- proxyStream — 5044–5054
- extractItems — 5062–5116
- PREMIUM_STUB_DIR / PREMIUM_STUB_FILE; videoKey; dropPremiumStubs — 5120–5139
- parseSubtitles — 5141–5156
- span_for / span_val, seasonSpan — 5163–5181
- filtred — 5183–5219
- dddKey — 5226–5230
- append — 5232–5331
- network$3, rezka2Login — 5334–5438
- rezka2Logout — 5440–5475
- Anubis: anubisSha256Hex 5485, anubisJson 5569, anubisParseChallenge 5581, anubisSetCookies 5602, anubisCookieFromHeaders 5609, anubisStoreCookie 5622, anubisSolve 5648, anubisPass 5678, anubisUnwrap 5716, anubisNormalize 5727, anubisFetch 5750
- rezka2FillCookie — 5785–6012
- rezka2.initSettings — 6014–6284
- rezka2.hideSettings — 6286–6288

---

## Блок: переменные конструктора rezka2 (строки 3997–4049)

Не функция, а начальная настройка. Что в нём:
1. `network = new Lampa.Reguest()`, `loaders = []` (запросы, которые надо гасить), `extract = {}` (данные страницы), `object = _object`, `select_title = ''`.
2. Читает настройки (Lampa.Storage.field): `online_mod_prefer_http` (prefer_http), `online_mod_prefer_mp4` (prefer_mp4), `online_mod_proxy_rezka2_mirror` (proxy_mirror), `online_mod_rezka2_prx_ukr` (прокси-хост украинского CDN, по умолчанию `prx.ukrtelcdn.net`, превращается в `//host/`), `online_mod_use_stream_proxy`, `online_mod_rezka2_fix_stream`, `online_mod_rezka2_show_premium`.
3. `prox = component.proxy('rezka2')`. `host` = `Utils.rezka2Host()` если есть прокси и не включено «прокси зеркала», иначе `Utils.rezka2Mirror()`. `ref = host + '/'`.
4. `logged_in = !(prox || Android)` — withCredentials ставится только когда не прокси и не Android.
5. `user_agent = Utils.rezka2UserAgent()`. На Android в `headers` кладёт Origin=host, Referer=ref, User-Agent. На других платформах `headers = {}`.
6. При прокси собирает `prox_enc` из частей `param/Origin=…/`, `param/Referer=…/`, `param/User-Agent=…/` (значения через encodeURIComponent).
7. Кука: `Lampa.Storage.get('online_mod_rezka2_cookie','')`; если нет `PHPSESSID=`, спереди приписывает `PHPSESSID=` + `Utils.randomId(26)`. Если кука непустая: на Android кладёт в `headers.Cookie`; при прокси добавляет `param/Cookie=…/` в `prox_enc`.
8. `embed = ref`, `filter_items = {}`, `choice = {season:0, voice:0, voice_name:'', season_id:''}`, `error_message = ''`.
- Хранилище: читает ключи, перечисленные выше, плюс `online_mod_rezka2_cookie`.
- Натив: адрес сайта, UA и кука — `Rezka.java` (SITE, UA, PLAY, `fetch` строки 614–650, `RezkaSite.cookieHeader/sessionId` 129–138). Прокси-параметров в нативе нет (запрос идёт прямо из HttpURLConnection).

### checkErrorForm (строки 4051–4084)   [вложена в: rezka2]
- Что делает: смотрит HTML ответа и, если там форма входа, страница ошибки, проверка зеркала, Anubis или «Fatal error:», кладёт текст в `error_message`.
- Шаги: проверяет по порядку, на первом совпадении выходит.
  1. Форма входа (`<form id="check-form" … action="/ajax/login/">` или `<form id="loginForm" action="/ajax/login/"`) → `online_mod_authorization_required` + « HDrezka».
  2. Блок `error-code` + `error-title` → текст кода, `:\n`, текст заголовка.
  3. Страница «MIRROR» с кнопкой `$.cookie(...)` → `online_mod_unsupported_mirror` + « HDrezka».
  4. `<script id="anubis_challenge"` → `online_mod_anubis_required`.
  5. Строка начинается с `Fatal error:` → весь текст.
- Экран: только текст в `error_message`, показывается позже через `component.empty(...)`.
- Кто вызывает: search (query_more 4125, query_search 4342, 4355), extractData 4637.
- Натив: `RezkaSite.problem` (RezkaSite.java 154): форма входа, error-code, Anubis («HDrezka's bot check (Anubis) can't be passed by the app») есть; ветку MIRROR и «Fatal error:» проверять не стал (не уверен, что есть).

---

### this.search (строки 4091–4373)   [вложена в: rezka2]
- Что делает: ищет фильм/сериал на HDrezka по названию, выбирает подходящую карточку по названию, году и id IMDb/Кинопоиска, открывает страницу или показывает список «похожих» на выбор.
- Шаги:
  1. `object = _object`, `select_title = object.search || object.movie.title`. `page_chosen = !!(this.wait_similars && data && data[0].is_similars)`; если выбрана страница из списка — сразу `getPage(data[0].link)` и выход.
  2. `error_message = ''`, `ids_gen++` (старые проверки id отбрасываются).
  3. Дата поиска: `object.search_date`, иначе (если не уточнение) release_date/first_air_date/last_air_date, иначе `'0000'`; год = первые 4 цифры.
  4. Собирает `orig_titles`: alternative_titles.results[].title + original_title + original_name.
  5. Адреса: живой поиск `embed + 'engine/ajax/search.php'`, полный `embed + 'search/?do=search&subaction=search'`.
  6. Вызывает `query_title_search()`.
- Сеть: см. query_more и query_search ниже.
- Кто вызывает: компонент онлайн (вне диапазона).
- Натив: `Rezka.search` (Rezka.java 395), `Rezka.find` 143–205.

#### query_more(query, page, data, callback, fail)   (4116–4164)   [вложена в: search]
- Что делает: берёт страницу полного поиска HDrezka и собирает из неё карточки.
- Шаги: 1) `gen = ids_gen`; `network.clear()`, `timeout(10000)`. 2) GET (native) на `…/search/?do=search&subaction=search&q=<запрос>&page=<стр>` через `component.proxyLink(url, prox, prox_enc, prox_enc, 'enc2t')`. 3) В ответе: если `!extract` или `gen !== ids_gen` — отбросить; убирает переводы строк; `checkErrorForm`. 4) Карточки: регэксп `<div class="b-content__inline_item-link"> <a>…</a> <div>…</div></div>`; из каждой: title = текст ссылки, год = `^(\d{4})\b` из текста div, link = href, orig_title пустой. 5) `have_more` = есть `<a …><span class="b-navigation__next`. 6) `data.concat(items)`, вызывает `callback(data, have_more)`. 7) При ошибке: если отменено — выход; если есть `fail` — `fail()`, иначе `component.empty(network.errorDecode(a,c))`.
- Сеть: GET, dataType text, withCredentials = logged_in, заголовки из `headers`.
- Натив: `Rezka.pages` (Rezka.java 450) и вызов `/search/?do=search&subaction=search&q=…&page=…` (425, 453); парсеры `RezkaSite.fullCards` 291, `haveNext` 260.

#### search_more(params)   (4166–4190)   [вложена в: search]
- Что делает: «Ещё»: подгружает следующую страницу полного поиска и показывает список похожих.
- Шаги: берёт items/query/page(по умолчанию 1); вызывает query_more; если есть элементы — `_this.wait_similars = true`, каждому `is_similars = true`; если `have_more` — `component.similars(items, search_more, {items:[], query, page:page+1})`, иначе `component.similars(items)`; `component.loading(false)`. Если пусто: показывает `error_message` или `component.emptyForQuery(select_title)`.
- Натив: `Online.Similars` / `Rezka.pages` (Rezka.java 450).

#### display(links, have_more, query)   (4192–4335)   [вложена в: search]
- Что делает: разбирает ответ живого поиска, сужает карточки по названию и году, при необходимости проверяет по id IMDb/КП и открывает страницу либо показывает список.
- Шаги:
  1. Если ссылок нет — показывает `error_message` или `emptyForQuery(select_title)`.
  2. Из каждой `<li>` берёт: заголовок = `.enty` (потом `.enty` и `.rating` удаляются), оставшийся текст ссылки разбирается регэкспом `\((.*,\s*)?\b(\d{4})(\s*-\s*[\d.]*)?\)$`: год = группа 2; оригинальное название = часть до запятой без кириллицы (`^([^а-яА-ЯёЁ]+),`).
  3. Фильтры: а) если есть `orig_titles` — оставляет карточки, где `component.containsAnyTitle([orig_title,title], orig_titles)`; если что-то осталось — `is_sure = true`. б) по `select_title` так же (`containsAnyTitle`). в) Если карточек >1 и есть год: сначала точное совпадение года, если нет — год в пределах ±1 (`> год-2 && < год+2`); если что-то нашлось — берёт его.
  3a. Если осталась одна карточка и `is_sure`: при известных годах `is_sure` = год в пределах ±1; затем `is_sure` = точное равенство названия (`equalAnyTitle`) с orig_titles или select_title.
  4. `settle(hit, matches, body, bodies)` — решает, что делать по итогам проверки id (описано ниже).
  5. Если одна карточка и уверенность — `getPage(cards[0].link)`. Иначе, если есть items — `byIds(cards или items, kinopoisk_id, колбэк)`. Колбэк: `card_ids = rezkaCardIds(...)`; если есть совпадение, или совпадения есть, или нет `have_more`, или нет года, или уточнение, или нет ни imdb ни kp — `settle`. Иначе («живой поиск показывает пять, а нужный может быть дальше») запрашивает `query_more(query, 1, [], …)` — первую страницу полного поиска; `rezkaNear(full, search_year)` даёт карточки нужного года; если они есть — `byIds(near, kinopoisk_id, found, 6)` (до 6), иначе `found(null,[],'',{})`; `found`: если ничего не совпало и полный список непуст — `items = full`, `have_more = more`, `next_page = 2`; затем `settle`. При ошибке полного поиска — `settle` прежних результатов.
  6. Если items пусты — `emptyForQuery(select_title)`.
- Кто вызывает: query_title_search.
- Натив: `Rezka.search` (Rezka.java 395–448), `RezkaSite.narrow` 333 (фильтры названий/года), `RezkaSite.near` 360, `Rezka.byIds` 468, `RezkaSite.pageIds/sameIds` 372–393.

#### settle(hit, matches, body, bodies)   (4280–4311)   [вложена в: display]
- Что делает: итог после проверки id.
- Шаги: 1) если один совпавший `hit` — `gotPage(body, hit.link)` если страница уже скачана, иначе `getPage(hit.link)`. 2) Иначе среди совпавших ищет сериальные страницы (`rezkaIds[link].series`) и берёт ту, у которой меньше `part` (самая ранняя часть аниме); открывает её (из `bodies`, если есть). 3) Если совпавших больше одного — в список попадают только они (`items = matches`, `have_more = false`). 4) Иначе список: `wait_similars = true`, у каждой `is_similars = true`; при `have_more` — `component.similars(items, search_more, {items:[], query, page:next_page})`, иначе `component.similars(items)`; `component.loading(false)`.
- Натив: `Rezka.load` (Rezka.java 205), `Held` (149), `Online.Similars`. Выбор «самой ранней части» (по `part`) в нативе не нашёл.

#### query_search(query, data, callback)   (4337–4364)   [вложена в: search]
- Что делает: живой поиск HDrezka.
- Сеть: POST (native) на `…/engine/ajax/search.php`, тело `q=<название>`; через `component.proxyLink(url, prox, prox_enc, 'enc2t')`; таймаут 10000; dataType text; withCredentials = logged_in; заголовки `headers`.
- Шаги ответа: убирает переводы строк, `checkErrorForm`, ссылки по регэкспу `<li><a href=.*?</li>`, `have_more` = есть `<a class="b-search__live_all"`; вызывает `callback(data, have_more, query)`.
- Ошибка: если есть прокси, статус 403 и (нет текста ответа или в нём `<div>105</div>`) — пишет в Storage `online_mod_proxy_rezka2` = `'false'` (отключает прокси). Если статус 403 и есть текст — `checkErrorForm`. Показывает `error_message` или `network.errorDecode`.
- Хранилище: пишет `online_mod_proxy_rezka2`.
- Натив: `Rezka.search` (SEARCH = /engine/ajax/search.php, Rezka.java 34), `RezkaSite.liveCards` 230, `haveMore` 255.

#### query_title_search()   (4366–4370)   [вложена в: search]
- Вызывает `query_search(component.cleanTitle(select_title), [], …)`; если данные есть — `display(data, have_more, query)`, иначе `display([])`.
- Натив: `RezkaSite.cleanTitle` 224.

### this.extendChoice (4375–4377) — `Lampa.Arrays.extend(choice, saved, true)`: подмешивает сохранённый выбор.
Натив: не найдено.

### this.reset (4383–4395)
- Сбрасывает выбор (season 0, voice 0, voice_name '', season_id ''), `component.reset()`; если есть `parts` — `usePart(0)`; `component.loading(true)`; `getEpisodes(success)`; `component.saveChoice(choice)`.
- Натив: не найдено.

### this.filter (4404–4415)
- Что делает: применение выбора пользователя в фильтре.
- Шаги: 1) `choice[a.stype] = b.index`. 2) Если stype voice — `choice.voice_name = filter_items.voice[b.index]`. 3) Если season — `choice.season_id = filter_items.season_id[b.index]`; при `parts` — `usePart(b.index)`. 4) `component.reset()`, `loading(true)`, `getEpisodes(success)`, `component.saveChoice(choice)`; через 10 мс `component.closeFilter`.
- Натив: выбор сезона/озвучки — `Rezka.rows` (Rezka.java 241), по параметрам season/episode; отдельного фильтра не нашёл.

### this.destroy (4421–4427)
- `extract = null`, `parts = null`, `network.clear()`, гасит все `loaders` (try/catch), `loaders = []`.
- Натив: не найдено (в нативе нет долгоживущих объектов).

### this.qualityProbe(done) (4430–4441)
- Что делает: для сериала один раз спрашивает поток первой серии (не играя), чтобы узнать лучшее качество аккаунта.
- Шаги: если нет extract, не сериал, уже известно `rezkaTitleMax(film_id)`, или нет серий — сразу `done()`. Иначе таймер 8000 мс и `getStream({media: extract.episode[0]}, end, end)`; `end` вызывается один раз.
- Натив: `Rezka.best` (Rezka.java 582) и `RezkaSite.accountBest` 191 (то же «лучшее качество аккаунта»); сама пробная выборка — не нашёл.

---

### ids_gen, byIds(cards, kinopoisk_id, call, max) (4446–4488)   [вложена в: rezka2]
- Что делает: открывает до 5 (или `max`) карточек по одной и выбирает ту, у которой те же id IMDb/Кинопоиска, что у фильма.
- Шаги: 1) `mine = ++ids_gen`. 2) `card_ids` = пустые, если `object.clarification` (запрос пользователя), иначе `rezkaCardIds(object.movie, kinopoisk_id)`. 3) Берёт карточки со ссылкой, `slice(0, max||5)`. 4) Если id нет или список пуст — `call(null, [], '')`. 5) Иначе `rezkaIdMatches(list, imdb, kp, loadFn, aliveFn, doneFn)`: для карточки — если в кэше `rezkaIds[link]` есть, берёт его; иначе новый `Lampa.Reguest` (в `loaders`), таймаут 5000, `anubisFetch(net, proxyLink(fixLink(card.link, ref), prox, prox_enc, 'enc2t'), false, {dataType text, withCredentials, headers}, …, allow = !prox && Android && checkAndroidVersion(339))`. В ответе: `body`, `ids = rezkaPageIds(body)`, `ids.series` = в теле есть `.initCDNSeriesEvents(`, `ids.part` = номер текущей части из `rezkaParts(body)` (либо 999); если есть imdb или kp — кладёт в кэш `rezkaIds[link]`; сохраняет `bodies[link] = body`; `check(ids)`. При ошибке `check(null)`. `aliveFn` = `extract && mine === ids_gen`. 6) По завершении: `call(один ли match ? он : null, matches, тело единственного match, bodies)`.
- Сеть: GET страницы карточки (см. выше).
- Хранилище: пишет только в память `rezkaIds`.
- Кто вызывает: display (4313, 4329).
- Натив: `Rezka.byIds` (Rezka.java 468), `RezkaSite.pageIds/sameIds` (372/393).

### Переменные частей (4492–4495)
`parts = null`, `part_index = 0`, `merged_season_id = ''`, `page_chosen = false` — состояние режима «Смотреть все части» (аниме).

### mergeParts(str, link, done) (4497–4563)
- Что делает: «Смотреть все части»: собирает части аниме (каждая — отдельная страница с одним сезоном) в сезоны 1..N.
- Шаги: 1) `mine = ++ids_gen`, `parts = null`, `list = rezkaParts(str)`, `own = rezkaPageIds(str)`. 2) Условие отказа (сразу `done()`): не сериал, или сезонов не ровно 1, или частей меньше 2, или больше 8 (в коде комментарий-«shortcut»: большая франшиза фильмов не склеивается), или у страницы нет imdb и kp. 3) Идёт по списку по одной: текущая часть берётся из уже скачанного (`p.body = str`, `p.extract = extract`, `p.link = link||''`). Для остальных: нет ссылки — `done()`; известная в кэше `rezkaIds` и не того же тайтла (imdb или kp не совпал) — пропуск. 4) Иначе `anubisFetch` страницы части (таймаут 5000, через прокси-ссылку, allow как выше). В ответе: `ids = rezkaPageIds(body)`; если нет ни imdb ни kp — если в теле есть `b-post__partcontent` → пропуск (следующая), иначе `done()` (бот-проверка/ошибка); `ids.series`, `ids.part = p.num`, кладёт в `rezkaIds`; если тот же тайтл, сериал, и в теле не больше одного `class="b-simple_season__item` — часть берётся (`p.body = body`, в `keep`). Ошибка запроса → `done()`. 5) В конце, если `keep.length >= 2`: `parts = keep`, `part_index` = индекс текущей части. `done()`.
- Нужное: на каждом шаге проверка `extract && mine === ids_gen`.
- Кто вызывает: gotPage.
- Натив: не найдено (grep по `partcontent` и «части» в Rezka.java/RezkaSite.java пусто). Склейки частей аниме в нативе, похоже, нет; есть только «выбери из списка» (`Online.Similars`).

### usePart(k) (4565–4575)
- Делает часть активной: `part_index = k`; если у части ещё нет `extract` — `extract = {}`, `extractData(p.body)`, `p.extract = extract`; затем `extract = p.extract`.
- Натив: не найдено.

### partOfChoice() (4578–4587)
- Какую часть открыть: если страница выбрана из списка (`page_chosen`) — `part_index`; иначе по сохранённому `choice.season_id` вида `p<номер>`; иначе текущая.
- Натив: не найдено.

### gotPage(str, link) (4590–4600)
- Принимает готовый HTML: `parts = null`, `extractData(str)`; если есть `extract.film_id` — `mergeParts(...)`, затем (если `parts`) `usePart(partOfChoice())` и `getEpisodes(success)`. Иначе показывает `error_message` или `emptyForQuery(select_title)`.
- Кто вызывает: getPage, settle.
- Натив: `Rezka.rows` (Rezka.java 241) — разбор страницы.

### getPage(url) (4601–4614)
- Что делает: скачивает страницу фильма.
- Сеть: GET (native) через `anubisFetch`, адрес = `component.fixLink(url, ref)` через `proxyLink(url, prox, prox_enc, 'enc2t')`; таймаут 10000; dataType text; withCredentials = logged_in; заголовки `headers`; allow = `!prox && Android && checkAndroidVersion(339)` (решать Anubis). Ответ → `gotPage(res.body, url)`. Ошибка → `component.empty(network.errorDecode(a,c))`.
- Натив: `Rezka.load` (Rezka.java 205). Anubis не решается (см. ниже).

### success() (4616–4620)
- `component.loading(false)`, `filter()`, `append(filtred())`.

### extractData(str) (4627–4773)
- Что делает: разбирает HTML страницы HDrezka: озвучки, сезоны, серии, id фильма, favs.
- Шаги:
  1. Обнуляет `extract`: voice, season, episode, voice_data, all_loaded=false, is_series=false, film_id='', favs=''.
  2. Убирает переводы строк, `checkErrorForm`.
  3. Регэкспы: «В переводе» `<h2>В переводе</h2>:</td> <td>…</td>` (имя озвучки по умолчанию; иначе `online_mod_original`), `.initCDNSeriesEvents(a,b,c,d,` (film_id, translator_id, season, episode), `.initCDNMoviesEvents(a,b,c,d,e,` (film_id, translator_id, is_camrip, is_ads, is_director).
  4. Сериал: `is_series = true`, film_id, озвучка по умолчанию {name, id}, сезон по умолчанию («online_mod_season N»), серия по умолчанию («online_mod_episode N»). Фильм: film_id и озвучка по умолчанию с флагами camrip/ads/director.
  5. Озвучки: из `<ul … id="translators-list">…</ul>` берёт все `[data-translator_id]`; если не нашёл — любой элемент (`li|a|option|div|span`) с `data-translator_id`.
  6. Премиум: если `online_mod_rezka2_show_premium` выключено — собирает id озвучек с классом `b-prem_translator` (у элемента или родителя) и пропускает их (список повторяет каждую озвучку, поэтому метки собираются по всем копиям).
  7. `pushVoice`: уникальный id; название = `title` или текст; для каждой `<img>` дописывает ` (язык)` из title/alt, если языка ещё нет в названии; поля `is_camrip`, `is_ads`, `is_director` из `data-camrip/data-ads/data-director`. Если озвучек нет — кладёт озвучку по умолчанию.
  8. Для сериала: сезоны из `<ul id="simple-seasons-tabs">` (`.b-simple_season__item`: name = текст, id = `data-tab_id`); если нет — сезон по умолчанию; серии из `<div id="simple-episodes-tabs">` (`.b-simple_episode__item`: name, season_id, episode_id); если нет — серия по умолчанию.
  9. `favs` из `<input type="hidden" id="ctrl_favs" value="…">`. `blocked = true`, если есть `class="b-player__restricted__block_message"`.
- Кто вызывает: gotPage, usePart.
- Натив: `Rezka.rows` (Rezka.java 241), `Rezka.voices` (488; в нём пропуск `b-prem_translator` 496), шаблоны SERIES/MOVIE/VOICE_LIST/FAVS (Rezka.java 46–51). Метка языка по `<img>` и «заблокировано» — не проверял.

### getEpisodes(call) (4775–4825)
- Что делает: для сериала спрашивает у HDrezka сезоны и серии каждой озвучки.
- Шаги: 1) Если не сериал или `all_loaded` — сразу `call()`. 2) `gen = loaders.gen = (loaders.gen||0)+1`; запоминает `ex = extract`; очередь `queue` = копия `extract.voice`; `running = 0`.
  - `next`: если очередь пуста и ничего не бежит — `all_loaded = true`; если хотя бы у одной озвучки есть сезоны — `call()`, иначе `component.empty(error_message || last_error || online_mod_nolink)`. Иначе запускает `load` пока `running < 4` (до 4 одновременно).
  - `load(voice)`: новый `Lampa.Reguest` в `loaders`, `running++`, таймаут 10000. POST (native) на `embed + 'ajax/get_cdn_series/?t=<Date.now()>'` через `proxyLink(url, prox, prox_enc, 'enc2t')`. Тело: `id=<film_id>&translator_id=<voice.id>&favs=<favs>&action=get_episodes`. Заголовки `headers`, withCredentials = logged_in. Ответ (если не отменён: `extract === ex && loaders.gen === gen`) → `running--`, `extractEpisodes(json, voice.id)`, `next()`; ошибка → `running--`, `last_error = errorDecode`, `next()`.
- Натив: `Rezka.voiceTabs` (Rezka.java 507, в комментарии прямо на getEpisodes ~4790), запрос 516–517.

### extractEpisodes(json, translator_id) (4827–4857)
- Из ответа `json.seasons` (HTML `<ul>`) берёт `.b-simple_season__item` (name = текст, id = `data-tab_id`); из `json.episodes` — `.b-simple_episode__item` (name, translator_id, season_id, episode_id). Кладёт в `extract.voice_data[translator_id] = {season, episode}`.
- Натив: `Rezka.voiceTabs` 507, `RezkaSite.tabs/tab` (404/418).

### filter() (4863–4945)   [вложена в: rezka2]
- Что делает: строит фильтр (сезон, озвучка) и отдаёт его компоненту.
- Шаги: 1) Обнуляет `filter_items` {season, season_id, voice, voice_info, voice_note}. 2) Для сериала: объединяет сезоны всех озвучек без повторов в `extract.season`, сортирует по числу id; `filter_items.season` = имена, `season_id` = id. 3) Если есть `parts` — `merged_season_id = season_id[0]`; сезоны = «torrent_serial_season N — <title части>», id = `p<num>`; `choice.season = part_index`, `choice.season_id = 'p'+num`. 4) Если `filter_items.season[choice.season]` нет — `choice.season = 0`; если задан `choice.season_id` — ищет его индекс, нет → 0. 5) Для сериала: по каждой озвучке берёт номера серий выбранного сезона (`season_id`, при parts — `merged_season_id`); если серий нет — пропуск; добавляет название озвучки, `{id}` и заметку `episodeRanges(nums)` (диапазоны серий). 6) Выбор озвучки: если нет — 0; если задан `voice_name` — ищет по имени, нет → 0. 7) `extract.episode` = серии выбранной озвучки. 8) `component.filter(filter_items, choice)`.
- Натив: `Rezka.rows` (Rezka.java 241); фильтра как экрана в нативе нет — выбор по `season`/`episode` из карточки.

### getStream(element, call, error) (4953–5012)
- Что делает: получает ссылку на видео для серии или фильма (озвучки).
- Шаги: 1) Если `element.stream` уже есть — `call(element)`. 2) URL `embed + 'ajax/get_cdn_series/?t=<Date.now()>'`; тело `id=<film_id>`. Сериал: `&translator_id=<media.translator_id>&season=<media.season_id>&episode=<media.episode_id>&favs=<favs>&action=get_stream`. Фильм: `&translator_id=<media.id>&is_camrip=…&is_ads=…&is_director=…&favs=…&action=get_movie`. 3) `network.clear()`, `timeout(10000)`, POST (native) через `proxyLink(url, prox, prox_enc, 'enc2t')`, заголовки `headers`, withCredentials = logged_in. 4) Из ответа берёт `json.url`; `video = decode(json.url)`; `items = extractItems(video)`. 5) Если есть items: `offered = component.parsePlaylist(video)`; `best = rezkaBest(items, offered.length)`; `rezkaTitleSave(film_id, rezkaOffered(offered.map(label)))`; если `best` и не равно Storage `online_mod_rezka2_best` (число) — записывает его; `file = items[0].file`; `quality` = {label: file} по всем items. Если items пусты, но в плейлисте что-то было (всё — заглушки Premium) — `error(online_mod_rezka_premium_only)`. 6) Если `file` — `element.stream = file`, `element.qualitys = quality`, `element.subtitles = parseSubtitles(json.subtitle)`, `call(element)`; иначе `error()`. Нет `json.url` или сетевая ошибка — `error()`.
- Хранилище: пишет `online_mod_rezka2_best`; читает его же.
- Плеер: stream, qualitys (метка → ссылка), subtitles.
- Кто вызывает: qualityProbe, append (hover:enter, плейлист, контекстное меню).
- Натив: `Rezka.link` (Rezka.java 301), `Rezka.qualities/subtitles` 287–293, `Rezka.best` 582, `RezkaSite.accountBest` 191, запрос get_stream/get_movie строки 264–273.

### decode(data) (5014–5042)
- Что делает: раскодирует ссылку HDrezka вида `#h…`.
- Шаги: 1) Если строка не начинается с `#` — вернуть как есть. 2) Убирает первые 2 символа. 3) Для каждого из 5 «мусорных» слов (`$$!!@$$@^!@#$$@`, `@@@@@!##!^^^`, `####^!!##!@@`, `^^^!@##!!##`, `$$#!!@#!@##`) вырезает `//_//` + base64 (encodeURIComponent → btoa) этого слова. 4) base64-декод + decodeURIComponent; при ошибке — пустая строка.
- Кто вызывает: getStream.
- Натив: `Rezka.decode` (Rezka.java 532), список TRASH 41.

### proxyStream(url) (5044–5054)
- Если включено `online_mod_use_stream_proxy`: заменяет хост в ссылке (`stream.voidboost.(cc|top|link|club)`, `*.ukrtelcdn.net`, `vdbmate.org`, `sambray.org`, `rumbegg.org`, `laptostack.org`, `frntroy.org`, `femeretes.org`) на `rezka2_prx_ukr` (хост из настройки). Иначе, если включено `online_mod_rezka2_fix_stream`: меняет `stream.voidboost.*` и `*.ukrtelcdn.net` на `//femeretes.org/`. Иначе без изменений.
- Кто вызывает: extractItems.
- Натив: не найдено (grep по `voidboost`, `femeretes`, `ukrtelcdn` в Rezka*.java — пусто; в `Rezka.java` нет замены хоста; возможно в PlayProxy.java — не проверял).

### extractItems(str) (5062–5116)
- Что делает: из плейлиста (`component.parsePlaylist`) собирает варианты качества.
- Шаги: 1) Пусто → []. 2) Для каждого пункта: метка очищается от тегов (`<[^>]*>`) и лишних пробелов (премиум-метки приходят как `<span>1080p Ultra<img></span>`); качество = первое число из 3+ цифр, иначе `(\d+)K` × 1000, иначе NaN. 3) Ссылки: при `prefer_mp4` — только `.mp4`, иначе только `.m3u8`; если таких нет — все. Первая ссылка → `component.fixLinkProtocol(link, prefer_http, 'full')`. 4) Объект: {label, quality, key = videoKey(link), file = proxyStream(link)}. 5) `dropPremiumStubs`. 6) Сортировка: по качеству по убыванию, затем по метке по убыванию. При исключении — [].
- Натив: `Rezka.entries` (Rezka.java 561), `Rezka.best` 582, `Rezka.quality` 607, `RezkaSite.dropPremiumStubs` 177.

### PREMIUM_STUB_DIR / PREMIUM_STUB_FILE (5120–5121)
- Константы: каталог-заглушка `/1/5/3/6/4/2/4/` и файл `/zrkms.mp4`. Натив: `RezkaSite.STUB_FILE` (165) — файл есть; каталог не проверял.

### videoKey(link) (5123–5125)
- Из ссылки убирает схему/хост/три первых «:-сегмента» и хвост `:hls:manifest.m3u8` — получается стабильный ключ видео. Натив: `RezkaSite.videoKey` 171 (KEY_TAIL 167).

### dropPremiumStubs(items) (5127–5139)
- Убирает элементы, чей ключ начинается с каталога-заглушки или оканчивается `/zrkms.mp4`, а также те, чей ключ делят две разные метки (премиум-метки, указывающие на одно видео). Натив: `RezkaSite.dropPremiumStubs` 177.

### parseSubtitles(str) (5141–5156)
- Из `json.subtitle` через `component.parsePlaylist`: для каждого — {label, url = `component.processSubs(fixLinkProtocol(link, prefer_http, 'full'))`}; если пусто — `false`.
- Плеер: subtitles.
- Натив: `RezkaSite.subtitles` (RezkaSite.java 43), `Rezka.subtitles` 293.

### span_for, span_val (5163–5164) и seasonSpan() (5167–5181)
- seasonSpan: возвращает [min, max] сезонов по всем озвучкам (нужно для `watch.chain`); null, если уничтожено, не сериал, есть `parts`, не все озвучки загружены. Кэширует по `extract.season`. Использует `watch.spanOf(...)` (вне диапазона).
- Кто вызывает: из `watch_info.span` в filtred.
- Натив: не найдено (по слову span).

### filtred() (5183–5219)
- Что делает: строит список строк (серий или озвучек) для экрана.
- Шаги: Сериал: `season_id` (при parts — `merged_season_id`), `voice`, `season_num` (при parts = `choice.season+1`, иначе 0); `max = min(rezkaTitleMax(film_id), число из Storage online_mod_rezka2_best, иначе 1080 если включён show_premium, иначе 720)`; `range` = `360p ~ <max>p` (при ≥2160 — `2160p`), если max=0 — `360p ~ 1080p`. По каждой серии выбранного сезона: `{title: component.formatEpisodeTitle(season_num||episode.season_id, null, episode.name), quality: range, info: ' / '+voice, season, episode, media: episode, watch_info:{span: seasonSpan}}`. Фильм: по каждой озвучке `{title: voice.name || select_title, quality: '360p ~ 1080p', info: '', media: voice}`.
- Хранилище: читает `online_mod_rezka2_best`, `online_mod_rezka2_show_premium`.
- Натив: `RezkaSite.range` (RezkaSite.java 202), `Rezka.rows` 241.

### dddKey(element) (5226–5230)
- Стабильный ключ серии/озвучки для «продолжить» в плеере DDD (ссылки подписаны). Серия: `rezka:<film_id>:<translator_id>:<season_id>:<episode_id>`; фильм: `rezka:<film_id>:<media.id>:<is_director||0>`.
- Натив: `Rezka.itemKey` (378) и `RezkaSite.itemKey` (276: из запроса CDN, id + translator_id, формат `rezka:<id>:<translator_id>…`).

### append(items) (5232–5331)
- Что делает: рисует список серий/озвучек и вешает по Enter запуск воспроизведения.
- Шаги: 1) `component.reset()`; `viewed = Lampa.Storage.cache('online_view', 5000, [])`; `last_episode = component.getLastEpisode(items)`. 2) Для каждого элемента: для серии — `translate_episode_end = last_episode`, `translate_voice = filter_items.voice[choice.voice]`. 3) `hash` = `Lampa.Utils.hash` от строки `[season, (season>10 ? ':' : ''), episode, original_title]` (фильм — `original_title`); `view = component.watchView(element, hash, items)`; карточка `Lampa.Template.get('online_mod', element)`; `hash_file` = hash с добавкой названия озвучки (серия) или `original_title + title` (фильм); `element.timeline = view`; `item.append(Lampa.Timeline.render(view))`; если есть `Lampa.Timeline.details` — добавляет в `.online__quality` ` / ` + детали. 4) Если `hash_file` есть в `viewed` — добавляет значок звезды (`torrent-item__viewed`, шаблон `icon_star`). 5) По `hover:enter`: если `element.loading` — выход; если есть `object.movie.id` — `Lampa.Favorite.add('history', object.movie, 100)`; `element.loading = true`; `getStream(element, …)`. В успехе: `first = {anime_skip: skipOf(element), url: component.getDefaultQuality(element.qualitys, element.stream), quality: component.renameQualityMap(element.qualitys), subtitles, timeline, ddd_key: dddKey(element), title}`; title серии — `element.title`, фильма — `select_title` + (если название не равно select_title) ` / ` + `element.title`. Если серия и `Lampa.Platform.version` — плейлист из всех items: для текущей — `first`, для остальных ячейка с ленивым `url(call)` (при вызове `getStream`, затем подставляет `cell.url`, `cell.quality`, `cell.subtitles`; при ошибке `cell.url = ''`), `anime_skip`, `timeline`, `ddd_key`, `title`; `playWithoutPreroll(first, playlist)`. Иначе `playWithoutPreroll(first, [first])`. Затем, если нет в `viewed` — добавляет и сохраняет `Lampa.Storage.set('online_view', viewed)`, рисует звезду. Ошибка: `Lampa.Noty.show(error || перевод(extract.blocked ? 'online_mod_blockedlink' : 'online_mod_nolink'))`. 6) `component.append(item)`; `component.contextmenu({item, view, viewed, hash_file, element, file(call)})`: `file` вызывает `getStream` и отдаёт `{file: element.stream, quality: element.qualitys}`; ошибка — тот же Noty. 7) В конце `component.start(true)`.
- Хранилище: `online_view` (кэш 5000).
- Экран: тексты `online_mod_blockedlink`, `online_mod_nolink` (русские тексты в этом диапазоне не определены; ключи локализации определены в другом месте файла).
- Плеер: url, quality, subtitles, timeline, ddd_key, anime_skip, title, playlist. Заголовков `X-DDD-*` в этом диапазоне нет.
- Кто вызывает: success.
- Натив: `Rezka.headers` (Rezka.java 384; PLAY = User-Agent + Referer), `Rezka.link` 301, `Rezka.qualities` 287. Плейлист/ленивая подгрузка — в `Playback.java` (не проверял).

---

## rezka2Login и далее (вне функции rezka2)

### network$3 (5334) — общий `new Lampa.Reguest()` для входа, выхода и FillCookie.

### rezka2Login(success, error) (5336–5438)
- Что делает: вход на HDrezka логином и паролем из настроек.
- Шаги: 1) `host = Utils.rezka2Mirror()`, `url = host + '/ajax/login/'`. 2) Тело `login_name=<Storage online_mod_rezka2_name>&login_password=<Storage online_mod_rezka2_password>&login_not_save=0`. 3) `android`, `native = android && checkAndroidVersion(339)`; `headers` на Android = {User-Agent: `Utils.rezka2UserAgent()`}; если есть кука из Storage `online_mod_rezka2_cookie` — `headers.Cookie`. 4) `storeCookies(res)`: берёт Set-Cookie из `anubisSetCookies(res.headers)`, пропускает пустые и `Max-Age=0`, каждую сохраняет `anubisStoreCookie(line, headers)`. 5) `checkPage(body)`: убирает `\n`; если форма error-code — `Lampa.Noty.show(…)`, `error()`; если страница MIRROR — Noty `online_mod_unsupported_mirror` + ` HDrezka`, `rezka2Logout(error, error)`; иначе `success()`. 6) `handle(res)`: разбирает JSON; успех = `json.success` или сообщение `Уже авторизован на сайте. Необходимо обновить страницу!`. При успехе: Storage `online_mod_rezka2_status` = `'true'`; `storeCookies(res)`; затем запрос главной `host + '/'` (таймаут 8000): при `native` через `anubisFetch` (dataType text, headers, allow=true), куки сохраняет, `checkPage(body)`; при ошибке `success()`; не native — `network$3.silent(host + '/', checkPage, …, {dataType text, withCredentials:true})`, при ошибке `success()`. При неуспехе: статус `'false'`, показывает `json.message` (объект склеивает через пробел), `error()`. 7) Сам вход: `network$3.clear()`, таймаут 8000; при `native` — `anubisFetch(network$3, url, postdata, {headers}, handle, onError, true)`; иначе `network$3.silent(url, handle, …, postdata, {withCredentials:true})`. При ошибке сети — Noty `errorDecode` и `error()`.
- Сеть: POST `<зеркало>/ajax/login/` (login_name, login_password, login_not_save), затем GET `<зеркало>/`. Заголовки User-Agent (на Android), Cookie. Прокси не используется.
- Хранилище: читает `online_mod_rezka2_name`, `online_mod_rezka2_password`, `online_mod_rezka2_cookie`; пишет `online_mod_rezka2_status` и (через anubisStoreCookie) `online_mod_rezka2_cookie`.
- Кто вызывает: кнопка «Войти» в initSettings (6139), не на Android и без прокси.
- Натив: `Rezka.signIn` (Rezka.java 90; POST `/ajax/login/`, тело `RezkaSite.loginForm` 62, разбор `RezkaSite.login` 69). Меню: `Settings.java` 172–180.

### rezka2Logout(success, error) (5440–5475)
- Что делает: выход.
- Шаги: GET (native) `<зеркало>/logout/`, таймаут 8000, заголовки как в логине (User-Agent на Android, Cookie из Storage). Успех (`done`): Storage `online_mod_rezka2_status` = `'false'`, `success()`. Ошибка: статус `'false'`, Noty `errorDecode`, `error()`. При `native` — `anubisFetch(…, allow=true)`; иначе `network$3.silent(url, done, …, false, {dataType text, withCredentials true})`.
- Кто вызывает: rezka2Login (5377), кнопка выхода (6174).
- Натив: `Rezka.signOut` (Rezka.java 119; GET `/logout/` и забывает куки).

---

## Anubis (защита от ботов на зеркалах)

Блок-комментарий 5477–5484: зеркала отвечают страницей с вызовом SHA-256; плагин решает вызов, проходит его, сохраняет куку, и дальше сайт работает как в браузере.
Натив: решения Anubis нет: `RezkaSite.problem` лишь сообщает «bot check (Anubis) can't be passed by the app» (RezkaSite.java 159). Адреса `.within.website`/`pass-challenge` в нативе не найдены.

### anubisSha256Hex(ascii) (5485–5567)
- Самописный SHA-256 на строке ASCII, возвращает hex (64 символа). Константы генерируются из простых чисел при первом вызове и кэшируются в `anubisSha256Hex.h` и `.k`. Если в строке есть символ с кодом > 255 — возвращает `''`. Внутренние: `rightRotate`, `zeros`. Натив: не нужно (в Java есть MessageDigest; решателя нет).

### anubisJson(html, id) (5569–5579)
- Достаёт JSON из `<script id="<id>">…</script>`, убирает теги внутри, `JSON.parse`; при ошибке или отсутствии — `null`.

### anubisParseChallenge(html) (5581–5600)
- Если в строке нет `anubis_challenge` — `null`. Разбирает `anubis_challenge`: нужны `challenge.id` и `challenge.randomData`; `difficulty` = `rules.difficulty` или `challenge.difficulty` (число ≥ 0); `basePrefix` = `anubis_base_prefix` (строка, иначе ''). Возвращает {id, randomData, difficulty, basePrefix}.

### anubisSetCookies(headers) (5602–5607)
- Возвращает список Set-Cookie из заголовков (`set-cookie` или `Set-Cookie`), строку превращает в массив, нет — пустой массив.

### anubisCookieFromHeaders(headers, part) (5609–5620)
- Ищет среди Set-Cookie первую строку, содержащую `part`, не `Max-Age=0`; возвращает `имя=значение` (до первой `;`), иначе `''`.

### anubisStoreCookie(line, headersObj) (5622–5646)
- Что делает: вливает куку в общий набор. Берёт текущие куки (`headersObj.Cookie` или Storage `online_mod_rezka2_cookie`), удаляет одноимённую; если имя начинается с `techaro.lol-anubis-auth` — удаляет и все прежние anubis-auth; добавляет новую; записывает в `headersObj.Cookie` и в Storage `online_mod_rezka2_cookie`.
- Хранилище: читает и пишет `online_mod_rezka2_cookie`.

### anubisSolve(challenge) (5648–5676)
- Подбор nonce: ищет `nonce` от 0 (предел 6000000), чтобы SHA-256 от `randomData + nonce` начинался с нужного числа нулей: `difficulty/2` байт (=2 hex-нуля на байт) и при нечётной сложности ещё один hex-ноль. Возвращает {hash, nonce, elapsed (мс)}. Если предел исчерпан — возвращает последний хеш (проверки «не нашёл» нет).

### anubisPass(network, requestedUrl, response, challenge, headers, success, error) (5678–5711)
- Что делает: отправляет решение вызова.
- Шаги: 1) `verification` = кука `techaro.lol-anubis-cookie-verification` из заголовков ответа. 2) `solved = anubisSolve`. 3) Адрес = `<origin><basePrefix>/.within.website/x/cmd/anubis/api/pass-challenge?id=<id>&response=<hash>&nonce=<nonce>&redir=<запрошенный адрес>&elapsedTime=<мс>`. 4) Заголовки — копия `headers`; кука = `headers.Cookie` или Storage, с приписанной спереди `verification`. 5) `network.clear()`, таймаут 15000, GET (native), dataType text, returnHeaders. 6) Из ответа берёт `techaro.lol-anubis-auth` из Set-Cookie; если есть — `anubisStoreCookie`; `success(!!auth)`. Ошибка → `error()`.
- Сеть: GET `<хост>/.within.website/x/cmd/anubis/api/pass-challenge` (параметры id, response, nonce, redir, elapsedTime), заголовки из вызова + Cookie.

### anubisUnwrap(value) (5716–5725)
- Если строка похожа на JSON-конверт Android-моста `{"headers":…,"body":…}` — разворачивает; иначе `null`.

### anubisNormalize(res) (5727–5744)
- Приводит ответ к виду {status, headers, body}: разворачивает конверт (в строке или в `res.body`); объект с `body` — как есть; объект со status/headers — тело = сам объект; иначе {0, {}, res}.

### anubisFetch(network, url, postdata, options, success, error, allow) (5750–5783)
- Что делает: обёртка запроса; если ответ — вызов Anubis, решает его и повторяет тот же запрос один раз.
- Шаги: 1) `request()`: копирует options; при `allow` ставит `returnHeaders = true`. 2) `network['native'](url, …, postdata, opts)`. 3) `anubisNormalize(res)`; если `allow` и ещё не повторяли — `anubisParseChallenge(body)`. 4) Нет вызова — `success(normalized)`. 5) Иначе `retried = true`, `anubisPass(...)`; по успеху — снова `request()`; по ошибке — `success(normalized)` (отдаёт страницу-вызов как есть).
- Кто вызывает: byIds, mergeParts, getPage, rezka2Login, rezka2Logout, rezka2FillCookie.

---

### rezka2FillCookie(success, error) (5785–6012)
- Что делает: логинится и собирает куки в `online_mod_rezka2_cookie` (кнопка «Заполнить куки», а при прокси — и «Войти»).
- Шаги:
  1. `prox = Utils.proxy('rezka2')`, `returnHeaders = Android && checkAndroidVersion(339)`.
  2. Логин и пароль не должны идти через публичный CORS-прокси: если есть прокси и не Android — допускаются только `window.online_mod_rezka_bridge`, свой helper-сервер (`Utils.helperServer()`) или свой прокси (`online_mod_proxy_other` + `online_mod_proxy_other_url`); иначе `prox` заменяется на мост или helper-сервер (или пусто).
  3. `host` = `Utils.rezka2Host()` при прокси без «прокси зеркала», иначе `Utils.rezka2Mirror()`.
  4. Нет прокси и нет возможности читать заголовки — Noty `online_mod_rezka_login_disabled`, `error()`, выход.
  5. Заголовки: на Android User-Agent. При прокси `prox_enc` = `param/User-Agent=…/` + `cookie_plus/param/Cookie=/`, `returnHeaders = false`.
  6. POST `<host>/ajax/login/` с `login_name`, `login_password`, `login_not_save=0` через `Utils.proxyLink(url, prox, prox_enc, 'enc2t')` и `anubisFetch` (таймаут 8000; allow = `returnHeaders && !prox`).
  7. Ответ: `body` (разбирает JSON). Текущие куки из Storage разбираются в словарь `values`. Если `!body.success` — Noty с `body.message` (объект склеивается пробелами), `error()`.
  8. Set-Cookie из ответа: `имя=значение`; значение `deleted` удаляет ключ. `PHPSESSID` выносится в `sid` и в `values` не остаётся. Строка кук собирается `имя=значение; …`.
  9. Если есть куки или sid: куки сохраняются в Storage (`online_mod_rezka2_cookie`), если нет `PHPSESSID=` — спереди добавляется (`sid` или `Utils.randomId(26)`); при прокси кука идёт в `param/Cookie=…/`, иначе в `headers.Cookie`. Затем GET главной `<host>/` (таймаут 8000, `anubisFetch`, dataType text): проверка error-code (Noty и `error()`); обновление куки из Set-Cookie; проверка «MIRROR»: из `onclick="$.cookie(…)"` берёт аргументы, вычисляет через `(0, eval)('"use strict"; (function(name, value){return {name,value}})' + аргументы)`, кладёт `имя=значение` в `values`, пересобирает куки, сохраняет, и делает ещё один GET главной (`network$3['native']`, JSON-ответ разбирает; если снова MIRROR — очищает Storage `online_mod_rezka2_cookie`, Noty `online_mod_unsupported_mirror`, `error()`; иначе куки из Set-Cookie обновляет и `success()`). Если MIRROR не было — `success()`. Ошибка запроса главной — `success()`.
  10. Если ни кук, ни sid — `error()`. Ошибка логина — Noty `errorDecode`, `error()`.
- Сеть: POST `<host>/ajax/login/`, GET `<host>/` (1–2 раза). Заголовки User-Agent (Android), Cookie. Прокси — через `proxyLink` и `param/…` в пути.
- Хранилище: читает `online_mod_rezka2_name`, `online_mod_rezka2_password`, `online_mod_rezka2_cookie`, `online_mod_proxy_rezka2_mirror`, `online_mod_proxy_other`, `online_mod_proxy_other_url`; пишет `online_mod_rezka2_cookie`.
- Кто вызывает: initSettings: «Войти» (6139, если есть прокси) и «Заполнить куки» (6218).
- Натив: `Rezka.signIn` (Rezka.java 90) и `RezkaSite.mergeCookies` (94), `cookieValue` 80 (слияние кук, `deleted`, PHPSESSID отдельно). Ветки MIRROR (eval) в нативе не нашёл.

---

### rezka2.initSettings(show_all) (6014–6284)
- Что делает: создаёт страницу настроек HDrezka в разделе `online_mod`.
- Шаги: 1) `android`; на Android сразу Storage `online_mod_rezka2_status` = `'false'`. 2) Если компонент `online_mod_rezka2` уже есть в `Lampa.SettingsApi` — выход. 3) Добавляет компонент (имя «HDrezka», иконка `#sprite-settings`) и в `online_mod` кнопку-папку `online_mod_rezka2_settings`; по нажатию открывает `Lampa.Settings.create('online_mod_rezka2', {onBack → create('online_mod')})`. 4) Параметры в порядке:
  - только при `show_all`: trigger `online_mod_proxy_rezka2` (default false), название `online_mod_proxy_balanser` + ` HDrezka`;
  - input `online_mod_rezka2_mirror` (placeholder `settings_cub_not_specified`, default '', название `online_mod_rezka2_mirror`);
  - только при `show_all`: trigger `online_mod_proxy_rezka2_mirror` (default false);
  - input `online_mod_rezka2_name`, input `online_mod_rezka2_password` (default '');
  - если не Android: `addHelperServerParam('online_mod_rezka2')` (вне диапазона);
  - если не Android: кнопка `online_mod_rezka2_login` со статусом (`.settings-param__status`: wait → active/error); по нажатию — `Utils.proxy('rezka2') ? rezka2FillCookie : rezka2Login`; кнопка `online_mod_rezka2_logout`: при прокси — стирает Storage `online_mod_rezka2_cookie` и ставит `online_mod_rezka2_status` = `'false'`, при наличии `window.online_mod_rezka_bridge` сначала `silent` GET `мост + Utils.rezka2Host() + '/logout/'`; без прокси — `rezka2Logout`;
  - при `show_all` или Android: input `online_mod_rezka2_cookie` и кнопка `online_mod_rezka2_fill_cookie` (по нажатию `rezka2FillCookie`, затем `Lampa.Params.update(rezka2_cookie, [], null)`);
  - trigger `online_mod_rezka2_show_premium` (default false), trigger `online_mod_rezka2_fix_stream` (default false), trigger `online_mod_use_stream_proxy` (default false);
  - select `online_mod_rezka2_prx_ukr`, значения: `prx.ukrtelcdn.net` (по умолчанию), `prx-cogent.ukrtelcdn.net`, `prx2-cogent.ukrtelcdn.net`, `prx3-cogent.ukrtelcdn.net`, `prx4-cogent.ukrtelcdn.net`, `prx-ams.ukrtelcdn.net`, `prx2-ams.ukrtelcdn.net`.
- Экран: названия строк по ключам: `online_mod_proxy_balanser`, `online_mod_rezka2_mirror`, `online_mod_proxy_rezka2_mirror`, `online_mod_rezka2_name`, `online_mod_rezka2_password`, `online_mod_rezka2_login`, `online_mod_rezka2_logout`, `online_mod_rezka2_cookie`, `online_mod_rezka2_fill_cookie`, `online_mod_rezka2_show_premium`, `online_mod_rezka2_fix_stream`, `online_mod_use_stream_proxy`, `online_mod_rezka2_prx_ukr`. Русский текст этих ключей в моём диапазоне не определён.
- Кто вызывает: вне диапазона (grep `rezka2.initSettings` нашёл только определение; вызывается, видимо, через `module: rezka2` на строке 19275 — не проверял).
- Натив: `Settings.java` 172–180 (только «HDrezka: вход/выход», `askRezka`). Остальных настроек (зеркало, прокси, куки, premium, fix_stream, prx_ukr) в нативе нет.

### rezka2.hideSettings(body) (6286–6288)
- Прячет `[data-component="online_mod_rezka2"]` в переданном теле (`.hide()`). Натив: не найдено.

---

## Что не понял или не дочитал

- Весь диапазон 3997–6290 прочитан полностью.
- Русские тексты ключей локализации (`online_mod_*`) в диапазоне не определены, я их не искал.
- Тела хелперов вне диапазона (`rezkaPageIds`, `rezkaParts`, `rezkaIdMatches`, `rezkaBest`, `rezkaTitleSave` и т. д., 3870–3996, `skipOf`, `playWithoutPreroll`, `watch.spanOf`, `component.*`, `Utils.*`) не читал, только вызовы.
- Не понял: в `anubisSolve` при исчерпании предела 6000000 функция всё равно возвращает последний хеш как «решение» (проверки нет).
- Не понял, откуда вызывается `rezka2.initSettings` (в диапазоне вызова нет).
- Натив: соответствия в Rezka.java/RezkaSite.java найдены по ключевым словам (адреса, шаблоны, имена); полного сравнения поведения не делал. Не нашёл в нативе: склейку частей аниме (`mergeParts`), замену хостов потока (`proxyStream`), решение Anubis, сохранение лучшего качества в Storage, ветку MIRROR/eval. Не проверял PlayProxy.java и Playback.java на замену хоста и плейлист.
