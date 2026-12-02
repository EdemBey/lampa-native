# Опись online_mod.js, строки 6290–8902: kinobase, collaps, cdnmovies, filmix, showStatus, checkPro

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`. Натив: `/Users/banan/Developer/lampa-native-fork/app/src/local/lampanative`.

Общее для всех четырёх балансеров: каждый — функция-конструктор `(component, _object, config)`; внутри `network = new Lampa.Reguest()`, методы `search / extendChoice / reset / filter / destroy`, внутренние `filter()`, `filtred()`, `append()`. `component` — объект-«страница онлайна» (определён в другом диапазоне): через него идут `proxy(имя)`, `proxyLink(url, prox, prox_enc[, enc])`, `empty`, `emptyForQuery`, `loading`, `similars`, `filter`, `reset`, `saveChoice`, `watchView`, `contextmenu`, `append`, `start`, `parsePlaylist`, `processSubs`, `fixLink`, `fixLinkProtocol`, `getDefaultQuality`, `renameQualityMap`, `formatEpisodeTitle`, `getLastEpisode`, `uniqueNamesShortText`. Их тела не в моём диапазоне, я их не описываю.

Натив-поиск (grep по характерным словам) показал: для kinobase, collaps, cdnmovies в Java-файлах НЕТ ничего (grep по `kinobase`, `nextembed`, `kinogram`, `collaps`, `cdnmovies`, `sundb`, `sarnage`, `makePlayer`: совпадений нет; `Rezka.java` совпал только случайно: `initCDNMoviesEvents` — это событие сайта Rezka, и слово «collapsed» в комментарии). Для filmix есть `Filmix.java`, `FilmixRows.java`, `FilmixPrefs.java` (см. раздел filmix).

## Оглавление

| Имя | Строки |
|---|---|
| kinobase (балансер) и все его вложенные функции | 6290–6955 |
| kinobase.initSettings | 6957–7027 |
| kinobase.hideSettings | 7029–7031 |
| collaps (балансер) и вложенные | 7033–7400 |
| collaps.initSettings / hideSettings | 7402–7464 |
| cdnmovies (балансер) и вложенные | 7466–7991 |
| cdnmovies.initSettings / hideSettings | 7993–8041 |
| filmix (балансер) и вложенные | 8043–8700 |
| блок общих переменных (network$2, filmix_headers, api_url, dev_id, ping_auth) | 8702–8708 |
| showStatus | 8710–8721 |
| checkPro | 8723–8746 |
| filmix.initSettings | 8748–8896 |
| filmix.hideSettings | 8898–8900 |

---

# 1. kinobase (6290–6955)

### kinobase (строки 6290–6955)   [верхний уровень]
- Что делает: конструктор балансера Kinobase. Задаёт переменные состояния, зашифрованный скрипт-расшифровщик, методы поиска/фильтра и внутренние функции разбора страницы.
- Шаги (инициализация, 6291–6314):
  1. `network = new Lampa.Reguest()`, `extract = []`, `object = _object`, `select_title=''`, `is_playlist=false`, `quality_type=''`, `translation=''`.
  2. `prefer_mp4 = Lampa.Storage.field('online_mod_prefer_mp4') === true`; `file_type = prefer_mp4 ? 'mp4' : 'hls'`.
  3. `prox = component.proxy('kinobase')`. `host = prox ? 'https://kinobase.org' : Utils.kinobaseMirror()`; `ref = host + '/'`; `embed = ref`.
  4. `logged_in = !(prox || Lampa.Platform.is('android'))` (withCredentials включается только если нет прокси и не android).
  5. `user_agent = Utils.baseUserAgent()`; `check_cookie = Lampa.Storage.get('online_mod_kinobase_cookie','') + ''`; `prox_enc_stream = ''`.
  6. `decrypt = Utils.decodeSecret([...числовой массив ~2500 элементов...])` (6308): это строка JS-кода (по контексту в 6711 — к ней приписывают аргументы и делают `eval`, значит это начало вызова функции, расшифровывающей ответы сайта). Содержимое массива не расшифровывал, не переписываю.
  7. `filter_items = {}`; `choice = {season:0, voice:0}`.
- Сеть: см. подфункции.
- Хранилище: `online_mod_prefer_mp4` (чтение), `online_mod_kinobase_cookie` (чтение).
- Кто вызывает: фабрика балансеров в другом диапазоне (не в моих строках). Не искал.
- Натив: не найдено.

### kinobase.search (6321–6435)   [вложена в: kinobase]
- Что делает: ищет фильм/сериал на Kinobase по названию, выбирает подходящую карточку по названию и году или показывает список похожих.
- Шаги:
  1. `object = _object`; `select_title = object.search || object.movie.title`.
  2. Если `this.wait_similars` и `data && data[0].is_similars` — сразу `getPage(data[0].link)` (пользователь выбрал из похожих) и выход.
  3. `url = embed + 'search?query=' + encodeURIComponent(component.cleanTitle(select_title))`.
  4. `cookie = check_cookie`. Заголовки (только android): Origin=host, Referer=ref, User-Agent=user_agent, Cookie=cookie; иначе `{}`.
  5. Если `prox`: строка `prox_enc_page` = `param/Origin=…/param/Referer=…/param/User-Agent=…/` (значения через encodeURIComponent; Referer получает `ref` + `/`, т. е. `https://…//`; Origin тоже + `/`), её копия сохраняется в `prox_enc_stream` (без Cookie), затем к `prox_enc_page` добавляется `param/Cookie=…/`.
  6. `network.clear()`, `network.timeout(10000)`, `network.native(component.proxyLink(url, prox, prox_enc_page), …, dataType 'text', withCredentials: logged_in, headers)`.
  7. В успехе: убирает `\n`. Если `object.movie.number_of_seasons` — ищет регэкспом `<div class="title"><a href="/(serial|tv_show)/…">…</a></div>`, иначе `/film/…`.
  8. `search_date = object.search_date || (!object.clarification && (release_date || first_air_date || last_air_date)) || '0000'`; `search_year` = первые 4 символа.
  9. Если ссылки найдены: для каждой — `year` из `^(.*)\((\d{4})\)$` в `title`-атрибуте или тексте `<a>`; элемент `{year, title, link}`.
  10. Фильтр карточек: (а) если есть `select_title` — оставить те, где `component.containsTitle(c.title, select_title)`; если остались — `is_sure = true`. (б) Если карточек больше 1 и есть `search_year`: оставить с годом == search_year; если таких нет — с годом в окне (search_year-2, search_year+2) (т. е. ±1); если что-то нашлось — взять.
  11. Если ровно одна карточка и `is_sure`: если у неё и у поиска есть год — `is_sure` = год в (search_year-2, search_year+2); если ещё sure — `is_sure` = `component.equalTitle(cards[0].title, select_title)`.
  12. Если одна карточка и sure → `getPage(cards[0].link)`. Иначе если `items.length` — `wait_similars = true`, каждому `is_similars = true`, `component.similars(items)`, `component.loading(false)`. Иначе `component.emptyForQuery(select_title)`.
  13. Если ссылок нет, но в тексте есть `/recaptcha/api.js` или `form action="/check?` — показать капчу: при прокси `component.empty(Lampa.Lang.translate('online_mod_captcha_proxy'))`, без прокси `component.empty(translate('online_mod_captcha_address') + embed)`. Иначе `emptyForQuery`.
  14. Ошибка сети: `component.empty(network.errorDecode(a, c))`.
- Сеть: GET `host/search?query=<очищенное название>`; заголовки Origin, Referer, User-Agent, Cookie (по именам, только android; с прокси — как `param/…` в пути прокси `component.proxyLink`). Таймаут 10 с. Прокси — `component.proxy('kinobase')`.
- Хранилище: нет.
- Экран: список похожих (`component.similars`), пустой экран с текстами `online_mod_captcha_proxy`, `online_mod_captcha_address` (их русский текст в моём диапазоне не задан).
- Кто вызывает: компонент (вне диапазона).
- Натив: не найдено.

