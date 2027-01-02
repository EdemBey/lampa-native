package local.lampanative;

import java.util.HashMap;
import java.util.Map;

/**
 * The interface in Ukrainian: Lang's English texts with the reference's own uk strings (Lampa's src/lang/uk.js, online_mod.js, torbox-lampa-plugin.js),
 * and the app's own translation, marked // app, where the reference has none. Loaded only when the language is chosen.
 */
final class LangUk {
    private LangUk() {}

    static final Map<String, String> TEXT = new HashMap<>();
    static {
        String[] rows = {
        "Account", "Акаунт", // lampa settings_cub_account
        "Playlist size", "Максимальна кількість для плейлиста", // app
        "How many episodes of the season go to the player around the one you pressed, as many before it as after.", "Скільки серій сезону йде до плеєра навколо натиснутої: порівну до і після.", // app
        "Unlimited", "Необмежено", // app
        "Action", "Бойовик", // lampa filter_genre_ac
        "Action & Adventure", "Бойовик та Пригоди", // lampa filter_genre_aa
        "actions and order", "дії та порядок", // app
        "Actors", "Актори", // lampa title_actors
        "Add a TOKEN to connect a subscription", "Додайте ТОКЕН для підключення передплати", // online_mod online_mod_filmix_param_add_descr
        "Add Device to Filmix", "Додати пристрій на Filmix", // online_mod online_mod_filmix_param_add_device
        "Add movies and TV shows you like to favorites to quickly find them in this section", "Додавайте фільми та серіали, які вам подобаються, до улюблених, щоб швидко знаходити їх у цьому розділі", // lampa empty_bookmark_text
        "Add TOKEN from Filmix", "Додати ТОКЕН від Filmix", // online_mod online_mod_filmix_param_add_title
        "Added", "Додано", // lampa settings_added
        "Adventures", "Пригоди", // lampa filter_genre_ad
        "Affects performance and visuals. On TV/Tizen, use Auto/Low", "Впливає на навантаження і красу. На TV/Tizen краще Авто/Низька", // app
        "Afrikaans", "Африкаанс", // lampa filter_lang_af
        "Albanian", "Албанська", // lampa filter_lang_sq
        "All", "Усі", // lampa watch_history_all
        "All sources", "Усі джерела", // app
        "Animated series", "Мультсеріали", // lampa menu_multtv
        "Anime", "Аніме", // lampa menu_anime
        "Any", "Будь-яке", // lampa torrent_parser_any_one
        "Arabic", "Арабська", // lampa filter_lang_ar
        "Armenian", "Вірменська", // lampa filter_lang_hy
        "Audio", "Аудіо", // lampa playback_info_audio
        "Audio codec", "Аудіокодек", // torbox-lampa-plugin torbox_filter_audio_codec
        "Audio language", "Мова аудіо", // torbox-lampa-plugin torbox_filter_audio_lang
        "Authorization", "Авторизація", // lampa settings_cub_signin
        "Authorization failed", "Авторизація не вдалася", // lampa network_401
        "Auto", "Авто", // lampa settings_param_subtitles_ass_mode_auto
        "Auto (recommended)", "Авто (рекомендовано)", // app
        "Auto: on TV/Tizen/mobile uses Canvas", "Авто: на TV/Tizen/мобільному вибирає Canvas", // app
        "Azerbaijani", "Азербайджанська", // lampa filter_lang_az
        "Bad", "Погано", // lampa reactions_shit
        "Balancer", "Балансер", // online_mod online_mod_balanser
        "Bashkir", "Башкирська", // lampa filter_lang_ba
        "Belarusian", "Білоруська", // lampa filter_lang_be
        "Bengali", "Бенгальська", // lampa filter_lang_bn
        "best", "найкраще", // app
        "Best", "найкраще", // app
        "Boring", "Нудно", // lampa reactions_bore
        "Bosnian", "Боснійська", // lampa filter_lang_bs
        "Budget", "Бюджет", // lampa full_budget
        "Bulgarian", "Болгарська", // lampa filter_lang_bg
        "Cancel", "Скасувати", // lampa cancel
        "Canvas (fast)", "Canvas (швидко)", // app
        "Cartoon", "Мультфільм", // lampa filter_genre_mv
        "Cartoons", "Мультфільми", // lampa menu_multmovie
        "Catalan", "Каталанська", // lampa filter_lang_ca
        "Catalog", "Каталог", // lampa title_catalog
        "Chechen", "Чеченська", // lampa filter_lang_ce
        "Chinese", "Китайська", // lampa filter_lang_zh
        "Choose player", "Вибір плеєра", // app
        "Clear", "Очистити", // lampa console_clear
        "Close", "Закрити", // lampa console_close
        "Comedy", "Комедія", // lampa filter_genre_cm
        "Continue", "Продовжити", // app
        "Continue browsing", "Продовжити перегляд", // lampa title_continue
        "Cookie for FanSerials", "Кукі для FanSerials", // online_mod online_mod_fancdn_cookie
        "Cookie for HDrezka", "Кукі для HDrezka", // online_mod online_mod_rezka2_cookie
        "Copy link", "Скопіювати посилання", // lampa copy_link_buffer
        "copy link", "Скопіювати посилання", // lampa copy_link_buffer
        "Countries", "Країни", // lampa full_countries
        "Country", "Країна", // lampa title_country
        "Crime", "Кримінал", // lampa filter_genre_cr
        "Croatian", "Хорватська", // lampa filter_lang_hr
        "Czech", "Чеська", // lampa filter_lang_cs
        "Danish", "Дацька", // lampa filter_lang_da
        "date of release", "Дата релізу", // lampa full_date_of_release
        "Days left", "Залишилось днів", // lampa full_episode_days_left
        "Default video quality", "Якість відео за замовчуванням", // lampa settings_player_quality
        "Preferred video quality for viewing", "Переважна якість відео для перегляду", // lampa settings_player_quality_descr
        "Detective", "Детектив", // lampa filter_genre_de
        "Documentary", "Документальний", // lampa filter_genre_dc
        "DOM (pretty, heavier)", "DOM (гарно, важче)", // app
        "Dots", "Крапки", // app
        "Drama", "Драма", // lampa filter_genre_dr
        "Dub", "Озвучка", // app
        "Dubbed", "Дубляж", // app
        "Dutch (Nederlands)", "Нідерландська", // lampa filter_lang_nl
        "Edit", "Редагувати", // lampa extensions_edit
        "Effect quality", "Якість ефекту", // app
        "Empty", "Пусто", // lampa empty_title
        "ends at", "Кінець о", // lampa player_time_end
        "English", "Англійська", // lampa filter_lang_en
        "Enter it at", "Введіть його на сторінці", // app
        "Enter text", "Введіть текст", // lampa search_input
        "Episode", "Серія", // app
        "episode", "Серія", // app
        "Episode not found", "Не знайшли серію", // app
        "episodes", "серій", // torbox-lampa-plugin torbox_episodes_short
        "Episodes", "Серії", // lampa title_episodes
        "Error", "Помилка", // lampa title_error
        "Error copying link", "Помилка під час копіювання посилання", // lampa copy_error
        "Estonian", "Естонська", // lampa filter_lang_et
        "Exit", "Вихід", // lampa torrent_serial_date
        "Failed to fetch link", "Неможливо отримати посилання", // online_mod online_mod_nolink
        "Fall speed", "Швидкість падіння", // app
        "Family", "Сімейний", // lampa filter_genre_fm
        "Fantasy", "Фентезі", // lampa filter_genre_fe
        "Fast", "Швидка", // app
        "Favorites", "Вибране", // lampa settings_input_links
        "Fiction", "Фантастика", // lampa filter_genre_fa
        "Fill cookie for FanSerials", "Заповнити кукі для FanSerials", // online_mod online_mod_fancdn_fill_cookie
        "Film not found", "Не знайшли фільм", // app
        "Filter", "Фільтр", // lampa title_filter
        "Addresses", "Адреси", // app
        "Key lookup", "Пошук ключів", // app
        "Rows", "Ряди", // app
        "Skip marks", "Мітки пропуску", // app
        "Sync", "Синхронізація", // app
        "Drive merge rules", "Правила злиття з Google Диском", // app
        "Service addresses", "Адреси сервісів", // app
        "Rows of Home and sections", "Ряди головної та розділів", // app
        "AniSkip and TheIntroDB", "AniSkip і TheIntroDB", // app
        "Finnish", "Фінська", // lampa filter_lang_fi
        "Fix video stream for HDrezka", "Фікс відеопотоку для HDrezka", // online_mod online_mod_rezka2_fix_stream
        "Flag", "Позначити", // lampa torrent_parser_label_title
        "Flake size", "Розмір сніжинок", // app
        "Flake type", "Тип сніжинок", // app
        "Flakes", "Сніжинки", // app
        "For example: nxjekeb57385b", "Наприклад: nxjekeb57385b", // online_mod online_mod_filmix_param_placeholder
        "For full functions, play it in DDD Player Plus.", "Для повного функціоналу дивіться в DDD Player Plus.", // app
        "Forget the picked title", "Скинути вибраний тайтл", // app
        "Free", "Безкоштовно", // lampa extensions_price_free
        "French", "Французька", // lampa filter_lang_fr
        "from", "з", // app
        "Galician", "Галісійська", // lampa filter_lang_gl
        "Garland", "Гірлянда", // app
        "Garland on screens", "Гірлянда на екранах", // app
        "Genre", "Жанр", // lampa full_genre
        "Georgian", "Грузинська", // lampa filter_lang_ka
        "German", "Німецька", // lampa filter_lang_de
        "Golden 2000s", "Золоті 2000-ті", // lampa title_best_of_2000
        "Great", "Супер", // lampa reactions_fire
        "Greek", "Грецька", // lampa filter_lang_el
        "Guarani", "Гуарані", // lampa filter_lang_gn
        "Hebrew", "Іврит", // lampa filter_lang_he
        "High", "Висока", // lampa settings_param_poster_quality_high
        "Highly rated", "З високим рейтингом", // lampa title_hight_voite
        "Hindi", "Хінді", // lampa filter_lang_hi
        "History", "Історія", // lampa menu_history
        "Hits of the 2010s", "Хіти 2010-х", // lampa title_best_of_2010
        "hold OK", "утрим. OK", // app
        "Home", "Головна", // lampa title_main
        "Home / Movies / Series / Categories", "Головна / Фільми / Серіали / Категорії", // app
        "Home / Movies / TV Shows / Categories (hidden in player and overlays)", "Головна / Фільми / Серіали / Категорії (у плеєрі та оверлеях ховається)", // app
        "Horror", "Жахи", // lampa filter_genre_ho
        "Huge", "Величезні", // app
        "Humor of the 2010s", "Гумор 2010-х", // lampa title_comedy_of_2010
        "Hungarian", "Угорська", // lampa filter_lang_hu
        "Icelandic", "Ісландська", // lampa filter_lang_is
        "In detail", "Детально", // lampa full_detail
        "Indonesian", "Індонезійська", // lampa filter_lang_id
        "Information", "Інформація", // lampa menu_about
        "Install DDD Player Plus", "Встановити DDD Player Plus", // app
        "Interesting", "Цікаво", // lampa reactions_think
        "Interface", "Інтерфейс", // lampa settings_main_interface
        "Irish", "Ірландська", // lampa filter_lang_ga
        "It's empty here", "Тут порожньо", // lampa empty_title_two
        "Italian", "Італійська", // lampa filter_lang_it
        "Japan", "Японія", // lampa country_jp
        "Japanese", "Японська", // lampa filter_lang_ja
        "Kashmiri", "Кашмірі", // lampa filter_lang_ks
        "Kazakh", "Казахська", // lampa filter_lang_kk
        "KB", "КБ", // lampa size_kb
        "Kirghiz", "Киргизька", // lampa filter_lang_ky
        "Korean", "Корейська", // lampa filter_lang_ko
        "Kurdish", "Курдська", // lampa filter_lang_ku
        "Large", "Великі", // lampa settings_param_subtitles_size_bigger
        "Cartoon series: popular", "Мультсеріали: популярне", // app
        "Cartoon series: new", "Мультсеріали: нове", // app
        "Cartoon series: highly rated", "Мультсеріали: високий рейтинг", // app
        "Last year", "Минулий рік", // lampa title_last_year
        "Later", "Пізніше", // lampa title_wath
        "Bookmarks", "Закладки", // lampa title_book
        "Like", "Подобається", // lampa title_like
        "Browsing history", "Історія переглядів", // lampa title_history
        "Status", "Статус", // lampa settings_cub_status
        "Latvian", "Латишська", // lampa filter_lang_lv
        "Laughter of the 2000s", "Сміх 2000-х", // lampa title_comedy_of_2000
        "Leechers", "Качають", // lampa torrent_item_grabs
        "Link copied to clipboard", "Посилання скопійоване в буфер обміну", // lampa copy_secuses
        "Links", "Посилання", // lampa settings_server_links
        "Lithuanian", "Литовська", // lampa filter_lang_lt
        "Loading", "Завантаження", // lampa loading
        "Login", "Логін", // lampa settings_server_login
        "Looking for your voice", "Шукаю вашу озвучку", // app
        "Low", "Низьке", // lampa settings_param_poster_quality_low
        "Macedonian", "Македонська", // lampa filter_lang_mk
        "Maltese", "Мальтійська", // lampa filter_lang_mt
        "Maori", "Маорі", // lampa filter_lang_mi
        "Mark as unwatched", "Позначити як непереглянуте", // lampa episode_mark_unwatched
        "Mark as watched", "Позначити як переглянуте", // lampa episode_mark_watched
        "Torrents", "Торренти", // lampa menu_torrents
        "Mbps", "Мбіт/с", // lampa torrent_item_mb
        "Medium", "Середнє", // app
        "Melodrama", "Мелодрама", // lampa filter_genre_md
        "Military", "Військовий", // lampa filter_genre_mi
        "min", "хв", // app
        "Mirror for HDrezka", "Дзеркало для HDrezka", // online_mod online_mod_rezka2_mirror
        "Mixed", "Змішані", // app
        "Modern Classics", "Сучасна класика", // lampa title_best_of_2015
        "Modern Comedies", "Сучасні комедії", // lampa title_comedy_of_2015
        "Mongolian", "Монгольська", // lampa filter_lang_mn
        "More", "Ще", // lampa more
        "Move down", "Нижче", // app
        "Move to the top", "Зробити першим", // app
        "Move up", "Вище", // app
        "Movies", "Фільми", // lampa menu_movies
        "Music", "Музика", // lampa filter_genre_mu
        "Nepali", "Непальська", // lampa filter_lang_ne
        "New", "Новинки", // lampa title_new
        "New this year", "Новинки цього року", // lampa title_new_this_year
        "News", "Новини", // lampa filter_genre_nw
        "Nice", "Непогано", // lampa reactions_nice
        "No episode", "Немає серії", // app
        "No film", "Немає фільму", // app
        "No playable sources for this episode", "У цієї серії немає доступних джерел", // app
        "No torrents found", "Торренти не знайдені", // torbox-lampa-plugin torbox_empty_list
        "No results for the selected filters", "Нічого не знайдено за вибраними фільтрами", // torbox-lampa-plugin torbox_empty_filters
        "Norwegian", "Норвезька", // lampa filter_lang_no
        "Not specified", "Не вказано", // lampa settings_cub_not_specified
        "Notifications", "Повідомлення", // lampa title_notice
        "now", "зараз", // lampa watch_history_now
        "Off", "Вимк.", // app
        "On", "Увімк.", // app
        "Ongoings", "Онгоїнги", // lampa title_ongoing
        "Online", "Онлайн", // online_mod online_mod_title
        "Online Mod", "Онлайн Мод", // online_mod online_mod_title_full
        "open / play", "розгорнути / дивитися", // app
        "Open the source", "Відкрити джерело", // app
        "Original", "Оригінал", // lampa settings_param_torrent_lang_orig
        "Original language", "Мова оригіналу", // lampa title_language
        "Other", "Інше", // lampa settings_main_rest
        "Password", "Пароль", // lampa settings_cub_password
        "Persian", "Персидська", // lampa filter_lang_fa
        "Persons", "Особи", // lampa title_persons
        "Pick the title", "Вибрати тайтл", // app
        "Play", "Грати", // lampa settings_infuse_launch_play
        "Player", "Плеєр", // lampa settings_main_player
        "Polish", "Польська", // lampa filter_lang_pl
        "Popular", "Популярне", // lampa title_popular
        "Popular films", "Популярні фільми", // lampa title_popular_movie
        "Popular series", "Популярні серіали", // lampa title_popular_tv
        "Popular TV shows", "Популярні шоу", // app
        "Portuguese", "Португальська", // lampa filter_lang_pt
        "Prefer MP4 stream", "Віддавати перевагу потіку MP4", // online_mod online_mod_prefer_mp4
        "Prefer stream over HTTP", "Віддавати перевагу потіку по HTTP", // online_mod online_mod_prefer_http
        "Preparing playlist", "Підготовка плейлиста", // app
        "Producer", "Режисер", // lampa title_producer
        "Production", "Виробництво", // lampa full_production
        "Profile", "Профіль", // lampa settings_cub_profile
        "Proxy server for HDrezka (Ukr)", "Проксі-сервер для HDrezka (Укр)", // online_mod online_mod_rezka2_prx_ukr
        "Proxy video stream (Ukr)", "Проксирувати відеопотік (Укр)", // online_mod online_mod_use_stream_proxy
        "Punjabi", "Пенджабська", // lampa filter_lang_pa
        "Pushto", "Пушту", // lampa filter_lang_ps
        "Quality", "Якість", // lampa torrent_parser_quality
        "Rating", "Рейтинг", // lampa title_rating
        "Reactions", "Реакції", // lampa title_reactions
        "ready", "готово", // lampa speedtest_ready
        "Reality show", "Реаліті шоу", // lampa filter_genre_rs
        "Recent episode releases", "Нещодавні виходи епізодів", // app
        "Recently added", "За датою додавання", // torbox-lampa-plugin torbox_sort_age
        "Recommendations", "Рекомендації", // lampa title_recomendations
        "Refresh list", "Оновити список", // torbox-lampa-plugin torbox_filter_refresh
        "Releases", "Релізи", // lampa menu_relises
        "Collections", "Добірки", // lampa menu_collections
        "Russian picks", "Російське", // app
        "Russian films", "Російські фільми", // app
        "Russian series", "Російські серіали", // app
        "Russian cartoons", "Російські мультфільми", // app
        "IVI", "ІВІ", // app
        "KinoPoisk", "КіноПошук", // app
        "STS", "СТС", // app
        "TNT", "ТНТ", // app
        "Reload", "Оновити", // app
        "Reload all", "Оновити всі", // app
        "Remove from history", "Видалити з історії", // lampa fav_remove_title
        "Render mode", "Режим відмальовування", // app
        "Reset default player", "Скинути плеєр за замовчуванням", // app
        "Reset filter", "Скинути фільтр", // lampa torrent_parser_reset
        "Reset filters", "Скинути фільтри", // torbox-lampa-plugin torbox_filter_reset
        "Reset timecode", "Скинути тайм-код", // lampa time_reset
        "Reset timecode for all", "Скинути тайм-код у всіх", // online_mod online_mod_timeclear_all
        "Returning series", "Онгоїнг", // lampa tv_status_returning_series
        "Returning Series", "Онгоїнг", // lampa tv_status_returning_series
        "Romance", "Романтика", // lampa title_meta_romance
        "Romanian", "Румунська", // lampa filter_lang_ro
        "Russian", "Російська", // lampa filter_lang_ru
        "Samoan", "Самоанська", // lampa filter_lang_sm
        "Schedule", "Розклад", // lampa title_timetable
        "Sci-Fi and Fantasy", "НФ та Фентезі", // lampa filter_genre_hf
        "Search", "Пошук", // lampa search
        "Season", "Сезон", // lampa full_season
        "Seasons", "Сезони", // lampa title_seasons
        "Seeders (desc)", "За сідами (спадання)", // torbox-lampa-plugin torbox_sort_seeders_desc
        "Serbian", "Сербська", // lampa filter_lang_sr
        "Series", "Серіали", // lampa menu_tv
        "Set as default", "Встановити за замовчуванням", // app
        "Settings", "Налаштування", // lampa title_settings
        "Settle grain size", "Розмір снігу на картках", // app
        "Settle on cards", "Осідання на картках", // app
        "Settle speed", "Швидкість осідання", // app
        "several matches: pick one", "кілька збігів — виберіть", // app
        "Show more", "Показати ще", // lampa show_more
        "Show Premium voices", "Показувати преміум-озвучки", // online_mod online_mod_rezka2_show_premium
        "Show snow on the details page", "Показувати сніг на сторінці деталей фільму/серіалу", // app
        "Sign in", "Увійти", // lampa settings_cub_signin_button
        "Sign out", "Вийти з облікового запису", // lampa settings_cub_logout
        "Similar", "Подібні", // lampa title_similar
        "Simpler shake-off on fast scrolling", "Спрощувати струшування під час швидкого гортання", // app
        "Sinhalese", "Сінгальська", // lampa filter_lang_si
        "Size (asc)", "За розміром (зростання)", // torbox-lampa-plugin torbox_sort_size_asc
        "Size (desc)", "За розміром (спадання)", // torbox-lampa-plugin torbox_sort_size_desc
        "Size of the grains of snow settling on cards (applies to new grains)", "Розмір зерен снігу, що осідає на картках (нові зерна)", // app
        "Slovak", "Словацька", // lampa filter_lang_sk
        "Slovenian", "Словенська", // lampa filter_lang_sl
        "Slow", "Повільна", // app
        "Small", "Маленькі", // lampa settings_param_subtitles_size_small
        "Snow", "Сніг", // app
        "Snow density", "Густота снігу", // app
        "Snow inside cards", "Сніг у картці", // app
        "Snow on screens", "Сніг на екранах", // app
        "Soap opera", "Мильна опера", // lampa filter_genre_op
        "Somali", "Сомалійська", // lampa filter_lang_so
        "Sort", "Сортувати", // lampa filter_sorted
        "Sources:", "Джерел:", // app
        "Spanish", "Іспанська", // lampa filter_lang_es
        "Specify title", "Вказати назву", // lampa filter_set_name
        "Subtitles", "Субтитри", // lampa settings_player_subs
        "Swahili", "Суахілі", // lampa filter_lang_sw
        "Swedish", "Шведська", // lampa filter_lang_sv
        "Tags", "Теги", // lampa full_keywords
        "Tajik", "Таджицька", // lampa filter_lang_tg
        "Talk show", "Ток шоу", // lampa filter_genre_tc
        "Block LGBT content", "Блокувати ЛГБТ контент", // lampa settings_lgbt_content_block
        "Content Restricted", "Контент обмежений", // lampa dmca_title_lgbt
        "Hide anime and cartoons in Movies and Series", "Не показувати аніме та мультфільми в категоріях Фільми та Серіали", // app
        "Exit by pressing Back twice", "Вихід подвійним натисканням «Назад»", // app
        "On: the second Back in the Exit window closes the app. Off: it closes the window.", "Увімкнено: друге «Назад» у вікні виходу закриває застосунок. Вимкнено: закриває саме вікно.", // app
        "TV shows", "Шоу", // app
        "Tamil", "Тамільська", // lampa filter_lang_ta
        "Tatar", "Татарська", // lampa filter_lang_tt
        "TB", "ТБ", // lampa size_tb
        "Testing", "тестування", // lampa speedtest_test
        "Thai", "Тайська", // lampa filter_lang_th
        "The cap falls as one piece, without scattering. Needed on a TV; can be turned off on a computer", "Шапка падає одним шматком, без розсипання. Потрібно на ТБ; на комп'ютері можна вимкнути", // app
        "The list is currently empty", "На даний момент список порожній", // lampa empty_text_two
        "The source has no such episode", "У джерела немає цієї серії", // app
        "The source has no such film", "У джерела немає цього фільму", // app
        "This week", "На цьому тижні", // lampa title_this_week
        "Thriller", "Трилер", // lampa filter_genre_tr
        "today", "сьогодні", // lampa watch_history_today
        "Today", "сьогодні", // lampa watch_history_today
        "Today in trend", "Сьогодні у тренді", // lampa title_trend_day
        "Top", "У топі", // lampa title_in_top
        "tracker", "Трекер", // lampa torrent_parser_tracker
        "Tracker", "Трекер", // lampa torrent_parser_tracker
        "Trackers", "Трекери", // torbox-lampa-plugin torbox_info_trackers
        "Translation", "Переклад", // lampa torrent_parser_voice
        "Turkish", "Турецька", // lampa filter_lang_tr
        "Turkmen", "Туркменська", // lampa filter_lang_tk
        "TV film", "Телевізійний фільм", // lampa filter_genre_tv
        "Ukrainian", "Українська", // lampa filter_lang_uk
        "Uncheck", "Зняти позначку", // lampa torrent_parser_label_cancel_title
        "Uncheck all", "Зняти позначку у всіх", // online_mod online_mod_clearmark_all
        "Unknown", "Невідомо", // lampa player_unknown
        "Update", "Оновити", // lampa terminal_update
        "Urdu", "Урду", // lampa filter_lang_ur
        "USA", "США", // lampa country_us
        "Uzbek", "Узбецька", // lampa filter_lang_uz
        "Video codec", "Відеокодек", // torbox-lampa-plugin torbox_filter_video_codec
        "Video type", "Тип відео", // torbox-lampa-plugin torbox_filter_video_type
        "Vietnamese", "В'єтнамська", // lampa filter_lang_vi
        "Voiceover", "Озвучення", // torbox-lampa-plugin torbox_filter_translation
        "voices", "озвучок", // app
        "voices found", "озвучок знайдено", // app
        "War and Politics", "Війна та Політика", // lampa filter_genre_mp
        "Watch", "Дивитись", // lampa title_watch
        "Watch in cinemas", "Дивіться у кінозалах", // lampa title_upcoming
        "Watch in your voice", "Дивитися у вашій озвучці", // app
        "watched", "переглянуто", // lampa watch_history_done_one
        "Watched", "переглянуто", // lampa watch_history_done_one
        "Watching now", "Зараз дивляться", // lampa title_now_watch
        "Western", "Вестерн", // lampa filter_genre_ve
        "Where to watch", "Де дивитися", // app
        "Worth a rewatch", "Варто переглянути", // lampa title_worth_rewatch
        "Year", "Рік", // lampa torrent_parser_year
        "Yes, get out", "Так, вийти", // lampa title_out_confirm
        "Yesterday", "вчора", // lampa watch_history_yesterday
        "Yiddish", "Ідиш", // lampa filter_lang_yi
        "You have already left a reaction", "Ви вже залишили реакцію", // lampa reactions_ready
        "you watched", "ви дивилися", // app
        "Your favorites", "Ваші улюблені", // lampa empty_bookmark_title
        "Your voice was not found", "Ваша озвучка не знайшлася", // app
        "Planned", "Заплановано", // lampa tv_status_planned
        "In Production", "У виробництві", // lampa tv_status_in_production
        "Ended", "Завершено", // lampa tv_status_ended
        "Canceled", "Скасовано", // lampa tv_status_canceled
        "Pilot", "Пілотний", // lampa tv_status_pilot
        "Released", "Випущено", // lampa tv_status_released
        "Rumored", "За чутками", // lampa tv_status_rumored
        "Post Production", "Незабаром", // lampa tv_status_post_production
        "Home - TMDB", "Головна - TMDB", // app
        "Interface language", "Мова інтерфейсу", // lampa settings_interface_lang
        "Interface size", "Розмір інтерфейсу", // lampa settings_interface_size
        "By voice", "За озвучками", // app
        "By source", "За балансерами", // app
        "Voice's sources", "Балансери", // app
        "Source's actions", "Дії балансера", // app
        "By voice: one row a voice, the best quality's source first; Right lists the other sources. By source: one row a source, OK opens its voices. OK switches.", "За озвучками: рядок на озвучку, першим балансер із найкращою якістю; праворуч — інші балансери. За балансерами: рядок на балансер, OK розгортає його озвучки. OK перемикає.", // app
        "Smaller", "Менше", // lampa settings_param_interface_size_small
        "Normal", "Нормальний", // lampa settings_param_interface_size_normal
        "Bigger", "Більше", // lampa settings_param_interface_size_bigger (its English 'More' is lampa more: «Еще»)
        "Found in {x} of {n}", "Знайшли в {x} з {n}", // app
        "{k} still searching", "ще шукають {k}", // app
        "{n} more", "Ще {n}", // app
        "{b} and {n} more", "{b} і ще {n}", // app
        "Stopped at {t} of {d}", "Ви зупинилися на {t} з {d}", // app
        "Watch order", "Порядок перегляду", // app
        "Watch order · YummyAnime", "Порядок перегляду · YummyAnime", // app
        "AI recommendations · YummyAnime", "Рекомендації нейромережі · YummyAnime", // app
        "Viewer recommendations · YummyAnime", "Рекомендації глядачів · YummyAnime", // app
        "in Lampa — inside the series", "у Lampa — всередині серіалу", // app
        "Seasonal anime", "Аніме сезону", // app
        "Ongoing", "Онгоїнги", // app
        "Top 100", "Топ 100", // app
        "Random", "Випадкове", // app
        "Random anime", "Випадкове аніме", // app
        "YummyAnime: failed to load data", "YummyAnime: не вдалося отримати дані", // app
        "not found on Kodik", "немає в Kodik", // app
        "not found on TMDB", "не знайдено в TMDB", // app
        "Drawing", "Відмальовування", // app
        "Appearance", "Зовнішній вигляд", // app
        "Background", "Фон", // lampa settings_interface_background
        "The film's picture behind Home's billboard and the film page. OK switches.", "Картинка фільму за афішею на головній і на сторінці фільму. OK — перемкнути.", // app
        "Background color", "Колір фону", // app
        "The dark gradient where there is no film picture. OK picks.", "Темний градієнт там, де немає картинки фільму. OK — вибрати.", // app
        "Graphite", "Графіт", // app
        "Black", "Чорний", // app
        "Coal", "Вугілля", // app
        "Midnight", "Північ", // app
        "Indigo", "Індиго", // app
        "Violet", "Фіолетовий", // app
        "Wine", "Бордо", // app
        "Forest", "Ліс", // app
        "Teal", "Бірюза", // app
        "Amber", "Бурштин", // app
        "Cards in a row", "Карток у ряду", // app
        "How many posters fit across the screen. Auto: as the appearance sizes them. OK picks, and the app starts again with it.", "Скільки постерів вміщується по ширині екрана. Авто — як задає зовнішній вигляд. OK — вибрати, застосунок перезапуститься.", // app
        "Stats overlay", "Статистика на екрані", // app
        "Play picks", "Що запускати", // app
        "Audio languages", "Мови аудіо", // app
        "Sources", "Джерела", // app
        "Alloha token", "Токен Alloha", // app
        "Turbo domain", "Домен Turbo", // app
        "Turbo id", "ID Turbo", // app
        "TorBox key", "Ключ TorBox", // app
        "Torrent parsers", "Торент-парсери", // app
        "CUB account", "Акаунт CUB", // app
        "Speed test", "Тест швидкості", // app
        "About", "Про додаток", // lampa title_about
        "Kids mode", "Дитячий режим", // app
        "Signed in", "Вхід виконано", // app
        "Not signed in", "Вхід не виконано", // app
        "Set", "Задано", // app
        "Not set", "Не задано", // app
        "Main", "Основний", // app
        "Main profile", "Основний профіль", // app
        "Software", "Програмне", // app
        "Not run yet", "Ще не запускався", // app
        "Not reachable", "Недоступно", // app
        "Best cached", "Найкращий кешований", // app
        "Ask each time", "Питати щоразу", // app
        "{plan} · {n} torrents", "{plan} · торентів: {n}", // app
        "{code} · {n} releases", "{code} · роздач: {n}", // app
        "{n} Mbps", "{n} Мбіт/с", // app
        "Signed in to HDrezka", "Вхід у HDrezka виконано", // app
        "Cookie for FanSerials filled", "Кукі для FanSerials заповнено", // app
        "TorBox key forgotten", "Ключ TorBox видалено", // app
        "TorBox key saved", "Ключ TorBox збережено", // app
        "Signed in to Filmix", "Вхід у Filmix виконано", // app
        "Asking CUB…", "Питаємо CUB…", // app
        "Couldn't save it: ", "Не вдалося зберегти: ", // app
        "CUB doesn't answer. Try again later.", "CUB не відповідає. Спробуйте пізніше.", // app
        "OK adds or removes one.", "OK додає або прибирає мову.", // app
        "Lampa uses the main one unless switched there", "Lampa використовує основний, доки його не змінять там", // app
        "History leaves Home; CUB keeps it, and Lampa stays signed in", "Історія зникає з головної; CUB зберігає її, а Lampa лишається в акаунті", // app
        "GPU (default): smoothest scrolling, ~10% of a core on the UI thread. Software: about a third of the memory, but ~90% of a core while scrolling. OK switches and restarts the app.", "GPU (за замовчуванням): найплавніше прокручування, ~10% ядра в потоці інтерфейсу. Програмне: приблизно третина пам'яті, але ~90% ядра під час прокручування. OK перемикає і перезапускає застосунок.", // app
        "Full: shadows, every 1 dp edge, and the billboard over Home's rows. Medium: the same without the billboard and its backdrop: the rows start under the head bar. Light: flat cards, no edges, no gradients or shadows: the lighter one to scroll. OK picks, and the app starts again with it (as Drawing does).", "Повне: тіні, усі межі в 1 dp і білборд над рядами головної. Середнє: те саме без білборда і його фону: ряди починаються під верхньою панеллю. Легке: пласкі картки, без меж, градієнтів і тіней: прокручується найлегше. OK вибирає, і застосунок запускається заново (як при зміні відмальовування).", // app
        "The HDrezka account its sources play with: the site asks for one. OK signs out.", "Акаунт HDrezka, з яким грають його джерела: сайт вимагає вхід. OK виходить з акаунта.", // app
        "The HDrezka account its sources play with: the site asks for one. OK asks for the login and password.", "Акаунт HDrezka, з яким грають його джерела: сайт вимагає вхід. OK питає логін і пароль.", // app
        "The site's login and password are asked and sent once, not stored.", "Логін і пароль сайту запитуються і надсилаються один раз, не зберігаються.", // app
        "The Filmix account its sources play with; without one they play at 480p. The token is sent without encryption: the service only speaks plain http. OK adds a device by a code, or a token, or signs out.", "Акаунт Filmix, з яким грають його джерела; без нього вони грають у 480p. Токен надсилається без шифрування: сервіс працює лише по http. OK додає пристрій за кодом чи токеном або виходить з акаунта.", // app
        "Your own Alloha API token: Alloha is searched with it in Alloha's own API instead of the players list. It shows in the player's links. OK enters it; empty forgets it.", "Ваш власний API-токен Alloha: Alloha шукається з ним у власному API Alloha, а не в списку плеєрів. Його видно в посиланнях плеєра. OK вводить його; порожній — забути.", // app
        "Your own obrut subdomain, for example 1a2b3c4d. With Turbo id set, Turbo opens titles on your own link by their Kinopoisk or IMDb id. OK enters it; empty forgets it.", "Ваш власний піддомен obrut, наприклад 1a2b3c4d. Якщо задано ID Turbo, Turbo відкриває назви за вашим посиланням, за їхніми id Кінопошуку або IMDb. OK вводить його; порожній — забути.", // app
        "Your own obrut id as it stands in your link (.../embed/<id>/content/...). OK enters it; empty forgets it.", "Ваш власний id obrut, як він стоїть у вашому посиланні (.../embed/<id>/content/...). OK вводить його; порожній — забути.", // app
        "Memory, CPU and frames in the top right corner.", "Пам'ять, процесор і кадри у правому верхньому куті.", // app
        "OK downloads from Cloudflare for 8 seconds over 4 connections: the speed this TV gets from the internet, the line and the Wi-Fi together.", "OK качає з Cloudflare 8 секунд у 4 з'єднання: швидкість, яку цей телевізор отримує з інтернету, лінія та Wi-Fi разом.", // app
        "Lampa's account: your history on Home and in Lampa, My list, marks and grades. OK signs in with a code.", "Акаунт Lampa: ваша історія на головній і в Lampa, Мій список, позначки та оцінки. OK виконує вхід за кодом.", // app
        "Lampa's account: your history on Home and in Lampa, My list, marks and grades. OK signs out.", "Акаунт Lampa: ваша історія на головній і в Lampa, Мій список, позначки та оцінки. OK виходить з акаунта.", // app
        "Whose history, marks and grades: CUB keeps them per profile, as Lampa. OK picks another.", "Чия історія, позначки та оцінки: CUB зберігає їх за профілями, як і Lampa. OK вибирає інший.", // app
        "The TorBox account: its plan and the torrents in it.", "Акаунт TorBox: його тариф і торенти в ньому.", // app
        "Your own TorBox API key: torrents play straight from Torrentio and TorBox. Without it DDD gets the torrent's magnet. OK enters it; empty forgets it.", "Ваш власний API-ключ TorBox: торенти грають напряму з Torrentio і TorBox. Без ключа DDD отримує magnet торента. OK вводить ключ; порожній — забути.", // app
        "With your TorBox key: also search the public Jackett parsers MaxVol and Jacred, as the TorBox plugin does (more releases, with dates and voices, but also other titles of the same Russian name). Off: Torrentio only.", "З вашим ключем TorBox: шукати ще й у публічних парсерах Jackett MaxVol і Jacred, як робить плагін TorBox (більше роздач, з датами й озвучками, але й інші фільми з тією ж російською назвою). Вимк.: лише Torrentio.", // app
        "Also search Comet, a Stremio addon like Torrentio (cometfortheweebs.midnightignite.me): more releases; your TorBox key goes to it too. Off: Torrentio only.", "Шукати ще й у Comet, додатку Stremio на зразок Torrentio (cometfortheweebs.midnightignite.me): більше роздач; ваш ключ TorBox іде і йому. Вимк.: лише Torrentio.", // app
        "LampaX is unofficial: not made by or affiliated with Lampa or CUB. This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB. Where to watch: JustWatch.", "LampaX — неофіційний застосунок: його не створено Lampa чи CUB і він не пов'язаний з ними. Цей застосунок використовує TMDB та API TMDB, але не схвалений, не сертифікований і не підтримується TMDB. Де дивитися: JustWatch.", // app
        "Made by hand: it isn't updated from here (README, Updating)", "Збірку зроблено вручну: звідси вона не оновлюється (README, Updating)", // app
        "Best cached: a film's ▶ Play starts the biggest release TorBox has cached in your audio languages. Ask each time: the sources list.", "Найкращий кешований: ▶ Дивитись у фільму запускає найбільшу роздачу, яку TorBox тримає в кеші, вашими мовами аудіо. Питати щоразу: список джерел.", // app
        "The player set as default in Choose player. OK forgets it: Choose player asks each time again.", "Плеєр, заданий за замовчуванням у «Виборі плеєра». OK забуває його: «Вибір плеєра» знову питає щоразу.", // app
        "Sources in these languages first. OK picks them.", "Спершу джерела цими мовами. OK вибирає їх.", // app
        "Home's rows of what this country watches this week: Netflix's Top 10 series and films, and what is popular on Disney+, HBO Max, Prime Video, Apple TV and SkyShowtime there; a film page's where to watch it there. OK picks.", "Ряди головної про те, що дивляться в цій країні цього тижня: Топ-10 серіалів і фільмів Netflix та популярне на Disney+, HBO Max, Prime Video, Apple TV і SkyShowtime; на сторінці фільму — де дивитися його там. OK вибирає.", // app
        "Home shows what it watches this week, a film page where to watch it. OK picks.", "Головна показує, що там дивляться цього тижня, сторінка фільму — де це дивитися. OK вибирає.", // app
        "Falling snow, snow settling on the posters and shaken off by the focus. OK opens its settings.", "Сніг, що падає, осідає на постерах і струшується фокусом. OK відкриває його налаштування.", // app
        "A garland along the top of the screen. OK opens its settings.", "Гірлянда вздовж верху екрана. OK відкриває її налаштування.", // app
        "How many flakes fall", "Скільки сніжинок падає", // app
        "Choose the flake style.", "Вибір вигляду сніжинок.", // app
        "Applies to all styles.", "Застосовується до всіх видів.", // app
        "Speed of falling flakes.", "Швидкість руху сніжинок, що падають.", // app
        "Settling resets while scrolling.", "Під час прокручування осідання скидається.", // app
        "How fast settled \"snow dots\" accumulate (works only when settling is enabled).", "Швидкість накопичення \"снігових крапок\" (працює, лише якщо осідання увімкнено).", // app
        "Your build was made by hand (another signature), so it can't be updated from here. See README, Updating.", "Вашу збірку зроблено вручну (інший підпис), тому звідси її не можна оновити. Див. README, Updating.", // app
        "Let LampaX install apps (Fire TV: Settings > My Fire TV > Developer options > Install unknown apps), then press OK on Update again.", "Дозвольте LampaX встановлювати застосунки (Fire TV: Налаштування > Мій Fire TV > Параметри розробника > Встановлення невідомих застосунків), потім знову натисніть OK на «Оновити».", // app
        "and more", "і ще", // app
        "{v} is out", "Вийшла версія {v}", // app
        "You have {v}.", "У вас {v}.", // app
        "{size} from GitHub. OK downloads it and Fire TV asks to install. Your settings and history stay.", "{size} з GitHub. OK завантажує, і Fire TV запропонує встановити. Налаштування та історія збережуться.", // app
        "New: {notes}", "Нове: {notes}", // app
        "The first time, Fire TV asks to let LampaX install apps.", "Першого разу Fire TV запитає, чи дозволити LampaX встановлювати застосунки.", // app
        "{n} KB", "{n} КБ", // app
        "{n} MB", "{n} МБ", // app
        "MB", "МБ", // lampa size_mb
        "GB", "ГБ", // lampa size_gb
        "That isn't LampaX, so it wasn't installed.", "Це не LampaX, тому не встановлено.", // app
        "Couldn't tell who signed the download, so it wasn't installed.", "Не вдалося визначити, хто підписав завантаження, тому не встановлено.", // app
        "That isn't newer than what you have.", "Це не новіше за встановлену версію.", // app
        "Fire TV blocked the update", "Fire TV заблокував оновлення", // app
        "Not enough free space for the update.", "Недостатньо місця для оновлення.", // app
        "Couldn't install the update.", "Не вдалося встановити оновлення.", // app
        "Couldn't install the update: {m}", "Не вдалося встановити оновлення: {m}", // app
        "Downloading…", "Завантаження…", // app
        "Checking for updates…", "Перевіряю оновлення…", // app
        "Made by hand: it isn't updated from here (README, Updating).", "Збірку зроблено вручну: вона не оновлюється звідси (README, Updating).", // app
        "You have the latest version.", "У вас остання версія.", // app
        "Update {v} is out: the Update button is beside Search.", "Вийшло оновлення {v}: кнопка «Оновити» поруч із пошуком.", // app
        "Couldn't check for updates. Try again later.", "Не вдалося перевірити оновлення. Спробуйте пізніше.", // app
        " OK checks for an update now.", " OK — перевірити оновлення зараз.", // app
        "Couldn't install the update. Try again later.", "Не вдалося встановити оновлення. Спробуйте пізніше.", // app
        "No DDD Player Plus release to download.", "Немає релізу DDD Player Plus для завантаження.", // app
        "Couldn't download DDD Player Plus. Try again later.", "Не вдалося завантажити DDD Player Plus. Спробуйте пізніше.", // app
        "Already downloading.", "Уже завантажується.", // app
        "The download doesn't match GitHub's checksum, so it wasn't installed.", "Завантаження не збігається з контрольною сумою GitHub, тому не встановлено.", // app
        "Couldn't read the download, so it wasn't installed.", "Не вдалося прочитати завантаження, тому не встановлено.", // app
        "That isn't DDD Player Plus, so it wasn't installed.", "Це не DDD Player Plus, тому не встановлено.", // app
        "Couldn't download the update. Try again later.", "Не вдалося завантажити оновлення. Спробуйте пізніше.", // app
        "This TV can't ask to install the update. Use adb (README, Updating).", "Цей телевізор не може запропонувати встановити оновлення. Скористайтеся adb (README, Updating).", // app
        "DDD Player Plus is installed.", "DDD Player Plus встановлено.", // app
        "LampaX is updated to {v}", "LampaX оновлено до {v}", // app
        "LampaX is updated. Open it again.", "LampaX оновлено. Відкрийте його знову.", // app
        "Sign in to CUB", "Вхід у CUB", // app
        "Sign in: a code on screen, entered on the phone", "Увійти: код на екрані, ввести на телефоні", // app
        "Connected. Press to sign out", "Підключено. Натисніть, щоб вийти", // app
        "Open on your phone and enter the code:", "Відкрийте на телефоні та введіть код:", // app
        "Google Drive connected", "Google Диск підключено", // app
        "Google Drive disconnected", "Google Диск відключено", // app
        "The code expired, try again", "Термін дії коду минув, спробуйте ще раз", // app
        "Google did not answer", "Google не відповів", // app
        "Google Drive", "Google Диск", // app
        "Synchronize", "Синхронізувати", // app
        "Send this device's marks and take the other devices'", "Надіслати позначки цього пристрою і забрати з інших", // app
        "Synchronizing…", "Синхронізація…", // app
        "Synchronized", "Синхронізовано", // app
        "Resume points, history, My list and marks on all your devices, through your Google Drive.", "Точки продовження, історія, «Моє» та позначки на всіх ваших пристроях через ваш Google Диск.", // app
        "On your phone, open", "На телефоні відкрийте", // app
        "Getting a code…", "Отримуємо код…", // app
        "and enter this code. Waiting for it…", "і введіть цей код. Чекаємо підтвердження…", // app
        "CUB doesn't answer. Trying again…", "CUB не відповідає. Повторюємо…", // app
        "Signed in. Which profile does Lampa use?", "Вхід виконано. Який профіль використовує Lampa?", // app
        "Couldn't save the sign-in: ", "Не вдалося зберегти вхід: ", // app
        "Not ready yet.", "Ще не готово.", // app
        "TorBox refused the key.", "TorBox не прийняв ключ.", // app
        "TorBox didn't answer.", "TorBox не відповідає.", // app
        "Torrentio unavailable.", "Torrentio недоступний.", // app
        "TorBox unavailable.", "TorBox недоступний.", // app
        "TorBox refused it.", "TorBox відмовив.", // app
        "TorBox lost it.", "TorBox втратив торент.", // app
        "No S{s}E{e} in this release.", "У цій роздачі немає S{s}E{e}.", // app
        "No video in it.", "Відеофайли не знайдені", // torbox-lampa-plugin torbox_error_no_video_files
        "No link.", "Не вдалося отримати посилання на файл", // torbox-lampa-plugin torbox_error_file_link
        "Loading sources…", "Завантажуємо джерела…", // app
        "The rest of the sources didn't load. Press Back and try again.", "Решта джерел не завантажилася. Натисніть «Назад» і повторіть.", // app
        "Can't load the sources. Press Back and try again.", "Не вдалося завантажити джерела. Натисніть «Назад» і повторіть.", // app
        "{n} found", "знайдено: {n}", // app
        "{n} of {total}", "{n} з {total}", // app
        "{n} seeders", "сидів: {n}", // app
        "Cached", "У кеші", // app
        "Not cached", "Не в кеші", // app
        "cached", "у кеші", // app
        "n/a", "н/д", // torbox-lampa-plugin torbox_not_available
        "season pack", "сезон/серіал", // torbox-lampa-plugin torbox_pack
        "{value}s ago", "{value}с тому", // torbox-lampa-plugin torbox_age_seconds
        "{value}m ago", "{value}хв тому", // torbox-lampa-plugin torbox_age_minutes
        "{value}h ago", "{value}год тому", // torbox-lampa-plugin torbox_age_hours
        "{value}d ago", "{value}д тому", // torbox-lampa-plugin torbox_age_days
        "Kodik doesn't answer", "Kodik не відповідає", // app
        "Kodik: its token could not be read from the plugin", "Kodik: не вдалося прочитати токен із плагіна", // app
        "Kodik: several titles fit this one and none is the sure one", "Kodik: підходить кілька назв, точного збігу немає", // app
        "Kodik: no link for this one", "Kodik: неможливо отримати посилання", // app
        "Kodik refused its token (HTTP {code})", "Kodik відхилив токен (HTTP {code})", // app
        "Filmix doesn't answer", "Filmix не відповідає", // app
        "Filmix: no title there is the same as this one", "Filmix: немає відповідної назви", // app
        "Filmix: not available at the copyright holders' request", "Filmix: недоступно на запит правовласників", // app
        "FanCDN doesn't answer", "FanCDN не відповідає", // app
        "AniLibria: not available at the copyright holders' request", "AniLibria: недоступно на запит правовласників", // app
        "AniLibria doesn't answer", "AniLibria не відповідає", // app
        "AniLibria: not available in your region", "AniLibria: недоступно у вашому регіоні", // app
        "Naruto Based doesn't answer", "Naruto Based не відповідає", // app
        "The site gave no cookie", "Сайт не надіслав кукі", // app
        "Authorization required FanSerials", "Потрібна авторизація FanSerials", // app
        "Enter it at https://filmix.gg/consoles in your authorized account!", "Введіть його на сторінці https://filmix.gg/consoles у вашому авторизованому обліковому записі!", // app
        "HDrezka didn't accept it", "HDrezka не прийняв дані", // app
        "HDrezka sent no session", "HDrezka не надіслав сесію", // app
        "HDrezka doesn't answer", "HDrezka не відповідає", // app
        "HDrezka needs sign-in: Settings → HDrezka", "Потрібен вхід у HDrezka: Налаштування → HDrezka", // app
        "HDrezka: this voice needs Premium", "HDrezka: цей переклад доступний лише з Premium", // app
        "HDrezka's bot check (Anubis) can't be passed by the app", "Перевірку HDrezka на бота (Anubis) застосунок пройти не може", // app
        "Sorry, this video is not available in your region", "На жаль, це відео не доступне у вашому регіоні", // online_mod online_mod_blockedlink
        "Turbo asks to confirm you are human. Choose Pass the check.", "Turbo просить підтвердити, що ви людина. Виберіть «Пройти перевірку».", // app
        "Move the cursor with the remote and press OK on the checkbox. Back closes.", "Наведіть курсор пультом і натисніть OK на прапорці. «Назад» закриває.", // app
        "Turbo: done", "Turbo: готово", // app
        "No address or id", "Відсутня адреса та/або ID балансера", // app
        "Coming up", "Скоро", // app
        "Searching", "Йде пошук", // lampa search_searching
        "Rate what you watched", "Оцініть переглянуте", // app
        "For you", "Для вас", // app
        "Can't load the home screen. Press OK to try again.", "Не вдалося завантажити головну. Натисніть OK, щоб повторити.", // app
        "New · ", "Нова серія · ", // app
        "No app here plays YouTube videos (SmartTube does).", "Немає застосунку для відтворення YouTube (підійде SmartTube).", // app
        "Sign in to CUB in Settings: what's coming comes from your history.", "Увійдіть у CUB в Налаштуваннях: розклад береться з вашої історії.", // app
        "Nothing new for the series you watch in the next four weeks.", "Нічого нового за серіалами, які ви дивитеся, у найближчі чотири тижні.", // app
        "Next episodes of the series you watch, and films from My list, for the next four weeks. The days are when an episode airs; Out once a release of it is.", "Найближчі серії серіалів, які ви дивитеся, і фільми з «Мого списку» на наступні чотири тижні. Дні — коли виходить серія; «Вийшло», коли є її реліз.", // app
        "Next episodes of the series you watch, and films from My list, for the next four weeks. The days are when an episode airs in English; {audio} audio usually follows a few days later, and Out means a release with it is there.", "Найближчі серії серіалів, які ви дивитеся, і фільми з «Мого списку» на наступні чотири тижні. Дні — коли серія виходить англійською; озвучка ({audio}) зазвичай з'являється за кілька днів, а «Вийшло» означає, що реліз із нею є.", // app
        "Waiting for a release", "Чекаємо на реліз", // app
        "Waiting for {audio}", "Чекаємо на озвучку: {audio}", // app
        "Out", "Вийшло", // app
        "Airs", "Виходить", // app
        "New episode", "Нова серія", // app
        "Out in your voice", "Вийшла у вашій озвучці", // app
        "Film", "Фільм", // app
        "Tomorrow", "Завтра", // app
        "no date yet", "дати поки немає", // app
        "or", "або", // app
        "No episodes out yet.", "Серії ще не вийшли.", // app
        "Finding a source…", "Шукаю джерело…", // app
        "The sources list", "Список джерел", // app
        "Film page", "Сторінка фільму", // app
        "Remove from My list", "Прибрати з мого списку", // app
        "Add to My list", "Додати до мого списку", // app
        "My list", "Мій список", // app
        "None", "Немає", // app
        "Mark", "Мітка", // app
        "Nothing cached: OK lists the sources", "Немає в кеші: OK відкриє список джерел", // app
        "all languages", "усі мови", // app
        "What's new", "Що нового", // app
        "Nothing since you last looked", "З минулого разу нічого нового", // app
        "{n} since you last looked", "Нових з минулого разу: {n}", // app
        "Trailer", "Трейлер", // app
        "Wiki", "Вікі", // app
        "A: the name always · aA: under the focus · a: never", "A: назва завжди · aA: під фокусом · a: ніколи", // app
        "Director", "Режисер", // lampa title_producer
        "OK on the photo", "натисніть OK на фото", // app
        "TMDB didn't answer. Back, and {again} again.", "TMDB не відповів. Поверніться назад і знову {again}.", // app
        "Follow", "Підписатися", // lampa title_subscribe
        "Nothing cached in {langs}: ▶ Play lists the sources", "Немає в кеші ({langs}): ▶ «Грати» відкриє список джерел", // app
        "Plays", "Запустить", // app
        "Marked: {name}", "Мітка: {name}", // app
        "TMDB's, under the cast", "Від TMDB, під акторами", // app
        "Lampa's Bookmarks, its Later too", "Закладки Lampa, зокрема «Пізніше»", // app
        "No mark", "Без мітки", // app
        "Back in Continue browsing while it's being watched", "Повернеться у «Продовжити перегляд», поки його дивляться", // app
        "Finish later", "Додивитися пізніше", // app
        "Out of Continue browsing, into its own row", "Піде з «Продовжити перегляд» у свій ряд", // app
        "Not interested", "Не цікаво", // app
        "Out of Continue browsing until a new episode", "Піде з «Продовжити перегляд» до нової серії", // app
        "Out of Continue browsing", "Піде з «Продовжити перегляд»", // app
        "Watched it", "Уже дивився", // app
        "Loved", "Супер", // lampa reactions_fire
        "Good", "Непогано", // lampa reactions_nice
        "Didn't watch / not mine", "Не дивився / не моє", // app
        "Films like it first in For you", "Схожі фільми першими у «Для вас»", // app
        "Films like it in For you", "Схожі фільми у «Для вас»", // app
        "Watched, no effect on suggestions", "Переглянуто, на добірку не впливає", // app
        "Fewer films like it", "Менше таких фільмів", // app
        "Off Rate what you watched, no effect on suggestions", "Зникає з «Оцініть переглянуте», на добірку не впливає", // app
        "Wikipedia: {name}", "Вікіпедія: {name}", // app
        "Nothing found", "На ваш запит нічого не знайдено", // lampa search_nofound
        "Wikipedia didn't answer. Back, and try again.", "Вікіпедія не відповіла. Поверніться назад і спробуйте знову.", // app
        "No text in this article.", "У цій статті немає тексту.", // app
        "Saving…", "Зберігаю…", // app
        "CUB didn't take it. Try again.", "CUB не прийняв. Спробуйте ще раз.", // app
        "Searching {name}…", "Йде пошук у {name}…", // app
        "Can't reach {name}. Pick another Balancer, or press Back.", "{name} не відповідає. Виберіть інший Балансер або натисніть «Назад».", // app
        "Can't reach {name}", "{name} не відповідає", // app
        "On request ({query}) nothing found on {name}.", "На запит ({query}) немає результатів на {name}.", // app
        "Pass the check", "Пройти перевірку", // app
        "Torrents through your TorBox key", "Торенти через ваш ключ TorBox", // app
        "Torrents: a magnet to the player", "Торенти: magnet у плеєр", // app
        "Can't get the link. Try another one.", "Неможливо отримати посилання. Спробуйте інше.", // app
        "Can't get the link. Try again.", "Неможливо отримати посилання. Спробуйте ще раз.", // app
        "Nothing found on {name}.", "На {name} нічого не знайдено.", // app
        "Getting the link…", "Отримую посилання…", // app
        "Preparing the episode list…", "Готуємо список серій…", // torbox-lampa-plugin torbox_playlist_preparing
        "Preparing the episode list: {done} of {total}", "Готуємо список серій: {done} з {total}", // torbox_playlist_progress
        "Still getting the link…", "Працюємо над отриманням посилання, зачекайте…", // app
        "{n} episodes", "серій: {n}", // app
        "Couldn't save the mark. Try again.", "Не вдалося зберегти позначку. Спробуйте ще раз.", // app
        "Looking for the voice…", "Шукаю озвучку…", // app
        "The voice is gone. Searching again…", "Озвучка зникла. Шукаю знову…", // app
        "Sub", "Субтитри", // lampa settings_player_subs
        "The player isn't installed.", "Плеєр не знайдено", // lampa player_not_found
        "Playing", "Відтворення", // app
        "{n} ep left", "залишилось {n} сер.", // app
        "{t} left", "залишилось {t}", // app
        "Watching · {n} min left", "Дивлюся · залишилось {n} хв", // app
        "Watching", "Дивлюся", // lampa title_look
        "all watched", "усі серії переглянуто", // lampa watch_history_finished
        "{n} watched", "переглянуто: {n}", // app
        "watching E{n}", "дивлюся E{n}", // app
        "TorBox is downloading it: {n} %. Try again later.", "TorBox завантажує: {n} %. Спробуйте пізніше.", // app
        "Can't get the link: {why}", "Неможливо отримати посилання: {why}", // app
        "Airs tomorrow", "Виходить завтра", // app
        "Airs {day}, {date}", "Виходить {day}, {date}", // app
        "No new episodes or announcements since you last looked.", "З минулого разу немає нових серій та анонсів.", // app
        "Do you really want to exit the application?", "Ви дійсно хочете вийти із застосунку?", // app
        "Kids", "Дитячий", // lampa account_profile_child
        "then", "потім", // app
        "up next", "далі", // app
        "Name", "Ім'я", // app
        "Search the parsers by", "Шукати в парсерах за", // app
        "Custom query", "Свій запит", // app
        "Open parsers (MaxVol, Jacred)", "Відкриті парсери (MaxVol, Jacred)", // app
        "More releases with dates and voices, sometimes other titles of the same name", "Більше роздач з датами й озвучками, іноді інші фільми з тією ж назвою", // app
        "default: Kinopoisk first", "за замовчуванням: спершу Кінопошук", // app
        "Kinopoisk", "Кінопошук", // app
        "Title", "Назва", // app
        "default", "за замовчуванням", // app
        "Change", "Змінити", // app
        "Space", "Пробіл", // app
        "On-screen keyboard", "Екранна клавіатура", // app
        "Device keyboard", "Клавіатура пристрою", // app
        "Can't search now. Try again.", "Зараз не вдається шукати. Повторіть.", // app
        "Recent searches", "Нещодавні запити", // app
        "Genres", "Жанри", // app
        "Try again", "Повторити", // app
        "Adventure", "Пригоди", // lampa filter_genre_ad
        "Animation", "Мультфільм", // lampa filter_genre_mv
        "Mystery", "Детектив", // lampa filter_genre_de
        "Science fiction", "Фантастика", // lampa filter_genre_fa
        "War", "Військовий", // lampa filter_genre_mi
        "Weak", "Слабко", // app
        "Start search", "Розпочати пошук", // lampa search_start
        "Type", "Тип", // lampa title_type
        "Rating from 8", "Рейтинг від 8", // app
        "Rating from 6", "Рейтинг від 6", // app
        "Rating from 4", "Рейтинг від 4", // app
        "Rating from 2", "Рейтинг від 2", // app
        "Rating from 1 to 3", "Рейтинг від 1 до 3", // app
        "Rating from 3 to 6", "Рейтинг від 3 до 6", // app
        "Rating from 6 to 8", "Рейтинг від 6 до 8", // app
        "Rating from 8 to 9", "Рейтинг від 8 до 9", // app
        "Nothing chosen", "Нічого не вибрано", // app
        "Children", "Дитячий", // lampa filter_genre_ch
        "Story", "Історія", // lampa filter_genre_hi
        "TMDB didn't answer. Back, and open Persons again.", "TMDB не відповів. Назад, і відкрийте «Особи» знову.", // app
        "Played here and in Lampa", "Дивилися тут і в Lampa", // app
        "Played here and in Lampa, newest first · ≡ marks one unwatched or removes it", "Дивилися тут і в Lampa, спершу нові · ≡ позначає непереглянутим або видаляє", // app
        "Can't load History. Back, then open it again.", "Не вдалося завантажити історію. Назад, потім відкрийте її знову.", // app
        "in Lampa", "у Lampa", // app
        "Series page", "Сторінка серіалу", // app
        "Mark unwatched", "Позначити як непереглянуте", // lampa episode_mark_unwatched
        "Back to the start, here and in Lampa", "Знову з початку, тут і в Lampa", // app
        "{what} back to the start, here and in Lampa", "{what}: знову з початку, тут і в Lampa", // app
        "Lampa's history loses it too", "З історії Lampa теж зникне", // app
        "The list is currently empty.", "На даний момент список порожній", // lampa empty_text_two
        "Argentina", "Аргентина", // lampa country_ar
        "Australia", "Австралія", // lampa country_au
        "Austria", "Австрія", // lampa country_at
        "Bahamas", "Багамські острови", // lampa country_bs
        "Bahrain", "Бахрейн", // lampa country_bh
        "Bangladesh", "Бангладеш", // lampa country_bd
        "Belgium", "Бельгія", // lampa country_be
        "Bolivia", "Болівія", // lampa country_bo
        "Brazil", "Бразилія", // lampa country_br
        "Bulgaria", "Болгарія", // lampa country_bg
        "Canada", "Канада", // lampa country_ca
        "Chile", "Чилі", // lampa country_cl
        "Colombia", "Колумбія", // lampa country_co
        "Costa Rica", "Коста-Рика", // lampa country_cr
        "Croatia", "Хорватія", // lampa country_hr
        "Cyprus", "Кіпр", // lampa country_cy
        "Czech Republic", "Чехія", // lampa country_cz
        "Denmark", "Данія", // lampa country_dk
        "Dominican Republic", "Домініканська Республіка", // lampa country_do
        "Ecuador", "Еквадор", // lampa country_ec
        "Egypt", "Єгипет", // lampa country_eg
        "El Salvador", "Сальвадор", // lampa country_sv
        "Estonia", "Естонія", // lampa country_ee
        "Finland", "Фінляндія", // lampa country_fi
        "France", "Франція", // lampa country_fr
        "Germany", "Німеччина", // lampa country_de
        "Greece", "Греція", // lampa country_gr
        "Guadeloupe", "Гваделупа", // lampa country_gp
        "Guatemala", "Гватемала", // lampa country_gt
        "Honduras", "Гондурас", // app
        "Hong Kong", "Гонконг", // lampa country_hk
        "Hungary", "Угорщина", // lampa country_hu
        "Iceland", "Ісландія", // lampa country_is
        "India", "Індія", // lampa country_in
        "Indonesia", "Індонезія", // lampa country_id
        "Ireland", "Ірландія", // lampa country_ie
        "Israel", "Ізраїль", // lampa country_il
        "Italy", "Італія", // lampa country_it
        "Jamaica", "Ямайка", // lampa country_jm
        "Jordan", "Йорданія", // lampa country_jo
        "Kenya", "Кенія", // lampa country_ke
        "Kuwait", "Кувейт", // lampa country_kw
        "Latvia", "Латвія", // lampa country_lv
        "Lebanon", "Ліван", // lampa country_lb
        "Lithuania", "Литва", // lampa country_lt
        "Luxembourg", "Люксембург", // lampa country_lu
        "Malaysia", "Малайзія", // lampa country_my
        "Maldives", "Мальдіви", // lampa country_mv
        "Malta", "Мальта", // lampa country_mt
        "Martinique", "Мартиніка", // app
        "Mauritius", "Маврикій", // lampa country_mu
        "Mexico", "Мексика", // lampa country_mx
        "Morocco", "Марокко", // lampa country_ma
        "Netherlands", "Нідерланди", // lampa country_nl
        "New Caledonia", "Нова Каледонія", // app
        "New Zealand", "Нова Зеландія", // lampa country_nz
        "Nicaragua", "Нікарагуа", // lampa country_ni
        "Nigeria", "Нігерія", // lampa country_ng
        "Norway", "Норвегія", // lampa country_no
        "Oman", "Оман", // lampa country_om
        "Pakistan", "Пакистан", // lampa country_pk
        "Panama", "Панама", // lampa country_pa
        "Paraguay", "Парагвай", // lampa country_py
        "Peru", "Перу", // lampa country_pe
        "Philippines", "Філіппіни", // lampa country_ph
        "Poland", "Польща", // lampa country_pl
        "Portugal", "Португалія", // lampa country_pt
        "Qatar", "Катар", // lampa country_qa
        "Réunion", "Реюньйон", // app
        "Romania", "Румунія", // lampa country_ro
        "Russia", "Росія", // lampa country_ru
        "Saudi Arabia", "Саудівська Аравія", // lampa country_sa
        "Serbia", "Сербія", // lampa country_rs
        "Singapore", "Сінгапур", // lampa country_sg
        "Slovakia", "Словаччина", // lampa country_sk
        "Slovenia", "Словенія", // lampa country_si
        "South Africa", "ПАР", // lampa country_za
        "South Korea", "Південна Корея", // lampa country_kr
        "Spain", "Іспанія", // lampa country_es
        "Sri Lanka", "Шрі-Ланка", // lampa country_lk
        "Sweden", "Швеція", // lampa country_se
        "Switzerland", "Швейцарія", // lampa country_ch
        "Taiwan", "Тайвань", // lampa country_tw
        "Thailand", "Таїланд", // lampa country_th
        "Trinidad and Tobago", "Тринідад і Тобаго", // app
        "Turkey", "Туреччина", // lampa country_tr
        "Ukraine", "Україна", // lampa country_ua
        "United Arab Emirates", "ОАЕ", // lampa country_ae
        "United Kingdom", "Великобританія", // lampa country_gb
        "United States", "США", // lampa country_us
        "Uruguay", "Уругвай", // lampa country_uy
        "Venezuela", "Венесуела", // lampa country_ve
        "Vietnam", "В'єтнам", // lampa country_vn
        "For you · because you {why}", "Для вас · тому що ви {why}", // app
        "Years: {value}", "Роки: {value}", // app
        "Score: {value}", "Оцінка: {value}", // app
        "Watched: {state}", "Переглянуті: {state}", // app
        "Hidden", "приховані", // app
        "Shown", "показані", // app
        "TMDB has no series in {genre}.", "У TMDB немає серіалів у жанрі «{genre}».", // app
        "TMDB has no films in {genre}.", "У TMDB немає фільмів у жанрі «{genre}».", // app
        "TMDB didn't answer. Change a filter to try again.", "TMDB не відповів. Змініть фільтр і повторіть.", // app
        "{service} didn't answer. Back, and open {section} again.", "{service} не відповів. Назад, і відкрийте «{section}» знову.", // app
        "before 1980", "до 1980", // app
        "from the {years}s", "у {years}-х", // app
        "most popular first", "спершу популярні", // app
        "newest first", "спершу нові", // app
        "best first", "спершу найкращі", // app
        "made in {country}", "країна: {country}", // app
        "scored {score} and up", "оцінка від {score}", // app
        "without what you watched", "без переглянутих", // app
        "Films", "Фільми", // lampa menu_movies
        "Born {year}", "Рік народження: {year}", // app
        "2020s", "2020-ті", // app
        "2010s", "2010-ті", // app
        "2000s", "2000-ні", // app
        "1990s", "1990-ті", // app
        "1980s", "1980-ті", // app
        "Older", "Старіші", // app
        "Best rated", "Найкращі за рейтингом", // app
        "Newest", "Найновіші", // app
        "Surprise me", "Здивуй мене", // app
        "Years", "Роки", // app
        "Score", "Оцінка", // app
        "New digital releases", "Нові цифрові релізи", // app
        "PSS {total} MB · Java {java} · Native {native} · GPU {gpu} (5 min)", "PSS {total} МБ · Java {java} · Native {native} · GPU {gpu} (5 хв)", // app
        "{fps} frames/s, slowest {ms} ms", "{fps} кадрів/с, найдовший {ms} мс", // app
        "software drawing: no frame times", "програмне відмальовування: часу кадрів немає", // app
        "Measuring…", "Вимірюємо…", // app
        "PSS, 15 min, max {n} MB", "PSS, 15 хв, макс. {n} МБ", // app
        "CPU, 1 min, max {n} %", "CPU, 1 хв, макс. {n} %", // app
        "YummyAnime didn't answer. Back, and open it again.", "YummyAnime не відповів. Назад, і відкрийте знову.", // app
        "Full", "Повне", // app
        "Light", "Легке", // app
        "Viewing is unavailable in your region as it may contain LGBT content. Such material may be prohibited or restricted in some countries.", "Перегляд недоступний у вашому регіоні, оскільки, можливо, містить ЛГБТ-контент. У деяких країнах такі матеріали можуть бути заборонені або обмежені.", // lampa dmca_descr_lgbt
        "Where the left menu's Collections come from: CUB, as in Lampa (Russian), or Trakt's popular lists (English titles). OK picks.", "Звідки беруться «Добірки» в лівому меню: CUB, як у Лампі (російською), або популярні списки Trakt (назви англійською). OK — вибрати.", // app
        "Resume points, history, My list and marks go to the file lampax.json in your Google Drive and come from it to your other devices: at a start, when the player comes back, and by this row.", "Точки продовження, історія, «Моє» та позначки йдуть у файл lampax.json на вашому Google Диску і приходять з нього на інші ваші пристрої: під час запуску, після плеєра і за цим рядком.", // app
        "Looking", "Дивлюся", // LAMPA Android ch_look
        "Viewed", "Переглянуто", // LAMPA Android ch_viewed
        "Scheduled", "Заплановано", // LAMPA Android ch_scheduled
        "Continued", "Далі буде", // LAMPA Android ch_continued
        "Thrown", "Скасований", // LAMPA Android ch_thrown
        "TV Series", "Серіал", // LAMPA Android series
        "Manage sources", "Керування джерелами", // app
        "Which sources the app asks: remove one, bring it back, or add your own from a plugin repository.", "Які джерела опитує застосунок: видаліть зайве, поверніть або додайте своє з репозиторію плагінів.", // app
        "Plugin", "Плагін", // app
        "Built in", "Вбудоване", // app
        "The source's own settings. OK opens them.", "Налаштування цього джерела. OK відкриває їх.", // app
        "Remove source", "Видалити джерело", // app
        "The app stops asking it. Manage sources brings it back.", "Застосунок перестане його опитувати. Повернути можна в «Керуванні джерелами».", // app
        "Plugin, version {n}", "Плагін, версія {n}", // app
        "Add a repository", "Додати репозиторій", // app
        "Plugins, by its author's GitHub name", "Плагіни, за адресою на GitHub", // app
        "Removed. OK brings it back", "Видалено. OK поверне його", // app
        "Plugin repository. OK removes it", "Репозиторій плагінів. OK видалить його", // app
        "Remove the repository? Its installed plugins stay, without updates.", "Видалити репозиторій? Встановлені з нього плагіни залишаться, але без оновлень.", // app
        "Remove", "Видалити", // app
        "Install", "Встановити", // app
        "Install again", "Встановити знову", // app
        "Remove the plugin and what was entered in its settings?", "Видалити плагін і все, що введено в його налаштуваннях?", // app
        "A plugin is someone else's program inside LampaX: it can read your TorBox key and your sign-ins. Add only a repository whose author you trust.", "Плагін — це чужа програма всередині LampaX: вона може прочитати ваш ключ TorBox і входи в акаунти. Додавайте репозиторій, лише якщо довіряєте його автору.", // app
        "Write it as owner/repo", "Введіть у вигляді owner/repo", // app
        "This isn't a plugin repository", "Це не репозиторій плагінів", // app
        "The repository's signature has changed: it isn't trusted any more", "Підпис репозиторію змінився: довіряти йому більше не можна", // app
        "This plugin needs a newer LampaX", "Плагіну потрібна новіша версія LampaX", // app
        "The same plugin from another repository is installed", "Такий плагін уже встановлено з іншого репозиторію", // app
        "There is a source with this name already", "Джерело з такою назвою вже є", // app
        "{name} doesn't answer", "{name} не відповідає", // app
        "{name}: no link for this one", "{name}: неможливо отримати посилання", // online_mod online_mod_nolink
        "Stopped: it closed the app", "Зупинено: через нього закрився застосунок", // app
        "Couldn't start", "Не вдалося запустити", // app
        "The download doesn't match the repository's checksum", "Завантажений файл не збігся з контрольною сумою репозиторію", // app
        "Couldn't download the plugin. Try again later.", "Не вдалося завантажити плагін. Спробуйте пізніше.", // app
        "Couldn't reach the repository", "Репозиторій не відповідає", // app
        "Update automatically", "Оновлювати автоматично", // app
        "New versions of this plugin install themselves from its repository.", "Нові версії плагіна встановлюються з його репозиторію самі.", // app
        "Versions", "Версії", // app
        "Version {n}", "Версія {n}", // app
        "Put another version of the plugin in place. An older one turns its automatic updates off.", "Встановити іншу версію плагіна. Якщо вибрати старішу, автооновлення цього плагіна вимкнеться.", // app
        "Its repository was removed", "Його репозиторій видалено", // app
        "LampaX's plugins", "Плагіни LampaX", // app
        "The app's own repository", "Репозиторій застосунку", // app
        "Removed", "Видалено", // app
        "The app asks it again.", "Застосунок знову його опитуватиме.", // app
        "Bring the source back", "Повернути джерело", // app
        "Hold OK on a source: its settings and versions", "Утримуйте OK на джерелі: його налаштування та версії", // app
        "It comes with the app and can't be removed. Its sources are turned off one by one, above.", "Він іде разом із застосунком, видалити його не можна. Джерела з нього вимикаються по одному, вище.", // app
        "Interface plugins", "Плагіни інтерфейсу", // app
        "Ratings, collections, snow and garland: turn one off, bring it back, or add your own from a plugin repository.", "Рейтинги, добірки, сніг і гірлянда: вимкніть зайве, поверніть назад або додайте своє з репозиторію плагінів.", // app
        "Kinopoisk and IMDb", "Кінопошук і IMDb", // app
        "Shikimori", "Шікімори", // app
        "Disable", "Вимкнути", // app
        "Turn on", "Увімкнути", // app
        "Mark previous as watched", "Позначити попередні як переглянуті", // app
        "Mark previous as unwatched", "Позначити попередні як непереглянуті", // app
        "Excluded countries", "Виключити країни", // app
        "Without: {countries}", "Крім: {countries}", // app
        "Popular in a country", "Популярне в країні", // app
        "Worldwide", "У всьому світі", // app
        "Home, Movies, Series, TV shows and Cartoons show what is popular in this country. OK picks, and the app starts again.", "Головна, Фільми, Серіали, Шоу і Мультфільми показують популярне в цій країні. OK вибирає, і застосунок запускається знову.", // app
        "Popular in: {country}", "Популярне в країні: {country}", // app
        "Highest rated", "За рейтингом", // app
        "Most votes", "За кількістю оцінок", // app
        "Types and genres", "Типи й жанри", // app
        "Off, the app goes by its own rules.", "Коли вимкнено, застосунок працює за власними правилами.", // app
        "The app stops asking it. Its settings stay.", "Застосунок перестає до нього звертатися. Його налаштування залишаються.", // app
        "Remove plugin", "Видалити плагін", // app
        "Hold OK on a plugin: its settings and versions", "Утримуйте OK на плагіні: його налаштування та версії", // app
        "It comes with the app and can't be removed.", "Він іде разом із застосунком, видалити його не можна.", // app
        "There is a plugin with this name already", "Плагін з такою назвою вже є", // app
        };
        for (int i = 0; i < rows.length; i += 2) TEXT.put(rows[i], rows[i + 1]);
    }
}
