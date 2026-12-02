# Опись online_mod.js, строки 19532–21926: component, logApp/initStorage/initLang, шаблоны, modss

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`. Натив: `app/src/local/lampanative`.

## Оглавление

- component(object): конструктор и переменные — 19532–19665; методы: proxy…checkMyIp 19558–19595, create 19670, changeBalanser 19722, jumpToModss 19735, updateQualityFilter 19769, search 19793, cleanTitle…uniqueNamesShortText 19804–19867, decodeHtml 19869, vcdn_api_search 19875, kp_api_search 19880, find 19894–20176, parsePlaylist 20178, parseM3U 20231, formatEpisodeTitle 20286, proxyUrlCall/proxyCall/proxyCall2/proxyCall3 20299–20405, extendChoice 20407, saveChoice 20414, similars 20425, reset 20496, inActivity 20504, loading 20513, getDefaultQuality 20522, renameQualityMap 20568, filter 20583, closeFilter 20662, selected 20670, append 20692, contextmenu 20704, empty 20896, emptyForQuery 20907, getLastEpisode 20911, watchView 20919, watch.refresh 20925, start 20939, render/back/pause/stop 21016–21026, destroy 21028
- Переменные верхнего уровня (mod_version, isMSX, isTizen, isIFrame, isLocal, androidHeaders, filmixHost, network, online_loading) — 21040–21048
- logApp — 21050
- initStorage — 21059
- initLang и строки локализации — 21107–21709
- resetTemplates (шаблоны online_mod, online_mod_folder) — 21711
- checkMyIp (внешняя) — 21716
- checkCurrentFanserialsHost — 21725
- Интеграция с Modss: modssSourcesSnapshot 21781, isModssScreen 21783, modssFindBalancer 21792, modssPrependSources 21799, modssWrapOnSelect 21847, modssPatchFilter 21874, initModssIntegration 21900
- Комментарий перед episodeVariants — 21921–21925 (сама функция episodeVariants начинается на 21926, это чужой диапазон)

Отдельного блока CSS в моём диапазоне нет: стили (`online`, `online__body` и т. д.) заданы только строкой-шаблоном в resetTemplates (inline `style=`).

---

# 1. component(object) (строки 19532–21038)

Конструктор экрана «Онлайн»: `new Lampa.Reguest`, `Lampa.Scroll({mask,over})`, `Lampa.Explorer(object)`, `Lampa.Filter(object)`. Все методы навешаны на `this`. Натив целиком (экран списка озвучек): `OnlinePicker.java` (экран), `Online.java` (модель Row/Candidate), `OnlineList.java` (группировка, выбор качества, balancer), `Similar.java` (сохранённый выбор тайтла).

## Переменные состояния в начале (19533–19656)
- Что там: `network`, `scroll`, `files`, `filter`; `balanser` = Storage `online_mod_balanser` (по умолчанию `default_balanser`) + ''; `last_bls` = если Storage.field `online_mod_save_last_balanser` === true, то `Lampa.Storage.cache('online_mod_last_balanser', 200, {})`, иначе `{}`; `last_filter`, `forcedQuality=''`, `qualityFilter {title: settings_player_quality, subtitle '', items [], stype 'quality'}`, `contextmenu_all=[]`.
- 19554: если `last_bls[object.movie.id]` есть — берёт его как балансер (последний выбор для этой карточки).
- 19597–19611: флаги «По сериям»: `pin_done`, `pin_tried`, `pick_done`, `pick_play` (до какого времени выбранная озвучка может ещё начать играть), `pick_season_done`, `filter_count`, `pick_mark` (-1: переключения сезона нет), `last_choice`, `similar_auto={}`, `extended`, `selected_id`.
- 19612: `filter_translate`: season=`torrent_serial_season`, voice=`torrent_parser_voice`, audio=`online_mod_audio_track`, source=`settings_rest_source`.
- 19618–19648: `all_sources` = для каждого элемента `Balancers`: `new s.module(_this, object, s.config)`; `obj_filter_sources` = не `disabled`; `filter_sources` = их имена; `sources{имя→источник}`; `search_sources` (флаг `search`), `kp_sources` (флаг `kp`), `imdb_sources` (флаг `imdb`).
- 19650–19662: если `object.balancer` есть среди filter_sources — берётся он; если текущий балансер не в списке — `default_balanser`, иначе первый из списка; пишет Storage `online_mod_balanser`.
- 19664–19665: `scroll.body().addClass('torrent-list')`, `scroll.minus(.explorer__files-head)`.
- Натив: `OnlineList.balancer` (OnlineList.java:106, «последний выбранный, один для всех тайтлов, online_mod_balanser»); OnlinePicker.java:72.

## Мелкие прокси-методы (одной строкой)
- proxy (19558) — `Utils.proxy(name)`.
- fixLink (19562) — `Utils.fixLink(link, referrer)`.
- fixLinkProtocol (19566) — `Utils.fixLinkProtocol(link, prefer_http, replace_protocol)`.
- proxyLink (19570) — `Utils.proxyLink(link, proxy, proxy_enc, enc)`.
- proxyStream (19574) — возвращает url как есть (источники переопределяют).
- processSubs (19578) — возвращает url как есть.
- proxyStreamSubs (19582) — если `processSubs(url)` изменил адрес — его, иначе `proxyStream(url,name)`.
- source (19589) — `sources[balanser]` (нужен «По сериям» для работы без экрана).
- checkMyIp (19593) — `Utils.checkMyIp(network, onComplite)`.
- back (21020) — `Lampa.Activity.backward()`. pause (21024), stop (21026) — пустые. render (21016) — `files.render()`.

### create (19670–19720)
- Что делает: готовит экран, вешает обработчики фильтра, запускает поиск.
- Шаги:
  1. `activity.loader(true)`.
  2. `filter.onSearch(value)` → `Lampa.Activity.replace({search:value, search_date:'', clarification:true})` (уточняющий поиск вручную).
  3. `filter.onBack` → `this.start()`.
  4. `filter.onSelect(type,a,b)`: type 'filter': `a.reset` → если `extended` — `sources[balanser].reset()`, иначе `start()`; `a.stype=='source'` → `changeBalanser(filter_sources[b.index])`; `a.stype=='quality'` → `forcedQuality = b.title; updateQualityFilter()`; иначе `sources[balanser].filter(type,a,b)`. type 'sort': если `a.modss` (элемент из Modss): `a.vip` → `Noty online_mod_modss_vip` и выход; иначе `jumpToModss(a.source)`; иначе `changeBalanser(a.source)`.
  5. Подпись кнопки сортировки `.filter--sort span` = `online_mod_balanser` («Балансер»).
  6. `files.appendHead(filter.render())`, `files.appendFiles(scroll.render())`, `this.search()`, вернуть `this.render()`.
- Экран: фильтр с пунктами «Сбросить», источник, сезон, озвучка, аудио, сервер, качество; сортировка = список балансеров.
- Хранилище: см. changeBalanser.
- Кто вызывает: Lampa при создании активности `online_mod`.
- Натив: OnlinePicker.java (экран с кнопкой балансеров и выбором озвучки). Фильтр «Качество»/сброс — не искал отдельно.

### changeBalanser (19722–19733)
- Что делает: переключает балансер и перезапускает поиск.
- Шаги: 1) `balanser = имя`; 2) Storage.set `online_mod_balanser`; 3) `last_bls[object.movie.id] = balanser`; 4) если `online_mod_save_last_balanser` === true — Storage.set `online_mod_last_balanser` = last_bls; 5) `this.search()`; 6) через 10 мс `closeFilter`.
- Хранилище: пишет `online_mod_balanser`, `online_mod_last_balanser`; читает `online_mod_save_last_balanser`.
- Кто вызывает: filter.onSelect (source/sort), jumpToModss (вызывается у чужого компонента), снаружи (modss).
- Натив: OnlineList.balancer / OnlinePicker (выбор балансера); запоминание «по карточке» — не нашёл.

### jumpToModss (19735–19767)   [вложена в: component]
- Что делает: при выборе строки из Modss в списке балансеров — возвращается назад к компоненту `modss_online` и просит его переключить источник.
- Шаги: 1) ищет в `Lampa.Activity.all()` с конца активность с `component === 'modss_online'` и `activity.component`; 2) `Lampa.Activity.backward()` (или `back()`; при ошибке — `back()`); 3) если цели нет — выход; 4) через 400 мс `target.activity.component.changeBalanser(source)` (всё в try/catch).
- Кто вызывает: filter.onSelect (sort, a.modss).
- Натив: не найдено (Modss в нативе нет: grep modss — пусто).

### updateQualityFilter (19769–19787)
- Что делает: собирает пункт «Качество» фильтра.
- Шаги: 1) `preferably = forcedQuality`; если пусто — Storage.get `video_quality_default` (по умолчанию '1080') + 'p'; '1080p' превращается в '1080p Ultra'; 2) список `['2160p','1440p','1080p Ultra','1080p','720p','480p']`, у совпадающего с preferably `selected`; 3) `qualityFilter.subtitle = preferably`, `items = items`; 4) через 10 мс `closeFilter`.
- Хранилище: читает `video_quality_default`.
- Кто вызывает: filter.onSelect (quality), this.filter.
- Натив: OnlineList.java (лестница качеств, `rank`, `pick`); в OnlineList.java:50 «1080p Ultra выше 1080p».

### search (19793–19802)
- Что делает: начало поиска. Шаги: `loader(true)`; `this.filter({source: filter_sources},{source:0})`; `this.reset()`; `this.find()`.

### Работа с названиями (одной строкой каждая)
- cleanTitle (19804) — заменяет серии символов `[\s.,:;’'`!?]+` на пробел и trim.
- kpCleanTitle (19808) — cleanTitle, убирает ведущие/конечные пробелы и `/ \`, схлопывает `+`, `/`, `\` в `+` (для запроса Кинопоиска).
- normalizeTitle (19812) — нижний регистр, все виды дефисов → '-', 'ё'→'е', потом cleanTitle.
- equalTitle (19816) — оба строки и normalizeTitle равны.
- containsTitle (19820) — normalizeTitle(str) содержит normalizeTitle(title).
- equalAnyTitle (19824) / containsAnyTitle (19834) — для любой непустой пары из двух массивов equal/contains.
- uniqueNamesShortText (19844) — уникальные имена; если задан `limit` и имён >1: считает длину (+2 на разделитель), находит первый индекс, где суммарная длина > limit (для не последнего — limit−5), обрезает до `max(индекс,1)` имён и добавляет '...'; склейка ', '.
- decodeHtml (19869) — декодирует HTML-сущности через `<textarea>`.
- Натив поиска по названию: SearchTitles.java (не проверял сопоставление; «не найдено» точным совпадением по normalizeTitle).

### vcdn_api_search (19875–19878)
- Заглушка: вызывает `callback(data)` сразу, без сети.

### kp_api_search (19880–19892)
- Что делает: запрос к API Кинопоиска (через `KP`).
- Шаги: 1) если `this.watch_probe` (проба «По сериям») — свой `Lampa.Reguest` в `this.kp_net` (отменяется вместе с пробой), иначе `KP.clear()`; 2) `KP.getFromCache(api, cb, err, own)`: из ответа берёт `json.items`, иначе `json.films`; если не из кэша и есть элементы — `KP.setCache(api, json)`; `callback(items)`; при ошибке `error(network.errorDecode(a,c))`.
- Сеть: делает сам KP.getFromCache (вне моего диапазона); адреса задаёт find: `api/v2.1/films/search-by-keyword?keyword=` и `api/v2.2/films?imdbId=`.
- Натив: KpRatings.java:44 (`api/v2.2/films?imdbId=`) и :48 (`api/v2.1/films/search-by-keyword?keyword=`); KpId.java.

### find (19894–20176)
- Что делает: главный поиск карточки в источнике: определяет kinopoisk/imdb id или ищет по названию, выбирает единственную подходящую карточку или показывает список похожих.
- Шаги:
  1. `query = object.search || object.movie.title`; `search_date = object.search_date || (если не clarification: release_date / first_air_date / last_air_date) || '0000'`; `search_year` = первые 4 цифры.
  2. `orig_titles` = названия из `movie.alternative_titles.results` + `original_title` + `original_name`.
  3. `postprocess(items, success, error)`: если пусто → `error([])`. Иначе: у каждого элемента `start_date`/`year` '1969-12-31' → ''; `tmp_year` = первые 4 цифры года (или '0000'). Если не clarification и есть `movie.imdb_id` или `+kinopoisk_id` — оставляет совпавших по imdb_id (`imdb_id|imdbId`) или kp (`kp_id|kinopoisk_id|kinopoiskId|filmId`); если нашлись — `is_sure=is_imdb=true`. Дальше `cards`: если есть orig_titles — оставляет тех, у кого orig/en/ru-название содержит любое из orig_titles (`containsAnyTitle`), `is_sure=true`; если есть query — то же по query (`is_sure=true`). Если карточек >1 и есть год: сначала `tmp_year == search_year`, если нет — год в (search_year−2, search_year+2) (то есть ±1); если что-то нашлось — берёт. Если ровно одна, `is_sure` и не `is_imdb`: проверка года (в пределах ±1, если у неё и у поиска есть год), затем `is_sure` сбрасывается и пересчитывается как OR от `equalAnyTitle` по orig_titles и по query. В конце: одна карточка и `is_sure` → `success(cards)`, иначе `error(items)`.
  4. `display(items)`: `postprocess`; при успехе `extendChoice()` и `sources[balanser].search(object, id карточки (kp_id|kinopoisk_id|kinopoiskId|filmId|imdb_id), cards)`; при неуспехе: если items есть — для каждого с `episodes` считает `seasons_count` (макс. `season_num`, минимум 1) и `episodes_count`; `similars(items)`; `loading(false)`; иначе `emptyForQuery(query)`.
  5. `vcdn_search_by_title` / `vcdn_search_by_id` / `vcdn_search` / `vcdn_search_imdb` — цепочка по `vcdn_api_search`, который на деле заглушка (возвращает `[]`): строит параметры `Utils.vcdnToken()` + `query=` + `field=title` для 'movies','animes','tv-series','anime-tv-series','show-tv-series'; по id — `short` с `imdb_id=` / `kinopoisk_id=`. Реальной сети тут нет.
  6. `kp_search_by_title(callback,error)`: `kp_api_search('api/v2.1/films/search-by-keyword?keyword=' + encode(kpCleanTitle(query)))`. `kp_search_by_id`: если не clarification и есть imdb_id — `api/v2.2/films?imdbId=` + encode(imdb_id), иначе `callback([])`. `kp_search(fallback)`: сперва по id, потом по названию; при провале — `fallback()` или `display([])`.
  7. `vcdn_search_imdb`: по id (заглушка), при пустом: если балансер в `imdb_sources` — если он же в `search_sources`, то `extendChoice(); sources[balanser].search(object, imdb_id)`; иначе поиск KP по названию → postprocess → `search(object, id, cards)` или то же `search(object, imdb_id)`; если балансер в `search_sources` — `search(object)`; иначе KP по названию → `display`/`display([])`. `kp_search_imdb`: KP по id, потом `vcdn_search_imdb`.
  8. `letgo()`: (а) не clarification и есть `+kinopoisk_id` и балансер в `kp_sources` → `extendChoice(); sources[balanser].search(object, +kinopoisk_id)`; (б) не clarification, есть `imdb_id`, балансер в `kp_sources` → `kp_search_imdb()`; (в) балансер в `search_sources` → `search(object)`; (г) иначе: для 'lumex'/'lumex2' — `vcdn_search(fallback)`, где fallback: при наличии kp/imdb id — `search(object, +kp_id || imdb_id)`, иначе если Storage `online_mod_skip_kp_search` !== true — `kp_search()`, иначе `display([])`; для остальных — `kp_search(vcdn_search)`.
  9. Запуск: если у карточки нет `imdb_id`, её `source` 'tmdb' или 'cub', и балансер в imdb_sources или kp_sources — сначала запрос TMDB `external_ids` (см. Сеть), записывает `object.movie.imdb_id = ttid.imdb_id`, затем `letgo()` (при ошибке — тоже `letgo()`); иначе сразу `letgo()`.
- Сеть: GET `(tv|movie)/{id}/external_ids?api_key=<ключ из кода>&language=ru` — через `Lampa.TMDB.api(...)`, если есть, иначе `http://api.themoviedb.org/3/...`; `network.clear()`, `network.timeout(15000)`, `network.silent`. Берёт `imdb_id`. KP-запросы: см. kp_api_search (хост KP из `KP`, ключ из кода).
- Кто вызывает: `search()`.
- Натив: поиск по kp/imdb — KpRatings.java:44,48, KpId.java; external_ids — Workerless.java:178,411 (там как append_to_response, не отдельным запросом); выбор «единственной карточки или список» — OnlinePicker.java (`Candidate`, Online.java:32).

### parsePlaylist (20178–20229)
- Что делает: разбирает строку плейлиста вида `[метка]ссылка or ссылка, [метка]{озвучка}ссылка; {озвучка}ссылка` в массив `{label, voice?, links[]}`.
- Шаги: 1) только если строка начинается с '['; 2) делит по `, *\[`; убирает завершающую запятую; метка до первого `]`; 3) если сразу за `]` стоит `{` — делит остаток по `; *\{`, убирает завершающую `;`, озвучка до `}`, ссылки после `}` делятся по ' or ' и trim; 4) иначе ссылки сразу после `]`; 5) отбрасывает записи без ссылок; всё в try/catch (при ошибке — то, что набралось/пусто).
- Кто вызывает: источники (вне диапазона). Натив: не найдено (grep по parsePlaylist не делал; формат Collaps/Kinobase разбирается в нативных источниках).

