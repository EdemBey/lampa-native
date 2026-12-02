# Опись online_mod.js, строки 8902–11391: zetflix, fancdn, fancdnFillCookie, fancdn2, fanserials

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`. Натив: `/Users/banan/Developer/lampa-native-fork/app/src/local/lampanative`.

Общее по натив-поиску (grep по zetflix, hidxlglk, fancdn, fanserials, iframe-player, film.php, name-origin-search): в нативе есть только FanSerials (`FanSerials.java`, `FanSerialsRows.java`). Для zetflix, fancdn и fancdn2 совпадений нет, везде ниже «Натив: не найдено».

## Оглавление (имя — строки)

- zetflix (balancer) — 8902–9273, с вложенными: search 8925, getEpisodes 8939, extendChoice 8978, reset 8986, filter(метод) 9005, destroy 9019, extractItems 9030, parse 9057, filter 9092, filtred 9129, getFile 9177, append 9200
- zetflix.initSettings — 9275–9319
- zetflix.hideSettings — 9321–9323
- fancdn (balancer) — 9325–9989, вложенные: search 9375, display 9394, getPage 9500, extendChoice 9565, reset 9573, filter(метод) 9592, destroy 9605, extractItems 9616, extractItemsPlaylist 9655, parseStream 9687, getStreamM3U 9713, getStream 9742, parseSubs 9766, parse 9779, filter 9792, filtred 9849, append 9893
- network$1 (общий сетевой объект) — 9991
- fancdnFillCookie — 9993–10120
- fancdn.initSettings — 10122–10234
- fancdn.hideSettings — 10236–10238
- fancdn2 (balancer) — 10240–… (продолжение ниже)

---

## zetflix (строки 8902–9273)

### zetflix(component, _object, config) (8902–9273)   [верхний уровень]
- Что делает: балансер Zetflix. Берёт у сервера `hidxlglk.deploy.cx/lite/zetflix` страницу по kinopoisk_id, из неё достаёт данные Playerjs (озвучки, сезоны, серии, качества) и показывает список серий/файлов.
- Начальные значения (8903–8918): `network = new Lampa.Reguest()`; `extract = []`; `select_title = ''`; `select_id = ''`; `prefer_http` = `Lampa.Storage.field('online_mod_prefer_http') === true`; `prox = component.proxy('zetflix')`; `prox_enc = ''`; `embed = (prefer_http ? 'http:' : 'https:') + '//hidxlglk.deploy.cx/lite/zetflix'`; `filter_items = {}`; `choice = {season:0, voice:0, voice_name:''}`.
- Хранилище: `online_mod_prefer_http`.
- Натив: не найдено.

### this.search (8925–8937)   [вложена в: zetflix]
- Что делает: запоминает объект, id и название; если id не число — пустой результат; иначе грузит серии.
- Шаги: 1. `object = _object`, `select_id = kinopoisk_id`, `select_title = object.search || object.movie.title`. 2. Если `isNaN(select_id)` — `component.emptyForQuery(select_title)` и выход. 3. `extract = []`, `getEpisodes()`.
- Кто вызывает: компонент online_mod (вне диапазона).

### getEpisodes (8939–8976)   [вложена в: zetflix]
- Что делает: запрашивает страницу Zetflix для сезона (или фильма) либо показывает уже загруженное.
- Шаги: 1. `s = object.movie.number_of_seasons ? choice.season + 1 : 0`. 2. Если `extract[s]` уже есть — `component.loading(false)`, `filter()`, `append(filtred())`, выход. 3. Собрать адрес: `embed` + `kinopoisk_id=<id>`, если `s` — `&s=<s>`, плюс `&orightml=true`. 4. Подменить `<meta name="referrer">` в head на `origin` на время запроса (старый content, по умолчанию `never`, вернуть в `finally`). 5. `network.clear()`, `network.timeout(10000)`, `network.silent(url, call_success, call_error, false, {dataType:'text'})`. 6. Успех — `parse(str)`; ошибка — `component.empty(network.errorDecode(a, c))`.
- Сеть: GET `https|http://hidxlglk.deploy.cx/lite/zetflix?kinopoisk_id=…[&s=…]&orightml=true`; заголовков нет; без прокси на этом шаге (prox используется позже для ссылок на потоки); ответ — текст HTML.
- Кто вызывает: search, reset, filter(метод).

### this.extendChoice (8978–8980) — `Lampa.Arrays.extend(choice, saved, true)`, восстанавливает сохранённый выбор.

### this.reset (8986–8996)   [вложена в: zetflix]
- Что делает: сбрасывает фильтр.
- Шаги: 1. `component.reset()`. 2. `choice = {season:0, voice:0, voice_name:''}`. 3. `component.loading(true)`. 4. `getEpisodes()`. 5. `component.saveChoice(choice)`.

### this.filter (9005–9013)   [вложена в: zetflix]
- Что делает: применяет выбор из фильтра.
- Шаги: 1. `choice[a.stype] = b.index`. 2. Если `a.stype == 'voice'` — `choice.voice_name = filter_items.voice[b.index]`. 3. `component.reset()`, `component.loading(true)`, `getEpisodes()`, `component.saveChoice(choice)`. 4. `setTimeout(component.closeFilter, 10)`.

### this.destroy (9019–9022) — `network.clear()`, `extract = null`.

### extractItems (9030–9055)   [вложена в: zetflix]
- Что делает: разбирает строку плейлиста Playerjs в список качеств.
- Шаги: 1. Если строки нет — `[]`. 2. `component.parsePlaylist(str)`; для каждого: качество = первое число из 3+ цифр в `item.label` (иначе NaN); ссылка = `item.links[0]`; `component.fixLinkProtocol(link, prefer_http, true)`; файл = `component.proxyLink(link, prox, prox_enc)`. 3. Сортировка по качеству по убыванию, при равенстве по label по убыванию. 4. При ошибке — `[]`.
- Сеть: нет (прокси добавляется в ссылку потока, если включён `online_mod_proxy_zetflix`).
- Кто вызывает: parse (9074, 9079).

### parse (9057–9086)   [вложена в: zetflix]
- Что делает: из HTML достаёт вызов `Playerjs({...});`, вычисляет объект и раскладывает по сезону.
- Шаги: 1. `component.loading(false)`. 2. Убрать `\n`. 3. Найти регуляркой `Playerjs\(({.*?})\);`. 4. Выполнить через `(0, eval)('"use strict"; (function(){ var sign = function(){}; return <json>; })();')` — в try/catch (заглушка `sign`). 5. Если есть `json.file`: `s` = как в getEpisodes; `extract[s] = typeof json.file === 'string' ? [json] : json.file`; для каждого элемента: если есть `folder` — каждому `e` ставится `e.media = {items: extractItems(e.file)}`, иначе `data.media = {items: extractItems(data.file)}`; затем `filter()` и `append(filtred())`. 6. Иначе `component.emptyForQuery(select_title)`.
- Кто вызывает: getEpisodes (успех запроса).
- Натив: не найдено.

