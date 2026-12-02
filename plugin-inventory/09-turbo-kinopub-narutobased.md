# Опись online_mod.js, строки 16800–19532: балансеры Turbo, KinoPub, Naruto Based (+ applyOrder, moveBalancer)

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`. Натив: `/Users/banan/Developer/lampa-native-fork/app/src/local/lampanative`.
Для описания маршрутов помощника (helper) я дополнительно прочёл `/Users/banan/Developer/lampa/server/turbo.mjs` (только чтение); всё, что взято оттуда, помечено «[turbo.mjs]».

## Оглавление

Таблица «имя — строки» находится в конце файла, раздел «Оглавление (итог)». Части: 1 Turbo, 2 KinoPub, 3 Naruto Based, 4 список балансеров, applyOrder, moveBalancer.

---

# ЧАСТЬ 1. Turbo (строки 16797–16805 и 16800–17408)

Комментарий (16797–16799): Turbo = obrut.show через onomovie. Использует тот же helper-сервер, что и Alloha. obrut прячет плейлист за галочкой «я человек»; пользователь один раз ставит галочку в окне, которое отдаёт helper; helper хранит одобрение и дальше сам читает плейлисты.

Общие переменные `turbo(component, _object, config)` (16800–16816): `network = new Lampa.Reguest()`, `extract = {embed:'', seasons:null, movie:null}`, `object`, `select_title`, `server = Utils.helperServer()` (адрес helper из `online_mod_alloha_server`, см. строку 2632: обрезка пробелов и хвостовых `/`, добавляет `https://` если схемы нет), `filter_items = {}`, `choice = {season:0, voice:0, voice_name:''}`, `poll = null` (таймер опроса одобрения).

### turbo (строки 16800–17399)   [верхнего уровня]
- Что делает: конструктор балансера Turbo: сам ищет через onomovie ссылку на iframe Turbo, берёт у helper плейлист «сезоны → серии → озвучки → файлы по качеству», рисует список серий/фильмов, при нажатии берёт у helper ссылку и запускает плеер.
- Кто вызывает: сам компонент online_mod (создаёт balanser-объект по имени «Turbo»); регистрация балансера не в моём диапазоне.
- Натив: `Turbo.java` (весь балансер), `TurboRows.java` (разбор плейлиста в строки, `/turbo/voiceovers`), `TurboCheck.java` (галочка), `TurboRoute.java` (маршруты `/turbo/voiceovers` и `/turbo/stream.m3u8` в самом приложении), `PlayProxy.java` (`turbo(...)`, строка ~111–117).

### getJson (16818–16835)   [вложена в: turbo]
- Что делает: GET с разбором JSON.
- Шаги: 1. `network.clear()`. 2. `network.timeout(25000)`. 3. `network.native(url, ok, err, false, {dataType:'text'})`. 4. Если ответ строка — `JSON.parse` в try, при ошибке `null`. 5. Вызывает `ok(res)`; при ошибке `err(network.errorDecode(a, c))`.
- Сеть: любой адрес, без прокси (прямой native), заголовков не ставит.
- Кто вызывает: `search` (16848), `load` (16862).
- Натив: `Turbo.java` (общий запрос; отдельный метод по характерному слову не искал).

### this.search (16837–16858)   [вложена в: turbo]
- Что делает: по kinopoisk id или imdb id спрашивает у onomovie список плееров и берёт первый Turbo.
- Шаги:
  1. `object = _object`; `select_title = object.search || object.movie.title`.
  2. Если нет `server` (адрес helper не задан) — `component.empty(translate('online_mod_turbo_no_server'))`.
  3. `kp = parseInt(kinopoisk_id,10) || 0`; `imdb = object.movie.imdb_id || ''`. Если нет обоих — `component.emptyForQuery(select_title)`.
  4. `find(api, next)`: GET `https://onomovie.ru/api/players?<api>` (через getJson, 25 с); из `json.data` берёт первый элемент с `type === 'Turbo'` и непустым `iframeUrl`; если есть — `load(p.iframeUrl)`, иначе `next()`. Ошибка запроса — `component.empty`.
  5. Сначала `find('kinopoisk=<kp>')` если есть kp, иначе `find('imdb=<imdb>')`. Если по kp не нашлось и есть imdb — повторяет с `imdb=`; иначе `emptyForQuery`.
- Сеть: GET `https://onomovie.ru/api/players` параметр `kinopoisk=` или `imdb=`; без прокси; заголовков нет.
- Экран: `online_mod_turbo_no_server` (текст из словаря, не в моём диапазоне), пустой экран «по запросу ничего нет».
- Кто вызывает: компонент online_mod (метод search балансера).
- Натив: `Turbo.java`, константа `API = "https://onomovie.ru/api/players?"`, комментарий про поиск только по kp/imdb (строка 113).

### load (16860–16871)   [вложена в: turbo]
- Что делает: просит у helper плейлист iframe-ссылки.
- Шаги: 1. `extract.embed = embed`. 2. GET `server + '/turbo/playlist?url=' + encodeURIComponent(embed)`. 3. Если `res.verify` — вызывает `verify(embed)` (нужна галочка). 4. Если нет `res.file` или он пуст — `emptyForQuery`. 5. Иначе `shape(res.file)`, `component.loading(false)`, `filter()`, `append(filtred())`.
- Сеть: GET `<helper>/turbo/playlist?url=<embed>`; прокси нет; ответ [turbo.mjs]: либо `{file: [...]}` (урезанное дерево: title, t1, file, folder), либо `{verify:true, status}`.
- Кто вызывает: `search` (16852), `verify` после одобрения (16913).
- Натив: `Turbo.java` (читает embed сам и разбирает в `TurboRows.java`).

### verify (16873–16918)   [вложена в: turbo]
- Что делает: показывает окно с галочкой «я человек» и QR-кодом для телефона, пока helper не получит одобрение.
- Шаги:
  1. Если `component.watch_probe` (проба «По сериям») — окно не открывает, `component.empty(translate('online_mod_turbo_captcha'))`.
  2. `component.loading(false)`; запоминает текущий контроллер `Lampa.Controller.enabled().name`.
  3. `link = server + '/turbo/verify?url=' + encodeURIComponent(embed)`.
  4. Строит HTML: flex-контейнер высотой 70vh: слева `<iframe src=link>` (flex:1, чёрный фон), справа блок `.turbo-qr-box` шириной 15em с `.turbo-qr` (белый фон) и подписью `translate('online_mod_turbo_qr')`.
  5. Если есть `Lampa.Utils.qrcode` — рисует QR для `link`, при ошибке удаляет блок QR; если нет функции — удаляет блок QR сразу.
  6. `stop()` — `clearInterval(poll)`, `poll = null`, `Lampa.Modal.close()`, `Lampa.Controller.toggle(controller)`.
  7. `Lampa.Modal.open({title: translate('online_mod_turbo_captcha'), html, size:'large', onBack: stop + component.empty(translate('online_mod_turbo_waiting'))})`.
  8. `poll = setInterval(..., 2000)`: каждые 2 с `new Lampa.Reguest()`, таймаут 10 с, GET `server + '/turbo/status'` (dataType text), разбор JSON; если `poll` ещё жив и `res.approved` — `stop()`, `component.loading(true)`, `load(embed)`. Ошибки опроса игнорируются.
- Сеть: `<helper>/turbo/verify?url=` (в iframe и в QR: helper отвечает 302 на страницу embed, отданную с его же адреса, и дальше сам проксирует `/embed`, `/include`, `/build` на obrut [turbo.mjs]); `<helper>/turbo/status` -> `{approved: bool}`.
- Экран: модальное окно «large» с заголовком `online_mod_turbo_captcha`, QR и текст `online_mod_turbo_qr`; по Назад — закрыть и показать пустой экран `online_mod_turbo_waiting`.
- Кто вызывает: `load` (16864).
- Натив: `TurboCheck.java` (комментарий строка 143: «опрашивает снова, как плагин опрашивал /turbo/status»).

### shape (16921–16927)   [вложена в: turbo]
- Что делает: определяет форму плейлиста: сериал (сезоны → серии → озвучки) или фильм (плоский список озвучек, иногда на уровень глубже).
- Шаги: 1. `first = file[0]`; `node = first.folder[0]`. 2. Сбрасывает `extract.seasons` и `extract.movie` в null. 3. Если у first нет `folder`, но есть `file` — `extract.movie = file`. 4. Иначе если у `node` нет `folder` — `extract.movie = first.folder || []`. 5. Иначе `extract.seasons = file`.
- Кто вызывает: `load` (16866).
- Натив: `TurboRows.java` (разбор в строки; не сверял построчно).

### episodeNum (16929–16932)   [вложена в: turbo]
- Номер серии: первое число из `ep.title`, иначе `i + 1`.

### seasonSpan (16937–16949) вместе с переменными spanFor/spanOf (16935–16936)   [вложена в: turbo]
- Что делает: для каждого сезона плейлиста (по всем озвучкам) считает [мин, макс] номеров серий; результат кешируется, пока `extract.seasons` тот же массив. Нужно для `watch.chain` (передаётся как `watch_info.span`).
- Шаги: 1. Если `extract.seasons` не массив — null. 2. Если кеш для другого массива — пересчитать: для каждого сезона `s.folder` -> номера через `episodeNum` -> `[min, max]`, пустой сезон -> null. 3. Вернуть `spanOf`.
- Кто вызывает: передаётся функцией в `watch_info: { span: seasonSpan }` (17051); вызывает код «watch» вне моего диапазона.
- Натив: не найдено (по слову `span` не сверял).

### this.extendChoice (16951–16953) — вливает сохранённый выбор в `choice` через `Lampa.Arrays.extend(choice, saved, true)`.

### this.reset (16955–16965) — `component.reset()`, `choice` в начальное значение, `filter()`, `append(filtred())`, `component.saveChoice(choice)`.

### this.filter (16967–16974)
- Что делает: пользователь выбрал пункт в фильтре. `choice[a.stype] = b.index`; если тип `voice` — `choice.voice_name = filter_items.voice[b.index]`; `component.reset()`, `filter()`, `append(filtred())`, `component.saveChoice(choice)`.