### parseM3U (20231–20284)
- Что делает: разбирает m3u8 в массив `{xstream, bandwidth, width, height, codecs, link}`.
- Шаги: по строкам, trim; строка `#EXT-X-STREAM-INF` — `xstream=true`, `BANDWIDTH=(\d+)`, `RESOLUTION=WxH`, `CODECS="…"`; другие `#` пропускаются; непустая не-`#` строка — добавляет запись с накопленными полями и обнуляет их. try/catch.
- Натив: HlsRewrite.java (работа с HLS) — не проверял соответствие.

### formatEpisodeTitle (20286–20297)
- Что делает: заголовок серии. Шаги: 1) `full = Storage.field('online_mod_full_episode_title') === true`; 2) если `s_num` не пуст — `(full ? «Сезон » (torrent_serial_season) : 'S') + s_num + ' / '`; 3) если `name` пуст — `torrent_serial_episode + ' ' + e_num`; иначе если e_num не пуст — `torrent_serial_episode + ' ' + e_num + ' - ' + name`; 4) склейка.
- Натив: Episodes.java / OnlinePicker — не проверял.

### proxyUrlCall (20299–20390), proxyCall (20392), proxyCall2 (20397), proxyCall3 (20402)
- Что делает: HTTP-запрос через скрытый iframe с `proxy.html` по postMessage (обход CORS в браузере).
- Шаги: 1) `proxy_url = this.proxy('iframe') + proxy_url`; 2) `process`: если окно iframe готово (`proxyWindow[proxy_url]`) — таймаут по умолчанию 60000 мс; message_id = `crypto.getRandomValues(16 байт)` (иначе `Math.random`); `proxyCalls[message_id] = {success, fail}`; `postMessage({message:'proxyMessage', message_id, method, url, timeout, post_data, withCredentials}, '*')`; через `timeout+1000` мс, если ответа нет — `fail({status:0,statusText:'timeout',responseText:''},'timeout')`; если окна нет — `fail(... 'abort')`; 3) при первом обращении создаёт скрытый iframe (0×0, tabindex -1, display:none) с `src=proxy_url`; по `load` запоминает `contentWindow`, вешает `window.message`-слушатель (принимает только от origin прокси, `message==='proxyResponse'`; status 200 → `success(responseText)`, иначе `fail({status,statusText,responseText})`); если iframe не загрузился за 10000 мс — всё равно вызывает `process`.
- Сеть: proxyCall → `(https|http)://nb557.surge.sh/proxy.html` (по протоколу страницы); proxyCall2 → `(https|http)://lampa.stream/proxy.html`; proxyCall3 → `https://nb557.github.io/plugins/proxy.html`.
- Натив: не нужен (в нативе HTTP без CORS; Net.java / HelperHttp.java).