### filter (9092–9122)   [вложена в: zetflix]
- Что делает: строит списки сезонов и озвучек для фильтра.
- Шаги: 1. `filter_items = {season:[], voice:[]}`. 2. Если у фильма есть `number_of_seasons` — для каждого сезона 1..N добавить `Lampa.Lang.translate('torrent_serial_season') + ' ' + snum`. 3. Если `filter_items.season[choice.season]` нет — `choice.season = 0`. 4. Для текущего `extract[...]`: у каждого элемента с `folder` озвучка = `v.title || v.comment || ''`, добавлять без повторов. 5. Если `filter_items.voice[choice.voice]` нет — `choice.voice = 0`. 6. Если задан `choice.voice_name`: найти его индекс; нет — `choice.voice = 0`; иначе, если индекс отличается — `choice.voice = индекс`. 7. `component.filter(filter_items, choice)`.
- Экран: фильтр «Сезон», «Озвучка» (через component.filter).

### filtred (9129–9169)   [вложена в: zetflix]
- Что делает: строит список строк для показа.
- Шаги: 1. Для каждого элемента `extract[s]`. 2. Если `folder`: озвучка = `title || comment || ''`; если она равна выбранной (`filter_items.voice[choice.voice]`) — для каждого `e` с `file`: `e_title = e.title || e.comment || ''`; `max_quality = e.media.items[0] || {}`; номер серии = `parseInt(e_title.match(/\d+/))`; сезон = `choice.season + 1`; строка: `title = component.formatEpisodeTitle(season, episode)`, `quality = max_quality.label || '360p ~ 1080p'`, `info = ' / ' + Lampa.Utils.shortText(voice, 50)`, `season`, `episode`, `media = e.media`. Затем сортировка по номеру серии (внутри цикла по data, как в коде). 3. Иначе если `data.file`: строка `title = data.title || data.comment || select_title`, `quality = max_quality.label || '360p ~ 1080p'`, `info = ''`, `media = data.media`.

### getFile (9177–9194)   [вложена в: zetflix]
- Что делает: из `element.media.items` берёт `file` (первый, т.е. лучшее качество) и карту `quality[label] = file`; если items пуст — `file = ''`, `quality = false`.

### append (9200–9272)   [вложена в: zetflix]
- Что делает: рисует список серий/файлов и вешает действия.
- Шаги: 1. `component.reset()`. 2. `viewed = Lampa.Storage.cache('online_view', 5000, [])`. 3. `last_episode = component.getLastEpisode(items)`. 4. Для каждого элемента: если сериал — `translate_episode_end = last_episode`, `translate_voice = filter_items.voice[choice.voice]`. 5. `hash` = `Lampa.Utils.hash` от (сезон, `':'` если сезон>10, серия, `original_title`) либо от `original_title` для фильма. 6. `view = component.watchView(element, hash, items)`; `item = Lampa.Template.get('online_mod', element)`; `hash_file` — тот же набор + озвучка (для сериала) или `original_title + element.title`. 7. `element.timeline = view`; `item.append(Lampa.Timeline.render(view))`; если есть `Lampa.Timeline.details` — добавить в `.online__quality` `details(view, ' / ')`. 8. Если `hash_file` в `viewed` — добавить значок звезды (`.torrent-item__viewed`, шаблон `icon_star`). 9. По `hover:enter`: если есть `object.movie.id` — `Lampa.Favorite.add('history', object.movie, 100)`; `extra = getFile(element)`; если есть файл: `first = {url: component.getDefaultQuality(extra.quality, extra.file), quality: component.renameQualityMap(extra.quality), timeline, title}` где title для сериала — `element.title`, для фильма — `select_title` (+ ` / ` + `element.title`, если отличается); для сериала плейлист — по всем items такие же объекты (`url`, `quality`, `timeline`, `title`), для фильма плейлист из одного `first`; если плейлист длиннее 1 — `first.playlist = playlist`; вызов `playWithoutPreroll(first, playlist)`; отметить как просмотренное (`viewed.push(hash_file)`, звезда, `Lampa.Storage.set('online_view', viewed)`). Если файла нет — `Lampa.Noty.show(Lampa.Lang.translate('online_mod_nolink'))`. 10. `component.append(item)`; `component.contextmenu({item, view, viewed, hash_file, element, file: function(call){ call(getFile(element)) }})`. 11. В конце `component.start(true)`.
- Хранилище: `online_view` (кэш до 5000 записей, чтение и запись).
- Экран: шаблон `online_mod`, таймлайн, звезда просмотра, текст ошибки `online_mod_nolink`.
- Плеер: `url`, `quality`, `timeline`, `title`, `playlist`; субтитров нет, заголовков X-DDD нет.
- Кто вызывает: parse, getEpisodes (из кэша), filter-метод и reset опосредованно.

### zetflix.initSettings (9275–9319)
- Что делает: создаёт страницу настроек «Zetflix» (если ещё нет) и кнопку на ней из главной страницы online_mod.
- Шаги: 1. `balanser_name = 'Zetflix'`, `component_name = 'online_mod_zetflix'`; если компонент уже есть — выход. 2. `Lampa.SettingsApi.addComponent({component, icon: svg #sprite-settings, name})`. 3. Кнопка `online_mod_zetflix_settings` (type button) в компоненте `online_mod`: HTML папки с иконкой и названием; по нажатию `Lampa.Settings.create(component_name, {onBack: → Lampa.Settings.create('online_mod')})`. 4. Параметр `online_mod_proxy_zetflix`, type trigger, default false, название `online_mod_proxy_balanser` + ' ' + Zetflix.
- Хранилище: `online_mod_proxy_zetflix` (создаёт параметр).
- Экран: переключатель «через прокси» для Zetflix.
- Натив: не найдено.

### zetflix.hideSettings (9321) — прячет `[data-component="online_mod_zetflix"]` в body.

---

## fancdn (строки 9325–9989)

### fancdn(component, _object, config) (9325–9989)   [верхний уровень]
- Что делает: балансер FanCDN. Ищет сериал на сайте fanserials через форму поиска (POST), открывает страницу, берёт iframe плеера, запрашивает у него JSON с озвучками/сезонами/сериями, потом отдельно получает ссылки (m3u8 или плейлист) и субтитры.
- Начальные значения (9326–9363): `network`, `extract=[]`, `select_title`, `prefer_http`, `prox = component.proxy('fancdn')`, `host = Utils.fanserialsHost()`, `ref = host + '/'`, `user_agent = Utils.baseUserAgent()`, `headers` = на Android `{Origin: host, Referer: ref, User-Agent: user_agent}`, иначе `{}`; `prox_enc` при прокси: `param/Origin=…/param/Referer=…/param/User-Agent=…/` (значения через encodeURIComponent). Cookie: `cookie = Lampa.Storage.get('online_mod_fancdn_cookie','') + ''`; `authorization_required = !cookie`; если в cookie нет `PHPSESSID=` — дописать в начало `PHPSESSID=<Utils.randomHex(32)>` (+ `; ` + остаток). Если cookie есть: на Android `headers.Cookie = cookie`, при прокси `prox_enc += 'param/Cookie=<cookie>/'`. `embed = ref`; `filter_items = {}`; `choice = {season:0, voice:0, voice_name:''}`.
- Хранилище: читает `online_mod_prefer_http`, `online_mod_fancdn_cookie`.
- Натив: аналог по сути — FanSerials.java (тот же сайт fanserials, см. ниже), сам fancdn как отдельный не найден.

