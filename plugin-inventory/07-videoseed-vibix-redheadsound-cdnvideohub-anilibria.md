# Опись online_mod.js, строки 11391–14030: videoseed, vibix, redheadsound, cdnvideohub, anilibria

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`. Натив: `/Users/banan/Developer/lampa-native-fork/app/src/local/lampanative`.

Общие слова: `component` — общий компонент онлайна (внешний, не в моём диапазоне); `component.proxy(name)` решает, нужен ли прокси; `component.proxyLink(url, prox, prox_enc, 'enc2t')` собирает адрес через прокси; `network["native"]` — запрос Lampa.Reguest; `Utils.decodeSecret([...])` — расшифровка секрета из массива чисел (значения не переписываю: «ключ из кода»).

## Оглавление
см. раздел «Оглавление функций» в конце файла (перед «Что не понял»).

---

# 1. videoseed (строки 11391–11955)

Общее: это балансер по KP id. Запрашивает api.videoseed.tv, берёт iframe, грузит страницу плеера с kinoserials.net, вытаскивает из неё Playerjs-конфиг и строит список серий/файлов.

### videoseed (строки 11391–11905)   [вложена в: корень плагина]
- Что делает: конструктор балансера. Объявляет переменные и методы search/extendChoice/reset/filter/destroy и внутренние функции.
- Шаги: 1) `network = new Lampa.Reguest()`; 2) `prox = component.proxy('videoseed')`; 3) host = `https://kinoserials.net` (atob), ref = host + '/'; 4) user_agent = `Utils.baseUserAgent()`; 5) embed = `https://api.videoseed.tv/apiv2.php` (atob); 6) suffix = секрет из кода (`decodeSecret`, 38 чисел) — докладывается в адрес как готовый параметр; 7) headers = на Android `{Origin: host, Referer: ref, User-Agent}`, иначе `{}`; 8) если включён прокси — `prox_enc` = `param/Origin=…/param/Referer=…/param/User-Agent=…/` (значения через encodeURIComponent); 9) `choice = {season:0, voice:0, voice_name:''}`.
- Сеть: см. search.
- Хранилище: см. append.
- Экран: нет напрямую.
- Плеер: см. append.
- Кто вызывает: общий список балансеров (вне диапазона).
- Натив: не найдено (grep по «videoseed», «kinoserials», «apiv2.php» в Java — пусто).

### this.search (строки 11427–11467)   [вложена в: videoseed]
- Что делает: начинает поиск по KP id.
- Шаги: 1) `object = _object`; `select_title = object.search || object.movie.title`; 2) если `kinopoisk_id` не число (`isNaN`) — `component.emptyForQuery(select_title)` и выход; 3) `empty` = `emptyForQuery`, `error` = `component.empty`; 4) собирает адрес: embed + `item=serial` (если у фильма есть `number_of_seasons`) или `item=movie`, + `kp=<id>`, + suffix; 5) `network.clear()`, `timeout(10000)`; 6) запрос; если в ответе есть `json.data[0].iframe` — берёт путь iframe (`Utils.parseURL(iframe).pathname`), строит `host + pathname + token=<Utils.randomHex(32)>`; 7) второй запрос (timeout 10000, `dataType:'text'`), ответ в `parse(str, empty)`; ошибка второго — `error(network.errorDecode(a,c))`; 8) если iframe нет — `empty()`; ошибка первого — `error(...)`.
- Сеть: 1) GET `https://api.videoseed.tv/apiv2.php?item=movie|serial&kp=<id>&<suffix из кода>` через `component.proxyLink(..., 'enc2t')`, заголовки `headers` (Origin/Referer/User-Agent только на Android; через прокси — в `prox_enc`); из ответа `data[0].iframe`. 2) GET `https://kinoserials.net<path iframe>?token=<32 hex случайных>`, text, те же заголовки; из ответа Playerjs-конфиг.
- Хранилище: нет.
- Экран: при пустом — «пусто по запросу» через `component.emptyForQuery`; при ошибке `component.empty`.
- Плеер: нет.
- Кто вызывает: компонент онлайна (вне диапазона).
- Натив: не найдено.

### this.extendChoice (11469–11471) — подмешивает сохранённый выбор в `choice` (`Lampa.Arrays.extend(choice, saved, true)`).

### this.reset (11477–11487)
- Что делает: сбрасывает фильтр.
- Шаги: `component.reset()`; `choice = {season:0, voice:0, voice_name:''}`; `filter()`; `append(filtred())`; `component.saveChoice(choice)`.
- Кто вызывает: компонент (кнопка сброса фильтра).
- Натив: не найдено.

### this.filter (11496–11503)
- Что делает: применяет выбор из меню фильтра.
- Шаги: `choice[a.stype] = b.index`; если `a.stype=='voice'` — `choice.voice_name = filter_items.voice[b.index]`; `component.reset()`; `filter()`; `append(filtred())`; `component.saveChoice(choice)`.
- Натив: не найдено.

### this.destroy (11509–11512) — `network.clear()`, `extract = null`.