### extendChoice (20407–20412), saveChoice (20414–20418)
- extendChoice: читает Storage-кэш `online_mod_choice_<balanser>` (`Lampa.Storage.cache(…, 500, {})`), берёт запись для `selected_id || object.movie.id`, ставит `extended = true`, вызывает `sources[balanser].extendChoice(save)`.
- saveChoice(choice): кладёт `choice` в тот же кэш под тем же ключом и пишет Storage `online_mod_choice_<balanser>`.
- Хранилище: `online_mod_choice_<имя балансера>` (до 500 записей).
- Натив: OnlinePicker.java (последний выбор сезона/озвучки; LocalStore) — точное имя метода не искал.

### similars (20425–20490)
- Что делает: рисует список «несколько тайтлов — выберите» и автооткрывает ранее выбранный.
- Шаги:
  1. `level = json[0].is_similars ? 'src' : 'find'`; `saved = object.clarification ? '' : similarTitles.key(similarTitles.of(object.movie, balanser, level))`.
  2. Для каждого элемента: название `title|ru_title|nameRu|en_title|nameEn|orig_title|nameOriginal`; `orig_title` = `orig_title|nameOriginal|en_title|nameEn`; год = `start_date|year`; `info` = оригинальное название (если ≠ title), «`online_mod_seasons_count`: N», «`online_mod_episodes_count`: N»; `elem.quality` = год (4 цифры) или '----'; `elem.info` = ' / ' + склейка через ' / ' или ''.
  3. Строка — `Lampa.Template.get('online_mod_folder', elem)`. По `hover:enter`: `similarTitles.save(object.movie, balanser, elem)` и `choose()`: `loader(true)`, `reset()`, `object.search = elem.title`, `object.search_date = year`, `selected_id = elem.id`, `extendChoice()`, `sources[balanser].search(object, kp_id|kinopoisk_id|kinopoiskId|filmId|imdb_id, [elem])`.
  4. Если ключ элемента совпал с сохранённым — запоминает `auto = choose` (только первое совпадение).
  5. Если передан `search_more` — добавляет строку «`online_mod_show_more`» (quality '...'), по ОК: `loader(true)`, `reset()`, `search_more(more_params)`.
  6. Если есть `auto` и для этого уровня ещё не запускали — `similar_auto[level]=true`; `setTimeout(auto, 0)`.
