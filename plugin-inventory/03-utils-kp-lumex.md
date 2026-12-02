# Опись online_mod.js, строки 2190–3997: утилиты, Кинопоиск, Lumex, помощники HDrezka

Источник: `/Users/banan/Developer/lampa/plugin/online_mod.js`, строки 2190–3997 (прочитаны целиком). Значения ключей, паролей и закодированных массивов не переписаны: везде «ключ из кода».

## Оглавление

| Что | Строки |
|---|---|
| startsWith, endsWith | 2190–2198 |
| episodeRanges | 2200–2216 |
| myIp, currentFanserialsHost (переменные) | 2218–2219 |
| salt, decodeSecret | 2221–2261 |
| checkDebug, isDebug, isDebug2, isDebug3 | 2263–2287 |
| rezka2Host, rezka2Mirror, kinobaseMirror | 2289–2307 |
| set/getCurrentFanserialsHost, fanserialsHost, fancdnHost | 2309–2323 |
| filmixHost$1, filmixAppHost, filmixToken, filmixUserAgent, baseUserAgent, rezka2UserAgent | 2325–2358 |
| vcdnToken | 2360–2362 |
| setMyIp, getMyIp, checkMyIp$1 | 2364–2395 |
| proxy | 2397–2459 |
| parseURL, fixLink, fixLinkProtocol, proxyLink | 2461–2580 |
| randomWords, randomChars, randomHex, randomId, randomId2, randomCookie | 2582–2614 |
| checkAndroidVersion, helperServer | 2616–2635 |
| объект Utils | 2637–2672 |
| Кинопоиск: get, getComplite, getCompliteIf, getCache, setCache, getFromCache, clear, объект KP | 2674–2807 |
| lumex (балансер, Lumex) | 2809–3415 |
| lumex.initSettings, lumex.hideSettings | 3417–3465 |
| lumex2 (балансер, Lumex Ads) | 3467–3867 |
| rezkaPageIds, rezkaParts, rezkaCardIds, rezkaNear, rezkaIdMatches, переменная rezkaIds | 3869–3947 |
| rezkaBest, rezkaOffered, allohaBest, rezkaTitleMax, rezkaTitleSave | 3949–3995 |

Общее по нативу: в `app/src/local/lampanative` нет ни одного слова lumex/Lumex (grep по файлам), то есть оба балансера Lumex в натив не перенесены. В плагине оба помечены `disabled: true` (строки 19254–19271, массив Balancers) и в моём диапазоне не вызываются.

---

## Строковые помощники

### startsWith (2190–2192)
- Что делает: `true`, если строка начинается с подстроки (через `lastIndexOf(s, 0) === 0`).
- Кто вызывает: parseURL, fixLink, fixLinkProtocol и много кто дальше в файле.
- Натив: отдельной функции нет, в Java используется `startsWith` самого языка.

### endsWith (2194–2198)
- Что делает: `true`, если строка заканчивается подстрокой. Если подстрока длиннее строки — `false`.
- Кто вызывает: checkDebug, isDebug3, lumex.getStream (`.m3u8`).
- Натив: нет отдельной, `endsWith` языка.

### episodeRanges (2201–2216)
- Что делает: из массива номеров серий строит текст «1-5,7-10 эп.» для подписи рядом с озвучкой в фильтре.
- Шаги: 1) копия массива, сортировка по возрастанию; 2) идёт по номерам, склеивая подряд идущие (следующий <= текущий+1 продолжает диапазон); 3) диапазон из одного числа пишется как есть, иначе `от-до`; 4) через запятую, в конце ключ строки `online_mod_episodes_short` (русский текст « эп.», по смыслу; сам текст в этом диапазоне не виден); пустой массив даёт пустую строку.
- Экран: подпись голоса в фильтре.
- Кто вызывает: строки 4927, 15688, 16293, 17004.
- Натив: не найдено (grep по episodeRanges и «эп.» ничего не дал).

---

## Секреты и отладка

### salt (2221–2239)
- Что делает: считает короткий хеш строки и превращает его в 11 букв.
- Шаги: 1) хеш Java-стиля по кодам символов (`hash*31 + c`, сжатие `& hash`); 2) цикл `_i=0, j=29; j>=0; _i+=3, j-=3` (11 шагов): берёт 3 бита с позиции `_i` и 3 бита с позиции `j`, складывает `x = (a<<3) + b`; 3) букву выбирает: x<26 → 97+x, x<52 → 39+x, иначе x-4.
- Кто вызывает: decodeSecret (2246).
- Натив: `PluginKeys.java` (метод `decodeSecret`, строка ~110; там же свой salt).

### decodeSecret (2241–2261)
- Что делает: расшифровывает массив чисел XOR-ом с повторённым хешем пароля.
- Шаги: 1) пароль = второй аргумент или `Lampa.Storage.get('online_mod_secret_password','')`; 2) если нет входа или пароля — пустая строка; 3) `hash = salt('123456789' + пароль)`, повторяется до длины входа; 4) каждый байт входа XOR кода символа хеша.
- Хранилище: читает `online_mod_secret_password`.
- Кто вызывает: currentFanserialsHost, fanserialsHost, checkDebug, isDebug, isDebug2, isDebug3, vcdnToken, proxy, KP.get и другие (пароли и массивы: «ключ из кода»).
- Натив: `PluginKeys.java` (регулярки на `decodeSecret([...], atob('...'))` для rating.js и kodik, расчёт ключа на лету при запуске).

