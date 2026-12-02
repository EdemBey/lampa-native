# Опись online_mod.js, строки 1198–2190: watch-timeline, watch-resume, watch-menu, watch-misc, skip, browser-skip, запуск плеера

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`. Натив: `/Users/banan/Developer/lampa-native-fork/app/src/local/lampanative`.
Прочитано всё от 1198 до 2190 целиком. Строка 2190 — это уже начало `startsWith` (следующий диапазон), я её не описываю. Строки 2182–2188 — комментарий про Steel Ball Run без кода под ним (в моём диапазоне кода нет).

Пояснение: `watchTimeline`, `watchResume`, `watchMenu` — это три куска одного объекта `watch` (склеены `watchMix`, стр. 1643, вместе с `watchIndex, watchProofs, watchRules, watchStores`, которые лежат ВНЕ моего диапазона). Поэтому в их методах `this.counts`, `this.map`, `this.place`, `this.altOf`, `this.alt`, `this.arm`, `this.armOf`, `this.sync`, `this.canon`, `this.byParts`, `this.answerKey`, `this.save`, `this.key`, `this.id`, `this.splitOf`, `this.isSplit`, `this.stands`, `this.chain`, `this.runOn`, `this.absolute`, `this.tmdb` — вызовы чужих методов; здесь они не описаны.

## Оглавление

- watchTimeline (объект) — 1198–1422: поля shown/shownCard/links/asks; методы:
  - hashOf — 1205–1264
  - view — 1265–1302
  - waiting — 1305–1311
  - install — 1314–1330
  - ctx — 1332–1336
  - rekey — 1339–1352
  - lastSeen — 1355–1382 (вложена take — 1360)
  - pinRow — 1384–1397
  - pinVariants — 1399–1413
  - pinSeason — 1415–1421
- watchResume (объект) — 1426–1523: recOf 1428, resumeTarget 1435, startSeason 1459, resumeRec 1468, resumeOf 1475, diag 1495, remember 1502
- watchMenu (объект) — 1527–1633: title 1528, options 1533, dialog 1560, ask 1600
- watchMix — 1636–1642; сборка `watch` и `window.online_mod_watch` — 1643–1644
- qualityBadge — 1650–1659
- similarTitles (объект) — 1661–1685: of 1663, save 1667, clear 1676, key 1682
- urlParam — 1687–1694
- skipOf — 1699–1710
- animeSkip (объект) — 1717–1899: get 1721, isAnime 1743, entry 1752, kodikTimings 1786, aniskipUrls 1815, seriesUrls 1824, prepare 1834
- browserSkip (объект) — 1910–2088: fetch 1913, aniskip 1927, series 1937, add 1950, resolve 1957, install 1998
- attachSkipSegments — 2092–2105
- startPlayer — 2108–2150
- playWithoutPreroll — 2152–2180

Итого: 45 функций и методов верхнего уровня плюс вложенные (take, add, pick, answer, go, norm, settle, finish, done, skip, marks, слушатели) — записаны внутри родителей.

---

# watchTimeline

Объект, который ставит каждую строку списка серий на «каноническое» место (сезон/серия по нумерации Lampa/TMDB) и отдаёт Lampa-таймлайн (отметку просмотра) под этим местом.

Поля (1199–1203): `shown` — список на экране; `shownCard` — его карточка; `links` — карта hash → мета-ссылка на карточку (для install); `asks` — вопросы по строкам списка на экране (нужны для rekey и меню сопоставления).

### hashOf (строки 1205–1264)   [вложена в: watchTimeline]
- Что делает: считает хэш таймлайна для одной строки списка серий. Возвращает `''`, если надо оставить ключ самого источника, иначе хэш ключа канонической серии. Заодно ставит на строку `watch_place`, `watch_pending`, `watch_q`.
- Шаги:
  1. Обнуляет `element.watch_place = null`, `watch_pending = false`, `watch_q = null`. Берёт `season`, `episode` как целые числа; `split = this.splitOf(card)`.
  2. Возвращает `''`, если: нет карточки или нет `original_title` (иначе ключ был бы общий на все сериалы), или нет сезона, или episode NaN.
  3. Возвращает `''`, если карточка — фильм (нет `original_name`, нет `number_of_seasons`, нет `seasons.length`): источник перечисляет видео фильма как сезон 1.
  4. Возвращает `''`, если `Lampa.Utils.countSeasons(card) === 1` и `split` ещё неизвестен (Lampa делит единственный сезон TMDB на карточке; пока деление не известно, ключ источника).
  5. Кэш на список: пересчитывает, если изменился хоть один из: список `items`, карточка, сезон, длина списка, `seasons`, объект split, `altOf(card)`. Пересчёт: `cachedNums` = номера серий этого сезона (episode >= 0) из items; `cachedMap = this.map(card)`; `cachedCounts = this.counts(card)`; если у карты есть `.c` и `!this.stands(map.c, counts)` — карта сбрасывается в `{}`; запоминает splitObj, seasons, alt.
  6. `nums` = cachedNums + эта серия. Собирает `q`: src (из `element.watch_info.src`), part (функция или значение), balancer, season, episode, min/max по nums, split = `this.isSplit(card)`, seasons, span (функция или значение), tmdb = `card.id`, если `this.id(card)` начинается с `tmdb_`, иначе 0.
  7. `anime = animeSkip.isAnime(card, skipOf(element))`; `place = this.place(map, counts, anime, q, alt)`.
  8. Если place === null и это аниме и (нет `q.src` или src вида `shiki:`) и есть items — `this.alt(card)` (подтянуть чужие списки, один раз).
  9. Если place === null и `q.part.index < 0` и `q.part.all` и есть items — `this.arm(card, q.part.all)`.
  10. `element.watch_q = q` (читает меню сопоставления).
  11. Один файл без списка (TorBox): если place есть и он не совпадает по сезону/серии с собственными номерами — place = null.
  12. `watch_pending = place === null`, `watch_place = place || null`. Возвращает `Lampa.Utils.hash(this.key(card, place.season, place.episode))` или `''`.
- Сеть: сам не ходит; через `alt`/`arm` (чужие методы) возможны запросы.
- Хранилище: напрямую нет.
- Экран: нет.
- Плеер: нет, но результат (`watch_place`, хэш) потом идёт в таймлайн плеера.
- Кто вызывает: `view` (1274); вне диапазона `watch.hashOf` — строка 22137 (grep).
- Натив: `WatchPlaceRow.java`, `hashOf` (стр. 54); вызывается из `KodikParts.java:241`.

### view (строки 1265–1302)   [вложена в: watchTimeline]
- Что делает: даёт Lampa-таймлайн (отметку просмотра) для строки списка, при необходимости привязывает его к карточке и переносит старую отметку со старого ключа на новый.
- Шаги:
  1. `this.install()`.
  2. Если есть `items` и это другой список или другая карточка, чем `shown`/`shownCard`: `asks = []`, запоминает новый список (холостой просчёт «за экраном» вызывает только hashOf и экран не опустошает).
  3. `hash = this.hashOf(...)`; `place = element.watch_place`.
  4. `meta = Lampa.Timeline.link(card, place.season, place.episode)`, если хэш непустой и `Lampa.Timeline.link` есть. Если `meta.season === undefined` (карточка без original_name = фильм) — meta = null. Если meta — `links[hash] = meta`.
  5. `view = Lampa.Timeline.view(hash || legacy, meta || undefined)`.
  6. Отметка уже лежит под этим ключом, но без ссылки на карточку (старый код, Android): читает `Lampa.Storage.get(Lampa.Timeline.filename(), '{}')[hash]`; если это объект без `card` и с `percent` или `time` — `Lampa.Timeline.update({hash, percent, time, duration, profile, updated, received: true, card: meta.card, season: meta.season, episode: meta.episode})`.
  7. `chained` = есть `watch_q` и `this.chain(span, seasons)` и НЕ (`counts(card)[season] >= episode`) — строка стоит среди сезонов-кусков одной сквозной нумерации, и номер больше, чем у TMDB в этом сезоне (пример в коде: HDrezka S21 E1112).
  8. Если `hash` есть, `hash !== legacy`, у view нет percent и time, и (chained или `legacy !==` хэш собственного ключа строки): берёт `old = Lampa.Timeline.view(legacy)`; если у него есть percent или time — копирует percent, time, duration в view и вызывает `Lampa.Timeline.update(view)` (метка переезжает насовсем).
  9. Если есть `items` и `watch_q` — кладёт в `asks` запись `{view, card, balancer, element, legacy, items, seasons}`. Возвращает view.
- Сеть: нет.
- Хранилище: читает ключ, который отдаёт `Lampa.Timeline.filename()` (файл таймлайна Lampa); пишет через `Lampa.Timeline.update`.
- Экран: нет (возвращённый view рисует процент/время на строке).
- Плеер: view уходит как `timeline` элемента (ссылка на него потом сверяется в `ctx`).
- Кто вызывает: `rekey` (1345); вне диапазона `watch.view(` — 20920.
- Натив: прямого метода «view» не нашёл; куски логики (chained, перенос метки) — в `WatchPlaceRow.java` (комментарий «view's chained», ~стр. 122) и `Timeline.java`. Точного соответствия не утверждаю.

### waiting (строки 1305–1311)   [вложена в: watchTimeline]
- Что делает: true, если строка не размещена только потому, что `arm` ещё не ответил по одной из частей франшизы (такую строку разместят без участия пользователя: не спрашивают и в кэш не кладут).
- Шаги: берёт `part = element.watch_pending && element.watch_q.part`; true, если `part.index === -1`, есть `part.all` и хоть у одной `c` из `part.all` нет ответа `this.armOf(c.shiki)`.
- Кто вызывает: `watchMenu.ask` (1607); вне диапазона 21973.
- Натив: `WatchPlaceRow.java`, `waiting` (стр. 107).

### install (строки 1314–1330)   [вложена в: watchTimeline]
- Что делает: один раз подписывается на события Lampa. Нужна, потому что Lampa на Android возвращает позицию внешнего плеера (DDD) без ссылки на карточку, и TimeCode не может понять серию.
- Шаги:
  1. Выходит, если уже `installed` или нет `Lampa.Timeline.listener`.
  2. Слушатель `Lampa.Timeline.listener` на `'update'`: берёт `data.hash`, `meta = links[hash]`, `road = data.road`; если meta нет, road нет или у road уже есть `card` — выходит; иначе `Lampa.Timeline.update({hash, percent: road.percent, time, duration, profile, updated, received: true, card: meta.card, season: meta.season, episode: meta.episode})` — возвращает ссылку на карточку.
  3. Если есть `Lampa.Listener.follow`: слушатель `'full'`; на `e.type == 'complite'` с `e.data.movie` вызывает `watch.prefetch(movie, true)` и, если `animeSkip.isAnime(movie)`, `watch.alt(movie)`.
- Сеть: через prefetch/alt (чужие методы) возможно.
- Хранилище: через Lampa.Timeline.update.
- Кто вызывает: `view` (1266); вне диапазона 23952.
- Натив: не найдено (на Android-натив таймлайн ведёт `Timeline.java` без этой подмены; по слову `received: true` не искал).

### ctx (строки 1332–1336)   [вложена в: watchTimeline]
- Найти запись `asks` по тождеству объекта view (`asks[i].view === view`; хэш не годится: старый хэш может совпасть с ключом другой серии). `asks` по умолчанию — `this.asks`. Вызывают: `rekey` (1348), `watchMenu.ask` (1602); вне диапазона 20787. Натив: не найдено.

### rekey (строки 1339–1352)   [вложена в: watchTimeline]
- Что делает: когда ответы или источники изменились — заново размещает все строки списка на экране и подменяет объекты таймлайна в элементах плеера (первый и ячейки плейлиста держат старые объекты).
- Шаги: 1) забирает `asks`, обнуляет `this.asks = []` и `this.cached = null`; 2) для каждой записи: `a.next = a.element.timeline = this.view(a.card, a.balancer, a.element, a.legacy, a.items, a.seasons)`; 3) для каждого `item` из `list`: находит `a = this.ctx(item.timeline, asks)` и, если нашёл, `item.timeline = a.next`; 4) если есть `this.refresh` — вызывает.
- Кто вызывает: `watchMenu.ask` (1618, 1621); вне диапазона 20848, 20853.
- Натив: не найдено как метод (в нативе размещение считается на лету).

### lastSeen (строки 1355–1382)   [вложена в: watchTimeline]
- Что делает: самая недавно просмотренная серия карточки по таймлайну самой Lampa — и по ссылке на карточку, и по ключу «по названию» (внешний плеер мог вернуть позицию только с ключом названия). При равенстве времени побеждает более поздняя серия.
- Шаги:
  1. `all` = `Lampa.Storage.get(Lampa.Timeline.filename(), '{}')`, если есть карточка; не объект — вернуть null.
  2. `ln = Lampa.Timeline.link(card, 1, 1)`.
  3. Вложенная `take(v, season, episode)` (1360): берёт метку, только если `percent > 0`, `season > 0`, `episode > 0`; если уже есть `best` и метка старше (`updated` меньше) либо то же время и `season*1000+episode` не больше — пропускает; иначе `best = {season, episode, percent, updated}`.
  4. По всем меткам файла: если у метки `v.card === ln.card` — `take(v, int(season), int(episode))`.
  5. `counts = this.counts(card)`, `runs = (this.altOf(card)||{}).a`. Для имён `card.original_title`, `card.original_name` (второе пропускается, если пустое или равно первому): по каждому сезону `s` из counts: `off = max(0, this.runOn(runs, +s, counts) - 1)` (сезон, который TMDB нумерует дальше предыдущих: One Piece S22 = 1089..1155); серии от `1+off` до `counts[s]+off`: `take(all[Lampa.Utils.hash([s, s > 10 ? ':' : '', e, name].join(''))], +s, e)`.
  6. Возвращает `best`.
- Хранилище: читает файл таймлайна Lampa (`Lampa.Timeline.filename()`).
- Кто вызывает: `watchResume.resumeOf` (1482); вне диапазона 23389.
- Натив: `WatchPlaceRow.java`, `lastSeen` (стр. 238); упрощённая версия без runs — `Timeline.java`, `resume` (стр. ~141–190, в комментарии прямо сказано, что runs не перенесены).

### pinRow (строки 1384–1397)   [вложена в: watchTimeline]
- Что делает: строка списка для «закреплённой» серии. rows — записи меню `{item, element}`.
- Шаги: 1) нет pin (фильм) — первая строка (`rows[0].item`) или null; 2) идёт по строкам: если у `element.watch_place` сезон и серия равны pin — вернуть `rows[i].item`; 3) если место не доказано (`!w`), `raw` ещё не найден, собственные `season`/`episode` строки равны pin и у `watch_info` нет `src` — запомнить как `raw` (по собственным номерам только двигает фокус; источники с собственной нумерацией релизов — части Kodik с OVA как сезоном, AniLibria — по номерам не берутся); 4) вернуть `raw` (или null).
- Кто вызывает: `pinVariants` (1411); вне диапазона 20971, 22433.
- Натив: `WatchPlaceRow.java`, `pinRow` (стр. 142).

### pinVariants (строки 1399–1413)   [вложена в: watchTimeline]
- «По сериям»: по каждому голосу — строка закреплённой серии. rows: `{season, voice, element}` в порядке источника. Группирует по `r.voice` (порядок первого появления), для каждой группы `pinRow(pin, [{item: r, element: r.element}])`, отфильтровывает пустые. Вызывает: вне диапазона 22678. Натив: `WatchPlaceRow.java`, `pinVariants` (стр. 161); `KodikParts.java:249` (комментарий про «По сериям»).

### pinSeason (строки 1415–1421)   [вложена в: watchTimeline]
- Индекс сезона балансера, чья подпись содержит число, равное сезону pin (первое число `(\d+)` в подписи), иначе -1. Вызывают: вне диапазона 20984, 21930, 22159. Натив: `WatchPlaceRow.java`, `pinSeason` (стр. 175).

---

# watchResume («Продолжить»)

Запись о последней сыгранной серии и куда идти дальше.

### recOf (строки 1428–1433)   [вложена в: watchResume]
- Копирует запись «Продолжить» и заменяет `p` на номер в нумерации TMDB: `out.p = this.tmdb(this.altOf(card), {season: +rec.p.season, episode: +rec.p.episode}, this.counts(card))`. Запись хранит серию так, как её разместила старая версия (счёт с 1). Вызывает `resumeOf` (1481). Натив: не найдено отдельно.

### resumeTarget (строки 1435–1457)   [вложена в: watchResume]
- Что делает: серия, с которой продолжить: та же, если не досмотрена, иначе следующая. Возвращает `{pin: {season, episode}, s: индекс сезона источника (догадка)}`.
- Шаги:
  1. `percent < 90` (или не число) — та же серия: `{pin: {p.season, p.episode}, s: rec.s}`.
  2. Иначе через `runs` (абсолютные прогоны, `alt.a`; элемент `r = [позиция, сезон, с_серии, длина]`): ищет позицию `pos` серии: `r[1] === p.season && p.episode >= r[2] && p.episode < r[2]+r[3]` → `pos = r[0] + p.episode - r[2]`.
  3. `to` = следующая по абсолютному порядку, если `pos && pos < last[0]+last[3]-1`, через `this.absolute(runs, pos+1, counts)`. Если есть `to`: `lead` = прогон этого сезона; возвращает `{pin: to, s: lead[2] > counts[to.season] ? rec.s : rec.s + (to.season - p.season)}` (абсолютно нумерованный сезон — источник с одним сезоном, индекс остаётся).
  4. Если `counts[p.season] > p.episode` — следующая серия того же сезона (`s: rec.s`).
  5. Если `p.episode > counts[p.season]` (сквозная нумерация без runs или за ними) — `episode + 1` в том же сезоне.
  6. Если есть `counts[p.season + 1]` — `{season+1, episode 1}`, `s: rec.s + 1`.
  7. Иначе та же серия.
- Порог: 90 процентов.
- Кто вызывает: `resumeOf` (1487, 1491).
- Натив: `WatchPlaceRow.java`, `resumeTarget` (стр. 202); упрощённая без runs — `Timeline.java`, `resume` (порог `percent < 90`).

### startSeason (строки 1459–1466)   [вложена в: watchResume]
- Сезон, на котором открыть экран серий: `r = this.resumeOf(card)`; нет записи/цели — первый сезон из counts (или 1); иначе `r.target.pin.season`, если он есть в counts (или counts пуст), иначе первый. Вызывает: вне диапазона 23211. Натив: `WatchPlaceRow.java`, `startSeason` (стр. 292).

### resumeRec (строки 1468–1471)   [вложена в: watchResume]
- Хранилище: читает `Lampa.Storage.get('online_mod_resume', '{}')`, возвращает запись по `this.id(card)` или null. Вызывают: вне диапазона 22529, 23388. Натив: не найдено (в нативе запись «Last» в `Timeline.java`).

### resumeOf (строки 1475–1493)   [вложена в: watchResume]
- Что делает: решает, чем продолжить, читая на момент вызова (то, что играли за это время, учитывается). Возвращает null (не играли), `{rec, target:{pin,s}, pick:{season: target.s, voice_name: rec.v}}`, или `{rec: null, src, target?}` (серия, о которой знает только таймлайн Lampa; её играет собственный источник тайтла, если он есть).
- Шаги:
  1. `rec = this.resumeRec(card)`; без `rec.b` — null. `src = rec` (источник и голос тайтла остаются своими, даже если место не доказано). Без `rec.p` — rec = null; иначе `rec = this.recOf(card, rec)`.
  2. `seen = this.lastSeen(card)`; `counts`; `runs = altOf(card).a`.
  3. Если `seen` есть и (нет rec, или `seen.updated > (rec.t || 0)` и это другая серия, чем `rec.p`) — `{rec: null, src, target: resumeTarget({p: {seen.season, seen.episode}, s: seen.season - 1}, counts, seen.percent, runs)}`.
  4. Нет rec — `{rec: null, src}` если есть src, иначе null.
  5. `tl = Lampa.Timeline.view(Lampa.Utils.hash(this.key(card, rec.p.season, rec.p.episode)))`; процент = `tl.percent`, иначе `seen.percent`, если seen — та же серия, иначе undefined.
  6. `{rec, target, pick: {season: target.s, voice_name: rec.v}}`.
- Кто вызывает: `startSeason` (1461); вне диапазона 23347.
- Натив: `WatchPlaceRow.java`, `resumeOf` (стр. 267); в приложении «Продолжить» — `Timeline.java`: `resume`, `continueTo`, `replays`.

### diag (строки 1495–1500)   [вложена в: watchResume]
- Что делает: временная диагностика для ТВ (в коде пометка «shortcut: temporary TV diagnostics — remove once «Продолжить» works on the TV»). Lampa на Android пишет каждый URL запроса в logcat, поэтому данные уходят в адрес запроса.
- Шаги: `s = JSON.stringify(data)`; обрезает до 1500 символов; `new Lampa.Reguest()['native']('https://edembey.github.io/lampa-torbox/diag/' + tag + '?d=' + encodeURIComponent(...), пустой ok, пустой fail, false, {dataType: 'text'})`; всё в try/catch.
- Сеть: GET на `https://edembey.github.io/lampa-torbox/diag/<tag>?d=<json>`, без прокси, `dataType: text`; ответ не читает.
- Кто вызывает: `remember` (1503); вне диапазона 22311, 22440, 22480, 23412.
- Натив: не найдено (этот адрес в нативе встречается только как адрес загрузки плагина в `KpKeyLoader.java:26`, не как diag).

### remember (строки 1502–1522)   [вложена в: watchResume]
- Что делает: записывает, что воспроизводить кнопке «Продолжить»: источник, голос, индекс сезона и каноническое место последней сыгранной серии.
- Шаги:
  1. `this.diag('remember', {b, v, s, place, pend, es, ee})`.
  2. Выходит, если нет карточки, балансера, элемента или `element.season`.
  3. `all = Lampa.Storage.get('online_mod_resume', '{}')` (не объект — `{}`); `old = all[id]`; удаляет `all[id]` (чтобы запись ушла в конец порядка).
  4. `rec = {b: balancer, v: voice_name || '', s: season_index || 0, t: Date.now()}`. Если место доказано (`watch_place`) — `rec.p = {season, episode}`; иначе если есть `old.p` и тот же балансер — берёт `p`, `s`, `t` из старой записи.
  5. `all[id] = rec`; пока ключей больше 100 — удаляет самый старый (`keys.shift()`).
  6. `Lampa.Storage.set('online_mod_resume', all)`.
- Хранилище: пишет `online_mod_resume`.
- Кто вызывает: вне диапазона 20708, 22448.
- Натив: `WatchPlaceRow.java`, `remember` (стр. 301), запись `Last` в `Timeline.java` (комментарий «remember's t»).

---

# watchMenu (меню сопоставления и вопрос перед проигрыванием)

### title (строки 1528–1530)
- Текст «<Сезон> N, <серия в нижнем регистре> M»: `L('online_mod_season') + ' ' + p.season + ', ' + L('online_mod_episode').toLowerCase() + ' ' + p.episode`. Строки: `online_mod_season` = «Сезон», `online_mod_episode` = «Серия». Натив: не найдено (английские/свои подписи).

### options (строки 1533–1558)   [вложена в: watchMenu]
- Что делает: пункты меню сопоставления для серии `a`: сначала что из неё делают списки источников, потом нумерация самой Lampa, ручной выбор, «не связывать».
- Шаги:
  1. `q = a.element.watch_q`, `counts`, `alt = altOf(card) || {}`, `key = this.answerKey(q)`. Вложенная `add(title, subtitle, patch, value)` (1541): `patch[key] = value` и кладёт `{title, subtitle, patch}` в результат.
  2. Для пар `['y','YummyAnime']`, `['g','TMDB']`: `parts = alt[s[0]]`; `place = this.byParts(parts, counts, q)`; нет места — пропуск. Если первый пункт уже с такими же `parts` — к его подписи добавляется ` + <имя>` вместо первого `:`; иначе `add(title(place), 'По данным <имя>: <parts через " / ">', {parts, std: null}, null)`.
  3. `same` = `counts[q.season] && this.canon([1, q.season, 1], q.episode, counts)`. Если `same` и нет `q.src` (Kodik: сезон — номер его части, пункта «как в Lampa» нет): `add(title(same), 'Нумерация как в Lampa (TMDB)', (!q.src && (!q.seasons || q.seasons === число сезонов counts)) ? {std: 1, parts: null} : {}, [1, q.season, 1])` (std — на весь тайтл; якорь решает этот сезон при любых номерах списка).
  4. Если есть `counts[1]` — пункт `{title: 'Выбрать сезон и серию вручную', manual: key}`.
  5. Всегда `add('Не связывать с карточкой', '', {}, 0)`.
- Строки: `online_mod_watch_by` «По данным», `online_mod_watch_same` «Нумерация как в Lampa (TMDB)», `online_mod_watch_manual` «Выбрать сезон и серию вручную», `online_mod_watch_none` «Не связывать с карточкой».
- Кто вызывает: `dialog` (1582).
- Натив: `WatchPlaceRow.java`, `options` (стр. 321). Экрана этого меню в нативе (поиском по русским строкам) не нашёл.

### dialog (строки 1560–1597)   [вложена в: watchMenu]
- Что делает: окно выбора сопоставления; Back ничего не отвечает, вызывающий дальше не идёт.
- Шаги:
  1. Вложенная `pick(title, items, onSelect)` (1565): `Lampa.Select.show({title, items, onBack: Lampa.Controller.toggle(enabled), onSelect: toggle(enabled) затем onSelect(item)})`.
  2. Вложенная `answer(patch)` (1578): `this.save(a.card, patch)`, затем `done()`.
  3. Первое окно: заголовок `title(q) + ' — ' + 'какая это серия в Lampa?'` (`online_mod_watch_ask`), пункты `options(a)`. Выбрали обычный пункт — `answer(o.patch)`.
  4. Ручной выбор: окно «Выбрать сезон и серию вручную», пункты — сезоны из counts: `'Сезон N'`, подпись `counts[s] + ' эп.'`. Потом окно серий: по пункту на каждую серию 1..counts[s] (в коде пометка shortcut: одна строка на серию; если встретятся сезоны за 500 серий — нужен числовой ввод), заголовок `title(q) + ' ='`. Выбор: `patch[o.manual] = [q.episode, s.season, e.episode]`, `answer(patch)`.
- Экран: Lampa.Select (3 уровня).
- Хранилище: через `this.save` (чужой метод, на сервере/в хранилище ответов).
- Кто вызывает: `ask` (1620); вне диапазона 20847.
- Натив: не найдено (только данные в `WatchPlaceRow.java`, комментарий про «dialog's manual pick» стр. 359).

### ask (строки 1600–1632)   [вложена в: watchMenu]
- Что делает: перед проигрыванием недоказанная серия сначала берёт ответы с сервера и списки других источников (до 4 секунд), размещается заново и только потом спрашивает. Back — ничего не играет.
- Шаги:
  1. `a = this.ctx(first.timeline)`; нет `a` или `a.element.watch_pending` ложно — `done()`.
  2. Если у `watch_q` есть `src` и нет `part` (собственные сезоны Kodik — по одной записи shikimori, сопоставляются из меню, а не спрашиваются на каждом тайтле) — `done()`.
  3. Если `this.waiting(a.element)` — `done()` (часть ждёт ответа arm: диалога нет).
  4. `list = [first].concat(playlist || [])`. `enabled` = имя текущего контроллера, а если это `loading` — `'content'` (Lampa.Loading не возвращает контроллер).
  5. Вложенная `go(cancel)` (1612), один раз (флаг `over`): `Lampa.Loading.stop()`, `Lampa.Controller.toggle(enabled)`; при `cancel === true` — выход; `rekey(list)`; если уже не pending — `done()`; иначе `dialog(a, enabled, ...)`, после ответа `rekey(list)` и `done()`.
  6. `Lampa.Loading.start(function(){ go(true) })` (Back по загрузке — отмена); `setTimeout(go, 4000)`; `this.sync(function(){ self.alt(a.card, go) })` (ответы сервера, потом чужие списки).
- Порог: 4000 мс.
- Сеть: через `this.sync` и `this.alt` (чужие методы).
- Экран: индикатор загрузки Lampa, затем меню (dialog).
- Кто вызывает: `playWithoutPreroll` (2155).
- Натив: условия «спрашивать ли» — `WatchPlaceRow.java`, `asks` (стр. ~113); окна и 4 секунд ожидания в нативе не нашёл.

---

# watchMix и сборка watch

### watchMix (строки 1636–1642)
- Копирует поля всех объектов из `parts` в один новый объект (блоки достают друг друга через `this`; тест может собрать блок только из нужного). Вызывается в 1643.

### Сборка watch (строки 1643–1645)
- `var watch = watchMix([watchIndex, watchProofs, watchRules, watchStores, watchTimeline, watchResume, watchMenu])`; `window.online_mod_watch = watch` (глобальная ссылка, доступна снаружи плагина).

---

# watch-misc

### qualityBadge (строки 1650–1659)
- Что делает: значок качества по самому высокому разрешению среди подписей: `4K`, `FHD`, `HD`, `SD` или `''`.
- Шаги: 1) для каждой подписи ищет все `(\d{3,4})p` (без учёта регистра) и берёт максимум числа; слово `4k` (границы слова) — 2160; 2) если `cap` задан — `best = min(best, cap)` (cap — потолок: самое высокое, что реально играет у источника; 0 — без потолка); 3) 0 → `''`; >=2160 → `4K`; >=1080 → `FHD`; >=720 → `HD`; иначе `SD`.
- Пометка в коде: заглушка источника `360p ~ 1080p` читается как FHD; если вводит в заблуждение, давать таким источникам `''`.
- Кто вызывает: вне диапазона 22580, 22599, 22658, 22776.
- Натив: `Where.java`, строки 29–39 (комментарий «qualityBadge»; те же пороги и значения).

