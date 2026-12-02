# Опись online_mod.js, строки 14030–16800: anilibria2, animelib, kodik, alloha

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`. Натив: `/Users/banan/Developer/lampa-native-fork/app/src/local/lampanative`.

Общее для всех четырёх балансеров (повторяется, поэтому описано один раз):
- Каждый балансер — функция `имя(component, _object, config)`; `component` — общий экран онлайна. Из `component` берутся: `proxy(имя)` (адрес прокси для балансера или пусто), `proxyLink(url, prox, prox_enc)` (оборачивает адрес в прокси), `proxyStream`, `containsAnyTitle`, `equalAnyTitle`, `similars`, `loading`, `empty`, `emptyForQuery`, `filter`, `reset`, `saveChoice`, `append`, `start`, `watchView`, `contextmenu`, `getDefaultQuality`, `renameQualityMap`, `formatEpisodeTitle`, `getLastEpisode`, `fixLinkProtocol`, `processSubs`.
- Все четыре метода интерфейса одинаковые: `search`, `extendChoice`, `reset`, `filter`, `destroy`. `extendChoice(saved)` — подмешивает сохранённый выбор в `choice` (Lampa.Arrays.extend). `reset` — сбрасывает `choice` в начальное, перестраивает фильтр и список, сохраняет выбор. `filter(type,a,b)` — пишет `choice[a.stype]=b.index`, перестраивает фильтр и список, сохраняет выбор. `destroy` — `network.clear()`, `extract=null`.
- Общая логика выбора карточки в `search` (anilibria2, animelib, kodik): названия-кандидаты `orig_titles` = alternative_titles.results[].title + original_title + original_name; год `object.search_date`. Шаги: (1) если есть orig_titles — оставить карточки, где `containsAnyTitle` по трём названиям совпал с orig_titles, и считать «уверенно»; (2) если есть select_title (`object.search || object.movie.title`) — сузить по нему так же; (3) если карточек больше одной и есть год — оставить с точным годом, иначе с годом в окне ±1 (больше год-2, меньше год+2); (4) если осталась одна и «уверенно»: проверить год в окне ±1, затем «уверенно» остаётся только если `equalAnyTitle` совпал с orig_titles или select_title; (5) одна и уверенно — открыть; иначе `wait_similars=true`, каждой карточке `is_similars=true`, `component.similars(items)`, `component.loading(false)` (экран выбора из похожих). Если пришло пусто — `component.emptyForQuery(select_title)`.
- Если `this.wait_similars` и в `data[0].is_similars` — поиск пропускается, сразу открывается выбранная карточка.
- Хранилище «просмотрено»: `Lampa.Storage.cache('online_view', 5000, [])`, запись `Lampa.Storage.set('online_view', viewed)` после запуска. Хеши: `Lampa.Utils.hash(...)` из сезона/серии/original_title/orig_title (для сериалов), или original_title+orig_title(+title) для фильма.
- Каждая строка списка: шаблон `Lampa.Template.get('online_mod', element)`, `Lampa.Timeline.render(view)` (полоска просмотра), `Lampa.Timeline.details` в `.online__quality`, звёздочка `torrent-item__viewed`, если хеш в viewed. По `hover:enter`: `Lampa.Favorite.add('history', object.movie, 100)` (если есть id), собрать поток, запустить `playWithoutPreroll(first, playlist)` (определена в строке 2152, чужой диапазон), пометить просмотренным. Нет ссылки — `Lampa.Noty.show(Lampa.Lang.translate('online_mod_nolink'))`.
- В `first` для плеера везде: `url` = `component.getDefaultQuality(качества, файл)`, `quality` = `component.renameQualityMap(качества)`, `timeline`, `title`, плюс `anime_skip: skipOf(element)` у anilibria2 и kodik (skipOf — строка 1699, чужой диапазон), `subtitles` у animelib.
- `component.contextmenu({item, view, element, viewed, hash_file, file(call)})` — контекстное меню строки; `file(call)` отдаёт `{file, quality}` для копирования/внешнего плеера.

## Оглавление

| Имя | Строки |
|---|---|
| anilibria2 (+ вложенные search/display, extendChoice, reset, filter, destroy, getRelease, success, filter, extractItems, filtred, getFile, append) | 14030–14411 |
| anilibria2.initSettings | 14413–14457 |
| anilibria2.hideSettings | 14459–14461 |
| animelib (+ вложенные) | 14463–15026 |
| animelib.initSettings / hideSettings | 15028–15076 |
| kodik (+ вложенные: kodik_api_search, kodik_api_search_parts, mergeParts, search, success, extractData, filter, watchPart, filtred, getStream, extractItems, decode, append) | 15078–16027 |
| kodik.initSettings / hideSettings | 16029–16077 |
| alloha (+ вложенные: alloha_api_search, search, getPage, parse, filter, filtred, probeAudios, getStream, listKey, loadList, loadSubs, bareLabel, voiceoversFor, retarget, switchAudio, subsFor, append) | 16079–16739 |
| addHelperServerParam | 16741–16757 |
| helperSettings, alloha.initSettings, alloha.hideSettings | 16759–16795 |

---

## anilibria2 (строки 14030–14411)   [верхний уровень: function anilibria2(component, _object, config)]

Переменные: `embed = 'https://api.anilibria.app/api/v1/'`, `prox = component.proxy('anilibria2')`, `choice = {season:0, voice:0}`, `filter_items`, `extract`, `select_title`.

### this.search (14047–14154)   [вложена в: anilibria2]
- Что делает: ищет релиз на AniLibria.top по названию, выбирает карточку по общей логике (см. выше) или показывает список похожих.
- Шаги: 1. `select_title = object.search || object.movie.title`. 2. Если `wait_similars` и пришли `data[0].is_similars` — `getRelease(data[0])`. 3. Собрать orig_titles. 4. Запрос. 5. В `display(items)`: у каждого `ru_title=name.main`, `en_title=name.english`, `alt_title=name.alternative`; фильтры как в общей логике, порядок проверки названий — [en, ru, alt]. 6. Уверенно и одна — `getRelease(cards[0])`. 7. Иначе все карточки получают `is_similars=true`, и, если `type.value !== 'MOVIE'`, `episodes_count = episodes_total`; `component.similars(items)`. Пусто — `emptyForQuery`.
- Сеть: GET `https://api.anilibria.app/api/v1/app/search/releases?query=<encodeURIComponent(select_title)>`, таймаут 15 с, `network.silent`, через `component.proxyLink(url, prox)` (прокси только если включён `online_mod_proxy_anilibria2`). Ответ — массив карточек. Ошибка — `component.empty(network.errorDecode(a,c))`.
- Хранилище: нет.
- Экран: список похожих или пусто.
- Плеер: нет.
- Кто вызывает: компонент онлайна при открытии балансера.
- Натив: AniLibriaRows.java (BASE, строка запроса поиска `app/search/releases?query=`, с заменой «+» на «%20»); AniLibria.java.

### this.extendChoice / this.reset / this.filter / this.destroy (14156–14197)   [вложены в: anilibria2]
- Как описано выше. У anilibria2 `choice = {season:0, voice:0}`; в `filter` нет `voice_name`.

### getRelease(json) (14199–14215)   [вложена в: anilibria2]
- Что делает: берёт полную карточку релиза с эпизодами.
- Шаги: 1. GET релиза. 2. Если `json.episodes.length` — проставить `ru_title/en_title/alt_title` из `name`, вызвать `success(json)`; иначе `emptyForQuery`. 3. Независимо от этого: если `is_blocked_by_copyrights` — `Lampa.Noty.show(Lampa.Lang.translate('online_mod_blockedlink_copyright'))`; иначе если `is_blocked_by_geo` — `Noty` с `online_mod_blockedlink`.
- Сеть: GET `https://api.anilibria.app/api/v1/anime/releases/<json.id>`, таймаут 15 с, `network.silent`, через `proxyLink(url, prox)`. Берёт из ответа: `episodes[]`, `name.main/english/alternative`, `is_blocked_by_copyrights`, `is_blocked_by_geo`, `type.value`.
- Натив: AniLibriaRows.java (запрос релиза) — адрес `anime/releases/`.

