# Опись online_mod.js, строки 21926–23960: «По сериям» (варианты), главный экран, настройки, trakt, запуск плагина

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`. Натив: `app/src/local/lampanative`. (Колонка «Натив» заполнена в конце, в разделе «Соответствие нативу».)

## Оглавление
- episodeVariants (21926–22179) + её хранилище: cache/pending/store/rules/all/load/save/forget/forgetCard/clear, watch.onPlaces (22180–22280)
- playVariant (22287–22502)
- variantsScreen (22507–23056) и вложенные функции; variantsScreen.checked (23058); variantsScreen.css (23060–23153)
- episodesScreen (23157–23266), episodesScreen.prefetch (23268)
- loadOnline, initMain, initSettings, trakt, loadTimecode, applyPluginParams, startPlugin — ниже (после 23270)

---

## episodeVariants (строки 21926–22179)  [верхний уровень]
- Что делает: для карточки и одного источника (balancer) без экрана «пробует» источник невидимым компонентом, обходит сезоны и озвучки и собирает список «строк» (сезон, озвучка, element). Ответ `{status, rows, similars, message}` отдаёт в `done(res, covered)`. Ответы кэширует в памяти и на 6 часов в хранилище.
- Параметры: `card, balancer, pin ({season, episode}), done`.
- Шаги:
  1. Ключ `key = balancer + ':' + watch.id(card)`. Локальная функция `covers(entry,p)`: запись покрывает пин, если `entry.all` или пина нет, либо сезон пина (watch.pinSeason(p, entry.labels)) не определён (<0) или уже пройден (`entry.done[i]`).
  2. Берёт `episodeVariants.cache[key]`, иначе `episodeVariants.load(key)` (из хранилища). Если запись со статусом `choose` и название уже выбрано (`similarTitles.of(card,balancer,'src')` или `'find'`) — запись выкидывается.
  3. Если запись есть и покрывает пин — сразу `done(hit.res, true)`.
  4. Если для ключа уже идёт опрос (`pending[key]`) — ставит `{pin, done}` в очередь ожидающих и выходит.
  5. Иначе заводит `pending[key]=[]`, переменные: `rows`, `labels`, `batch`, `walked`, `seasons`, `voices`, `names`, `current`, `wanted`, `step`, `stepTimer`, `slow`, `cut`, `finished`; `film = !(card.original_name || card.number_of_seasons)`; `altLate = animeSkip.isAnime(card) && !watch.altOf(card)`; `obj = {movie, balancer, search: card.title, search_one: card.title, search_two: card.original_title, page: 1}`.
  6. `finish(status, extra)` (однократная): гасит таймеры, собирает `res = {status, rows, similars, message}`, `entry = {res, labels: сезоны, done: walked, all: status in none|choose или ok без обрезки}`. «Неуверенный» список (`unsure`): сериал с одним сезоном TMDB без `watch.splitOf`, либо `altLate`, либо есть строка, у которой `watch.waiting(r.element)` — такой не сохраняется. При `ok`/`none` и не unsure — кладёт в `cache` и в `episodeVariants.save` (в try). При `choose` без обрезки — только в `cache` на сессию. Удаляет `pending`, `probe.destroy()`, вызывает `done(res,true)` и всем ожидающим `w.done(res, covers(entry, w.pin))`.
  7. Общий таймер 60000 мс: `cut=true`; если нет строк, но есть `held` — `finish('choose',{similars:held})`, иначе `finish(rows.length ? 'ok':'error')`.
  8. `stepDone(ok)`: для шага `season` при успехе берёт `names = labels.voice`, `voices` = индексы; если озвучек нет — строки сезона = все `batch` с `voice:''`; при неуспехе сезона `cut=true, voices=[], current=-1`. Для шага `voice` при успехе добавляет строки `{season: current, voice: names[index], element}`. Потом `setTimeout(next,0)`.
  9. `go(kind,index)`: ставит шаг, обнуляет `batch`, таймер шага 15000 мс (30000 если `slow`) — по истечении `cut=true` и `finish`; вызывает `probe.source().filter('filter',{stype:kind},{index})`; если после вызова шаг всё ещё активен (перерисовка не пришла синхронно) — `slow=true`, таймер 30000.
  10. `next()`: сначала очередь озвучек (`go('voice', voices.shift())`); иначе помечает `walked[current]`; если `slow` и сезоны есть и (`wanted<0` или `walked[wanted]` или `cut`) — обрезает: `cut=true, seasons=[]`; если сезонов не осталось — `finish('ok')`; иначе `go('season', seasons.shift())`.
  11. Создаёт `probe = new component(obj)` (компонент онлайн-экрана) с сохранением/восстановлением `watch.refresh`; при ошибке — `finish('error')`. Заглушки: `probe.activity={loader,toggle: noop}`, `probe.watch_probe=true`, пустые методы `loading, reset, append, contextmenu, saveChoice, extendChoice, closeFilter, updateQualityFilter`.
  12. `probe.emptyForQuery`: внутри шага — `stepDone(false)`; если `seasons` уже есть — игнор; если есть `held` — `finish('choose')`; иначе `finish('none')`. `probe.empty(message)`: аналогично, но с `held` ставит `cut=true` и `choose`; иначе `finish('error',{message})`.
  13. `probe.similars(items, search_more, more_params)`: копит `held` (без дублей по `link`); уровень `src` если `items[0].is_similars`, иначе `find`; ищет сохранённый выбор (`similarTitles.key(similarTitles.of(card,balancer,level))`); если найден и `replays++ < 3` — запускает `probe.source().search(obj, id(kp_id|kinopoisk_id|kinopoiskId|filmId|imdb_id), [pick])` с `obj.search` = первое из title/ru_title/nameRu/en_title/orig_title, `obj.search_date` = year|start_date; иначе, если есть `search_more` и `more++ < 1` — зовёт «Показать ещё» (одна страница); иначе `finish('choose',{similars:held})`.
  14. `probe.filter(items)`: запоминает `labels`, если есть `items.season` или (фильм и `items.voice`).
  15. `probe.watchView(element,hash,items)`: `watch.hashOf(card,balancer,element,items,число сезонов)`, `batch.push(element)`, возвращает `Lampa.Timeline.view(hash)`.
  16. `probe.start()`: если есть шаг — `stepDone(true)`; фильм без списка сезонов: `seasons=[]`, `current=0`, `names` из `labels.voice`; без озвучек строки — каждая строка это озвучка по `title` элемента; иначе `next`. Сериал без фильтра сезонов — `finish('none')`. Иначе `wanted = watch.pinSeason(pin, labels.season)` (или -1), `seasons` = индексы, желаемый сезон первым. Если у источника есть `qualityProbe` (HDrezka) — вызывает его, потом `next`; иначе `next`.
  17. Запуск `probe.find()`; при исключении — `finish('error')`.
- Сеть: сама не ходит; сеть идёт внутри источников через `probe.source()`.
- Хранилище: через `episodeVariants.load/save`.
- Экран: нет (работает за кадром).
- Плеер: нет.
- Кто вызывает: variantsScreen.ask (строка 22870), episodesScreen (23255, предзагрузка).
- Натив: не найдено единого аналога (см. раздел о нативе).

### episodeVariants.cache / .pending (22180–22181) — пустые объекты.
### episodeVariants.store = 'online_mod_variants_v2' (22187); episodeVariants.rules = 6 (22189) — при смене правил размещения старые ответы не используются.
### episodeVariants.all (22190–22198)
- Читает один раз за сессию `Lampa.Storage.get('online_mod_variants_v2','{}')` в `episodeVariants.mem`. Старый ключ `online_mod_variants`, если непустой, очищает (`Storage.set(...,{})`).
### episodeVariants.load(key) (22199–22212)
- Берёт запись; не годится, если нет `r`, `w !== rules`, или старше 6 часов (6*3600*1000 мс). Распаковывает строки: `r[0]` сезон, `r[1]` индекс озвучки в `s.v`, `r[2]` season, `r[3]` episode элемента, `r[4]` индекс качества в `s.q`, `r[5],r[6]` watch_place {season,episode}, `r[7]` watch_info {src:1}, `r[8]` quality_tid (+ `s.b` quality_base), `r[9]` quality_uhd. Возвращает `{res:{status:s.s,rows,similars:null,message:''}, labels:s.l, done:s.d, all:!!s.a}`.
### episodeVariants.save(key, entry) (22213–22249)
- Сжимает строки в массивы, озвучки/качества в таблицы; одна общая `base` на карточку (shortcut: если у карточки Alloha две разные iframe — хранить на строку). Запись `{t:Date.now(), w:rules, s:status, l:labels, d:done, a:all, v, q, r, b?}`. Размер записи >100000 символов — не сохраняется (только очистка ключа). Общий предел ~1000000 символов: самые старые ключи вытесняются. Пишет `Storage.set('online_mod_variants_v2', all)`.
### episodeVariants.forget(key) (22250–22257) — убирает ключ из памяти и хранилища.
### episodeVariants.forgetCard(id) (22258–22270) — убирает все ключи, оканчивающиеся на `:id`.
### episodeVariants.clear (22272–22276) — обнуляет кэш, память и хранилище `online_mod_variants_v2`.
### watch.onPlaces (22278–22280) — при смене «мест» (watch) забыть карточку `id` или всё.

---

## playVariant(card, balancer, pin, pick, fallback) (22287–22502)  [верхний уровень]
- Что делает: играет выбранную озвучку эпизода без экрана источника. Источник работает за кадром тем же кодом, у него выставляются сезон и озвучка, потом «нажимается» строка эпизода (`row.trigger('hover:enter')`). Если не получилось — `fallback()` (откроет экран источника).
- Шаги:
  1. Состояние: `stage='search'`, `over`, `replays`, `drawn`, `wait=-1`, `cancelled`, `scanned`, `voiceRetried`; `obj` как в episodeVariants.
  2. `fail()`: один раз; `watch.diag('pv-fail', {b, stage, pin, pick, season, voice, choice, rows})`; `Lampa.Loading.stop()`; `stop()`; `fallback()`. Таймер на `fail` — 30000 мс (в коде комментарии-shortcut: два прохода по сезонам и вторые раунды id HDrezka могут не уложиться; тогда fallback).
  3. Создаёт `probe = new component(obj)`, как выше. Заглушки: `activity`, `watch_probe`, `loading/append/closeFilter`. `probe.reset` оборачивает: обнуляет `rows`. `probe.filter` считает перерисовки `drawn`, запоминает `labels` (если есть `items.season` или нет пина и есть `items.voice`) и `choice=current`. `probe.contextmenu(params)` собирает строки `rows.push(params)`. `probe.empty/emptyForQuery` → `fail()`.
  4. `probe.similars`: берёт ранее выбранное название (`similarTitles`); если его нет на этой странице, а есть `search_more` — до 3 раз «Показать ещё»; если не найдено или `replays++ >= 3` — `fail()`; иначе запускает `probe.source().search(obj, id, [hit])` как в episodeVariants.
  5. `next(kind,index)`: `wait=drawn`, затем `probe.source().filter('filter',{stype:kind},{index})` в `setTimeout 0`.
  6. `want = pick.voice_name`. `scanNext()` (если `pick.scan`): перебирает остальные сезоны, `scanned`, `voiceRetried=false`.
  7. `probe.start` (каждая перерисовка — один шаг): `stage 'search'` → при необходимости переключает сезон на `pick.season`; `stage 'season'` → ищет индекс озвучки `want` в `labels.voice`; не найдена и не scan → `fail`; при scan ищет в других сезонах, затем без озвучки (`want=null`); переключает озвучку; повторная проверка (`voiceRetried` один раз); `stage='play'`.
  8. Строка: фильм без списка озвучек — строка с `element.title === want`; иначе `watch.pinRow(pin, rows)`; при scan — поиск в других сезонах; нет строки → `fail`. Если у строки `element.watch_pending` — `watch.diag('pv-pending')` и `fail` (место не доказано).
  9. `over=true`, снимает таймер; подписывается на `Lampa.Player.listener` события `start` и `destroy`. `rememberIt()` → `watch.remember(card, balancer, озвучка, сезон, element)`. `onStart`: если отменено — `Lampa.Player.close()`; иначе `started=true` и `rememberIt()`. `onDestroy`: снимает подписки, `stop()`. Страховка: через 60000 мс, если плеер не стартовал — `onDestroy`.
  10. В `setTimeout 0`: `Lampa.Loading.stop()` (плеер забирает пульт), `row.trigger('hover:enter')`; если `isExternalAndroidPlayer()` (внешний плеер DDD не шлёт `start`) — `watch.diag('pv-ext')`, снимает `start`-подписку и сразу `rememberIt()`.
  11. `Lampa.Loading.start(cb)`: «Назад» во время загрузки → `cancelled=true`, `Loading.stop()`, остановка пробы (или `onDestroy`, если плеер уже запущен). Затем `probe.find()`.
- Сеть: своей нет (идёт через источник).
- Плеер: то, что соберёт сам экран источника при нажатии строки (url/качество/субтитры/плейлист).
- Хранилище: через `watch.remember`.
- Кто вызывает: variantsScreen.open (22650).
- Натив: не найдено единого аналога.

---

## variantsScreen(object) (22507–23056)  [верхний уровень; конструктор экрана, компонент 'online_mod_variants']
- Что делает: экран «По сериям», один эпизод (или фильм): слева карточка эпизода (кадр, прогресс, описание, счётчики), справа строка на каждый включённый источник с состоянием и плитками озвучек. Озвучка играет эпизод; строка источника открывает источник.
- `object`: `card, pin, episode (Lampa Episode item), name, focus_source`. `film = !pin`; `F = '_film'` для строк фильма.
- Состояние: `scroll = new Lampa.Scroll({mask:true, over:true})`; `html .online-mod-variants`; `colHead` (где/количество/прогресс); `groups` (по имени источника), `order`, `main`, `failed` (папка «не нашлось»), `rec = watch.resumeRec(card)`, `timeline` из `object.episode.data.timeline`, `STATES`, `RANK={4K:4,FHD:3,HD:2,SD:1}`.

### Вложенные функции variantsScreen
- record (22528) — `watch.resumeRec(card)`: что воспроизведёт «Продолжить».
- mine(g,r) (22533) — озвучка «ваша»: `rec.b === g.b.name` и (`r.voice === rec.v` или нет `rec.v` и в группе одна озвучка).
- focusable(item) (22542) — на `hover:focus` запоминает `last`, сбрасывает `qTimer`, `scroll.update(...)`.
- row(title,mono) (22550) — строка источника: моно-буква, заголовок, подзаголовок, правая часть, статус; фокусируемая.
- util(text) (22556) — нижняя кнопка `.online-mod-variants__util selector`.
- initials(t) (22559) — две первые буквы (первых двух слов) в верхнем регистре.
- hue(t) (22563) — оттенок 0–359 по хэшу (h*31+код) для цвета моно-значка (`hsl(h,50%,40%)`).
- chip(text,cls) / badgeChip(badge) (22568, 22571) — плашка; для значка класс `online-mod-variants__chip--<badge в нижнем>`.
- capOf(b) (22575) — потолок качества источника: для `rezka2` — `Storage 'online_mod_rezka2_best'` (число), иначе при `Storage.field('online_mod_rezka2_show_premium') === true` 1080, иначе 720; для остальных 0.
- headSub(g) (22578) — считает `g.badge = qualityBadge(качества found, capOf)`; `unproven` = число строк без `watch_place` (не для фильма); подзаголовок свёрнутого — первые 3 озвучки + « +N», открытого — «Лучшее <badge> · Не проверено N»; справа значок и чип «Озвучек N».
- Блок качества Alloha (22588–22637): Alloha не отдаёт разрешение озвучки; оно спрашивается у помощника, когда пульт стоит на озвучке 1000 мс.
  - qApply(b,r,item,max) (22593) — пишет `el.quality = '360p ~ ' + max + 'p'` (+ хвост после ' / '), заменяет значок, обновляет `headSub` и `summary`.
  - qRun(w) (22606) — `Lampa.Reguest`, `timeout 15000`, `native` GET на `w.url` (dataType text); разбирает JSON; `max = allohaBest(map, w.uhd)`; кэширует в `variantsScreen.checked[url]`; последовательно (один запрос, одна очередь `qNext`).
  - qWatch(b,r,item) (22629) — нужен `Utils.helperServer()`, `el.quality_base`, `el.quality_tid`. Сеть: GET `<helper>/qualities?url=<encode(quality_base + '&translation=' + quality_tid + [&season=..&episode=..])>&real=1` (комментарий: без `&audio=` — качества дорожки по умолчанию). Если уже спрашивали — берёт из `checked`.
- refresh (22639) — если экран жив и активен и контроллер `content`: `collectionSet` и `collectionFocus(last)`.
- open(b,pick) (22645) — если есть `pick` → `playVariant(card,b.name,pin,pick,screen)`; иначе/в fallback `online_loading=false; loadOnline(card,b.name,pin,pick)`.
- tile(g,r) (22653) — плитка озвучки: имя, оранжевая точка если нет `watch_place` (не фильм), значок качества, метка «ваша» (`online_mod_variants_mine`) если `mine`. Enter → `open(g.b,{season:r.season, voice_name:r.voice})`. Фокус → через 1000 мс `qWatch`.
- fill(b,res) (22670) — перерисовывает группу источника: убирает старые плитки; `g.found = watch.pinVariants(pin,res.rows)` при `ok`; состояние `g.st`: loading / error / choose / ok / empty. Тексты: error — сообщение + чип `online_mod_variants_error`; choose — `online_mod_variants_choose` + чип `online_mod_variants_pick`; empty — `online_mod_variants_none_sub`+F и чип `online_mod_variants_none`+F. Добавляет плитки, `place`, `collapse`, `summary`, `refresh`.
- collapse(g,folded) (22706) — свернуть/развернуть озвучки под строкой; скрытые плитки теряют класс `selector`.
- inFailed(g) (22717), place(g) (22721) — источник с `error` или `empty` переезжает в свёрнутую строку внизу, обратно при повторном запросе; сохраняет порядок по `order`; фокус не уходит внутрь свёрнутого.
- failedHead (22736) — заголовок «не нашлось»: число, названия через « · », открыта/свёрнута.
- foldFailed(open) (22750).
- resume (22761) — строка «Продолжить»: показывается, когда `rec.b` есть среди групп; текст: если найдена озвучка — «Продолжить с <время>» (`online_mod_resume`+`online_mod_variants_from`+время из timeline, `Lampa.Utils.secondsToTime`) или `online_mod_variants_mine_play`; идёт поиск — `online_mod_variants_finding`; choose — `online_mod_variants_pick`; иначе `online_mod_variants_lost`. Малый текст: `rec.v · название источника · значок качества`.
- summary (22779) — прогресс колонки «Найдено x из n» (`online_mod_variants_found`) и «· Ищем k» (`online_mod_variants_searching`); ширина полосы `(total-loading)/total*100%`; слева счётчики: лучшее качество и источник (`online_mod_variants_best`), сумма озвучек (`online_mod_variants_total`).
- progress(el) (22801) — полоса прогресса кадра по `timeline.percent` и надпись `online_mod_variants_stopped` «{t} из {d}» (по `timeline.time/duration`).
- hero() (22806) — левая колонка: фон из `d.still_path || card.backdrop_path` через `Lampa.Api.img(img,'w780')`; бейджи «сезон/серия» (`online_mod_season_short`/`online_mod_episode_short`; не для фильма) и длительность (`d.runtime` + `online_mod_variants_min`); название сериала/оригинала; заголовок серии (`object.name` или `watch.title(pin)`); мета: название серии, дата (`Lampa.Utils.parseTime` air_date/release_date), оценка `★ vote_average` с одним знаком; описание; плашки подсказок: `OK` + `online_mod_variants_hint_ok`, и `online_mod_variants_hold` + `online_mod_variants_hint_hold`.
- again(b,title) (22838) — при `title` `similarTitles.clear(card,b.name)`; `episodeVariants.forget(b.name+':'+watch.id(card))`; `ask(b)`.
- actions(b) (22843) — долгое нажатие на источнике: меню `Lampa.Select`: «Открыть» (`online_mod_variants_open`), «Наверх» (`..._top`), «Выше» (`..._up`), «Ниже» (`..._down`); после ответа источника ещё «Повторить» (`..._retry`) и, если выбрано название, «Сбросить» (`..._reset`, 5-й пункт). Перемещение: `moveBalancer(name, 'top' | -1 | 1)` + `Lampa.Activity.replace({focus_source})`.
- ask(b) (22868) — `fill(b,null)`; `episodeVariants(card,b.name,pin,cb)`; если `!covered` — спросить снова; иначе `fill`.
- choose(b) (22876) — Select из `res.similars` (заголовок, подзаголовок `год · оригинал`); карточка-эпизод (`a.elem.episode`) → `open(b)`; иначе `similarTitles.save(card,b.name,a.elem)` и `ask(b)`.

### Методы экрана
- this.create (22899–22998): вставляет CSS (`#online-mod-variants-css`, содержимое `variantsScreen.css`); при `Storage.field('animation') === false` добавляет класс `online-mod-variants--static`; включённые `Balancers` (`!b.disabled`); hero; шапка колонки: `online_mod_variants_where`, `online_mod_variants_sources` + число; строка «Продолжить» (Enter: есть выбор → open с озвучкой; `choose` → choose; не loading → open источника); строка на каждый источник (Enter: choose / свернуть-развернуть / открыть источник; долгое — actions); строка «не нашлось» (`online_mod_variants_failed`+F; долгое — Select «Повторить все» `online_mod_variants_retry_all`); `object.focus_source` ставит фокус; нижние кнопки: «TorBox» если есть компонент `torbox_main` (`Lampa.Activity.push({component:'torbox_main', title:'TorBox - ' + название, movie: card})`) и кнопка отметки просмотра (`episode_mark_watched`/`episode_mark_unwatched`, Enter: `trakt.manual = Date.now()`, `episode.emit('mark')`, обновляет timeline, `progress(left)`, `summary()`); затем `checkMyIp` → `checkCurrentFanserialsHost` → `enabled.forEach(ask)`.
- this.start (22999–23043): только если экран активен; `Lampa.Background.immediately(Lampa.Utils.cardImgBackgroundBlur(card))`; `Layer.update`; обновляет timeline и прогресс; если запись «Продолжить» сменилась (вернулись из плеера с другой озвучкой) — перерисовывает плитки с тем же фокусом; регистрирует контроллер `content`: up (иначе в head), down, left (иначе в menu), right, back → `Lampa.Activity.backward()`.
- this.render (23044) — html. this.pause / this.stop — пусто. this.destroy (23049) — `alive=false`, сброс таймера и `qNet`, `scroll.destroy`, `html.remove`.
- Кто вызывает: `Lampa.Activity.push({component:'online_mod_variants', ...})` из episodesScreen (23245) и, по месту регистрации, из startPlugin/initMain (см. ниже).