### kinobase.extendChoice (6437–6439)   [вложена в: kinobase] — `Lampa.Arrays.extend(choice, saved, true)`: подмешивает сохранённый выбор.

### kinobase.reset (6445–6454)   [вложена в: kinobase]
- Что делает: сбрасывает фильтр. Шаги: `component.reset()`; `choice = {season:0, voice:0}`; `filter()`; `append(filtred())`; `component.saveChoice(choice)`.

### kinobase.filter (6463–6469)   [вложена в: kinobase]
- Применить выбор в фильтре: `choice[a.stype] = b.index`; `component.reset()`; `filter()`; `append(filtred())`; `component.saveChoice(choice)`.

### kinobase.destroy (6475–6478)   [вложена в: kinobase] — `network.clear()`, `extract = null`.

### filter (6480–6524)   [вложена в: kinobase]
- Что делает: строит списки «сезон» и «озвучка» для панели фильтра.
- Шаги: 1. `filter_items = {season:[], voice:[]}`. 2. Если `is_playlist`: для каждого элемента `extract` с `playlist` или `folder` — добавить в `season` его `title || comment || ''`. 3. Если `filter_items.season[choice.season]` нет — `choice.season = 0`. 4. Если `is_playlist`: для каждого элемента `extract`: если есть `playlist||folder` и индекс == choice.season — по каждому эпизоду с `file` разобрать `component.parsePlaylist(eps.file)` и собрать уникальные `voice`; если элемент без плейлиста, но с `file` — собрать голоса из него. 5. Если `filter_items.voice[choice.voice]` нет — `choice.voice = 0`. 6. `component.filter(filter_items, choice)`.
- Кто вызывает: reset, filter, getPage (после extractData).

### filtred (6526–6578)   [вложена в: kinobase]
- Что делает: из `extract` делает список элементов для показа с учётом выбранного сезона и озвучки.
- Шаги:
  1. Если `is_playlist`: `playlist = extract`, `season = object.movie.number_of_seasons && 1`. Если `extract[choice.season]` имеет `playlist||folder` — взять его как список, `season = parseInt(title||comment)`, если NaN — 1.
  2. Для каждого `eps` (с индексом): `items = extractItems(eps.file, filter_items.voice[choice.voice])`; если пусто — пропустить.
  3. `title = eps.title||eps.comment||''`; `alt_voice` = `\d+ серия (.*)$` из title; `info = items[0].voice || alt_voice[1].trim() || translation`; если `info == title` — `info = ''`.
  4. Если `season` (сериал): `episode = parseInt(title)`, NaN → `index+1`; элемент `{title: component.formatEpisodeTitle(season, null, title), quality: items[0].quality + 'p' + (quality_type ? ' - ' + quality_type : ''), info: info ? ' / '+info : '', season, episode, file: eps.file, voice: items[0].voice, subtitles: parseSubs(eps.subtitle)}`.
  5. Иначе (фильм в плейлисте): `{title: title || select_title, quality…, info…, file, voice, subtitles}`.
  6. Если не плейлист: `filtred = extract` (готовые элементы из extractData).

### parseSubs (6580–6590)   [вложена в: kinobase]
- Из строки субтитров: пусто → `false`. Иначе `component.parsePlaylist(str)` → для каждого `{label: item.label, url: component.processSubs(component.proxyLink(item.links[0]||'', prox, prox_enc_stream))}`. Пустой список → `false`.

### extractData (6597–6642)   [вложена в: kinobase]
- Что делает: из расшифрованного объекта `vod` и HTML страницы берёт качество/перевод и решает, плейлист это или один файл.
- Шаги: 1. Из HTML страницы: `<li><b>Качество:</b>([^<,]+)</li>` → `quality_type`; `<li><b>Перевод:</b>([^<,]+)</li>` → `translation`. 2. `pl = vod.file` как JSON-массив (`Lampa.Arrays.decodeJson(vod.file, [])`). 3. Если массив непустой: `extract = pl; is_playlist = true`. 4. Иначе если `vod.file` строка: `subtiles = parseSubs(vod.subtitle)`; `component.parsePlaylist(file)` → по голосам (ключ `item.voice||''`) берётся максимальное качество (число из `\d\d\d+` в label); для каждого голоса элемент `{title: voice||translation||select_title, quality: q+'p'+(quality_type?' - '+quality_type:''), info:'', file, voice, subtitles}`; `extract = found; is_playlist = false`. 5. Иначе `component.emptyForQuery(select_title)`.

### getUrlWithParams (6644–6656)   [вложена в: kinobase]
- `url = component.fixLink(url, ref)`; для каждого параметра добавляет `Lampa.Utils.addUrlComponent(url, enc(name)=enc(value))`.

### searchMovieUrl (6658–6669)   [вложена в: kinobase]
- Ищет в HTML регэкспом `<script src="([^"]*/movie.js\b[^"]*)"`; пропускает те, что внутри HTML-комментария (`<!--` позже, чем `-->` перед совпадением). Возвращает первый подходящий адрес или `''`.

### getPage (6671–6803)   [вложена в: kinobase]
- Что делает: открывает страницу фильма и тремя запросами (страница → movie.js → user_data → vod) получает зашифрованные данные, расшифровывает их встроенным скриптом и показывает список.
- Шаги:
  1. `url = component.fixLink(url, ref)`; `cookie = (check_cookie ? check_cookie + '; ' : '') + 'player_type=new; file_type=' + file_type`.
  2. Заголовки (android): Origin=host, Referer=url, User-Agent, Cookie=cookie. Для прокси: `param/Origin=…/param/Referer=<url>/` → копируется в `prox_enc_stream`, затем добавляются `param/User-Agent=…/param/Cookie=…/`.
  3. Запрос 1: GET страницы (таймаут 10 с). Из текста (без `\n`): `var MOVIE_ID = (\d+);`, `var PLAYER_CUID = "…";`, `var IDENTIFIER = "…";`, два `<script>` с `var IMAGES_URL =` и `var MOVIE_ID =`, адрес `movie.js` через searchMovieUrl.
  4. Если всё найдено (MOVIE_ID, PLAYER_CUID, IDENTIFIER, MOVIE_ID_SCRIPT, MOVIE_URL): `SCRIPTS` = два скрипта в порядке их появления на странице (если IMAGES_URL-скрипта нет — `[MOVIE_ID_SCRIPT, '']`); если оба одинаковы — второй `''`.
  5. Запрос 2: GET `movie.js` (`component.fixLink(MOVIE_URL, ref)`).
  6. Выполняет `(0, eval)(decrypt + [JSON.stringify(decodeHtml(SCRIPTS[0])), JSON.stringify(decodeHtml(SCRIPTS[1])), JSON.stringify(script||''), JSON.stringify('new'), JSON.stringify(file_type)].join(',') + ');')` в try/catch; результат `params`. Берёт `params.user.url`; нет — `component.empty('No user_url')`.
  7. Запрос 3: GET `user_url` + параметры `params.user.params` + `_=Date.now()` (через getUrlWithParams; по умолчанию `/user_data`). Если ответ с `data.error` — капча (те же тексты что в search). Если пусто — emptyForQuery.
  8. Из ответа тем же eval с добавленными `JSON.stringify(data)` получает `_params`. Если `data.allow_watch != null && !data.allow_watch` — `Lampa.Noty.show(translate('online_mod_blockedlink') + (data.client_country ? ': ' + data.client_country : ''))` + emptyForQuery. Если нет `_params.vod` — `Noty.show(translate('online_mod_nolink'))` + emptyForQuery.
  9. `vod_url = _params.vod.url`; нет — `component.empty('No vod_url')`. Запрос 4: GET `vod_url` + `_params.vod.params` + `_=Date.now()` (по умолчанию `/vod/<MOVIE_ID>`).
  10. Ответ `files` расшифровывается eval-ом ещё раз (аргументы + `JSON.stringify(files)`), `component.loading(false)`, `extractData(params.player, str)`, `filter()`, `append(filtred())`.
  11. Все запросы: `dataType:'text'`, `withCredentials: logged_in`, `headers`; ошибки → `component.empty(network.errorDecode(a, c))`; прокси `component.proxyLink(…, prox, prox_enc_page)`.