### success(json) (14217–14222) — `component.loading(false)`, `extract=json`, `filter()`, `append(filtred())`.
### filter() (14228–14234) — `filter_items={season:[],voice:[]}`, `component.filter(filter_items, choice)`. Фильтров нет: сезонов и озвучек у AniLibria нет (одна озвучка).

### extractItems(episode) (14243–14271)
- Что делает: из серии собирает потоки.
- Шаги: добавляет по порядку `hls_1080` → `{label:'1080p', quality:1080, file}`, `hls_720` → 720p, `hls_480` → 480p (только если поле непустое). Порядок от лучшего к худшему.
- Сеть: нет, ссылки берутся как есть (прокси на сам поток НЕ накладывается).
- Натив: AniLibriaRows.java — по слову `hls_1080` не нашлось (grep: не найдено по `hls_1080`); искать по `AniLibriaRows` ручным чтением не стал: не проверено.

### filtred() (14278–14311)
- Что делает: строит список строк.
- Шаги: 1. Если `extract.type.value === 'MOVIE'` и серий ровно 1 — одна строка: `title = ru_title || en_title || select_title`, `orig_title = en_title || ru_title || select_title`, `quality` = label лучшего потока или `'360p ~ 1080p'`, `info:''`, `media:items`. 2. Иначе на каждую серию: `title = component.formatEpisodeTitle(null, episode.ordinal, episode.name)`, `season:1`, `episode: episode.ordinal`, `watch_info:{src:'anilibria2:' + (extract.id || alias || en_title || ru_title || '')}`, `media: items`.

### getFile(element) (14319–14336)
- Берёт `element.media`; `file = items[0].file` (лучшее), `quality = {label: file}` для каждого. Если потоков нет — `file:''`, `quality:false`.

### append(items) (14342–14410)
- Что делает: рисует список серий и запускает воспроизведение.
- Шаги: см. общее. По `hover:enter`: `extra=getFile(element)`; если файл есть: `first = {anime_skip: skipOf(element), url: getDefaultQuality(extra.quality, extra.file), quality: renameQualityMap(extra.quality), timeline, title: element.title}`. Если это сериал (`element.season`) — плейлист из ВСЕХ серий списка, у каждой те же поля сразу с готовым url (потоки уже известны, ничего не догружается). Иначе плейлист из одного. Если в плейлисте больше одной — `first.playlist = playlist`. Вызов `playWithoutPreroll(first, playlist)`.
- Плеер: url, quality (карта label→url), timeline, title, anime_skip, playlist. Субтитров, озвучек нет. Заголовки не добавляются.
- Натив: AniLibria.java.

### anilibria2.initSettings (14413–14457)
- Ничего не делает, если компонент `online_mod_anilibria2` уже есть. Иначе: `Lampa.SettingsApi.addComponent({component:'online_mod_anilibria2', icon: svg #sprite-settings, name:'AniLibria.top'})`; в общий раздел `online_mod` добавляет кнопку `online_mod_anilibria2_settings` (папка с иконкой и названием), по нажатию открывает `Lampa.Settings.create('online_mod_anilibria2', {onBack → Settings.create('online_mod')})`. В компоненте — переключатель `online_mod_proxy_anilibria2` (trigger, по умолчанию false), подпись = `online_mod_proxy_balanser` + ' ' + 'AniLibria.top'.
- Хранилище: ключ `online_mod_proxy_anilibria2` (читается в `component.proxy('anilibria2')`).
### anilibria2.hideSettings (14459–14461) — прячет `[data-component="online_mod_anilibria2"]` в теле настроек.

---

## animelib (строки 14463–15026)   [верхний уровень]

Переменные: `host='https://anilib.me'`, `ref=host+'/'`, `user_agent = Utils.baseUserAgent()`, `embed='https://api2.mangalib.me/api/'`, `prox = component.proxy('animelib')`. Если прокси включён, `prox_enc` = `param/Origin=<host>/param/Referer=<host>//param/User-Agent=<UA>/` (значения закодированы encodeURIComponent; обратите внимание: к Referer дописывается ещё один «/» после закодированного `ref`) — эти «param/…» префиксы передаются в `proxyLink(url, prox, prox_enc)` и задают заголовки Origin/Referer/User-Agent через прокси. Без прокси `prox_enc=''`.
`servers` — три видеосервера: основной `https://video1.anilib.me/.%D0%B0s/` (имя `online_mod_server_main`), резерв 1 `https://video2.anilib.me/.%D0%B0s/`, резерв 2 `https://video3.anilib.me/.%D0%B0s/` (имя = `online_mod_server_reserve` + ' 1' / ' 2'). (В пути «%D0%B0» — кириллическая «а».)
`choice = {season:0, voice:0, voice_name:'', server:0}`.

### this.search (14503–14608)   [вложена в: animelib]
- Что делает: ищет аниме на AnimeLib (anilib.me), выбор карточки по общей логике.
- Шаги: как общая логика; в `display(items)` у каждой: `orig_title=name`, `ru_title=rus_name`, `en_title=eng_name`, `year = parseInt(первые 4 символа releaseDate || '0000')`. Открытие выбранной — `getEpisodes(cards[0])`.
- Сеть: GET `https://api2.mangalib.me/api/anime?fields[]=rate_avg&fields[]=rate&fields[]=releaseDate&q=<encode(select_title)>`, таймаут 15 с, `network.silent`, через `proxyLink(url, prox, prox_enc)`; из ответа берётся `json.data`. Ошибка — `component.empty(...)`.
- Натив: не найдено (grep по `anilib.me`, `mangalib.me`, `rus_name` — ничего).

### extendChoice / reset / filter / destroy (14610–14654)
- Особое: в `filter(type,a,b)` при смене озвучки `choice.voice_name = filter_items.voice[b.index]` (запоминается название озвучки, не только индекс). reset обнуляет `voice_name:''` и `server:0`.

### getEpisodes(json) (14656–14671)
- Шаги: GET список серий, при непустом `episodes.data`: `json.episodes = episodes.data`, затем `getPlayers(json.episodes[0], …)` — подгружает плееры только первой серии; если у первой серии есть `players` — `success(json)`, иначе `emptyForQuery`.
- Сеть: GET `https://api2.mangalib.me/api/episodes?anime_id=<encode(json.slug_url)>`, таймаут 15 с, `silent`, `proxyLink(url, prox, prox_enc)`. Берёт `data[]`.

### getPlayers(episode, callback) (14673–14693)
- Шаги: если у серии уже есть `players` — сразу callback. Иначе GET серии; из `json.data.players` оставляет только те, у которых `p.player === 'Animelib'` (свои плееры, без внешних); пишет в `episode.players`; вызывает callback и при успехе, и при ошибке.
- Сеть: GET `https://api2.mangalib.me/api/episodes/<episode.id>`, таймаут 15 с, `silent`, `proxyLink(url, prox, prox_enc)`.

### success(json) (14695–14701)
- `component.loading(false)`, `extract=json`; `extract.is_film = серий ровно 1 и type.label ∈ ['Фильм','Неизвестный']`; `filter()`; `append(filtred())`.