### variantsScreen.checked (23058) — `{}`: реальные качества, спрошенные за сессию, по URL.
### variantsScreen.css (23060–23153) — массив строк CSS (flex, без grid/gap/переменных — для старых ТВ). Классы: `.online-mod-variants` (раскладка, padding 0 1.5em 0 2.5em), `__hero` (30% ширины, margin-right 3em), `__still` (16:9 с 56.25%, скругление 1em), `__still-top`, `__still-bar`, `__stopped`, `__series`, `__title` (2.1em), `__meta`, `__overview` (4 строки), `__stats`, `__hint`, `__col`, `__colhead`, `__where`, `__count`, `__progress` (ширина 16em), `__body`, `__resume` (+`--wait`), `__play` (кружок с ▶, спиннер `is-loading`), `.online-mod-variant` (строка, цветные полоски состояния: loading #5b9cff, ok #3ddc84, choose #ffb020, error #ff5d63, empty #8a93a6), `__mono`, `__text`, `__title`, `__subtitle`, `__right`, `__status` (стрелка › и поворот при открытии), `__shimmer`, `__voices` (плитки по 32.3%), `__voice` (+`--mine` зелёная рамка), `__dot`, `__tag`, `__failed`, `__utils`, `__util`, `__chip` (+`--4k` #f5b82e, `--fhd`, `--sd`, `--choose`, `--error`), состояние `.focus` (белый фон, чёрный текст, scale 1.015), `--static` (без анимаций), `@media max-width:767px` (hero скрыт, плитки по 49%), `@keyframes online-mod-spin` и `online-mod-shimmer`.