### parse (строки 11514–11550)   [вложена в: videoseed]
- Что делает: достаёт из HTML плеера JSON с файлами.
- Шаги: 1) убирает `\n` из строки; 2) ищет `Playerjs({...});` или `var plr_config = {...};`; если нашёл — выполняет объект через `(0, eval)('"use strict"; (function(){ var token="", domain_name=""; return <объект>; })();')` в try; 3) если не нашёл — ищет строковую форму `Playerjs("...");` или `var plr_config = "...";`, расшифровывает `decode(...)` и `JSON.parse` в try; 4) если `json.file` строка — `json.file = decode(json.file)`, затем `JSON.parse`; при ошибке парсинга `json = {file: [json]}`; 5) если `json.file` массив с длиной — `component.loading(false)`, `extract = json`, `filter()`, `append(filtred())`; иначе `empty()`.
- Кто вызывает: search (второй запрос).
- Натив: не найдено.

### decode (строки 11552–11580)   [вложена в: videoseed]
- Что делает: расшифровывает строку Playerjs, начинающуюся с `#`.
- Шаги: 1) если не начинается с `#` — вернуть как есть; 2) `enc` = base64(encodeURIComponent со сменой %XX на символы), `dec` = обратное; 3) `trashList` — 5 фиксированных мусорных строк (base64 в коде); 4) `x = data.substring(2)`; для каждой мусорной строки удаляет из `x` подстроку `'|||' + enc(trash)`; 5) `x = dec(x)`; при ошибке `x = ''`; 6) вернуть `x`.
- Кто вызывает: parse.
- Натив: не найдено.

### extractVoices (11582–11598)
- Что делает: собирает по озвучкам список потоков.
- Шаги: 1) `items = extractItems(str)`; 2) для каждого — в `voices[item.voice||'']` добавляет item в `items`; 3) поле `quality` обновляется, если у нового item качество выше предыдущего (или записи ещё нет). Возвращает объект `{озвучка: {quality, items}}`.

### filter (строки 11604–11657)   [вложена в: videoseed]
- Что делает: строит списки сезонов и озвучек для меню фильтра.
- Шаги: 1) `filter_items = {season:[], voice:[]}`; 2) из `extract.file` берёт элементы с `folder` (сезоны): `title = title || comment || ''`, `season_num = parseInt(цифры из title)`; 3) сортирует по номеру сезона, затем по названию; 4) `filter_items.season` = названия; если `choice.season` вне списка — 0; 5) для выбранного сезона по эпизодам: если у эпизода `folder` — озвучки из `title||comment` (без повторов); если `file` строка — `e.file_voices = extractVoices(e.file)` и озвучки (не пустые) в список; 6) если `filter_items.voice[choice.voice]` нет — `choice.voice = 0`; 7) если есть `choice.voice_name` — ищет его индекс: не найден — 0, иначе выставляет `choice.voice = индекс`; 8) `component.filter(filter_items, choice)`.
- Экран: меню фильтра (сезон, озвучка) через component.filter.

### extractItems (строки 11666–11711)   [вложена в: videoseed]
- Что делает: разбирает строку плейлиста в список потоков.
- Шаги: 1) пустая — `[]`; 2) в try: если не начинается с `[` — добавляет в начало `[]`; `list = component.parsePlaylist(str)`; 3) у каждого `voice.trim()`; 4) если задан `voice` — оставляет совпадающие, а если таких нет — те, у кого voice не определён; 5) в элемент: `label`, `quality` = первое число из ≥3 цифр в label (иначе NaN), `voice`, `file = links[0]`; 6) сортировка: качество по убыванию, затем label по убыванию; 7) ошибка — `[]`.
- Отличие от vibix: label не режется (у vibix снимает префикс «MP4 »).

### parseSubs (11713–11723) — из строки плейлиста делает `[{label, url: component.processSubs(links[0])}]`; пусто — `false`.

### filtred (строки 11730–11805)   [вложена в: videoseed]
- Что делает: строит список элементов для показа (серии или файлы) по текущему выбору.
- Шаги: 1) идёт по `extract.file`; 2) если элемент с `folder` (сезон) и его название равно выбранному сезону: `season_num`, для каждого эпизода — `episode_num` (число из названия), название чистится от первых цифр и слова «серия»; а) если у эпизода `folder` — по озвучкам: если озвучка == выбранной и есть `file`, то `items = extractItems(v.file)` и добавляет элемент `{title: component.formatEpisodeTitle(...), quality: «<N>p» или «360p ~ 1080p», info: ' / ' + shortText(voice, 50), season, episode, media: items, subtitles: parseSubs(v.subtitle)}`; б) иначе если есть `e.file_voices` — берёт выбранную озвучку (если нет — озвучку `''`) и добавляет такой же элемент (info пустая, если озвучки нет); 3) если элемент без `folder` (фильм): создаёт `file_voices` при необходимости; для каждой озвучки добавляет `{title: озвучка||title||comment||select_title, quality, info:'', media, subtitles}`.
- Кто вызывает: filter-колбэки, reset, parse.

### getFile (11813–11830) — берёт `media[0].file` как `file`, `quality` = `{label: file}` по всем media; без media — `{file:'', quality:false}`.