### this.search (9375–9498)   [вложена в: fancdn]
- Что делает: ищет на сайте по названию, выбирает подходящую карточку (по названию, оригинальным названиям, году); если не уверен — показывает список «похожих»; если уверен — открывает страницу.
- Шаги: 1. `object = _object`, `select_title = object.search || object.movie.title`. 2. Если `this.wait_similars` и пришли `data` и `data[0].is_similars` — сразу `getPage(data[0].link)`. 3. `search_date = object.search_date || (!object.clarification && (release_date || first_air_date || last_air_date)) || '0000'`, `search_year` = первые 4 цифры. 4. `orig_titles` = названия из `alternative_titles.results`, плюс `original_title`, `original_name`. 5. `display(links)` (см. ниже). 6. POST на `embed + 'index.php?do=search'` с телом: `do=search&subaction=search&search_start=0&full_search=1&result_from=1&story=<encodeURIComponent(select_title)>&titleonly=3&searchuser=&replyless=0&replylimit=0&searchdate=0&beforeafter=after&sortby=title&resorder=asc&showposts=0&catlist%5B%5D=10`. 7. Ответ: убрать `\n`, регуляркой взять блоки `<div class="item-search-header"><h2><a …>…</a></h2><div class="name-origin-search">…</div>` и передать в `display`. Ошибка — `component.empty(network.errorDecode(a, c))`.
- Сеть: POST `{fanserialsHost}/index.php?do=search`, тело как выше (форма), заголовки `headers` (Origin, Referer, User-Agent и Cookie на Android), через `component.proxyLink(url, prox, prox_enc, 'enc2t')`; `network.timeout(10000)`; `dataType:'text'`. Из ответа берёт HTML карточек.
- Экран: список похожих через `component.similars(items)`; пустой результат — `component.emptyForQuery(select_title)`.
- Кто вызывает: компонент online_mod (вне диапазона).
- Натив: аналог не найден для именно поиска по названию (в FanSerials.java поиск идёт по kp id, а не через форму).

### display (9394–9482)   [вложена в: this.search (fancdn)]
- Что делает: из найденных блоков делает карточки и решает, открывать ли страницу.
- Шаги: 1. Если ссылок нет — при `authorization_required` `component.empty(Lampa.Lang.translate('online_mod_authorization_required') + ' FanSerials')`, иначе `component.emptyForQuery(select_title)`. 2. Для каждой ссылки: распарсить HTML (`$(l + '</div>')`), `title` = текст `<a>`, `orig_title` = текст `div.name-origin-search`; если оригинал вида `Название (2020)` — вынуть год и очистить; `link` = href. 3. Фильтры по очереди: по `orig_titles` через `component.containsAnyTitle([orig_title, title], orig_titles)` (если нашлось — `cards = tmp`, `is_sure = true`); по `select_title` через `containsAnyTitle([title, orig_title], [select_title])` (так же); если карточек больше 1 и есть год — оставить с тем же годом, а если нет таких — с годом в пределах ±1 (`> год-2 && < год+2`). 4. Если осталась одна и `is_sure`: если есть год у обеих сторон — `is_sure` = год в пределах ±1; затем `is_sure` = `equalAnyTitle` совпадение с `orig_titles` или с `select_title`. 5. Одна карточка и уверен — `getPage(cards[0].link)`; иначе если есть любые карточки — `wait_similars = true`, каждой `is_similars = true`, `component.similars(items)`, `component.loading(false)`; иначе `emptyForQuery`.
- Кто вызывает: callback поиска (9491).

### getPage (9500–9563)   [вложена в: fancdn]
- Что делает: открывает страницу сериала, находит iframe плеера и запрашивает JSON плеера.
- Шаги: 1. `url = component.fixLink(url, ref)`. 2. GET страницы (timeout 10000, `dataType:'text'`, `headers`, через `proxyLink(..., 'enc2t')`). 3. В ответе (без `\n`) искать `<iframe id="iframe-player" src="/movies/<kp>…">`. 4. Если нашёлся: `player_url = embed + atob('ZmlsbS5waHA=')` (то есть `film.php`) + `kp=<kp>`; `player_ref = fixLink(src, ref)`; если в src есть `?` — токен после него: `Lampa.Storage.set('online_mod_fancdn_token', token)` и `&token` в конец `player_url`. 5. Заголовки для плеера (на Android): Origin = host, Referer = `player_ref`, User-Agent; при прокси `prox_enc_player` с теми же тремя параметрами; если cookie есть — на Android `headers.Cookie = cookie` (меняет общий объект `headers`, не `player_headers`, как в коде), при прокси `param/Cookie=…`. 6. GET `player_url` через `proxyLink(..., prox_enc_player, 'enc2t')` (timeout 10000, ответ JSON); успех — `parse(json, → component.emptyForQuery(select_title))`; ошибка — `component.empty(network.errorDecode(a, c))`. 7. Если iframe не найден: при `authorization_required` — «online_mod_authorization_required FanSerials», иначе `emptyForQuery`.
- Сеть: GET страницы сериала; GET `{host}/film.php?kp=<kp>&<token>`; заголовки Origin, Referer (адрес страницы плеера), User-Agent, Cookie.
- Хранилище: пишет `online_mod_fancdn_token`.
- Кто вызывает: display, search (при повторном выборе из «похожих»).
- Натив: схожие шаги в FanSerials.java (см. раздел fanserials), `film.php` по этой строке в нативе не найден.

### this.extendChoice (9565) — как в zetflix.

### this.reset (9573–9583) — `component.reset()`, сбросить `choice`, `filter()`, `append(filtred())`, `component.saveChoice(choice)` (без нового запроса).

### this.filter (9592–9599) — `choice[a.stype]=b.index`; для озвучки запомнить `voice_name`; `component.reset()`, `filter()`, `append(filtred())`, `saveChoice`.

### this.destroy (9605) — `network.clear()`, `extract = null`.

### extractItems (9616–9647)   [вложена в: fancdn]
- Что делает: разбирает m3u8 (мастер-плейлист) в список качеств.
- Шаги: 1. Нет строки — `[]`. 2. `component.parseM3U(str)`; для каждого: `quality = item.height`; `alt_quality` = первое число из 3+ цифр перед точкой в ссылке (`\b(\d\d\d+)\.`); если оно больше `quality` и не больше 4320 — `quality = alt_height`. 3. Объект: `label = quality ? quality + 'p' : '360p ~ 1080p'`, `quality`, `file = component.proxyStream(component.fixLink(link, url), 'fancdn')`. 4. Сортировка по качеству убыв., затем по label убыв. 5. Ошибка — `[]`.