---

## episodesScreen(object) (23157–23266)  [верхний уровень; компонент «По сериям» — список серий]
- Что делает: собственный экран эпизодов в стиле Lampa (кадры, прогресс, разбиение одного сезона TMDB), эпизод открывает variantsScreen вместо меню Lampa.
- Шаги:
  1. `comp = Lampa.Utils.createInstance(Maker.get('Category'), object, {module: Maker.module('Category').toggle(MASK.base,'Explorer'), items:{mapping:'list'}})`.
  2. `chooseSeason()` — Select сезонов от `total` вниз (`torrent_serial_season` + номер), `selected` текущий; выбор → `Lampa.Activity.replace({season})`. `total = object.seasons_count || Lampa.Utils.countSeasons(card)`.
  3. `allSources()` — строка `season-info selector` с текстом `online_mod_all_sources`; Enter → `online_loading=false; loadOnline(card)`.
  4. `onCreate`: `object.season = watch.startSeason(card)` если нет; `Lampa.Api.seasons(card,[season], cb)`; нет эпизодов → только строка allSources; если реальных сезонов `>1` — `seasons_count=real`, и `episodes = episodes_original` при наличии; иначе `seasons_count = data.seasons_count || real`. Заголовок сезона (Enter → chooseSeason), затем allSources, затем эпизоды; каждому `original_name = card.original_name`; Enter эпизода → `Lampa.Activity.push({url:'', title: watch.title(p), component:'online_mod_variants', card, pin:{season,episode}, name: d.name||'', episode:item, page:1})`.
  5. После построения предзагрузка: `checkMyIp` → `checkCurrentFanserialsHost` → для включённых источников из `episodesScreen.prefetch` вызывает `episodeVariants(card, b.name, {season, episode:0}, noop)`.
  6. `onController`: `Lampa.Background.immediately(cardImgBackgroundBlur(card))`.