### filter() (14707–14742)
- `filter_items = {season:[], voice:[], voice_info:[], server:[имена серверов]}`. Если не фильм: по всем сериям собирает уникальные команды озвучки `p.team` (по id) → `voice` (имя), `voice_info` (объект). Если `choice.voice` вне диапазона — 0. Если есть `choice.voice_name` — находит его индекс в списке и выставляет `choice.voice`, иначе 0. `component.filter(filter_items, choice)`. Фильтр по серверу отдаётся наружу, т.е. сервер выбирается из меню фильтра.

### extractItems(player) (14750–14776)
- Что делает: из плеера собирает качества.
- Шаги: сервер = `servers[choice.server] || servers[0]`; из `player.video.quality[]` для каждого `q`: `label = q.quality ? q.quality+'p' : '360p ~ 1080p'`, `quality=q.quality`, `file = q.href ? proxyLink(server.url + q.href, prox, prox_enc) : ''`. Сортировка: по `quality` убыванию, затем по label убыванию. При ошибке — `[]`.
- Т.е. поток тянется через прокси с заголовками Origin/Referer/UA (если прокси включён).

### extractSubs(player) (14778–14795)
- Из `player.subtitles[]`: `{label: item.format || item.filename || '', url: component.processSubs(item.src || '')}`; если пусто — `false`.

### filtred() (14802–14860)
- Фильм: на каждый плеер каждой серии строка: `title = имя озвучки || ru_title || en_title || orig_title || select_title`, `quality`= label лучшего потока или `'???'`, `info=' / ' + имя сервера`, `media:{episode, player, voice_id}`.
- Сериал: `voice_id` = id выбранной озвучки; на каждую серию выбирается плеер с командой `voice_id`, а если такой нет — первый; `title = component.formatEpisodeTitle(null, episode.item_number, episode.name)`, `info = ' / <озвучка> / <сервер>'`, `season:1`, `episode:item_number`, `watch_info:{src:'animelib:' + (extract.id || slug_url || slug || orig_title || en_title || '')}`, `media:{episode, player, voice_id}`.

### getStream(element, call, error) (14867–14923)
- Что делает: лениво догружает плееры серии и считает ссылку.
- Шаги: 1. Если у элемента уже есть `stream` — `call`. 2. `getPlayers(episode, …)` (подгрузка списка плееров). 3. Если у элемента нет плеера — выбрать по `voice_id` или первый. 4. `extractItems(player)`; `file=items[0].file`, `quality={label:file}`. 5. Если плеера раньше не было, но теперь найден: обновить `element.quality`, `element.info`, перерисовать кусок `.online__quality` у шаблона строки (с `Timeline.details`). 6. Если файл есть: `element.stream=file`, `element.qualitys=quality`, `element.subtitles=extractSubs(player)`, `call(element)`; иначе `error()`.

### append(items) (14929–15025)
- Шаги: для сериала проставляет `translate_episode_end = getLastEpisode(items)`, `translate_voice = filter_items.voice[choice.voice]`. `hash_file` для сериала включает ещё название озвучки. `element.template = item` (чтобы getStream мог обновить подпись). По `hover:enter`: если `element.loading` — выход; `element.loading=true`; `getStream`; затем `first = {url: getDefaultQuality(qualitys, stream), quality: renameQualityMap(qualitys), subtitles: element.subtitles, timeline, title: сериал ? element.title : select_title + (title==select_title ? '' : ' / '+title)}`. Если сериал и `Lampa.Platform.version` (новая версия Lampa) — плейлист: текущая серия = `first`, остальные — «ячейки» `{url: function(call){ getStream(elem, …) → заполняет cell.url, cell.quality, cell.subtitles, call() ; при ошибке cell.url='' }, timeline, title}`, т.е. ссылка догружается лениво, когда плеер дойдёт до серии. Иначе `playWithoutPreroll(first,[first])`. Ошибка потока — `Noty online_mod_nolink`.
- Плеер: url, quality (карта), subtitles (массив {label,url} или false), timeline, title, playlist с ленивыми url. Анти-skip нет.
- Контекстное меню: `file(call)` → через getStream → `{file: stream, quality: qualitys}`.
- Натив: не найдено.

### animelib.initSettings (15028–15072) / hideSettings (15074–15076)
- Как у anilibria2: компонент `online_mod_animelib`, имя `AnimeLib`, кнопка `online_mod_animelib_settings`, переключатель `online_mod_proxy_animelib` (trigger, false). hideSettings прячет `[data-component="online_mod_animelib"]`.

---

## kodik (строки 15078–16027)   [верхний уровень: function kodik(component, _object, config)]

Переменные: `prefer_http = Lampa.Storage.field('online_mod_prefer_http') === true`, `prefer_mp4=false` (нигде не используется, строка `if (prefer_mp4) ;` пустая), `kodik_id_nets` (список Reguest для параллельных запросов частей), `kodik_destroyed`, `kodik_merged`, `prox = component.proxy('kodik')`, `token = Utils.decodeSecret([...], atob(...))` — ключ из кода (токен API Kodik, расшифровывается при создании балансера), `embed = 'https://kodik-api.com/search'`, `last_player`, `last_info` (кэш последнего загруженного JS плеера и адреса POST), `choice = {season:0, voice:0, voice_name:''}`.

### kodik_api_search(api, callback, error) (15100–15108)   [вложена в: kodik]
- Что делает: один запрос к поиску Kodik.
- Шаги: `network.clear()`, таймаут 15 с, `network.native(proxyLink(embed + api, prox), …)`; успех — `callback(json)`, ошибка — `error(network.errorDecode(a,c))`.
- Сеть: GET `https://kodik-api.com/search` + строка параметров, начинающаяся с `?token=<ключ из кода>`; через прокси, если включён `online_mod_proxy_kodik`. Параметры по именам: token, limit, with_episodes, translation_type, title, shikimori_id, worldart_link, kinopoisk_id, imdb_id, id.
- Натив: KodikRows.java (API, base(), byIdUrl, byImdbUrl, byTitleUrl, byTitlePartUrl, detailUrl); Kodik.java (token()).

### kodik_api_search_parts(ids, callback) (15114–15171)   [вложена в: kodik]
- Что делает: параллельно запрашивает несколько частей франшизы по shikimori_id (для «Порядка просмотра» от плагина YummyAnime).
- Шаги: 1. `parts` — по элементу `{id, results:[]}` на id. 2. Общий таймер 15 с (`setTimeout(done, 15000)`) — по нему callback вызывается в любом случае. 3. `tick()` запускает до 4 запросов одновременно (`active < 4`). 4. На каждый id: параметры `token`, `limit=100`, `with_episodes=true`, `shikimori_id=<id>`; если id пустой — пропуск. 5. Каждый запрос — отдельный `new Lampa.Reguest()` (кладётся в `kodik_id_nets`, чтобы destroy мог отменить), таймаут 15 с, `native`, через `proxyLink(embed+params, prox)`. 6. Успех — `parts[i] = {id, results: json.results || []}`; ошибка — `results: []`. 7. Когда ничего не активно и все пройдены — `done()` (один раз, `closed`).
- Натив: KodikRows.java detailUrl (адрес запроса по id); параллельный обход не искал. По слову `yani` в нативе не искал — не проверено.