### extractItemsPlaylist (9655–9680)   [вложена в: fancdn]
- Что делает: то же, но из строки плейлиста Playerjs (`[...]` с метками): `parsePlaylist`, качество из label (3+ цифры), `fixLinkProtocol(link, prefer_http, true)`, `file = component.proxyStream(link, 'fancdn')`; та же сортировка.

### parseStream (9687–9706)   [вложена в: fancdn]
- Что делает: получает список качеств и кладёт в элемент `stream`, `qualitys`, `subtitles`.
- Шаги: 1. `items = itemsExtractor(str, url)`. 2. `file = items[0].file`, `quality[label] = file` для всех. 3. Если файл есть: `element.stream = file`, `element.qualitys = quality`, `element.subtitles = parseSubs(element.media.subtitles, url)`, `call(element)`; иначе `error()`.

### getStreamM3U (9713–9735)   [вложена в: fancdn]
- Что делает: по ссылке на m3u8 получает мастер-плейлист.
- Шаги: 1. `file.replace(/\.mp4:hls:manifest/, '')`. 2. `hls_file` = в имени файла вида `/720xxx.m3u8` заменить `/\d\d\d+…m3u8` на `/hls…m3u8`. 3. GET `component.proxyStream(hls_file, 'fancdn')`, timeout 5000, `dataType:'text'`; успех — `parseStream(…, extractItems, str, hls_file)`. 4. Ошибка: если `file != hls_file` — второй GET на `file` (timeout 5000) и `parseStream(…, file)`; ошибка второго — `error()`; если адреса одинаковы — `error()`.
- Сеть: GET потока m3u8 (прокси потока `fancdn` через proxyStream), заголовков своих нет.

### getStream (9742–9764)   [вложена в: fancdn]
- Что делает: решает, как получить ссылку для серии.
- Шаги: 1. Если уже есть `element.stream` — `call(element)`. 2. `url = element.media.file || ''`. 3. Если строка начинается с `[` — это плейлист: `parseStream(…, extractItemsPlaylist, url, '')`. 4. `url = fixLinkProtocol(url, prefer_http, true)`. 5. Если заканчивается на `.m3u8` — `getStreamM3U`. 6. Иначе если url есть: `element.stream = component.proxyStream(url, 'fancdn')`, `qualitys = false`, `subtitles = parseSubs(...)`, `call(element)`; иначе `error()`.

### parseSubs (9766–9777)   [вложена в: fancdn]
- Что делает: из строки субтитров Playerjs делает массив `{label, url}`; `url = component.proxyStreamSubs(component.fixLink(link, url), 'fancdn')`; пусто — `false`.
- Плеер: subtitles.

### parse (9779–9786)   [вложена в: fancdn]
- Что делает: если JSON — массив, то `component.loading(false)`, `extract = json`, `filter()`, `append(filtred())`; иначе вызывает переданный `empty()`.

### filter (9792–9842)   [вложена в: fancdn]
- Что делает: строит фильтр из JSON: `filter_items = {season, season_num, voice, voice_info}`.
- Шаги: 1. Для каждого `t` с `folder` собрать ключи-номера сезонов (`season_num`, без повторов). 2. Сортировка чисел по возрастанию. 3. Названия сезонов: `Lampa.Lang.translate('torrent_serial_season') + ' ' + номер`. 4. Если `season[choice.season]` нет — `choice.season = 0`. 5. Для выбранного сезона: озвучки — `t.title || t.comment || ''`, `voice_info` — `{id: t.id || ''}`, без повторов по id. 6. Если `voice[choice.voice]` нет — `choice.voice = 0`. 7. Если задан `voice_name` — как в zetflix. 8. `component.filter(filter_items, choice)`.

### filtred (9849–9887)   [вложена в: fancdn]
- Что делает: строит строки списка. Для элементов с `folder`: берёт те, у которых `id` совпадает с `voice_info[choice.voice].id`; для сезона `data.folder[s_num].folder` — каждая серия с `file` даёт строку `title = component.formatEpisodeTitle(s_num, e_num)`, `quality = '360p ~ 1080p'`, `info = ' / ' + shortText(voice, 50)`, `season = parseInt(s_num)`, `episode = parseInt(e_num)`, `media = e`. Если не папка, но есть `file` — строка `title = data.title || data.comment || select_title`, `quality = '360p ~ 1080p'`, `info=''`, `media = data`.

### append (9893–9988)   [вложена в: fancdn]
- Что делает: рисует список и вешает действия. Как у zetflix (hash, view, шаблон `online_mod`, таймлайн, звезда `online_view`), но ссылку получает лениво.
- Шаги по `hover:enter`: 1. Если `element.loading` — выход. 2. `Favorite.add('history', object.movie, 100)`. 3. `element.loading = true`; `getStream(element, ok, fail)`. 4. ok: `first = {url: getDefaultQuality(qualitys, stream), quality: renameQualityMap(qualitys), subtitles, timeline, title}`; если это сериал и есть `Lampa.Platform.version` — плейлист по всем items: для текущего — `first`, для остальных объект `{url: function(call){ getStream(elem, …) заполняет cell.url/quality/subtitles и вызывает call() ; при ошибке cell.url = '' }, timeline, title}`; `playWithoutPreroll(first, playlist)`; иначе `playWithoutPreroll(first, [first])`; отметка просмотра. 5. fail: `element.loading = false`, `Noty.show(online_mod_nolink)`.
- Контекстное меню: `file(call)` — `getStream` и `call({file: stream, quality: qualitys})`, при ошибке `Noty online_mod_nolink`.
- Плеер: `url`, `quality`, `subtitles`, `timeline`, `title`, `playlist` с отложенными url (функция).
- Хранилище: `online_view`.
- Натив: не найдено (у FanSerials свой вариант, см. ниже).

---

## network$1 (9991)
`var network$1 = new Lampa.Reguest();` — общий сетевой объект для fancdnFillCookie.