### similarTitles (объект, строки 1661–1685)
Список похожих названий источника, выбранный пользователем, на карточку и источник (хранится на следующий поиск). Ключ хранилища `store: 'online_mod_similar'`.
- `of(card, balancer, level)` (1663) — читает `Lampa.Storage.get('online_mod_similar', '{}')[watch.id(card) + ':' + balancer + ':' + level]` или null. level: `'src'` — собственный список источника (is_similars) или `'find'` — поиск названия перед ним.
- `save(card, balancer, elem)` (1667) — если нет `elem` или это эпизод (`elem.episode`; карточка серии, у Naruto Based списка серий выбирается одно видео, а не тайтл) — ничего. Иначе копирует поля `elem` (кроме функций) и пишет под ключ `<id карточки>:<балансер>:` + (`src` если `elem.is_similars`, иначе `find`) в `online_mod_similar`.
- `clear(card, balancer)` (1676) — удаляет оба ключа (`:src`, `:find`) и пишет обратно.
- `key(e)` (1682) — идентификатор элемента: первое из `id`, `link`, `kp_id`, `kinopoisk_id`, `kinopoiskId`, `filmId`, `imdb_id`, иначе `title + '/' + (year || start_date)`; пусто для null.
- Кто вызывает: вне диапазона 20429–20459, 21936, 22096–22112, 22354–22361, 22839–22894 (grep по `similarTitles.`).
- Натив: `Similar.java` (методы `slot`, `key`, `saved`, `save`, `forget`, `has`, `match`, `merge`, `sub`); файл хранения «similar» — `ExtraScores.java` (стр. 51–57). Хранится в SharedPreferences «similar», не в `online_mod_similar`.