- Кто вызывает: регистрация компонента в startPlugin (см. ниже).
### episodesScreen.prefetch (23268) — `['alloha','kodik','rezka2','turbo']`: источники, отвечающие за все сезоны и озвучки сразу.


---

## loadOnline(object, balancer, pin, pick) (23270–23295)  [верхний уровень]
- Что делает: открывает экран источников «Онлайн» (компонент `online_mod`) для карточки.
- Шаги:
  1. Если `online_loading` уже true — выходит; иначе ставит true.
  2. `Utils.setMyIp('')`; `checkMyIp(cb)` → `checkCurrentFanserialsHost(cb)` (определение IP пользователя и зеркала FanSerials до открытия).
  3. `online_loading=false; resetTemplates(); Lampa.Component.add('online_mod', component)`.
  4. `Lampa.Activity.push({url:'', title: online_mod_title_full, component:'online_mod', search: object.title, search_one: object.title, search_two: object.original_title, movie: object, balancer: balancer||undefined, watch_pin: pin||undefined, watch_pick: pick||undefined, modssSources: balancer ? modssSourcesSnapshot.slice() : undefined, page:1})`.
- Сеть: определение IP/зеркала внутри checkMyIp / checkCurrentFanserialsHost (вне моего диапазона).
- Кто вызывает: variantsScreen.open (22648), episodesScreen.allSources (23199), initMain: кнопка «Онлайн» (23329), кнопка «Продолжить/Начать» (23410, 23418), onContextLauch (23319).
- Натив: открытие списка источников — OnlinePicker.java / Online.java (список «straight from the sources button»); точного одноимённого метода не искал.