### mergeParts(parts, preselect_index, preselect_id) (15179–15297)   [вложена в: kodik]
- Что делает: склеивает все части франшизы в один список сезонов: у Kodik каждый сезон и OVA — отдельный тайтл, поэтому сезоны перенумеровываются по порядку просмотра.
- Шаги: 1. По каждой части: пропустить пустую, без id или уже виденный id. 2. Объединить ключи сезонов (`c.seasons`) всех строк части, оставляя только те, где есть эпизоды; отсортировать числом. 3. `starts[part_index] = seasons.length + 1`. 4. Нет ключей — «один видеоролик» (OVA/фильм): сезон `{id, title, single:true}` с одним эпизодом `1: c.link`. 5. Иначе на каждый ключ — новый сезон `{id: seasons.length+1, title: title + (ключей >1 ? ' / '+k : '')}`; при нескольких ключах добавляется `kodik_key=k` (нулевой — спешлы; одинокий «0» — сам сериал). 6. Каждую строку с `link` копируют с `seasons` переименованными в новые id. 7. Выбрасывают сезоны, которых нет ни в одной строке. 8. Выбор стартового сезона: `wanted` = сезон части `preselect_id`; если части нет в Kodik — следующая по порядку, затем предыдущая (спешл обычно лежит нулевой серией следующей части). 9. `extract={items, seasons}`, `kodik_merged=true`, `choice` обнуляется (season индекс = wanted), `filter()`, `append(filtred())`; возвращает true. Нет сезонов — false.
- Натив: не найдено (grep по `yani`/`merge` не делал; по выдаче KodikRows.java функции merge нет — не найдено).

### this.search (15304–15541)   [вложена в: kodik]
- Что делает: ищет в Kodik по id (kinopoisk/imdb), потом по самому длинному слову названия, потом по названию; для аниме с «Порядком просмотра» (YummyAnime) — по всем частям сразу.
- Шаги: 1. Если `wait_similars` и `data[0].is_similars` — `success(data[0])`. 2. `display(results, empty)`: группирует результаты по ключу `sm_<shikimori_id>` / `wa_<worldart_link>` / `kp_<kinopoisk_id>` / `im_<imdb_id>` / `k_<id>` + `title` (один тайтл — один элемент; отсюда карточки `{title, orig_title=title_orig, other_title, year, kinopoisk_id, imdb_id, episodes_count, media:первый}`). 3. Если нет `object.clarification` и есть `imdb_id` или kp — оставить совпавшие по id, `is_sure=true`, `is_imdb=true`. 4. Фильтр по orig_titles, затем по select_title (порядок названий [orig, title, other]); если после этого «не уверен» (`!is_sure`) — карточек нет вовсе (в отличие от anilibria2/animelib список всех не показывается). 5. Год: точный, иначе ±1. 6. Проверка «одна карточка и не imdb» — год ±1 и `equalAnyTitle`. 7. Одна и уверенно — `success(cards[0])`; иначе есть что показать — список похожих (`is_similars=true`); иначе `empty()`.
- Цепочка поиска `kodik_search_usual`: 1) `kodik_search_by_id`; 2) если пусто — `kodik_search_by_title_part`; 3) если пусто — `kodik_search_by_title`; 4) иначе `component.emptyForQuery(select_title)`. Ошибки — `component.empty`.
  - `kodik_search_by_title`: параметры `token`, `limit=100`, `translation_type=voice`, `title=<encode(select_title)>`.
  - `kodik_search_by_title_part`: `token`, `limit=100`, `translation_type=voice`, `title=<самое длинное слово из component.cleanTitle(select_title), где «—», «-», «+» и пробелы схлопнуты>`; если самое длинное слово равно всему названию — запрос не делается (`callback({})`).
  - `kodik_search_by_id`: только если нет `object.clarification` и есть kp или imdb. Параметры `token`, `limit=100`, `kinopoisk_id=<kp>` (приоритет) или `imdb_id=<imdb>`; если по kp пусто и есть imdb — повторный запрос по imdb; иначе `callback({})`.
- Ветка YummyAnime: `yani_ids = !object.clarification && object.movie.yani_order_urls?.length && window.YummyAnime && window.YummyAnime.shikimoriIds`. `part = +object.movie.yani_part_index`, `single_id = +object.movie.yani_only_shikimori`.
  - Если `part >= 0 && single_id` (выбрали конкретную часть из «Порядка просмотра»): `kodik_api_search_parts([single_id])`; есть результат — `success({media: rows[0]})`; нет — спешл внутри сезона: если нет yani_ids — запасной поиск по названию (`titleFallback`: `kodik_search_by_title` → `display` → `emptyForQuery`); иначе взять `YummyAnime.shikimoriIds(object.movie, ids → …)`, запросить все части и открыть первую непустую после `part`, потом первую непустую до него, иначе `titleFallback`.
  - Иначе если `yani_ids`: `shikimoriIds` → ids; пусто → обычный поиск; иначе `kodik_api_search_parts(ids)` → `mergeParts(parts, +yani_part_index, +yani_only_shikimori || +(yani_shikimori||[])[0] || 0)`; не получилось — обычный поиск; получилось — `component.loading(false)`.
  - Иначе `kodik_search_usual()`.
- Хранилище: нет (читает поля карточки `yani_*` от внешнего плагина).
- Натив: KodikRows.java `pick` (выбор), `byIdUrl`, `byImdbUrl`, `byTitleUrl`, `byTitlePartUrl`, `longestWord`, `candidates`; Kodik.java `find`. Ветка YummyAnime/yani — не найдено (не искал по слову, помечаю «не проверено»).

### this.extendChoice / this.reset / this.filter (15543–15577) — как в общем; `filter` при смене озвучки запоминает `choice.voice_name`.
### this.destroy (15583–15591) — `network.clear()`, `kodik_destroyed=true`, все `kodik_id_nets[i].clear()`, список пуст, `extract=null`.

### success(json) (15593–15611)   [вложена в: kodik]
- Что делает: берёт полный список серий выбранного тайтла.
- Шаги: 1. `media = json.media`. 2. Параметры: `token`, `limit=100`, `with_episodes=true`, и ровно один идентификатор по приоритету: `shikimori_id`, `worldart_link`, `kinopoisk_id`, `imdb_id`, `id`; нет ни одного — `emptyForQuery`. 3. `kodik_api_search` → `component.loading(false)`; оставляет результаты, у которых `title === media.title`; `extractData(...)`, `filter()`, `append(filtred())`.
- Натив: KodikRows.java `detailUrl`, `ofTitle`.

### extractData(items) (15618–15650)
- Собирает уникальные сезоны из `c.seasons` (id, title = «torrent_serial_season» + ' ' + id + (' - ' + название сезона, если есть)), сортирует по id числом, `kodik_merged=false`, `extract={items, seasons}`.
- Натив: KodikRows.java `seasonIds`.

### filter() (15656–15702)
- `filter_items = {season: [названия], voice:[], voice_info:[], voice_note:[]}`. Если `choice.season` вне диапазона — 0. Для выбранного сезона: собирает уникальные озвучки `c.translation` (по id) и для каждой — набор серий в сезоне (строки повторяют серии на каждое качество). `voice_note` = `episodeRanges(номера серий)` для каждой озвучки (строка вида «1-5,7-10 эп.», ключ `online_mod_episodes_short`) — показывается рядом с озвучкой в фильтре. Выбор озвучки по `voice_name` как в общем. `component.filter(...)`.

### watchPart(season_id, ex) (15710–15714)
- Для `watch.stacked`: где объединённый сезон стоит среди ТВ-частей франшизы: `watch.kodikPart(ex.seasons, ex.items, (watch.altOf(object.movie)||{}).ys || 0, season_id)`; без `ex` — `{index:-2, bounds:[0], first:0}`. Объект `watch` определён вне моего диапазона.