### this.destroy (16976–16981) — `clearInterval(poll)`, `poll = null`, `network.clear()`, `extract = null`.

### filter (16983–17016)   [вложена в: turbo]
- Что делает: собирает список сезонов и озвучек для фильтра.
- Шаги: 1. `filter_items = {season:[], voice:[], voice_note:[]}`. 2. Если сериал: названия сезонов = `s.title` с заменой начала `Season` на `translate('torrent_serial_season')`; если пусто — `<Сезон> <i+1>`. 3. Если выбранного сезона нет — `choice.season = 0`. 4. Для серий выбранного сезона: для каждой озвучки `v` из `ep.folder` добавляет `v.title` в `filter_items.voice` (без повторов) и накапливает номера серий `eps[v.title]`. 5. Для каждой озвучки `voice_note` = `episodeRanges(номера)` (функция вне диапазона, строка 2201, «1-5,7-10 эп.»). 6. Если выбранной озвучки по индексу нет — `choice.voice = 0`. 7. Если задано `choice.voice_name` — ищет её индекс в `filter_items.voice`; нет — `choice.voice = 0`, есть и другой — переставляет. 8. `component.filter(filter_items, choice)`.
- Для фильма список озвучек в фильтре пуст (voice остаётся []).

### qualityLabels (17018–17024)   [вложена в: turbo]
- Из строки `"[720p]url,[Auto]url"` берёт подписи в квадратных скобках (`^\s*\[([^\]]+)\]`) и выкидывает те, где есть `auto` (без учёта регистра).

### filtred (17026–17067)   [вложена в: turbo]
- Что делает: строит строки списка.
- Сериал: для выбранных `season` и `voice` (если нет любого — пустой список). Для каждой серии `ep` ищет в `ep.folder` озвучку с `title === voice`; нет — серия пропускается. Элемент: `title = component.formatEpisodeTitle(choice.season+1, n)`, `quality` = последняя подпись из `qualityLabels(media.file)` или '', `info = ' / ' + Lampa.Utils.shortText(voice, 50)`, `season = choice.season+1`, `episode = n`, `file = media.file`, `voices = ep.folder || []` (все озвучки серии), `voice`, `s = choice.season` (индекс сезона с 0), `ep = i` (индекс серии с 0), `watch_info: {span: seasonSpan}`.
- Фильм: для каждого `media` из `extract.movie`: `title = media.title || select_title`, `quality` как выше, `info = ''`, `file = media.file`.
- Кто вызывает: `reset`, `filter`, `load`.
- Натив: `TurboRows.java`.

### obrutTrack (17070–17085)   [вложена в: turbo]
- Что делает: из ссылки obrut достаёт путь на CDN и номер озвучки. Последний сегмент пути ссылки — это путь CDN, записанный задом наперёд и закодированный base64; суффикс `-aN` — это номер аудиодорожки (голос).
- Шаги: 1. Делит `file` по запятым, каждую часть парсит `^\s*\[([^\]]+)\]\s*(\S+)`. 2. Берёт часть с `auto` или первую; нет — null. 3. Последний сегмент `pick[2]` (после последнего `/`) переворачивает посимвольно, дополняет `=` до кратности 4, `atob`; при ошибке null. 4. Если результат не начинается с `/` или не оканчивается на `.m3u8` — null. 5. `n` = число из `-v<цифры>-a<цифры>.m3u8` (последнее число), иначе 1. 6. Возвращает `{dir: путь до последнего '/' включительно, n}`.
- Кто вызывает: `getStream` (17250, 17255).

### voiceoversFor (17088–17117)   [вложена в: turbo]
- Что делает: строит для плеера Lampa меню озвучек (аудио) серии; выбор озвучки подменяет поток на месте.
- Шаги: 1. Если `element.multi_audio` — undefined (озвучки уже дорожки одного файла). 2. `list` = озвучки серии `element.voices` с непустым `file`; если меньше 2 — undefined. 3. `cur` = индекс озвучки с `title === element.voice`, иначе -1. 4. Возвращает массив треков `{name: m.title, selected: i == cur}`; у каждого свойство `enabled` через `Object.defineProperty`: setter — если `v` ложно или `i == cur` ничего; иначе `prev = cur`, `cur = i`, `switchVoice(element, data, items, m, откат: cur = prev)`; getter — `i == cur`. Меню само переносит галочку (как у аудио Alloha).
- Плеер: поле `voiceovers` в объекте для плеера (`first.voiceovers`, `cell.voiceovers`).
- Кто вызывает: `switchVoice` (17159), `append` (17324, 17346, 17358).

### switchVoice (17119–17174)   [вложена в: turbo]
- Что делает: когда пользователь в плеере выбрал другую озвучку: резолвит ссылку этой озвучки и подменяет поток на месте.
- Шаги:
  1. Если нет `Lampa.PlayerPanel.listener` — выход.
  2. `t = data.voiceReq = {}` (метка запроса, чтобы отбросить устаревшие); `now` = текущий url плеера `Lampa.Player.playdata().url` (если есть) или `data.url`.
  3. `getStream({file: v.file}, ...)`.
  4. При успехе (если `data.voiceReq === t`): `q = component.renameQualityMap(res.qualitys) || {}`; `hit` — ключ качества в `data.quality`, чей url равен `now`, иначе равен `data.url`.
  5. Объект `data.quality` обновляется на месте (плеер держит его по ссылке): для ключей, которые есть в `q` — новое значение, остальные удаляются.
  6. `url` = `q[hit]` если есть, иначе `component.getDefaultQuality(res.qualitys, res.stream, undefined, true)`; `data.url = url`.
  7. `element.file/voice/stream/stream_time/qualitys` обновляются, `element.stream_ddd = false`.
  8. Для остальных элементов списка `items`: находит у них озвучку с таким же `title`, ставит `e.file`, `e.voice`, `e.stream = null`; если у них есть `cell` с `resolve` — возвращает `cell.url = cell.resolve` и пересчитывает `cell.voiceovers`.
  9. Если озвучка есть в `filter_items.voice` — `choice.voice`, `choice.voice_name`, `component.saveChoice(choice)`.
  10. `Lampa.PlayerPanel.listener.send('quality', {name: hit || 'auto', url: url})`.
  11. При ошибке (и тот же `t`) — вызывает `revert()` и `Lampa.Noty.show(translate('online_mod_nolink'))`.
- Сеть: через `getStream` (см. ниже).
- Плеер: подменяет `data.url`, `data.quality` на месте; шлёт событие `quality`.
- Кто вызывает: сеттер `enabled` в `voiceoversFor`.
- Натив: не найдено точно (в нативе голоса отдаются через `/turbo/voiceovers` для DDD, `Turbo.java` 253–269).

### getStream (17178–17285)   [вложена в: turbo]  — ГЛАВНОЕ: что уходит в плеер
- Что делает: из строки `"[720p]url,[Auto]url"` (поле `file`) получает ссылку на поток и набор качеств. Резолвится одна ссылка, остальные качества выводятся из неё; плеер грузит их напрямую. Ссылки CDN имеют часовой срок, поэтому готовый набор переиспользуется 30 минут.
- Шаги (общие):
  1. Кеш: если `element.stream` есть, прошло меньше `30*60*1000` мс от `element.stream_time` и `!!element.stream_ddd === isExternalAndroidPlayer()` — сразу `call(element)`. (shortcut из комментария: ячейка списка хранит первую резолвленную ссылку; после часа в том же сеансе плеера ссылка устареет.)
  2. **Ветка внешнего Android-плеера (DDD)** — если `isExternalAndroidPlayer()` (Android и поле `player` = `android`) и у элемента есть `voices` и есть `extract.embed`:
     - `tail = '&e=' + encodeURIComponent(extract.embed) + '&s=' + element.s + '&ep=' + element.ep`.
     - Для каждой части `file` (`[метка] url`): `link = server + '/turbo/stream.m3u8?u=' + encodeURIComponent(url) + tail`. Если метка содержит `auto` — это `linkAuto`; если метка числовая — `linkMap[метка] = link`.
     - `linkLabels` — числовые метки по убыванию. `element.stream = linkAuto || linkMap[самая высокая] || ''`; `stream_time = Date.now()`; `qualitys = linkMap` (или false, если нет числовых); `subtitles = false`; `multi_audio = false`; `stream_ddd = true`. Если `stream` пуст — `error()`, иначе `call(element)`.
     - Комментарий: ссылки должны быть на origin helper, потому что DDD спрашивает у helper озвучки этой серии (заголовок `X-DDD-Voiceover-Path`); helper отдаёт CDN-плейлист с абсолютными ссылками. Сети в этой ветке нет.
  3. **Основная ветка** (браузер, Lampa-плеер, или внешний плеер без voices): разбирает `file` на `parts = [{label, url}]` (регулярка `^\s*\[([^\]]+)\]\s*(\S+)`); пусто — `error()`.
  4. `pick` = часть с `auto`; иначе с максимальной числовой меткой; иначе первая. `hasAutoPart`, `pickIsAuto`.
  5. Запрос: `new Lampa.Reguest()`, таймаут 20000, GET `server + '/turbo/stream?json=1&u=' + encodeURIComponent(pick.url)` (dataType text).
  6. Ответ — JSON `{url}` (иначе `error()`): helper [turbo.mjs] идёт на obrut с `Referer` (браузер его не может выставить), получает 3xx на CDN, меняет хост `z.superdupercdn.com` на `lucky.z.superdupercdn.com` и отдаёт `{url: <helper>/turbo/cdn/<хост><путь>}`.
  7. `base` = `res.url` до последнего `/` включительно. `track` = `(-v<N>-a<M>)` из `res.url`, если ссылка оканчивается на `-vN-aM.m3u8` (+ необязательно `?...`), иначе ''. (Голос — аудиодорожка одного файла, выбирается суффиксом имени `hls-v1-a3.m3u8`; производные ссылки сохраняют его.)
  8. `map`: для каждой части с числовой не-auto меткой: если метка == метке выбранной — `res.url`, иначе `base + <число> + '.mp4:hls:manifest' + track + '.m3u8'`.
  9. `auto`: если выбранная auto — `res.url`; иначе если в файле есть auto-часть — `base + 'hls' + track + '.m3u8'`.
  10. **Мульти-аудио (одна дорожка на голос в одном мастер-плейлисте)**: `own = obrutTrack(element.file)` только если у элемента есть `voices` и `Lampa.Platform.is('browser')`. Если есть `own`: из `element.voices` собирает `group` (`{n, title}`) — озвучки с тем же `dir`, без повторов по `n`.
  11. `qlabels` = метки, числа которых из `[240,360,480,720,1080]` (helper знает битрейты CDN только для них); `qs` = эти числа по возрастанию.
  12. `element.multi_audio = group.length >= 2 && qs.length > 0 && group.length === число озвучек с file` (каждый голос должен быть дорожкой этого файла, иначе озвучки на других файлах пропадут из плеера).
  13. Если `multi_audio` (shortcut: проверен только hls.js с мастер-плейлистом; выбор дорожки в плеере не сохраняется как голос — следующая серия начнётся с голоса фильтра): `dir = res.url` без `?...`; `common = server + '/turbo/master.m3u8?base=' + encodeURIComponent(dir до последнего '/' включительно) + '&a=<n>:<title>' (по одному на голос, значение кодируется) + '&d=' + own.n + '&aq=' + qs[0]`. `map` заново: для каждой метки из `qlabels` — `common + '&q=<метка>'`; `auto = common + '&qs=' + qs.join(',')`.
  14. `labels` = ключи `map` по убыванию. `element.stream = auto || map[самая высокая] || ''`; `stream_time = Date.now()`; `stream_ddd = false`; `qualitys = map` (или false); `subtitles = false`. Если `stream` непуст — `call(element)`, иначе `error()`. При ошибке сети — `error()`.