- Сеть: 4 GET-запроса подряд с `network.clear()`+`timeout(10000)`. Ключ расшифровки — в зашифрованном массиве `decrypt` (не переписываю).
- Кто вызывает: search (6326 и 6413).
- Натив: не найдено.

### extractItems (6812–6853)   [вложена в: kinobase]
- Что делает: из строки потоков (формат Playerjs) делает список вариантов качества.
- Шаги: 1. Пусто → `[]`. 2. `list = component.parsePlaylist(str)`. 3. Если задан `voice`: оставить с `el.voice == voice`; если таких нет — оставить те, у которых `voice` не определён. 4. Для каждого: `{label, voice, quality: число из (\d\d\d+) или NaN, file: component.proxyLink(item.links[0]||'', prox, prox_enc_stream)}`. 5. Сортировка: качество по убыванию, при равенстве label по убыванию. 6. Любая ошибка → `[]`.

### getStream (6855–6874)   [вложена в: kinobase]
- Берёт `extractItems(element.file, element.voice)`; если есть — `file = items[0].file` (лучшее), `quality = {label: file}` по всем. Пишет `element.stream`, `element.qualitys`. Возвращает `{file, quality}`.

### append (6880–6954)   [вложена в: kinobase]
- Что делает: рисует список серий/файлов и вешает по Enter запуск плеера.
- Шаги:
  1. `component.reset()`; `viewed = Lampa.Storage.cache('online_view', 5000, [])`; `last_episode = component.getLastEpisode(items)`.
  2. Для каждого элемента: если сезон — `translate_episode_end = last_episode`, `translate_voice = filter_items.voice[choice.voice]`.
  3. `hash = Lampa.Utils.hash(сезон ? [season, season>10 ? ':' : '', episode, original_title].join('') : original_title)`; `view = component.watchView(element, hash, items)`.
  4. `item = Lampa.Template.get('online_mod', element)`; `hash_file = hash(сезон ? [season, ':'-если>10, episode, original_title, element.title, 'kinobase'].join('') : original_title + element.quality + 'kinobase')`.
  5. `element.timeline = view`; в item добавляет `Lampa.Timeline.render(view)`; если есть `Lampa.Timeline.details` — добавляет в `.online__quality` `details(view, ' / ')`.
  6. Если `hash_file` есть в `viewed` — добавляет иконку звезды `<div class="torrent-item__viewed">` (шаблон `icon_star`).
  7. По `hover:enter`: если `object.movie.id` — `Lampa.Favorite.add('history', object.movie, 100)`; `getStream(element)`; если `element.stream` — `first = {url: component.getDefaultQuality(element.qualitys, element.stream), quality: component.renameQualityMap(element.qualitys), subtitles, timeline, title: сезон ? element.title : select_title + (element.title == select_title ? '' : ' / ' + element.title)}`. Если сезон — для всех элементов `getStream` и в плейлист `{url, quality, subtitles, timeline, title}`; иначе плейлист = `[first]`. Если плейлист длиннее 1 — `first.playlist = playlist`. Вызов `playWithoutPreroll(first, playlist)`. Если `hash_file` не в `viewed` — добавить, добавить звезду, `Lampa.Storage.set('online_view', viewed)`. Если `stream` пуст — `Noty.show(translate('online_mod_nolink'))`.
  8. `component.append(item)`; `component.contextmenu({item, view, viewed, hash_file, element, file: call => call(getStream(element))})`. В конце `component.start(true)`.
- Хранилище: `online_view` (чтение и запись, кэш на 5000).
- Плеер: url (лучшее/выбранное качество), quality (карта), subtitles, timeline, title, playlist.
- Экран: строка из шаблона `online_mod`, таймлайн, звезда «просмотрено», сообщение `online_mod_nolink`.
- Натив: не найдено.

### kinobase.initSettings (6957–7027)
- Что делает: создаёт раздел настроек «Kinobase» в Lampa.SettingsApi. Если компонент `online_mod_kinobase` уже есть — выходит.
- Шаги: 1. `addComponent({component:'online_mod_kinobase', icon: svg sprite-settings, name:'Kinobase'}); addParam` в `online_mod` — кнопка-папка `online_mod_kinobase_settings` с иконкой и названием, по onChange открывает `Settings.create('online_mod_kinobase', {onBack → Settings.create('online_mod')})`. 2. Параметры в `online_mod_kinobase`: `online_mod_proxy_kinobase` (trigger, default false, название = translate('online_mod_proxy_balanser') + ' Kinobase'); `online_mod_kinobase_mirror` (input, default '', placeholder translate('settings_cub_not_specified'), название translate('online_mod_kinobase_mirror')); `online_mod_kinobase_cookie` (input, default '', то же, название translate('online_mod_kinobase_cookie')).
- Хранилище: ключи `online_mod_proxy_kinobase`, `online_mod_kinobase_mirror`, `online_mod_kinobase_cookie`.
- Натив: не найдено.

### kinobase.hideSettings (7029–7031) — скрывает `[data-component="online_mod_kinobase"]` в переданном `body`.

---

# 2. collaps (7033–7400)

### collaps (7033–7400)   [верхний уровень]
- Что делает: конструктор балансера Collaps. Ищет по kp/imdb id на встраиваемых плеерах, из ответа достаёт JSON `makePlayer({...})`.
- Шаги (инициализация 7034–7072):
  1. `network`, `extract = {}`, `object`, `select_title=''`.
  2. `prefer_http = Storage.field('online_mod_prefer_http') === true`; `prefer_dash = !!(config && config.prefer_dash)`; `lampa_player = Storage.field('online_mod_collaps_lampa_player') === true`.
  3. `prox = component.proxy('collaps')`; `base = 'api.nextembed.ws'`; `host = 'https://' + base`; `ref = host + '/'`; `user_agent = Utils.baseUserAgent()`.
  4. `embed = (prefer_http ? 'http:' : 'https:') + '//api.nextembed.ws/embed/'`; `embed2 = … '//api.kinogram.best/embed/'`.
  5. Прокси-строки: если `prox`: `prox_enc = 'param/User-Agent=…/'`; `prox_enc_stream = prox_enc` (копия до добавлений); затем в `prox_enc` добавляется `ip/`, в `prox_enc_stream` — `param/Origin=<host>/` и `param/Referer=<ref>/`.
  6. `net_method = lampa_player ? 'silent' : 'native'`.
  7. `play_headers` = если нет прокси, не lampa_player и android: `{User-Agent, Origin: host, Referer: ref}`; иначе `{}`.
  8. `filter_items = {}`; `choice = {season:0, voice:0}`.
- Хранилище: `online_mod_prefer_http`, `online_mod_collaps_lampa_player`.
- Натив: не найдено.