### append (строки 11836–11904)   [вложена в: videoseed]
- Что делает: рисует список карточек и вешает воспроизведение.
- Шаги: 1) `component.reset()`; `viewed = Lampa.Storage.cache('online_view', 5000, [])`; 2) для каждого элемента: `hash` (сезон/серия/оригинальное название, для сериала с ':' при сезоне >10), `view = component.watchView(element, hash, items)`, `item = Lampa.Template.get('online_mod', element)`, `hash_file` (дополнительно с выбранной озвучкой; у фильма — оригинальное название + title); 3) `element.timeline = view`; добавляет `Lampa.Timeline.render(view)`; если есть `Lampa.Timeline.details` — добавляет в `.online__quality`; 4) если `hash_file` есть в `viewed` — звёздочка `torrent-item__viewed` с `icon_star`; 5) `hover:enter`: добавляет фильм в историю `Lampa.Favorite.add('history', movie, 100)` если есть `movie.id`; `extra = getFile(element)`; если есть файл: `first = {url: component.getDefaultQuality(quality, file), quality: component.renameQualityMap(quality), subtitles, timeline, title: сериал — element.title, фильм — select_title + (' / ' + title, если отличается)}`; для сериала playlist = все `items` тем же образом (`url, quality, subtitles, timeline, title`); для фильма playlist = [first]; если элементов >1 — `first.playlist = playlist`; `playWithoutPreroll(first, playlist)`; если `hash_file` ещё не в `viewed` — добавляет, ставит звезду, `Lampa.Storage.set('online_view', viewed)`; если файла нет — `Lampa.Noty.show(translate('online_mod_nolink'))`; 6) `component.append(item)`; `component.contextmenu({item, view, element, viewed, hash_file, file: call => call(getFile(element))})`; 7) в конце `component.start(true)`.
- Хранилище: читает/пишет `online_view` (список хэшей просмотренных, лимит кэша 5000).
- Экран: шаблон `online_mod`; текст «нет ссылки» — ключ `online_mod_nolink`.
- Плеер: `url`, `quality` (карта), `subtitles`, `timeline`, `title`, `playlist`; заголовков X-DDD-* и voiceoverPath нет.
- Кто вызывает: parse, reset, filter.
- Натив: не найдено.

### videoseed.initSettings (строки 11907–11951)
- Что делает: регистрирует настройки балансера.
- Шаги: если компонент `online_mod_videoseed` уже есть — выход; добавляет компонент настроек (иконка `#sprite-settings`, имя `VideoSeed`); добавляет в `online_mod` кнопку `online_mod_videoseed_settings` (по нажатию `Lampa.Settings.create('online_mod_videoseed', {onBack → create('online_mod')})`); добавляет переключатель `online_mod_proxy_videoseed` (trigger, по умолчанию false) с названием `online_mod_proxy_balanser` + ' VideoSeed'.
- Хранилище: ключ `online_mod_proxy_videoseed`.
- Натив: не найдено.

### videoseed.hideSettings (11953–11955) — скрывает `[data-component="online_mod_videoseed"]` в переданном body.

---

# 2. vibix (строки 11957–12636)

Общее: балансер Vibix; по KP/IMDb id получает iframe, подписывает запрос, получает (возможно зашифрованный) JSON плейлиста.

### vibix (строки 11957–12590)   [вложена в: корень плагина]
- Что делает: конструктор балансера.
- Шаги: `prox = component.proxy('vibix')`; `user_agent`; `auth`, `key`, `sign_key` — секреты из кода (`decodeSecret` с ключом-словом из кода); `headers` на Android: `{User-Agent, Authorization: auth}`, иначе `{}`; при прокси `prox_enc` = `param/User-Agent=…/param/Authorization=…/`; `embed` = `https://vibix.org/api/v1/publisher/videos/`; `choice = {season:0, voice:0, voice_name:''}`.
- Натив: не найдено (grep «vibix» — пусто).

### vibix_api_search (строки 11986–11998)   [вложена в: vibix]
- Что делает: запрос к API Vibix.
- Шаги: `network.clear()`, `timeout(15000)`; запрос; успех — `callback(json)`; ошибка: если статус 404 и (тела нет или в нём есть `"Video not found"`) — `callback('')`; иначе `error(network.errorDecode(a,c))`.
- Сеть: GET `https://vibix.org/api/v1/publisher/videos/<api>` через proxyLink 'enc2t'; заголовки `User-Agent`, `Authorization` (ключ из кода) на Android или через `prox_enc`.

### this.search (12006–12025)
- Шаги: `select_title`; `api = (число? 'kp/' : 'imdb/') + id` (если `+kinopoisk_id` истинно — kp, иначе imdb); `vibix_api_search(api, json → getPage(json, …))`; если страница не получилась и нет `object.clarification`, у фильма есть `imdb_id` и он не равен переданному id — повторный поиск `imdb/<imdb_id>` с `getPage(json, empty)`; иначе `empty()`; ошибка — `component.empty`.

### this.extendChoice (12027), this.reset (12035–12045), this.filter (12054–12061), this.destroy (12067–12070) — те же, что у videoseed.

### parseIFrame (12072–12089) — из адреса iframe: `/embed-serials/<id>` → `{type:'serial', id}`; `/embed/<id>` → `{type:'movie', id}`; иначе `null`.

### xorDecrypt (12091–12101) — XOR каждого символа с символом `key` по кругу (`i % key.length`).

### binaryToUtf8 (12103–12121) — байты строки в UTF-8: через `TextDecoder('utf-8')` если есть; иначе `decodeURIComponent(escape(str))`; при ошибке возвращает исходную строку.

### decrypt (12123–12139)
- Шаги: `str = json.p`; если `json.v == 1` — разворачивает строку (reverse), `atob`, `xorDecrypt`, `binaryToUtf8`; `JSON.parse(str)`; ошибка — `{}`.