### checkDebug (2263–2270)
- Что делает: проверяет, что адрес страницы (`window.location.origin`) не оканчивается ни на один из зашитых хостов; возвращает `true`, если не оканчивается.
- Шаги: 1) origin; 2) список хостов — результат decodeSecret по зашитому массиву (пароль — сохранённый `online_mod_secret_password`), разрезается по `;`; 3) для каждого `res |= endsWith(origin, s)`; 4) возвращает `!res`.
- Кто вызывает: isDebug.
- Натив: нет (в приложении нет «адреса страницы»).

### isDebug (2272–2274)
- Что делает: `true`, если сохранённый пароль `online_mod_secret_password` расшифровывает короткий массив в слово `debug` и при этом checkDebug даёт `true`. То есть «режим отладки включён паролем и сайт не из списка».
- Кто вызывает: proxy, vcdnToken, 19250 (`disable_dbg`) и др.
- Натив: нет.

### isDebug2 (2276–2278)
- Что делает: `true`, если любой из двух зашитых массивов расшифровывается (сохранённым паролем) в `debug`.
- Кто вызывает: за пределами моего диапазона (не искал).
- Натив: нет.

### isDebug3 (2280–2287)
- Что делает: как checkDebug, но с другим массивом и другим паролем (пароль в коде зашит через atob, «ключ из кода»); `true`, если origin оканчивается на один из хостов списка.
- Кто вызывает: за пределами диапазона (не искал).
- Натив: нет.

---

## Хосты, зеркала, пользовательские агенты

### rezka2Host (2289–2291) — всегда `https://rezka.ag`.
Натив: `RezkaSite.java`, константа `SITE`.

### rezka2Mirror (2293–2299)
- Что делает: адрес зеркала HDrezka из настроек.
- Шаги: 1) читает `online_mod_rezka2_mirror`; 2) пусто или содержит `kvk.zone` — `https://rezka.ag`; 3) нет `://` — добавляет `https://`; 4) убирает конечный `/`.
- Хранилище: читает `online_mod_rezka2_mirror`.
- Кто вызывает: строки 4011, 5337, 5441, 5798.
- Натив: grep по `online_mod_rezka2_mirror` пусто; сайт один — `RezkaSite.SITE`.

### kinobaseMirror (2301–2307)
- Что делает: как rezka2Mirror, но по умолчанию `https://kinobase.org`, ключ `online_mod_kinobase_mirror`.
- Кто вызывает: строка 6301.
- Натив: не найдено.

### setCurrentFanserialsHost (2309–2311), getCurrentFanserialsHost (2313–2315) — запись/чтение переменной `currentFanserialsHost` (стартовое значение — decodeSecret по массиву, пароль «ключ из кода», строка 2219).

### fanserialsHost (2317–2319) — `currentFanserialsHost` или та же расшифровка (массив и пароль «ключ из кода»).
Натив: `FanSerialsRows.java` (комментарий про Utils.decodeSecret, строка 69).

### fancdnHost (2321–2323) — возвращает fanserialsHost(). Кто вызывает: строка 10247.

### filmixHost$1 (2325–2327) — `https://filmix.gg`. Натив: `FilmixRows.SITE`.
### filmixAppHost (2329–2331) — `http://filmixapp.cyou`. Натив: `FilmixRows.API` (`http://filmixapp.cyou/api/v2/`).

### filmixToken (2333–2335)
- Что делает: строка запроса `?user_dev_id=<dev_id>&user_dev_name=Xiaomi&user_dev_token=<token>&user_dev_vendor=Xiaomi&user_dev_os=14&user_dev_apk=2.2.0&app_lang=ru-rRU`.
- Натив: `FilmixRows.java` (строка ~44, то же начало).

### filmixUserAgent (2337–2339) — `okhttp/3.10.0`. Натив: `FilmixRows.APP_UA`.
### baseUserAgent (2341–2343) — Chrome 153 на Windows (Mozilla/5.0 … Chrome/153.0.0.0 Safari/537.36). Кто вызывает: lumex (2822).
### rezka2UserAgent (2350–2358)
- Что делает: User-Agent для HDrezka: из `online_mod_rezka2_user_agent`, иначе `okhttp/4.12.0`. Комментарий: Anubis HDrezka проверяет только браузерные UA, OkHttp проходит без проверки.
- Хранилище: читает `online_mod_rezka2_user_agent` (в try/catch).
- Кто вызывает: 4014, 5345, 5444, 5806.
- Натив: `Rezka.java`, константа `UA = "okhttp/4.12.0"` (настройку не читает).

### vcdnToken (2360–2362)
- Что делает: строка `api_token=` + токен. В режиме isDebug() — один зашитый массив, иначе другой (оба «ключ из кода», второй с паролем из кода).
- Кто вызывает: 20023, 20040.
- Натив: не найдено.

---

## Внешний IP

### setMyIp (2364–2366), getMyIp (2368–2370) — запись/чтение переменной `myIp`.
### checkMyIp$1 (2372–2395) (экспорт `Utils.checkMyIp`)
- Что делает: узнаёт внешний IP один раз за сессию.
- Шаги: 1) если IP уже есть — сразу onComplite; 2) `network.clear()`, timeout 10000; GET `https://api.ipify.org/?format=json`, из ответа поле `ip` → setMyIp; 3) при ошибке повтор через `proxy('ip') + 'jsonip'` (proxy('ip') = deno-прокси `https://cors.nb557.deno.net/`), поле `ip`; 4) при второй ошибке — просто onComplite без IP.
- Сеть: GET ipify (без заголовков, без прокси); запасной GET `https://cors.nb557.deno.net/jsonip`.
- Кто вызывает: компонентный `checkMyIp` (19593, 21716), используется в lumex2.search и других (22992, 23252, 23274, 23414).
- Натив: не найдено (grep ipify и jsonip в натив-каталоге пуст).