- Экран: тексты `online_mod_seasons_count`, `online_mod_episodes_count`, `online_mod_show_more` (их русские — в разделе локализации ниже, если они там есть).
- Кто вызывает: find/display, источники (ступень 'src').
- Натив: Similar.java (key, save, saved, match, merge, sub, info) + OnlinePicker.java:331 («similars' item»).

### reset (20496–20502)
- Очищает список: `contextmenu_all=[]`; `last` = первый `.selector` фильтра; удаляет `.empty` из scroll; `scroll.clear()`; `scroll.reset()`.

### inActivity (20504–20507)
- true, если у body нет ни одного из классов `settings--open`, `menu--open`, `keyboard-input--visible`, `selectbox--open`, `search--open`, `ambience--enable` и нет `div.modal`.

### loading (20513–20518)
- `status` true → `activity.loader(true)`; иначе `loader(false)` и, если активная активность — эта и `inActivity()` — `activity.toggle()`.

### getDefaultQuality (20522–20566)
- Что делает: выбирает ссылку по желаемому качеству.
- Шаги: 1) если не `keepLinks`: для каждой ссылки в `qualityMap` и для `defValue`, заканчивающихся на `.m3u8` и без `?` после последнего `/`, добавляет `?` (приём для HLS; Turbo с `keepLinks` — не добавляет, «Turbo's CDN edge stalls on a trailing ?»); 2) если есть `qualityMap`: `preferably = forcedQuality`, иначе Storage `video_quality_default` (по умолчанию `unsetDefault || '1080'`) + 'p'; '1080p' → '1080p Ultra'; 3) лестница `['2160p','2160','4K','1440p','1440','2K','1080p Ultra','1080p','1080','720p','720','480p','480','360p','360','240p','240']`; находит индекс preferably; идёт вниз от него (в сторону меньших) и возвращает первую существующую; затем идёт вверх (в сторону больших) от idx−1 до 0; 4) иначе `defValue`.
- Хранилище: читает `video_quality_default`.
- Натив: OnlineList.java:48–61 (`pick`, `rank`, «getDefaultQuality's walk»); OnlinePicker.java:726.

### renameQualityMap (20568–20577)
- Каждому ключу карты качеств приписывает в начало невидимый символ U+200B; возвращает новую карту (пустое/нулевое — как есть).

### filter (20583–20656)
- Что делает: строит фильтр и сортировку.
- Шаги: 1) `last_filter = filter_items`, `last_choice = choice`, `filter_count++`; 2) `add(type, title)`: берёт Storage.get `online_mod_filter` (по умолчанию '{}'), для каждого значения `filter_items[type]` — подэлемент (`title` с заметкой `name (note)` из `filter_items[type+'_note']`), `selected` если индекс равен сохранённому; в `select` кладёт `{title, subtitle: items[value], items, stype: type}`; 3) `choice.source = indexOf(balanser)`; пишет Storage `online_mod_filter` = choice; 4) первым пунктом «`torrent_parser_reset`» (reset:true); 5) `filter_items.source` = названия источников; добавляет 'source' (заголовок `online_mod_balanser`); 'season' (`torrent_serial_season`) если есть; 'voice' (`torrent_parser_voice`) если есть; 'audio' (`online_mod_audio_track`) если больше 1; 'server' (`online_mod_server`) если есть; 6) `updateQualityFilter()`, добавляет `qualityFilter`; `filter.set('filter', select)`; 7) `sort_items` = источники `{source,title,selected}`; если есть `object.modssSources` — добавляет те, которых нет среди собственных: `{title: rawTitle||title, source, modss:true, vip: s.vip===true}`; `filter.set('sort', sort_items)`; 8) `this.selected(filter_items)`.
- Хранилище: пишет/читает `online_mod_filter`.
- Натив: OnlinePicker.java (сезон/озвучка/сервер) — не сопоставлял построчно.

### closeFilter (20662–20664)
- Если у body класс `selectbox--open` — `Lampa.Select.close()`.

### selected (20670–20686)
- Подписи выбранного: ключи `online_mod_filter` отсортированы так, чтобы 'season' шёл первым; для каждого (кроме 'source') с переводом в `filter_translate` и списком >1 — строка `Перевод: значение`; `filter.chosen('filter', select)`; `filter.chosen('sort', [название выбранного источника или имя балансера])`.

### append (20692–20698)
- `item.on('hover:focus')`: `last = e.target`, `scroll.update($(e.target), true)`; `scroll.append(item)`.

