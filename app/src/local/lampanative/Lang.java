package local.lampanative;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The interface language, as Lampa keeps it: Storage 'language' (core/lang.js), picked in Settings → Interface →
 * Interface language (services/settings.js, interaction/lang.js) and applied by starting the app again. The app's texts
 * are written in English; in Russian each is shown as the reference's own ru string for it: Lampa's src/lang/ru.js and
 * the plugins' Lang.add / {ru, en} strings (online_mod.js ~21171, torbox-lampa-plugin.js ~4396, snow.js, garland.js).
 * Each row below names the key it comes from. A text the reference has no string for gets the app's own Russian,
 * marked // app (the owner, 2026-12-08: every button and description in Russian). Ukrainian and Belarusian (the owner's
 * ask, 2026-12-24) are LangUk and LangBe, the same rows; a text missing there is shown in Russian, as Lampa's translate does.
 */
final class Lang {
    // meta.js languages, in its order; only those whose strings the app carries
    static final Map<String, String> CODES = new LinkedHashMap<>();
    private static final Map<String, String[]> CHOICE = new HashMap<>(); // lang_choice_title, lang_choice_subtitle
    static {
        CODES.put("ru", "Русский");
        CODES.put("en", "English");
        CODES.put("uk", "Українська");
        CODES.put("be", "Беларуская");
        CHOICE.put("ru", new String[] {"Добро пожаловать", "Выберите свой язык"});
        CHOICE.put("en", new String[] {"Welcome", "Choose your language"});
        CHOICE.put("uk", new String[] {"Ласкаво просимо", "Виберіть мову"});
        CHOICE.put("be", new String[] {"Сардэчна запрашаем", "Выберыце сваю мову"});
    }

    // the app's default stays English (as it was); Lampa's own is 'ru'
    static String code = "en";

    static boolean en() {
        return !CODES.containsKey(code) || "en".equals(code);
    }

    static boolean ru() {
        return "ru".equals(code);
    }

    // "2h 6m" with Lampa's time_h and time_m: "2 ч. 6 м.", in Ukrainian and Belarusian "2 г. 6 х."
    static String duration(String t) {
        return en() ? t : t.replace("h", ru() ? " ч." : " г.").replace("m", ru() ? " м." : " х.");
    }

    // dates in the interface language (Lampa's month_N / month_N_e strings)
    static java.util.Locale locale() {
        return en() ? java.util.Locale.ENGLISH : java.util.Locale.forLanguageTag(code);
    }

    static String title(String c) {
        return CHOICE.getOrDefault(c, CHOICE.get("en"))[0];
    }

    static String subtitle(String c) {
        return CHOICE.getOrDefault(c, CHOICE.get("en"))[1];
    }

    /**
     * The text in the chosen language. Marks around the words (▶, a trailing ": ", "…") stay where they are, so
     * "▶  Watch" and "Rating: " are found by their words.
     */
    static String t(String s) {
        if (en() || s == null || s.isEmpty()) return s;
        String r = find(s);
        if (r != null) return r;
        int a = 0, b = s.length();
        while (a < b && !Character.isLetter(s.charAt(a))) a++;
        while (b > a && " :·,.…".indexOf(s.charAt(b - 1)) >= 0) b--;
        if (a == b || (a == 0 && b == s.length())) return s;
        r = find(s.substring(a, b));
        return r == null ? s : s.substring(0, a) + r + s.substring(b);
    }

    private static String find(String s) {
        String r = switch (code) {
            case "uk" -> LangUk.TEXT.get(s);
            case "be" -> LangBe.TEXT.get(s);
            default -> null;
        };
        if (r == null) r = RU.get(s);
        return r == null ? names.getOrDefault(code, Map.of()).get(s) : r;
    }

    // The words a plugin of rows brings for the names it adds, by language; the app's own words stand before them.
    static volatile Map<String, Map<String, String>> names = Map.of();

    /** A template with {name} places (the plugin's .replace('{x}', ok)); kv: name, value, name, value… */
    static String f(String template, String... kv) {
        String s = t(template);
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace("{" + kv[i] + "}", kv[i + 1]);
        return s;
    }