---

## proxy (2397–2459)

- Что делает: по имени источника возвращает префикс CORS-прокси (или `''` — идти напрямую).
- Шаги:
  1. `ip = getMyIp()`; `param_ip = 'ip<ip>/'`, если включена настройка `online_mod_proxy_find_ip` (иначе пусто).
  2. `proxy1` = `https://cors.nb557.workers.dev/` в нечётный час и `https://cors.fx666.workers.dev/` в чётный (`new Date().getHours() % 2`); `proxy2 = proxy1`; `proxy3 = https://cors.nb557.deno.net/`.
  3. Если isDebug(): `proxy_secret` = расшифровка зашитого массива (пароль — сохранённый, «ключ из кода»), `proxy_secret_ip = proxy_secret + (param_ip || 'ip/')`.
  4. Свой прокси: `online_mod_proxy_other === true` и `online_mod_proxy_other_url` → `proxy_other_url`. `user_proxyN = (proxy_other_url || proxyN) + param_ip`.
  5. Прямые имена (без проверки включения): `lumex_api` → user_proxy2; `filmix_site` → (свой прокси без адреса и есть proxy_secret_ip) ? proxy_secret_ip : user_proxy1; `filmix_abuse` → `''`; `zetflix` → `''`; `allohacdn` → proxy_secret; `cookie` → user_proxy1; `cookie2` → user_proxy2; `cookie3` → user_proxy3; `ip` → proxy3.
  6. `rezka2`, если `online_mod_proxy_rezka2 !== true` и не Android: сначала `window.online_mod_rezka_bridge` (мост Tampermonkey, `plugin/rezka-bridge.user.js`), затем `helperServer() + '/'`, если он задан.
  7. Если `Lampa.Storage.field('online_mod_proxy_' + name) === true`: iframe → user_proxy2; lumex → proxy_secret; rezka, rezka2 → user_proxy2; kinobase, collaps, cdnmovies → proxy_secret; filmix → как filmix_site; videodb → user_proxy2; fancdn, fancdn2, fanserials, fanserials_cdn → proxy_secret_ip; videoseed, vibix → proxy_secret; redheadsound → user_proxy2; cdnvideohub → proxy_secret; anilibria → user_proxy2; anilibria2 → user_proxy1; animelib → proxy_secret; kodik → user_proxy1; kinopub → user_proxy2.
  8. Иначе `''`.
- Хранилище: читает через `Lampa.Storage.field`: `online_mod_proxy_find_ip`, `online_mod_proxy_other`, `online_mod_proxy_other_url`, `online_mod_proxy_rezka2`, `online_mod_proxy_<имя>`; `window.online_mod_rezka_bridge`; `online_mod_alloha_server` через helperServer.
- Кто вызывает: компоненты (`component.proxy`), checkMyIp$1, lumex (2819) и все остальные балансеры.
- Натив: прокси-логики нет (приложению CORS не нужен). Помощник HDrezka — `Rezka.java` (UA, куки) и `HelperHttp.java` для /sub.vtt. Не гадаю дальше.

---

## Ссылки

### parseURL (2461–2509)
- Что делает: ручной разбор адреса на `href, protocol, host, origin, pathname, search, hash`.
- Шаги: 1) отрезает `#…` в hash; 2) отрезает `?…` в search; 3) если до первого `/` есть `:` — protocol (с двоеточием) и остаток; 4) если остаток начинается с `//` — host до следующего `/` (или до конца, pathname `/`), origin = protocol + `//` + host; 5) остальное — pathname.
- Кто вызывает: fixLink; прочие места файла (не искал).
- Натив: отдельной не найдено (в Java `java.net.URI`).

### fixLink (2511–2525)
- Что делает: превращает относительную ссылку в абсолютную относительно referrer.
- Шаги: пустая ссылка или нет referrer, либо в ссылке есть `://` — вернуть как есть; `//…` — протокол referrer; `/…` — origin referrer; `?…` — origin+pathname referrer; `#…` — origin+pathname+search; иначе директория referrer + ссылка.
- Кто вызывает: lumex.extractItems (3183), getStream (3288).
- Натив: `FanSerialsRows.java` (комментарий «Utils.fixLink», строка ~186).

### fixLinkProtocol (2527–2539)
- Что делает: `//host` → `http:` (если prefer_http) или `https:`; если prefer_http и replace_protocol — `https://` → `http://`; если не prefer_http и replace_protocol === 'full' — `http://` → `https://`.
- Кто вызывает: lumex.parseSubs (3268), lumex.getStream (3292).
- Натив: `CdnVideoHubRows.java` (комментарий, строка ~142).

### proxyLink (2541–2580)
- Что делает: оборачивает ссылку в адрес прокси. Без ссылки или без прокси — ссылка как есть.
- Шаги (proxy_enc по умолчанию `''`, enc по умолчанию `'enc'`):
  - `enc`: делит ссылку после первого `/` (учитывая `//`); возвращает `proxy + 'enc/' + encodeURIComponent(btoa(proxy_enc + часть1)) + '/' + часть2`.
  - `enc1`: делит по последнему `/`; `proxy + 'enc1/' + encodeURIComponent(btoa(proxy_enc + путь)) + '/' + имяфайла`.
  - `enc2` и `enc2t`: берёт имя файла из пути (до `?`, после последнего `/`), если расширение из списка php, asp, aspx, jsp, jspx, cgi, pl, py, rb, env, ini, conf, config, htaccess, htpasswd, git, yml, yaml, sql — заменяет на `.txt`; `proxy + 'enc2/' + encodeURIComponent(btoa(proxy_enc + вся ссылка)) + '/' + имя`; для `enc2t` в конце `?jacred.test`.
  - иначе `proxy + proxy_enc + link`.