- Сеть: GET `<helper>/turbo/stream?json=1&u=<ссылка obrut>`; заголовков не ставит; прокси нет (прямой на helper).
- Плеер (то, что дальше попадёт в `first`): `element.stream` (главная ссылка), `element.qualitys` (карта качеств «метка -> ссылка», числовые метки), `subtitles = false`.
- Кто вызывает: `switchVoice` (17123), `append` (17313, 17337, 17386).
- Натив: `Turbo.java` строка ~162 (комментарий «getStream (~17181)»: внешнему плееру с озвучками — ссылка helper `/turbo/stream.m3u8`, сеть не нужна); `PlayProxy.turbo(...)` строки ~111–117 собирает `base + "/turbo/stream.m3u8?u=...&e=...&s=...&ep=..."`; `TurboRoute.java` отвечает по `/turbo/stream.m3u8` и `/turbo/voiceovers`. Маршруты `/turbo/stream`, `/turbo/master.m3u8`, `/turbo/cdn/` в нативе не искал по отдельности: PlayProxy.java 193 говорит «из маршрутов helper приложение отдаёт /sub.vtt, /skips, /voiceovers и /turbo/stream.m3u8, /turbo/voiceovers».

### append (17287–17398)   [вложена в: turbo]
- Что делает: рисует строки списка и вешает запуск плеера.
- Шаги:
  1. `component.reset()`; `viewed = Lampa.Storage.cache('online_view', 5000, [])`; `last_episode = component.getLastEpisode(items)`.
  2. Для каждого элемента: если сериал — `translate_episode_end = last_episode`, `translate_voice = filter_items.voice[choice.voice]`.
  3. `hash` = `Lampa.Utils.hash` строки `[season, season>10 ? ':' : '', episode, original_title]` (сериал) или `original_title` (фильм). `view = component.watchView(element, hash, items)`.
  4. `item = Lampa.Template.get('online_mod', element)`; `hash_file` = hash строки с добавлением озвучки `filter_items.voice[choice.voice]` (сериал) или `original_title + title` (фильм).
  5. `element.timeline = view`; к item добавляется `Lampa.Timeline.render(view)`; если есть `Lampa.Timeline.details` — добавляет в `.online__quality` строку `details(view, ' / ')`.
  6. Если `hash_file` в `viewed` — добавляет значок звезды `torrent-item__viewed` (шаблон `icon_star`).
  7. По `hover:enter`: если `element.loading` — выход; если `object.movie.id` — `Lampa.Favorite.add('history', object.movie, 100)`; `element.loading = true`; `getStream(element, ok, fail)`.
  8. В `ok`: `element.loading = false`; `first = {anime_skip: skipOf(element), url: component.getDefaultQuality(element.qualitys, element.stream, undefined, true), quality: component.renameQualityMap(element.qualitys), subtitles: element.subtitles, timeline: element.timeline, title: element.season ? element.title : select_title + (element.title == select_title ? '' : ' / ' + element.title)}`.
  9. `first.voiceovers = voiceoversFor(element, first, items)` (shortcut: у `first` нет резолвера, поэтому озвучка, выбранная на следующей серии, дойдёт до него только после повторного открытия из списка).
  10. Если внешний Android-плеер и у элемента есть `voices`: `first.voiceoverPath = server без схемы и хоста + '/turbo/voiceovers'` (то есть `/turbo/voiceovers`, если helper на корне; путь, который DDD спрашивает у адреса самой серии).
  11. Сериал и `Lampa.Platform.version` (приложение, не браузер): плейлист `playlist` из всех `items`: для текущего — `first`; для остальных — ячейка `cell` с `anime_skip`, функцией `url(call)` (ленивое разрешение: `getStream(elem, ...)`; если за это время озвучка сменилась (`elem.file !== f`) — `elem.stream = null` и повторно `cell.resolve(call)`; иначе `cell.url = getDefaultQuality(...)`, `cell.quality = renameQualityMap(...)`, `cell.subtitles`, `cell.voiceovers = voiceoversFor(elem, cell, items)`, `call()`; при ошибке `cell.url = ''` и `call()`), `timeline`, `title`. `cell.resolve = cell.url`; `cell.voiceovers` задаётся сразу; `elem.cell = cell`. Затем `playWithoutPreroll(first, playlist)`.
  12. Иначе `playWithoutPreroll(first, [first])`.
  13. Если `hash_file` не в `viewed` — добавляет, рисует звезду, `Lampa.Storage.set('online_view', viewed)`.
  14. Ошибка получения потока: `element.loading = false`, `Lampa.Noty.show(translate('online_mod_nolink'))`.
  15. `component.append(item)`; `component.contextmenu({item, view, viewed, hash_file, element, file(call)})`, где `file` через `getStream` отдаёт `{file: element.stream, quality: element.qualitys}`, при ошибке `Noty online_mod_nolink`.
  16. После цикла `component.start(true)`.
- Хранилище: читает/пишет `online_view` (кеш 5000 записей).
- Плеер (итог): `first = {anime_skip, url, quality, subtitles, timeline, title, voiceovers[, voiceoverPath]}`; для сериала в приложении также `playlist` (ячейки с ленивым `url(call)`). Голоса как аудио: либо `voiceovers` (меню озвучек Lampa-плеера, сеттер `enabled`), либо `multi_audio` — одна ссылка на `/turbo/master.m3u8` с дорожками `EXT-X-MEDIA TYPE=AUDIO`; для DDD — `voiceoverPath` и ссылки `/turbo/stream.m3u8` с хвостом `e,s,ep`.
- Кто вызывает: `reset`, `filter`, `load`.
- Натив: `Turbo.java` / `TurboRows.java` / `Online.java` (строка 154: «Where the player lists and switches the row's voices (the plugin's X-DDD-Voiceover-Path)»).

## Что идёт в плеер от Turbo — сводка

1. Объект первой серии `first`: `url` (из `getDefaultQuality`), `quality` (карта метка -> ссылка), `subtitles` (всегда false), `timeline`, `title`, `anime_skip` (из `skipOf`), `voiceovers` (если озвучек файла >= 2 и это не multi_audio), `voiceoverPath` (только DDD с voices).
2. Разные режимы ссылки:
   - DDD (внешний Android-плеер) с озвучками: ссылки `<helper>/turbo/stream.m3u8?u=<ссылка obrut>&e=<embed>&s=<сезон с 0>&ep=<серия с 0>` (на каждое качество и auto), `stream_ddd = true`, `multi_audio = false`, `voiceoverPath = /turbo/voiceovers`. DDD затем спрашивает `GET /turbo/voiceovers?...` и получает `{voiceovers:[{id,name,selected,url,qualities:[{name:'720p',url}]}]}` [turbo.mjs, `dddVoiceovers`].
   - Браузер, озвучки — дорожки одного файла (multi_audio): `<helper>/turbo/master.m3u8?base=<CDN-папка через /turbo/cdn/>&a=<n>:<название голоса>(повтор)&d=<номер выбранного голоса>&aq=<самое низкое качество>&q=<одно качество>` для каждого качества, `&qs=<список>` для auto. Helper строит мастер-плейлист: каждый голос — `#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME=...,DEFAULT/AUTOSELECT,URI=<base><aq>.mp4:hls:manifest-v1-a<n>.m3u8`, каждое качество — `#EXT-X-STREAM-INF` с BANDWIDTH/RESOLUTION из таблицы (240: 406000, 360: 696000, 480: 1328000, 720: 2892000, 1080: 5592000) [turbo.mjs].
   - Остальные случаи: ссылки на CDN через helper `/turbo/cdn/<хост>/...`, ответ `/turbo/stream?json=1`; качества выводятся из пути `<число>.mp4:hls:manifest<-vN-aM>.m3u8`; auto = `hls<-vN-aM>.m3u8`.
3. Смена голоса в Lampa-плеере: `switchVoice` резолвит ссылку нового голоса и обновляет `data.url`/`data.quality` на месте, шлёт `PlayerPanel.listener 'quality'`.

## Маршруты helper для Turbo (из плагина; детали из [turbo.mjs])