### sign (строки 12141–12195)   [вложена в: vibix]
- Что делает: самописная HMAC-подобная подпись (ключ, секрет).
- Шаги: вложенная `encode(msg)`: хэш `x = (x<<5) - x + c` по символам (&x), hex от |x| с добиванием нулями до 8 знаков, затем к строке дописывается шестнадцатеричная сумма кодов каждых 3 символов; для ключа: если длина >64 — `key = encode(key)`; дополняет `\0` до 64; `salt1` = XOR каждого символа с 54, `salt2` = XOR с 92; `sign0 = encode(salt1 + secret)`; результат `encode(salt2 + sign0)`.
- Кто вызывает: getPage.

### getPage (строки 12197–12259)   [вложена в: vibix]
- Что делает: из iframe-адреса получает JSON плейлиста.
- Шаги: 1) `info = parseIFrame(json.iframe_url)`; нет — `empty()`; 2) в `iframe_url` заменяет префикс `https://<цифры>.` на строку-секрет из кода (decodeSecret); 3) `parsed = Utils.parseURL`, `host = origin`, `ref = origin + pathname`; 4) `headers2` на Android: `User-Agent, Origin, Referer, Sec-Fetch-Dest: empty, Sec-Fetch-Mode: cors, Sec-Fetch-Site: same-origin`; при прокси — те же через `prox_enc2`; 5) `domain` — из кода (decodeSecret); `timestamp` = секунды; `nonce = Math.random().toString(36).substring(2,15)`; `secret = domain|iframe_url|timestamp|nonce`; `sig = sign(sign_key, secret)`; 6) адрес `host + '/api/v1/embed/' (movie) или '/api/v1/embed-serials/' (serial) + id` с параметрами `domain`, `iframe_url`, `sig`, `ts`, `nonce`, `nc = floor(время в мс / 60000)`; 7) `network.timeout(15000)`; в ответе: если объект ровно из 2 ключей, `p` строка и `v != null` — `decrypt`; если есть `data.playlist` с длиной — `component.loading(false)`, `extract = json.data`, `filter()`, `append(filtred())`; иначе `empty()`; ошибка — тоже `empty()`.
- Сеть: GET на host iframe (после подмены), путь `/api/v1/embed/<id>` или `/embed-serials/<id>`, параметры выше, через proxyLink 'enc2t'.
- Кто вызывает: search.

### extractVoices (12261–12277), filter (12283–12336), parseSubs (12398–12408), getFile (12498–12515) — идентичны videoseed, но список берётся из `extract.playlist` (а не `extract.file`).

### extractItems (12345–12396)
- Как у videoseed, но: если label начинается с `MP4 ` — префикс отбрасывается и `trim()`.

### filtred (12415–12490) — как у videoseed, но обход `extract.playlist`.

### append (12521–12589) — полностью как у videoseed (тот же код, строка в строку).

### vibix.initSettings (12592–12636) — как у videoseed: компонент `online_mod_vibix`, имя `Vibix`, переключатель `online_mod_proxy_vibix`.
### vibix.hideSettings (12638–12640) — скрывает `[data-component="online_mod_vibix"]`.


---

# 3. redheadsound (строки 12642–13109)

Общее: балансер RedHeadSound (сайт на DLE). Ищет по названию через ajax-поиск сайта, открывает страницу, вытаскивает ссылку `videoUrl`, грузит её и разбирает JSON с источниками hls/dash. Без фильтров сезона/озвучки (фильтр пустой), по одной карточке на элемент.

### redheadsound (строки 12642–13059)   [вложена в: корень плагина]
- Что делает: конструктор балансера.
- Шаги: `extract = []`; `page_title = ''`; `prefer_dash = !!(config && config.prefer_dash)`; `prox = component.proxy('redheadsound')`; `host = https://redheadsound.studio`; `ref = host + '/'`; `headers` на Android `{Origin, Referer, User-Agent}`; при прокси `prox_enc` = `param/Origin/Referer/User-Agent`; `embed = ref`; `choice = {season:0, voice:0}`; `secret` = стартовое значение из кода (base64, 40 символов); `secret_timestamp = null`.
- Натив: не найдено (grep «redhead» — пусто).

### decodeSecretToken (строки 12675–12702)   [вложена в: redheadsound]
- Что делает: обновляет `secret` (хэш входа DLE) не чаще раза в 10 минут.
- Шаги: 1) `timestamp = now`; кэш годен, если `secret` и `secret_timestamp > now - 10 мин` — сразу `callback()`; 2) иначе `network.clear()`, `timeout(10000)`; GET главной страницы `embed` (через proxyLink без `prox_enc`), `dataType:'text'`; 3) из ответа (без `\n`) берёт `dle_login_hash = '…'`; если нашёл — `secret = найденное`, `secret_timestamp = timestamp`; 4) при любой ошибке тоже `callback()` (остаётся старый secret).
- Сеть: GET `https://redheadsound.studio/` (главная); заголовков не передаёт; из ответа — `dle_login_hash`.
- Кто вызывает: search.