- Кто вызывает: lumex (много раз), остальные балансеры.
- Натив: не нужна (нет прокси).

---

## Случайное

### randomWords (2582–2594) — склеивает `len` случайных элементов массива слов; пустой массив — пустая строка.
### randomChars (2596–2598) — randomWords по символам строки.
### randomHex (2600–2602) — hex-алфавит `0-9a-f`.
### randomId (2604–2606) — `0-9a-z` + extra.
### randomId2 (2608–2610) — `0-9a-zA-Z` + extra.
### randomCookie (2612–2614)
- Что делает: поддельная кука `cf_clearance=` + 43 случайных символа + `-` + текущее время в секундах + `-1.2.1.1-` + 299 случайных символов (алфавит с `_` и `.`). Строки собраны через atob.
- Кто вызывает: в моём диапазоне нет, в файле не искал.
- Натив: не найдено.

### checkAndroidVersion (2616–2629)
- Что делает: `true`, если есть `AndroidJS` и последний кусок `AndroidJS.appVersion()` (разбивка по `-`) как число >= needVersion; ошибки глотает.
- Кто вызывает: 4482, 4560, 4613, 5344, 5443, 5788, 9996, 19252 (с 339), 21045, 19252.
- Натив: не нужна (свой Android-плеер).

### helperServer (2632–2635)
- Что делает: адрес «Alloha-помощника» из настройки; пробелы по краям и конечные `/` убираются; без `http(s)://` добавляется `https://` (иначе запрос ушёл бы на хост Lampa).
- Хранилище: читает `online_mod_alloha_server`.
- Кто вызывает: proxy (2429), 5792, 16084, 16809, 22631.
- Натив: grep по `alloha_server` в натив-каталоге пуст; в нативе помощник реализован как свой HTTP-сервер `HelperHttp.java`, отдельный разбор настройки не найден.

---

## Объект Utils (2637–2672)
Собирает в один объект: decodeSecret, isDebug, isDebug2, isDebug3, rezka2Host, rezka2Mirror, kinobaseMirror, set/getCurrentFanserialsHost, fanserialsHost, fancdnHost, filmixHost (=filmixHost$1), filmixAppHost, filmixToken, filmixUserAgent, baseUserAgent, rezka2UserAgent, vcdnToken, setMyIp, getMyIp, checkMyIp (=checkMyIp$1), proxy, parseURL, fixLink, fixLinkProtocol, proxyLink, randomWords, randomChars, randomHex, randomId, randomId2, randomCookie, checkAndroidVersion, helperServer. Не вошли: salt, checkDebug, episodeRanges, startsWith, endsWith.

---

## Кинопоиск (неофициальный API) (2674–2807)

Переменные: `network$4` (общий Lampa.Reguest), `cache = {}`, счётчики `total_cnt`, `proxy_cnt`, `good_cnt`, `CACHE_SIZE = 100`, `CACHE_TIME = 1 час`.

### get (2683–2713)
- Что делает: GET к `https://kinopoiskapiunofficial.tech/<method>` с ключом, с переключением на свой CORS-прокси.
- Шаги: 1) `request = net || network$4` (net — свой запрос вызывающего: «По сериям» идут параллельно, общий очищается каждым экраном); 2) `use_proxy = total_cnt >= 10 && good_cnt > total_cnt/2`; если не прокси — `total_cnt++`; 3) timeout 15000; `request.silent(prox? kp_prox + url : url, …)`; прокси `https://cors.kp556.workers.dev/`; 4) успех — `oncomplite(json)`; 5) ошибка: `use_proxy = !use_proxy && (proxy_cnt < 10 || good_cnt > proxy_cnt/2)`; если use_proxy и статус 429, 451 или (0 и statusText не `timeout`) — `proxy_cnt++`, timeout 15000, повтор через kp_prox; успех повтора — `good_cnt++` и oncomplite; ошибка повтора — onerror; иначе onerror(a, c).
- Сеть: GET kinopoiskapiunofficial.tech/<method>; заголовок `X-API-KEY` («ключ из кода», в основном запросе один, в повторе через прокси другой); прокси cors.kp556.workers.dev только как повтор или после порога.
- Кто вызывает: getComplite, getCompliteIf, getFromCache; в файле KP.* вызывается на 19884.
- Натив: `KpRatings.java` (константа API `https://kinopoiskapiunofficial.tech/`; ключ берётся на лету через `PluginKeys.java`, в код не копируется; логики прокси нет).

### getComplite (2715–2719) — get; при ошибке `oncomplite(null)`.
### getCompliteIf (2721–2727) — если условие истинно, getComplite; иначе через 10 мс `oncomplite(null)`.

### getCache (2729–2743)
- Что делает: значение из кэша по ключу, если моложе часа. Если запись есть, но устарела — чистит все устаревшие записи; возвращает `null`.

### setCache (2745–2783)
- Что делает: кладёт `{timestamp, value}`; при размере >= 100 сначала удаляет устаревшие (старше часа), а если всё ещё >= 100 — удаляет все записи не новее медианы по времени.