## fancdnFillCookie (9993–10120)
### fancdnFillCookie(success, error) (9993–10120)   [верхний уровень]
- Что делает: входит на сайт fanserials по логину и паролю из настроек, собирает cookie и сохраняет в `online_mod_fancdn_cookie`.
- Шаги: 1. `prox = Utils.proxy('fancdn')`; `returnHeaders = Android && Utils.checkAndroidVersion(339)`. 2. Если нет ни прокси, ни `returnHeaders` — `error()` и выход. 3. `host = Utils.fanserialsHost()`; `user_agent = Utils.baseUserAgent()`; `headers` = на Android `{User-Agent}`. 4. При прокси: `prox_enc` = `param/User-Agent=…/` + `cookie_plus/param/Cookie=/`, `returnHeaders = false`. 5. POST на `host + '/'` с телом `login_name=<имя>&login_password=<пароль>&login=submit` (timeout 8000, `dataType:'text'`, `headers`, `returnHeaders`, через `Utils.proxyLink(url, prox, prox_enc, 'enc2t')`). 6. Ответ: если строка — `Lampa.Arrays.decodeJson`; `body` из `json.body` без `\n`; если в теле найден блок `<div class="berrors-inner"><b class="berrors-title">…</b>…</div>` — `Lampa.Noty.show(этот блок)`, `error()`, выход. 7. Из `json.headers['set-cookie']`: каждую строку разбить по `;` и `=`; значение `deleted` — удаляет ключ, иначе записывает; `PHPSESSID` запомнить в `sid` и убрать из набора; `cookie` = остальные `имя=значение`, склеенные `; `. 8. Если cookie есть: `Storage.set('online_mod_fancdn_cookie', cookie)`; если в нём нет `PHPSESSID=` — дописать `PHPSESSID=<sid или случайный hex 32>`. 9. Второй запрос GET `host + '/'` с этой cookie (при прокси `param/Cookie=…` в `prox_enc2`, иначе `headers.Cookie`), timeout 8000; в ответе снова проверить блок ошибки (тогда Noty + `error()`); из `set-cookie` обновить набор значений, убрать `PHPSESSID`, ключи, начинающиеся с `__`, отбросить; если cookie непустой — снова `Storage.set('online_mod_fancdn_cookie', cookie)`; вызвать `success()`. Ошибка второго запроса — всё равно `success()`. 10. Если cookie после первого шага пустой — `error()`. 11. Ошибка первого запроса — `Lampa.Noty.show(network$1.errorDecode(a, c))` и `error()`.
- Сеть: POST `{fanserialsHost}/` (форма входа), затем GET `{fanserialsHost}/`; заголовки User-Agent (Android), Cookie; прокси fancdn (режим `enc2t`, `cookie_plus`); из ответа берёт `body` и заголовки `set-cookie`.
- Хранилище: читает `online_mod_fancdn_name`, `online_mod_fancdn_password`; пишет `online_mod_fancdn_cookie`.
- Экран: `Noty` с HTML блока ошибки.
- Кто вызывает: onChange кнопки `online_mod_fancdn_fill_cookie` (строка 10222).
- Натив: не найдено (grep по `login_name`, `berrors`, `set-cookie` я не делал, поэтому не утверждаю, что входа нет; по fancdn/fanserials входа в FanSerials.java не видно).

## fancdn.initSettings (10122–10234)
- Что делает: создаёт страницу настроек FanCDN и параметры.
- Шаги: 1. `balanser_name = 'FanCDN'`, `component_name = 'online_mod_fancdn'`; если уже есть — выход. 2. Компонент и кнопка в `online_mod` как у zetflix. 3. Параметры на странице: `online_mod_proxy_fancdn` (trigger, default false, название `online_mod_proxy_balanser` + ' FanCDN'); `online_mod_fancdn_name` (input, placeholder `settings_cub_not_specified`, название `online_mod_fancdn_name`); `online_mod_fancdn_password` (input, название `online_mod_fancdn_password`); `online_mod_fancdn_cookie` (input, название `online_mod_fancdn_cookie`, onRender запоминает элемент); `online_mod_fancdn_fill_cookie` (button, название `online_mod_fancdn_fill_cookie`, onRender добавляет `<div class="settings-param__status">`; onChange ставит статус `wait`, вызывает `fancdnFillCookie`: успех — статус `active`, error — статус `error`, и оба раза `Lampa.Params.update(fancdn_cookie, [], null)`).
- Хранилище: создаёт `online_mod_proxy_fancdn`, `online_mod_fancdn_name`, `online_mod_fancdn_password`, `online_mod_fancdn_cookie`.
- Натив: не найдено.

## fancdn.hideSettings (10236) — прячет `[data-component="online_mod_fancdn"]`.

---

## Оглавление, продолжение

- fancdn2 (balancer) — 10240–10739, вложенные: fancdn_api_search 10258, search 10298, extendChoice 10315, reset 10323, filter(метод) 10342, destroy 10355, extractItems 10366, extractItemsPlaylist 10405, parseStream 10437, getStreamM3U 10463, getStream 10492, parseSubs 10516, parse 10529, filter 10542, filtred 10599, append 10643
- fancdn2.initSettings — 10741–10785; fancdn2.hideSettings — 10787–10789
- fanserials (balancer) — 10791–11328, вложенные: search 10841, extendChoice 10866, reset 10874, filter(метод) 10893, destroy 10906, decode 10911, parseStream 10949, getBaseStream 10989, getStream 11009, extractQuality 11041, parse 11074, extractData 11096, filter 11133, filtred 11191, append 11230
- fanserials.initSettings — 11330–11385; fanserials.hideSettings — 11387–11389
- (с 11391 начинается videoseed, это уже не мой диапазон)

Всего функций и методов записано: 73 (счёт в разделе «Итого»).

---

## fancdn2 (строки 10240–10739)

### fancdn2(component, _object, config) (10240–10739)   [верхний уровень]
- Что делает: балансер «FanCDN (ID)». Не ищет по названию, а сразу спрашивает у плеера `film.php?kp=<id>` готовый JSON с озвучками, а дальше работает как fancdn (те же функции разбора).
- Начальные значения (10241–10256): `network`, `extract=[]`, `select_title`, `prefer_http`, `prox = component.proxy('fancdn2')`, `host = Utils.fancdnHost()` (в utils это то же, что `fanserialsHost()`, строки 2317–2322), `ref = host + '/'`, `user_agent = Utils.baseUserAgent()`, `embed = host + atob('L2ZpbG0ucGhw')` (то есть `/film.php`), `filter_items`, `choice = {season:0, voice:0, voice_name:''}`.
- Натив: не найдено (в нативе нет отдельного FanCDN-2; FanSerials.java ходит на другой сайт, см. ниже).

### fancdn_api_search (10258–10290)   [вложена в: fancdn2]
- Что делает: запрашивает JSON плеера по id Кинопоиска.
- Шаги: 1. `url = addUrlComponent(embed, 'kp=' + encodeURIComponent(kinopoisk_id))`. 2. `player_ref = component.fixLink('/movies/' + kinopoisk_id, ref)`. 3. `token = Storage.get('online_mod_fancdn_token','')`; если не пуст — `&token` к url и `?token` к `player_ref`. 4. Заголовки на Android: Origin = host, Referer = `player_ref`, User-Agent. 5. При прокси `prox_enc` = `param/Origin=…/param/Referer=…/param/User-Agent=…/`. 6. `network.clear()`, `timeout(10000)`, GET через `component.proxyLink(url, prox, prox_enc, 'enc2t')`; успех — `callback(json)`; ошибка — `error(network.errorDecode(a, c))`.
- Сеть: GET `{host}/film.php?kp=<id>[&token]`, заголовки Origin, Referer, User-Agent (Android), прокси `fancdn2`; ответ — JSON.
- Хранилище: читает `online_mod_fancdn_token` (его пишет fancdn.getPage).
- Кто вызывает: this.search.