### collaps_api_search (7074–7100)   [вложена в: collaps]
- Что делает: GET по `embed + api` на nextembed; при ошибке (не «404 видео недоступно») пробует запасной `embed2 + api` на kinogram.
- Шаги: 1. `network.clear(); timeout(10000)`; `network[net_method](component.proxyLink(embed + api, prox, prox_enc, 'enc2t'), …, dataType 'text', headers play_headers)`. 2. Успех → `callback(str||'')`. 3. Ошибка: если статус 404 и (нет `responseText` или в нём «видео недоступно») → `callback('')`. 4. Иначе повторный запрос на `embed2 + api` (те же параметры). Во втором: если (404 и (нет тела или «видео недоступно»)) или (статус 0 и statusText != 'timeout') → `callback('')`; иначе `error(network.errorDecode(a, c))`.
- Сеть: GET `https://api.nextembed.ws/embed/<kp|imdb>/<id>` (http если prefer_http), затем `https://api.kinogram.best/embed/…`; заголовки User-Agent, Origin, Referer (только android без прокси и без lampa_player); с прокси — enc `param/User-Agent=…/ip/` и четвёртый аргумент proxyLink `'enc2t'`. Таймаут 10 с. Метод `silent` если включён плеер Lampa, иначе `native`.
- Кто вызывает: collaps.search (7112, 7114).
- Натив: не найдено.

### collaps.search (7107–7119)   [вложена в: collaps]
- Шаги: `object = _object`; `select_title`; `error = component.empty.bind(component)`; `api = (+kinopoisk_id ? 'kp/' : 'imdb/') + kinopoisk_id`. `collaps_api_search(api, str → …)`: если ответ непустой — `parse(str)`; иначе если не `object.clarification`, есть `object.movie.imdb_id` и `kinopoisk_id != imdb_id` — второй запрос `imdb/<imdb_id>`; пусто → `emptyForQuery(select_title)`.

### collaps.extendChoice (7121–7123), collaps.reset (7129–7138), collaps.filter (7147–7153), collaps.destroy (7159–7162) — те же, что у kinobase (extend; сброс choice `{season:0,voice:0}`; фильтр по `a.stype`/`b.index` с перерисовкой и saveChoice; destroy = `network.clear()`, `extract=null`).

### parse (7164–7186)   [вложена в: collaps]
- `component.loading(false)`; убирает `\n`; ищет `makePlayer(({.*?}));`; JSON-объект считывает через `(0, eval)('"use strict"; (' + find[1] + ');')`. Если получилось: `extract = json`; если `extract.playlist.seasons` — сортирует по `season`; `filter(); append(filtred())`. Иначе `emptyForQuery(select_title)`.

### filter (7192–7206)   [вложена в: collaps]
- Если есть `extract.playlist.seasons` — для каждого сезона в `season` список `translate('torrent_serial_season') + ' ' + season.season`. Если `choice.season` выходит за список — 0. `component.filter(filter_items, choice)`. Озвучек нет (`voice` пуст).

### fixUrl (7208–7217)   [вложена в: collaps]
- `url = url||''`; если `url && add` — к url приписывает `atob('JnZw')` (то есть `&vp`; декодировано из base64); затем `component.fixLinkProtocol(url, prefer_http, true)`.

### filtred (7224–7316)   [вложена в: collaps]
- Что делает: из `extract` собирает элементы списка.
- Шаги:
  1. Если есть `extract.playlist`: для сезона с индексом `choice.season` — по каждой серии: `audio_tracks` = `[{language: name}]` из `episode.audio.names`; `audio_infos` = имена с порядком `episode.audio.order[index]` (нет — 1000), сортировка по порядку; `audio_names` без пустых и `'delete'`. `file = fixUrl(prefer_dash && (episode.dasha || episode.dash) || episode.hls || '', true)`. Элемент `{title: episode.title, quality: '360p ~ ' + (prefer_dash ? '1080p' : '720p'), info: audio_names.length ? ' / ' + component.uniqueNamesShortText(audio_names, 80) : '', season: season.season, episode: parseInt(episode.episode), file: component.proxyLink(file, prox, prox_enc_stream), subtitles: episode.cc ? [{label: c.name, url: component.processSubs(component.proxyLink(fixUrl(c.url||''), prox, prox_enc_stream))}] : false, audio_tracks: …|false}`.
  2. Иначе если `extract.source` (фильм): считает `max_quality` из `extract.qualityByWidth` (значения > 720 обнуляются, если не prefer_dash); так же `audio_tracks/audio_names`; `file = fixUrl(prefer_dash && (source.dasha||source.dash) || source.hls || '', true)`; элемент `{title: extract.title || select_title, quality: max_quality ? max_quality+'p' : '360p ~ …', info, file: proxyLink(...), subtitles из source.cc, audio_tracks}`.

### append (7322–7399)   [вложена в: collaps]
- Тот же шаблон, что у kinobase, отличия: `hash_file = hash(сезон ? [season, ':'>10, episode, original_title, element.title].join('') : original_title + 'collaps')`; нет `translate_voice`.
- По `hover:enter(event, options)`: `Favorite.add('history', movie, 100)` при `movie.id`; если `element.file`: `first = {anime_skip: skipOf(element), url: component.getDefaultQuality(null, element.file), subtitles, translate: {tracks: element.audio_tracks}, timeline, title (как у kinobase), headers: play_headers}`; для сериала плейлист из всех (`anime_skip: skipOf(elem)`, url, subtitles, translate.tracks, timeline, title, headers); если >1 — `first.playlist`. Если `options.runas` — `Lampa.Player.runas(options.runas)`; иначе если `lampa_player` — `Lampa.Player.runas('lampa')`. `playWithoutPreroll(first, playlist)`. Отметка «просмотрено» как у kinobase. Нет файла → `Noty online_mod_nolink`.
- Контекстное меню: `file: call => call({file: element.file})`.
- Плеер: url, subtitles, translate.tracks (дорожки аудио `{language}`), timeline, title, headers (User-Agent, Origin, Referer на android без прокси), anime_skip (из `skipOf`, функция не в моём диапазоне), playlist.
- Хранилище: `online_view`.
- Натив: не найдено.

### collaps.initSettings (7402–7460) — раздел «Collaps» (`online_mod_collaps`): папка-кнопка `online_mod_collaps_settings`; если `show_all` — trigger `online_mod_proxy_collaps` (название translate('online_mod_proxy_balanser') + ' Collaps'); всегда trigger `online_mod_collaps_lampa_player` (default false, название translate('online_mod_collaps_lampa_player')).
### collaps.hideSettings (7462–7464) — скрывает `[data-component="online_mod_collaps"]`.

---

# 3. cdnmovies (7466–7991)

### cdnmovies (7466–7991)   [верхний уровень]
- Что делает: конструктор балансера CDNMovies: берёт iframe-страницу плеера по kp/imdb id, из неё `Playerjs({...})`, расшифровывает `file`.
- Шаги (инициализация 7467–7505):
  1. `prefer_http`, `prefer_mp4` из `online_mod_prefer_http`, `online_mod_prefer_mp4`.
  2. `prox = component.proxy('cdnmovies')`. `host = Utils.decodeSecret([...22 числа...])` (адрес сайта закодирован; не раскрываю); `ref = host + '/'`.
  3. `user_agent` — фиксированная строка Android Chrome 121 («Mozilla/5.0 (Linux; Android 10; K; client) … Chrome/121.0.6167.178 Mobile Safari/537.36»).
  4. `headers` (только android): Origin=host, Referer=ref, User-Agent. Для прокси `prox_enc` = `param/Origin/Referer/User-Agent`.
  5. `embed_host = 'https://cdnmovies-stream.online'`; `embed = embed_host + '/'`; `prox_enc2` = `param/Origin=<embed_host>/param/Referer=<embed>/param/User-Agent=…/` (если прокси) — для потоков.
  6. `choice = {season:0, voice:0, voice_name:''}`.
- Натив: не найдено.