### getFromCache (2785–2793)
- Что делает: если есть в кэше — через 10 мс `oncomplite(json, true)`, иначе get.

### clear (2795–2797) — `network$4.clear()`.
### Объект KP (2799–2807): get, getComplite, getCompliteIf, getCache, setCache, getFromCache, clear.

---

## Балансер Lumex (2809–3415) — `lumex(component, _object, config)`

Что это: источник онлайн-видео Lumex с сервера `p.lumex.space`/`api.lumex.space`. В списке Balancers стоит `disabled: true`, `imdb: true`, `kp: false`, `search: false` (19254–19262), упоминание в 20148 (`balanser == 'lumex' || 'lumex2'`). В нативе нет.

Переменные (2810–2862): network (Lampa.Reguest), extract {seasons, season_num, media}, prefer_http = `online_mod_prefer_http`, prefer_mp4 = `online_mod_prefer_mp4`, prox = `component.proxy('lumex')`, host = `https://p.lumex.space` (из atob), ref = host + '/', user_agent = baseUserAgent().
- headers (только Android): Origin, Referer, User-Agent, Sec-Fetch-Dest=empty, Sec-Fetch-Mode=cors, Sec-Fetch-Site=same-site; на не-Android `{}`.
- headers2 (Android): то же + `Cookie` и `x-csrf-token` (пустые, заполняются в success).
- prox_enc (если есть прокси): `param/Origin=…/param/Referer=…/param/User-Agent=…/param/Sec-Fetch-Dest=empty/param/Sec-Fetch-Mode=cors/param/Sec-Fetch-Site=same-site/` (значения encodeURIComponent).
- embed = `https://api.lumex.space/`; suffix = параметры `clientId`, `domain`, `url` (значения «ключ из кода»); no_prox = `.entouaedon.com/` (ссылки на этот хост идут без прокси); choice {season, voice, voice_name, voice_id}.

### lumex_search (2864–2915) [вложена в: lumex]
- Что делает: запрос поиска с разбором кук.
- Шаги: 1) error_check: статус 404 или (0 и не timeout) → `callback('')`, иначе `error(network.errorDecode(a, c))`; 2) returnHeaders=true; при прокси к prox_enc добавляется `cookie_plus/param/Cookie=/` и returnHeaders=false; 3) success_check: если ответ имеет `headers` и `body`, из заголовка `set-cookie` собирает куки `имя=значение` (значение `deleted` удаляет), склеивает через `; `; тело — строка → `Lampa.Arrays.decodeJson`, иначе как есть; 4) `callback(json, cookie)`; 5) `network.clear()`, timeout 20000, `network.native(component.proxyLink(api, prox, prox_enc_cookie, 'enc2t'), …, {headers, returnHeaders})`.
- Сеть: GET по `api` (embed + `content?...`), заголовки как headers, прокси `lumex` по настройке `online_mod_proxy_lumex`.

#### error_check, success_check (внутри lumex_search) — описаны выше.

### this.search (2923–2951) [вложена в: lumex]
- Шаги: 1) `select_title = object.search || object.movie.title`; 2) `src = embed + 'content'`; 3) если в data[0] есть content_type и id — found=true, `contentType` (подчёркивания → дефисы) и `contentId`; иначе `contentType=short` и `kpId=` (если число) или `imdbId=` из kinopoisk_id; 4) добавляет suffix; 5) lumex_search: есть json — success; нет, и не found, и нет уточнения, и есть `movie.imdb_id`, отличный от kinopoisk_id — второй запрос `contentType=short&imdbId=<imdb_id>`; иначе `component.emptyForQuery(select_title)`; при ошибке `component.empty`.
- Кто вызывает: компонент (в моём диапазоне не вызывается).

### this.extendChoice (2953–2955) — вливает сохранённый выбор в choice (`Lampa.Arrays.extend(choice, saved, true)`).
### this.reset (2961–2972) — обнуляет choice, filter(), append(filtred()), `component.saveChoice(choice)`.
### this.filter (2981–2993) — записывает `choice[a.stype] = b.index`; для voice ещё voice_name и voice_id (из voice_info); сброс, filter, append, saveChoice.
### this.destroy (2999–3002) — `network.clear()`, `extract = null`.

### success (3004–3049) [вложена в: lumex]
- Шаги: 1) `component.loading(false)`; 2) если в ответе `player.media` непустой: `prox_enc2 = prox_enc` + при прокси `param/Cookie=<cookie>/` и `param/x-csrf-token=<json.meta>/`; на Android `headers2.Cookie`, `headers2['x-csrf-token']`; 3) для каждого media: с `episodes` — считает сезон, непустой кладёт в seasons, номер сезона `season_id` или порядковый; с `media` и `episode_id` и ещё не было сезонов — один сезон 1, название «`online_mod_season` 1», эпизоды = весь `player.media`; 4) extract = {seasons, season_num, media}; filter(); append(filtred()); иначе `component.emptyForQuery(select_title)`.

### filter (3055–3109) [вложена в: lumex]
- Шаги: 1) filter_items.season — «`torrent_serial_season` <номер>» («Сезон N» по ключу Lampa), season_num, voice, voice_info; 2) сбрасывает choice.season в 0, если нет такого; 3) для выбранного сезона собирает уникальные озвучки по `translation_id` и `translation_name` из `episode.media`; 4) сбрасывает voice в 0, если нет; 5) по сохранённым `voice_id`/`voice_name` находит индекс озвучки (сначала по id, потом по имени); 6) `component.filter(filter_items, choice)`.