### urlParam (строки 1687–1694)
- Достаёт параметр из адреса плагина (`ultra?lampac=…&alloha=…`): регэксп `[?&]<key>=([^&#?]*)` на `src`, `decodeURIComponent`; при ошибке или отсутствии — `''`. Lampa может дописать свой query после него. Вызывают: вне диапазона 23938. Натив: не найдено.

---

# skip

### skipOf (строки 1699–1710)
- Что делает: сезон, серия и id аниме у элемента плейлиста (если балансер их знает: Kodik, Naruto Based). Нет `el` или `el.episode` — null.
- Результат: `{season: int(el.season) || 1, special: int(el.season) === 0, episode: int(el.episode), shikimori: el.shikimori || '', mal: el.malId || '', voice: el.kodik_voice || '', alloha: el.alloha_skips || ''}`.
- Кто вызывает: `hashOf` (1252) и во многих балансерах вне диапазона (5261, 5277, 7344, 7358, 8654, 8665, 11259, 11274, 13477, 13491, 14365, 14376, 15959, 15973, 16656, 16674, 17316, 17334, 18801, 18871, 18886) — кладут в `anime_skip`.
- Натив: `OnlineSkips.java`, record `Ids(shikimori, mal, voice)` и поле `ids` (стр. 22–25), «skipOf» в комментарии. Поля `special` и `alloha` отдельно не нашёл (Alloha: `Alloha.java:341`, `AllohaVoices.java:68`).