### cdn_api_search (7507–7534)   [вложена в: cdnmovies]
- Что делает: GET `embed + api` (на cdnmovies-stream.online), как текст.
- Шаги: 1. Ошибка: если (статус 404 или 403) и (нет тела, или в нём `<title>Not Found</title>`, или «Не найдено!», или «Контент не найден или недоступен в вашем регионе!») либо (статус 0 и statusText != 'timeout') — `callback('')`; иначе `error(network.errorDecode(a, c))`. 2. Временно ставит `<meta name="referrer">` в `head` в значение `origin` (если мета нет — запоминает `'never'`), делает запрос `network.native(component.proxyLink(embed + api, prox, prox_enc), …, dataType 'text', headers)` с `timeout(10000)`, затем возвращает прежнее значение referrer.
- Сеть: GET `https://cdnmovies-stream.online/<kinopoisk|imdb>/<id>/iframe`; заголовки Origin, Referer, User-Agent (android); прокси `component.proxy('cdnmovies')`.

### cdnmovies.search (7542–7561)
- `api = (+kinopoisk_id ? 'kinopoisk/' : 'imdb/') + kinopoisk_id + '/iframe'`; `cdn_api_search`: `parse(str, fallback)`, где fallback — если не `object.clarification`, есть `imdb_id` и `kinopoisk_id != imdb_id` — второй запрос `imdb/<imdb_id>/iframe`, иначе `component.emptyForQuery(select_title)`.

### cdnmovies.extendChoice (7563), reset (7571–7581, choice включает `voice_name:''`), filter (7590–7597: если `a.stype == 'voice'` — запоминает `choice.voice_name = filter_items.voice[b.index]`), destroy (7603–7606) — как у остальных.

### parse (7608–7630)   [вложена в: cdnmovies]
- Убирает `\n`; ищет `Playerjs(({.*?}));`; берёт объект через `(0, eval)('"use strict"; (function(){ return ' + … + '; })();')`. `player = json.file && decode(json.file)`; `video = JSON.parse(player)` (в try). Если `video` — непустой массив: `component.loading(false)`, `extract = video`, `filter()`, `append(filtred())`; иначе вызов `empty()`.

### decode (7632–7660)   [вложена в: cdnmovies]
- Что делает: расшифровывает поле `file` Playerjs, если оно начинается с `#`.
- Шаги: 1. Если не начинается с `#` — вернуть как есть. 2. `enc(str)` = base64 от `encodeURIComponent(str)` с разворотом `%XX`→символ; `dec(str)` — обратная. 3. `trashList` — 5 фиксированных «мусорных» строк (в коде, не переписываю); `x = data.substring(2)` (отбрасывает `#2`); для каждой «мусорной» строки вырезает `'//' + enc(trash)` из `x`. 4. `x = dec(x)` (base64 → UTF-8); при ошибке `x = ''`. Возвращает `x`.

### extractItemsPlaylist (7668–7695)   [вложена в: cdnmovies]
- Из строки плейлиста: `component.parsePlaylist(str)` → для каждого: качество из `(\d\d\d+)`; ссылка `item.links[0]`; замена `/sundb.coldcdn.xyz/` на `/sundb.nl/`; `component.fixLinkProtocol(link, prefer_http, true)`; если `prefer_mp4` — убрать `:hls:manifest.m3u8` в конце у `.mp4`; `file: component.proxyLink(link, prox, prox_enc2)`. Сортировка по качеству, затем label по убыванию. Ошибка → `[]`.

### parseStream (7702–7720)   [вложена в: cdnmovies]
- По `itemsExtractor(str, url)`: если есть — `file = items[0].file`, `quality = {label:file}`; при успехе `element.stream`, `element.qualitys`, `call(element)`; иначе `error()`.

### getStream (7727–7745)   [вложена в: cdnmovies]
- Если `element.stream` уже есть — `call(element)`. Если `file` начинается с `[` — `parseStream(…, extractItemsPlaylist, url, '')`. Иначе: та же замена `sundb.coldcdn.xyz → sundb.nl`, `fixLinkProtocol`, `prefer_mp4`-замена; `element.stream = component.proxyLink(url, prox, prox_enc2)`, `qualitys = false`; пустой url → `error()`.

### filter (7751–7798)   [вложена в: cdnmovies]
- Строит `season` и `voice`. Сезоны — элементы `extract` с `folder`; `title = title||comment||''`; номер `season_num = parseInt(первое число в title)`; сортировка по номеру, затем по title. `choice.season` выходит за пределы → 0. Голоса — заголовки вложенных папок (`v.title||v.comment`) внутри эпизодов выбранного сезона, уникальные. `choice.voice` вне списка → 0. Если задан `choice.voice_name`: ищет его индекс; нет — `choice.voice = 0`, иначе подставляет найденный индекс. `component.filter(filter_items, choice)`.

### parseSubs (7800–7812)   [вложена в: cdnmovies]
- Как у kinobase, но со ссылкой: замена `sundb.coldcdn.xyz → sundb.nl`, `fixLinkProtocol(link, prefer_http, true)`, `proxyLink(link, prox, prox_enc2)`, `processSubs`.

### filtred (7819–7888)   [вложена в: cdnmovies]
- Для каждого элемента `extract`: если есть `folder` и его title == выбранный сезон — по эпизодам с `folder` ищет озвучку, совпадающую с выбранной и с `file`: если `file` содержит `//sarnage.cc/` — помечает «битым» (`found_broken`), иначе берёт; элемент `{title: component.formatEpisodeTitle(season_num, episode_num), quality: '360p ~ 1080p', info: ' / ' + Lampa.Utils.shortText(voice, 50), season, episode, file: v.file, subtitles: parseSubs(v.subtitle)}`. Если рабочей нет, но есть «битая» — берёт её. Если у элемента нет `folder` (фильм) — `{title: data.title||data.comment||select_title, quality:'360p ~ 1080p', info:'', file, subtitles}`.

### append (7895–7990)   [вложена в: cdnmovies]
- Как у kinobase, отличия: `hash_file = hash(сезон ? [season, ':'>10, episode, original_title, filter_items.voice[choice.voice]].join('') : original_title + element.title)`; по Enter ставит `element.loading` (защита от двойного нажатия), `getStream` (асинхронно). После получения: `first = {url: getDefaultQuality(qualitys, stream), quality: renameQualityMap(qualitys), subtitles, timeline, title}`. Если сериал и `Lampa.Platform.version` — плейлист, где остальные серии — «ленивые» ячейки `{url: function(call){ getStream(elem, …) заполняет cell.url, quality, subtitles; call() }, timeline, title}` (при ошибке `cell.url=''`); `playWithoutPreroll(first, playlist)`; иначе `playWithoutPreroll(first, [first])`. Отметка «просмотрено». Нет потока → `Noty online_mod_nolink`. Контекстное меню: `file: call => getStream(..., e => call({file: e.stream, quality: e.qualitys}))`.
- Плеер: url, quality, subtitles, timeline, title, playlist с ленивыми url-функциями.

### cdnmovies.initSettings (7993–8037) — раздел «CDNMovies» (`online_mod_cdnmovies`): папка-кнопка `online_mod_cdnmovies_settings`; trigger `online_mod_proxy_cdnmovies` (default false).
### cdnmovies.hideSettings (8039–8041) — скрывает `[data-component="online_mod_cdnmovies"]`.

---

# 4. filmix (8043–8700) и общие функции после него (8702–8746)

Натив для filmix: `Filmix.java` (балансер: search, post, ceiling, вход по коду), `FilmixRows.java` (адреса, выбор карточки, строки, потолок качества, статус), `FilmixPrefs.java` (23 строки, хранилище; не читал содержимое). Путь «abuse» (второй прокси-токен, подмена `/s/…/`) в нативе не включается: так сказано в комментарии `FilmixRows.java:16`.