### filtred() (15719–15772)
- Сериал (есть сезоны): выбирает `translation` — первую строку с этим сезоном и озвучкой (`translation.id == voice_id`); для каждой серии `episodes[episode_id]=link` строка: `title = component.formatEpisodeTitle(kodik_merged ? null : season_id, episode_id)`, `orig_title = translation.title_orig || title || select_title`, `quality = translation.quality || '360p ~ 1080p'`, `info=' / ' + озвучка`, `season:''+season_id`, `episode: parseInt(episode_id)`, `shikimori`, `kodik_voice = имя озвучки`, `watch_info`: при слиянии `{src:'shiki:<id>', part: функция с кэшем (memo по watch.altOf)}`, иначе `{src:'shiki:<id>'}` если id есть, иначе null; `link`. Фильм: на каждую строку без `seasons` — `title = translation.title || select_title`, `quality = c.quality || '360p ~ 1080p'`, `link`.
- Натив: KodikRows.java `rows`, `idsOf` (shikimori для скипов), константа ALL_QUALITIES.

### getStream(element, call, error) (15779–15877)   [вложена в: kodik]
- Что делает: из ссылки плеера Kodik получает прямые ссылки на видео.
- Шаги: 1. Есть `element.stream` — `call`. Нет `link` — `error`. 2. `link_origin` = хост из `element.link` (`^((https?:)?//[^/]+)/.*$`), если не разобрался — `//kodikplayer.com`; `fixLinkProtocol(..., false)`. 3. GET страницу плеера (`element.link`), таймаут 10 с, `dataType:'text'`, через `proxyLink(url, prox)`. 4. Из текста (без переводов строк) вытащить: `urlParams = '…'` (JSON), `videoInfo|vInfo.type`, `.hash`, `.id`, и `<script src="/assets/js/app.player_single…">`. 5. Если всё есть: `postdata = d=<json.d>&d_sign=&pd=&pd_sign=&ref=&ref_sign=&bad_user=true&cdn_is_working=true&type=<type>&hash=<hash>&id=<id>&info=%7B%7D`. 6. Если `player_url = link_origin + путь скрипта` отличается от `last_player` — GET этот JS (таймаут 10 с, dataType text), найти `$.ajax({type:"POST", url: atob("…")` → декодировать base64 → путь; если он начинается с «/», то `last_info = link_origin + путь`, `last_player = player_url`; иначе `error`. Если тот же — сразу `getLinks`. 7. `getLinks`: POST `last_info` с `postdata`, таймаут 10 с, через `proxyLink`; из ответа берёт `json.links`; `extractItems(links)`; `file = items[0].file`, `quality = {label: file}`; успех — `element.stream`, `element.qualitys`, `call(element)`; иначе `error()`.
- Сеть: GET страницы плеера (на kodikplayer.com или том хосте, что в ссылке), GET `app.player_single….js`, POST на путь из JS (тело x-www-form-urlencoded как выше). Заголовков не добавляет. Ключей нет.
- Натив: KodikRows.java `origin`, `page` (регэкспы PARAMS/TYPE/HASH/ID/PLAYER/POST_URL), `linksPath`, `qualities`, post-тело в строках ~354; Kodik.java `link`.

### extractItems(playlists) (15879–15905)
- Что делает: `playlists` — объект «качество → [ {src} ]». Для каждого ключа: `quality = parseInt(key)`, `link = decode(src)`, `fixLinkProtocol(link, prefer_http, true)`, `{label: quality ? quality+'p' : '360p ~ 1080p', quality, file: component.proxyStream(link, 'kodik')}`. Сортировка по качеству убыванию, затем по label.
- Плеер: ссылки идут через `component.proxyStream(link, 'kodik')` (прокси потока для балансера kodik).
- Натив: KodikRows.java `qualities`, `hls`.

### decode(str) (15907–15916)
- Если строка начинается с `http` или `//` — отдаёт как есть. Иначе: каждую латинскую букву сдвигает на +18 (по кругу в пределах регистра, т.е. ROT18 — обратный сдвиг ROT-кода Kodik), затем `atob`. При ошибке — `''`.
- Натив: KodikRows.java `decode`.

### append(items) (15922–16026)   [вложена в: kodik]
- Шаги: общее, плюс: для сериала `translate_episode_end`, `translate_voice`; `hash` для сериала НЕ включает orig_title озвучки, `hash_file` включает название озвучки. По `hover:enter`: `element.loading`, `Lampa.Loading.start(cb)` — спиннер с отменой (отмена: `cancelled=true`, `Loading.stop()`); `getStream`; после — `Loading.stop()`; если `cancelled` — выход; `first = {anime_skip: skipOf(element), url: getDefaultQuality(qualitys, stream), quality: renameQualityMap(qualitys), timeline, title: сериал ? element.title : select_title + (title==select_title ? '' : ' / '+title)}`. Если сериал и `Lampa.Platform.version`: плейлист — текущая `first`, остальные «ячейки» `{anime_skip: skipOf(elem), url: function(call){getStream(elem,…) → cell.url, cell.quality, call(); ошибка → cell.url=''}, timeline, title}` — ленивые; иначе `playWithoutPreroll(first,[first])`. Ошибка — `Loading.stop()` и, если не `cancelled`, `Noty online_mod_nolink`.
- Плеер: url, quality (карта), timeline, title, `anime_skip` {season, special, episode, shikimori, mal, voice=kodik_voice, alloha=''}; субтитров и озвучек нет.
- Натив: Kodik.java `link`, `qualities`; OnlineSkips.java (шаг X-DDD-Segments для Kodik: `kodik_voice` → таймкоды YummyAnime).

### kodik.initSettings (16029–16073) / hideSettings (16075–16077)
- Как anilibria2: компонент `online_mod_kodik`, имя `Kodik`, кнопка `online_mod_kodik_settings`, переключатель `online_mod_proxy_kodik` (trigger, false). Хранилище: этот ключ + (читается в kodik) `online_mod_prefer_http` (настройка вне диапазона).

---

## alloha (строки 16079–16739)   [верхний уровень: function alloha(component, _object, config)]

Особенность Alloha: сам балансер НЕ ходит на видео. Ходит в `onomovie.ru` за адресом iframe, а всё остальное (список файлов, потоки, качества, субтитры, звуковые дорожки, отметки пропуска) берёт у «сервера-помощника» (helper server): `server = Utils.helperServer()` — адрес из `Lampa.Storage.get('online_mod_alloha_server', '')`: обрезаются пробелы с краёв и хвостовые «/», если нет `http(s)://` — дописывается `https://`. В наше приложение этот сервер встроен: PlayProxy/AllohaRoute обслуживают те же пути на адресе самого приложения (см. «Натив»).
Переменные: `choice = {season:0, voice:0, voice_name:'', audio:0, audio_name:''}`; `extract = {iframe, pl, audios:{}, subs:{}, tracks:{}}` — `pl` = fileList плеера, `audios[voiceId]` = список дорожек озвучки (массив / 'pending'), `subs[id]` и `tracks[id]` = списки субтитров и дорожек по `media.id` (на эпизод).

### alloha_api_search(api, callback, error) (16094–16105)   [вложена в: alloha]
- Что делает: спрашивает у onomovie список плееров по id и берёт ссылку Alloha-iframe.
- Шаги: `network.clear()`, таймаут 10 с, GET; из `json.data[]` берётся первый, у кого `type === 'Alloha'` и есть `iframeUrl`; `callback(iframeUrl)` (или undefined).
- Сеть: GET `https://onomovie.ru/api/players?<api>`, где `<api>` = `kinopoisk=<kp>` или `imdb=<imdb>`. Без прокси, без заголовков, `network.native`.
- Натив: Turbo.java тоже держит `https://onomovie.ru/api/players?` (API); для Alloha — Alloha.java (константа PARENT `https://onomovie.ru`, метод `find`, строка ~198–275).