### contextmenu (20704–20890)
- Что делает: вешает на строку файла отметки, меню долгого нажатия и подсказку.
- Шаги:
  1. `contextmenu_all.push(params)`.
  2. На `hover:enter`: `watch.remember(object.movie, balanser, voice, last_choice.season, params.element)` (voice = `last_filter.voice[last_choice.voice]`).
  3. На `hover:long`: меню — «`torrent_parser_label_title`» (mark), «`torrent_parser_label_cancel_title`» (clearmark), «`online_mod_clearmark_all`», «`time_reset`» (timeclear), «`online_mod_timeclear_all`»; на webos — «`player_lauch` - Webos»; на android — «`player_lauch` - Android»; всегда «`player_lauch` - Lampa»; если есть `params.file` — «`copy_link`»; если `Lampa.Account.working()` и у элемента есть `season` и есть `subscribeToTranslation` — «`online_mod_voice_subscribe`»; если у элемента `watch.ctx(timeline)` дало совпадение — «`online_mod_watch_match`» и, если `watch.answered(movie)`, «`online_mod_watch_reset`». Заголовок `title_action`.
  4. По выбору: clearmark — убрать `hash_file` из `params.viewed`, записать Storage `online_view`, убрать `.torrent-item__viewed`; clearmark_all — то же для всех; mark — добавить hash_file в viewed, дописать в строку звезду `icon_star` в `.torrent-item__viewed`, записать `online_view`; timeclear — `view.percent=time=duration=0`, `Lampa.Timeline.update`; timeclear_all — для всех; затем `Controller.toggle(enabled)`; `watch_match` → `watch.dialog(matched, enabled, ()=>watch.rekey())`; `watch_reset` → `watch.save(movie, null)`, `watch.rekey()`; `player` → `Lampa.Player.runas(a.player)` и `item.trigger('hover:enter',{runas})`; `copylink` → `params.file(selectQuality(...))`: если у файла есть набор качеств — выбор из списка «`online_mod_links`», иначе сразу; копирует `b.file || extra.file` в буфер, Noty `copy_secuses` / `copy_error`; `subscribe` → `Lampa.Account.subscribeToTranslation({card, season, episode: translate_episode_end, voice: translate_voice})`, Noty `online_mod_voice_success` / `online_mod_voice_error`.
  5. На `hover:focus`: `Lampa.Helper.show('online_file', online_mod_file_helper, item)` (подсказка «Удерживайте клавишу "ОК" …»).
- Хранилище: `online_view` (список просмотренных hash_file); таймкоды через `Lampa.Timeline`.
- Натив: OnlinePicker.java:364 (hover:long: отметить, снять, снять у всех, сбросить время; «выбор плеера и копирование ссылки не перенесены»), OnlineViewed.java (hash_file), OnlinePicker.java:69 (`VIEWED = "online_view"`), 414 (звезда ★).

### empty (20896–20901), emptyForQuery (20907–20909)
- empty(msg): `Template list_empty`, если msg — в `.empty__descr`; `scroll.append(empty)`; `loading(false)`.
- emptyForQuery(query): `empty('online_mod_query_start' + ' (' + query + ') ' + 'online_mod_query_end')` — «По запросу (…) нет результатов».

### getLastEpisode (20911–20917)
- Максимум `parseInt(e.episode)` по элементам, у которых поле `episode` задано (иначе 0).

### watchView (20919–20921), watch.prefetch / watch.alt / watch.refresh (20922–20933)
- watchView(element, hash, items) → `watch.view(object.movie, balanser, element, hash, items, число сезонов в last_filter или 0)` — таймлайн элемента под общим ключом.
- 20922: `watch.prefetch(object.movie)`; 20923: если `animeSkip.isAnime(movie)` — `watch.alt(movie)`.
- 20925: `watch.refresh` — после `rekey()` перерисовывает полоски `.time-line` (и `.time-line-details` с разделителем ' / ') для строк, чей `element.timeline` сменился, и запоминает новый `p.view`.
- Натив: Timeline.java, WatchPlace*.java (общие таймлайны) — не сопоставлял построчно.

### start (20939–21014)
- Что делает: ставит навигацию и учитывает выбор из «По сериям».
- Шаги:
  1. Выход, если активная активность — не эта.
  2. `first_select`: `last` = последняя строка с `.torrent-item__viewed` (если у карточки есть `number_of_seasons`), иначе первый `.selector`.
  3. Если `object.watch_pick` и не `pick_done`, балансер совпадает с `object.balancer`, `last_filter.season` непусто и у источника есть `filter`: `pin_tried=true`; один раз `pick_season_done`: если сезон `pick.season` существует и не равен текущему — `pick_mark = filter_count`, `sources[balanser].filter('filter',{stype:'season'},{index: pick.season})`. Затем, если `pick_mark<0` или `filter_count > pick_mark` (источник уже перерисовал): `pick_done=true`; озвучка = индекс `pick.voice_name` в `last_filter.voice`; если найдена и не текущая — `filter('filter',{stype:'voice'},{index})`; `pin_done=false`; `pick_play = Date.now()+20000` (если озвучка найдена), иначе 0.
  4. Если `object.watch_pin` и не `pin_done`: `watch.pinRow(watch_pin, contextmenu_all)` → фокус на ней, `pin_done=true`; если `pick_play` ещё не истёк и текущая озвучка = `watch_pick.voice_name` — `pick_play=0` и через `setTimeout(0)` `pinned.trigger('hover:enter')` (запуск). Если строки нет и ещё не пробовали и есть `last_filter.season`: `pin_tried=true`; `watch.pinSeason` → если ≥0 и балансер не 'kodik' — переключает сезон.
  5. `Lampa.Background.immediately(Lampa.Utils.cardImgBackground(movie))`.
  6. `Controller.add('content')`: toggle — `collectionSet`, `collectionFocus(last)`; up — `Navigator.move('up')` или `Controller.toggle('head')`; down; right — вправо или `filter.show(title_filter, 'filter')`; left — влево или `Controller.toggle('menu')`; back — `this.back`.
  7. Если `inActivity()` — `Controller.toggle('content')`.
- Натив: OnlinePicker.java (навигация, Continue на :726); «По сериям» — Where.java / WhereScreen.java / WatchPlace*.java (не сопоставлял).

### destroy (21028–21037)
- `network.clear()`; `kp_net.clear()` если есть; `files.destroy()`; `scroll.destroy()`; `network = null`; у каждого источника `destroy()`.


---

# 2. Верхний уровень после component (21040–21048)

- 21040: `mod_version = '21.11.2026-1'` (показывается в названии плагина и на кнопке `data-subtitle="online_mod <версия>"`, 23308/23323).
- 21041: `isMSX = !!(window.TVXHost || window.TVXManager)`.
- 21042: `isTizen` — в userAgent есть 'tizen'.
- 21043: `isIFrame = window.parent !== window`.
- 21044: `isLocal = !startsWith(location.protocol, 'http')`.
- 21045: `androidHeaders = Lampa.Platform.is('android') && Utils.checkAndroidVersion(339)` (можно ли на Андроиде отправлять свои заголовки через Lampa native-запрос).
- 21046: `filmixHost = Utils.filmixHost()`.
- 21047: `network = new Lampa.Reguest()` (общий для checkMyIp и checkCurrentFanserialsHost).
- 21048: `online_loading = false`.
- Натив: не нужно (платформенные признаки веба).

### logApp (21050–21057)
- Что делает: 6 строк `console.log('App', …)`: адрес, isMSX, isTizen, isIFrame, isLocal, androidHeaders. Ни сети, ни хранилища.
- Кто вызывает: строка 23945. Натив: не нужен.