### filmix (8043–8700)   [верхний уровень]
- Что делает: конструктор балансера Filmix. Ищет фильм через API приложения Filmix (запасной путь — поиск по сайту), берёт `player_links` поста и показывает озвучки/серии с ограничением качества по тарифу.
- Шаги инициализации (8044–8108):
  1. `network`, `extract = {}`, `object`, `debug = !!(config && config.debug)`.
  2. Три прокси: `prox = component.proxy('filmix')` (API), `prox2 = component.proxy('filmix_site')` (поиск по сайту), `prox3 = component.proxy('filmix_abuse')`.
  3. `host = Utils.filmixHost()`, `ref = host + '/'`, `site = ref`, `user_agent = Utils.baseUserAgent()`, `embed = Utils.filmixAppHost() + '/api/v2/'`.
  4. `headers` (android): `User-Agent: Utils.filmixUserAgent()`; иначе `{}`. Если `prox` — `prox_enc = 'param/User-Agent=<filmixUserAgent>/'`.
  5. `headers2` (для сайта): на android Origin=host, Referer=ref, User-Agent=user_agent, `X-Requested-With: XMLHttpRequest`; не на android — только `X-Requested-With`. Если `prox2` — `prox2_enc` = `param/Origin/Referer/User-Agent`.
  6. `prefer_http` из `online_mod_prefer_http`. `choice = {season:0, voice:0, voice_name:''}`.
  7. `secret = ''`, `secret_url = ''` (для пути abuse).
  8. Если нет `window.mod_filmix` — создаёт `{max_qualitie: 480, is_max_qualitie: false}` (глобальный потолок качества: 480 до проверки профиля).
  9. `token = Storage.get('filmix_token','') + ''`; `dev_token = Utils.filmixToken(Utils.randomHex(16), token || 'aaaabbbbccccddddeeeeffffaaaabbbb')` (запасной токен-заглушка в коде); `abuse_token = prox3 ? Utils.filmixToken(Utils.randomHex(16), <та же заглушка>) : ''`.
- Хранилище: `online_mod_prefer_http` (чтение), `filmix_token` (чтение).
- Кто вызывает: фабрика (вне диапазона).
- Натив: `Filmix.java` / `FilmixRows.java`.

### decodeSecretToken (8092–8097)   [вложена в: filmix]
- Заглушка: сразу вызывает `callback()` и выходит (всё тело — блок с `return`). Раньше, видимо, расшифровывал токен; сейчас ничего не делает.

### filmix.search (8115–8247)   [вложена в: filmix]
- Что делает: ищет по названию (без kp/imdb id), выбирает карточку или показывает список похожих.
- Шаги:
  1. `object = _object`; `select_title = object.search || object.movie.title`. Если `this.wait_similars` и `data && data[0].is_similars` — `find(data[0].id)` и выход.
  2. `search_date`/`search_year` как у kinobase (`object.search_date || (!clarification && (release_date||first_air_date||last_air_date)) || '0000'`).
  3. `orig_titles` = названия из `object.movie.alternative_titles.results[].title` + `original_title` + `original_name` (если есть).
  4. `clean_title = component.cleanTitle(select_title)` с заменой каждого числа из 4+ цифр на `+<число>`; затем, если у фильма есть год (`object_year`, из release_date/first_air_date/last_air_date) — в конце `' +<год>'` заменяется на `' <год>'`.
  5. `display(json)`: если массив непустой — каждой карточке `orig_title = original_title || original_name`; если нет `year` и есть `alt_name` — год = последний кусок `alt_name.split('-')`. Фильтры: (а) если есть `orig_titles` — оставить где `component.containsAnyTitle([orig_title, title], orig_titles)`, и если что-то осталось — `is_sure = true`; (б) если есть `select_title` — оставить где `containsAnyTitle([title, orig_title], [select_title])`, `is_sure = true`; (в) если карточек >1 и есть `search_year`: год == search_year; нет — год в (search_year-2, search_year+2); если нашлись — взять.
  6. Если ровно одна и `is_sure`: если у обоих есть год — `is_sure` = год в (search_year-2, +2); если ещё sure — `is_sure = equalAnyTitle([orig_title,title], orig_titles)` ИЛИ `equalAnyTitle([title, orig_title], [select_title])`.
  7. Одна и sure → `find(cards[0].id)`. Иначе если `json.length` — `wait_similars = true`, каждой карточке `is_similars = true`, `seasons_count = last_episode.season`, `episodes_count = last_episode.episode`; `component.similars(json)`; `component.loading(false)`. Иначе `emptyForQuery`.
  8. `siteSearch()`: GET `site + 'api/v2/suggestions?search_word=' + enc(clean_title)` (таймаут 15 с, `component.proxyLink(url, prox2, prox2_enc, 'enc2t')`, заголовки headers2); успех — `display(json.posts || [])`; ошибка — `component.empty(network.errorDecode(a, c))`.
  9. `apiSearch(abuse)`: URL = `embed + 'search' + (abuse ? abuse_token : dev_token)`, добавляет `story=` + enc(clean_title) (через `Lampa.Utils.addUrlComponent`); при abuse — `component.proxyLink(url, prox3, '', '')`, иначе `proxyLink(url, prox, prox_enc, 'enc2t')`. Таймаут 15 с, заголовки `headers`. Успех: если непустой массив — `display(json)`, иначе `siteSearch()`. Ошибка: если не abuse и есть `abuse_token` — `apiSearch(true)`; иначе `siteSearch()`.
  10. Запуск: `decodeSecretToken(() => apiSearch())`.
- Сеть: 1) GET `<filmixAppHost>/api/v2/search<токен>?story=<очищенное название>` — токен-хвост строит `Utils.filmixToken` (код вне диапазона), через прокси `filmix`; заголовок User-Agent (`Utils.filmixUserAgent()`, android). 2) запасной GET `<filmixHost>/api/v2/suggestions?search_word=…` через прокси `filmix_site`, заголовки Origin, Referer, User-Agent, X-Requested-With. Таймаут 15 с.
- Экран: список похожих, пустой экран.
- Натив: `Filmix.java load()` (строки 123–156) и `search()` (167) — сначала API приложения, при ошибке/пустоте — `suggestions`; адреса в `FilmixRows.searchUrl` (59) и `siteSearchUrl` (63); выбор — `FilmixRows.pick` (119), список похожих — `FilmixRows.candidates` (146), очистка названия — `FilmixRows.cleanTitle` (53).

### find (8249–8301)   [вложена в: filmix]
- Что делает: по id поста запрашивает данные, предварительно (один раз за сессию) узнаёт тариф аккаунта.
- Шаги:
  1. Если не `debug` и `!window.mod_filmix.is_max_qualitie`: ставит `is_max_qualitie = true`; перечитывает `token` из `filmix_token`, пересоздаёт `dev_token`. Если токен есть — GET `embed + 'user_profile' + dev_token` (15 с, прокси `prox`, `enc2t`, заголовки headers): если есть `found.user_data` — `window.mod_filmix.max_qualitie = 720`; если `is_pro` — 1080; если `is_pro_plus` — 2160; в любом исходе (успех/ошибка) идёт `end_search()`. Нет токена — сразу `end_search()`. Если уже проверяли — `end_search()`.
  2. `end_search()`: URL = `embed + 'post/' + filmix_id + (abuse ? abuse_token : dev_token)`; при abuse — `proxyLink(url, prox3, '', '')`, иначе `proxyLink(url, prox, prox_enc, 'enc2t')`. `not_found(str)`: при abuse и `abuse_error` → `success(abuse_error)`; иначе если не abuse и есть `abuse_token` → `find(filmix_id, true, null, true)`; иначе если есть `str` → `component.empty(str)`; иначе `emptyForQuery(select_title)`.
  3. GET поста (15 с). Если у `found.player_links` есть непустой `movie` или `playlist`: при `!abuse && abuse_token && checkAbuse(found)` → `find(filmix_id, true, found)`; иначе `success(found, low_quality)`. Иначе в консоль `Filmix not found:` и `not_found()`. Ошибка сети: лог в консоль и `not_found(network.errorDecode(a, c))`.