## initMain() (23297–23437)  [верхний уровень]
- Что делает: регистрирует компоненты и кнопки на карточке фильма.
- Шаги:
  1. `Lampa.Component.add` для `online_mod` (заглушка, чтобы при старте лампы не было «пусто»), `online_mod_episodes` (= episodesScreen), `online_mod_variants` (= variantsScreen).
  2. `resetTemplates(); initModssIntegration()`.
  3. `Lampa.Manifest.plugins = {type:'video', version: mod_version, name: online_mod_title_full + ' - ' + mod_version, description: online_mod_watch, component:'online_mod', onContextMenu → {name: online_mod_watch, description:''}, onContextLauch → online_loading=false; loadOnline(object)}` (запись в контекстное меню карточки).
  4. Шаблон кнопки: `<div class="full-start__button selector view--online_mod" data-subtitle="online_mod <версия>">` с SVG (512x512, viewBox 0 0 244 260) и текстом `online_mod_watch`.
  5. `Lampa.Listener.follow('full', e)` при `e.type == 'complite'` (карточка открыта):
     - создаёт кнопку `btn`, `online_loading=false`; Enter → `loadOnline(e.data.movie)`;
     - вставляет `btn` первой в ряд `.full-start-new__buttons, .full-start__buttons` (prepend), иначе после `.view--torrent`;
     - если есть `card = e.data.movie`:
       - `tv = !!(card.original_name || card.number_of_seasons)`;
       - кнопка «По сериям» `view--online_mod_episodes` с текстом `online_mod_by_episodes` (SVG play-в-круге), добавляется после `btn` только если `tv`; Enter → `Lampa.Activity.push({url:'', title: online_mod_by_episodes, component:'online_mod_episodes', card, page:1})`;
       - кнопка «Продолжить» `view--online_mod_resume`: подпись рисуется CSS `.online-mod-resume-label:after{content:attr(data-label)}` (стиль `#online-mod-resume-css`), чтобы плагины-упорядочиватели кнопок, ключующие по тексту span, не ломались (внутри скрытый `<i>` с текстом `online_mod_resume`); `setLabel` восстанавливает span, если его развернули;
       - `resume()` = `watch.resumeOf(card)` (читается при фокусе и нажатии); `label(r)`: нет записи → `online_mod_start`; без цели → `online_mod_resume`; с целью → `online_mod_resume · <online_mod_season_short><сезон> <online_mod_episode_short><серия>`; обновляется на `hover:focus`;
       - `lastOf()`: если `Storage.field('online_mod_save_last_balanser') === true` — `Storage.get('online_mod_last_balanser','{}')` (карта card.id → источник), иначе `{}`;
       - `sourceOf(r)`: `r.rec.b`, иначе `r.src.b`, иначе `lastOf()[card.id]`, иначе `Storage.get('online_mod_balanser', default_balanser)`;
       - `hover:long` — временная диагностика на ТВ (комментарий «shortcut: temporary TV diagnostics … remove once «Продолжить» works»): `Lampa.Noty.show` строка «Продолжить: запись … · id … · Lampa С?Э? N% · ветка rec|src|нет → цель · источник … · глобальный … · last=вкл/выкл» (данные `watch.resumeRec`, `watch.lastSeen`, `watch.id`);
       - `hover:enter`: фильм (`!tv`) → `Lampa.Activity.push({url:'', title: card.title||card.name, component:'online_mod_variants', card, name:'', page:1})` («Где смотреть» без пина); нет записи → первая реальная серия: `p={season: +Object.keys(watch.counts(card))[0] || 1, episode:1}` → экран variants с `pin:p`; есть запись без цели → `loadOnline(card, b)`; иначе `pick = r.rec ? r.pick : r.src&&r.src.v ? {scan:true, voice_name: r.src.v} : {scan:true}`; `watch.diag('enter', {...})`; `Utils.setMyIp('')`; `checkMyIp` → `checkCurrentFanserialsHost` → `playVariant(card, b, r.target.pin, pick, fallback)`; fallback: если `r.rec && r.target.s !== r.rec.s` — повторная попытка `playVariant` с `{season: r.rec.s, voice_name: r.rec.v}`, иначе экран источника `loadOnline(card, b, r.target.pin, r.rec ? r.pick : undefined)`;
       - «Продолжить» ставится после `by` (сериал) или после `btn` (фильм).
  6. Если `Lampa.VPN && Utils.isDebug()` — `eval(Utils.decodeSecret([массив чисел]))` в try: не понял, что за код (зашифрованная строка из ~230 чисел, расшифровывается на лету; запускается только в debug-режиме). Не расшифровывал.