### this.search (строки 12709–12866)   [вложена в: redheadsound]
- Что делает: ищет фильм на сайте по названию, выбирает карточку.
- Шаги: 1) `select_title`; если `this.wait_similars` и пришла `data[0].is_similars` — сразу `getPage(data[0])` (пользователь выбрал из похожих); 2) `search_date` = `object.search_date` или (если нет clarification) дата выхода/первого эфира/последнего эфира, иначе `'0000'`; `search_year` = первые 4 цифры; 3) `orig_titles` = альтернативные названия (`alternative_titles.results[].title`) + `original_title` + `original_name`; 4) url = `https://redheadsound.studio/engine/ajax/controller.php?mod=search`; 5) `decodeSecretToken` → `apiSearch` → `query_title_search` → `query_search(component.cleanTitle(select_title), [], …)`; 6) `display(data)` (см. ниже).
- Сеть (в query_search): POST `…/engine/ajax/controller.php?mod=search` через proxyLink (без prox_enc), тело (строка) `query=<encodeURIComponent(название)>&skin=rhs_new&user_hash=<secret>`, `dataType:'text'`, timeout 10000; из ответа (без `\n`): режет по `<div class="move-item">`, в каждом ищет regex `<div class="move-item__content"> <h4 class="title"><a …>…</a>…</h4>` (link) и `<span class="year …>…</span>` (year); складывает `{link, year}`; ошибка — `component.empty(network.errorDecode(a,c))`.
- Экран: `display`: из каждого link берёт текст `<a>` как title, год — число из `year`, `orig_title: ''`, `link` — `href`. Фильтры карточек по порядку: 1) если есть orig_titles — оставить те, где `component.containsAnyTitle([orig_title, title], orig_titles)`; нашлись — `is_sure=true`; 2) если есть select_title — оставить содержащие его; нашлись — `is_sure=true`; 3) убрать названия, кончающиеся на « - обзор» (если что-то остаётся); 4) если карточек >1 и есть год: оставить с равным годом, иначе с годом в диапазоне (год-2, год+2) исключительно (`> год-2` и `< год+2`); 5) если осталась одна и `is_sure`: при наличии годов — `is_sure` = её год в (год-2, год+2); затем `is_sure` = точное равенство названия (`equalAnyTitle`) с orig_titles или select_title; 6) если одна и `is_sure` — `getPage(card)`; иначе если есть items — `this.wait_similars = true`, всем `is_similars = true`, `component.similars(items)`, `component.loading(false)`; иначе `emptyForQuery(select_title)`. Если `links` пуст — `emptyForQuery`.
- Кто вызывает: компонент онлайна.
- Натив: не найдено.

### getPage (строки 12868–12895)   [вложена в: redheadsound]
- Шаги: `page_title = card.title || card.orig_title || select_title`; `url = component.fixLink(card.link, ref)`; GET страницы (proxyLink без prox_enc, text, timeout 10000); из ответа (без `\n`) regex `videoUrl = '(http[^']*)'`; если есть — GET этой ссылки (proxyLink с `prox_enc`, text, `headers`, timeout 10000) → `parse(str)`; ошибка — `component.empty(errorDecode)`; если ссылки нет — `emptyForQuery(select_title)`.
- Сеть: GET страница фильма на redheadsound.studio; затем GET `videoUrl` (внешний адрес из страницы), заголовки Origin/Referer/User-Agent.

### this.extendChoice (12897), this.reset (12905–12914; choice={season:0, voice:0}), this.filter (12923–12929; без voice_name), this.destroy (12935–12938) — как у других, без voice_name.

Примечание: функция `parse` в этой функции вызывается (в getPage), но её тело находится по строкам между 12938 и 12945 — там пустое место (строки 12939–12944 пусты). Определения `parse` в redheadsound в моём диапазоне нет: см. «Что не понял».

### filter (12945–12951) — `filter_items = {season:[], voice:[]}`; `component.filter(filter_items, choice)` (пустой фильтр).

### filtred (строки 12958–12970)
- Шаги: для каждого `extract[i]`: `file = sources && (prefer_dash && sources.shakadash.src || sources.hls.src) || ''`; добавляет `{title: title || comment || select_title, quality:'360p ~ 1080p', info:'', file}`.
- Плеер: dash (`shakadash`) только если `config.prefer_dash`, иначе hls.

### getFile (12978–12984) — `{file: element.file, quality:false, subtitles:false}`.

### append (строки 12990–13058)   [вложена в: redheadsound]
- Как у videoseed, с отличиями: `hash = Lampa.Utils.hash(original_title + page_title + element.title)` (и `hash_file` такой же); `view = Lampa.Timeline.view(hash)` (не watchView); заголовок первого: `items.length > 1 ? element.title : select_title + (title==select_title? '' : ' / ' + title)`; playlist = все элементы, если `items.length > 1`; `subtitles` = `false`; `quality` = `false`.
- Хранилище: `online_view`.
- Плеер: `url` = `component.getDefaultQuality(false, file)`, `quality` = `renameQualityMap(false)`, `subtitles:false`, `timeline`, `title`, `playlist`.

### redheadsound.initSettings (13061–13105) — как у videoseed: компонент `online_mod_redheadsound`, имя `RedHeadSound`, переключатель `online_mod_proxy_redheadsound`.
### redheadsound.hideSettings (13107–13109).


---

# 4. cdnvideohub (строки 13111–13594)

Общее: балансер CDNVideoHub по KP id. Один запрос плейлиста, потом по клику — запрос на конкретное видео (по `vkId`) и сборка ссылок качеств.