- Сеть: GET `<filmixAppHost>/api/v2/user_profile<токен>` (читает `user_data.is_pro`, `is_pro_plus`) и GET `<filmixAppHost>/api/v2/post/<id><токен>` (читает `player_links.movie` / `player_links.playlist`); заголовок User-Agent (android); прокси `filmix` (или `filmix_abuse` для abuse).
- Хранилище: `filmix_token` (чтение); глобал `window.mod_filmix`.
- Кто вызывает: filmix.search (8120, 8203), сам себя (abuse-пути).
- Натив: `Filmix.java load()` (запрос поста, 150), `Filmix.ceiling()` (184) — потолок качества; `FilmixRows.cap()` (307: профиль → 720 / 1080 / 2160), `FilmixRows.FREE = 480` (28), `postUrl` (67), `profileUrl` (71). Abuse в нативе не реализован (комментарий `FilmixRows.java:16`).

### filmix.extendChoice (8303), reset (8311–8321), filter (8330–8337), destroy (8343–8346)
- Как у cdnmovies: choice включает `voice_name`; `filter` запоминает `voice_name` при смене озвучки.

### success (8353–8358)   [вложена в: filmix] — `component.loading(false)`, `extractData(json, low_quality)`, `filter()`, `append(filtred())`.

### checkAbuse (8360–8386)   [вложена в: filmix]
- Что делает: ищет в фильмах заглушку «Заблокировано правообладателем!» и по ссылке вида `/abuse_` вынимает путь `/s/<…>/` для подмены.
- Шаги: для каждого `pl_links.movie[ID]`: если `translation === 'Заблокировано правообладателем!'` и ссылка содержит `/abuse_` — регэксп `https?://[^/]+(/s/[^/]*/)`; если совпал: `secret = '$1' + <найденный путь>`, `secret_url = ''`, в консоль `Filmix abuse:`, вернуть `true`. Иначе `false`.
- Кто вызывает: find (8289). Работает только при `abuse_token` (то есть при включённом прокси `filmix_abuse`).
- Натив: не включено (`FilmixRows.java:286` — «checkAbuse() runs only with an abuse token…»: заглушка показывается как обычная строка).

### extractData (8393–8521)   [вложена в: filmix]
- Что делает: из `player_links` поста собирает `extract.seasons` (сериал) или `extract.movies` (фильм) с отбором качеств не выше потолка.
- Шаги:
  1. `extract = {}`. `filmix_max_qualitie = low_quality ? 480 : debug ? 2160 : window.mod_filmix.max_qualitie`.
  2. Сериал (`pl_links.playlist` непустой): для каждого сезона (`season_id`), озвучки (`voice_id`), серии (`episode_id`): `quality_eps = file.qualities` без NaN и > потолка, сортировка по убыванию; `max_quality = quality_eps[0]`; если нет — серия пропускается. `stream_url = component.fixLinkProtocol(file.link||'', prefer_http, true)`. Если `secret` — заменяет `(https?://хост)/s/<…>/` на `secret`; если ещё и `secret_url` — подменяет схему+хост. `seas_id/epis_id = parseInt(ключи)`; если любой NaN — берёт из имени файла по `s(\d+)e(\d+)_%s\.mp4`; если всё ещё NaN — порядковые номера `seas_num`/`epis_num`. Серия `{season, episode, file: stream_url, quality: max_quality, qualities: quality_eps}`.
  3. Озвучка попадает в `voices` как `{id: voice_id, items}` (если есть серии); сезон — `{id: season_id, title: translate('torrent_serial_season') + ' ' + (isNaN(season_id) ? seas_num : season_id), voices}`. Итог — `extract.seasons`.
  4. Фильм (`pl_links.movie` непустой): для каждого `ID`: `stream_url = fixLinkProtocol(link, prefer_http, true)` + подмена по `secret`; `_quality_eps` из шаблона `\[([\d,]*)\]\.mp4` в ссылке (список качеств в квадратных скобках), отфильтрованный по потолку и отсортированный по убыванию; `max_quality` = первое (если шаблона нет — потолок как есть). Если `max_quality`: `file_url = stream_url` с `[…]` заменённым на `%s` перед `.mp4`; элемент `{translation: file.translation, file: file_url, quality: max_quality, qualities}`. Итог — `extract.movies`.
- Натив: `FilmixRows.rows` (214–291) — озвучка → строка, лучшее качество не выше `cap`; `FilmixRows.https` (184), `allowed` (189), `csv` (196), `qualities` (293), `link` (301).

### getFile (8529–8549)   [вложена в: filmix]
- По `element.media`: если есть `file` и `qualities` — карта `quality['<q>p'] = file с %s→q` для каждого качества; `file` = подстановка `media.qualities[0]` (самое высокое). Возвращает `{file, quality}`.
- Натив: `FilmixRows.qualities` (293), `FilmixRows.link` (301).

### filter (8555–8580)   [вложена в: filmix]
- `season` — заголовки сезонов (если сериал); `choice.season` вне списка → 0; `voice` — `id` озвучек выбранного сезона; `choice.voice` вне списка → 0; если задан `choice.voice_name` — ищет индекс (нет — 0, иначе подставляет). `component.filter(filter_items, choice)`.

### filtred (8587–8618)   [вложена в: filmix]
- Сериал: для выбранного сезона/озвучки элементы `{title: component.formatEpisodeTitle(season, episode), quality: media.quality + 'p', info: voice_name ? ' / ' + shortText(voice, 50) : '', season, episode, media}`. Фильм: `{title: media.translation || select_title, quality: media.quality + 'p', info: '', media}`.

### append (8625–8699)   [вложена в: filmix]
- Как у kinobase, отличия: `hash_file = hash(сезон ? [season, ':'>10, episode, original_title, filter_items.voice[choice.voice]].join('') : original_title + element.title)`; по Enter: `extra = getFile(element)`; если `extra.file` — `first = {anime_skip: skipOf(element), url: getDefaultQuality(extra.quality, extra.file), quality: renameQualityMap(extra.quality), timeline, title}` (субтитров и заголовков нет); для сериала плейлист по всем элементам (`anime_skip`, url, quality, timeline, title); `first.playlist` если >1; `playWithoutPreroll(first, playlist)`; отметка «просмотрено». Нет файла — `Noty online_mod_nolink`. Контекстное меню: `file: call => call(getFile(element))`.
- Хранилище: `online_view`.
- Плеер: url, quality (карта «<q>p» → ссылка), timeline, title, anime_skip, playlist.
- Натив: `Filmix.java` (rows/qualities/link, 218–228) плюс общие `Online`/`Playback` (не искал).

### Блок общих переменных между filmix и showStatus (8702–8708)
- `network$2 = new Lampa.Reguest()`; `filmix_headers` = на android `{User-Agent: Utils.filmixUserAgent()}`, иначе `{}`; `api_url = Utils.filmixAppHost() + '/api/v2/'`; `dev_id = Utils.randomHex(16)` (один «идентификатор устройства» на всю сессию: и запрос кода, и опросы идут с ним); `ping_auth` (id таймера опроса, пока пуст).
- Натив: `Filmix.DEV_ID = randomHex()` (строка 23) с комментарием «line 8705».