### animeSkip (объект, строки 1717–1899)
Тайминги опенинга/эндинга/пересказа для кнопки «Пропустить» в DDD (заголовок `X-DDD-Segments`). Аниме: адреса AniSkip для серии и её соседей (`{aniskip}`), DDD оставляет результаты, у которых длина видео совпала; Kodik добавляет тайминги YummyAnime собственной загрузки (`{segments}`). Alloha: только адрес `/skips` помощника (`{url}`), заменяет TheIntroDB. Обычные сериалы: адреса TheIntroDB/IntroDB (`{url}`).
Поля: `api: 'https://api.yani.tv'`, `cache: {}`, `pending: {}`.

### animeSkip.get (строки 1721–1742)   [вложена в: animeSkip]
- Что делает: GET к api.yani.tv с кэшем и склейкой одинаковых одновременных запросов; ok вызывается с `json.response`, fail — при ошибке/пустом.
- Шаги: 1) путь уже в `cache`: значение есть — `ok`, иначе (false) — `fail`; 2) путь в `pending` — добавляет пару `[ok, fail]` в очередь; 3) иначе создаёт очередь; вложенная `settle(response)` (1727): убирает очередь, пишет в кэш `response || false`, зовёт всех (ok если ответ, иначе fail); 4) `new Lampa.Reguest()`, `timeout(5000)`, `net.silent(this.api + path, json => settle(json && json.response), () => settle())`.
- Сеть: GET `https://api.yani.tv` + path; заголовки не задаёт; прокси нет; из ответа берёт `response`. Таймаут 5000 мс.
- Кто вызывает: `entry`, `prepare`; вне диапазона 1059, 1090 (grep по `animeSkip.`: 1059, 1090, 1327, 2161, 2173, 20923, 21943).
- Натив: `Yani.java` (`API = "https://api.yani.tv"`, заголовок `Lang: ru`) и `OnlineSkips.java:27` (`YANI`).