| Маршрут | Кто и как | Что отдаёт |
|---|---|---|
| `GET /turbo/playlist?url=<embed>` | `load` (16862) | `{file:[...]}` или `{verify:true,status}`; helper принимает только https и хост `*.obrut.show` |
| `GET /turbo/verify?url=<embed>` | `verify` (iframe и QR) | сбрасывает approval и отвечает 302 на страницу embed на собственном origin; дальше helper проксирует `/embed`,`/include`,`/build` на obrut |
| `GET /turbo/status` | опрос каждые 2 с | `{approved:bool}` |
| `GET /turbo/stream?json=1&u=` | `getStream` | `{url:<helper>/turbo/cdn/...}` |
| `GET /turbo/stream.m3u8?u=&e=&s=&ep=` | DDD | CDN-плейлист с абсолютными ссылками через `/turbo/cdn/` |
| `GET /turbo/master.m3u8?base=&a=&d=&aq=&q=|&qs=` | Lampa-плеер (browser, multi_audio) | мастер-плейлист с аудиодорожками |
| `GET /turbo/cdn/<хост>/<путь>` | плеер | прокси CDN (плейлисты переписываются, сегменты потоком, Range пробрасывается) |
| `GET /turbo/voiceovers?e=&s=&ep=&u=` | DDD по `voiceoverPath` | JSON озвучек серии (`dddVoiceovers`) |

Натив: `TurboRoute.java` (/turbo/voiceovers и /turbo/stream.m3u8), `PlayProxy.java` (строки 111–117, 180, 193), `Turbo.java` 253–272.

### turbo.initSettings (17401–17403) — `helperSettings('Turbo', 'online_mod_turbo')`: создаёт раздел настроек Turbo и параметр адреса helper (функции `helperSettings` и `addHelperServerParam` — вне диапазона, строки 16759 и далее).
### turbo.hideSettings (17405–17407) — прячет `[data-component="online_mod_turbo"]` в теле настроек.

---

# ЧАСТЬ 2. KinoPub (строки 17410–18189)

### kinopub (17410–18139)   [верхнего уровня]
- Что делает: балансер KinoPub: ищет в API `api.srvkp.com`, выбирает карточку, получает файлы HLS и запускает плеер.
- Переменные (17411–17428): `network`, `extract = {}`, `object`, `select_title`, `prefer_http = Lampa.Storage.field('online_mod_prefer_http') === true`, `prox = component.proxy('kinopub')`, `embed = 'https://api.srvkp.com/v1/'`, `token` = `Utils.decodeSecret([...32 числа...])` (токен из кода, значение не переписываю), `server = 'ru'`, `hls_type = 'hls'`, `replace_mask = /\/(pd|http|hls4|hls2|hls)\/[^\/]*/`, `filter_items`, `choice = {season:0, voice:0, voice_name:''}`, `secret = ''`.
- Натив: grep по `srvkp`, `items/search`, `master-v1a`, `kinopub` по всем `*.java` — ничего не найдено. KinoPub в плагине к тому же `disabled: true` (19482).

### decodeSecretToken (17430–17435)   [вложена в: kinopub]
- Заглушка: тело — блок `{ if (callback) callback(); return; }`; просто вызывает callback. Ничего не расшифровывает.
- Кто вызывает: `this.search` (17572).

### kinopub_api_search (17437–17445)   [вложена в: kinopub]
- Что делает: GET к API KinoPub через прокси.
- Шаги: `network.clear()`, `network.timeout(10000)`, `network.native(component.proxyLink(embed + api, prox), cb, err)`; ответ без своего разбора передаётся в `callback(json)`; ошибка — `error(network.errorDecode(a, c))`.
- Сеть: GET `https://api.srvkp.com/v1/<api>`; прокси — `component.proxyLink(..., prox)` (прокси включается настройкой `online_mod_proxy_kinopub`); заголовков нет.
- Кто вызывает: `this.search` (17573), `success` (17627).

### this.search (17452–17577)   [вложена в: kinopub]
- Что делает: ищет по названию, сужает кандидатов; если однозначно — открывает, иначе показывает список похожих.
- Шаги:
  1. `object = _object`; `select_title = object.search || object.movie.title`. Если `this.wait_similars` и `data[0].is_similars` — `success(data[0])` (пользователь выбрал из списка похожих).
  2. `search_date = object.search_date || (!object.clarification && (release_date || first_air_date || last_air_date)) || '0000'`; `search_year = parseInt(первые 4 символа)`.
  3. `orig_titles` = заголовки из `alternative_titles.results` + `original_title` + `original_name`.
  4. `display(items)` (вложена): если массив не пуст: каждому элементу с названием вида «A / B» ставит `full_title`, `title = A`, `orig_title = B`. Если не `clarification` и есть `imdb_id` или `kinopoisk_id`: `imdb_id` = число без первых двух символов (`tt`), `kp_id`; фильтрует `items` по совпадению `c.imdb == imdb_id` или `c.kinopoisk == kp_id`; нашлось — `items = tmp`, `is_sure = is_imdb = true`. Далее `cards = items`; если `orig_titles` — фильтр `component.containsAnyTitle([orig_title, title, full_title], orig_titles)`, нашлось — `cards`, `is_sure = true`; если `select_title` — фильтр по `[select_title]`, нашлось — `cards`, `is_sure = true`; если карт > 1 и есть год: сначала `year == search_year`, иначе год в окне `(search_year-2, search_year+2)` (исключая границы); если нашлось — `cards`. Затем если одна карта, `is_sure` и не `is_imdb`: проверка года (окно ±1), и точное равенство названия (`component.equalAnyTitle`) с `orig_titles` или `select_title` -> `is_sure`. Если одна карта и `is_sure` — `success(cards[0])`; иначе `wait_similars = true`, всем `items` ставит `is_similars = true`, `component.similars(items)`, `component.loading(false)`. Если массива нет — `component.emptyForQuery(select_title)`.
  5. Параметры запроса: `items/search` + `access_token=<token>` + `perpage=100` + `field=title` + `q=<select_title>` (через `Lampa.Utils.addUrlComponent`).
  6. `decodeSecretToken(function(){ kinopub_api_search(params, json => display(json && json.items), error) })`, `error = component.empty.bind(component)`.
- Сеть: GET `https://api.srvkp.com/v1/items/search?access_token=(ключ из кода)&perpage=100&field=title&q=<название>`; через прокси `kinopub`; из ответа берёт `items`.
- Экран: список «похожих» (`component.similars`) или пустой экран.
- Кто вызывает: компонент online_mod.
- Натив: не найдено.

### this.extendChoice (17579) — вливает сохранённое в `choice`.
### this.reset (17587–17597) — сброс фильтра: `component.reset()`, `choice` начальный, `filter()`, `append(filtred())`, `saveChoice`.
### this.filter (17606–17613) — как у Turbo: `choice[a.stype] = b.index`; для `voice` ещё `voice_name`; `reset`, `filter`, `append`, `saveChoice`.
### this.destroy (17619–17622) — `network.clear()`, `extract = null`.

### success (17624–17635)   [вложена в: kinopub]
- Что делает: берёт полную карточку выбранного элемента.
- Шаги: GET `items/<item.id>` + `access_token=<token>`; если в `json.item` есть `videos` (не пусто) или `seasons` (не пусто) — `component.loading(false)`, `extractData(json.item)`, `filter()`, `append(filtred())`; иначе `component.emptyForQuery(select_title)`; ошибка — `component.empty`.
- Сеть: GET `https://api.srvkp.com/v1/items/<id>?access_token=(из кода)` через прокси `kinopub`.

### extractData (17642–17657)   [вложена в: kinopub]
- `extract = item`; для каждой серии (`seasons[].episodes[]`) или `videos[]` ставит `.streams = extractFiles(...)`.

### extractFiles (17659–17813)   [вложена в: kinopub]
- Что делает: из `media.files` собирает список потоков (http, hls4, hls2, hls) с качеством, кодеком, субтитрами.
- Шаги: для каждого `file` с `file.url`: `label = file.quality || file.h + 'p' || '360p ~ 1080p'`.
  1. Тип `http` (если есть `url.http` и `file.file`): базу ищет по регулярке `^(.*)\/demo\/demo\.mp4(.*)$`, иначе по позиции `/<file.file>` в url; `base_url` = база; если `replace_mask && secret` — заменяет по маске на `secret` (`secret` в этом коде всегда ''); `component.fixLinkProtocol(base_url, prefer_http, 'full')`. Субтитры (если у media): `{label: sub.lang + (forced ? ' - forced' : ''), url: component.processSubs(base_url + '/subtitles/' + sub.file + '?loc=' + server)}` (`'ru'`); если пусто — false. Элемент `{height, quality_id, label, codec, type:'http', params, file: base_url + '/' + file.file, subtitles}`.
  2. Тип `hls4` (`url.hls4`): базу по `^(.*)\/demo\.m3u8(.*)$` или по `/<media.id>.m3u8`; файл `base/<media.id>.m3u8`; та же замена и fixLinkProtocol; субтитры берёт те же, что посчитаны выше (переменная `subtitles`).
  3. Тип `hls2` — то же, `type:'hls2'`.
  4. Тип `hls` (если `url.hls` и `file.file`): база по `^(.*)\/demo\/master-v1a1\.m3u8(.*)$` или по позиции `file.file`; файл `base + '/' + file.file`; `type:'hls'`.
  5. Сортировка: по `height` убыванию, затем `quality_id`, `label`, `codec`, `type` (убывание по строкам).
- Кто вызывает: `extractData`.

### getVoiceName (17815–17829)   [вложена в: kinopub]
- Название озвучки: при `full` — `type.title - author.title` (непустые, через « - »); иначе — если `type.title == 'Оригинал'`, то он, иначе `author.title` или `type`. Если название есть — добавляет ` (lang)` когда `lang` есть и не `und` и не `rus`; если названия нет — `audio.lang || ''`.

