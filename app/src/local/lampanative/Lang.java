package local.lampanative;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The interface language, as Lampa keeps it: Storage 'language' (core/lang.js), picked in Settings → Interface →
 * Interface language (services/settings.js, interaction/lang.js) and applied by starting the app again. The app's texts
 * are written in English; in Russian each is shown as the reference's own ru string for it: Lampa's src/lang/ru.js and
 * the plugins' Lang.add / {ru, en} strings (online_mod.js ~21171, torbox-lampa-plugin.js ~4396, snow.js, garland.js).
 * Each row below names the key it comes from. A text the reference has no string for stays English.
 */
final class Lang {
    // meta.js languages, in its order; only the two whose strings the app carries (the plugins' rows are ru and en)
    static final Map<String, String> CODES = new LinkedHashMap<>();
    private static final Map<String, String[]> CHOICE = new HashMap<>(); // lang_choice_title, lang_choice_subtitle
    static {
        CODES.put("ru", "Русский");
        CODES.put("en", "English");
        CHOICE.put("ru", new String[] {"Добро пожаловать", "Выберите свой язык"});
        CHOICE.put("en", new String[] {"Welcome", "Choose your language"});
    }

    // the app's default stays English (as it was); Lampa's own is 'ru'
    static String code = "en";

    static boolean ru() {
        return "ru".equals(code);
    }

    // dates in the interface language (Lampa's month_N / month_N_e strings)
    static java.util.Locale locale() {
        return ru() ? java.util.Locale.forLanguageTag("ru") : java.util.Locale.ENGLISH;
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
        if (!ru() || s == null || s.isEmpty()) return s;
        String r = RU.get(s);
        if (r != null) return r;
        int a = 0, b = s.length();
        while (a < b && !Character.isLetter(s.charAt(a))) a++;
        while (b > a && " :·,.…".indexOf(s.charAt(b - 1)) >= 0) b--;
        if (a == b || (a == 0 && b == s.length())) return s;
        r = RU.get(s.substring(a, b));
        return r == null ? s : s.substring(0, a) + r + s.substring(b);
    }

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
        "Device not authorized", "Устройство не авторизовано", // online_mod online_mod_filmix_nodevice
        "Documentary", "Документальный", // lampa filter_genre_dc
        "DOM (pretty, heavier)", "DOM (красиво, тяжелее)", // garland mode_dom
        "Dots", "Точки", // snow style_dots
        "Drama", "Драма", // lampa filter_genre_dr
        "Dub", "Озвучка", // online_mod online_mod_dub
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
        "Last year", "Прошлый год", // lampa title_last_year
        "Later", "Позже", // lampa title_wath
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
        "Popular TV shows", "Популярные сериалы", // lampa title_popular_tv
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
        "Recently added", "По дате добавления", // torbox-lampa-plugin torbox_sort_age
        "Recommendations", "Рекомендации", // lampa title_recomendations
        "Refresh list", "Обновить список", // torbox-lampa-plugin torbox_filter_refresh
        "Releases", "Релизы", // lampa menu_relises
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
        "Waiting for the code", "Ожидаем код", // online_mod online_mod_filmix_modal_wait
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
        "S", "С", // online_mod online_mod_season_short
        "E", "Е", // online_mod online_mod_episode_short
        "Interface language", "Язык интерфейса", // lampa settings_interface_lang
        "Found in {x} of {n}", "Нашли в {x} из {n}", // online_mod online_mod_variants_found
        "{k} still searching", "ещё ищут {k}", // online_mod online_mod_variants_searching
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
        };
        for (int i = 0; i < rows.length; i += 2) RU.put(rows[i], rows[i + 1]);
    }
}