### animeSkip.isAnime (строки 1743–1749)
- true, если у `skip` есть `shikimori` или `mal`; иначе по карточке: среди `genres` жанр с `id == 16` и `original_language` из `ja`, `zh`, `ko`. Вызывают: `hashOf`, `prepare`, `install` (1327); вне диапазона 20923, 21943. Натив: `OnlineSkips.java`, `entry` (проверка `known || t.anime()`, SearchTitles).

### animeSkip.entry (строки 1752–1781)   [вложена в: animeSkip]
- Что делает: находит запись yani, в которой этот сезон: её называют Kodik/Naruto; иначе по Кинопоиск-id карточки, дальше номер сезона либо продолжает нумерацию записи, либо это n-я TV-часть франшизы. `call(entry, episode)` или `call(null)`.
- Шаги:
  1. `kp = card.kinopoisk_id || card.kp_id`; `query` = `shikimori_ids=<id>` или `mal_ids=<id>` или `kp_ids=<kp>`; пусто — `call(null)`.
  2. GET `/anime?limit=1&<query>`; нет `list[0]` — `call(null)`.
  3. Есть shikimori или mal или `skip.season <= 1` — `call(base, skip.episode)`.
  4. Иначе `before` = сумма `episode_count` сезонов карточки с `0 < season_number < skip.season`.
  5. GET `/anime/<base.anime_url>?need_videos=false`; `count = full.episodes.count || 0`. Если `before && count >= before + skip.episode` — `call(base, before + skip.episode)` (одна длинная запись, как Naruto Shippuden).
  6. Иначе из `full.viewing_order` берёт записи с `type.alias == 'tv'`, `part = tv[skip.season - 1]`; `call(part ? {anime_id: part.anime_id, remote_ids: {}} : null, skip.episode)` (у частей из viewing_order нет MAL id, AniSkip-адреса не будет).
  7. Любая ошибка — `call(null)`.