### getVoiceChoice (17831–17878)   [вложена в: kinopub]
- Что делает: из аудиодорожек серии выбирает ту, что соответствует выбранной озвучке фильтра (`filter_items.voice_info[choice.voice]`); возвращает дорожку, если осталась ровно одна, иначе null.
- Шаги: берёт `type`, `author` (пусто, если не `full` и тип «Оригинал»), `lang`. Если `author`: оставляет дорожки с тем же автором; при `type && full` — ещё с тем же типом. Если `lang` — оставляет с тем же языком. Если нет автора: оставляет дорожки (`!full` и тип «Оригинал») или без автора, затем при `type` — с тем же типом. Каждый фильтр применяется только если результат не пуст.

### filter (17884–17925)   [вложена в: kinopub]
- Строит фильтр: сезоны `«Сезон» + number + (title ? ' - ' + title : '')`; озвучки: для сериала или фильма с > 1 видео — собирает уникальные `getVoiceName(audio)` по всем `audios` серий выбранного сезона (или всех videos), заполняет `voice_info` самими объектами audio. Дальше та же коррекция `choice.voice` / `voice_name`, `component.filter(filter_items, choice)`.

### filtred (17932–18011)   [вложена в: kinopub]
- Сериал: для серий выбранного сезона: `audio = getVoiceChoice(audios)`; если нет — `audio = {}`, название = `component.uniqueNamesShortText(имена, 80)`. Элемент: `title = component.formatEpisodeTitle(season.number, episode.number, episode.title)`, `orig_title = extract.title || select_title`, `quality = extract.quality ? extract.quality+'p' : '360p ~ 1080p'`, `info = ' / ' + voice_name`, `season = '' + season.number`, `episode = parseInt(episode.number)`, `audio_index = audio.index`, `media = episode`.
- Фильм с > 1 `videos` (многосерийный фильм): элементы по videos: `title = номер + (title ? ' - ' + title : '')`, `season: 1`, `episode`, те же поля.
- Фильм с одним видео: элемент на каждую аудиодорожку: `title = getVoiceName(audio, true) || video.title || select_title`, `info = codec (если не aac)`, `audio_index`, `media = video`.

### getFile (18019–18064)   [вложена в: kinopub]
- Что делает: выбирает поток для серии.
- Шаги: 1. `items = media.streams` отфильтрованные по `type === hls_type` ('hls'). 2. Если есть h265 — оставляет только их. 3. Потом тот же приём для h264, но уже по списку после шага 2: если h265 нашёлся, в списке остались только h265 и фильтр h264 ничего не меняет; h264 выбирается только когда h265 нет (предпочтение: h265, потом h264, потом всё остальное). 4. Если не пусто: `file_end` = для `hls`: `/master-v1a<audio_index>.m3u8` если есть `audio_index`, иначе `/master.m3u8`; + `?loc=ru`. `file = items[0].file + file_end`; `subtitles = items[0].subtitles`. Если есть потоки с другим `file` — `quality = {label: file+file_end}` по всем.
- Плеер: возвращает `{file, quality, subtitles}`. Голос как аудио: дорожка выбирается суффиксом `/master-v1a<N>.m3u8` в ссылке (номер из `audio.index`).
- Кто вызывает: `append` (18088, 18102, 18133).

### append (18070–18138)   [вложена в: kinopub]
- Что делает: рисует список; по Enter запускает плеер.
- Шаги: как у Turbo (хеши, `watchView`, `Timeline.render`, `details`, звезда). По `hover:enter`: `Favorite.add('history', object.movie, 100)` если есть id; `extra = getFile(element)`; если есть `extra.file`: `first = {url: component.getDefaultQuality(extra.quality, extra.file), quality: component.renameQualityMap(extra.quality), subtitles: extra.subtitles, timeline, title: season ? title : select_title + (title == select_title ? '' : ' / ' + title)}`; если сериал — плейлист из всех `items` (для каждого `getFile(elem)`, поля url/quality/subtitles/timeline/title); иначе `[first]`. Если плейлист > 1 — `first.playlist = playlist`. `playWithoutPreroll(first, playlist)`. Отмечает просмотренным (`online_view`, звезда). Нет файла — `Noty online_mod_nolink`. Контекстное меню: `file(call)` отдаёт `getFile(element)`.
- Хранилище: `online_view`.
- Плеер: `url`, `quality`, `subtitles`, `timeline`, `title`, `playlist` (без `voiceovers`, без `anime_skip`).

### kinopub.initSettings (18141–18185)
- Если компонент `online_mod_kinopub` уже есть — выход. Добавляет компонент настроек «KinoPub» с иконкой sprite-settings и кнопку-папку в `online_mod`; затем параметр-переключатель `online_mod_proxy_kinopub` (по умолчанию false) с названием `translate('online_mod_proxy_balanser') + ' KinoPub'`. Параметр `show_all` не используется.
### kinopub.hideSettings (18187–18189) — прячет `[data-component="online_mod_kinopub"]`.

---

# ЧАСТЬ 3. Naruto Based (строки 18191–19248)

Комментарий (18191–18197): сайт `anime.home.kopenkin.tech`, его «Lampa-friendly» API: `/api/catalog?q=...` — поиск; `/api/series/<slug>` — сериал, серии, зеркала; `/api/lampa/play/<slug>` — 302 на проксированный mp4 (с учётом языка).

Натив для всей части: Java-файла с балансером Naruto Based НЕТ. grep по `kopenkin`, `api/player/based`, `api/lampa/play`, `api/catalog`, `api/series`, `naruto_based_language`, `jina` по всем `*.java` — пусто. В нативе есть только: имя «Naruto Based» в списке порядка `Online.java` (строка 178, `ORDER`; но `register(...)` для него в статическом блоке `Online.java` 180–186 нет), и разбор серий Naruto Based для места в нумерации `WatchPlace.java` (375 «One episode of Naruto Based as nbParts reads it», 508 `decide.part`).

Общие переменные `narutobased(component, _object, config)` (18198–18211): `network`, `qualityResolver = new Lampa.Reguest()` (отдельный клиент для получения качеств), `qualityCache = {}`, `playingInProgress = false`, `object`, `extract = null`, `select_title`, `site` = `Lampa.Storage.get('online_mod_narutobased_site','')` без хвостовых `/`, иначе `https://anime.home.kopenkin.tech`, `filter_items`, `choice = {season:0, voice:-1}` (voice здесь — индекс языка; -1 = «ещё не выбран»). Строки 19250+ (вне функции) см. ниже.

### narutobased (18198–19248)   [верхнего уровня]
- Что делает: балансер аниме-сайта Naruto Based: ищет в каталоге, показывает сезоны и серии, язык (dub/sub) как «озвучка» фильтра, по Enter получает карту качеств и запускает плеер.

### russian (18213–18215)   [вложена в: narutobased] — `Lampa.Storage.get('language','ru') === 'ru'`. Читает ключ `language`.

### languageLabel (18217–18221) — `dub` -> `translate('online_mod_dub')`, `sub` -> `translate('online_mod_sub')`, иначе сам код языка.

### seriesName (18223–18225) — название сериала: если русский язык и есть `titleRussian` -> оно; иначе `titleEnglish`, `titleRomaji`, `title`, `select_title`.

### seasonName (18227–18231) — подпись сезона: `season.label`, или (рус. и `titleRussian`), или `titleEnglish`, или `translate('online_mod_season')`; если есть `season.year` и года нет в подписи — добавляет ` (<год>)`.

### playableMirror (18233–18237) — зеркало годно, если есть `token` (не пустой и не из одних `*`) и `sourceCode` (как строка) входит в `['4','14','26','44','5']`.

### hasSource (18239–18241) — у серии есть хоть одно годное зеркало.

### languagesOf (18243–18251) — список уникальных `language` годных зеркал серии (в порядке появления).

### playUrl (18253–18255) — `site + '/api/lampa/play/' + encodeURIComponent(episode.slug) + '?language=' + encodeURIComponent(language)`. Сайт отвечает 302 на проксированный mp4.

### episodeQuery (18263–18266) — если `malId` или `episode` пусто (null/''), возвращает ''; иначе `'&malId=<malId>&episode=<episode>'` (с кодированием). Комментарий: так делает плеер сайта: прокси заменяет заключительную музыку у аниме, где она есть (пример: Steel Ball Run); без этих параметров играет оригинал.

### basedUrl (18268–18283) — собирает URL `site + '/api/player/based?' + source=<sourceCode>:<token>&...` (по одному на уникальную пару, значение кодируется) + `episodeQuery(malId, episode)`; если зеркал нет — ''.

### inSeason (18285–18289) — серия в сезоне: если сезона нет — да; если `episode.seasonSlug === season.slug` — да; иначе если `seasonSlug` есть среди `season.aliases`.

### toCard (18291–18308) — карточка сериала для списка похожих: `id/slug = series.slug`, `title = seriesName`, `ru_title`, `en_title`, `orig_title = titleRomaji || title`, `year` = максимальный год по сезонам (или ''), `seasons_count`, `episodes_count` = сумма `episodesWithPayload` по сезонам.

### episodeShowName (18310–18312) — название шоу у серии: (рус. и `showTitleRussian`) или `showTitleEnglish`, `showTitleRomaji`, `showTitle`, `select_title`.

### episodeDisplayTitle (18314–18320) — `<шоу>` + (если есть номер: ` · <online_mod_episode> <номер>`) + (если есть `title`: ` — <title>`).

### episodeCard (18322–18338) — карточка отдельной серии (для результатов поиска, где вернулись серии, а не сериалы): `id/slug = episode.slug`, `episode`, `title = episodeDisplayTitle`, `orig_title = episode.title || episodeShowName`, `year` = год из `releasedAt`, `seasons_count: 1`, `episodes_count: 1`.