### cdnvideohub (строки 13111–13544)   [вложена в: корень плагина]
- Что делает: конструктор балансера.
- Шаги: `prefer_http = Lampa.Storage.field('online_mod_prefer_http') === true`; `prox = component.proxy('cdnvideohub')`; `user_agent`; при прокси `prox_enc` = `param/Origin=/` + `param/Referer=/` (пустые) + `param/User-Agent=<UA>/`; `embed = https://plapi.cdnvideohub.com/api/v1/player/sv/`; `choice = {season:0, voice:0, voice_name:''}`. Заголовков headers нет (на Android не передаются).
- Хранилище: читает `online_mod_prefer_http`.
- Натив: `CdnVideoHub.java` (класс, `find`, `load`, `get`, `qualities`, `link`), `CdnVideoHubRows.java` (константа BASE помечена «line 13122»; `playlistUrl`, `videoUrl`, `rows`, `qualities`, `sorted`, `voice`).

### this.search (строки 13140–13159)
- Шаги: `select_title`; если `kinopoisk_id` не число — `emptyForQuery` и выход; url = `embed + 'playlist?pub=12&aggr=kp'` + `&id=<kp>`; `network.clear()`, `timeout(10000)`; запрос; успех — `parse(json)`; ошибка: если `status == 500` без `responseText`, или `status == 0` и `statusText !== 'timeout'` — `parse(null)` (то есть считать пустым ответом); иначе `component.empty(network.errorDecode(a,c))`.
- Сеть: GET `https://plapi.cdnvideohub.com/api/v1/player/sv/playlist?pub=12&aggr=kp&id=<kp>` через proxyLink (с `prox_enc`); заголовков нет; из ответа `items`, `titleName`/`title_name`.
- Натив: `CdnVideoHubRows.playlistUrl(kp)`, `CdnVideoHub.load/get`.

### this.extendChoice (13161), this.reset (13169–13179), this.filter (13188–13195; запоминает voice_name), this.destroy (13201–13204) — как у videoseed.

### parse (строки 13206–13249)   [вложена в: cdnvideohub]
- Что делает: разбирает плейлист CDNVideoHub.
- Шаги: 1) `component.loading(false)`; 2) если `json.items` непустой массив: сортирует `items` по: season (по возрастанию, null=0), затем episode, затем `voiceStudio || voiceType` (строкой), затем `vkId`; 3) собирает `seasons`: для каждого элемента с `season != null` — группа `{id, title: translate('torrent_serial_season') + ' ' + season, voices: []}`, в `voices` добавляется `voiceStudio || voiceType || ''` без повторов; 4) `extract = {title_name: json.titleName || json.title_name || select_title, items, seasons}`; `filter()`; `append(filtred())`; 5) иначе `component.emptyForQuery(select_title)`.
- Экран: названия сезонов «Сезон N» (ключ `torrent_serial_season`).
- Натив: `CdnVideoHubRows.sorted`, `CdnVideoHubRows.rows`, `titleName`.

### filter (строки 13255–13275)   [вложена в: cdnvideohub]
- Шаги: `filter_items.season` = названия сезонов; если `choice.season` вне — 0; `filter_items.voice` = `voices` выбранного сезона; если `choice.voice` вне — 0; если есть `choice.voice_name` — ищет индекс (нет — 0, иначе ставит индекс); `component.filter(filter_items, choice)`.

### filtred (строки 13282–13315)
- Шаги: если есть сезоны: `season_id` выбранного; для каждого элемента с этим сезоном и озвучкой == выбранной — `{title: component.formatEpisodeTitle(season_id, episode), quality:'360p ~ 1080p', info: ' / ' + shortText(voice, 50) + (vkId ? ' / id: ' + vkId : ''), data_id: vkId, season: ''+season_id, episode, media: data}`; если сезонов нет (фильм): по каждому элементу `{title: voiceStudio || voiceType || title_name, quality, info: vkId ? ' / id: vkId' : '', data_id, media}`.
- Натив: `CdnVideoHubRows.rows` / `addRow`.

### extractItems (строки 13323–13412)   [вложена в: cdnvideohub]
- Что делает: из объекта `sources` делает список качеств.
- Шаги: добавляет по порядку, если поле есть: `mpeg2kUrl` → «4K» (2160); `mpeg4kUrl` → «2K» (1440) (в коде комментарий «4K и 2K перепутаны»); `mpegQhdUrl` → «1440p» (1440); `mpegFullHdUrl` → «1080p»; `mpegHighUrl` → «720p»; `mpegMediumUrl` → «480p»; `mpegLowUrl` → «360p»; `mpegLowestUrl` → «240p»; `mpegTinyUrl` → «144p»; если ничего нет, но есть `hlsUrl` → «HLS» (quality NaN). Затем каждую ссылку: `component.proxyLink(component.fixLinkProtocol(file, prefer_http, true), prox, prox_enc)`.
- Натив: `CdnVideoHubRows.qualities` (список пар mpeg…Url → 4K/2K/1440p/1080p…, `hlsUrl`, `https`).

### getStream (строки 13419–13448)   [вложена в: cdnvideohub]
- Что делает: получает ссылки видео для одного элемента (лениво).
- Шаги: 1) если у элемента уже есть `stream` — `call(element)`; 2) нет `data_id` — `error()`; 3) url = `embed + 'video/' + data_id`; `timeout(10000)`; 4) из `json.sources` — `extractItems`; первая ссылка = `file`, `quality = {label: file}`; если файл есть — `element.stream = file`, `element.qualitys = quality`, `call(element)`; иначе `error()`; ошибка сети — `error()`.
- Сеть: GET `https://plapi.cdnvideohub.com/api/v1/player/sv/video/<vkId>` через proxyLink с `prox_enc`; из ответа `sources`.
- Натив: `CdnVideoHubRows.videoUrl(vkId)`, `CdnVideoHub.qualities/link`.