### initStorage (21059–21105)
- Что делает: принудительно выставляет настройки прокси онлайн-модуля при каждом запуске.
- Шаги:
  1. Если НЕ `Utils.isDebug()` — ставит `'false'` для ключей: `online_mod_proxy_lumex`, `_rezka2`, `_kinobase`, `_collaps`, `_cdnmovies`, `_fancdn`, `_fancdn2`, `_fanserials`, `_fanserials_cdn`, `_animelib`.
  2. Если debug и не Android — `'true'` для `_lumex`, `_cdnmovies`, `_fancdn`, `_fancdn2`; если не `isLocal` — ещё `_fanserials` = 'true'.
  3. Не Android — `online_mod_proxy_filmix` = 'true'.
  4. `online_mod_proxy_videoseed` = 'false' на Android или isLocal, иначе 'true'. `online_mod_proxy_vibix` и `online_mod_proxy_redheadsound` = 'false' на Android, иначе 'true'.
  5. Всегда: `online_mod_proxy_cdnvideohub`, `_videodb`, `_zetflix`, `_alloha`, `_hdvb`, `_kp` = 'false'; `online_mod_proxy_kinopub` = 'true'.
  6. Если страница по `https:` — `online_mod_prefer_http` = 'false'.
  7. Если Storage `online_mod_proxy_reset` != 7 — `online_mod_proxy_lumex` = 'true' и `online_mod_proxy_reset` = '7'.
- Хранилище: пишет все перечисленные ключи; читает `online_mod_proxy_reset`.
- Кто вызывает: 23946. Натив: проксирования через чужие CORS-прокси нет; grep `online_mod_proxy` в нативе — не найдено.

---

# 3. initLang (21107–21709)

- Что делает: если `Lampa.Lang` нет — делает свой минимальный `{add, translate}` (translate возвращает `ru` или сам ключ). Затем `Lampa.Lang.add({...})` — один большой объект с ключами; у большинства языки ru/uk/be/en/zh, у новых (добавленных автором форка) только ru и en. Ниже только русский текст.
- Кто вызывает: 23949.
- Натив: строки зашиты прямо в Java-экранах (grep «Подготовка плейлиста», «Пропустить опенинг», «Смотреть онлайн», «Сезонов», «Показать ещё» по `*.java` — не найдено дословно); соответствия по экранам см. OnlinePicker.java, WhereScreen.java.

## Группа A. «По сериям» / «Где смотреть» / сопоставление серий (21128–21181)
- online_mod_watch — «Смотреть онлайн» (21121, ещё uk/be/en/zh)
- online_mod_playlist_prepare — «Подготовка плейлиста: »
- online_mod_skip_op — «Пропустить опенинг»; online_mod_skip_ed — «Пропустить эндинг»; online_mod_skip_recap — «Пропустить пересказ»
- online_mod_episodes_short — « эп.»; online_mod_season — «Сезон»; online_mod_episode — «Серия»
- online_mod_watch_ask — «какая это серия в Lampa?»; online_mod_watch_by — «По данным»; online_mod_watch_same — «Нумерация как в Lampa (TMDB)»; online_mod_watch_manual — «Выбрать сезон и серию вручную»; online_mod_watch_none — «Не связывать с карточкой»; online_mod_watch_match — «Сопоставить серии…»; online_mod_watch_reset — «Сбросить сопоставление»
- online_mod_by_episodes — «Выбор плеера»; online_mod_all_sources — «Все источники»; online_mod_resume — «Продолжить»; online_mod_start — «Начать просмотр»; online_mod_season_short — «С»; online_mod_episode_short — «Е»
- online_mod_variants_*: choose «несколько совпадений — выберите»; voices «озвучек:»; open «Открыть источник»; reset «Сбросить выбранный тайтл»; retry «Обновить»; top «Сделать первым»; up «Выше»; down «Ниже»; where «Где смотреть»; sources «Источников:»; found «Нашли в {x} из {n}»; searching «ещё ищут {k}»; failed «Не нашли серию»; error «Ошибка»; none «Нет серии»; none_sub «У источника нет этой серии»; failed_film «Не нашли фильм»; none_film «Нет фильма»; none_sub_film «У источника нет этого фильма»; pick «Выбрать тайтл»; best «лучшее»; unproven «номер не подтверждён:»; mine «вы смотрели»; mine_play «Смотреть в вашей озвучке»; from «с»; finding «Ищу вашу озвучку…»; lost «Ваша озвучка не нашлась»; total «озвучек найдено»; min «мин»; stopped «Вы остановились на {t} из {d}»; hint_ok «раскрыть / смотреть»; hold «удерж. OK»; hint_hold «действия и порядок»; retry_all «Обновить все»
- Натив: WhereScreen.java / Where.java / WatchPlace*.java (экран «Где смотреть») — точных строк не сверял.

## Группа B. Trakt (21182–21191)
- online_mod_trakt_id «Trakt: Client ID»; _secret «Trakt: Client Secret»; _in «Войти: код на экране, ввести на телефоне»; _out «Подключён. Нажмите, чтобы выйти»; _open «Откройте на телефоне и введите код:»; _signed «Trakt подключён»; _signed_out «Trakt отключён»; _expired «Код истёк, попробуйте ещё раз»; _failed «Trakt не ответил»; _nokeys «Укажите Client ID и Client Secret приложения Trakt»
- Натив: grep trakt не делал.

## Группа C. HDrezka, Alloha, Turbo, серверы (21192–21210)
- online_mod_original «Оригинал»; online_mod_rezka_premium_only «Перевод доступен только с HDrezka Premium»; online_mod_rezka_login_disabled «Вход в HDrezka без Tampermonkey-моста или своего сервера отключён: пароль ушёл бы через чужой прокси (Настройки → online_mod → HDrezka → «Адрес своего сервера»)»; online_mod_server_main «Основной»; online_mod_server_reserve «Резервный»; online_mod_alloha_no_server «Укажите адрес сервера Alloha в настройках»; online_mod_directors_cut « (Режиссёрская версия)»; online_mod_helper_server «Адрес своего сервера (server/)»; online_mod_helper_server_descr «Один сервер для Alloha, Turbo и HDrezka в браузере»; online_mod_turbo_no_server «Turbo работает через сервер Alloha: укажите его адрес в настройках Alloha»; online_mod_turbo_qr «С пульта галочку не нажать? Отсканируйте код телефоном и поставьте галочку там — окно закроется само.»; online_mod_turbo_captcha «Turbo: поставьте галочку «Подтвердите, что вы человек»»; online_mod_turbo_waiting «Turbo ждёт подтверждения: откройте балансер снова»
- online_mod_dub «Озвучка»; online_mod_sub «Субтитры»; online_mod_no_sources «У этой серии нет доступных источников»; online_mod_links «Ссылки»
- online_mod_lampac_server «Адрес Lampac (синхронизация просмотров)»; online_mod_lampac_server_descr «Подключает timecode.js с вашего Lampac: «просмотрено» общее на всех устройствах. Пусто — ничего не грузится. Действует после перезапуска Lampa. Lampa в браузере по https не загрузит http-адрес»
- Натив: Rezka.java / Alloha*.java / Turbo*.java (тексты ошибок не сверял).

## Группа D. Ошибки ссылки и капча (21211–21252)
- online_mod_nolink «Не удалось извлечь ссылку»; online_mod_blockedlink «К сожалению, это видео не доступно в вашем регионе»; online_mod_blockedlink_copyright «К сожалению, это видео не доступно по запросу правообладателей»; online_mod_waitlink «Работаем над извлечением ссылки, подождите...»; online_mod_captcha_address «Требуется пройти капчу по адресу: »; online_mod_captcha_proxy «Требуется пройти капчу. Попробуйте использовать зеркало вместо прокси»