- Хранилище: `online_mod_save_last_balanser`, `online_mod_last_balanser`, `online_mod_balanser` (чтение).
- Плеер: через playVariant.
- Кто вызывает: startPlugin (23950).
- Натив: кнопки/«Where to watch» — WhereScreen.java (`show`, `resume`, `rec`, `open`, `play`), а также OnlinePicker.java (кнопка источников; «последний выбранный» — OnlineList.java:106 и OnlinePicker.java:72). Кнопки «Онлайн/По сериям/Продолжить» на карточке: точное место не искал.

## initSettings() (23440–23646)  [верхний уровень]
- Что делает: создаёт раздел настроек «online_mod» (`Lampa.SettingsApi.addComponent`, иконка SVG, name = `online_mod_title_full`) и параметры. Если компонент уже есть — выходит.
- Шаги:
  1. `show_all = Utils.isDebug()`; для каждого `Balancers` без `disabled`, у которого есть `module.initSettings` — вызывает `initSettings(show_all)` (настройки самих источников — вне моего диапазона, в разделах про источники).
  2. Общие параметры (все `component:'online_mod'`), по порядку:

| Ключ | Тип | По умолчанию | Название (ключ строки) | Что меняет |
|---|---|---|---|---|
| online_mod_prefer_http | trigger | `window.location.protocol !== 'https:'` | online_mod_prefer_http | предпочитать http-адреса потоков (читается в источниках — вне диапазона) |
| online_mod_prefer_mp4 | trigger | true | online_mod_prefer_mp4 | предпочитать mp4 вместо hls |
| online_mod_full_episode_title | trigger | false | online_mod_full_episode_title | полное название серии в списке |
| online_mod_save_last_balanser | trigger | false | online_mod_save_last_balanser | помнить последний источник для каждого фильма (карта card.id → источник в `online_mod_last_balanser`) |
| online_mod_clear_last_balanser | button | — | online_mod_clear_last_balanser | onChange: `Storage.set` `online_last_balanser`={}, `online_balanser`='', `online_mod_last_balanser`={}, `online_mod_balanser`=''; статус-значок `.settings-param__status` ставится в `active` (onRender добавляет div статуса) |
| online_mod_proxy_find_ip | trigger | false | online_mod_proxy_find_ip | определять свой IP (для источников с привязкой к IP) |
| online_mod_proxy_other | trigger | false | online_mod_proxy_other | использовать свой прокси |
| online_mod_proxy_other_url | input | '' (placeholder `settings_cub_not_specified`) | online_mod_proxy_other_url | адрес своего прокси |
| online_mod_secret_password | input | '' | online_mod_secret_password | секретный пароль (используется в дешифровке/доступе; где — вне диапазона) |
| online_mod_lampac_server | input | '' (placeholder `http://192.168.0.10:9118`) | online_mod_lampac_server + описание `online_mod_lampac_server_descr` | адрес собственного сервера Lampac (читается через `watch.server()` для TimeCode и т. п.) |
| online_mod_trakt_id | input | '' | online_mod_trakt_id | Client ID приложения Trakt (значение — из настройки пользователя, не из кода) |
| online_mod_trakt_secret | input | '' | online_mod_trakt_secret | Client Secret Trakt (аналогично) |
| online_mod_trakt_login | static | — | поле «Trakt», описание = `online_mod_trakt_out`, если вошёл, иначе `online_mod_trakt_in` | Enter: не вошёл → `trakt.login(describe)`; вошёл → `trakt.logout()`, `Noty online_mod_trakt_signed_out` |

  3. `Lampa.Settings.listener.follow('open', e)`: при `e.name == 'main'` для каждого источника без `disabled` вызывает `module.hideSettings(e.body)` (скрывает чужие пункты).