### this.search (10298–10313)   [вложена в: fancdn2]
- Что делает: запоминает название; если id не число — пусто; иначе вызывает `fancdn_api_search`: успех — `parse(json, → emptyForQuery(select_title))`, ошибка — `component.empty` (привязан к компоненту).
- Кто вызывает: компонент online_mod.

### this.extendChoice (10315), this.reset (10323–10333), this.filter (10342–10349), this.destroy (10355–10358)
- Тексты те же, что у fancdn (9565, 9573, 9592, 9605): `extendChoice` — `Lampa.Arrays.extend`; `reset` — сбросить choice, `filter()`, `append(filtred())`, `saveChoice`; `filter` — записать `choice[a.stype]`, `voice_name`, `reset`, `filter()`, `append(filtred())`, `saveChoice`; `destroy` — `network.clear()`, `extract = null`.

### extractItems (10366–10397), extractItemsPlaylist (10405–10430), parseStream (10437–10456), getStreamM3U (10463–10485), getStream (10492–10514), parseSubs (10516–10527), parse (10529–10536), filter (10542–10592), filtred (10599–10637), append (10643–10738)   [вложены в: fancdn2]
- Что делают: я прочитал каждую; тексты функций совпадают со строками fancdn (9616, 9655, 9687, 9713, 9742, 9766, 9779, 9792, 9849, 9893) без отличий в логике (те же числа 5000/5000 таймаутов, тот же `proxyStream(..., 'fancdn')` с ключом `'fancdn'`, а не `'fancdn2'`; то же `online_view`, те же `online_mod_nolink`). Описание шагов см. в разделе fancdn выше, не повторяю.
- Отличие только в окружении: `prox` здесь `component.proxy('fancdn2')`, но потоки и субтитры идут через `component.proxyStream(…, 'fancdn')` / `proxyStreamSubs(…, 'fancdn')` (прокси потока берётся по ключу fancdn).
- Натив: не найдено.

### fancdn2.initSettings (10741–10785)
- Что делает: создаёт страницу настроек «FanCDN (ID)».
- Шаги: 1. `balanser_name = 'FanCDN (ID)'`, `component_name = 'online_mod_proxy_fancdn2'` (имя компонента с приставкой proxy, как в коде); если уже есть — выход. 2. Компонент и кнопка `online_mod_proxy_fancdn2_settings` в `online_mod`, как у zetflix. 3. Параметр `online_mod_proxy_fancdn2` (trigger, default false, название `online_mod_proxy_balanser` + ' FanCDN (ID)').
- Хранилище: создаёт `online_mod_proxy_fancdn2`.

### fancdn2.hideSettings (10787–10789) — прячет `[data-component="online_mod_proxy_fancdn2"]`.

---

## fanserials (строки 10791–11328)

### fanserials(component, _object, config) (10791–11328)   [верхний уровень]
- Что делает: балансер FanSerials (только сериалы). Берёт страницу «met/<kp>» на embed-сайте, из неё `window.playerData` (сезоны, серии, озвучки с video_id), потом по video_id запрашивает `videos.php?id=…`, где лежит закодированная ссылка на поток и субтитры.
- Начальные значения (10792–10834): `network`, `extract = {}`, `object`, `select_title`, `select_id`, `prefer_http`, `prox = component.proxy('fanserials')`, `prox_cdn = component.proxy('fanserials_cdn')`; `host` = `Utils.decodeSecret([массив чисел из кода], atob(строка))` (это адрес сайта, зашифрованный в коде; значение не раскрываю: «ключ из кода»); `ref = host + '/'`; `user_agent = Utils.baseUserAgent()`; `embed_host = (prefer_http ? 'http:' : 'https:') + atob('Ly9tYWxzZWQuc2l0ZQ==')` (то есть `//malsed.site`); `embed = embed_host + '/'`; `headers` на Android = `{Origin: host, Referer: ref, User-Agent}`, иначе `{}`. `prox_enc` при прокси: `param/Origin=<host>/param/Referer=<ref>/param/User-Agent=<ua>/`. `prox_enc2` при прокси: Origin = `embed_host`, Referer = `embed`, User-Agent, `param/Sec-Fetch-Dest=empty/`, `param/Sec-Fetch-Mode=cors/`, `param/Sec-Fetch-Site=same-origin/`. `filter_items`, `choice = {season:0, voice:0, voice_name:''}`.
- Хранилище: `online_mod_prefer_http`.
- Натив: FanSerials.java (весь класс, 136 строк) и FanSerialsRows.java (239 строк); в комментарии нативного файла прямо указано «online_mod.js fanserials, lines 10789-11327».

### this.search (10841–10864)   [вложена в: fanserials]
- Что делает: запрашивает страницу сериала по kp id.
- Шаги: 1. `select_id = kinopoisk_id`, `select_title = object.search || object.movie.title`. 2. Если id не число — `emptyForQuery`. 3. `url = embed + atob('bWV0Lw==') + select_id` (то есть `<embed>/met/<kp>`). 4. `network.clear()`, `timeout(10000)`, GET через `component.proxyLink(url, prox, prox_enc, 'enc2t')` (`dataType:'text'`, `headers`). 5. Успех — `parse(str)`. 6. Ошибка: если `a.status == 404` и (нет `responseText` или в нём есть `Сериал не найден :(`), либо `a.status == 0` и `a.statusText !== 'timeout'` — `component.emptyForQuery(select_title)`; иначе `component.empty(network.errorDecode(a, c))`.
- Сеть: GET `https|http://malsed.site/met/<kp>`; заголовки Origin, Referer, User-Agent (Android; при прокси — через `param/…`); прокси `fanserials`; из ответа берёт HTML со `window.playerData`.
- Кто вызывает: компонент online_mod (вне диапазона).
- Натив: FanSerials.java `load()` (строки 61–70): `ask(FanSerialsRows.pageUrl("" + kp), true)`; `FanSerialsRows.notFound(code, body)` — условие 404 (строки 45–47); `FanSerialsRows.pageUrl` (строка 49). Условие `a.status == 0 && statusText !== 'timeout'` в нативе: не проверял.

### this.extendChoice (10866), this.reset (10874–10884), this.filter (10893–10900), this.destroy (10906–10909)
- Как у fancdn: `reset` сбрасывает choice, `filter()`, `append(filtred())`, `saveChoice`; `filter` ставит choice и `voice_name`, `reset`, `filter()`, `append(filtred())`, `saveChoice`; `destroy` — `network.clear()`, `extract = null`.