### showStatus (8710–8721)
- Что делает: в настройках Filmix показывает строку со статусом аккаунта.
- Шаги: 1. `status = Storage.get('filmix_status', '{}')`; `info = translate('online_mod_filmix_nodevice')`. 2. Если `status.login`: при `is_pro` — `login + ' - PRO ' + translate('filter_rating_to') + ' - ' + pro_date`; при `is_pro_plus` — `login + ' - PRO_PLUS ' + translate('filter_rating_to') + ' - ' + pro_date`; иначе `login + ' - NO PRO'`. 3. Строит блок `<div class="settings-param" data-name="online_mod_filmix_status" data-static="true">` с названием `#{online_mod_filmix_status}` и значением `info`. 4. Удаляет прежний `.settings [data-name="online_mod_filmix_status"]` и вставляет новый после `[data-name="online_mod_filmix_add"]`.
- Хранилище: `filmix_status` (чтение).
- Экран: строка статуса; тексты `online_mod_filmix_nodevice`, `online_mod_filmix_status`, `filter_rating_to` (русский текст в моём диапазоне не задан).
- Кто вызывает: checkPro (8737), onChange поля `filmix_token` (8817), событие открытия настроек (8893).
- Натив: `Filmix.status()` (234) и `FilmixRows.status(JSONObject)` (337–340: `login - PRO to - pro_date` / `PRO_PLUS`).

### checkPro (8723–8746)
- Что делает: проверяет токен Filmix запросом профиля и сохраняет данные пользователя.
- Шаги: 1. `filmix_prox = Utils.proxy('filmix')`; если есть — `filmix_prox_enc = 'param/User-Agent=<filmixUserAgent>/'`. 2. `network$2.clear(); timeout(8000)`. 3. GET `Utils.proxyLink(api_url + 'user_profile' + Utils.filmixToken(dev_id, token), filmix_prox, filmix_prox_enc, 'enc2t')`, заголовки `filmix_headers`. 4. Если в ответе `json.user_data` — `Lampa.Storage.set('filmix_status', json.user_data)`, `showStatus()`, `call()` если задан. 5. Ошибка: `Lampa.Noty.show(network$2.errorDecode(a, c))`.
- Сеть: GET `<filmixAppHost>/api/v2/user_profile<токен>`; User-Agent (android); прокси `filmix`; таймаут 8 с; берёт `user_data`.
- Хранилище: пишет `filmix_status`.
- Кто вызывает: onChange поля `filmix_token` (8818), опрос в `online_mod_filmix_add` (8858).
- Натив: `Filmix.accept(token)` (300) и `FilmixRows.userData` (328) и `profileUrl` (71); запись `filmix_status` — `Filmix.java:311`.

### filmix.initSettings (8748–8896)
- Что делает: создаёт раздел настроек «Filmix» и вход по коду устройства. Если компонент `online_mod_filmix` уже есть — выходит.
- Шаги:
  1. Иконка — собственный SVG (квадрат с буквой F). `addComponent({component:'online_mod_filmix', icon, name:'Filmix'})`; в `online_mod` кнопка-папка `online_mod_filmix_settings` → `Settings.create('online_mod_filmix', {onBack → Settings.create('online_mod')})`.
  2. Параметр `online_mod_proxy_filmix` (trigger, default false, название translate('online_mod_proxy_balanser') + ' Filmix').
  3. Параметр `filmix_token` (input, default '', placeholder translate('online_mod_filmix_param_placeholder'), название translate('online_mod_filmix_param_add_title'), описание translate('online_mod_filmix_param_add_descr')). `onRender(item)` запоминает поле. `onChange(value)`: сбрасывает `window.mod_filmix = {max_qualitie:480, is_max_qualitie:false}`, `Storage.set('filmix_status', {})`, `showStatus()`; если значение не пусто — `checkPro(value)`.
  4. Кнопка `online_mod_filmix_add` (название translate('online_mod_filmix_param_add_device')). onChange: прокси `filmix` (как в checkPro); модальное окно с текстом translate('online_mod_filmix_modal_text'), селектором с текстом translate('online_mod_filmix_modal_wait') + '...' и полоской `broadcast__scan`. `Modal.open({title:'', html, onBack: clearInterval(ping_auth), Modal.close(), Controller.toggle('settings_component'); onSelect: Lampa.Utils.copyTextToClipboard(user_code, успех → Noty translate('online_mod_filmix_copy_secuses'), ошибка → Noty translate('online_mod_filmix_copy_fail'))})`.
  5. `ping_auth = setInterval(…, 10000)`: каждые 10 с `checkPro(user_token, колбэк)`; при успехе — `clearInterval`, `Modal.close()`, `Storage.set('filmix_token', user_token)`, `Lampa.Params.update(filmix_token, [], null)`, `Controller.toggle('settings_component')`.
  6. Запрос кода: GET `api_url + 'token_request' + Utils.filmixToken(dev_id, '')` (через `Utils.proxyLink(…, filmix_prox, filmix_prox_enc, 'enc2t')`, таймаут 10 с, headers `filmix_headers`). Если `found.status == 'ok'` — `user_token = found.code`, `user_code = found.user_code`, пишет `user_code` в селектор модалки. Иначе — `clearInterval`, в селектор `translate('network_401')`, убирает `.broadcast__scan`, `Noty network_401`. Ошибка сети: `clearInterval`, в селектор `translate('network_noconnect') + ': ' + network$2.errorCode(a)`, убирает полоску, `Noty errorDecode`.
  7. В конце: `Lampa.Settings.listener.follow('open', e → если e.name == 'online_mod_filmix' — showStatus())`.
- Сеть: GET `<filmixAppHost>/api/v2/token_request<токен без ключа>` (читает `status`, `code`, `user_code`) и повторяющийся `user_profile` (см. checkPro).
- Хранилище: пишет `filmix_token`, `filmix_status`; ключи `online_mod_proxy_filmix`.
- Экран: модальное окно с кодом, строка статуса.
- Натив: `Filmix.startDevice()` (246), `poll()` (270), `cancel()` (275), `setToken()` (281), `signOut()` (289), `lastError()` (265), `FilmixRows.device()` (317), `tokenRequestUrl` (75).

### filmix.hideSettings (8898–8900) — скрывает `[data-component="online_mod_filmix"]`.

Строка 8902 — начало следующего балансера `zetflix` (вне моего диапазона).

---

# Что не понял или не дочитал

- Все строки 6290–8902 прочитал целиком. Исключение: массив чисел в строке 6308 (`decrypt`, ~2500 чисел) пробежал только как данные, содержимое не расшифровывал и не считал. Из контекста (6711, 6731, 6761) известно только, что после расшифровки это начало JS-вызова, к которому приписывают скрипты страницы и ответы сервера; что именно внутри — не понял.
- Адрес cdnmovies (7474) закодирован через `Utils.decodeSecret([...])`; не раскрывал. Хост запасного пути — `https://cdnmovies-stream.online` (7490) — виден явно.
- Тела функций `Utils.filmixToken`, `Utils.filmixHost`, `Utils.filmixAppHost`, `Utils.filmixUserAgent`, `Utils.kinobaseMirror`, `Utils.baseUserAgent`, `Utils.decodeSecret`, `Utils.randomHex`, `Utils.proxy`, `Utils.proxyLink`, а также методов `component.*` (proxyLink, parsePlaylist, fixLink, fixLinkProtocol, cleanTitle, containsTitle, equalTitle, watchView, contextmenu, getDefaultQuality, renameQualityMap, formatEpisodeTitle, getLastEpisode, uniqueNamesShortText и др.), и функций `skipOf`, `playWithoutPreroll`, `startsWith` — в моём диапазоне нет, не описывал и не искал.
- Что значит `enc2t` как четвёртый аргумент `proxyLink` — в моём диапазоне не видно, не понял.
- Что такое `online_mod_*` строки локализации (русские тексты) — в моём диапазоне не заданы, я пишу только ключи.
- Натив для kinobase, collaps, cdnmovies — не найден (grep по `kinobase`, `nextembed`, `kinogram`, `collaps`, `cdnmovies`, `sundb`, `sarnage`, `makePlayer` ничего не дал в нужном смысле). `FilmixPrefs.java` не открывал. Соответствие строк нативу для filmix проверено только по именам методов и комментариям, тела натив-методов целиком не читал.