### playEpisodeDirect (18340–18446)   [вложена в: narutobased]
- Что делает: сразу играет одну серию (когда поиск вернул ровно одну серию или пользователь выбрал серию в «похожих»).
- Шаги:
  1. Если `component.watch_probe` (проба «По сериям») — `component.empty('')` и выход (играет собственный экран источника).
  2. `languages = languagesOf(episode)`; если пусто — `Noty online_mod_no_sources` и выход.
  3. `start(language)`: берёт годные зеркала этого языка; нет — `Noty online_mod_no_sources`. Строит `element`: `title = episodeDisplayTitle`, `orig_title`, `quality:'auto'`, `info:' / ' + languageLabel`, `season: 0`, `episode: episodeNumber`, `malId`, `trackingKey = episode.trackingKey || slug`, `slug`, `language`, `mirrors` (только `sourceCode`, `token`), `media: [{label:'auto', quality:1080, file: playUrl(episode, language)}]`.
  4. `element.timeline = Lampa.Timeline.view(Lampa.Utils.hash('naruto-based:' + (trackingKey || slug)))`.
  5. Пишет `Lampa.Storage.set('naruto_based_language', language)`.
  6. Если есть `object.movie.id` — `Lampa.Favorite.add('history', object.movie, 100)`.
  7. `external = isExternalAndroidPlayer()`; `cached = getCachedQuality(element)`; `playNow(map)` = `startPlayback(element, [element], map, external)`.
  8. Если `external && !cached`: `Lampa.Loading.start(function(){})` (в try), `resolveQuality(element, success, fail)`; в обоих случаях `Lampa.Loading.stop()`; успех -> `playNow(карта)`, ошибка -> `playNow(null)`; исключение -> стоп загрузки и `playNow(null)`.
  9. Иначе: `playNow(cached)` сразу; если не external и кеша нет — в фоне `resolveQuality(element, map => applyBackgroundQuality(element, map), noop)`.
  10. Если языков один — `start(languages[0])`. Иначе: `preferred = Storage.get('naruto_based_language','sub')` (если нет в списке — первый); `Lampa.Select.show({title: episodeDisplayTitle, items: [{title: languageLabel, language}], onSelect: start})`. (Переменная `preferred` вычислена, но в вызове `Select.show` не используется для предвыбора.)
- Хранилище: пишет/читает `naruto_based_language`.
- Экран: `online_mod_no_sources`, выбор языка, индикатор загрузки.
- Плеер: см. `startPlayback`.
- Кто вызывает: `displayEpisodes` (18463), `this.search` (19134).

### displayEpisodes (18448–18469) — убирает дубли серий по `slug`, делает карточки `episodeCard`; пусто — `emptyForQuery`; одна — `playEpisodeDirect(cards[0].episode)`; несколько — `component.similars(cards)` и `component.loading(false)`.

### normalizeEpisodes (18471–18479) — `extract.episodes` без дублей по `slug`.

### buildSeasons (18481–18489) — `extract.seasons` = сезоны `extract.series.seasons`, в которых есть хоть одна серия (`inSeason`) с источником (`hasSource`); возвращает их.

### buildLanguages (18491–18508)
- Языки выбранного сезона (`seasons[choice.season] || seasons[0]`): уникальные `languagesOf` его серий; если пусто — `['sub']`. `preferred = Storage.get('naruto_based_language','sub')`; его индекс (или 0). Если `choice.voice < 0` или вышел за границы — `choice.voice = preferred_index`. `extract.languages = languages`. Читает `naruto_based_language`.

### clampChoice (18510–18516) — если `extract` есть: `choice.season` вне границ — 0; `choice.voice` вне границ — 0.

### filter (18518–18536) — `filter_items = {season:[], voice:[]}`; если нет `extract.series` — `component.filter(filter_items, choice)` и выход; иначе `buildSeasons`, `clampChoice`, `buildLanguages`, `clampChoice`, сезоны = `seasonName`, «озвучки» = `languageLabel(язык)` для каждого языка; `component.filter(filter_items, choice)`.

### getFile (18538–18553) — из `element.media`: `file = media[0].file`; `quality = {label: file}` для каждого; без media — `{file:'', quality:false}`.

### parseJsonText (18555–18562) — если уже объект — вернуть; иначе из строки берёт текст от первой `{` до последней `}` и `JSON.parse`; если скобок нет — кидает `Error('No JSON in response')`. Нужно, потому что прокси (jina) оборачивает ответ.

### providerPriority / providerRank (18564–18573) — порядок провайдеров: `['dzen','allvideo','vk','ok','plvideo','sibnet','myvi','ustore','mail','youtube']` («быстрые/надёжные первыми; неизвестные — до Mail»). `providerRank(provider)` = индекс первого элемента списка, который входит в имя провайдера (без регистра); если не найден — `length - 1` (то есть как у `youtube`, последний).
  Замечание: комментарий говорит «неизвестные до Mail», но по коду неизвестный получает ранг последнего (`youtube`), то есть после Mail. Не понял, намеренно ли.

### qualityWeight (18575–18578) — `parseInt(quality,10)`, NaN -> 0.

### qualityMapFromPayload (18580–18611)
- Что делает: карта «качество -> ссылка» для Lampa-плеера.
- Шаги: 1. `sources = payload.sources`; если пусто и есть `payload.src` — один источник `{quality: payload.quality, src: payload.src}` (provider тут не передаётся -> ранг последнего). 2. Для каждого источника: пустой `src` пропускается; `//...` -> `https:` + src; не http(s) -> `site + '/' + src`. Кандидат `{key: quality || 'auto', src, rank: providerRank(provider)}`. 3. Сортировка: по весу качества убывание, потом по рангу провайдера возрастание. 4. В карту попадает первый кандидат каждого ключа (одно качество от нескольких провайдеров — берётся предпочтительный).

### qualityOptionsFromPayload (18622–18662)
- Что делает: список `[{name, url}]` качеств для внешнего плеера (DDD). Комментарий: у каждой метки должен быть свой URL (DDD убирает дубли по полному URL и оставляет первый); качества одного провайдера могут делить путь (Dzen) — вариант выбирается подписанной query, поэтому идентичность — весь URL; дубли меток между провайдерами отбрасываются, быстрый провайдер первым.
- Шаги: источники собираются как выше (но `provider` у запасного `payload.src` берётся из `payload.provider`); кандидаты `{name, url, rank, weight}`; сортировка сначала по рангу провайдера, внутри — по весу убыванию; в результат берёт кандидата, если его URL ещё не встречался и метка (`name`) ещё не занята.

### getCachedOptions (18664–18672) — из `qualityCache[ключ]`, если моложе 5 минут (`5*60*1000`) — его `options`, иначе null.

### pickBestQuality (18674–18687) — ключ карты с наибольшим числом (нечисловой = 0), возвращает его ссылку; пусто — ''.

### qualityCacheKey (18689–18691) — `slug + ':' + language`.

### getCachedQuality (18693–18701) — карта из кеша, если моложе 5 минут, иначе null.

### applyBackgroundQuality (18703–18725)
- Что делает: когда карта качеств пришла уже после старта плеера (в Lampa-плеере) — подставляет её в панель качества.
- Шаги: нет карты — выход. `attempt` счётчик. Если `Lampa.Player.opened()` ложь или нет `playdata()`: до 6 раз (attempt < 6) повторяет через 500 мс. Если у текущей игры `slug` или `language` не совпадают с элементом — выход. Если есть `Lampa.PlayerPanel.quality` — вызывает `Lampa.PlayerPanel.quality(component.renameQualityMap(qualityMap), active.url)`.
- Плеер: обновляет меню качества.

### resolveQuality (18727–18793)
- Что делает: получает у сайта карту качеств серии (реальные ссылки провайдеров).
- Шаги:
  1. Если в `qualityCache` есть запись моложе 5 минут — `success(cached.map)`.
  2. Собирает `source=<sourceCode>:<token>` из `element.mirrors` (без повторов); если нет — `fail()`.
  3. `url = site + '/api/player/based?' + source=... + episodeQuery(malId, episode)`.
  4. `finish(text)` (один раз, флаг `done`): `payloadOf(parseJsonText(text))` -> `qualityMapFromPayload`; если нет лучшего качества — ошибка; кладёт в кеш `{time, map, options: qualityOptionsFromPayload(payload)}`; `success(map)`; любое исключение — `fail()`.
  5. `qualityResolver.clear()`, `timeout(20000)`, `qualityResolver.silent(url, finish, err, null, {dataType:'text'})`.
  6. При ошибке первого запроса: если `fast` — `fail()` (так делают ячейки плейлиста). Иначе берёт прокси из `Lampa.Storage.get('online_mod_narutobased_quality_proxy','https://r.jina.ai/')`; если пусто — `fail()`. `proxied` = при наличии `{url}` в строке — подстановка с `encodeURIComponent(url)`, иначе `proxy + encodeURIComponent(url)`; `clear()`, `timeout(30000)`, `silent(proxied, finish, fail, null, {dataType:'text'})`.
- Сеть: GET `<site>/api/player/based?source=<код>:<токен>&...&malId=&episode=` (прямой, без прокси Lampa), заголовков не ставит; запасной путь — через `r.jina.ai` (или адрес из `online_mod_narutobased_quality_proxy`). Берёт из ответа: `sources[]` (`quality`, `src`, `provider`) или `src`/`quality`/`provider`; ответ может быть обёрнут `{ok, data}` (`payloadOf`).
- Хранилище: читает `online_mod_narutobased_quality_proxy`.
- Кто вызывает: `playEpisodeDirect`, ячейки в `startPlayback`, `append`.