- Хранилище: `online_last_balanser`, `online_balanser`, `online_mod_last_balanser`, `online_mod_balanser` (запись), перечисленные ключи настроек.
- Кто вызывает: startPlugin (23951).
- Натив: обычные «online_mod_*» настройки в нативе не найдены (grep по `prefer_mp4`, `proxy_find_ip`, `lampac_server`, `save_last_balanser`, `full_episode_title` — пусто). Экран настроек — Settings.java (`online_mod_*` там нет). Натив держит выбор источника в OnlineList/OnlinePicker (`online_mod_balanser` упомянут в комментариях).

## trakt (объект, 23651–23914)  [верхний уровень]
Поля: `api: 'https://api.trakt.tv'`, `cards{}` (TMDB id → карточка), `timers{}`, `sent{}`, `quiet`, `live` (до какого времени изменение timeline — собственный просмотр пользователя), `manual`, `waiting[]`.
Комментарий: отметки «просмотрено» и точки возобновления через собственный аккаунт Trakt, вход на ТВ по коду; номера Lampa отправляются как TMDB (`watch.tmdbOf`); ключи приложения берутся из URL плагина или настроек, не из файла.

- key(name) (23662) — читает `Storage 'online_mod_trakt_'+name`, обрезает пробелы.
- auth() (23665) — `Storage 'online_mod_trakt_auth'`; годится, если объект с `access_token`.
- ready() (23669) — есть ключ `id` и вход.
- request(method, path, body, ok, fail, bare, retried) (23673–23699)
  - Сеть: `$.ajax` к `https://api.trakt.tv<path>`, тип `method`, `application/json`, тело JSON, `dataType json`, `timeout 15000`. Заголовки: `trakt-api-version: 2`, `trakt-api-key` (из настройки `online_mod_trakt_id`), `Authorization: Bearer <access_token>` (если есть вход и не `bare`). Без прокси.
  - При 401, если не bare, не повтор и есть `refresh_token` — один раз `refresh`, потом повтор запроса.