### filtred (3116–3160) [вложена в: lumex]
- Что делает: список элементов для показа.
- Сериал: для выбранных сезона и озвучки по эпизодам, где `translation_id` совпал: `{title: component.formatEpisodeTitle(сезон, серия), quality: max_quality+'p' или '360p ~ 1080p', info: ' / ' + озвучка, season, episode (порядковый), media}`; номер серии `episode_id` или порядковый.
- Фильм: по каждой озвучке `{title: translation_name, quality, info:'', media}`.

### extractItems (3168–3202) [вложена в: lumex]
- Что делает: из M3U-текста делает список потоков.
- Шаги: 1) пустой текст → `[]`; 2) `component.parseM3U`; 3) при prefer_mp4 убирает хвост `.mp4:hls:manifest.m3u8` → `.mp4`; 4) quality = height; если в ссылке есть число `\b(\d\d\d+)\.` и оно больше height и <= 4320 — берёт его; 5) `component.fixLink(link, url)`; прокси не применяется к ссылкам на `.entouaedon.com/`; 6) `{label: quality+'p' или '360p ~ 1080p', quality, file: component.proxyLink(link, link_prox, prox_enc)}`; 7) сортировка по quality, затем label по убыванию; любая ошибка — `[]`.

### parseStream (3209–3227) [вложена в: lumex]
- Берёт items; первый — основной файл, `quality[label]=file` для остальных; если файл есть — `element.stream`, `element.qualitys`, `call(element)`; иначе `error()`.

### getStreamM3U (3234–3257) [вложена в: lumex]
- Шаги: 1) убирает `.mp4:hls:manifest`; 2) `hls_file` = имя вида `/NNN….m3u8` → `/hls….m3u8`; 3) timeout 5000, `network.native` к hls_file (через прокси кроме no_prox), dataType text; 4) при успехе parseStream; при ошибке, если file != hls_file — тот же запрос к file; иначе error().

### parseSubs (3259–3278) [вложена в: lumex]
- Из `tracks` берёт только `kind === 'captions'`; из `src` первую ссылку до ` or `; fixLinkProtocol; прокси кроме no_prox; `{label, url}`; пустые убирает; нет — `false`.

### getStream (3285–3312) [вложена в: lumex]
- Шаги: 1) есть `element.stream` — сразу call; 2) нет `media.playlist` — error; 3) `url = component.fixLink(playlist, embed)`; timeout 10000; `network.native(component.proxyLink(url, prox, prox_enc2, 'enc2t'), …, {}, {headers: headers2})`; 4) из ответа `url` (fixLinkProtocol); если пусто — error; 5) `element.subtitles = parseSubs(media.tracks)`; 6) если url оканчивается на `.m3u8` — getStreamM3U; иначе `element.stream` = ссылка через прокси (кроме no_prox), `qualitys=false`.
- Сеть: GET по playlist, заголовки headers2 (Origin, Referer, User-Agent, Sec-Fetch-*, Cookie, x-csrf-token — только Android).

### append (3319–3414) [вложена в: lumex]
- Что делает: рисует список карточек-серий.
- Шаги: 1) `component.reset()`, `viewed = Lampa.Storage.cache('online_view', 5000, [])`; 2) `last_episode = component.getLastEpisode(items)`; 3) для каждого элемента: для сериала `translate_episode_end`, `translate_voice`; hash по сезону/серии/original_title (для сезона >10 между ними `:`); `view = component.watchView`; шаблон `online_mod`; hash_file ещё с озвучкой; `item.append(Lampa.Timeline.render(view))`, `Timeline.details`, если есть, в `.online__quality`; звезда «просмотрено» (`icon_star`), если hash_file в `viewed`.
- Экран / кнопки: `hover:enter` (OK): если `element.loading` — выйти; `Lampa.Favorite.add('history', object.movie, 100)`; getStream; успех — объект `first` {url: `component.getDefaultQuality(qualitys, stream)`, quality: `component.renameQualityMap`, subtitles, timeline, title: сериал — название серии, фильм — `select_title` или `select_title / название`}; сериал при `Lampa.Platform.version` — playlist из всех items (текущий = first, остальные — ячейки с `url: function(call)`, которая лениво берёт поток); иначе `[first]`; `playWithoutPreroll(first, playlist)`; затем отметка просмотра (`viewed.push(hash_file)`, звезда, `Lampa.Storage.set('online_view', viewed)`); ошибка — `Lampa.Noty` «`online_mod_nolink`».
- Контекстное меню: `component.contextmenu({item, view, viewed, hash_file, element, file(call)})`, файл = {file: stream, quality: qualitys} либо Noty `online_mod_nolink`.
- Плеер: url, quality (карта), subtitles, timeline, title, playlist (ячейки с отложенным url).
- Хранилище: читает/пишет `online_view`.
- Затем `component.append(item)` для каждого, в конце `component.start(true)`.
- Вложенные безымянные обработчики: `hover:enter` (3341), `cell.url` (3362), `file` (3401) — описаны выше.

### lumex.initSettings (3417–3461) и вложенный onChange (3438)
- Что делает: добавляет в настройки раздел Lumex. Если компонент `online_mod_lumex` уже есть — выход.
- Шаги: 1) компонент `online_mod_lumex` с иконкой `#sprite-settings`, имя «Lumex»; 2) кнопка в `online_mod` (`online_mod_lumex_settings`) — по onChange `Lampa.Settings.create('online_mod_lumex', {onBack → create('online_mod')})`; 3) переключатель `online_mod_proxy_lumex` (по умолчанию false), подпись `online_mod_proxy_balanser` + ` Lumex`.
- Хранилище: `online_mod_proxy_lumex`.
- Натив: не найдено (в нативе настроек Lumex нет).