### this.search(_object, kinopoisk_id) (16113–16130)   [вложена в: alloha]
- Шаги: 1. `select_title = object.search || object.movie.title`. 2. Нет `server` — `component.empty(Lang 'online_mod_alloha_no_server')` («Укажите адрес сервера Alloha в настройках»). 3. `kp = parseInt(kinopoisk_id) || 0`, `imdb = object.movie.imdb_id || ''`; нет обоих — `emptyForQuery`. 4. Поиск по `kinopoisk=<kp>` (если kp есть), иначе по `imdb=`. 5. Нашёлся iframe — `getPage(iframe)`. 6. Не нашёлся, и есть и kp, и imdb, и они не равны — второй поиск по `imdb=`; не нашёлся — `emptyForQuery`. Ошибки — `component.empty`.
- Поиск по названию НЕ делается, только по id.

### getPage(iframe) (16133–16160)   [вложена в: alloha]
- Что делает: просит у помощника список файлов плеера.
- Шаги: GET `<server>/tracks?url=<encode(iframe)>`, таймаут 20 с, `dataType:'text'`; ответ — JSON-строка (разбирается в try). `extract = {iframe, pl: (pl && pl.all) ? pl : {}, audios:{}, subs:{}, tracks:{}}`. Если `pl.all` непустой — `component.loading(false)`, `filter()`, `append(filtred())`, `probeAudios()`; иначе `emptyForQuery`. Ошибка — `component.empty(errorDecode)`.
- Комментарий в коде: помощник сам скачивает страницу плеера (нужен Referer) и отдаёт её `fileList` как JSON. Форма `pl`: `{type:'serial'|…, all: {сезон: {серия: {id_озвучки: {translation, id_translation, id, id_file, quality, uhd, directors_cut}}}}}` (для фильма — `all[тип][озвучка][качество]`).
- Натив: Alloha.java `find`/`resolve` (читание fileList страницы плеера внутри приложения).

### this.extendChoice / this.reset / this.filter / this.destroy (16162–16215)
- `reset` обнуляет и `audio`, `audio_name`, и после `append` вызывает `probeAudios()`.
- `filter(type,a,b)`: `choice[a.stype]=b.index`; при смене озвучки (`voice`): `voice_name` = её имя, `audio=0`, `audio_name=''` («новая озвучка просит свою дорожку заново»); при смене `audio`: `audio_name = filter_items.audio[b.index]`. Потом reset, filter, append, `probeAudios()`, `saveChoice`.

### parse(str, url) (16217–16236)   [вложена в: alloha]
- Старый путь: из HTML страницы вытаскивает `fileList = JSON.parse('{…}')` регэкспом ` fileList = JSON\.parse\('(\{.*\})'\);`, раскодирует `Lampa.Arrays.decodeJson`, кладёт в `extract` и строит список. В моём диапазоне НЕ вызывается (getPage его заменил); оставлена как мёртвый код — не проверял вызовы по всему файлу сверх alloha.

### filter() (16242–16325)
- Что делает: строит выпадающие списки сезона, озвучки и дорожки.
- Шаги: 1. `filter_items = {season, season_num, voice, voice_info, voice_note}`. 2. Если `pl.type === 'serial'` — номера сезонов из ключей `pl.all`, по возрастанию; название сезона = «torrent_serial_season» + ' ' + номер. Если `choice.season` вне диапазона — 0. 3. Для выбранного сезона по всем сериям: уникальные озвучки (по id; имя = `translation`, `voice_info = {id}`), для каждой озвучки собираются номера серий и признак `uhd` (если хоть в одной серии `uhd`). 4. `voice_note[i]` = `['4K' если есть uhd, episodeRanges(серии)]` без пустых, через «, » (например «4K, 1-8 эп.»). 5. Если `choice.voice` вне диапазона — 0; восстановление по `voice_name`. 6. Строка «Дорожка» (`filter_items.audio`): берётся `extract.audios[id_выбранной_озвучки]`; если это массив длиннее 1 — названия дорожек (`label`), иначе список пуст (строка не показывается). Если `choice.audio` вне диапазона — 0. Если есть `choice.audio_name` — ищется точное имя; если нет, то по `bareLabel` (имя без числа в конце); не нашлось — 0. 7. `component.filter(filter_items, choice)`.

### filtred() (16332–16388)
- Сериал: если выбраны сезон и озвучка, на каждую серию, где есть эта озвучка (`translations[v_id]`), строка: `title = formatEpisodeTitle(s_num, e_num)`; `quality = (uhd ? '360p ~ 2160p' : '360p ~ 1080p') + (media.quality ? ' / ' + media.quality : '')`; `info = ' / ' + Lampa.Utils.shortText(озвучка, 50)`; `season: s_num`, `episode: e_num`, `media`; `quality_base` = адрес iframe без параметров `translation|season|episode|audio`; `quality_tid = media.id_translation`; `quality_uhd = !!media.uhd`; `alloha_skips = <server>/skips?url=<encode(quality_base-вид адреса + '&translation=<id_translation>&season=<s>&episode=<e>')>`; `audio` = выбранная дорожка (`filter_items.audio[choice.audio]`), а если строки «Дорожка» нет — запомненное `choice.audio_name` или undefined. Комментарии: помощник выбирает дорожку по метке, т.к. Alloha перенумеровывает дорожки между сериями; есть ли дорожка у серии, известно только при воспроизведении.
- Фильм: для каждого `type → translation → quality`: `title = (media.translation || select_title) + (directors_cut ? Lang 'online_mod_directors_cut' : '')`, `quality` как выше, `info:''`, `media`.
- Натив: Alloha.java `find` (строит строки Online.Row), AllohaVoices.java.

### probeAudios() (16391–16440)   [вложена в: alloha]
- Что делает: один раз на озвучку спрашивает у помощника список звуковых дорожек файла и, если их больше одной, показывает строку «Дорожка».
- Шаги: 1. Выход, если `component.watch_probe` («По сериям» обходит все озвучки, запросов дорожек не нужно), если не сериал, если озвучка не выбрана, если `extract.audios[v_id]` уже есть (даже 'pending'). 2. Взять первую серию выбранного сезона, где есть эта озвучка; если у `media.id_file != null` (отдельный файл озвучки уже известен) — выход. 3. `extract.audios[v_id]='pending'`. 4. Адрес: iframe без `translation|season|episode|audio` + `&translation=<id_translation>` (+ `&season=<сезон>&episode=<первая серия>`, если сезон не пуст). 5. GET `<server>/audios?url=<encode(url)>`, таймаут 20 с, `dataType:'text'`. 6. Ответ (JSON-массив); отбрасываются без `label`; сортировка — дорожка с `default` первой. 7. `extract.audios[v_id]=arr`; если дорожек больше одной и пользователь не сменил сезон/озвучку — `filter()`, и если `choice.audio` не 0 — перестроить список (`append(filtred())`; фокус теряется, поэтому только при запомненной другой дорожке). При ошибке — `audios[v_id]=[]`. Устаревшие ответы (extract сменился) игнорируются.
- Сеть: GET `<server>/audios?url=…` (хелпер-маршрут).
- Натив: Alloha.java qualitiesOf/«audio» (проверено только по строке `private static Map<String,String> qualitiesOf(Info, String audio)`); отдельный /audios-маршрут в нативе не найден.