## Группа E. Экран списка, меню (21253–21308)
- online_mod_balanser «Балансер»; online_mod_file_helper «Удерживайте клавишу "ОК" для вызова контекстного меню»; online_mod_clearmark_all «Снять отметку у всех»; online_mod_timeclear_all «Сбросить тайм-код у всех»; online_mod_query_start «По запросу»; online_mod_query_end «нет результатов»; online_mod_title «Онлайн»; online_mod_title_full «Онлайн Мод»

## Группа F. Настройки (прокси, потоки, история) (21309–21420)
- online_mod_use_stream_proxy «Проксировать видеопоток (Укр)»; online_mod_proxy_find_ip «Передавать свой IP прокси»; online_mod_proxy_other «Использовать альтернативный прокси»; online_mod_proxy_other_url «Альтернативный прокси»; online_mod_proxy_balanser «Проксировать»; online_mod_proxy_kp «Проксировать КиноПоиск»; online_mod_skip_kp_search «Не искать в КиноПоиск»; online_mod_iframe_proxy «Использовать iframe-прокси»; online_mod_prefer_http «Предпочитать поток по HTTP»; online_mod_prefer_mp4 «Предпочитать поток MP4»; online_mod_prefer_dash «Предпочитать DASH вместо HLS»; online_mod_collaps_lampa_player «Collaps: Встроенный плеер»; online_mod_full_episode_title «Полный формат названия серии»; online_mod_av1_support «AV1 поддерживается»; online_mod_save_last_balanser «Сохранять историю балансеров»; online_mod_clear_last_balanser «Очистить историю балансеров»

## Группа G. Kinobase, HDrezka, FanSerials, авторизация (21421–21581)
- online_mod_kinobase_mirror «Зеркало для Kinobase»; online_mod_kinobase_cookie «Куки для Kinobase»
- online_mod_rezka2_mirror «Зеркало для HDrezka»; _proxy_rezka2_mirror «Проксировать зеркало HDrezka»; online_mod_rezka2_name «Логин или email для HDrezka»; _password «Пароль для HDrezka»; _login «Войти в HDrezka»; _logout «Выйти из HDrezka»; _cookie «Куки для HDrezka»; _fill_cookie «Заполнить куки для HDrezka»; _show_premium «Показывать премиум-озвучки»; _fix_stream «Фикс видеопотока для HDrezka»; _prx_ukr «Прокси-сервер для HDrezka (Укр)»
- online_mod_fancdn_name «Логин для FanSerials»; _password «Пароль для FanSerials»; _cookie «Куки для FanSerials»; _fill_cookie «Заполнить куки для FanSerials»; _token «Токен для FanCDN»
- online_mod_authorization_required «Требуется авторизация»; online_mod_modss_vip «Доступно только в MODS's VIP»; online_mod_unsupported_mirror «Неподдерживаемое зеркало»; online_mod_anubis_required «Зеркало HDrezka под анти-ботом. Вставьте cookie в настройках HDrezka»; online_mod_secret_password «Секретный пароль»

## Группа H. Список похожих и фильтры (21582–21616)
- online_mod_seasons_count «Сезонов»; online_mod_episodes_count «Эпизодов»; online_mod_show_more «Показать ещё»; online_mod_audio_track «Дорожка»; online_mod_server «Сервер»

## Группа I. Filmix и подписка на перевод (21617–21707)
- online_mod_filmix_param_add_title «Добавить ТОКЕН от Filmix»; _add_descr «Добавьте ТОКЕН для подключения подписки»; _placeholder «Например: nxjekeb57385b..»; _add_device «Добавить устройство на Filmix»; online_mod_filmix_modal_text «Введите его на странице <filmixHost>/consoles в вашем авторизованном аккаунте!» (хост подставляется из `Utils.filmixHost()`); _modal_wait «Ожидаем код»; _copy_secuses «Код скопирован в буфер обмена»; _copy_fail «Ошибка при копировании»; _nodevice «Устройство не авторизовано»; _status «Статус»
- online_mod_voice_subscribe «Подписаться на перевод»; online_mod_voice_success «Вы успешно подписались»; online_mod_voice_error «Возникла ошибка»
- Натив: Filmix.java / FilmixPrefs.java (вход по коду устройства).

Из ключей, использованных в component, но НЕ определённых в этом блоке (берутся из самой Lampa): `settings_player_quality`, `torrent_serial_season`, `torrent_parser_voice`, `settings_rest_source`, `torrent_parser_reset`, `torrent_parser_label_title`, `torrent_parser_label_cancel_title`, `time_reset`, `player_lauch`, `copy_link`, `copy_secuses`, `copy_error`, `title_action`, `title_filter`, `torrent_serial_episode`.

---

# 4. resetTemplates (21711–21714)

- Что делает: заново регистрирует два HTML-шаблона Lampa (`Lampa.Template.add`).
- `online_mod` (21712): `<div class="online selector">` → `.online__body` → слева абсолютно позиционированная иконка 2.4em×2.4em (SVG 128×128: белое кольцо r=56 с толщиной линии 16 и белый треугольник «play») → `.online__title` (padding-left 2.1em) `{title}` → `.online__quality` (padding-left 3.4em) `{quality}{info}`.
- `online_mod_folder` (21713): то же, иконка — папка (SVG 128×112: белый прямоугольник rx=13, полупрозрачная верхняя вкладка 0.23, внутренний прямоугольник 0.51), те же `{title}`, `{quality}{info}`.
- Кто вызывает: loadOnline (23277), 23303. Шаблон `online_mod_folder` использует similars.
- Натив: OnlinePicker.java — внутренние классы `Play` (OnlinePicker.java:517, значок play) и `Folder` (497, значок папки), `Line` (453) — это соответствующие рисованные View.

---

# 5. Верхнеуровневые проверки

### checkMyIp (21716–21723)
- Что делает: если Storage.field `online_mod_proxy_find_ip` !== true — сразу `onComplite()`; иначе `Utils.checkMyIp(network, onComplite)`.
- Внутри `Utils.checkMyIp$1` (2372, вне моего диапазона): если IP уже известен — готово; иначе GET `https://api.ipify.org/?format=json` (timeout 10000, поле `ip`), при ошибке — `proxy('ip') + 'jsonip'` (timeout 10000, поле `ip`); `Utils.setMyIp`.
- Хранилище: читает `online_mod_proxy_find_ip`.
- Кто вызывает: loadOnline 23274, 22992, 23252, 23414; метод component.checkMyIp — 3526 (источник).
- Натив: не найдено (grep checkMyIp / ipify / online_mod_proxy_find_ip — пусто).