    static final Map<String, String> RU = new HashMap<>();
    static {
        String[] rows = {
        "Account", "Аккаунт", // lampa settings_cub_account
        "Playlist size", "Максимальное количество для плейлиста", // app
        "How many episodes of the season go to the player around the one you pressed, as many before it as after.", "Сколько серий сезона уходит в плеер вокруг нажатой: поровну до и после.", // app
        "Unlimited", "Неограничено", // app
        "Action", "Боевик", // lampa filter_genre_ac
        "Action & Adventure", "Боевик и Приключения", // lampa filter_genre_aa
        "actions and order", "действия и порядок", // online_mod online_mod_variants_hint_hold
        "Actors", "Актеры", // lampa title_actors
        "Add a TOKEN to connect a subscription", "Добавьте ТОКЕН для подключения подписки", // online_mod online_mod_filmix_param_add_descr
        "Add Device to Filmix", "Добавить устройство на Filmix", // online_mod online_mod_filmix_param_add_device
        "Add movies and TV shows you like to favorites to quickly find them in this section", "Добавляйте в избранное понравившиеся фильмы и сериалы, чтобы быстро находить их в этом разделе", // lampa empty_bookmark_text
        "Add TOKEN from Filmix", "Добавить ТОКЕН от Filmix", // online_mod online_mod_filmix_param_add_title
        "Added", "Добавлено", // lampa settings_added
        "Adventures", "Приключения", // lampa filter_genre_ad
        "Affects performance and visuals. On TV/Tizen, use Auto/Low", "Влияет на нагрузку и красоту. На TV/Tizen лучше Авто/Низкое", // garland quality_desc
        "Afrikaans", "Африкаанс", // lampa filter_lang_af
        "Albanian", "Албанский", // lampa filter_lang_sq
        "All", "Все", // lampa watch_history_all
        "All sources", "Все источники", // online_mod online_mod_all_sources
        "Animated series", "Мультсериалы", // lampa menu_multtv
        "Anime", "Аниме", // lampa menu_anime
        "Any", "Любое", // lampa torrent_parser_any_one
        "Arabic", "Арабский", // lampa filter_lang_ar
        "Armenian", "Армянский", // lampa filter_lang_hy
        "Audio", "Аудио", // lampa playback_info_audio
        "Audio codec", "Аудио кодек", // torbox-lampa-plugin torbox_filter_audio_codec
        "Audio language", "Язык аудио", // torbox-lampa-plugin torbox_filter_audio_lang
        "Authorization", "Авторизация", // lampa settings_cub_signin
        "Authorization failed", "Авторизация не удалась", // lampa network_401
        "Auto", "Авто", // lampa settings_param_subtitles_ass_mode_auto
        "Auto (recommended)", "Авто (рекомендовано)", // garland mode_auto
        "Auto: on TV/Tizen/mobile uses Canvas", "Авто: на TV/Tizen/мобиле выбирает Canvas", // garland mode_desc
        "Azerbaijani", "Азербайджанский", // lampa filter_lang_az
        "Bad", "Плохо", // lampa reactions_shit
        "Balancer", "Балансер", // online_mod online_mod_balanser
        "Bashkir", "Башкирский", // lampa filter_lang_ba
        "Belarusian", "Белорусский", // lampa filter_lang_be
        "Bengali", "Бенгальский", // lampa filter_lang_bn
        "best", "лучшее", // online_mod online_mod_variants_best
        "Best", "лучшее", // online_mod online_mod_variants_best
        "Boring", "Скука", // lampa reactions_bore
        "Bosnian", "Боснийский", // lampa filter_lang_bs
        "Budget", "Бюджет", // lampa full_budget
        "Bulgarian", "Болгарский", // lampa filter_lang_bg
        "Cancel", "Отменить", // lampa cancel
        "Canvas (fast)", "Canvas (быстро)", // garland mode_canvas
        "Cartoon", "Мультфильм", // lampa filter_genre_mv
        "Cartoons", "Мультфильмы", // lampa menu_multmovie
        "Catalan", "Каталанский", // lampa filter_lang_ca
        "Catalog", "Каталог", // lampa title_catalog
        "Chechen", "Чеченский", // lampa filter_lang_ce
        "Chinese", "Китайский", // lampa filter_lang_zh
        "Choose player", "Выбор плеера", // online_mod online_mod_by_episodes
        "Clear", "Очистить", // lampa console_clear
        "Close", "Закрыть", // lampa console_close
        "Comedy", "Комедия", // lampa filter_genre_cm
        "Continue", "Продолжить", // online_mod online_mod_resume
        "Continue browsing", "Продолжить просмотр", // lampa title_continue
        "Cookie for FanSerials", "Куки для FanSerials", // online_mod online_mod_fancdn_cookie
        "Cookie for HDrezka", "Куки для HDrezka", // online_mod online_mod_rezka2_cookie
        "Copy link", "Скопировать ссылку", // lampa copy_link_buffer
        "copy link", "Скопировать ссылку", // lampa copy_link_buffer
        "Countries", "Страны", // lampa full_countries
        "Country", "Страна", // lampa title_country
        "Crime", "Криминал", // lampa filter_genre_cr
        "Croatian", "Хорватский", // lampa filter_lang_hr
        "Czech", "Чешский", // lampa filter_lang_cs
        "Danish", "Датский", // lampa filter_lang_da
        "date of release", "Дата релиза", // lampa full_date_of_release
        "Days left", "Осталось дней", // lampa full_episode_days_left
        "Default video quality", "Качество видео по умолчанию", // lampa settings_player_quality
        "Preferred video quality for viewing", "Предпочтительное качество видео для просмотра", // lampa settings_player_quality_descr
        "Detective", "Детектив", // lampa filter_genre_de
        "Documentary", "Документальный", // lampa filter_genre_dc
        "DOM (pretty, heavier)", "DOM (красиво, тяжелее)", // garland mode_dom
        "Dots", "Точки", // snow style_dots
        "Drama", "Драма", // lampa filter_genre_dr
        "Dub", "Озвучка", // online_mod online_mod_dub
        "Dubbed", "Дубляж", // torbox-lampa-plugin.js voice tag 'Дубляж' (~476)
        "Dutch (Nederlands)", "Нидерландский", // lampa filter_lang_nl
        "Edit", "Редактировать", // lampa extensions_edit
        "Effect quality", "Качество эффекта", // garland quality_name
        "Empty", "Пусто", // lampa empty_title
        "ends at", "Конец в", // lampa player_time_end
        "English", "Английский", // lampa filter_lang_en
        "Enter it at", "Введите его на странице", // online_mod online_mod_filmix_modal_text
        "Enter text", "Введите текст", // lampa search_input
        "Episode", "Серия", // online_mod online_mod_episode
        "episode", "Серия", // online_mod online_mod_episode
        "Episode not found", "Не нашли серию", // online_mod online_mod_variants_failed
        "episodes", "серий", // torbox-lampa-plugin torbox_episodes_short
        "Episodes", "Серии", // lampa title_episodes
        "Error", "Ошибка", // lampa title_error
        "Error copying link", "Ошибка при копирование ссылки", // lampa copy_error
        "Estonian", "Эстонский", // lampa filter_lang_et
        "Exit", "Выход", // lampa torrent_serial_date
        "Failed to fetch link", "Не удалось извлечь ссылку", // online_mod online_mod_nolink
        "Fall speed", "Скорость падения", // snow fall_speed_name
        "Family", "Семейный", // lampa filter_genre_fm
        "Fantasy", "Фэнтези", // lampa filter_genre_fe
        "Fast", "Быстрая", // snow speed_fast
        "Favorites", "Избранное", // lampa settings_input_links
        "Fiction", "Фантастика", // lampa filter_genre_fa
        "Fill cookie for FanSerials", "Заполнить куки для FanSerials", // online_mod online_mod_fancdn_fill_cookie
        "Film not found", "Не нашли фильм", // online_mod online_mod_variants_failed_film
        "Filter", "Фильтр", // lampa title_filter
        "Addresses", "Адреса", // app
        "Key lookup", "Поиск ключей", // app
        "Rows", "Ряды", // app
        "Skip marks", "Метки пропуска", // app
        "Sync", "Синхронизация", // app
        "Drive merge rules", "Правила слияния с Google Диском", // app
        "Service addresses", "Адреса сервисов", // app
        "Rows of Home and sections", "Ряды главной и разделов", // app
        "AniSkip and TheIntroDB", "AniSkip и TheIntroDB", // app
        "Finnish", "Финский", // lampa filter_lang_fi
        "Fix video stream for HDrezka", "Фикс видеопотока для HDrezka", // online_mod online_mod_rezka2_fix_stream
        "Flag", "Пометить", // lampa torrent_parser_label_title
        "Flake size", "Размер снежинок", // snow size_name
        "Flake type", "Тип снежинок", // snow flake_name
        "Flakes", "Снежинки", // snow style_flakes
        "For example: nxjekeb57385b", "Например: nxjekeb57385b", // online_mod online_mod_filmix_param_placeholder
        "For full functions, play it in DDD Player Plus.", "Для полного функционала смотрите в DDD Player Plus.", // the owner's text
        "Forget the picked title", "Сбросить выбранный тайтл", // online_mod online_mod_variants_reset
        "Free", "Бесплатно", // lampa extensions_price_free
        "French", "Французский", // lampa filter_lang_fr
        "from", "с", // online_mod online_mod_variants_from
        "Galician", "Галисийский", // lampa filter_lang_gl
        "Garland", "Гирлянда", // garland title
        "Garland on screens", "Гирлянда на экранах", // garland enabled_name
        "Genre", "Жанр", // lampa full_genre
        "Georgian", "Грузинский", // lampa filter_lang_ka
        "German", "Немецкий", // lampa filter_lang_de
        "Golden 2000s", "Золотые 2000-е", // lampa title_best_of_2000
        "Great", "Супер", // lampa reactions_fire
        "Greek", "Греческий", // lampa filter_lang_el
        "Guarani", "Гуарани", // lampa filter_lang_gn
        "Hebrew", "Иврит", // lampa filter_lang_he
        "High", "Высокое", // lampa settings_param_poster_quality_high
        "Highly rated", "С высоким рейтингом", // lampa title_hight_voite
        "Hindi", "Хинди", // lampa filter_lang_hi
        "History", "История", // lampa menu_history
        "Hits of the 2010s", "Хиты 2010-х", // lampa title_best_of_2010
        "hold OK", "удерж. OK", // online_mod online_mod_variants_hold
        "Home", "Главная", // lampa title_main
        "Home / Movies / Series / Categories", "Главная / Фильмы / Сериалы / Категории", // snow enabled_desc
        "Home / Movies / TV Shows / Categories (hidden in player and overlays)", "Главная / Фильмы / Сериалы / Категории (в плеере и оверлеях скрывается)", // garland enabled_desc
        "Horror", "Ужасы", // lampa filter_genre_ho
        "Huge", "Огромные", // snow size_huge
        "Humor of the 2010s", "Юмор 2010-х", // lampa title_comedy_of_2010
        "Hungarian", "Венгерский", // lampa filter_lang_hu
        "Icelandic", "Исландский", // lampa filter_lang_is
        "In detail", "Подробно", // lampa full_detail
        "Indonesian", "Индонезийский", // lampa filter_lang_id
        "Information", "Информация", // lampa menu_about
        "Install DDD Player Plus", "Установить DDD Player Plus", // the owner's text
        "Interesting", "Смотрибельно", // lampa reactions_think
        "Interface", "Интерфейс", // lampa settings_main_interface
        "Irish", "Ирландский", // lampa filter_lang_ga
        "It's empty here", "Здесь пусто", // lampa empty_title_two
        "Italian", "Итальянский", // lampa filter_lang_it
        "Japan", "Япония", // lampa country_jp
        "Japanese", "Японский", // lampa filter_lang_ja
        "Kashmiri", "Кашмири", // lampa filter_lang_ks
        "Kazakh", "Казахский", // lampa filter_lang_kk
        "KB", "КБ", // lampa size_kb
        "Kirghiz", "Киргизский", // lampa filter_lang_ky
        "Korean", "Корейский", // lampa filter_lang_ko
        "Kurdish", "Курдский", // lampa filter_lang_ku
        "Large", "Большие", // lampa settings_param_subtitles_size_bigger
        "Cartoon series: popular", "Мультсериалы: популярное", // shows.js
        "Cartoon series: new", "Мультсериалы: новое",
        "Cartoon series: highly rated", "Мультсериалы: высокий рейтинг",
        "Last year", "Прошлый год", // lampa title_last_year
        "Later", "Позже", // lampa title_wath
        "Bookmarks", "Закладки", // lampa title_book
        "Like", "Нравится", // lampa title_like
        "Browsing history", "История просмотров", // lampa title_history
        "Status", "Статус", // lampa settings_cub_status
        "Latvian", "Латышский", // lampa filter_lang_lv
        "Laughter of the 2000s", "Смех 2000-х", // lampa title_comedy_of_2000
        "Leechers", "Качают", // lampa torrent_item_grabs
        "Link copied to clipboard", "Ссылка скопирована в буфер обмена", // lampa copy_secuses
        "Links", "Ссылки", // lampa settings_server_links
        "Lithuanian", "Литовский", // lampa filter_lang_lt
        "Loading", "Загрузка", // lampa loading
        "Login", "Логин", // lampa settings_server_login
        "Looking for your voice", "Ищу вашу озвучку", // online_mod online_mod_variants_finding
        "Low", "Низкое", // lampa settings_param_poster_quality_low
        "Macedonian", "Македонский", // lampa filter_lang_mk
        "Maltese", "Мальтийский", // lampa filter_lang_mt
        "Maori", "Маори", // lampa filter_lang_mi
        "Mark as unwatched", "Отметить как непросмотренную", // lampa episode_mark_unwatched
        "Mark as watched", "Отметить как просмотренную", // lampa episode_mark_watched
        "Torrents", "Торренты", // lampa menu_torrents
        "Mbps", "Мбит/с", // lampa torrent_item_mb
        "Medium", "Среднее", // garland quality_medium
        "Melodrama", "Мелодрама", // lampa filter_genre_md
        "Military", "Военный", // lampa filter_genre_mi
        "min", "мин", // online_mod online_mod_variants_min
        "Mirror for HDrezka", "Зеркало для HDrezka", // online_mod online_mod_rezka2_mirror
        "Mixed", "Смешанные", // snow style_mixed
        "Modern Classics", "Современная классика", // lampa title_best_of_2015
        "Modern Comedies", "Современные комедии", // lampa title_comedy_of_2015
        "Mongolian", "Монгольский", // lampa filter_lang_mn
        "More", "Еще", // lampa more
        "Move down", "Ниже", // online_mod online_mod_variants_down
        "Move to the top", "Сделать первым", // online_mod online_mod_variants_top
        "Move up", "Выше", // online_mod online_mod_variants_up
        "Movies", "Фильмы", // lampa menu_movies
        "Music", "Музыка", // lampa filter_genre_mu
        "Nepali", "Непальский", // lampa filter_lang_ne
        "New", "Новинки", // lampa title_new
        "New this year", "Новинки этого года", // lampa title_new_this_year
        "News", "Новости", // lampa filter_genre_nw
        "Nice", "Неплохо", // lampa reactions_nice
        "No episode", "Нет серии", // online_mod online_mod_variants_none
        "No film", "Нет фильма", // online_mod online_mod_variants_none_film
        "No playable sources for this episode", "У этой серии нет доступных источников", // online_mod online_mod_no_sources
        "No torrents found", "Торренты не найдены", // torbox-lampa-plugin torbox_empty_list
        "No results for the selected filters", "Ничего не найдено по заданным фильтрам", // torbox-lampa-plugin torbox_empty_filters
        "Norwegian", "Норвежский", // lampa filter_lang_no
        "Not specified", "Не указан", // lampa settings_cub_not_specified
        "Notifications", "Уведомления", // lampa title_notice
        "now", "сейчас", // lampa watch_history_now
        "Off", "Выкл", // garland off
        "On", "Вкл", // garland on
        "Ongoings", "Онгоинги", // lampa title_ongoing
        "Online", "Онлайн", // online_mod online_mod_title
        "Online Mod", "Онлайн Мод", // online_mod online_mod_title_full
        "open / play", "раскрыть / смотреть", // online_mod online_mod_variants_hint_ok
        "Open the source", "Открыть источник", // online_mod online_mod_variants_open
        "Original", "Оригинал", // lampa settings_param_torrent_lang_orig
        "Original language", "Язык оригинала", // lampa title_language
        "Other", "Остальное", // lampa settings_main_rest
        "Password", "Пароль", // lampa settings_cub_password
        "Persian", "Персидский", // lampa filter_lang_fa
        "Persons", "Персоны", // lampa title_persons
        "Pick the title", "Выбрать тайтл", // online_mod online_mod_variants_pick
        "Play", "Играть", // lampa settings_infuse_launch_play
        "Player", "Плеер", // lampa settings_main_player
        "Polish", "Польский", // lampa filter_lang_pl
        "Popular", "Популярное", // lampa title_popular
        "Popular films", "Популярные фильмы", // lampa title_popular_movie
        "Popular series", "Популярные сериалы", // lampa title_popular_tv
        "Popular TV shows", "Популярные шоу", // app
        "Portuguese", "Португальский", // lampa filter_lang_pt
        "Prefer MP4 stream", "Предпочитать поток MP4", // online_mod online_mod_prefer_mp4
        "Prefer stream over HTTP", "Предпочитать поток по HTTP", // online_mod online_mod_prefer_http
        "Preparing playlist", "Подготовка плейлиста", // online_mod online_mod_playlist_prepare
        "Producer", "Режиссер", // lampa title_producer
        "Production", "Производство", // lampa full_production
        "Profile", "Профиль", // lampa settings_cub_profile
        "Proxy server for HDrezka (Ukr)", "Прокси-сервер для HDrezka (Укр)", // online_mod online_mod_rezka2_prx_ukr
        "Proxy video stream (Ukr)", "Проксировать видеопоток (Укр)", // online_mod online_mod_use_stream_proxy
        "Punjabi", "Панджаби", // lampa filter_lang_pa
        "Pushto", "Пушту", // lampa filter_lang_ps
        "Quality", "Качество", // lampa torrent_parser_quality
        "Rating", "Рейтинг", // lampa title_rating
        "Reactions", "Реакции", // lampa title_reactions
        "ready", "готово", // lampa speedtest_ready
        "Reality show", "Реалити-шоу", // lampa filter_genre_rs
        "Recent episode releases", "Недавние выходы эпизодов", // lampa (the extra row of a section page)
        "Recently added", "По дате добавления", // torbox-lampa-plugin torbox_sort_age
        "Recommendations", "Рекомендации", // lampa title_recomendations
        "Refresh list", "Обновить список", // torbox-lampa-plugin torbox_filter_refresh
        "Releases", "Релизы", // lampa menu_relises
        "Collections", "Подборки", // lampa menu_collections
        "Russian picks", "Русское", // rus.js
        "Russian films", "Русские фильмы", // rus.js
        "Russian series", "Русские сериалы", // rus.js
        "Russian cartoons", "Русские мультфильмы", // rus.js
        "IVI", "ИВИ", // rus.js
        "KinoPoisk", "КиноПоиск", // rus.js
        "STS", "СТС", // rus.js
        "TNT", "ТНТ", // rus.js
        "Reload", "Обновить", // online_mod online_mod_variants_retry
        "Reload all", "Обновить все", // online_mod online_mod_variants_retry_all
        "Remove from history", "Удалить из истории", // lampa fav_remove_title
        "Render mode", "Режим отрисовки", // garland mode_name
        "Reset default player", "Сбросить плеер по умолчанию", // the owner's text
        "Reset filter", "Сбросить фильтр", // lampa torrent_parser_reset
        "Reset filters", "Сбросить фильтры", // torbox-lampa-plugin torbox_filter_reset
        "Reset timecode", "Сбросить тайм-код", // lampa time_reset
        "Reset timecode for all", "Сбросить тайм-код у всех", // online_mod online_mod_timeclear_all
        "Returning series", "Онгоинг", // lampa tv_status_returning_series
        "Returning Series", "Онгоинг", // lampa tv_status_returning_series
        "Romance", "Романтика", // lampa title_meta_romance
        "Romanian", "Румынский", // lampa filter_lang_ro
        "Russian", "Русский", // lampa filter_lang_ru
        "Samoan", "Самоанский", // lampa filter_lang_sm
        "Schedule", "Расписание", // lampa title_timetable
        "Sci-Fi and Fantasy", "НФ и Фэнтези", // lampa filter_genre_hf
        "Search", "Поиск", // lampa search
        "Season", "Сезон", // lampa full_season
        "Seasons", "Сезоны", // lampa title_seasons
        "Seeders (desc)", "По сидам (убыв.)", // torbox-lampa-plugin torbox_sort_seeders_desc
        "Serbian", "Сербский", // lampa filter_lang_sr
        "Series", "Сериалы", // lampa menu_tv
        "Set as default", "Установить по умолчанию", // the owner's text
        "Settings", "Настройки", // lampa title_settings
        "Settle grain size", "Размер снега на карточках", // snow pile_size_name
        "Settle on cards", "Оседание на карточках", // snow settle_name
        "Settle speed", "Скорость оседания", // snow settle_speed_name
        "several matches: pick one", "несколько совпадений — выберите", // online_mod online_mod_variants_choose
        "Show more", "Показать ещё", // lampa show_more
        "Show Premium voices", "Показывать премиум-озвучки", // online_mod online_mod_rezka2_show_premium
        "Show snow on the details page", "Показывать снег на странице деталей фильма/сериала", // snow in_card_desc
        "Sign in", "Выполнить вход", // lampa settings_cub_signin_button
        "Sign out", "Выйти из аккаунта", // lampa settings_cub_logout
        "Similar", "Похожие", // lampa title_similar
        "Simpler shake-off on fast scrolling", "Упрощать стряхивание при быстром листании", // snow fast_lite_name
        "Sinhalese", "Сингальский", // lampa filter_lang_si
        "Size (asc)", "По размеру (возр.)", // torbox-lampa-plugin torbox_sort_size_asc
        "Size (desc)", "По размеру (убыв.)", // torbox-lampa-plugin torbox_sort_size_desc
        "Size of the grains of snow settling on cards (applies to new grains)", "Размер зёрен снега, оседающего на карточках (новые зёрна)", // snow pile_size_desc
        "Slovak", "Словацкий", // lampa filter_lang_sk
        "Slovenian", "Словенский", // lampa filter_lang_sl
        "Slow", "Медленная", // snow speed_slow
        "Small", "Маленькие", // lampa settings_param_subtitles_size_small
        "Snow", "Снег", // snow component
        "Snow density", "Плотность снега", // snow density_name
        "Snow inside cards", "Снег в карточке", // snow in_card_name
        "Snow on screens", "Снег на экранах", // snow enabled_name
        "Soap opera", "Мыльная опера", // lampa filter_genre_op
        "Somali", "Сомалийский", // lampa filter_lang_so
        "Sort", "Сортировать", // lampa filter_sorted
        "Sources:", "Источников:", // online_mod online_mod_variants_sources (Settings' "Sources" folder is another word)
        "Spanish", "Испанский", // lampa filter_lang_es
        "Specify title", "Указать название", // lampa filter_set_name
        "Subtitles", "Субтитры", // lampa settings_player_subs
        "Swahili", "Суахили", // lampa filter_lang_sw
        "Swedish", "Шведский", // lampa filter_lang_sv
        "Tags", "Теги", // lampa full_keywords
        "Tajik", "Таджикский", // lampa filter_lang_tg
        "Talk show", "Ток-шоу", // lampa filter_genre_tc
        "Block LGBT content", "Блокировать ЛГБТ контент", // lampa settings_lgbt_content_block
        "Content Restricted", "Контент ограничен", // lampa dmca_title_lgbt
        "Viewing is unavailable in your region as it may contain LGBT content. Such material may be prohibited or restricted in some countries.",
        "Просмотр недоступен в вашем регионе, так как возможно содержит ЛГБТ-контент. В некоторых странах такие материалы могут быть запрещены или ограничены.", // dmca_descr_lgbt
        "Hide anime and cartoons in Movies and Series", "Не показывать аниме и мультфильмы в категориях Фильмы и Сериалы", // the owner's text
        "Exit by pressing Back twice", "Выход двойным нажатием «Назад»", // app
        "On: the second Back in the Exit window closes the app. Off: it closes the window.", "Включено: второе «Назад» в окне выхода закрывает приложение. Выключено: закрывает само окно.", // app
        "TV shows", "Шоу", // app
        "Tamil", "Тамильский", // lampa filter_lang_ta
        "Tatar", "Татарский", // lampa filter_lang_tt
        "TB", "ТБ", // lampa size_tb
        "Testing", "тестирование", // lampa speedtest_test
        "Thai", "Тайский", // lampa filter_lang_th
        "The cap falls as one piece, without scattering. Needed on a TV; can be turned off on a computer", "Шапка падает одним куском, без рассыпания. Нужно на ТВ; на компьютере можно выключить", // snow fast_lite_desc
        "The list is currently empty", "На данный момент список пустой", // lampa empty_text_two
        "The source has no such episode", "У источника нет этой серии", // online_mod online_mod_variants_none_sub
        "The source has no such film", "У источника нет этого фильма", // online_mod online_mod_variants_none_sub_film
        "This week", "На этой неделе", // lampa title_this_week
        "Thriller", "Триллер", // lampa filter_genre_tr
        "today", "сегодня", // lampa watch_history_today
        "Today", "сегодня", // lampa watch_history_today
        "Today in trend", "Сегодня в тренде", // lampa title_trend_day
        "Top", "В топе", // lampa title_in_top
        "tracker", "Трекер", // lampa torrent_parser_tracker
        "Tracker", "Трекер", // lampa torrent_parser_tracker
        "Trackers", "Трекеры", // torbox-lampa-plugin torbox_info_trackers
        "Translation", "Перевод", // lampa torrent_parser_voice
        "Turkish", "Турецкий", // lampa filter_lang_tr
        "Turkmen", "Туркменский", // lampa filter_lang_tk
        "TV film", "Телевизионный фильм", // lampa filter_genre_tv
        "Ukrainian", "Украинский", // lampa filter_lang_uk
        "Uncheck", "Снять отметку", // lampa torrent_parser_label_cancel_title
        "Uncheck all", "Снять отметку у всех", // online_mod online_mod_clearmark_all
        "Unknown", "Неизвестно", // lampa player_unknown
        "Update", "Обновить", // lampa terminal_update
        "Urdu", "Урду", // lampa filter_lang_ur
        "USA", "США", // lampa country_us
        "Uzbek", "Узбекский", // lampa filter_lang_uz
        "Video codec", "Видео кодек", // torbox-lampa-plugin torbox_filter_video_codec
        "Video type", "Тип видео", // torbox-lampa-plugin torbox_filter_video_type
        "Vietnamese", "Вьетнамский", // lampa filter_lang_vi
        "Voiceover", "Перевод", // torbox-lampa-plugin torbox_filter_translation
        "voices", "озвучек", // online_mod online_mod_variants_voices
        "voices found", "озвучек найдено", // online_mod online_mod_variants_total
        "War and Politics", "Война и Политика", // lampa filter_genre_mp
        "Watch", "Смотреть", // lampa title_watch
        "Watch in cinemas", "Смотрите в кинозалах", // lampa title_upcoming
        "Watch in your voice", "Смотреть в вашей озвучке", // online_mod online_mod_variants_mine_play
        "watched", "досмотрен", // lampa watch_history_done_one
        "Watched", "досмотрен", // lampa watch_history_done_one
        "Watching now", "Сейчас смотрят", // lampa title_now_watch
        "Western", "Вестерн", // lampa filter_genre_ve
        "Where to watch", "Где смотреть", // online_mod online_mod_variants_where
        "Worth a rewatch", "Стоит пересмотреть", // lampa title_worth_rewatch
        "Year", "Год", // lampa torrent_parser_year
        "Yes, get out", "Да, выйти", // lampa title_out_confirm
        "Yesterday", "вчера", // lampa watch_history_yesterday
        "Yiddish", "Идиш", // lampa filter_lang_yi
        "You have already left a reaction", "Вы уже оставили реакцию", // lampa reactions_ready
        "you watched", "вы смотрели", // online_mod online_mod_variants_mine
        "Your favorites", "Ваше избранное", // lampa empty_bookmark_title
        "Your voice was not found", "Ваша озвучка не нашлась", // online_mod online_mod_variants_lost
        "Planned", "Запланировано", // lampa tv_status_planned
        "In Production", "В производстве", // lampa tv_status_in_production
        "Ended", "Завершено", // lampa tv_status_ended
        "Canceled", "Отменено", // lampa tv_status_canceled
        "Pilot", "Пилотный", // lampa tv_status_pilot
        "Released", "Выпущенный", // lampa tv_status_released
        "Rumored", "По слухам", // lampa tv_status_rumored
        "Post Production", "Скоро", // lampa tv_status_post_production
        "Home - TMDB", "Главная - TMDB", // lampa title_main + ' - ' + the source
        // no rows for "S" and "E" (online_mod_season_short, online_mod_episode_short have «С» and «Е»): the owner's
        // call (2026-12-09), S and E in Russian too
        "Interface language", "Язык интерфейса", // lampa settings_interface_lang
        "Interface size", "Размер интерфейса", // lampa settings_interface_size
        "By voice", "По озвучкам", // Settings → Where to watch
        "By source", "По балансерам",
        "Voice's sources", "Балансеры", // hold OK on a voice of Where to watch
        "Source's actions", "Действия балансера",
        "By voice: one row a voice, the best quality's source first; Right lists the other sources. By source: one row a "
            + "source, OK opens its voices. OK switches.", "По озвучкам: строка на озвучку, первым балансер с лучшим качеством; "
            + "вправо — остальные балансеры. По балансерам: строка на балансер, OK раскрывает его озвучки. OK переключает.",
        "Smaller", "Меньше", // lampa settings_param_interface_size_small
        "Normal", "Нормальный", // lampa settings_param_interface_size_normal
        "Bigger", "Больше", // lampa settings_param_interface_size_bigger (its English 'More' is lampa more: «Еще»)
        "Where the left menu's Collections come from: CUB, as in Lampa (Russian), or Trakt's popular lists (English titles). OK picks.",
        "Откуда берутся «Подборки» в левом меню: CUB, как в Лампе (на русском), или популярные списки Trakt (названия на английском). OK — выбрать.", // app
        "Found in {x} of {n}", "Нашли в {x} из {n}", // online_mod online_mod_variants_found
        "{k} still searching", "ещё ищут {k}", // online_mod online_mod_variants_searching
        "{n} more", "Ещё {n}", // online_mod online_mod_variants_more
        "{b} and {n} more", "{b} и ещё {n}", // online_mod online_mod_variants_also
        "Stopped at {t} of {d}", "Вы остановились на {t} из {d}", // online_mod online_mod_variants_stopped
        "Watch order", "Порядок просмотра", // yummyani
        "Watch order · YummyAnime", "Порядок просмотра · YummyAnime", // yummyani
        "AI recommendations · YummyAnime", "Рекомендации нейросети · YummyAnime", // yummyani
        "Viewer recommendations · YummyAnime", "Рекомендации зрителей · YummyAnime", // yummyani
        "in Lampa — inside the series", "в Lampa — внутри сериала", // yummyani
        "Seasonal anime", "Аниме сезона", // yummyani
        "Ongoing", "Онгоинги", // yummyani
        "Top 100", "Топ 100", // yummyani
        "Random", "Случайное", // yummyani
        "Random anime", "Случайное аниме", // yummyani
        "YummyAnime: failed to load data", "YummyAnime: не удалось получить данные", // yummyani
        "not found on Kodik", "нет в Kodik", // yummyani
        "not found on TMDB", "не найдено в TMDB", // yummyani
        // Every other on-screen text (the owner, 2026-12-08): the reference's string where it has one, else the app's own Russian (// app)
        "Drawing", "Отрисовка", // app
        "Appearance", "Внешний вид", // app
        "Background", "Фон", // lampa settings_interface_background
        "The film's picture behind Home's billboard and the film page. OK switches.", "Картинка фильма за афишей на главной и на странице фильма. OK — переключить.", // app
        "Background color", "Цвет фона", // app
        "The dark gradient where there is no film picture. OK picks.", "Тёмный градиент там, где нет картинки фильма. OK — выбрать.", // app
        "Graphite", "Графит", // app
        "Black", "Чёрный", // app
        "Coal", "Уголь", // app
        "Midnight", "Полночь", // app
        "Indigo", "Индиго", // app
        "Violet", "Фиолетовый", // app
        "Wine", "Бордо", // app
        "Forest", "Лес", // app
        "Teal", "Бирюза", // app
        "Amber", "Янтарь", // app
        "Cards in a row", "Карточек в ряду", // app
        "How many posters fit across the screen. Auto: as the appearance sizes them. OK picks, and the app starts again with it.", "Сколько постеров помещается по ширине экрана. Авто — как задаёт внешний вид. OK — выбрать, приложение перезапустится.", // app
        "Stats overlay", "Статистика на экране", // app
        "Play picks", "Что запускать", // app
        "Audio languages", "Языки аудио", // app
        "Sources", "Источники", // app
        "Alloha token", "Токен Alloha", // app
        "Turbo domain", "Домен Turbo", // app
        "Turbo id", "ID Turbo", // app
        "TorBox key", "Ключ TorBox", // app
        "Torrent parsers", "Торрент-парсеры", // app
        "CUB account", "Аккаунт CUB", // app
        "Speed test", "Тест скорости", // app
        "About", "О приложении", // lampa title_about
        "Kids mode", "Детский режим", // app
        "Signed in", "Вход выполнен", // app
        "Not signed in", "Вход не выполнен", // app
        "Set", "Задан", // app
        "Not set", "Не задан", // app
        "Main", "Основной", // app
        "Main profile", "Основной профиль", // app
        "Software", "Программная", // app
        "Not run yet", "Ещё не запускался", // app
        "Not reachable", "Недоступно", // app
        "Best cached", "Лучший кешированный", // app
        "Ask each time", "Спрашивать каждый раз", // app
        "{plan} · {n} torrents", "{plan} · торрентов: {n}", // app
        "{code} · {n} releases", "{code} · раздач: {n}", // app
        "{n} Mbps", "{n} Мбит/с", // lampa torrent_item_mb
        "Signed in to HDrezka", "Вход в HDrezka выполнен", // app
        "Cookie for FanSerials filled", "Куки для FanSerials заполнены", // app
        "TorBox key forgotten", "Ключ TorBox удалён", // app
        "TorBox key saved", "Ключ TorBox сохранён", // app
        "Signed in to Filmix", "Вход в Filmix выполнен", // app
        "Asking CUB…", "Спрашиваем CUB…", // app
        "Couldn't save it: ", "Не удалось сохранить: ", // app
        "CUB doesn't answer. Try again later.", "CUB не отвечает. Попробуйте позже.", // app
        "OK adds or removes one.", "OK добавляет или убирает язык.", // app
        "Lampa uses the main one unless switched there", "Lampa использует основной, пока его не сменят там", // app
        "History leaves Home; CUB keeps it, and Lampa stays signed in", "История уходит с главной; CUB хранит её, а Lampa остаётся в аккаунте", // app
        "GPU (default): smoothest scrolling, ~10% of a core on the UI thread. Software: about a third of the memory, but ~90% of a core while scrolling. OK switches and restarts the app.", "GPU (по умолчанию): самая плавная прокрутка, ~10% ядра в потоке интерфейса. Программная: примерно треть памяти, но ~90% ядра при прокрутке. OK переключает и перезапускает приложение.", // app
        "Full: shadows, every 1 dp edge, and the billboard over Home's rows. Medium: the same without the billboard and its backdrop: the rows start under the head bar. Light: flat cards, no edges, no gradients or shadows: the lighter one to scroll. OK picks, and the app starts again with it (as Drawing does).", "Полное: тени, все границы в 1 dp и билборд над рядами главной. Среднее: то же без билборда и его фона: ряды начинаются под верхней панелью. Лёгкое: плоские карточки, без границ, градиентов и теней: прокручивается легче всего. OK выбирает, и приложение запускается заново (как при смене отрисовки).", // app
        "The HDrezka account its sources play with: the site asks for one. OK signs out.", "Аккаунт HDrezka, с которым играют его источники: сайт требует вход. OK выходит из аккаунта.", // app
        "The HDrezka account its sources play with: the site asks for one. OK asks for the login and password.", "Аккаунт HDrezka, с которым играют его источники: сайт требует вход. OK спрашивает логин и пароль.", // app
        "The site's login and password are asked and sent once, not stored.", "Логин и пароль сайта спрашиваются и отправляются один раз, не сохраняются.", // app
        "The Filmix account its sources play with; without one they play at 480p. The token is sent without encryption: the service only speaks plain http. OK adds a device by a code, or a token, or signs out.", "Аккаунт Filmix, с которым играют его источники; без него они играют в 480p. Токен отправляется без шифрования: сервис работает только по http. OK добавляет устройство по коду или токену, либо выходит из аккаунта.", // app
        "Your own Alloha API token: Alloha is searched with it in Alloha's own API instead of the players list. It shows in the player's links. OK enters it; empty forgets it.", "Ваш собственный API-токен Alloha: Alloha ищется с ним в собственном API Alloha, а не в списке плееров. Он виден в ссылках плеера. OK вводит его; пустой — забыть.", // app
        "Your own obrut subdomain, for example 1a2b3c4d. With Turbo id set, Turbo opens titles on your own link by their Kinopoisk or IMDb id. OK enters it; empty forgets it.", "Ваш собственный поддомен obrut, например 1a2b3c4d. Если задан ID Turbo, Turbo открывает названия по вашей ссылке, по их id Кинопоиска или IMDb. OK вводит его; пустой — забыть.", // app
        "Your own obrut id as it stands in your link (.../embed/<id>/content/...). OK enters it; empty forgets it.", "Ваш собственный id obrut, как он стоит в вашей ссылке (.../embed/<id>/content/...). OK вводит его; пустой — забыть.", // app
        "Memory, CPU and frames in the top right corner.", "Память, процессор и кадры в правом верхнем углу.", // app
        "OK downloads from Cloudflare for 8 seconds over 4 connections: the speed this TV gets from the internet, the line and the Wi-Fi together.", "OK качает с Cloudflare 8 секунд в 4 соединения: скорость, которую этот телевизор получает из интернета, линия и Wi-Fi вместе.", // app
        "Lampa's account: your history on Home and in Lampa, My list, marks and grades. OK signs in with a code.", "Аккаунт Lampa: ваша история на главной и в Lampa, Мой список, отметки и оценки. OK выполняет вход по коду.", // app
        "Lampa's account: your history on Home and in Lampa, My list, marks and grades. OK signs out.", "Аккаунт Lampa: ваша история на главной и в Lampa, Мой список, отметки и оценки. OK выходит из аккаунта.", // app
        "Whose history, marks and grades: CUB keeps them per profile, as Lampa. OK picks another.", "Чья история, отметки и оценки: CUB хранит их по профилям, как и Lampa. OK выбирает другой.", // app
        "The TorBox account: its plan and the torrents in it.", "Аккаунт TorBox: его тариф и торренты в нём.", // app
        "Your own TorBox API key: torrents play straight from Torrentio and TorBox. Without it DDD gets the torrent's magnet. OK enters it; empty forgets it.", "Ваш собственный API-ключ TorBox: торренты играют напрямую из Torrentio и TorBox. Без ключа DDD получает magnet торрента. OK вводит ключ; пустой — забыть.", // app
        "With your TorBox key: also search the public Jackett parsers MaxVol and Jacred, as the TorBox plugin does (more releases, with dates and voices, but also other titles of the same Russian name). Off: Torrentio only.", "С вашим ключом TorBox: искать ещё и в публичных парсерах Jackett MaxVol и Jacred, как делает плагин TorBox (больше раздач, с датами и озвучками, но и другие фильмы с тем же русским названием). Выкл.: только Torrentio.", // app
        "Also search Comet, a Stremio addon like Torrentio (cometfortheweebs.midnightignite.me): more releases; your TorBox key goes to it too. Off: Torrentio only.", "Искать ещё и в Comet, дополнении Stremio вроде Torrentio (cometfortheweebs.midnightignite.me): больше раздач; ваш ключ TorBox уходит и ему. Выкл.: только Torrentio.", // app
        "LampaX is unofficial: not made by or affiliated with Lampa or CUB. This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB. Where to watch: JustWatch.", "LampaX — неофициальное приложение: оно не создано Lampa или CUB и не связано с ними. Это приложение использует TMDB и API TMDB, но не одобрено, не сертифицировано и не поддерживается TMDB. Где смотреть: JustWatch.", // app
        "Made by hand: it isn't updated from here (README, Updating)", "Сборка сделана вручную: отсюда она не обновляется (README, Updating)", // app
        "Best cached: a film's ▶ Play starts the biggest release TorBox has cached in your audio languages. Ask each time: the sources list.", "Лучший кешированный: ▶ Смотреть у фильма запускает самую большую раздачу, которую TorBox держит в кеше, на ваших языках аудио. Спрашивать каждый раз: список источников.", // app
        "The player set as default in Choose player. OK forgets it: Choose player asks each time again.", "Плеер, заданный по умолчанию в «Выборе плеера». OK забывает его: «Выбор плеера» снова спрашивает каждый раз.", // app
        "Sources in these languages first. OK picks them.", "Сначала источники на этих языках. OK выбирает их.", // app
        "Home's rows of what this country watches this week: Netflix's Top 10 series and films, and what is popular on Disney+, HBO Max, Prime Video, Apple TV and SkyShowtime there; a film page's where to watch it there. OK picks.", "Ряды главной о том, что смотрят в этой стране на этой неделе: Топ-10 сериалов и фильмов Netflix и популярное на Disney+, HBO Max, Prime Video, Apple TV и SkyShowtime; на странице фильма — где смотреть его там. OK выбирает.", // app
        "Home shows what it watches this week, a film page where to watch it. OK picks.", "Главная показывает, что там смотрят на этой неделе, страница фильма — где это смотреть. OK выбирает.", // app
        "Falling snow, snow settling on the posters and shaken off by the focus. OK opens its settings.", "Падающий снег, оседающий на постерах и стряхиваемый фокусом. OK открывает его настройки.", // app
        "A garland along the top of the screen. OK opens its settings.", "Гирлянда вдоль верха экрана. OK открывает её настройки.", // app
        "How many flakes fall", "Сколько снежинок падает", // app
        "Choose the flake style.", "Выбор вида снежинок.", // snow flake_desc
        "Applies to all styles.", "Применяется ко всем видам.", // snow size_desc
        "Speed of falling flakes.", "Скорость движения падающих снежинок.", // snow fall_speed_desc
        "Settling resets while scrolling.", "При прокрутке оседание сбрасывается.", // snow settle_desc
        "How fast settled \"snow dots\" accumulate (works only when settling is enabled).", "Скорость накопления \"снежных точек\" (работает только если оседание включено).", // snow settle_speed_desc
        "Your build was made by hand (another signature), so it can't be updated from here. See README, Updating.", "Ваша сборка сделана вручную (другая подпись), поэтому отсюда её обновить нельзя. См. README, Updating.", // app
        "Let LampaX install apps (Fire TV: Settings > My Fire TV > Developer options > Install unknown apps), then press OK on Update again.", "Разрешите LampaX устанавливать приложения (Fire TV: Настройки > Мой Fire TV > Параметры разработчика > Установка неизвестных приложений), затем снова нажмите OK на «Обновить».", // app
        "and more", "и ещё", // app
        "{v} is out", "Вышла версия {v}", // app
        "You have {v}.", "У вас {v}.", // app
        "{size} from GitHub. OK downloads it and Fire TV asks to install. Your settings and history stay.", "{size} с GitHub. OK скачивает, и Fire TV предложит установить. Настройки и история сохранятся.", // app
        "New: {notes}", "Новое: {notes}", // app
        "The first time, Fire TV asks to let LampaX install apps.", "В первый раз Fire TV спросит, разрешить ли LampaX устанавливать приложения.", // app
        "{n} KB", "{n} КБ", // lampa size_kb
        "{n} MB", "{n} МБ", // lampa size_mb
        "MB", "МБ", // lampa size_mb
        "GB", "ГБ", // lampa size_gb
        "That isn't LampaX, so it wasn't installed.", "Это не LampaX, поэтому не установлено.", // app
        "Couldn't tell who signed the download, so it wasn't installed.", "Не удалось определить, кто подписал загрузку, поэтому не установлено.", // app
        "That isn't newer than what you have.", "Это не новее установленной версии.", // app
        "Fire TV blocked the update", "Fire TV заблокировал обновление", // app
        "Not enough free space for the update.", "Недостаточно места для обновления.", // app
        "Couldn't install the update.", "Не удалось установить обновление.", // app
        "Couldn't install the update: {m}", "Не удалось установить обновление: {m}", // app
        "Downloading…", "Загрузка…", // lampa loading
        "Checking for updates…", "Проверяю обновления…", // app
        "Made by hand: it isn't updated from here (README, Updating).", "Сборка сделана вручную: она не обновляется отсюда (README, Updating).", // app
        "You have the latest version.", "У вас последняя версия.", // app
        "Update {v} is out: the Update button is beside Search.", "Вышло обновление {v}: кнопка «Обновить» рядом с поиском.", // app
        "Couldn't check for updates. Try again later.", "Не удалось проверить обновления. Попробуйте позже.", // app
        " OK checks for an update now.", " OK — проверить обновления сейчас.", // app
        "Couldn't install the update. Try again later.", "Не удалось установить обновление. Попробуйте позже.", // app
        "No DDD Player Plus release to download.", "Нет релиза DDD Player Plus для загрузки.", // app
        "Couldn't download DDD Player Plus. Try again later.", "Не удалось скачать DDD Player Plus. Попробуйте позже.", // app
        "Already downloading.", "Уже загружается.", // app
        "The download doesn't match GitHub's checksum, so it wasn't installed.", "Загрузка не совпадает с контрольной суммой GitHub, поэтому не установлена.", // app
        "Couldn't read the download, so it wasn't installed.", "Не удалось прочитать загрузку, поэтому не установлено.", // app
        "That isn't DDD Player Plus, so it wasn't installed.", "Это не DDD Player Plus, поэтому не установлено.", // app
        "Couldn't download the update. Try again later.", "Не удалось скачать обновление. Попробуйте позже.", // app
        "This TV can't ask to install the update. Use adb (README, Updating).", "Этот телевизор не может предложить установить обновление. Используйте adb (README, Updating).", // app
        "DDD Player Plus is installed.", "DDD Player Plus установлен.", // app
        "LampaX is updated to {v}", "LampaX обновлён до {v}", // app
        "LampaX is updated. Open it again.", "LampaX обновлён. Откройте его снова.", // app
        "Sign in to CUB", "Вход в CUB", // app
        // online_mod.js online_mod_trakt_* (21235-21241), Google Drive in Trakt's place (the owner's call, 2026-12-09)
        "Sign in: a code on screen, entered on the phone", "Войти: код на экране, ввести на телефоне", // online_mod_trakt_in
        "Connected. Press to sign out", "Подключён. Нажмите, чтобы выйти", // online_mod_trakt_out
        "Open on your phone and enter the code:", "Откройте на телефоне и введите код:", // online_mod_trakt_open
        "Google Drive connected", "Google Диск подключён", // online_mod_trakt_signed
        "Google Drive disconnected", "Google Диск отключён", // online_mod_trakt_signed_out
        "The code expired, try again", "Код истёк, попробуйте ещё раз", // online_mod_trakt_expired
        "Google did not answer", "Google не ответил", // online_mod_trakt_failed
        "Google Drive", "Google Диск", // app
        "Synchronize", "Синхронизировать", // app
        "Send this device's marks and take the other devices'", "Отправить отметки этого устройства и забрать с других", // app
        "Resume points, history, My list and marks go to the file lampax.json in your Google Drive and come from it to your other devices: at a start, when the player comes back, and by this row.",
        "Точки продолжения, история, «Моё» и отметки уходят в файл lampax.json на вашем Google Диске и приходят из него на другие ваши устройства: при запуске, после плеера и по этой строке.", // app
        "Synchronizing…", "Синхронизация…", // app
        "Synchronized", "Синхронизировано", // app
        "Resume points, history, My list and marks on all your devices, through your Google Drive.", "Точки продолжения, история, «Моё» и отметки на всех ваших устройствах через ваш Google Диск.", // app
        "On your phone, open", "На телефоне откройте", // app
        "Getting a code…", "Получаем код…", // app
        "and enter this code. Waiting for it…", "и введите этот код. Ждём подтверждения…", // app
        "CUB doesn't answer. Trying again…", "CUB не отвечает. Повторяем…", // app
        "Signed in. Which profile does Lampa use?", "Вход выполнен. Какой профиль использует Lampa?", // app
        "Couldn't save the sign-in: ", "Не удалось сохранить вход: ", // app
        "Not ready yet.", "Ещё не готово.", // app
        "TorBox refused the key.", "TorBox не принял ключ.", // app
        "TorBox didn't answer.", "TorBox не отвечает.", // app
        "Torrentio unavailable.", "Torrentio недоступен.", // app
        "TorBox unavailable.", "TorBox недоступен.", // app
        "TorBox refused it.", "TorBox отказал.", // app
        "TorBox lost it.", "TorBox потерял торрент.", // app
        "No S{s}E{e} in this release.", "В этой раздаче нет S{s}E{e}.", // app
        "No video in it.", "Видеофайлы не найдены", // torbox-lampa-plugin torbox_error_no_video_files
        "No link.", "Не удалось получить ссылку на файл", // torbox-lampa-plugin torbox_error_file_link
        "Loading sources…", "Загружаем источники…", // app
        "The rest of the sources didn't load. Press Back and try again.", "Остальные источники не загрузились. Нажмите «Назад» и повторите.", // app
        "Can't load the sources. Press Back and try again.", "Не удалось загрузить источники. Нажмите «Назад» и повторите.", // app
        "{n} found", "найдено: {n}", // app
        "{n} of {total}", "{n} из {total}", // app
        "{n} seeders", "сидов: {n}", // app
        "Cached", "В кеше", // torbox-lampa-plugin torbox_cached_toggle_cached
        "Not cached", "Не в кеше", // app
        "cached", "в кеше", // app
        "n/a", "н/д", // torbox-lampa-plugin torbox_not_available
        "season pack", "сезон/сериал", // torbox-lampa-plugin torbox_pack
        "{value}s ago", "{value}с назад", // torbox-lampa-plugin torbox_age_seconds
        "{value}m ago", "{value}м назад", // torbox-lampa-plugin torbox_age_minutes
        "{value}h ago", "{value}ч назад", // torbox-lampa-plugin torbox_age_hours
        "{value}d ago", "{value}д назад", // torbox-lampa-plugin torbox_age_days
        "Kodik doesn't answer", "Kodik не отвечает", // app
        "Kodik: its token could not be read from the plugin", "Kodik: не удалось прочитать токен из плагина", // app
        "Kodik: several titles fit this one and none is the sure one", "Kodik: подходит несколько названий, точного совпадения нет", // app
        "Kodik: no link for this one", "Kodik: не удалось извлечь ссылку", // online_mod online_mod_nolink
        "Kodik refused its token (HTTP {code})", "Kodik отклонил токен (HTTP {code})", // app
        "Filmix doesn't answer", "Filmix не отвечает", // app
        "Filmix: no title there is the same as this one", "Filmix: нет подходящего названия", // app
        "Filmix: not available at the copyright holders' request", "Filmix: недоступно по запросу правообладателей", // online_mod online_mod_blockedlink_copyright
        "FanCDN doesn't answer", "FanCDN не отвечает", // app
        "AniLibria: not available at the copyright holders' request", "AniLibria: недоступно по запросу правообладателей", // online_mod online_mod_blockedlink_copyright
        "AniLibria doesn't answer", "AniLibria не отвечает", // app
        "AniLibria: not available in your region", "AniLibria: недоступно в вашем регионе", // online_mod online_mod_blockedlink
        "Naruto Based doesn't answer", "Naruto Based не отвечает", // app
        "The site gave no cookie", "Сайт не прислал куки", // app
        "Authorization required FanSerials", "Требуется авторизация FanSerials", // online_mod online_mod_authorization_required
        "Enter it at https://filmix.gg/consoles in your authorized account!", "Введите его на странице https://filmix.gg/consoles в вашем авторизованном аккаунте!", // online_mod online_mod_filmix_modal_text
        "HDrezka didn't accept it", "HDrezka не принял данные", // app
        "HDrezka sent no session", "HDrezka не прислал сессию", // app
        "HDrezka doesn't answer", "HDrezka не отвечает", // app
        "HDrezka needs sign-in: Settings → HDrezka", "Нужен вход в HDrezka: Настройки → HDrezka", // app
        "HDrezka: this voice needs Premium", "HDrezka: этот перевод доступен только с Premium", // online_mod online_mod_rezka_premium_only
        "HDrezka's bot check (Anubis) can't be passed by the app", "Проверку HDrezka на бота (Anubis) приложение пройти не может", // app
        "Sorry, this video is not available in your region", "К сожалению, это видео не доступно в вашем регионе", // online_mod online_mod_blockedlink
        "Turbo asks to confirm you are human. Choose Pass the check.", "Turbo просит подтвердить, что вы человек. Выберите «Пройти проверку».", // app
        "Move the cursor with the remote and press OK on the checkbox. Back closes.", "Наведите курсор пультом и нажмите OK на флажке. «Назад» закрывает.", // app
        "Turbo: done", "Turbo: готово", // app
        "No address or id", "Отсутствует адрес и/или ID балансера", // app
        "Coming up", "Скоро", // app
        "Searching", "Идет поиск", // lampa search_searching
        "Rate what you watched", "Оцените просмотренное", // app
        "For you", "Для вас", // app
        "Can't load the home screen. Press OK to try again.", "Не удалось загрузить главную. Нажмите OK, чтобы повторить.", // app
        "New · ", "Новая серия · ", // lampa card_new_episode
        "No app here plays YouTube videos (SmartTube does).", "Нет приложения для воспроизведения YouTube (подойдёт SmartTube).", // app
        "Sign in to CUB in Settings: what's coming comes from your history.", "Войдите в CUB в Настройках: расписание берётся из вашей истории.", // app
        "Nothing new for the series you watch in the next four weeks.", "Ничего нового по сериалам, которые вы смотрите, в ближайшие четыре недели.", // app
        "Next episodes of the series you watch, and films from My list, for the next four weeks. The days are when an episode airs; Out once a release of it is.", "Ближайшие серии сериалов, которые вы смотрите, и фильмы из «Моего списка» на следующие четыре недели. Дни — когда выходит серия; «Вышло», когда есть её релиз.", // app
        "Next episodes of the series you watch, and films from My list, for the next four weeks. The days are when an episode airs in English; {audio} audio usually follows a few days later, and Out means a release with it is there.", "Ближайшие серии сериалов, которые вы смотрите, и фильмы из «Моего списка» на следующие четыре недели. Дни — когда серия выходит на английском; озвучка ({audio}) обычно появляется через несколько дней, а «Вышло» значит, что релиз с ней есть.", // app
        "Waiting for a release", "Ждём релиз", // app
        "Waiting for {audio}", "Ждём озвучку: {audio}", // app
        "Out", "Вышло", // app
        "Airs", "Выходит", // app
        "New episode", "Новая серия", // app
        "Out in your voice", "Вышла в вашей озвучке", // app
        "Film", "Фильм", // app
        "Tomorrow", "Завтра", // app
        "no date yet", "даты пока нет", // app
        "or", "или", // app
        "No episodes out yet.", "Серии ещё не вышли.", // app
        "Finding a source…", "Ищу источник…", // app
        "The sources list", "Список источников", // app
        "Film page", "Страница фильма", // app
        "Remove from My list", "Убрать из моего списка", // app
        "Add to My list", "Добавить в мой список", // app
        "My list", "Мой список", // app
        "None", "Нет", // app
        "Mark", "Метка", // app
        "Nothing cached: OK lists the sources", "Нет в кеше: OK откроет список источников", // app
        "all languages", "все языки", // app
        "What's new", "Что нового", // app
        "Nothing since you last looked", "С прошлого раза ничего нового", // app
        "{n} since you last looked", "Новых с прошлого раза: {n}", // app
        "Trailer", "Трейлер", // lampa full_trailers
        "Wiki", "Вики", // app
        "A: the name always · aA: under the focus · a: never", "A: название всегда · aA: под фокусом · a: никогда", // app
        "Director", "Режиссер", // lampa title_producer
        "OK on the photo", "нажмите OK на фото", // app
        "TMDB didn't answer. Back, and {again} again.", "TMDB не ответил. Вернитесь назад и снова {again}.", // app
        "Follow", "Подписаться", // lampa title_subscribe
        "Nothing cached in {langs}: ▶ Play lists the sources", "Нет в кеше ({langs}): ▶ «Играть» откроет список источников", // app
        "Plays", "Запустит", // app
        "Marked: {name}", "Метка: {name}", // app
        "TMDB's, under the cast", "От TMDB, под актёрами", // app
        "Lampa's Bookmarks, its Later too", "Закладки Lampa, в том числе «Позже»", // app
        "No mark", "Без метки", // app
        "Back in Continue browsing while it's being watched", "Вернётся в «Продолжить просмотр», пока его смотрят", // app
        "Finish later", "Досмотреть позже", // app
        "Out of Continue browsing, into its own row", "Уйдёт из «Продолжить просмотр» в свой ряд", // app
        "Not interested", "Не интересно", // app
        "Out of Continue browsing until a new episode", "Уйдёт из «Продолжить просмотр» до новой серии", // app
        "Out of Continue browsing", "Уйдёт из «Продолжить просмотр»", // app
        "Watched it", "Уже смотрел", // app
        "Loved", "Супер", // lampa reactions_fire
        "Good", "Неплохо", // lampa reactions_nice
        "Didn't watch / not mine", "Не смотрел / не моё", // app
        "Films like it first in For you", "Похожие фильмы первыми в «Для вас»", // app
        "Films like it in For you", "Похожие фильмы в «Для вас»", // app
        "Watched, no effect on suggestions", "Просмотрено, на подборку не влияет", // app
        "Fewer films like it", "Меньше таких фильмов", // app
        "Off Rate what you watched, no effect on suggestions", "Уходит из «Оцените просмотренное», на подборку не влияет", // app
        "Wikipedia: {name}", "Википедия: {name}", // app
        "Nothing found", "По вашему запросу ничего не найдено", // lampa search_nofound
        "Wikipedia didn't answer. Back, and try again.", "Википедия не ответила. Вернитесь назад и попробуйте снова.", // app
        "No text in this article.", "В этой статье нет текста.", // app
        "Saving…", "Сохраняю…", // app
        "CUB didn't take it. Try again.", "CUB не принял. Попробуйте ещё раз.", // app
        "Searching {name}…", "Идет поиск в {name}…", // lampa search_searching
        "Can't reach {name}. Pick another Balancer, or press Back.", "{name} не отвечает. Выберите другой Балансер или нажмите «Назад».", // app
        "Can't reach {name}", "{name} не отвечает", // app
        "On request ({query}) nothing found on {name}.", "По запросу ({query}) нет результатов на {name}.", // online_mod online_mod_query_start, online_mod_query_end
        "Pass the check", "Пройти проверку", // app
        "Torrents through your TorBox key", "Торренты через ваш ключ TorBox", // app
        "Torrents: a magnet to the player", "Торренты: magnet в плеер", // app
        "Can't get the link. Try another one.", "Не удалось извлечь ссылку. Попробуйте другую.", // online_mod online_mod_nolink
        "Can't get the link. Try again.", "Не удалось извлечь ссылку. Попробуйте ещё раз.", // online_mod online_mod_nolink
        "Nothing found on {name}.", "На {name} ничего не найдено.", // app
        "Getting the link…", "Получаю ссылку…", // app
        "Preparing the episode list…", "Готовим список серий…", // torbox-lampa-plugin torbox_playlist_preparing
        "Preparing the episode list: {done} of {total}", "Готовим список серий: {done} из {total}", // torbox_playlist_progress
        "Still getting the link…", "Работаем над извлечением ссылки, подождите…", // online_mod online_mod_waitlink
        "{n} episodes", "серий: {n}", // lampa friends_feed_episodes
        "Couldn't save the mark. Try again.", "Не удалось сохранить отметку. Попробуйте ещё раз.", // app
        "Looking for the voice…", "Ищу озвучку…", // online_mod online_mod_variants_finding
        "The voice is gone. Searching again…", "Озвучка пропала. Ищу снова…", // app
        "Sub", "Субтитры", // lampa settings_player_subs
        "The player isn't installed.", "Плеер не найден", // lampa player_not_found
        "Playing", "Воспроизведение", // app
        "{n} ep left", "осталось {n} сер.", // app
        "{t} left", "осталось {t}", // lampa title_left
        "Watching · {n} min left", "Смотрю · осталось {n} мин", // lampa title_look
        "Watching", "Смотрю", // lampa title_look
        "all watched", "все серии просмотрены", // lampa watch_history_finished
        "{n} watched", "просмотрено: {n}", // app
        "watching E{n}", "смотрю E{n}", // app
        "TorBox is downloading it: {n} %. Try again later.", "TorBox скачивает: {n} %. Попробуйте позже.", // app
        "Can't get the link: {why}", "Не удалось извлечь ссылку: {why}", // online_mod online_mod_nolink
        "Airs tomorrow", "Выходит завтра", // app
        "Airs {day}, {date}", "Выходит {day}, {date}", // app
        "No new episodes or announcements since you last looked.", "С прошлого раза нет новых серий и анонсов.", // app
        "Do you really want to exit the application?", "Вы действительно хотите выйти из приложения?", // app
        "Kids", "Детский", // lampa account_profile_child
        "then", "потом", // app
        "up next", "дальше", // app
        "Name", "Имя", // app
        "Search the parsers by", "Искать в парсерах по", // app
        "Custom query", "Свой запрос", // app
        "Open parsers (MaxVol, Jacred)", "Открытые парсеры (MaxVol, Jacred)", // app
        "More releases with dates and voices, sometimes other titles of the same name", "Больше раздач с датами и озвучками, иногда другие фильмы с тем же названием", // app
        "default: Kinopoisk first", "по умолчанию: сначала Кинопоиск", // app
        "Kinopoisk", "Кинопоиск", // app
        "Title", "Название", // app
        "default", "по умолчанию", // app
        "Change", "Изменить", // app
        "Space", "Пробел", // app
        "On-screen keyboard", "Экранная клавиатура", // app
        "Device keyboard", "Клавиатура устройства", // app
        "Can't search now. Try again.", "Сейчас не получается искать. Повторите.", // app
        "Recent searches", "Недавние запросы", // app
        "Genres", "Жанры", // app
        "Try again", "Повторить", // app
        "Adventure", "Приключения", // lampa filter_genre_ad
        "Animation", "Мультфильм", // lampa filter_genre_mv
        "Mystery", "Детектив", // lampa filter_genre_de
        "Science fiction", "Фантастика", // lampa filter_genre_fa
        "War", "Военный", // lampa filter_genre_mi
        "Weak", "Слабо", // app
        "Start search", "Начать поиск", // lampa search_start
        "Type", "Тип", // lampa title_type
        "Rating from 8", "Рейтинг от 8", // app
        "Rating from 6", "Рейтинг от 6", // app
        "Rating from 4", "Рейтинг от 4", // app
        "Rating from 2", "Рейтинг от 2", // app
        "Rating from 1 to 3", "Рейтинг от 1 до 3", // lampa filter_rating_to
        "Rating from 3 to 6", "Рейтинг от 3 до 6", // lampa filter_rating_to
        "Rating from 6 to 8", "Рейтинг от 6 до 8", // lampa filter_rating_to
        "Rating from 8 to 9", "Рейтинг от 8 до 9", // lampa filter_rating_to
        "Nothing chosen", "Ничего не выбрано", // app
        "Children", "Детский", // lampa filter_genre_ch
        "Story", "История", // lampa filter_genre_hi
        "TMDB didn't answer. Back, and open Persons again.", "TMDB не ответил. Назад, и откройте «Персоны» снова.", // app
        "Played here and in Lampa", "Смотрели здесь и в Lampa", // app
        "Played here and in Lampa, newest first · ≡ marks one unwatched or removes it", "Смотрели здесь и в Lampa, сначала новые · ≡ отмечает непросмотренным или удаляет", // app
        "Can't load History. Back, then open it again.", "Не удалось загрузить историю. Назад, затем откройте её снова.", // app
        "in Lampa", "в Lampa", // app
        "Series page", "Страница сериала", // app
        "Mark unwatched", "Отметить как непросмотренную", // lampa episode_mark_unwatched
        "Back to the start, here and in Lampa", "Снова с начала, здесь и в Lampa", // app
        "{what} back to the start, here and in Lampa", "{what}: снова с начала, здесь и в Lampa", // app
        "Lampa's history loses it too", "Из истории Lampa тоже пропадёт", // app
        "The list is currently empty.", "На данный момент список пустой", // lampa empty_text_two
        "Argentina", "Аргентина", // lampa country_ar
        "Australia", "Австралия", // lampa country_au
        "Austria", "Австрия", // lampa country_at
        "Bahamas", "Багамские о-ва", // lampa country_bs
        "Bahrain", "Бахрейн", // lampa country_bh
        "Bangladesh", "Бангладеш", // lampa country_bd
        "Belgium", "Бельгия", // lampa country_be
        "Bolivia", "Боливия", // lampa country_bo
        "Brazil", "Бразилия", // lampa country_br
        "Bulgaria", "Болгария", // lampa country_bg
        "Canada", "Канада", // lampa country_ca
        "Chile", "Чили", // lampa country_cl
        "Colombia", "Колумбия", // lampa country_co
        "Costa Rica", "Коста-Рика", // lampa country_cr
        "Croatia", "Хорватия", // lampa country_hr
        "Cyprus", "Кипр", // lampa country_cy
        "Czech Republic", "Чехия", // lampa country_cz
        "Denmark", "Дания", // lampa country_dk
        "Dominican Republic", "Доминикана", // lampa country_do
        "Ecuador", "Эквадор", // lampa country_ec
        "Egypt", "Египет", // lampa country_eg
        "El Salvador", "Сальвадор", // lampa country_sv
        "Estonia", "Эстония", // lampa country_ee
        "Finland", "Финляндия", // lampa country_fi
        "France", "Франция", // lampa country_fr
        "Germany", "Германия", // lampa country_de
        "Greece", "Греция", // lampa country_gr
        "Guadeloupe", "Гваделупа", // lampa country_gp
        "Guatemala", "Гватемала", // lampa country_gt
        "Honduras", "Гондурас", // app
        "Hong Kong", "Гонконг", // lampa country_hk
        "Hungary", "Венгрия", // lampa country_hu
        "Iceland", "Исландия", // lampa country_is
        "India", "Индия", // lampa country_in
        "Indonesia", "Индонезия", // lampa country_id
        "Ireland", "Ирландия", // lampa country_ie
        "Israel", "Израиль", // lampa country_il
        "Italy", "Италия", // lampa country_it
        "Jamaica", "Ямайка", // lampa country_jm
        "Jordan", "Иордания", // lampa country_jo
        "Kenya", "Кения", // lampa country_ke
        "Kuwait", "Кувейт", // lampa country_kw
        "Latvia", "Латвия", // lampa country_lv
        "Lebanon", "Ливан", // lampa country_lb
        "Lithuania", "Литва", // lampa country_lt
        "Luxembourg", "Люксембург", // lampa country_lu
        "Malaysia", "Малайзия", // lampa country_my
        "Maldives", "Мальдивы", // lampa country_mv
        "Malta", "Мальта", // lampa country_mt
        "Martinique", "Мартиника", // app
        "Mauritius", "Маврикий", // lampa country_mu
        "Mexico", "Мексика", // lampa country_mx
        "Morocco", "Марокко", // lampa country_ma
        "Netherlands", "Нидерланды", // lampa country_nl
        "New Caledonia", "Новая Каледония", // app
        "New Zealand", "Новая Зеландия", // lampa country_nz
        "Nicaragua", "Никарагуа", // lampa country_ni
        "Nigeria", "Нигерия", // lampa country_ng
        "Norway", "Норвегия", // lampa country_no
        "Oman", "Оман", // lampa country_om
        "Pakistan", "Пакистан", // lampa country_pk
        "Panama", "Панама", // lampa country_pa
        "Paraguay", "Парагвай", // lampa country_py
        "Peru", "Перу", // lampa country_pe
        "Philippines", "Филиппины", // lampa country_ph
        "Poland", "Польша", // lampa country_pl
        "Portugal", "Португалия", // lampa country_pt
        "Qatar", "Катар", // lampa country_qa
        "Réunion", "Реюньон", // app
        "Romania", "Румыния", // lampa country_ro
        "Russia", "Россия", // lampa country_ru
        "Saudi Arabia", "Саудовская Аравия", // lampa country_sa
        "Serbia", "Сербия", // lampa country_rs
        "Singapore", "Сингапур", // lampa country_sg
        "Slovakia", "Словакия", // lampa country_sk
        "Slovenia", "Словения", // lampa country_si
        "South Africa", "ЮАР", // lampa country_za
        "South Korea", "Южная Корея", // lampa country_kr
        "Spain", "Испания", // lampa country_es
        "Sri Lanka", "Шри-Ланка", // lampa country_lk
        "Sweden", "Швеция", // lampa country_se
        "Switzerland", "Швейцария", // lampa country_ch
        "Taiwan", "Тайвань", // lampa country_tw
        "Thailand", "Таиланд", // lampa country_th
        "Trinidad and Tobago", "Тринидад и Тобаго", // app
        "Turkey", "Турция", // lampa country_tr
        "Ukraine", "Украина", // lampa country_ua
        "United Arab Emirates", "ОАЭ", // lampa country_ae
        "United Kingdom", "Великобритания", // lampa country_gb
        "United States", "США", // lampa country_us
        "Uruguay", "Уругвай", // lampa country_uy
        "Venezuela", "Венесуэла", // lampa country_ve
        "Vietnam", "Вьетнам", // lampa country_vn
        "For you · because you {why}", "Для вас · потому что вы {why}", // app
        "Years: {value}", "Годы: {value}", // app
        "Score: {value}", "Оценка: {value}", // app
        "Watched: {state}", "Просмотренные: {state}", // app
        "Hidden", "скрыты", // app
        "Shown", "показаны", // app
        "TMDB has no series in {genre}.", "В TMDB нет сериалов в жанре «{genre}».", // app
        "TMDB has no films in {genre}.", "В TMDB нет фильмов в жанре «{genre}».", // app
        "TMDB didn't answer. Change a filter to try again.", "TMDB не ответил. Измените фильтр и повторите.", // app
        "{service} didn't answer. Back, and open {section} again.", "{service} не ответил. Назад, и откройте «{section}» снова.", // app
        "before 1980", "до 1980", // app
        "from the {years}s", "в {years}-х", // app
        "most popular first", "сначала популярные", // app
        "newest first", "сначала новые", // app
        "best first", "сначала лучшие", // app
        "made in {country}", "страна: {country}", // app
        "scored {score} and up", "оценка от {score}", // app
        "without what you watched", "без просмотренных", // app
        "Films", "Фильмы", // lampa menu_movies
        "Born {year}", "Родился {year}", // app
        "2020s", "2020-е", // app
        "2010s", "2010-е", // app
        "2000s", "2000-е", // app
        "1990s", "1990-е", // app
        "1980s", "1980-е", // app
        "Older", "Старше", // app
        "Best rated", "Лучшие по рейтингу", // app
        "Newest", "Самые новые", // app
        "Surprise me", "Удиви меня", // app
        "Years", "Годы", // app
        "Score", "Оценка", // app
        "New digital releases", "Новые цифровые релизы", // app
        "PSS {total} MB · Java {java} · Native {native} · GPU {gpu} (5 min)", "PSS {total} МБ · Java {java} · Native {native} · GPU {gpu} (5 мин)", // app
        "{fps} frames/s, slowest {ms} ms", "{fps} кадров/с, самый долгий {ms} мс", // app
        "software drawing: no frame times", "программная отрисовка: времени кадров нет", // app
        "Measuring…", "Измеряем…", // app
        "PSS, 15 min, max {n} MB", "PSS, 15 мин, макс. {n} МБ", // app
        "CPU, 1 min, max {n} %", "CPU, 1 мин, макс. {n} %", // app
        "YummyAnime didn't answer. Back, and open it again.", "YummyAnime не ответил. Назад, и откройте снова.", // app
        "Full", "Полное", // app: ThemePreset.label, as "Medium" (garland quality_medium) reads
        "Light", "Лёгкое", // app: ThemePreset.label
        "Looking", "Смотрю", // LAMPA Android ch_look
        "Viewed", "Просмотрено", // LAMPA Android ch_viewed
        "Scheduled", "Запланировано", // LAMPA Android ch_scheduled
        "Continued", "Продолжение следует", // LAMPA Android ch_continued
        "Thrown", "Брошено", // LAMPA Android ch_thrown
        "TV Series", "Сериал", // LAMPA Android series
        "Manage sources", "Управление источниками", // app
        "Which sources the app asks: remove one, bring it back, or add your own from a plugin repository.", "Какие источники опрашивает приложение: удалите лишний, верните или добавьте свой из репозитория плагинов.", // app
        "Plugin", "Плагин", // app
        "Built in", "Встроенный", // app
        "The source's own settings. OK opens them.", "Настройки этого источника. OK открывает их.", // app
        "Remove source", "Удалить источник", // app
        "The app stops asking it. Manage sources brings it back.", "Приложение перестанет его опрашивать. Вернуть можно в «Управлении источниками».", // app
        "Plugin, version {n}", "Плагин, версия {n}", // app
        "Add a repository", "Добавить репозиторий", // app
        "Plugins, by its author's GitHub name", "Плагины, по адресу на GitHub", // app
        "Removed. OK brings it back", "Удалён. OK вернёт его", // app
        "Plugin repository. OK removes it", "Репозиторий плагинов. OK удалит его", // app
        "Remove the repository? Its installed plugins stay, without updates.", "Удалить репозиторий? Установленные из него плагины останутся, но без обновлений.", // app
        "Remove", "Удалить", // app
        "Install", "Установить", // app
        "Install again", "Установить заново", // app
        "Remove the plugin and what was entered in its settings?", "Удалить плагин и всё, что введено в его настройках?", // app
        "A plugin is someone else's program inside LampaX: it can read your TorBox key and your sign-ins. Add only a repository whose author you trust.", "Плагин — это чужая программа внутри LampaX: она может прочитать ваш ключ TorBox и входы в аккаунты. Добавляйте репозиторий, только если доверяете его автору.", // app
        "Write it as owner/repo", "Введите в виде owner/repo", // app
        "This isn't a plugin repository", "Это не репозиторий плагинов", // app
        "The repository's signature has changed: it isn't trusted any more", "Подпись репозитория изменилась: доверять ему больше нельзя", // app
        "This plugin needs a newer LampaX", "Плагину нужна более новая версия LampaX", // app
        "The same plugin from another repository is installed", "Такой плагин уже установлен из другого репозитория", // app
        "There is a source with this name already", "Источник с таким названием уже есть", // app
        "{name} doesn't answer", "{name} не отвечает", // app
        "{name}: no link for this one", "{name}: не удалось извлечь ссылку", // online_mod online_mod_nolink
        "Stopped: it closed the app", "Остановлен: из-за него закрылось приложение", // app
        "Couldn't start", "Не удалось запустить", // app
        "The download doesn't match the repository's checksum", "Загруженный файл не совпал с контрольной суммой репозитория", // app
        "Couldn't download the plugin. Try again later.", "Не удалось загрузить плагин. Попробуйте позже.", // app
        "Couldn't reach the repository", "Репозиторий не отвечает", // app
        "Update automatically", "Обновлять автоматически", // app
        "New versions of this plugin install themselves from its repository.", "Новые версии плагина устанавливаются из его репозитория сами.", // app
        "Versions", "Версии", // app
        "Version {n}", "Версия {n}", // app
        "Put another version of the plugin in place. An older one turns its automatic updates off.", "Поставить другую версию плагина. Если выбрать старую, автообновление этого плагина выключится.", // app
        "Its repository was removed", "Его репозиторий удалён", // app
        "LampaX's plugins", "Плагины LampaX", // app
        "The app's own repository", "Репозиторий приложения", // app
        "Removed", "Удалён", // app
        "The app asks it again.", "Приложение снова будет его опрашивать.", // app
        "Bring the source back", "Вернуть источник", // app
        "Hold OK on a source: its settings and versions", "Удерживайте OK на источнике: его настройки и версии", // app
        "It comes with the app and can't be removed. Its sources are turned off one by one, above.", "Он идёт вместе с приложением, удалить его нельзя. Источники из него отключаются по одному, выше.", // app
        "Interface plugins", "Плагины интерфейса", // app
        "Ratings, collections, snow and garland: turn one off, bring it back, or add your own from a plugin repository.", "Рейтинги, подборки, снег и гирлянда: отключите лишнее, верните обратно или добавьте своё из репозитория плагинов.", // app
        "Kinopoisk and IMDb", "Кинопоиск и IMDb", // app
        "Shikimori", "Шикимори", // app
        "Disable", "Отключить", // app
        "Turn on", "Включить", // app
        "Mark previous as watched", "Отметить прошлые как просмотренные", // app
        "Mark previous as unwatched", "Отметить прошлые как непросмотренные", // app
        "Excluded countries", "Исключить страны", // app
        "Without: {countries}", "Кроме: {countries}", // app
        "Popular in a country", "Популярное в стране", // app
        "Worldwide", "Во всём мире", // app
        "Home, Movies, Series, TV shows and Cartoons show what is popular in this country. OK picks, and the app starts again.", "Главная, Фильмы, Сериалы, Шоу и Мультфильмы показывают популярное в этой стране. OK выбирает, и приложение запускается заново.", // app
        "Popular in: {country}", "Популярное в стране: {country}", // app
        "Highest rated", "По рейтингу", // app
        "Most votes", "По числу оценок", // app
        "Types and genres", "Типы и жанры", // app
        "Off, the app goes by its own rules.", "Когда выключен, приложение работает по своим правилам.", // app
        "The app stops asking it. Its settings stay.", "Приложение перестаёт к нему обращаться. Его настройки остаются.", // app
        "Remove plugin", "Удалить плагин", // app
        "Hold OK on a plugin: its settings and versions", "Удерживайте OK на плагине: его настройки и версии", // app
        "It comes with the app and can't be removed.", "Он идёт вместе с приложением, удалить его нельзя.", // app
        "There is a plugin with this name already", "Плагин с таким названием уже есть", // app
        };
        for (int i = 0; i < rows.length; i += 2) RU.put(rows[i], rows[i + 1]);
    }
}