### lumex.hideSettings (3463–3465) — скрывает `[data-component="online_mod_lumex"]` в теле настроек.

---

## Балансер Lumex (Ads) (3467–3867) — `lumex2(component, _object, config)`

Что это: тот же Lumex, но через сервер `https://api.lampa.stream/lumex/` (из atob), который сам возвращает плейлист с рекламой (vast_url, vast_msg). `disabled: true`. В нативе нет.

Переменные (3468–3481): embed (выше); `api_suffix = '/' + encodeURIComponent(btoa(window.location.href))`; `cub_id = encodeURIComponent(btoa(account.email || 'none'))` (читает `Lampa.Storage.get('account')`); extract=[], is_playlist, filter_items, choice {season, voice, voice_name}.

### lumex_api (3483–3497) [вложена в: lumex2]
- error_check: статус 404, 500 или (0 и не timeout) → `callback('')`; иначе `error(network.errorDecode(a, c))`. success_check → `callback(json)`. `network.clear()`, timeout 20000, `network.native(api, …)` без прокси и без заголовков.

### this.search (3505–3543) [вложена в: lumex2]
- Шаги: 1) `src = embed + 'sId/<movie.id>/mod/'`; 2) если data[0] с content_type и id: `<kp_id или null>/<imdb_id или null>`; иначе kp_id = kinopoisk_id если число, imdb_id = (число? `!clarification && movie.imdb_id` : kinopoisk_id) или `null`; 3) original_title (без уточнения: original_title или original_name), `search_date` (из `object.search_date` или дат релиза), год = первые 4 цифры; 4) `component.checkMyIp`: нет IP — `error()`; 5) api = `src/<cub_id><api_suffix>` + параметры `ip`, `search`, `original_title`, `year`; 6) lumex_api: есть json — success; иначе `component.emptyForQuery(select_title)`.
- Сеть: GET api.lampa.stream/lumex/sId/…; в адресе: id карточки, kp_id, imdb_id, base64 почты аккаунта и base64 адреса страницы; параметры ip, search, original_title, year.

### this.extendChoice (3545–3547), this.reset (3553–3563), this.filter (3572–3579), this.destroy (3585–3588) — как в lumex, но choice без voice_id.

### success (3590–3643) [вложена в: lumex2]
- Шаги: 1) `loading(false)`; 2) ответ имеет `folder` с ключами: если `folder.forEach` (массив) — фильм, `extract = folder`, `is_playlist=false`; 3) иначе сериал: для каждой озвучки (ключ) и каждого сезона (ключ) с массивом эпизодов — находит/создаёт сезон `{season_id, title: «torrent_serial_season» + id, voices: []}` и добавляет `{title: озвучка, episodes}`; сортирует сезоны по season_id; 4) filter, append(filtred()); иначе emptyForQuery.

### filter (3649–3678) [вложена в: lumex2]
- Сезоны — заголовки сезонов (только для сериала); озвучки — заголовки voices выбранного сезона; сброс индексов, поиск по voice_name; `component.filter`.

### filtred (3685–3728) [вложена в: lumex2]
- Сериал: для выбранного сезона/озвучки элементы `{title: formatEpisodeTitle(episode.season, episode.episode), quality: episode.quality или '360p ~ 1080p', info: ' / ' + озвучка, season: строка, episode, media, subtitles: parseSubs, vast_url, vast_msg}`. Фильм: каждый с `url` — `{title: voice.title или select_title, quality, info:'', media, subtitles, vast_url, vast_msg}`.

### parseSubs (3730–3741) [вложена в: lumex2] — `{label, url}` из массива, пустые url убирает; нет — `false`.

### getStream (3748–3760) [вложена в: lumex2]
- Шаги: есть `element.stream` — call; нет `media.url` или IP — error; `api = media.url + '/' + encodeURIComponent(ip) + api_suffix`; lumex_api; из ответа `url` → `element.stream`, `qualitys` (или false); иначе error.

### append (3767–3866) [вложена в: lumex2]
- То же самое, что в lumex.append (карточки, звёзды, Timeline, Favorite history, playlist, contextmenu, Noty `online_mod_nolink`), но в объект плеера добавлены `vast_url` и `vast_msg` (и у ячеек плейлиста тоже). Поток берётся из getStream lumex2.
- Плеер: url, quality, subtitles, vast_url, vast_msg, timeline, title.

---

## Помощники HDrezka и Alloha

### rezkaPageIds (3870–3886)
- Что делает: IMDb и Кинопоиск id страницы HDrezka. Ссылки рейтингов идут через `/help/<base64 адреса в URL-кодировке>/`.
- Шаги: 1) регулярка `/help/(…)/?"|'` (ленивая, чтобы конечный слэш не попал в base64); 2) для каждой: `decodeURIComponent(atob(decodeURIComponent(группа)))`; ошибки глотает; 3) `imdb.com/title/(tt\d+)` → imdb; `kinopoisk.ru/film/(\d+)` → kp; 4) возвращает `{imdb, kp}` (последний найденный).
- Кто вызывает: 4469, 4501, 4545.
- Натив: `RezkaSite.pageIds` (RezkaSite.java ~371, то же).