- Пометка в коде: «shortcut: одна длинная запись против записи на сезон угадывается по числу серий; неверно для странных разбивок TMDB».
- Сеть: два GET к api.yani.tv через `get` (см. выше); берёт `list[0]`, `full.episodes.count`, `full.viewing_order[].type.alias`, `.anime_id`.
- Кто вызывает: `prepare` (1884).
- Натив: `OnlineSkips.java`, метод `anime(...)` (стр. ~50–70, вызов из `entry`), `Yani.java`.

### animeSkip.kodikTimings (строки 1786–1811)   [вложена в: animeSkip]
- Что делает: тайминги YummyAnime для загрузки Kodik с озвучкой, выбранной в Lampa (чужого релиза не берёт — у каждого релиза своя нарезка). DDD при совпадении предпочитает их AniSkip.
- Шаги: 1) вложенная `norm(name)` (1787): нижний регистр, убирает префикс `озвучка|субтитры|subtitles|voice` + пробел, оставляет только `[a-zа-яё0-9]`; 2) `want = norm(voice)`; короче 3 символов — `[]`; 3) `kodik` = видео, у которых `String(v.number) === String(episode)`, `v.data.player` содержит `kodik` (без регистра) и `norm(v.data.dubbing).length >= 3`; 4) `upload` = сначала точное совпадение `norm(dubbing) === want` (чтобы «AniDUB» не взял «AniDUB Online»), потом одно имя внутри другого; 5) для `['op','opening']`, `['ed','ending']`: `t = upload.skips[<opening|ending>]`; `start = Number(t.time)`, `length = Number(t.length)`; если `start >= 0` и `length > 0` — `{type: op|ed, startTime: start, endTime: start + length}`.
- Кто вызывает: `prepare` (1889).
- Натив: не найдено как метод; `OnlineSkips.java` читает `{segments}` (комментарий в шапке файла: «only the YummyAnime timings of the Kodik upload ({segments}) are read here»), см. также `Yani.java`.

### animeSkip.aniskipUrls (строки 1815–1821)
- Для серий `episode`, `episode - 1`, `episode + 1` (только > 0) строит адреса `https://api.aniskip.com/v2/skip-times/<mal>/<e>?types[]=op&types[]=ed&types[]=mixed-op&types[]=mixed-ed&types[]=recap&episodeLength=0`. AniSkip нумерует серии как его авторы (у JoJo SBR опенинг 1-й серии лежит на 2-й), у каждого результата своя длина видео; DDD берёт серию и соседей и оставляет совпавшие по длине. Сам запрос в плагине не делает (только строит адреса для DDD и для `browserSkip`).
- Кто вызывает: `prepare` (1856, 1886).
- Натив: `OnlineSkips.java`, `aniskipUrls` (стр. 148–151, тот же адрес).

### animeSkip.seriesUrls (строки 1824–1831)
- Для обычных сериалов: адреса интро/пересказа/титров. Пусто `''`, если: карточка не сериал (нет `number_of_seasons`, `seasons`, и нет `name` без `title`), или `skip.special`, или `card.id` не из цифр, или `card.source` задан и это не `tmdb` и не `cub` (у ivi, okko и др. id не из TMDB).
- Адреса: `https://api.theintrodb.org/v4/media?tmdb_id=<id>&season=<s>&episode=<e>`; если `card.imdb_id` вида `tt\d+` — ещё `https://api.introdb.app/segments?imdb_id=<id>&season=…&episode=…`. Один адрес — строка, два — массив.
- Кто вызывает: `prepare` (1862).
- Натив: `OnlineSkips.java`, `series` (стр. 142–143, те же два адреса).

### animeSkip.prepare (строки 1834–1898)   [вложена в: animeSkip]
- Что делает: кладёт на элементы плейлиста `anime_segments`: `{aniskip: [адреса]}` для аниме с MAL id, плюс `segments` из подходящей загрузки Kodik; `{url}` для обычных сериалов. Не задерживает проигрывание дольше 4 секунд.
- Шаги:
  1. `withUrls = playlist.length <= 30 || !isExternalAndroidPlayer()` (в длинных сезонах на внешнем плеере адреса сериалов не шлются: MX, VLC могут пересылать неизвестные заголовки на видеосервер; пометка shortcut — перенести в один заголовок по id, который DDD раскрывает сам).
  2. Оборачивает `done`: для каждого элемента с `withUrls` и `item.anime_skip.alloha` — ставит `item.anime_segments.url = alloha_skips` (у Alloha только свои тайминги — файла, который играет; TheIntroDB отмечает чужой релиз), затем исходный `done`.
  3. `card = Lampa.Activity.active().movie`.
  4. По элементам с `anime_skip`: если `isAnime(card, skip)` — при `skip.mal && skip.episode` ставит `anime_segments = {aniskip: aniskipUrls(mal, episode)}`; если нет `anime_segments` или есть `skip.voice` — в очередь `items` на поиск YummyAnime; иначе (не аниме): `url = withUrls && seriesUrls(card, skip)`; есть — `anime_segments = {url}`.
  5. Нет `items` — `done()`.
  6. Вложенная `finish` (1867): один раз, `Lampa.Loading.stop()`, `done()`. `Lampa.Loading.start(...)` (Back по загрузке — отмена: `finished = true`, `Loading.stop()`, дальше не идёт); `setTimeout(finish, 4000)`.
  7. По каждому элементу очереди: `entry(card, skip, (anime, episode) => …)`: `mal = skip.mal || anime.remote_ids.myanimelist_id`; если нет `anime_segments` и есть mal и episode — ставит `{aniskip: …}`; нет `anime` или нет `skip.voice` — `settle`; иначе GET `/anime/<anime.anime_id>/videos` → `kodikTimings(videos, episode, skip.voice)`; если непусто — `anime_segments.segments = segments`; `settle` (счётчик `left`, при 0 — `finish`).