- refresh(call) (23701–23725) — очередь вызовов ждёт одно обновление. POST `/oauth/token` (bare) с `refresh_token`, `client_id`, `client_secret` (настройки), `redirect_uri: 'urn:ietf:wg:oauth:2.0:oob'`, `grant_type: 'refresh_token'`. Успех — пишет `online_mod_trakt_auth`. Ошибка 400/401 — очищает `online_mod_trakt_auth` (выход).
- login(done) (23727–23784) — вход по коду устройства. Нет id/secret → `Noty online_mod_trakt_nokeys`. POST `/oauth/device/code` (bare) `{client_id}`. Окно `Lampa.Modal` (title 'Trakt', size medium): `online_mod_trakt_open`, адрес `verification_url` (или https://trakt.tv/activate), код `user_code` крупно (2.6em, расстояние .15em), QR (`Lampa.Utils.qrcode`, если нет — убирается). Опрос: интервал `code.interval||5` с, срок `code.expires_in||600` с; POST `/oauth/device/token` (bare) `{code: device_code, client_id, client_secret}`; успех — пишет `online_mod_trakt_auth`, `Noty online_mod_trakt_signed`, `done()`; ошибки 400 или без статуса или 429 — повтор (на 429 интервал +1000 мс); другие коды (404/409/410/418) — стоп и `online_mod_trakt_failed`; истёк срок — `online_mod_trakt_expired`. Назад в окне — `stop` (закрыть окно, вернуть контроллер).
- logout() (23785) — если вошёл: POST `/oauth/revoke` (bare) `{token, client_id, client_secret}`; очищает `online_mod_trakt_auth`.
- track(hash, road) (23792–23812) — слушатель изменений timeline. Условия: есть `hash`, `road.card`, `road.season`, `ready()`; изменение — своё (`now <= live` или меньше 3000 мс после `manual`); возраст `road.updated` не больше 5000 мс по модулю; `road.card` вида `tv_<id>` и карточка известна в `cards`. Копит в `timers[hash]`; отправка через `Math.max(0, Math.min(30000, first + 300000 - now))` мс: через 30 с после последнего изменения, но не реже раза в 5 минут.
- send(hash, card, road) (23813–23822) — `ep = watch.tmdbOf(card, season, episode)`; `percent` 0..100; от 80% — `stop` (раз за сессию на hash, `sent[hash]='stop'`), меньше 1% — ничего, иначе `pause`. POST `/scrobble/stop` (≥80) или `/scrobble/pause` с телом `{show:{ids:{tmdb: card.id}}, episode:{season, number}, progress: percent}`.
- pull(card, again) (23824–23887) — при открытии карточки сериала. Только для `card.original_name` и источника tmdb/cub (или без источника). Запоминает `cards[card.id]`. Нужен вход. Если у сериала один сезон TMDB и разбиение Lampa не загружено — повтор через 3000 мс один раз (shortcut: если разбиение так и не загрузится, карточка не подтянется). `apply(season, number, percent, at)` — переводит в нумерацию Lampa (`watch.lampaOf`), `hash = Lampa.Utils.hash(watch.key(card, ...))`, сравнивает с `Lampa.Timeline.view(hash)`: выигрывает более новое (`local.updated >= at` — выход), одинаковое (<1% разницы) не пишется, завершённая (≥90%) не понижается; длительность `local.duration` или `episode_run_time[0]*60`; `Lampa.Timeline.update({hash, percent, time, duration, updated: at, received:true, +card/season/episode из Timeline.link})` с `quiet=true`.
  - Сеть: GET `/sync/playback/episodes` (точки возобновления: `show.ids.tmdb`, `episode.season/number`, `progress`, `paused_at`); GET `/shows/<traktId>/progress/watched?specials=false` (серии с `completed`, `last_watched_at` → 100%); Trakt id: из `Storage 'online_mod_trakt_ids'`, иначе GET `/search/tmdb/<id>?type=show` (берёт `show.ids.trakt`; хранит до 500 штук, лишний самый старый удаляется).
  - Хранилище: `online_mod_trakt_ids`.
- install() (23888–23913) — один раз: Player.listener `start` → `live=Infinity`; `external` → `live = now + 4 ч`; `destroy` → `live = now + 60000`; Timeline.listener `update` → `track(data.hash, data.road)`, если не `quiet`; Listener `full` `complite` → `pull(e.data.movie)`.
- Кто вызывает: initSettings (login/logout, auth), variantsScreen (`trakt.manual = Date.now()`), startPlugin (`trakt.install`).
- Натив: не найдено (grep по `trakt` — пусто; `device/code` есть в Cub.java и SignIn.java, но это другой сервис — вход CUB, не Trakt).

## loadTimecode() (23917–23921)
- Что делает: `s = watch.server()` (адрес собственного Lampac); если адрес пуст или `window.lampac_timecode_plugin` уже есть — ничего. Иначе `Lampa.Utils.putScriptAsync([s + '/timecode.js'])` — грузит скрипт TimeCode-плагина с сервера пользователя.
- Сеть: GET `<сервер Lampac>/timecode.js` (скрипт).
- Кто вызывает: startPlugin.
- Натив: не найдено (в OnlinePicker.java:380 только пункт «Reset timecode», другая вещь).

## applyPluginParams() (23925–23941)
- Что делает: адреса серверов и ключи могут стоять в самом URL плагина (`...?lampac=192.168.1.50:9118&alloha=…`); они заполняют ПУСТУЮ настройку при старте.
- Шаги: `carries(url)` — в URL есть `lampac=`, `alloha=` или `trakt_id=`. Источник URL: `document.currentScript.src`; иначе любой `document.scripts` с такими параметрами; иначе в списке `Storage 'plugins'` (кэшированный плагин без src) — `p.url`. Затем пары параметр → настройка: `lampac → online_mod_lampac_server`, `alloha → online_mod_alloha_server`, `trakt_id → online_mod_trakt_id`, `trakt_secret → online_mod_trakt_secret`: значение берётся через `urlParam(src, имя)` и записывается `Storage.set`, только если текущая настройка пуста (после обрезки пробелов).
- Замечание: `carries` проверяет только lampac/alloha/trakt_id; `trakt_secret` тянется лишь если в URL есть один из этих трёх.
- Натив: не найдено.

## startPlugin() (23943–23956) и запуск (23958)
- Шаги по порядку: если `Utils.isDebug3()` — выход без запуска; `logApp()`; `initStorage()`; `applyPluginParams()`; `applyOrder()`; `initLang()`; `initMain()`; `initSettings()`; `watch.install()`; `trakt.install()`; `loadTimecode()`; `watch.sync()`. Затем `startPlugin();` и закрытие обёртки `})();` (23960).
- Что делают `logApp, initStorage, applyOrder, initLang, watch.install, watch.sync, isDebug3` — определены вне моего диапазона, здесь только вызываются.
- Натив: аналог точки входа — приложение целиком; не найдено одной функции.

---

## Соответствие нативу (что нашёл grep-ом)
- Экран «По сериям/Где смотреть»: `WhereScreen.java` (методы show, hero, column, row, head, fill, tile, resume, rec, mine, summary, ask, find, again, open, play, actions, choose, move, toggleMark, markTitle, progress, place, fold) и `Where.java` (состояния, тексты choose/pick/reset, строки `online_mod_variants_*` в комментариях).
- Кэш ответов episodeVariants (6 ч): `WhereCache.java` (ключ `online_mod_variants_v2` читается в `WhereScreen.java:68`; `RULES = 1`, у плагина `rules = 6` — своя нумерация; `key`, `json`, `parse`). Правила: в натив не кладётся ссылка, только озвучки и качества (комментарий в WhereScreen:58).
- playVariant: `WhereScreen.java:971` (комментарий «the source is asked again … the voice is found in that (playVariant)»), метод `play`.
- Качества Alloha через помощника `/qualities`: `Alloha.java` (строки ~287, 312 `qualities(Online.Row)`). Запрос именно `<helper>/qualities?url=...&real=1` из variantsScreen.qWatch в нативе напрямую не искал.
- Trakt, TimeCode, applyPluginParams, настройки `online_mod_*` (prefer_http/mp4, proxy, lampac_server, secret_password, full_episode_title, save_last_balanser): в нативе не найдено.

## Что не понял или не дочитал
- Всё в диапазоне 21926–23960 прочитано целиком.
- Не понял: строка 23434 — `eval(Utils.decodeSecret([...]))` внутри `if (Lampa.VPN && Utils.isDebug())`: зашифрованный код, что он делает — неизвестно (расшифровка не делалась).
- Не понял из диапазона: что именно делают функции, лишь вызываемые здесь (`logApp, initStorage, applyOrder, initLang, watch.*, similarTitles.*, qualityBadge, allohaBest, moveBalancer, checkMyIp, checkCurrentFanserialsHost, isExternalAndroidPlayer, resetTemplates, initModssIntegration, urlParam`) — они определены вне диапазона; здесь описано только как их вызывают.
- Не понял, где читаются `online_mod_prefer_http`, `online_mod_prefer_mp4`, `online_mod_proxy_*`, `online_mod_secret_password`, `online_mod_full_episode_title`: в моём диапазоне они только объявляются; описание «что меняет» в таблице основано на названии параметра, а не на коде чтения (в тексте строк локализации я не смотрел).
- Колонка «Натив» дана по поиску характерных слов; построчно натив не сверялся.