### append (строки 13454–13543)   [вложена в: cdnvideohub]
- Что делает: рисует список и запускает воспроизведение с ленивой подгрузкой следующих серий.
- Шаги: как у videoseed (hash, view через `component.watchView`, звезда просмотра, `hash_file` для фильма = original_title + `data_id`). По `hover:enter`: если `element.loading` — выход; история; `element.loading = true`; `getStream(element, …)`: `first = {anime_skip: skipOf(element), url: getDefaultQuality(qualitys, stream), quality: renameQualityMap(qualitys), timeline, title}`; если сериал и `Lampa.Platform.version` существует — playlist: для текущего — `first`, для остальных — ячейка `{anime_skip: skipOf(elem), url: function(call){ getStream(elem, …) → задаёт cell.url и cell.quality, вызывает call(); при ошибке cell.url = '' }, timeline, title}` (ленивые ссылки); `playWithoutPreroll(first, playlist)`; иначе `playWithoutPreroll(first, [first])`; отмечает просмотренным и пишет `online_view`; при ошибке — `element.loading=false`, Noty `online_mod_nolink`. Контекстное меню: `file: call → getStream(...) → call({file: stream, quality: qualitys})`, при ошибке Noty.
- Хранилище: `online_view`.
- Плеер: `anime_skip` (season, special, episode, shikimori, mal, voice, alloha), `url`, `quality`, `timeline`, `title`, у остальных элементов ленивый `url` как функция.
- Натив: `CdnVideoHub.link`/`qualities`/`headers`, строки списка `Online.Row`.

### cdnvideohub.initSettings (13546–13590) — как у videoseed, но блоки добавляются только если `show_all`: компонент `online_mod_cdnvideohub`, имя `CDNVideoHub`, переключатель `online_mod_proxy_cdnvideohub`.
### cdnvideohub.hideSettings (13592–13594).


---

# 5. anilibria (строки 13596–14028)

Общее: балансер AniLibria на старом API v3 (`api.anilibria.tv/v3/`). Ищет релиз по названию, при неуверенности показывает список «похожих», строит серии из `player.list` (hls fhd/hd/sd). Следующий за ним `anilibria2` (строка 14030, API `api.anilibria.app/api/v1/`) в мой диапазон не входит.

### anilibria (строки 13596–13978)   [вложена в: корень плагина]
- Что делает: конструктор балансера.
- Шаги: `prox = component.proxy('anilibria')`; `embed = https://api.anilibria.tv/v3/`; `choice = {season:0, voice:0}`; заголовков и `prox_enc` нет.
- Натив: балансера v3 в нативе нет. `AniLibria.java` / `AniLibriaRows.java` делают то же для `anilibria2` (BASE = `https://api.anilibria.app/api/v1/`), а не для v3.

### this.search (строки 13613–13723)   [вложена в: anilibria]
- Что делает: ищет релиз по названию.
- Шаги: 1) `select_title`; если `this.wait_similars` и пришли `data[0].is_similars` — сразу `getRelease(data[0])`; 2) `search_year = object.search_date` (только он, без даты фильма); 3) `orig_titles` = альтернативные названия + `original_title` + `original_name`; 4) url = `https://api.anilibria.tv/v3/title/search?filter=names,season,type,player&limit=20&search=<название>`; 5) `network.clear()`, `timeout(30000)`; запрос `network.silent(component.proxyLink(url, prox), …)`; успех — `display(json && json.list)`; ошибка — `component.empty(network.errorDecode(a,c))`.
- Сеть: GET `https://api.anilibria.tv/v3/title/search`, параметры `filter=names,season,type,player`, `limit=20`, `search`; заголовков нет; прокси по настройке `online_mod_proxy_anilibria`; из ответа `list[]` (`names.ru/en/alternative`, `season.year`, `type.string`, `player.host/list/episodes.last`).
- Кто вызывает: компонент онлайна.
- Натив: не найдено для v3.

### display (строки 13631–13710)   [вложена в: this.search]
- Что делает: выбирает релиз из списка.
- Шаги: 1) если список пуст — `emptyForQuery(select_title)`; 2) каждому `c` выставляет `ru_title = names.ru`, `en_title = names.en`, `alt_title = names.alternative`, `year = parseInt(season.year)` или 0; 3) фильтры: а) по orig_titles (`containsAnyTitle([en, ru, alt], orig_titles)`), нашлись — `is_sure = true`; б) по select_title (`containsAnyTitle([ru, en, alt], [select_title])`), нашлись — `is_sure = true`; в) если карточек >1 и есть год: равный год, иначе год в (год-2, год+2) исключительно; 4) если одна и `is_sure`: при годах `is_sure` = год в (год-2, год+2); затем `is_sure` = точное равенство (`equalAnyTitle`) с orig_titles или select_title; 5) одна и `is_sure` — `getRelease(cards[0])`; иначе `this.wait_similars = true`; всем `items` `is_similars = true`, и если тип не `MOVIE` — `episodes_count = player.episodes.last`; `component.similars(items)`; `component.loading(false)`.
- Экран: список похожих через `component.similars`.