### startPlayback (18795–18915)   [вложена в: narutobased]  — что уходит в плеер
- Что делает: собирает объект `first` и плейлист и запускает `playWithoutPreroll`.
- Шаги:
  1. `extra = getFile(element)`; `autoUrl = component.getDefaultQuality(extra.quality, extra.file)` (ссылка `/api/lampa/play/<slug>?language=<язык>`); `quality` = `renameQualityMap(qualityMap)` если карта есть, иначе `renameQualityMap(extra.quality)`; `url` = (карта ? `pickBestQuality(карта) || autoUrl` : `autoUrl`).
  2. `first = {anime_skip: skipOf(element), url, quality, timeline, title: element.title, slug, language, naruto_mal_id: element.malId, naruto_episode: element.episode}`. (Субтитров нет.)
  3. Если `external` (DDD): `dddQualities = [{name:'Auto', url: autoUrl}]` + пункты из `getCachedOptions(element)`; если кеша нет, но есть `qualityMap` — из карты (без ключа `auto`); дубликаты по URL пропускаются. Если есть `qualityMap` — `first.quality = qualityMap` (сырая карта). `first.ddd_quality = JSON.stringify(dddQualities)`; `attachQualityHeader(first)` (строка 80): кладёт в `first.headers` заголовок `X-DDD-Quality` = эта строка (существующие заголовки объединяются, массив пар превращается в объект).
  4. Плейлист: `pushCurrent` кладёт копию первой серии: `anime_skip, url, quality, qualitySourceUrl: basedUrl(element.mirrors, malId, episode), timeline, title, slug, language, naruto_mal_id, naruto_episode`.
  5. Если `element.season` (истинно, т. е. не 0: у серий из списка `season` >= 1; у `playEpisodeDirect` season = 0, плейлиста нет): для каждого `elem`: текущий — `pushCurrent()`; остальные: `ex = getFile(elem)`, `fallbackUrl = getDefaultQuality(...)`, `qualitySourceUrl = basedUrl(...)`; для external — готовый объект `{anime_skip, url: fallbackUrl, quality, qualitySourceUrl, timeline, title, slug, language}` (без `naruto_*`); для Lampa-плеера — ячейка `cell` с `url(call)`, которая вызывает `resolveQuality(elem, map => { cell.url = getDefaultQuality(map, fallbackUrl) || fallbackUrl; cell.quality = renameQualityMap(map); call() }, () => { cell.url = fallbackUrl; call() }, true)` (fast: без запасного прокси), `quality: {}`, `qualitySourceUrl`, `timeline`, `title`, `slug`, `language`, `naruto_mal_id`, `naruto_episode`.
  6. Если текущий не найден в списке — `pushCurrent()`. Если элементов > 1 — `first.playlist = playlist`.
  7. `playWithoutPreroll(first, playlist)`.
- Плеер: `first`: `anime_skip`, `url`, `quality` (карта), `timeline`, `title`, `slug`, `language`, `naruto_mal_id`, `naruto_episode`, `playlist`; для DDD ещё `ddd_quality` и заголовок `X-DDD-Quality`; в элементах плейлиста `qualitySourceUrl` (ссылка `/api/player/based?...`, по ней потом получается список качеств соседней серии). Озвучка здесь — язык (dub/sub), выбранный до запуска: он зашит в `?language=` ссылки; переключения голосов в плеере нет.
- Кто вызывает: `playEpisodeDirect` (18390), `append` (19026).
- Натив: не найдено (ни `X-DDD-Quality`, ни `ddd_quality` в нативе по этому балансеру; не сверял `DddExtras.java` построчно, там `X-DDD-Quality-Sources` по комментарию строка 65).

### filtred (18917–18975)   [вложена в: narutobased]
- Что делает: список серий выбранного сезона и языка.
- Шаги: 1. Пусто, если нет `extract.series`. 2. `season = seasons[choice.season] || seasons[0]`; `language = languages[choice.voice] || languages[0] || 'sub'`; `season_number = индекс сезона + 1` (или 1); `multiple_seasons = seasons.length > 1`. 3. `ordered` = все серии всех сезонов в порядке сезонов; `parts = watch.nbParts(ordered)` (строка 611: часть на каждую MAL-запись, нумерация каждой с 1; ключ — `malId`). 4. Для каждой серии выбранного сезона: пропуск, если нет источника, нет такого языка, или номер уже был (`seen`). Элемент: `title = component.formatEpisodeTitle(multiple_seasons ? season_number : null, episodeNumber, title||'')`, `orig_title = seriesName(extract.series)`, `quality:'auto'`, `info:' / ' + languageLabel`, `season = season_number`, `episode = episodeNumber`, `malId`, `watch_info` = если есть `malId` и номер целый (`^\d+$`) — `{src: 'shiki:' + malId, part: parts[malId]}`, иначе `{src: 'naruto-based:' + slug}` (комментарий: без MAL id строка не размещается, а не угадывается как 1-й сезон), `trackingKey`, `slug`, `language`, `mirrors`, `media:[{label:'auto', quality:1080, file: playUrl(...)}]`. 5. Сортировка по номеру серии (`parseInt`).
- Кто вызывает: `reset`, `this.filter`, `getSeries`, `append`.
- Натив: `WatchPlace.java` 375 (`nbParts`), 508 (`decide.part`).

### append (18977–19080)   [вложена в: narutobased]
- Что делает: рисует строки; по Enter резолвит качество и запускает плеер.
- Шаги:
  1. `component.reset()`, `viewed = Storage.cache('online_view', 5000, [])`, `movie_title = original_title || title || name || ''`.
  2. Для каждого элемента: `hash` = `Lampa.Utils.hash('naruto-based:' + trackingKey)` если есть `trackingKey`, иначе по общей схеме. `view = component.watchView(element, hash, items)`; `item = Template.get('online_mod', element)`; `hash_file` — схема без озвучки (в отличие от Turbo/KinoPub). Таймлайн, `Timeline.details`, звезда просмотренного — как у остальных.
  3. `hover:enter`: если `playingInProgress || element._playing` — выход; `Favorite.add('history', ...)` если есть id; `extra = getFile(element)`; нет файла — `Noty online_mod_nolink`. Ставит `element._playing` и `playingInProgress`.
  4. `external`, `cached`; `markViewed` (добавляет `hash_file` в `online_view` и звезду); `finish(map)`: сбрасывает флаги, `startPlayback(element, items, map, external)`, `markViewed()`; если не external и карты нет — в фоне `resolveQuality` -> `applyBackgroundQuality`.
  5. Если `external && !cached` — `Loading.start`, `resolveQuality`, `Loading.stop`, `finish(map|null)`. Иначе `finish(cached)`.
  6. `component.append(item)`; `component.contextmenu({item, view, element, viewed, hash_file, file: call => call(getFile(element))})`. После цикла `component.start(true)`.
- Хранилище: `online_view`.

### payloadOf (19082–19086) — null, если ответа нет или `json.ok === false`; иначе `json.data || json`.

### getSeries (19088–19118)
- Что делает: загружает сериал.
- Шаги: GET `site + '/api/series/' + encodeURIComponent(slug)`; `network.clear()`, `timeout(20000)`, `network.silent`. Если нет `series` или `episodes` (или пусто) — `emptyForQuery`. Иначе `extract = {series, episodes, seasons:[], languages:[]}`; `buildSeasons()`; нет сезонов с источниками — `emptyForQuery`; `choice.season` вне границ — 0; `buildLanguages()`, `clampChoice()`; `component.loading(false)`, `filter()`, `append(filtred())`. Ошибка сети — `component.empty(network.errorDecode(a, c))`.
- Сеть: GET `<site>/api/series/<slug>`; без прокси; заголовков нет.

### display (19120–19127) — одна карточка — `getSeries(cards[0].slug)`; иначе `component.similars(cards)`, `component.loading(false)`.

### this.search (19129–19203)
- Что делает: поиск по каталогу сайта.
- Шаги: 1. `select_title = object.search || movie.title || movie.name || ''`. 2. Если `data[0].episode` — `playEpisodeDirect(data[0].episode)`; если `data[0].slug` — `getSeries(slug)` (выбор из «похожих»). 3. Иначе список запросов без повторов (по `component.normalizeTitle`): `select_title`, `movie.title`, `movie.name`, `movie.original_title`, `movie.original_name`, все `alternative_titles.results[].title`. Нет запросов — `emptyForQuery`. 4. `tryNext(index)`: GET `site + '/api/catalog?page=1&q=' + encodeURIComponent(запрос)`, `timeout(15000)`, `silent`; из ответа `series[]` -> карточки `toCard` -> `display`; иначе если `episodes[]` не пуст -> `displayEpisodes`; иначе следующий запрос; когда запросы кончились — `emptyForQuery`. Ошибка — `component.empty(errorDecode)`.
- Сеть: GET `<site>/api/catalog?page=1&q=<название>`; прокси нет; заголовков нет.
- Параметр `kinopoisk_id` не используется.

### this.extendChoice (19205) — вливает сохранённое в `choice`.
### this.reset (19209–19229) — `component.reset()`, `choice = {season:0, voice:-1}`; без `extract` — пустой фильтр; иначе `buildSeasons`, `buildLanguages`, `clampChoice`, `filter`, `append(filtred())`, `saveChoice`.
### this.filter (19231–19240) — `choice[a.stype] = b.index`; если тип `voice` и язык есть — `Storage.set('naruto_based_language', язык)`; `reset`, `filter`, `append`, `saveChoice`.
### this.destroy (19242–19247) — `network.clear()`, `qualityResolver.clear()`, `qualityCache = {}`, `extract = null`.

---

# ЧАСТЬ 4. Список балансеров и порядок (19250–19531)

### Блок переменных (19250–19253)
`disable_dbg = !Utils.isDebug()`; `isAndroid = Lampa.Platform.is('android')`; `isAndroid && Utils.checkAndroidVersion(339)` (вызов, результат не используется); `collapsBlocked = (протокол страницы не начинается с 'http' или hostname содержит 'lampa') && disable_dbg`.

### Balancers (19254–19483) — массив описаний балансеров `{name, title, module, config, search, kp, imdb, disabled}`. Порядок и флаги:

| name | title | search | kp | imdb | disabled |
|---|---|---|---|---|---|
| lumex | Lumex | нет | нет | да | да |
| lumex2 | Lumex (Ads) | нет | нет | да | да |
| rezka2 | HDrezka | да | нет | нет | нет |
| kinobase | Kinobase | да | нет | нет | да |
| collaps | Collaps | нет | да | да | `collapsBlocked` |
| collaps-dash (config prefer_dash:true) | Collaps (DASH) | нет | да | да | `collapsBlocked` |
| cdnmovies | CDNMovies | нет | да | да | да |
| filmix | Filmix | да | нет | нет | нет |
| zetflix | Zetflix | нет | да | нет | да |
| fancdn | FanCDN | да | нет | нет | `disable_dbg` |
| fancdn2 | FanCDN (ID) | нет | да | да | да |
| fanserials | FanSerials | нет | да | нет | `disable_dbg && !isAndroid` |
| videoseed | VideoSeed | нет | да | да | да |
| vibix | Vibix | нет | да | да | да |
| redheadsound | RedHeadSound | да | нет | да | да |
| redheadsound-dash (prefer_dash:true) | RedHeadSound (DASH) | да | нет | да | да |
| cdnvideohub | CDNVideoHub | нет | да | нет | нет |
| anilibria | AniLibria | да | нет | нет | да |
| anilibria2 | AniLibria.top | да | нет | нет | нет |
| animelib | AnimeLib | да | нет | нет | да |
| kodik | Kodik | да | да | да | нет |
| narutobased | Naruto Based | да | нет | нет | нет |
| alloha | Alloha | нет | да | да | нет |
| turbo | Turbo | нет | да | да | нет |
| kinopub | KinoPub | да | нет | да | да |