### checkCurrentFanserialsHost (21725–21770)
- Что делает: узнаёт, на какой домен сейчас переехал FanSerials (редирект), и запоминает его.
- Шаги: 1) `host = Utils.getCurrentFanserialsHost()`; если уже есть или НЕ debug — `onComplite()`; 2) `prox = Utils.proxy('cookie')`; `returnHeaders = androidHeaders`; если ни прокси, ни returnHeaders — `onComplite()`; 3) `user_agent = Utils.baseUserAgent()`; на Android заголовки `{'User-Agent': user_agent}`, иначе `{}`; 4) если есть прокси: к строке прокси добавляет `param/User-Agent=<encoded>/cookie_plus/param/Cookie=/head/`, `returnHeaders=false`; 5) `url = Utils.fanserialsHost() + '/'`; `network.clear()`, `network.timeout(10000)`; `network.native(Utils.proxyLink(url, prox, prox_enc, 'enc2t'), …, {headers, returnHeaders})`; 6) в ответе берёт `json.currentUrl`, `Utils.parseURL(...).origin` → `Utils.setCurrentFanserialsHost(origin)`; в любом случае `onComplite()`.
- Сеть: GET главная страницы FanSerials (хост из `Utils.fanserialsHost()`, зашифрован в коде), через прокси `cookie` (если есть) или напрямую на Android с заголовком `User-Agent`; берёт `currentUrl` (итоговый адрес после редиректов).
- Хранилище: переменная в памяти (`currentFanserialsHost`), не Storage.
- Кто вызывает: loadOnline 23275, 22993, 23253, 23415.
- Натив: FanSerials.java / FanSerialsRows.java (`pageUrl`) — слежения за переездом домена не нашёл (grep `currentUrl` пусто).

---

# 6. Интеграция с Modss (21772–21919)

Блок-комментарий (21772–21780): когда открыт экран MODS's (`Lampa.Activity.active().component === 'modss_online'`), в его список источников добавляются наши балансеры; выбор открывает наш `online_mod` с этим балансером. Без плагина modss.tv поведение прежнее. Хранилища и сети нет. Натив: не найдено (Modss в нативе нет).

- modssSourcesSnapshot (21781) — глобальный массив: снимок чужих источников Modss `{source, rawTitle, title, vip}`; потом используется как `object.modssSources` (читается в component.filter, 20635; кто кладёт его в object — вне моего диапазона, не искал).
- isModssScreen (21783–21790) — true, если активная активность — `modss_online`; при исключении false.
- modssFindBalancer (21792–21797) — ищет в `Balancers` элемент с данным `name`, иначе null.
- modssPrependSources (21799–21845) — принимает список источников Modss и возвращает: наши + чужие. Шаги: 1) пропускает пустые и свои (`item.online_mod`); запоминает имена `existing`; 2) пишет `modssSourcesSnapshot`: `source`, `rawTitle = title||source`, `title` без HTML-тегов и с одним пробелом, `vip = item.ghost === true`; оставляет только с source и title; 3) наши: `add(source)` пропускает отключённые, уже добавленные и те, что уже есть у Modss; пункт `{title: source.title, source: 'online_mod_' + name, online_mod: name}`; 4) порядок: сначала `preferred = ['narutobased','rezka2']`, потом остальные из `Balancers`; 5) результат `ours.concat(rest)`.
- modssWrapOnSelect (21847–21872) — оборачивает `filter.onSelect` (один раз, метка `__online_mod`): если тип 'sort' и выбран наш пункт (`a.online_mod`) — закрывает `Lampa.Select` и, если у активной активности есть `movie` или `card`, вызывает `loadOnline(card, a.online_mod)`; иначе зовёт оригинал.
- modssPatchFilter (21874–21898) — патчит экземпляр фильтра (один раз, метка `__online_mod_patched`): `filter.set` для типа 'sort' на экране Modss подменяет `items` через `modssPrependSources` и оборачивает onSelect; `filter.show` для 'sort' на экране Modss тоже оборачивает onSelect.
- initModssIntegration (21900–21919) — один раз подменяет `Lampa.Filter` на обёртку `ModssFilter`, которая создаёт настоящий фильтр и применяет `modssPatchFilter`; прототип сохраняется; метка `Lampa.Filter.__online_mod`. Кто вызывает: 23304.
- ModssFilter (21905) — вложенная функция из предыдущего пункта.

Рядом, но вне диапазона: `jumpToModss` (мой диапазон, строка 19735) — обратный путь из нашего экрана в Modss.

---

# 7. Последние строки диапазона (21921–21926)

Комментарий и заголовок `function episodeVariants(card, balancer, pin, done)` («По сериям»: источник без экрана). Сама функция — чужой диапазон; тут только отмечено, что она начинается на 21926.

---

# Сводка по количеству

Записано функций и методов (без учёта мелких замыканий-обёрток вроде `add` внутри filter): component — 1; методы `this.*` — 56 (proxy, fixLink, fixLinkProtocol, proxyLink, proxyStream, processSubs, proxyStreamSubs, source, checkMyIp, create, changeBalanser, updateQualityFilter, search, cleanTitle, kpCleanTitle, normalizeTitle, equalTitle, containsTitle, equalAnyTitle, containsAnyTitle, uniqueNamesShortText, decodeHtml, vcdn_api_search, kp_api_search, find, parsePlaylist, parseM3U, formatEpisodeTitle, proxyUrlCall, proxyCall, proxyCall2, proxyCall3, extendChoice, saveChoice, similars, reset, inActivity, loading, getDefaultQuality, renameQualityMap, filter, closeFilter, selected, append, contextmenu, empty, emptyForQuery, getLastEpisode, watchView, start, render, back, pause, stop, destroy, и присвоение watch.refresh); вложенные: jumpToModss, 11 внутри find (postprocess, display, vcdn_search_by_title, vcdn_search_by_id, vcdn_search, kp_search_by_title, kp_search_by_id, kp_search, vcdn_search_imdb, kp_search_imdb, letgo), selectQuality (в contextmenu), add (в filter); верхний уровень: logApp, initStorage, initLang, resetTemplates, checkMyIp, checkCurrentFanserialsHost, isModssScreen, modssFindBalancer, modssPrependSources, modssWrapOnSelect, modssPatchFilter, initModssIntegration, ModssFilter. Итого около 86 записей (с вложенными).

# Что не понял или не дочитал

- Весь диапазон 19532–21926 прочитан целиком, кроме того, что начиная с 21926 идёт уже чужая функция episodeVariants.
- Не понял: откуда берётся `object.modssSources` (его читает component.filter, 20635); кладёт его кто-то вне моего диапазона, я не искал.
- Не сверял построчно с нативом: фильтры сезон/озвучка/сервер, `formatEpisodeTitle`, `parseM3U`, `parsePlaylist`, таймлайны (`watch.*`), «По сериям» (`watch_pick`/`watch_pin`); для них указан только вероятный Java-файл, без утверждения, что поведение совпадает.
- Определения `watch`, `similarTitles`, `animeSkip`, `KP`, `Utils`, `Balancers`, `startsWith/endsWith`, `default_balanser` лежат вне диапазона; я их не читал (кроме Utils.checkMyIp, getCurrentFanserialsHost для описания сети).
- Нативный поиск делал только grep по характерным словам; «не найдено» значит, что grep по имени/адресу ничего не дал.