### decode (10911–10942)   [вложена в: fanserials]
- Что делает: раскодирует поле `h` из `videos.php` в ссылку.
- Шаги: 1. Если `h` пусто или не строка — `null`. 2. Заменить `-` на `+`, `_` на `/`; добавить `=` до длины, кратной 4. 3. `atob`. 4. XOR каждого символа с ключом `atob('<строка из кода>')`, ключ повторяется по кругу (ключ не переписываю: «ключ из кода»). 5. Если результат начинается на `http://` или `https://` — вернуть его, иначе `null`. 6. При любой ошибке — `null`.
- Кто вызывает: parseStream (10953).
- Натив: FanSerialsRows.java `decode(String h)` (строка 79).

### parseStream (10949–10982)   [вложена в: fanserials]
- Что делает: из JSON `videos.php` собирает адрес потока и субтитры.
- Шаги: 1. `video = json && json.h && decode(json.h)`. 2. Если есть: `file = component.fixLink(video, url)`; если включён `prox` и не включён `prox_cdn` — заменить `//cdnN.` на `//sN.` в адресе. 3. Если есть `json.cc`: для каждой пары `label → link` с непустой ссылкой — `{label, url: component.processSubs(component.fixLink(link, url))}`. 4. Если файл есть: `element.stream = file`, `element.qualitys = false`, `element.subtitles = subtitles.length ? subtitles : false`, `call(element)`; иначе `error()`.
- Натив: FanSerialsRows.fix (строка 187, fixLink), FanSerialsRows.subtitles (строка 175). Замену `//cdnN.` на `//sN.` при прокси в FanSerialsRows grep-ом не нашёл (поиск по `cdn(` пуст), в нативе, видимо, не сделана.

### getBaseStream (10989–11002)   [вложена в: fanserials]
- Что делает: запрашивает `videos.php` для серии.
- Шаги: 1. Если уже есть `element.stream` — `call(element)`. 2. `url = embed + atob('dmlkZW9zLnBocA==')` (то есть `videos.php`) + `id=<element.media.video_id>`. 3. GET через `proxyLink(url, prox, prox_enc, 'enc2t')`, `timeout(10000)`, `headers`, ответ JSON. 4. Успех — `parseStream(element, call, error, url, json)`; ошибка — `error()`.
- Сеть: GET `{embed}/videos.php?id=<video_id>`; заголовки Origin, Referer, User-Agent; прокси `fanserials`; берёт `h` (закодированная ссылка) и `cc` (субтитры).
- Натив: FanSerials.java `link()` (строки 104–132): `FanSerialsRows.videoUrl(row.url())`, `FanSerialsRows.decode(json.optString("h",""))`, `FanSerialsRows.fix(file, url)`.

### getStream (11009–11039)   [вложена в: fanserials]
- Что делает: после `getBaseStream`, если поток — `.m3u8`, загружает мастер-плейлист и находит качества.
- Шаги: 1. `getBaseStream`. 2. Если уже `element.qualitys`, или `element.parsed`, или ссылка не кончается на `.m3u8` — `call(element)`. 3. GET мастера `component.proxyLink(file, prox_cdn, prox_enc2, 'enc2t')`, `timeout(10000)`, `dataType:'text'`. 4. Успех: `items = extractQuality(str, file)`, оставить `quality > 0`; если есть — `element.stream = items[0].file`, `element.qualitys[label] = file` (первое вхождение для label); `element.parsed = true`; `call(element)`. 5. Ошибка запроса — `call(element)` без качеств. 6. Ошибка `getBaseStream` — `error`.
- Сеть: GET мастер-плейлист m3u8 на CDN; заголовки только через прокси (`prox_enc2`: Origin = embed host, Referer = embed, User-Agent, `Sec-Fetch-Dest=empty`, `Sec-Fetch-Mode=cors`, `Sec-Fetch-Site=same-origin`); без прокси `fanserials_cdn` — без своих заголовков; прокси `fanserials_cdn`.
- Натив: FanSerials.java `link()` — запрос мастера `ask(file, false)` и `FanSerialsRows.variants(...)` (строки 124–129).

### extractQuality (11041–11072)   [вложена в: fanserials]
- Что делает: разбирает HLS-мастер в список вариантов.
- Шаги: 1. `component.parseM3U(str)`, оставить с `item.xstream`. 2. Высоту округлить вверх до стандартного: >1440 и ≤2160 → 2160; >1080 и ≤1440 → 1440; >720 и ≤1080 → 1080; >480 и ≤720 → 720; >360 и ≤480 → 480; >240 и ≤360 → 360. 3. Объект: `label = quality ? quality + 'p' : '360p ~ 1080p'`, `quality`, `bandwidth`, `codecs`, `file = component.fixLink(link, url)` (без proxyStream). 4. Сортировка: по quality по убыванию, затем bandwidth по убыванию, затем label по убыванию. 5. Ошибка — `[]`.
- Натив: FanSerialsRows.variants (строка 206), FanSerialsRows.bandwidth (строка 200).

### parse (11074–11094)   [вложена в: fanserials]
- Что делает: из страницы достаёт `playerData`.
- Шаги: 1. `component.loading(false)`. 2. Убрать `\n`. 3. Регулярка `window\.playerData\s*=\s*(\{.*?\});`. 4. `Lampa.Arrays.decodeJson(find[1], {})` в try. 5. `data = extractData(json)`. 6. Есть данные — `extract = data`, `filter()`, `append(filtred())`. 7. Нет — искать `>Контент недоступен в вашем регионе…<`: найдено — `component.empty(текст)`, иначе `component.emptyForQuery(select_title)`.
- Экран: сообщение о блокировке по региону с сайта дословно.
- Натив: FanSerialsRows.playerData (строка 94), FanSerialsRows.region (строка 104).

### extractData (11096–11127)   [вложена в: fanserials]
- Что делает: из `json.playlist.serial.list` строит `{сезон: {серия: [озвучки]}}`.
- Шаги: 1. Если нет `json.playlist.serial.list` (непустого массива) — `null`. 2. `voices = json.voices || {}`. 3. Номер первого сезона = `json.playlist.current.startSeason || 1`. 4. Для каждого списка эпизодов — следующий сезон (номер строкой). 5. Для каждого эпизода: `spec_ep` (0 по умолчанию); номер = `'sp' + счётчик_спецсерий` для спец, иначе счётчик серий с 1. 6. Если у эпизода есть `voices`: если `episode.num != null` — номер = (`'sp'` для спец) + `episode.num`; для каждой озвучки в `data[s][e]` добавить `{video_id: строка или '', voice_id: строка или '', voice_name: voices[voice_id] || 'voice ' + voice_id, либо ''}`.
- Натив: FanSerialsRows.extract (строка 112).

### filter (11133–11184)   [вложена в: fanserials]
- Что делает: строит фильтр сезонов и озвучек.
- Шаги: 1. `filter_items = {season, season_num, voice, voice_info}`. 2. Номера сезонов из ключей `extract`, без повторов, сортировка числовая. 3. Названия `torrent_serial_season` + ' ' + номер. 4. Если `season[choice.season]` нет — `choice.season = 0`. 5. Для выбранного сезона: по всем сериям и переводам — озвучки без повторов по `voice_id` (`voice` = `voice_name || ''`, `voice_info` = `{id}`). 6. Если `voice[choice.voice]` нет — 0. 7. `voice_name`: как в других. 8. `component.filter(filter_items, choice)`.