### rezkaParts (3888–3906)
- Что делает: список «Смотреть все части» HDrezka, от старой к новой: `[{num, title, link, current, rating}]`.
- Шаги: регулярка по блокам `b-post__partcontent_item` (необязательный `current`, `data-url`), `td num`, `td title` (с `<a>` или без), рейтинг из `td rating`; название чистится от `&amp; &quot; &#39; &lt; &gt;` и краёв; `link = data-url` или `''` (открытая страница); сортировка по num.
- Кто вызывает: 4472, 4500.
- Натив: не нашёл одноимённого метода; части обсуждаются в `Rezka.java` (комментарий про части аниме, строки 440, 467). Разбор блока «части» по этой же регулярке не искал.

### rezkaCardIds (3908–3915)
- Что делает: id карточки. imdb = `movie.imdb_id` или `external_ids.imdb_id` или kinopoisk_id, если он похож на `tt\d+`; kp = kinopoisk_id (число) или `movie.kinopoisk_id` или `external_ids.kinopoisk_id`, как строка.
- Кто вызывает: 4314, 4450.
- Натив: не найдено одноимённой (карточные id — в `Rezka.java`, не искал построчно).

### rezkaNear (3917–3928)
- Что делает: из результатов поиска оставляет те, у кого год отличается от года карточки не более чем на 1, ближайшие первыми; год без значения у карточки — `[]`; у результата без года расстояние 9 (отсекается).
- Кто вызывает: 4328.
- Натив: `RezkaSite.near` (RezkaSite.java ~359).

### rezkaIdMatches (3931–3944)
- Что делает: последовательно опрашивает страницы списка и собирает те, чьи id совпали с картой.
- Шаги: `alive()` ложно — молча остановиться; список кончился — `done(matches)`; иначе `ids(card, got)`; совпало, если `imdb` непуст и равен, или `kp` непуст и равен; затем следующая.
- Кто вызывает: 4458.
- Натив: `RezkaSite.sameIds` (RezkaSite.java ~392).

### rezkaIds (3947) — объект-кэш на сессию: ссылка страницы → её id.

### rezkaBest (3951–3955)
- Что делает: лучшее разрешение, которое играет аккаунт, по оставшимся после удаления Premium-заглушек качествам.
- Шаги: 2160, если есть quality >= 2160; иначе 1080, если есть > 1080 или в метке `ultra`; иначе 720; если итог 720 и `items.length >= offered` (ничего не отброшено) — `0` (ничего об аккаунте не говорит).
- Кто вызывает: 4985.
- Натив: `RezkaSite.accountBest` (RezkaSite.java ~189; проверяет 4K/2160, ultra/2K/1440).

### rezkaOffered (3958–3966)
- Что делает: лучшее разрешение, которое предлагает фильм (включая заглушки), по меткам HDrezka одного потока: 4K → 2160, 2K → 1440, иначе число; метки очищаются от тегов; 0 — ничего.
- Кто вызывает: 4986.
- Натив: возможно внутри `RezkaSite` (параметр `offered` у accountBest); отдельной функции не нашёл.

### allohaBest (3969–3977)
- Что делает: лучшее разрешение из ответа `/qualities` помощника (ключи вида `1080p`); 2160 и 1440 берутся только при `uhd`; не объект — 0.
- Кто вызывает: 22621.
- Натив: не найдено (grep allohaBest пуст).

### rezkaTitleMax (3980–3983)
- Что делает: читает `online_mod_rezka2_titles`, возвращает число по ключу `'t' + film_id` или 0.
- Хранилище: читает `online_mod_rezka2_titles`.
- Кто вызывает: rezkaTitleSave (3987), 4431, 5192.
- Натив: не найдено.

### rezkaTitleSave (3986–3995)
- Что делает: запоминает лучшее предлагаемое разрешение для фильма между сессиями, держит последние 300.
- Шаги: выход, если нет film_id, best не положительный или уже сохранено то же; читает объект; удаляет старый ключ и ставит заново (чтобы стал самым новым, ключи с буквой `t`, иначе числовые ключи шли бы по значению); пока ключей > 300 — удаляет самый старый; `Lampa.Storage.set('online_mod_rezka2_titles', all)`.
- Хранилище: пишет `online_mod_rezka2_titles`.
- Кто вызывает: 4986.
- Натив: не найдено.

---

## Что не понял или не дочитал

- Диапазон 2190–3997 прочитан целиком, пропусков нет.
- Не раскрывал расшифровку закодированных массивов и паролей (по правилам), поэтому не знаю, какие именно хосты в checkDebug/isDebug3 и какое слово проходит как «пароль»; про их смысл написано только то, что видно по коду.
- Сам русский текст ключей локализации (`online_mod_episodes_short`, `online_mod_season`, `online_mod_nolink`, `online_mod_proxy_balanser`) в моём диапазоне не определён; «эп.» взято из комментария в коде (строка 2200) и из логики.
- Кто вызывает isDebug2 и isDebug3, randomCookie, kinobaseMirror-подробности и места использования parseURL — не искал (вне диапазона), указал только то, что видно.
- Натив: для rezkaParts, rezkaCardIds, rezkaOffered, rezkaTitleMax/Save, allohaBest, helperServer, checkMyIp не нашёл соответствий grep-ом по имени; не утверждаю, что функции отсутствуют, только что grep по этим словам пуст. Для Lumex и Lumex2 слов lumex в нативе нет совсем.
- Точный счёт «функций»: см. итоговое сообщение.