`search` — балансер ищет по названию; `kp` — может принять kinopoisk id; `imdb` — imdb id (по смыслу полей; сам код использования этих флагов в моём диапазоне не показывает).
Включены (по умолчанию, кроме условных): HDrezka, Filmix, CDNVideoHub, AniLibria.top, Kodik, Naruto Based, Alloha, Turbo. Условные: Collaps и Collaps (DASH) — выключены, если страница не http(s) или hostname содержит `lampa` (и нет отладки); FanCDN — включён только при отладке; FanSerials — включён при отладке или на Android.
Натив: порядок, который знает натив, — `Online.java` 175–178, `ORDER = Alloha, Kodik, HDrezka, Filmix, FanSerials, CDNVideoHub, AniLibria.top, Naruto Based, Turbo` (порядок отличается от массива выше: в плагине сначала идёт rezka2, filmix, ..., потом kodik, narutobased, alloha, turbo).

### Переменные (19485–19488)
`proxyInitialized = {}`, `proxyWindow = {}`, `proxyCalls = {}` — пустые объекты (используются вне моего диапазона); `default_balanser = 'cdnvideohub'`.

### applyOrder (19490–19507)   [верхнего уровня; помечено `@module balancer-order`]
- Что делает: сортирует массив `Balancers` по порядку пользователя.
- Шаги: 1. При первом вызове запоминает исходный порядок имён в `applyOrder.base`. 2. `order = Lampa.Storage.get('online_mod_order','[]')`; если не массив — `[]`. 3. `rank(name)` = индекс имени в `order`, иначе `1000 + индекс в исходном порядке`. 4. `Balancers.sort` по рангу: сохранённые имена первыми в сохранённом порядке, остальные после них в порядке плагина.
- Хранилище: читает `online_mod_order` (массив имён).
- Кто вызывает: `moveBalancer` (19528); другие вызовы вне диапазона не искал.
- Натив: `Where.java` метод `order(names, savedCsv)` (строки 104–110), вызывается из `WhereScreen.java` 181. Отличия: натив хранит порядок строкой через запятую в `kept("online")` ключ `order`, а не JSON-массив `online_mod_order`; незнакомые сохранённые имена отбрасываются; остальные — в порядке поступления.

### moveBalancer (19509–19529)   [верхнего уровня]
- Что делает: сдвигает источник среди ВКЛЮЧЁННЫХ вверх (-1), вниз (1) или на первое место ('top').
- Шаги: 1. `on` = имена не disabled в текущем порядке, `off` = имена disabled. 2. `i = on.indexOf(name)`; нет — выход. 3. `j = delta === 'top' ? 0 : clamp(i + delta, 0, on.length - 1)`; если `j === i` — выход. 4. Переставляет в `on`. 5. `Lampa.Storage.set('online_mod_order', on.concat(off))` (включённые, затем выключенные). 6. `applyOrder()`.
- Хранилище: пишет `online_mod_order`.
- Натив: `Where.java` метод `move(names, name, delta)` (строки 116–124) вызывается из `WhereScreen.java` `move(Src, int)` (1049–1053), хранит `kept("online")` ключ `order` через `Where.csv`. Отличие: натив двигает среди всех переданных имён (разделения на включённые/выключенные нет — не проверял, что передаёт экран).

Конец диапазона: строка 19531 — комментарий `// @end balancer-order`; с 19532 начинается `function component(object)` (другой диапазон).

---

# Оглавление (итог)

| Имя | Строки |
|---|---|
| Комментарий к Turbo | 16797–16799 |
| turbo (конструктор) | 16800–17399 |
| turbo/getJson | 16818–16835 |
| turbo/this.search | 16837–16858 |
| turbo/load | 16860–16871 |
| turbo/verify | 16873–16918 |
| turbo/shape | 16921–16927 |
| turbo/episodeNum | 16929–16932 |
| turbo/seasonSpan (+spanFor, spanOf) | 16935–16949 |
| turbo/this.extendChoice | 16951–16953 |
| turbo/this.reset | 16955–16965 |
| turbo/this.filter | 16967–16974 |
| turbo/this.destroy | 16976–16981 |
| turbo/filter | 16983–17016 |
| turbo/qualityLabels | 17018–17024 |
| turbo/filtred | 17026–17067 |
| turbo/obrutTrack | 17070–17085 |
| turbo/voiceoversFor | 17088–17117 |
| turbo/switchVoice | 17119–17174 |
| turbo/getStream | 17178–17285 |
| turbo/append | 17287–17398 |
| turbo.initSettings | 17401–17403 |
| turbo.hideSettings | 17405–17407 |
| kinopub (конструктор) | 17410–18139 |
| kinopub/decodeSecretToken | 17430–17435 |
| kinopub/kinopub_api_search | 17437–17445 |
| kinopub/this.search (+display) | 17452–17577 |
| kinopub/this.extendChoice, reset, filter, destroy | 17579–17622 |
| kinopub/success | 17624–17635 |
| kinopub/extractData | 17642–17657 |
| kinopub/extractFiles | 17659–17813 |
| kinopub/getVoiceName | 17815–17829 |
| kinopub/getVoiceChoice | 17831–17878 |
| kinopub/filter | 17884–17925 |
| kinopub/filtred | 17932–18011 |
| kinopub/getFile | 18019–18064 |
| kinopub/append | 18070–18138 |
| kinopub.initSettings | 18141–18185 |
| kinopub.hideSettings | 18187–18189 |
| narutobased (конструктор) | 18198–19248 |
| narutobased/russian, languageLabel, seriesName, seasonName | 18213–18231 |
| narutobased/playableMirror, hasSource, languagesOf | 18233–18251 |
| narutobased/playUrl, episodeQuery, basedUrl | 18253–18283 |
| narutobased/inSeason, toCard, episodeShowName, episodeDisplayTitle, episodeCard | 18285–18338 |
| narutobased/playEpisodeDirect | 18340–18446 |
| narutobased/displayEpisodes, normalizeEpisodes | 18448–18479 |
| narutobased/buildSeasons, buildLanguages, clampChoice, filter | 18481–18536 |
| narutobased/getFile, parseJsonText | 18538–18562 |
| narutobased/providerPriority, providerRank, qualityWeight | 18564–18578 |
| narutobased/qualityMapFromPayload, qualityOptionsFromPayload | 18580–18662 |
| narutobased/getCachedOptions, pickBestQuality, qualityCacheKey, getCachedQuality | 18664–18701 |
| narutobased/applyBackgroundQuality | 18703–18725 |
| narutobased/resolveQuality | 18727–18793 |
| narutobased/startPlayback | 18795–18915 |
| narutobased/filtred | 18917–18975 |
| narutobased/append | 18977–19080 |
| narutobased/payloadOf, getSeries, display | 19082–19127 |
| narutobased/this.search | 19129–19203 |
| narutobased/this.extendChoice, reset, filter, destroy | 19205–19247 |
| Переменные, Balancers | 19250–19483 |
| proxyInitialized, proxyWindow, proxyCalls, default_balanser | 19485–19488 |
| applyOrder | 19493–19507 |
| moveBalancer | 19510–19529 |

# Что не понял или не дочитал

- Прочёл все строки 16800–19532 целиком. Не дочитал только вне диапазона вызываемые функции: `component.*` (reset, filter, append, contextmenu, watchView, getDefaultQuality, renameQualityMap, formatEpisodeTitle, similars, empty, emptyForQuery, similars и др.), `helperSettings`/`addHelperServerParam`, `watch.ask`, `animeSkip`, `startPlayer`, `resolveLazyPlaylist` — их содержимое не описано, только то, что они вызываются.
- Для маршрутов helper (Turbo) использовал исходник сервера `/Users/banan/Developer/lampa/server/turbo.mjs` (в твоём диапазоне его нет): уточнения в [turbo.mjs] — из него, не из online_mod.js. Строки 390+ turbo.mjs (экспорты/хвост) не читал.
- Натив: для Turbo нашёл файлы `Turbo.java`, `TurboRows.java`, `TurboCheck.java`, `TurboRoute.java`, `PlayProxy.java`, но построчного сравнения логики getStream и мульти-аудио (master.m3u8, `/turbo/cdn/`) в нативе не делал; поиск по слову `master.m3u8` не выполнялся. Для Naruto Based балансера в нативе нет (только разбор MAL-частей в `WatchPlace.java`); KinoPub в нативе нет. Это по grep, не по полному чтению всего натива.
- Не понял: (1) в `providerRank` комментарий «неизвестные до Mail» расходится с кодом (неизвестные получают ранг последнего элемента списка, `youtube`, то есть идут после Mail). (2) В `playEpisodeDirect` переменная `preferred` вычисляется, но в `Lampa.Select.show` не используется. (3) Использование флагов `search`, `kp`, `imdb` у Balancers в моём диапазоне не видно (толкование выше — по названию, не по коду). (4) `isAndroid && Utils.checkAndroidVersion(339)` — что делает проверка, не видно в моём диапазоне. (5) В `kinopub` переменная `secret` всегда '' и `decodeSecretToken` — заглушка, поэтому замена по `replace_mask` фактически не выполняется.
- Значения токенов и ключей не переписывал: токен KinoPub — «ключ из кода» (`Utils.decodeSecret([...])`, строка 17418).