### filtred (11191–11224)   [вложена в: fanserials]
- Что делает: для выбранного сезона и озвучки строит строки по сериям: для каждой серии каждый перевод с `voice_id == v_id` даёт `{title: component.formatEpisodeTitle(s_num, e_num), quality: '360p ~ 1080p', info: ' / ' + shortText(voice, 50), season: s_num, episode: e_num, media: translation}`. Номера сезона и серии здесь остаются строками (в других балансерах — числа).
- Натив: FanSerialsRows.rows (строка 146), FanSerialsRows.firstKey (строка 168).

### append (11230–11327)   [вложена в: fanserials]
- Что делает: как fancdn.append, с одним добавлением: в объект плеера кладётся `anime_skip`.
- Шаги по `hover:enter`: 1. Если `element.loading` — выход. 2. `Favorite.add('history', object.movie, 100)` (если есть id). 3. `getStream(element, ok, fail)`. 4. ok: `first = {anime_skip: skipOf(element), url: component.getDefaultQuality(qualitys, stream), quality: component.renameQualityMap(qualitys), subtitles, timeline, title}`; для сериала (и при наличии `Lampa.Platform.version`) плейлист: текущий — `first`, остальные — `{anime_skip: skipOf(elem), url: function(call){…getStream…}, timeline, title}`; `playWithoutPreroll(first, playlist)`; иначе `playWithoutPreroll(first, [first])`; отметка просмотра в `online_view`. 5. fail: `Noty online_mod_nolink`.
- `skipOf(el)` (строка 1699, вне моего диапазона): если нет `el.episode` — `null`; иначе `{season: parseInt(season)||1, special: season===0, episode, shikimori, mal, voice: kodik_voice, alloha: alloha_skips}`. Для fanserials last three поля пустые.
- Плеер: `anime_skip`, `url`, `quality`, `subtitles`, `timeline`, `title`, `playlist`. Заголовков X-DDD-* и voiceoverPath в этом диапазоне нет (они добавляются, судя по названию, в `playWithoutPreroll`, строка 2152, вне диапазона; не читал).
- Хранилище: `online_view`.
- Натив: FanSerials.java: `find` (строка 44, список строк), `link` (104), `qualities` (91), `subtitles` (97); экранной части (хэши, звезда, контекстное меню) у нативной версии нет в FanSerials.java, она в общем Online.java (не читал).

### fanserials.initSettings (11330–11385)
- Что делает: создаёт страницу «FanSerials» и кнопку.
- Шаги: 1. `balanser_name = 'FanSerials'`, `component_name = 'online_mod_fanserials'`. 2. Компонент и кнопка как у zetflix. 3. Только при `show_all`: параметры `online_mod_proxy_fanserials` (trigger, default false, `online_mod_proxy_balanser` + ' FanSerials') и `online_mod_proxy_fanserials_cdn` (trigger, default false, `online_mod_proxy_balanser` + ' FanSerials CDN').
- Хранилище: создаёт `online_mod_proxy_fanserials`, `online_mod_proxy_fanserials_cdn`.

### fanserials.hideSettings (11387–11389) — прячет `[data-component="online_mod_fanserials"]`.

---

## Блоки без функций в моём диапазоне

Строк локализации, CSS и шаблонов в диапазоне 8902–11391 нет. Есть только шесть пар «initSettings/hideSettings» (по одной на балансер, кроме fancdnFillCookie) и эти настройки; список ключей Storage, созданных ими: `online_mod_proxy_zetflix`, `online_mod_proxy_fancdn`, `online_mod_fancdn_name`, `online_mod_fancdn_password`, `online_mod_fancdn_cookie`, `online_mod_fancdn_fill_cookie` (кнопка), `online_mod_proxy_fancdn2`, `online_mod_proxy_fanserials`, `online_mod_proxy_fanserials_cdn`. Ключи строк, на которые ссылаются эти блоки (определены вне диапазона): `online_mod_proxy_balanser`, `online_mod_fancdn_name`, `online_mod_fancdn_password`, `online_mod_fancdn_cookie`, `online_mod_fancdn_fill_cookie`, `online_mod_authorization_required`, `online_mod_nolink`, `settings_cub_not_specified`, `torrent_serial_season`.

## Итого записано функций

zetflix: 12 вложенных + сам + initSettings + hideSettings = 15. fancdn: 17 вложенных + сам + initSettings + hideSettings = 20 (вместе с fancdnFillCookie — 21; `network$1` не функция). fancdn2: 16 вложенных + сам + initSettings + hideSettings = 19. fanserials: 15 вложенных + сам + initSettings + hideSettings = 18. Сумма с fancdnFillCookie: 15 + 21 + 19 + 18 = 73 функции и метода; из них вложенные fancdn2 (кроме `fancdn_api_search` и `search`) описаны одной сводкой, потому что тексты те же, что у fancdn.

## Что не понял или не дочитал

- Я прочитал весь диапазон 8902–11391 целиком, пропусков нет.
- `host` в fanserials (10800) зашифрован `Utils.decodeSecret` с числовым массивом: я не расшифровывал и не открывал `decodeSecret` (строка 2239, вне диапазона), поэтому какой это сайт, не знаю. По `Utils.fanserialsHost()` (строка 2317, вне диапазона) для fancdn, fancdn2 и fancdnFillCookie — тоже не читал тело, поэтому не знаю, что он возвращает.
- Ключ XOR в `decode` (10931) и массив в `decodeSecret` не переписывал по правилу (значения ключей не переписываются).
- В fancdn.getPage (9535–9543) cookie кладётся в `headers.Cookie`, а не в `player_headers.Cookie`; для запроса плеера идут `player_headers`, значит на Android cookie в запрос плеера может не попасть, если `headers` не передаётся. Это то, что видно в коде, причину не знаю.
- Логику `component.*` (proxy, proxyLink, proxyStream, proxyStreamSubs, processSubs, parseM3U, parsePlaylist, fixLink, fixLinkProtocol, formatEpisodeTitle, getLastEpisode, watchView, contextmenu, getDefaultQuality, renameQualityMap) и `playWithoutPreroll` (2152) я не читал: они вне моего диапазона, их поведение здесь только по именам.
- В нативе проверил только grep-ом: zetflix, fancdn, fancdn2 не нашлись. Вход в FanCDN (fancdnFillCookie) не искал по характерным словам `login_name`/`berrors`; выше написано честно.
- FanSerials.java и FanSerialsRows.java я смотрел только по заголовкам методов и нескольким строкам, чтобы сопоставить; построчное совпадение логики не проверял.
- Счёт 73 сделан вручную по спискам оглавления.