### getStream(element, call, error) (16447–16476)   [вложена в: alloha]
- Что делает: формирует ссылку на поток и узнаёт доступные качества.
- Шаги: 1. Есть `element.stream` — `call`. Нет `media` или `extract.iframe` — `error`. 2. `url` = iframe без `translation|season|episode|audio` + `&translation=<media.id_translation>`; для сериала `&season=<s>&episode=<e>`; если `element.audio != null` — `&audio=<encode(element.audio)>`. 3. `element.stream = <server>/stream.m3u8?url=<encode(url)>`; `element.sub_url = url`; `element.subtitles=false`. 4. GET `<server>/qualities?url=<encode(url)>`, таймаут 40 с, `dataType:'text'`. 5. Ответ — объект «метка качества → ссылка» (разбирается из JSON-строки); `element.qualitys = map` или `false`, если пусто. 6. Если у файла нет 4K (`!element.media.uhd`) — из карты удаляются `2160p` и `1440p`. 7. `call(element)`; при ошибке запроса качеств — `qualitys=false`, `call(element)` (воспроизведение пойдёт по основной ссылке без списка).
- Сеть: GET `<server>/qualities?url=…` (помощник возвращает по каждому качеству ссылку вида `<server>/play.m3u8?q=<высота>&url=…`, это видно из `retarget`, который разбирает `[?&]q=(\d+)`); основной поток — `<server>/stream.m3u8?url=…` (для плеера, не запрашивается сразу).
- Натив: Alloha.java `link` (~276), `qualities` (~312); `PlayProxy` обслуживает потоки.

### listKey(element) (16480) — ключ списков: `element.media.id` (или null).

### loadList(path, store, element, done) (16484–16505)
- Что делает: один раз на эпизод запрашивает у помощника список (субтитры или дорожки) и сохраняет в `extract[store][ключ]`.
- Шаги: выход (`done()`), если нет `element.sub_url`, нет `extract`/`extract[store]` или список для этого ключа уже массив. GET `<server><path>?url=<encode(element.sub_url)>`, таймаут 15 с, `dataType:'text'`; ответ — JSON-массив; сохраняются элементы с `label`; ошибка — не запоминается («чтобы кулдаун на эпизоде не стоил озвучке её списка») и `done()`.
- Сеть: GET `<server>/subs?url=…` или `<server>/audios?url=…` (хелпер-маршруты).

### loadSubs(element, done) (16507–16511) — по очереди: `loadList('/subs','subs',…)`, затем `loadList('/audios','tracks',…)`, затем `done`. Комментарий: второй вызов использует эпизод, уже разобранный первым, поэтому не стоит лишнего `/bnsi` (внутренний запрос помощника к Alloha).

### bareLabel(s) (16513–16515) — убирает число в конце метки: `replace(/\s+\d+$/, '')` («(English) 9» → «(English)»).
- Натив: AllohaVoices.java (комментарий: «alloha-sign.mjs bareLabel»).

### voiceoversFor(element, data, items) (16518–16549)   [вложена в: alloha]
- Что делает: строит для плеера список озвучек-дорожек эпизода (меню звуковых дорожек).
- Шаги: 1. Берёт `extract.tracks[listKey(element)]`; если нет `sub_url`, не массив или меньше 2 дорожек — возвращает undefined (меню не нужно). 2. Текущая дорожка `cur`: та, чья `bareLabel` совпала с `element.audio`; если нет — помеченная `default`. 3. Для каждой дорожки объект `{name: label, selected: i==cur}` и свойство `enabled` (defineProperty): getter — `i == cur`; setter — если `v` ложно или это уже текущая, ничего, иначе `cur=i` и `switchAudio(element, data, items, label)`. Комментарий: меню плеера ставит `enabled=false` всем и `true` выбранной, поэтому обработчик onSelect не нужен (он бы подменил меню).
- Плеер: массив `voiceovers: [{name, selected, enabled(get/set)}]` в `first` / `cell`.
- Натив: AllohaVoices.java (список озвучек для /voiceovers), Alloha.java `voiceoverPath` (~360).

### retarget(e, data, label, now) (16553–16572)
- Что делает: переключает эпизод и его меню качеств на другую дорожку.
- Шаги: 1. `src = e.sub_url` без `&audio=…` + `&audio=<encode(label)>`. 2. `hit = {name:'', url: <server>/stream.m3u8?url=<encode(src)>}`. 3. Для каждой ссылки в `data.quality`: достаёт `q=<число>`; нет — пропуск; иначе новая ссылка `<server>/play.m3u8?q=<число>&url=<encode(src)>`; если старая == `now` (играющая сейчас) или, при ещё не найденном имени, == `data.url`, то `hit = {name:ключ, url:новая}`; в любом случае `data.quality[k] = новая`. 4. `data.url = hit.url`, `e.audio=label`, `e.sub_url=src`, `e.stream=null`. Возвращает `hit`.

### switchAudio(element, data, items, label) (16574–16601)
- Что делает: переключение дорожки из меню плеера без перезапуска плеера (как Lampa меняет качество).
- Шаги: 1. Выход, если нет `Lampa.PlayerPanel.listener`. 2. `now` = `Lampa.Player.playdata().url` (если есть) иначе `data.url`. 3. `hit = retarget(element, data, label, now)`. 4. Для остальных элементов плейлиста: если уже разрешены (`e.cell` и `e.sub_url` и `typeof e.cell.url === 'string'`) — `retarget(e, e.cell, label, null)` и `e.cell.voiceovers = voiceoversFor(...)`; иначе только `e.audio=label`, `e.stream=null` (догрузятся с новой дорожкой). 5. `choice.audio_name=label`, `choice.audio` = индекс в `filter_items.audio` по `bareLabel` (или 0), `component.saveChoice(choice)`. 6. `Lampa.PlayerPanel.listener.send('quality', {name: hit.name || 'auto', url: hit.url})` — плеер переключается на новый поток.

### subsFor(element, like) (16604–16620)
- Что делает: список субтитров эпизода для плеера. `like` — другой эпизод, чей список подставляется вместо своего (для внешнего плеера).
- Шаги: берёт `extract.subs[listKey(like || element)]`; нет `sub_url`/пусто/не массив — `false`. Метки со словом «forced» переставляются в конец (комментарий: ExoPlayer/DDD включает первую подгруженную дорожку, а у Alloha forced-дорожка из пары реплик (надписи) идёт первой, поэтому полные субтитры должны быть впереди). Для каждой: `{label, url: <server>/sub.vtt?label=<encode(label)>&url=<encode(element.sub_url)>}`.
- Плеер: `subtitles: [{label, url}]` или `false`.
- Натив: Alloha.java `subtitles` (~328; `base + "/sub.vtt?url=" + … + "&label="`), AllohaRoute.java (/sub.vtt) — обратите внимание: в нативе порядок параметров url, label.

### append(items) (16626–16738)   [вложена в: alloha]
- Шаги: общее (hash сериала без orig_title: сезон, серия, original_title; `hash_file` — + озвучка; фильм — original_title + title). Для сериала `translate_episode_end`, `translate_voice`. По `hover:enter`: `element.loading=true`; `getStream(element, …)`; затем `loadSubs(element, …)` (субтитры и дорожки ЭТОГО эпизода), потом `element.loading=false` и сборка `first`:
  - `anime_skip: skipOf(element)` (внутри `alloha = element.alloha_skips`, т.е. адрес `<server>/skips?url=…`, см. ниже),
  - `url: component.getDefaultQuality(element.qualitys, element.stream, '2160')` — третий аргумент `'2160'` означает: если в Lampa не задан `video_quality_default`, предпочитать 2160p; (иначе выбирается из списка по предпочитаемому качеству; для .m3u8 без `?` в конце дописывается `?`),
  - `quality: component.renameQualityMap(element.qualitys)` (карта «качество → ссылка `/play.m3u8?q=…`; 2160p/1440p убраны, если нет uhd),
  - `subtitles: subsFor(element)`,
  - `timeline`, `title` (сериал — название серии; фильм — select_title + ' / ' + title, если отличаются),
  - `first.voiceovers = voiceoversFor(element, first, items)`,
  - `first.voiceoverPath = server.replace(/^https?:\/\/[^\/]+/, '') + '/voiceovers'` — только путь без хоста (DDD ходит за списком озвучек на адрес самой ссылки + этот путь),
  - `element.cell = first`.
  - Сериал и `Lampa.Platform.version`: плейлист из всех элементов; текущий — `first`; остальные — «ячейки» `{anime_skip: skipOf(elem), url: function(call){...}, timeline, title}`; `elem.cell = cell`. Функция url ячейки: `getStream(elem, …)`; затем `external = isExternalAndroidPlayer()` (внешний Android-плеер: комментарий — ему сезон разрешается сразу целиком, и запрос на серию упёрся бы в троттлинг Alloha); `ready()` заполняет `cell.url = getDefaultQuality(qualitys, stream, '2160')`, `cell.quality`, `cell.subtitles = subsFor(elem, external && element)` (при внешнем плеере — список субтитров стартовой серии; комментарий `shortcut:` — может назвать субтитры, которых нет у более позднего файла), `cell.voiceovers = voiceoversFor(elem, cell, items)`, `call()`. Не внешний — сначала `loadSubs(elem, ready)`; ошибка — `cell.url=''`, `call()`.
  - Иначе `playWithoutPreroll(first, [first])`.
  - После: пометка просмотренным. Ошибка getStream — `loading=false`, `Noty online_mod_nolink`.