- Сеть: через `entry` и `get` запросы api.yani.tv (`/anime?...`, `/anime/<url>?need_videos=false`, `/anime/<id>/videos`); в самом `prepare` — нет.
- Экран: Lampa.Loading на время ожидания.
- Плеер: ставит `item.anime_segments` (`aniskip`, `segments`, `url`).
- Кто вызывает: `playWithoutPreroll` (2161, 2173).
- Натив: `OnlineSkips.java`, `entry` (стр. 31, ждёт `WAIT_MS = 4000`), `withoutUrls` (стр. 52, для плейлистов больше 30), `Alloha.java:341` / `AllohaVoices.java:68` (`{url}` Alloha).

---

# browserSkip (кнопка «Пропустить» собственного плеера Lampa, строки 1901–2090)

Lampa берёт сегменты только при старте, до того как известна длина видео, поэтому не может выбрать результаты AniSkip по длине так, как DDD. Здесь ждут видео и разбирают `anime_segments` элемента как DDD: тайминги самого релиза (Kodik), результаты AniSkip с `episodeLength`, совпавшей с видео (±1.5 с; серия первой, соседи только для недостающих типов), TheIntroDB для сериалов (IntroDB не шлёт CORS-заголовок). Метки идут на таймлайн Lampa; кнопка (или Enter при скрытой панели) прыгает на конец сегмента.
Поля: `cache: {}`; `names: {op: 'online_mod_skip_op', ed: 'online_mod_skip_ed', recap: 'online_mod_skip_recap'}` — «Пропустить опенинг», «Пропустить эндинг», «Пропустить пересказ».

### browserSkip.fetch (строки 1913–1925)
- Кэшированный GET JSON: адрес в `cache` — сразу `call(cache[url])`; иначе `new Lampa.Reguest()`, `timeout(5000)`, `silent(url, json => cache[url] = json || null; call(...), () => cache[url] = null; call(null))`. Сеть: GET по адресу как есть, без заголовков и прокси, таймаут 5000 мс. Вызывает `resolve`. Натив: не найдено (в нативе DDD сам ходит за адресами).

### browserSkip.aniskip (строки 1927–1935)
- Результаты AniSkip v2 для видео данной длины (секунды). По `json.results`: тип из таблицы `op→op`, `mixed-op→op`, `ed→ed`, `mixed-ed→ed`, `recap→recap` (по `r.skipType`); пропускает, если типа нет, нет `r.interval` или `|r.episodeLength - duration| > 1.5`; берёт, если `interval.endTime > interval.startTime`: `{type, start: interval.startTime, end: interval.endTime}`. Натив: не найдено.

### browserSkip.series (строки 1937–1947)
- TheIntroDB v4: `intro→op`, `recap→recap`, `credits→ed`, время в мс. `start = (s.start_ms || 0)/1000`; `end` = `end_ms/1000`, а при `end_ms == null`: для `ed` — `duration`, иначе 0 (до конца — только титры). Отбрасывает сегменты короче 5 с и титры, начинающиеся с 0 (заглушки). Натив: не найдено.

### browserSkip.add (строки 1950–1956)
- Добавляет `extra` к `list`, кроме тех, что пересекаются с уже оставленным сегментом больше чем на 5 с (`min(end) - max(start) > 5`). Натив: не найдено.

### browserSkip.resolve (строки 1957–1997)   [вложена в: browserSkip]
- Что делает: из `source` (`anime_segments`) и длины видео получает отсортированный список сегментов `{type, start, end}`.
- Шаги:
  1. `inline` = `source` (массив) или `source.segments`, переведённые `{type, start: startTime, end: endTime}`.
  2. `aniskip = source.aniskip || []`; `series` = первый из `source.url` (строка или массив), кроме адресов с `introdb.app`.
  3. `left = aniskip.length + (series ? 1 : 0)`. Вложенная `done` (1969): из ответов AniSkip по порядку адресов оставляет по каждому типу сегмент из первого ответа, где он есть (сосед той же длины только заполняет недостающий тип); `list = add(inline, matched)`; если series — `add(list, series(answers[aniskip.length], duration))`; `call(list)` по возрастанию `start`.
  4. Нет `left` — сразу `done`; иначе `fetch` каждого адреса (`answers[i] = aniskip(json, duration)`), `fetch(series)` (`answers[aniskip.length] = json`); по последнему — `done`.
- Сеть: GET адресов из `anime_segments` (AniSkip, TheIntroDB) через `fetch`.
- Кто вызывает: слушатель `loadeddata` в `install` (2056).
- Натив: не найдено.

### browserSkip.install (строки 1998–2087)   [вложена в: browserSkip]
- Что делает: один раз подвешивает кнопку «Пропустить», метки на полосе плеера Lampa и обработку Enter. Выходит, если уже `installed` или нет `Lampa.PlayerVideo.listener`.
- Шаги:
  1. Переменные: `item`, `segments`, `active`, `token`, `skipped`. Кнопка: `<div class="online-mod-skip selector">` с CSS: `position:absolute; right:3em; bottom:9em; z-index:50; padding:0.6em 1.2em; border-radius:0.3em; background:rgba(0,0,0,0.7); color:#fff; font-size:1.2em; display:none`.
  2. Вложенная `skip` (2011): без `active` — false; иначе `skipped = active; active = null; button.hide(); Lampa.PlayerVideo.to(end)` (to() ставит паузу и перематывает; следующий `timeupdate` может ещё показать время внутри сегмента, поэтому запоминается `skipped`); true. Клик по кнопке — `skip` (для мыши и касания).
  3. Вложенная `marks(duration)` (2023): в `.player-panel__timeline-segments` удаляет прежние `.online-mod-skip-mark`; без длины — выход; для каждого сегмента добавляет `<div class="player-panel__timeline-segment player-panel__timeline-segment--skip online-mod-skip-mark">` с `left = start/duration*100%`, `width = (end-start)/duration*100%` (границы зажаты в 0..duration).
  4. `Lampa.Player.listener 'start'`: `token++`, `item = data`, сброс сегментов/active/skipped, `button.hide()`. `'destroy'`: `token++`, сброс, `button.hide().detach()` (обработчик клика остаётся на следующее проигрывание).
  5. `Lampa.PlayerVideo.listener 'loadeddata'`: нужны `item.anime_segments` и `duration > 0`; `resolve(item.anime_segments, duration, list => …)`; ответ принимается, только если `token` тот же; `segments = list; marks(duration)`.
  6. `'timeupdate'` (`e.current`): ищет первый сегмент (кроме `skipped`) с `now >= start && now < end - 1`; если `skipped` и время вышло за его сегмент — `skipped = null`; если `next === active` — выход; `active = next`; нет — `button.hide()`; иначе, если кнопка не в DOM — `$('.player').append(button)`; `button.text(Lampa.Lang.translate(names[type] || names.op)).show()`.
  7. `window.addEventListener('keydown', ..., true)` (фаза перехвата): `enter` = `keyCode 13` или `23`; `panel` = `Lampa.PlayerPanel.visibleStatus()` или класс `panel--visible` у `.player-panel`; `player` = `Lampa.Controller.enabled().name == 'player'` (пульт у самого плеера, а не у меню дорожек/качества/плейлиста). Если не enter, или нет `active`, или кнопка не видна, или панель видна, или не `player` — ничего; иначе `skip()`, и при true — `preventDefault` и `stopImmediatePropagation`.