### this.extendChoice (13725), this.reset (13733–13742; choice={season:0, voice:0}), this.filter (13751–13757; без voice_name), this.destroy (13763–13766).

### getRelease (13768–13775)
- Шаги: если есть `player.host`, `player.list` и в нём есть ключи — `success(json)`; иначе `component.emptyForQuery(select_title)` и Noty `online_mod_blockedlink_copyright` (релиз закрыт по авторскому праву).
- Экран: текст по ключу `online_mod_blockedlink_copyright` (русский текст не в моём диапазоне).

### success (13777–13782) — `component.loading(false)`, `extract = json`, `filter()`, `append(filtred())`.

### filter (13788–13794) — пустые `season`/`voice`; `component.filter(filter_items, choice)`.

### extractItems (13803–13833)
- Шаги: из `hls` по порядку: `fhd` → «1080p» (1080), `hd` → «720p», `sd` → «480p»; файл = `host + путь`.
- Натив: `AniLibriaRows.qualities` (для v1, не v3).

### filtred (строки 13840–13880)   [вложена в: anilibria]
- Шаги: если есть `player.host` и непустой `player.list`: `host = 'https://' + player.host`; если тип `MOVIE` и в списке ровно один элемент — одна запись `{title: ru_title || en_title || select_title, orig_title: en_title || ru_title || select_title, quality: первый label или '360p ~ 1080p', info:'', media}`; иначе по каждой серии: `{title: component.formatEpisodeTitle(null, episode, name), orig_title, quality, info:'', season: 1, episode, watch_info: {src: 'anilibria:' + (id || code || en_title || ru_title || '')}, media}`. Комментарий в коде: у релиза своя нумерация (второй сезон — это его «сезон 1»), сопоставление только из меню.
- Плеер: в `watch_info` лежит `src`.
- Натив: не найдено.

### getFile (13888–13905) — как у videoseed (`media[0].file`, карта качеств).

### append (строки 13911–13977)   [вложена в: anilibria]
- Как у videoseed, с отличиями: `hash` включает `element.orig_title` (сериал: сезон, ':', серия, original_title, orig_title; фильм: original_title + orig_title); `hash_file` фильма = original_title + orig_title + title; `first` без `subtitles`: `{url, quality, timeline, title: element.title}`; playlist для сериала — все `items`; для фильма `[first]`.
- Хранилище: `online_view`.
- Плеер: `url`, `quality`, `timeline`, `title`, `playlist`; без `anime_skip`, без субтитров.

### anilibria.initSettings (13980–14024) — как у videoseed: компонент `online_mod_anilibria`, имя `AniLibria`, переключатель `online_mod_proxy_anilibria`.
### anilibria.hideSettings (14026–14028).

---

## Оглавление функций

| Блок | Строки |
|---|---|
| videoseed (+ search, extendChoice, reset, filter, destroy, parse, decode, extractVoices, filter, extractItems, parseSubs, filtred, getFile, append) | 11391–11905 |
| videoseed.initSettings / hideSettings | 11907–11955 |
| vibix (+ vibix_api_search, search, parseIFrame, xorDecrypt, binaryToUtf8, decrypt, sign/encode, getPage, extractVoices, filter, extractItems, parseSubs, filtred, getFile, append) | 11957–12590 |
| vibix.initSettings / hideSettings | 12592–12640 |
| redheadsound (+ decodeSecretToken, search/display/query_search/query_title_search/apiSearch, getPage, filter, filtred, getFile, append) | 12642–13059 |
| redheadsound.initSettings / hideSettings | 13061–13109 |
| cdnvideohub (+ search, parse, filter, filtred, extractItems, getStream, append) | 13111–13544 |
| cdnvideohub.initSettings / hideSettings | 13546–13594 |
| anilibria (+ search/display, getRelease, success, filter, extractItems, filtred, getFile, append) | 13596–13978 |
| anilibria.initSettings / hideSettings | 13980–14028 |

## Что не понял или не дочитал

- Дочитал весь диапазон 11391–14030 (строка 14030 — начало `anilibria2`, он не мой).
- redheadsound: `parse(str)` вызывается из `getPage` (строка 12882), но определения `parse` внутри `redheadsound` нет (между `destroy` и `filter`, строки 12939–12944, пусто). Другие `function parse` в файле (7164, 7608, 9057, 9779, 10529, 11074) вложены в другие балансеры. Значит, как это работает в плагине, не понял: по коду видно только вызов несуществующей в области видимости функции. Также `extract` в redheadsound — массив, `filtred` обходит его, но кто его заполняет — не видно.
- Строки 12738–12743 `display` redheadsound прочитаны (поля year/title/orig_title/link), пропусков нет.
- vibix: секреты (`auth`, `key`, `sign_key`, `domain`, подмена префикса iframe) в коде зашифрованы `Utils.decodeSecret`; значения не раскрывал. Что именно в них, не понял.
- `Utils.decodeSecret`, `component.*`, `playWithoutPreroll`, `skipOf` (1699, 2152) определены вне моего диапазона; `skipOf` глянул (строки 1699–1710).
- Натив: для videoseed, vibix, redheadsound, anilibria (v3) Java-аналогов не нашёл (grep по именам и адресам). cdnvideohub есть (`CdnVideoHub.java`, `CdnVideoHubRows.java`). `AniLibria*.java` соответствует `anilibria2`, не `anilibria` v3. Построчно методы нативе не сверял.