- Контекстное меню: `file(call)` → `getStream` → `{file: stream, quality: qualitys}`.
- Что получает плеер от Alloha: **качества** — карта из `/qualities` (имя качества → `<server>/play.m3u8?q=<высота>&url=…`), выбранное по умолчанию по правилу `getDefaultQuality(…, '2160')`; без 4K-файла 2160p/1440p убраны; основной url — `<server>/stream.m3u8?url=…` (адаптивный/по умолчанию); **субтитры** — список `{label, url=<server>/sub.vtt?label=…&url=…}`, forced в конце; **звуковые дорожки/озвучки внутри файла** — `voiceovers` + `voiceoverPath`; смена дорожки перенацеливает ссылки через `retarget`; **озвучка-перевод** (выбор в фильтре «Озвучка») — это `id_translation` в адресе `&translation=`; **пропуски** — через `anime_skip.alloha` = `<server>/skips?url=<encode(iframe-адрес с translation/season/episode)>`; в `animeSkip.prepare` (строка ~1845) для каждого элемента, у которого есть `alloha`, `item.anime_segments.url = alloha` (только если `withUrls = playlist.length <= 30 || !isExternalAndroidPlayer()`), TheIntroDB для Alloha не используется («отметки чужого релиза»); плеер DDD по этому url берёт заголовок `X-DDD-Segments`. Заголовки X-DDD-* строит не alloha, а startPlayer/`playWithoutPreroll` (вне диапазона), включая `X-DDD-Voiceover-Path` из `voiceoverPath`.
- Маршруты хелпера, которые вызывает alloha (все с `?url=<encode(адрес iframe+параметры)>`): `/tracks` (список файлов iframe, 20 с), `/qualities` (40 с), `/audios` (15–20 с), `/subs` (15 с), `/stream.m3u8` и `/play.m3u8?q=` (отдаются плееру), `/sub.vtt?label=&url=` (плееру), `/skips?url=` (плееру/DDD), `/voiceovers` (плееру/DDD, относительный путь). Упоминается `/bnsi` (внутренний запрос помощника, не зовётся плагином).
- Натив: Alloha.java: `find` (~198–275; строит строки по `fileList`), `link` (~276), `qualities` (~312), `subtitles` (~328, `/sub.vtt`), `skips` (~344, inline X-DDD-Segments `{segments}` или `{url: base/skips?url=}` для не разрешённой серии), `voiceoverPath` (~360, `"/voiceovers"`), список озвучек `/voiceovers` — AllohaVoices.java; маршруты `/sub.vtt`, `/skips`, `/voiceovers` — AllohaRoute.java и PlayProxy.java (~180); skip-отметки — OnlineSkips.java. Отдельных маршрутов `/qualities`, `/subs`, `/audios`, `/tracks` в нативе grep не нашёл (приложение делает это внутри Alloha.java, не через HTTP).

---

## Блок помощника-сервера (строки 16741–16795)

### addHelperServerParam(component_name) (16742–16757)
- Добавляет в раздел настроек `component_name` поле ввода: `name:'online_mod_alloha_server'`, `type:'input'`, `placeholder:'https://xxx.trycloudflare.com'`, `values:''`, `default:''`; подпись `online_mod_helper_server` («Адрес своего сервера (server/)»), описание `online_mod_helper_server_descr` («Один сервер для Alloha, Turbo и HDrezka в браузере»). Комментарий: один сервер обслуживает Alloha, Turbo и HDrezka в браузере; поле показывается в каждом разделе, чтобы не искать под Alloha.
- Хранилище: пишет ключ `online_mod_alloha_server` (читает `helperServer()` строка 2632).
- Кто вызывает: `helperSettings` (16788) и, возможно, другие места (grep: только определение здесь, остальные вызовы не искал).
- Натив: у приложения свой сервер встроен; поля адреса нет (не искал настройку отдельно).

### helperSettings(balanser_name, component_name) (16759–16789)
- Что делает: создаёт раздел настроек балансера из helper-серверов (как initSettings других балансеров, но вместо переключателя прокси — поле адреса сервера).
- Шаги: выход, если компонент уже есть; `Lampa.SettingsApi.addComponent({component, icon: svg #sprite-settings, name: balanser_name})`; в общий `online_mod` кнопка `<component_name>_settings` (папка с иконкой и названием), по нажатию `Lampa.Settings.create(component_name, {onBack → Settings.create('online_mod')})`; затем `addHelperServerParam(component_name)`.

### alloha.initSettings (16791) — `helperSettings('Alloha', 'online_mod_alloha')`.
### alloha.hideSettings (16793–16795) — прячет `[data-component="online_mod_alloha"]`.

Строка 16797–16800 — это уже начало turbo (комментарий и `function turbo(...)`), чужой диапазон; не описываю.

---

## Что не понял или не дочитал

- Весь диапазон 14030–16800 прочитан целиком. Читал также вне диапазона для контекста: `skipOf` (1699), `animeSkip.prepare` (~1830–1900), `helperServer` (2632), `episodeRanges` (2201), `startsWith`, начало `getDefaultQuality` (20522–20550) — а вот полностью `getDefaultQuality`, `isExternalAndroidPlayer`, `playWithoutPreroll` (2152), `component.proxyLink/proxyStream`, объект `watch` (kodikPart, altOf) не читал: описываю только по использованию.
- Не понял: как именно `prox_enc` у animelib превращается прокси в заголовки (формат `param/Имя=значение/` — логика самого прокси вне диапазона). Заметил, что к Referer дописывается лишний «/» (`encode(ref) + '/'`) — записал как в коде.
- Не понял: что именно возвращает хелпер на `/qualities` для фильма и серии помимо карты «метка → ссылка»: форма видна только из `retarget` (ссылки с `q=<число>`).
- Натив: для animelib ничего не нашлось (grep по `anilib`, `mangalib`, `AnimeLib`). Для ветки YummyAnime/`yani_*` в Kodik и функций `mergeParts`/`kodik_api_search_parts` в нативе не искал по слову `yani` — «не проверено». Для anilibria2 `extractItems` по `hls_1080` не нашёл. Маршруты `/tracks`, `/qualities`, `/audios`, `/subs` у Alloha в нативе как HTTP-маршруты не нашёл.
- Значения ключей не переписаны: токен Kodik — «ключ из кода» (decodeSecret).
- `parse` в alloha и `prefer_mp4` в kodik не используются в моём диапазоне (остатки).