- Экран: кнопка в `.player`, метки на полосе времени; тексты: `online_mod_skip_op` «Пропустить опенинг», `online_mod_skip_ed` «Пропустить эндинг», `online_mod_skip_recap` «Пропустить пересказ».
- Кто вызывает: `playWithoutPreroll` (2172, только для плеера Lampa).
- Натив: в нативе нет (приложение играет через DDD; по словам «skip-mark», «Пропустить» не найдено, в `Playback.java:66` и `:194` — кнопка пропуска во внешнем DDD-форке с «intro, recap, credits» из воркера).

---

# attachSkipSegments, startPlayer, playWithoutPreroll

### attachSkipSegments (строки 2092–2105)
- Что делает: собирает заголовок `X-DDD-Segments` по индексам плейлиста так, как его получает DDD (`sanitizePlaylist` выбрасывает записи без `url`, поэтому индекс считается только по элементам с `url`).
- Шаги: 1) для каждого `item` с `url`: если есть `item.anime_segments` — `out[String(index)] = item.anime_segments`, `have = true`; `index++` (только для элементов с url); 2) если `have` — `setDddHeader(first, 'X-DDD-Segments', JSON.stringify(out))`.
- Плеер: заголовок `X-DDD-Segments` = JSON `{"<индекс>": {aniskip:[…], segments:[…], url: …}}`.
- Кто вызывает: `startPlayer` (2119).
- Натив: `DddExtras.java`, `headers(...)` (константа `SEGMENTS = "X-DDD-Segments"`, стр. 62; индексы по элементам, запись пропускается, если не JSON).

### startPlayer (строки 2108–2150)
- Что делает: запускает плеер Lampa с первым элементом и плейлистом, с заголовками DDD для внешнего Android-плеера.
- Шаги:
  1. Нет `first` — выход. `first.continue_play = true`. `attachExternalQualities(first)` (определена вне диапазона, стр. 160).
  2. Внешний Android-плеер (`isExternalAndroidPlayer()`) и есть `first.voiceoverPath` — `setDddHeader(first, 'X-DDD-Voiceover-Path', first.voiceoverPath)` (озвучки как отдельные потоки одного видео — Alloha: DDD спрашивает адрес элемента с этим путём, когда начинает играть элемент; один короткий заголовок на весь плейлист, потому что DDD, не знающий его, пересылает видеосерверу с каждым запросом).
  3. Внешний плеер — `attachSkipSegments(first, playlist && playlist.length ? playlist : [first])`.
  4. Внешний плеер и `playlist.length > 1`: `attachQualitySources(first, playlist)`, `attachResumeData(first, playlist)`, `first.playlist = sanitizePlaylist(first, playlist)`; для каждого элемента с непустым массивом `subtitles` — `item.subs = item.subtitles` (Lampa Android берёт субтитры элемента из его `subtitles`, а не из общего `subs`; без этого внешний плеер без субтитров). Иначе внешний плеер с одним элементом — `attachResumeData(first, [first])`.
  5. В try/catch: `Lampa.PlayerPlaylist.get()`; если массив — очищает (`length = 0`) и кладёт только `first`.
  6. `Lampa.Player.play(first)`; затем, если `playlist.length` и есть `Lampa.Player.playlist` — `Lampa.Player.playlist(playlist)`.
- Плеер: `first.continue_play = true`; заголовки `X-DDD-Voiceover-Path`, `X-DDD-Segments`, (через вызываемые) `X-DDD-Quality`, `X-DDD-Quality-Sources`, `X-DDD-Item-Keys`, `X-DDD-Positions`; `first.playlist`; `subs` из `subtitles`.
- Кто вызывает: `playWithoutPreroll` (2164, 2166, 2178).
- Натив: `DddExtras.java`, `headers(...)` (стр. 66–95: порядок заголовков как у startPlayer; `QUALITY`, `VOICEOVER`, `SEGMENTS`, `SOURCES`, `KEYS`, `POSITIONS`), `dropsOtherSubs` (стр. 99, из sanitizePlaylist); общий запуск — `Playback.java`.

### playWithoutPreroll (строки 2152–2180)
- Что делает: точка входа проигрывания из балансеров (вызывается из многих мест, строки 3379, 3381, 3831, 3833, 5296, 5298 и другие по grep). Сначала при необходимости спрашивает серию, потом готовит тайминги пропуска и запускает.
- Шаги:
  1. Нет `first` — выход.
  2. Если `asked` не задан — `watch.ask(first, playlist, () => playWithoutPreroll(first, playlist, true))` (серия, место которой в нумерации Lampa не доказано, решается или спрашивается один раз до того, как плеер возьмёт её таймлайн).
  3. Внешний Android-плеер: `list = playlist.length ? playlist : [first]`; `animeSkip.prepare(list, …)`; затем если `list.length > 1` — `resolveLazyPlaylist(list, resolved => startPlayer(first, resolved))` (вне диапазона, стр. 204), иначе `startPlayer(first, playlist)`. Выход.
  4. Плеер Lampa: `browserSkip.install()`; `animeSkip.prepare(playlist.length ? playlist : [first], …)`; в обратном вызове: если у `first` нет `anime_segments` и есть `playlist` — берёт `anime_segments` у элемента плейлиста с тем же `url` (Naruto Based играет копию `first` из плейлиста); `startPlayer(first, playlist)`.
- Экран: окно/загрузка из `watch.ask` и `animeSkip.prepare`.
- Натив: `Playback.java` (общий запуск; «ask» нет, `OnlineSkips.entry` вызывается вместо `prepare`, 4 с ожидания). Прямого метода с этим именем не нашёл.

---

# Что не понял или не дочитал

- Всё, что дальше строки 2190 (`startsWith`, `endsWith`, `episodeRanges`, `salt`, `decodeSecret`, и т. д.), — вне моего диапазона, не описывал.
- Методы чужих блоков (`watchIndex`, `watchProofs`, `watchRules`, `watchStores`: `place`, `map`, `counts`, `alt`, `arm`, `armOf`, `sync`, `save`, `answerKey`, `canon`, `byParts`, `splitOf`, `isSplit`, `stands`, `chain`, `runOn`, `absolute`, `tmdb`, `key`, `id`, `prefetch`, `refresh`) в моём диапазоне только вызываются; их содержание не читал, поэтому что именно они делают в сети, не пишу.
- `rekey` обращается к `this.refresh`, определение которого в моём диапазоне не нашёл (не понял, где задаётся).
- Для `view`, `install`, `ctx`, `rekey`, `recOf`, `resumeRec`, `kodikTimings`, `browserSkip.*`, `urlParam`, `title`, окон `dialog`/`ask` точного нативного соответствия не нашёл (искал grep-ом по характерным словам: `online_mod_resume`, `watch_pending`, `X-DDD-Segments`, `aniskip`, `theintrodb`, `api.yani.tv`, русским строкам меню). Вероятно, часть их работы в нативе вообще не нужна (другая модель таймлайна, DDD вместо плеера Lampa), но это моё предположение, не факт из кода.
- Точные номера строк натива для `Timeline.resume`, `OnlineSkips.anime`, `WatchPlaceRow` указаны по комментариям в этих файлах и по grep, целиком файлы не перечитывал.
- Строка 1498: адрес `https://edembey.github.io/lampa-torbox/diag/...` — диагностика, помеченная в коде как временная; в нативе аналога не нашёл.
