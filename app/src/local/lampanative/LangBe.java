package local.lampanative;

import java.util.HashMap;
import java.util.Map;

/**
 * The interface in Belarusian: Lang's English texts with the reference's own be strings (Lampa's src/lang/be.js, online_mod.js),
 * and the app's own translation, marked // app, where the reference has none. Loaded only when the language is chosen.
 */
final class LangBe {
    private LangBe() {}

    static final Map<String, String> TEXT = new HashMap<>();
    static {
        String[] rows = {
        "Account", "Акаўнт", // lampa settings_cub_account
        "Playlist size", "Максімальная колькасць для плэйліста", // app
        "How many episodes of the season go to the player around the one you pressed, as many before it as after.", "Колькі серый сезона ідзе ў плэер вакол націснутай: пароўну да і пасля.", // app
        "Unlimited", "Неабмежавана", // app
        "Action", "Баявік", // lampa filter_genre_ac
        "Action & Adventure", "Баявік і Прыгоды", // lampa filter_genre_aa
        "actions and order", "дзеянні і парадак", // app
        "Actors", "Акцёры", // lampa title_actors
        "Add a TOKEN to connect a subscription", "Дадайце ТОКЕН для падлучэння падпіскі", // online_mod online_mod_filmix_param_add_descr
        "Add Device to Filmix", "Дадаць прыладу на Filmix", // online_mod online_mod_filmix_param_add_device
        "Add movies and TV shows you like to favorites to quickly find them in this section", "Дадавайце фільмы і серыялы, якія вам падабаюцца, у абраныя, каб хутка знаходзіць іх у гэтым раздзеле", // lampa empty_bookmark_text
        "Add TOKEN from Filmix", "Дадаць ТОКЕН ад Filmix", // online_mod online_mod_filmix_param_add_title
        "Added", "Дададзена", // lampa settings_added
        "Adventures", "Прыгоды", // lampa filter_genre_ad
        "Affects performance and visuals. On TV/Tizen, use Auto/Low", "Уплывае на нагрузку і прыгажосць. На TV/Tizen лепш Аўто/Нізкая", // app
        "Afrikaans", "Афрыкаанс", // lampa filter_lang_af
        "Albanian", "Албанская", // lampa filter_lang_sq
        "All", "Усе", // lampa watch_history_all
        "All sources", "Усе крыніцы", // app
        "Animated series", "Мультсерыялы", // lampa menu_multtv
        "Anime", "Анімэ", // lampa menu_anime
        "Any", "Любое", // lampa torrent_parser_any_one
        "Arabic", "Арабская", // lampa filter_lang_ar
        "Armenian", "Армянская", // lampa filter_lang_hy
        "Audio", "Аўдыё", // lampa playback_info_audio
        "Audio codec", "Аўдыё кодэк", // app
        "Audio language", "Мова аўдыё", // app
        "Authorization", "Аўтарызацыя", // lampa settings_cub_signin
        "Authorization failed", "Аўтарызацыя не ўдалася", // lampa network_401
        "Auto", "Аўто", // lampa settings_param_subtitles_ass_mode_auto
        "Auto (recommended)", "Аўто (рэкамендавана)", // app
        "Auto: on TV/Tizen/mobile uses Canvas", "Аўто: на TV/Tizen/мабільным выбірае Canvas", // app
        "Azerbaijani", "Азербайджанская", // lampa filter_lang_az
        "Bad", "Пагана", // lampa reactions_shit
        "Balancer", "Балансер", // online_mod online_mod_balanser
        "Bashkir", "Башкірская", // lampa filter_lang_ba
        "Belarusian", "Беларуская", // lampa filter_lang_be
        "Bengali", "Бенгальская", // lampa filter_lang_bn
        "best", "лепшае", // app
        "Best", "лепшае", // app
        "Boring", "Нудна", // lampa reactions_bore
        "Bosnian", "Баснійская", // lampa filter_lang_bs
        "Budget", "Бюджэт", // lampa full_budget
        "Bulgarian", "Балгарская", // lampa filter_lang_bg
        "Cancel", "Адмяніць", // lampa cancel
        "Canvas (fast)", "Canvas (хутка)", // app
        "Cartoon", "Мультфільм", // lampa filter_genre_mv
        "Cartoons", "Мультфільмы", // lampa menu_multmovie
        "Catalan", "Каталанская", // lampa filter_lang_ca
        "Catalog", "Каталог", // lampa title_catalog
        "Chechen", "Чачэнская", // lampa filter_lang_ce
        "Chinese", "Кітайская", // lampa filter_lang_zh
        "Choose player", "Выбар плэера", // app
        "Clear", "Ачысціць", // lampa console_clear
        "Close", "Закрыць", // lampa console_close
        "Comedy", "Камедыя", // lampa filter_genre_cm
        "Continue", "Працягнуць", // app
        "Continue browsing", "Працягнуць прагляд", // lampa title_continue
        "Cookie for FanSerials", "Кукі для FanSerials", // online_mod online_mod_fancdn_cookie
        "Cookie for HDrezka", "Кукі для HDrezka", // online_mod online_mod_rezka2_cookie
        "Copy link", "Скапіяваць спасылку", // lampa copy_link_buffer
        "copy link", "Скапіяваць спасылку", // lampa copy_link_buffer
        "Countries", "Краіны", // lampa full_countries
        "Country", "Краіна", // lampa title_country
        "Crime", "Крымінал", // lampa filter_genre_cr
        "Croatian", "Харвацкая", // lampa filter_lang_hr
        "Czech", "Чэшская", // lampa filter_lang_cs
        "Danish", "Дацкая", // lampa filter_lang_da
        "date of release", "Дата рэлізу", // lampa full_date_of_release
        "Days left", "Засталося дзён", // lampa full_episode_days_left
        "Default video quality", "Якасць відэа па змаўчанні", // lampa settings_player_quality
        "Preferred video quality for viewing", "Пераважная якасць відэа для прагляду", // lampa settings_player_quality_descr
        "Detective", "Дэтэктыў", // lampa filter_genre_de
        "Documentary", "Дакументальны", // lampa filter_genre_dc
        "DOM (pretty, heavier)", "DOM (прыгожа, цяжэй)", // app
        "Dots", "Кропкі", // app
        "Drama", "Драма", // lampa filter_genre_dr
        "Dub", "Агучка", // app
        "Dubbed", "Дубляж", // app
        "Dutch (Nederlands)", "Нідэрландская", // lampa filter_lang_nl
        "Edit", "Рэдагаваць", // lampa extensions_edit
        "Effect quality", "Якасць эфекту", // app
        "Empty", "Пуста", // lampa empty_title
        "ends at", "Канец у", // lampa player_time_end
        "English", "Англійская", // lampa filter_lang_en
        "Enter it at", "Увядзіце яго на старонцы", // app
        "Enter text", "Увядзіце тэкст", // lampa search_input
        "Episode", "Серыя", // app
        "episode", "Серыя", // app
        "Episode not found", "Не знайшлі серыю", // app
        "episodes", "серый", // app
        "Episodes", "Серыі", // lampa title_episodes
        "Error", "Памылка", // lampa title_error
        "Error copying link", "Памылка пры капіраванні спасылкі", // lampa copy_error
        "Estonian", "Эстонская", // lampa filter_lang_et
        "Exit", "Выхад", // lampa torrent_serial_date
        "Failed to fetch link", "Не ўдалося атрымаць спасылку", // online_mod online_mod_nolink
        "Fall speed", "Хуткасць падзення", // app
        "Family", "Сямейны", // lampa filter_genre_fm
        "Fantasy", "Фэнтэзі", // lampa filter_genre_fe
        "Fast", "Хуткая", // app
        "Favorites", "Выбранае", // lampa settings_input_links
        "Fiction", "Фантастыка", // lampa filter_genre_fa
        "Fill cookie for FanSerials", "Запоўніць кукі для FanSerials", // online_mod online_mod_fancdn_fill_cookie
        "Film not found", "Не знайшлі фільм", // app
        "Filter", "Фільтр", // lampa title_filter
        "Addresses", "Адрасы", // app
        "Key lookup", "Пошук ключоў", // app
        "Rows", "Рады", // app
        "Skip marks", "Меткі пропуску", // app
        "Sync", "Сінхранізацыя", // app
        "Drive merge rules", "Правілы зліцця з Google Дыскам", // app
        "Service addresses", "Адрасы сэрвісаў", // app
        "Rows of Home and sections", "Рады галоўнай і раздзелаў", // app
        "AniSkip and TheIntroDB", "AniSkip і TheIntroDB", // app
        "Finnish", "Фінская", // lampa filter_lang_fi
        "Fix video stream for HDrezka", "Фікс відэаструменю для HDrezka", // online_mod online_mod_rezka2_fix_stream
        "Flag", "Пазначыць", // lampa torrent_parser_label_title
        "Flake size", "Памер сняжынак", // app
        "Flake type", "Тып сняжынак", // app
        "Flakes", "Сняжынкі", // app
        "For example: nxjekeb57385b", "Напрыклад: nxjekeb57385b", // online_mod online_mod_filmix_param_placeholder
        "For full functions, play it in DDD Player Plus.", "Для поўнага функцыяналу глядзіце ў DDD Player Plus.", // app
        "Forget the picked title", "Скінуць выбраны тайтл", // app
        "Free", "Бясплатна", // lampa extensions_price_free
        "French", "Французская", // lampa filter_lang_fr
        "from", "з", // app
        "Galician", "Галісійская", // lampa filter_lang_gl
        "Garland", "Гірлянда", // app
        "Garland on screens", "Гірлянда на экранах", // app
        "Genre", "Жанр", // lampa full_genre
        "Georgian", "Грузінская", // lampa filter_lang_ka
        "German", "Нямецкая", // lampa filter_lang_de
        "Golden 2000s", "Залатыя 2000-я", // lampa title_best_of_2000
        "Great", "Выдатна", // lampa reactions_fire
        "Greek", "Грэчаская", // lampa filter_lang_el
        "Guarani", "Гуарані", // lampa filter_lang_gn
        "Hebrew", "Іўрыт", // lampa filter_lang_he
        "High", "Высокае", // lampa settings_param_poster_quality_high
        "Highly rated", "З высокім рэйтынгам", // lampa title_hight_voite
        "Hindi", "Хіндзі", // lampa filter_lang_hi
        "History", "Гісторыя", // lampa menu_history
        "Hits of the 2010s", "Хіты 2010-х", // lampa title_best_of_2010
        "hold OK", "утрым. OK", // app
        "Home", "Галоўная", // lampa title_main
        "Home / Movies / Series / Categories", "Галоўная / Фільмы / Серыялы / Катэгорыі", // app
        "Home / Movies / TV Shows / Categories (hidden in player and overlays)", "Галоўная / Фільмы / Серыялы / Катэгорыі (у плэеры і аверлэях хаваецца)", // app
        "Horror", "Жахі", // lampa filter_genre_ho
        "Huge", "Велізарныя", // app
        "Humor of the 2010s", "Гумар 2010-х", // lampa title_comedy_of_2010
        "Hungarian", "Венгерская", // lampa filter_lang_hu
        "Icelandic", "Ісландская", // lampa filter_lang_is
        "In detail", "Падрабязна", // lampa full_detail
        "Indonesian", "Інданезійская", // lampa filter_lang_id
        "Information", "Інфармацыя", // lampa menu_about
        "Install DDD Player Plus", "Усталяваць DDD Player Plus", // app
        "Interesting", "Цікава", // lampa reactions_think
        "Interface", "Інтэрфейс", // lampa settings_main_interface
        "Irish", "Ірландская", // lampa filter_lang_ga
        "It's empty here", "Тут пуста", // lampa empty_title_two
        "Italian", "Італьянская", // lampa filter_lang_it
        "Japan", "Японія", // lampa country_jp
        "Japanese", "Японская", // lampa filter_lang_ja
        "Kashmiri", "Кашміры", // lampa filter_lang_ks
        "Kazakh", "Казахская", // lampa filter_lang_kk
        "KB", "КБ", // lampa size_kb
        "Kirghiz", "Кіргізская", // lampa filter_lang_ky
        "Korean", "Карэйская", // lampa filter_lang_ko
        "Kurdish", "Курдская", // lampa filter_lang_ku
        "Large", "Вялікія", // lampa settings_param_subtitles_size_bigger
        "Cartoon series: popular", "Мультсерыялы: папулярнае", // app
        "Cartoon series: new", "Мультсерыялы: новае", // app
        "Cartoon series: highly rated", "Мультсерыялы: высокі рэйтынг", // app
        "Last year", "Мінулы год", // lampa title_last_year
        "Later", "Пазней", // lampa title_wath
        "Bookmarks", "Закладкі", // lampa title_book
        "Like", "Падабаецца", // lampa title_like
        "Browsing history", "Гісторыя праглядаў", // lampa title_history
        "Status", "Статус", // lampa settings_cub_status
        "Latvian", "Латышская", // lampa filter_lang_lv
        "Laughter of the 2000s", "Смех 2000-х", // lampa title_comedy_of_2000
        "Leechers", "Пампуюць", // lampa torrent_item_grabs
        "Link copied to clipboard", "Спасылка скапіявана ў буфер абмену", // lampa copy_secuses
        "Links", "Спасылкі", // lampa settings_server_links
        "Lithuanian", "Літоўская", // lampa filter_lang_lt
        "Loading", "Загрузка", // lampa loading
        "Login", "Лагін", // lampa settings_server_login
        "Looking for your voice", "Шукаю вашу агучку", // app
        "Low", "Нізкае", // lampa settings_param_poster_quality_low
        "Macedonian", "Македонская", // lampa filter_lang_mk
        "Maltese", "Мальтыйская", // lampa filter_lang_mt
        "Maori", "Маоры", // lampa filter_lang_mi
        "Mark as unwatched", "Пазначыць як непрагледжанае", // lampa episode_mark_unwatched
        "Mark as watched", "Пазначыць як прагледжанае", // lampa episode_mark_watched
        "Torrents", "Торэнты", // lampa menu_torrents
        "Mbps", "Мбіт/с", // lampa torrent_item_mb
        "Medium", "Сярэдняе", // app
        "Melodrama", "Меладрама", // lampa filter_genre_md
        "Military", "Ваенны", // lampa filter_genre_mi
        "min", "хв", // app
        "Mirror for HDrezka", "Люстэрка для HDrezka", // online_mod online_mod_rezka2_mirror
        "Mixed", "Змешаныя", // app
        "Modern Classics", "Сучасная класіка", // lampa title_best_of_2015
        "Modern Comedies", "Сучасныя камедыі", // lampa title_comedy_of_2015
        "Mongolian", "Мангольская", // lampa filter_lang_mn
        "More", "Яшчэ", // lampa more
        "Move down", "Ніжэй", // app
        "Move to the top", "Зрабіць першым", // app
        "Move up", "Вышэй", // app
        "Movies", "Фільмы", // lampa menu_movies
        "Music", "Музыка", // lampa filter_genre_mu
        "Nepali", "Непальская", // lampa filter_lang_ne
        "New", "Навінкі", // lampa title_new
        "New this year", "Навінкі гэтага года", // lampa title_new_this_year
        "News", "Навіны", // lampa filter_genre_nw
        "Nice", "Добра", // lampa reactions_nice
        "No episode", "Няма серыі", // app
        "No film", "Няма фільма", // app
        "No playable sources for this episode", "У гэтай серыі няма даступных крыніц", // app
        "No torrents found", "Торэнты не знойдзены", // app
        "No results for the selected filters", "Нічога не знойдзена па зададзеных фільтрах", // app
        "Norwegian", "Нарвежская", // lampa filter_lang_no
        "Not specified", "Не паказаны", // lampa settings_cub_not_specified
        "Notifications", "Апавяшчэнні", // lampa title_notice
        "now", "зараз", // lampa watch_history_now
        "Off", "Выкл.", // app
        "On", "Укл.", // app
        "Ongoings", "Ангоінгі", // lampa title_ongoing
        "Online", "Анлайн", // online_mod online_mod_title
        "Online Mod", "Анлайн Мод", // online_mod online_mod_title_full
        "open / play", "раскрыць / глядзець", // app
        "Open the source", "Адкрыць крыніцу", // app
        "Original", "Арыгінал", // lampa settings_param_torrent_lang_orig
        "Original language", "Арыгінальная мова", // lampa title_language
        "Other", "Астатняе", // lampa settings_main_rest
        "Password", "Пароль", // lampa settings_cub_password
        "Persian", "Персідская", // lampa filter_lang_fa
        "Persons", "Персоны", // lampa title_persons
        "Pick the title", "Выбраць тайтл", // app
        "Play", "Гуляць", // lampa settings_infuse_launch_play
        "Player", "Плэер", // lampa settings_main_player
        "Polish", "Польская", // lampa filter_lang_pl
        "Popular", "Папулярнае", // lampa title_popular
        "Popular films", "Папулярныя фільмы", // lampa title_popular_movie
        "Popular series", "Папулярныя серыялы", // lampa title_popular_tv
        "Popular TV shows", "Папулярныя шоу", // app
        "Portuguese", "Партугальская", // lampa filter_lang_pt
        "Prefer MP4 stream", "Аддаваць перавагу патоку MP4", // online_mod online_mod_prefer_mp4
        "Prefer stream over HTTP", "Аддаваць перавагу патоку па HTTP", // online_mod online_mod_prefer_http
        "Preparing playlist", "Падрыхтоўка плэйліста", // app
        "Producer", "Рэжысёр", // lampa title_producer
        "Production", "Вытворчасць", // lampa full_production
        "Profile", "Профіль", // lampa settings_cub_profile
        "Proxy server for HDrezka (Ukr)", "Проксі-сервер для HDrezka (Укр)", // online_mod online_mod_rezka2_prx_ukr
        "Proxy video stream (Ukr)", "Праксіраваць відэаструмень (Укр)", // online_mod online_mod_use_stream_proxy
        "Punjabi", "Панджабі", // lampa filter_lang_pa
        "Pushto", "Пушту", // lampa filter_lang_ps
        "Quality", "Якасць", // lampa torrent_parser_quality
        "Rating", "Рэйтынг", // lampa title_rating
        "Reactions", "Рэакцыі", // lampa title_reactions
        "ready", "гатова", // lampa speedtest_ready
        "Reality show", "Рэаліці-шоў", // lampa filter_genre_rs
        "Recent episode releases", "Нядаўнія выхады эпізодаў", // app
        "Recently added", "Па даце дадання", // app
        "Recommendations", "Рэкамендацыі", // lampa title_recomendations
        "Refresh list", "Абнавіць спіс", // app
        "Releases", "Рэлізы", // lampa menu_relises
        "Collections", "Падборкі", // lampa menu_collections
        "Russian picks", "Рускае", // app
        "Russian films", "Рускія фільмы", // app
        "Russian series", "Рускія серыялы", // app
        "Russian cartoons", "Рускія мультфільмы", // app
        "IVI", "ІВІ", // app
        "KinoPoisk", "КінаПошук", // app
        "STS", "СТС", // app
        "TNT", "ТНТ", // app
        "Reload", "Абнавіць", // app
        "Reload all", "Абнавіць усе", // app
        "Remove from history", "Выдаліць з гісторыі", // lampa fav_remove_title
        "Render mode", "Рэжым адмалёўкі", // app
        "Reset default player", "Скінуць плэер па змаўчанні", // app
        "Reset filter", "Скінуць фільтр", // lampa torrent_parser_reset
        "Reset filters", "Скінуць фільтры", // app
        "Reset timecode", "Скінуць тайм-код", // lampa time_reset
        "Reset timecode for all", "Скінуць тайм-код ва ўсіх", // online_mod online_mod_timeclear_all
        "Returning series", "Працягваецца", // lampa tv_status_returning_series
        "Returning Series", "Працягваецца", // lampa tv_status_returning_series
        "Romance", "Раманты", // lampa title_meta_romance
        "Romanian", "Румынская", // lampa filter_lang_ro
        "Russian", "Руская", // lampa filter_lang_ru
        "Samoan", "Самаанская", // lampa filter_lang_sm
        "Schedule", "Расклад", // lampa title_timetable
        "Sci-Fi and Fantasy", "НФ і Фэнтэзі", // lampa filter_genre_hf
        "Search", "Пошук", // lampa search
        "Season", "Сезон", // lampa full_season
        "Seasons", "Сезоны", // lampa title_seasons
        "Seeders (desc)", "Па сідах (спад.)", // app
        "Serbian", "Сербская", // lampa filter_lang_sr
        "Series", "Серыялы", // lampa menu_tv
        "Set as default", "Усталяваць па змаўчанні", // app
        "Settings", "Налады", // lampa title_settings
        "Settle grain size", "Памер снегу на картках", // app
        "Settle on cards", "Асяданне на картках", // app
        "Settle speed", "Хуткасць асядання", // app
        "several matches: pick one", "некалькі супадзенняў — выберыце", // app
        "Show more", "Паказаць яшчэ", // lampa show_more
        "Show Premium voices", "Паказваць прэміум-агучкі", // online_mod online_mod_rezka2_show_premium
        "Show snow on the details page", "Паказваць снег на старонцы дэталяў фільма/серыяла", // app
        "Sign in", "Увайсці", // lampa settings_cub_signin_button
        "Sign out", "Выйсці з акаўнта", // lampa settings_cub_logout
        "Similar", "Падобныя", // lampa title_similar
        "Simpler shake-off on fast scrolling", "Спрашчаць страсанне пры хуткім гартанні", // app
        "Sinhalese", "Сінгальская", // lampa filter_lang_si
        "Size (asc)", "Па памеры (узр.)", // app
        "Size (desc)", "Па памеры (спад.)", // app
        "Size of the grains of snow settling on cards (applies to new grains)", "Памер зерняў снегу, які асядае на картках (новыя зерні)", // app
        "Slovak", "Славацкі", // lampa filter_lang_sk
        "Slovenian", "Славенская", // lampa filter_lang_sl
        "Slow", "Павольная", // app
        "Small", "Маленькія", // lampa settings_param_subtitles_size_small
        "Snow", "Снег", // app
        "Snow density", "Шчыльнасць снегу", // app
        "Snow inside cards", "Снег у картцы", // app
        "Snow on screens", "Снег на экранах", // app
        "Soap opera", "Мыльная опера", // lampa filter_genre_op
        "Somali", "Самалійская", // lampa filter_lang_so
        "Sort", "Сартаваць", // lampa filter_sorted
        "Sources:", "Крыніц:", // app
        "Spanish", "Іспанская", // lampa filter_lang_es
        "Specify title", "Указаць назву", // lampa filter_set_name
        "Subtitles", "Субтытры", // lampa settings_player_subs
        "Swahili", "Суахілі", // lampa filter_lang_sw
        "Swedish", "Шведская", // lampa filter_lang_sv
        "Tags", "Тэгі", // lampa full_keywords
        "Tajik", "Таджыкская", // lampa filter_lang_tg
        "Talk show", "Ток-шоу", // lampa filter_genre_tc
        "Block LGBT content", "Блокіроўка ЛГБТ-контента", // lampa settings_lgbt_content_block
        "Content Restricted", "Кантэнт абмежаваны", // lampa dmca_title_lgbt
        "Hide anime and cartoons in Movies and Series", "Не паказваць анімэ і мультфільмы ў катэгорыях Фільмы і Серыялы", // app
        "Exit by pressing Back twice", "Выхад падвойным націсканнем «Назад»", // app
        "On: the second Back in the Exit window closes the app. Off: it closes the window.", "Уключана: другое «Назад» у акне выхаду закрывае праграму. Выключана: закрывае само акно.", // app
        "TV shows", "Шоу", // app
        "Tamil", "Тамільская", // lampa filter_lang_ta
        "Tatar", "Татарская", // lampa filter_lang_tt
        "TB", "ТБ", // lampa size_tb
        "Testing", "тэставанне", // lampa speedtest_test
        "Thai", "Тайская", // lampa filter_lang_th
        "The cap falls as one piece, without scattering. Needed on a TV; can be turned off on a computer", "Шапка падае адным кавалкам, без рассыпання. Патрэбна на ТБ; на камп'ютары можна выключыць", // app
        "The list is currently empty", "На дадзены момант спіс пусты", // lampa empty_text_two
        "The source has no such episode", "У крыніцы няма гэтай серыі", // app
        "The source has no such film", "У крыніцы няма гэтага фільма", // app
        "This week", "На гэтым тыдні", // lampa title_this_week
        "Thriller", "Трылер", // lampa filter_genre_tr
        "today", "сёння", // lampa watch_history_today
        "Today", "сёння", // lampa watch_history_today
        "Today in trend", "Сёння ў трэндзе", // lampa title_trend_day
        "Top", "У топе", // lampa title_in_top
        "tracker", "Трэкер", // lampa torrent_parser_tracker
        "Tracker", "Трэкер", // lampa torrent_parser_tracker
        "Trackers", "Трэкеры", // app
        "Translation", "Пераклад", // lampa torrent_parser_voice
        "Turkish", "Турэцкая", // lampa filter_lang_tr
        "Turkmen", "Туркменская", // lampa filter_lang_tk
        "TV film", "Тэлевізійны фільм", // lampa filter_genre_tv
        "Ukrainian", "Украінская", // lampa filter_lang_uk
        "Uncheck", "Зняць адзнаку", // lampa torrent_parser_label_cancel_title
        "Uncheck all", "Зняць адзнаку ва ўсіх", // online_mod online_mod_clearmark_all
        "Unknown", "Невядома", // lampa player_unknown
        "Update", "Абнавіць", // lampa terminal_update
        "Urdu", "Урду", // lampa filter_lang_ur
        "USA", "ЗША", // lampa country_us
        "Uzbek", "Узбекская", // lampa filter_lang_uz
        "Video codec", "Відэа кодэк", // app
        "Video type", "Тып відэа", // app
        "Vietnamese", "В'етнамская", // lampa filter_lang_vi
        "Voiceover", "Пераклад", // app
        "voices", "агучак", // app
        "voices found", "агучак знойдзена", // app
        "War and Politics", "Вайна і Палітыка", // lampa filter_genre_mp
        "Watch", "Глядзець", // lampa title_watch
        "Watch in cinemas", "Глядзіце ў кіназалах", // lampa title_upcoming
        "Watch in your voice", "Глядзець у вашай агучцы", // app
        "watched", "прагледжаны", // lampa watch_history_done_one
        "Watched", "прагледжаны", // lampa watch_history_done_one
        "Watching now", "Глядзяць зараз", // lampa title_now_watch
        "Western", "Вэстэрн", // lampa filter_genre_ve
        "Where to watch", "Дзе глядзець", // app
        "Worth a rewatch", "Варта перагледзець", // lampa title_worth_rewatch
        "Year", "Год", // lampa torrent_parser_year
        "Yes, get out", "Так, выйсці", // lampa title_out_confirm
        "Yesterday", "учора", // lampa watch_history_yesterday
        "Yiddish", "Ідыш", // lampa filter_lang_yi
        "You have already left a reaction", "Вы ўжо пакінулі рэакцыю", // lampa reactions_ready
        "you watched", "вы глядзелі", // app
        "Your favorites", "Вашы абраныя", // lampa empty_bookmark_title
        "Your voice was not found", "Ваша агучка не знайшлася", // app
        "Planned", "Плануецца", // lampa tv_status_planned
        "In Production", "У вырабніцтве", // lampa tv_status_in_production
        "Ended", "Завершана", // lampa tv_status_ended
        "Canceled", "Скасавана", // lampa tv_status_canceled
        "Pilot", "Пілотны", // lampa tv_status_pilot
        "Released", "Выпушчаны", // lampa tv_status_released
        "Rumored", "Па слыхам", // lampa tv_status_rumored
        "Post Production", "Хутка", // lampa tv_status_post_production
        "Home - TMDB", "Галоўная - TMDB", // app
        "Interface language", "Мова інтэрфейсу", // lampa settings_interface_lang
        "Interface size", "Памер інтэрфейсу", // lampa settings_interface_size
        "By voice", "Па агучках", // app
        "By source", "Па балансерах", // app
        "Voice's sources", "Балансеры", // app
        "Source's actions", "Дзеянні балансера", // app
        "By voice: one row a voice, the best quality's source first; Right lists the other sources. By source: one row a source, OK opens its voices. OK switches.", "Па агучках: радок на агучку, першым балансер з лепшай якасцю; управа — астатнія балансеры. Па балансерах: радок на балансер, OK раскрывае яго агучкі. OK пераключае.", // app
        "Smaller", "Менш", // lampa settings_param_interface_size_small
        "Normal", "Нармальны", // lampa settings_param_interface_size_normal
        "Bigger", "Больш", // lampa settings_param_interface_size_bigger (its English 'More' is lampa more: «Еще»)
        "Found in {x} of {n}", "Знайшлі ў {x} з {n}", // app
        "{k} still searching", "яшчэ шукаюць {k}", // app
        "{n} more", "Яшчэ {n}", // app
        "{b} and {n} more", "{b} і яшчэ {n}", // app
        "Stopped at {t} of {d}", "Вы спыніліся на {t} з {d}", // app
        "Watch order", "Парадак прагляду", // app
        "Watch order · YummyAnime", "Парадак прагляду · YummyAnime", // app
        "AI recommendations · YummyAnime", "Рэкамендацыі нейрасеткі · YummyAnime", // app
        "Viewer recommendations · YummyAnime", "Рэкамендацыі гледачоў · YummyAnime", // app
        "in Lampa — inside the series", "у Lampa — унутры серыяла", // app
        "Seasonal anime", "Анімэ сезона", // app
        "Ongoing", "Ангоінгі", // app
        "Top 100", "Топ 100", // app
        "Random", "Выпадковае", // app
        "Random anime", "Выпадковае анімэ", // app
        "YummyAnime: failed to load data", "YummyAnime: не ўдалося атрымаць даныя", // app
        "not found on Kodik", "няма ў Kodik", // app
        "not found on TMDB", "не знойдзена ў TMDB", // app
        "Drawing", "Адмалёўка", // app
        "Appearance", "Знешні выгляд", // app
        "Background", "Фон", // lampa settings_interface_background
        "The film's picture behind Home's billboard and the film page. OK switches.", "Карцінка фільма за афішай на галоўнай і на старонцы фільма. OK — пераключыць.", // app
        "Background color", "Колер фону", // app
        "The dark gradient where there is no film picture. OK picks.", "Цёмны градыент там, дзе няма карцінкі фільма. OK — выбраць.", // app
        "Graphite", "Графіт", // app
        "Black", "Чорны", // app
        "Coal", "Вугаль", // app
        "Midnight", "Поўнач", // app
        "Indigo", "Індыга", // app
        "Violet", "Фіялетавы", // app
        "Wine", "Бардо", // app
        "Forest", "Лес", // app
        "Teal", "Біруза", // app
        "Amber", "Бурштын", // app
        "Cards in a row", "Картак у радзе", // app
        "How many posters fit across the screen. Auto: as the appearance sizes them. OK picks, and the app starts again with it.", "Колькі постараў змяшчаецца па шырыні экрана. Аўто — як задае знешні выгляд. OK — выбраць, праграма перазапусціцца.", // app
        "Stats overlay", "Статыстыка на экране", // app
        "Play picks", "Што запускаць", // app
        "Audio languages", "Мовы аўдыё", // app
        "Sources", "Крыніцы", // app
        "Alloha token", "Токен Alloha", // app
        "Turbo domain", "Дамен Turbo", // app
        "Turbo id", "ID Turbo", // app
        "TorBox key", "Ключ TorBox", // app
        "Torrent parsers", "Торэнт-парсеры", // app
        "CUB account", "Акаўнт CUB", // app
        "Speed test", "Тэст хуткасці", // app
        "About", "Пра прыкладанне", // lampa title_about
        "Kids mode", "Дзіцячы рэжым", // app
        "Signed in", "Уваход выкананы", // app
        "Not signed in", "Уваход не выкананы", // app
        "Set", "Зададзены", // app
        "Not set", "Не зададзены", // app
        "Main", "Асноўны", // app
        "Main profile", "Асноўны профіль", // app
        "Software", "Праграмная", // app
        "Not run yet", "Яшчэ не запускаўся", // app
        "Not reachable", "Недаступна", // app
        "Best cached", "Лепшы кэшаваны", // app
        "Ask each time", "Пытацца кожны раз", // app
        "{plan} · {n} torrents", "{plan} · торэнтаў: {n}", // app
        "{code} · {n} releases", "{code} · раздач: {n}", // app
        "{n} Mbps", "{n} Мбіт/с", // app
        "Signed in to HDrezka", "Уваход у HDrezka выкананы", // app
        "Cookie for FanSerials filled", "Кукі для FanSerials запоўнены", // app
        "TorBox key forgotten", "Ключ TorBox выдалены", // app
        "TorBox key saved", "Ключ TorBox захаваны", // app
        "Signed in to Filmix", "Уваход у Filmix выкананы", // app
        "Asking CUB…", "Пытаемся ў CUB…", // app
        "Couldn't save it: ", "Не ўдалося захаваць: ", // app
        "CUB doesn't answer. Try again later.", "CUB не адказвае. Паспрабуйце пазней.", // app
        "OK adds or removes one.", "OK дадае або прыбірае мову.", // app
        "Lampa uses the main one unless switched there", "Lampa выкарыстоўвае асноўны, пакуль яго не зменяць там", // app
        "History leaves Home; CUB keeps it, and Lampa stays signed in", "Гісторыя знікае з галоўнай; CUB захоўвае яе, а Lampa застаецца ў акаўнце", // app
        "GPU (default): smoothest scrolling, ~10% of a core on the UI thread. Software: about a third of the memory, but ~90% of a core while scrolling. OK switches and restarts the app.", "GPU (па змаўчанні): самая плаўная пракрутка, ~10% ядра ў патоку інтэрфейсу. Праграмная: прыкладна траціна памяці, але ~90% ядра пры пракрутцы. OK пераключае і перазапускае праграму.", // app
        "Full: shadows, every 1 dp edge, and the billboard over Home's rows. Medium: the same without the billboard and its backdrop: the rows start under the head bar. Light: flat cards, no edges, no gradients or shadows: the lighter one to scroll. OK picks, and the app starts again with it (as Drawing does).", "Поўнае: цені, усе межы ў 1 dp і білборд над радамі галоўнай. Сярэдняе: тое ж без білборда і яго фону: рады пачынаюцца пад верхняй панэллю. Лёгкае: плоскія карткі, без межаў, градыентаў і ценяў: пракручваецца лягчэй за ўсё. OK выбірае, і праграма запускаецца нанова (як пры змене адмалёўкі).", // app
        "The HDrezka account its sources play with: the site asks for one. OK signs out.", "Акаўнт HDrezka, з якім граюць яго крыніцы: сайт патрабуе ўваход. OK выходзіць з акаўнта.", // app
        "The HDrezka account its sources play with: the site asks for one. OK asks for the login and password.", "Акаўнт HDrezka, з якім граюць яго крыніцы: сайт патрабуе ўваход. OK пытаецца лагін і пароль.", // app
        "The site's login and password are asked and sent once, not stored.", "Лагін і пароль сайта запытваюцца і адпраўляюцца адзін раз, не захоўваюцца.", // app
        "The Filmix account its sources play with; without one they play at 480p. The token is sent without encryption: the service only speaks plain http. OK adds a device by a code, or a token, or signs out.", "Акаўнт Filmix, з якім граюць яго крыніцы; без яго яны граюць у 480p. Токен адпраўляецца без шыфравання: сэрвіс працуе толькі па http. OK дадае прыладу па кодзе ці токене або выходзіць з акаўнта.", // app
        "Your own Alloha API token: Alloha is searched with it in Alloha's own API instead of the players list. It shows in the player's links. OK enters it; empty forgets it.", "Ваш уласны API-токен Alloha: Alloha шукаецца з ім ва ўласным API Alloha, а не ў спісе плэераў. Ён бачны ў спасылках плэера. OK уводзіць яго; пусты — забыць.", // app
        "Your own obrut subdomain, for example 1a2b3c4d. With Turbo id set, Turbo opens titles on your own link by their Kinopoisk or IMDb id. OK enters it; empty forgets it.", "Ваш уласны паддамен obrut, напрыклад 1a2b3c4d. Калі зададзены ID Turbo, Turbo адкрывае назвы па вашай спасылцы, па іх id Кінапошуку або IMDb. OK уводзіць яго; пусты — забыць.", // app
        "Your own obrut id as it stands in your link (.../embed/<id>/content/...). OK enters it; empty forgets it.", "Ваш уласны id obrut, як ён стаіць у вашай спасылцы (.../embed/<id>/content/...). OK уводзіць яго; пусты — забыць.", // app
        "Memory, CPU and frames in the top right corner.", "Памяць, працэсар і кадры ў правым верхнім куце.", // app
        "OK downloads from Cloudflare for 8 seconds over 4 connections: the speed this TV gets from the internet, the line and the Wi-Fi together.", "OK пампуе з Cloudflare 8 секунд у 4 злучэнні: хуткасць, якую гэты тэлевізар атрымлівае з інтэрнэту, лінія і Wi-Fi разам.", // app
        "Lampa's account: your history on Home and in Lampa, My list, marks and grades. OK signs in with a code.", "Акаўнт Lampa: ваша гісторыя на галоўнай і ў Lampa, Мой спіс, адзнакі і ацэнкі. OK выконвае ўваход па кодзе.", // app
        "Lampa's account: your history on Home and in Lampa, My list, marks and grades. OK signs out.", "Акаўнт Lampa: ваша гісторыя на галоўнай і ў Lampa, Мой спіс, адзнакі і ацэнкі. OK выходзіць з акаўнта.", // app
        "Whose history, marks and grades: CUB keeps them per profile, as Lampa. OK picks another.", "Чыя гісторыя, адзнакі і ацэнкі: CUB захоўвае іх па профілях, як і Lampa. OK выбірае іншы.", // app
        "The TorBox account: its plan and the torrents in it.", "Акаўнт TorBox: яго тарыф і торэнты ў ім.", // app
        "Your own TorBox API key: torrents play straight from Torrentio and TorBox. Without it DDD gets the torrent's magnet. OK enters it; empty forgets it.", "Ваш уласны API-ключ TorBox: торэнты граюць наўпрост з Torrentio і TorBox. Без ключа DDD атрымлівае magnet торэнта. OK уводзіць ключ; пусты — забыць.", // app
        "With your TorBox key: also search the public Jackett parsers MaxVol and Jacred, as the TorBox plugin does (more releases, with dates and voices, but also other titles of the same Russian name). Off: Torrentio only.", "З вашым ключом TorBox: шукаць яшчэ і ў публічных парсерах Jackett MaxVol і Jacred, як робіць плагін TorBox (больш раздач, з датамі і агучкамі, але і іншыя фільмы з той жа рускай назвай). Выкл.: толькі Torrentio.", // app
        "Also search Comet, a Stremio addon like Torrentio (cometfortheweebs.midnightignite.me): more releases; your TorBox key goes to it too. Off: Torrentio only.", "Шукаць яшчэ і ў Comet, дадатку Stremio накшталт Torrentio (cometfortheweebs.midnightignite.me): больш раздач; ваш ключ TorBox ідзе і яму. Выкл.: толькі Torrentio.", // app
        "LampaX is unofficial: not made by or affiliated with Lampa or CUB. This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB. Where to watch: JustWatch.", "LampaX — неафіцыйная праграма: яна не створана Lampa або CUB і не звязана з імі. Гэта праграма выкарыстоўвае TMDB і API TMDB, але не ўхвалена, не сертыфікавана і не падтрымліваецца TMDB. Дзе глядзець: JustWatch.", // app
        "Made by hand: it isn't updated from here (README, Updating)", "Зборка зроблена ўручную: адсюль яна не абнаўляецца (README, Updating)", // app
        "Best cached: a film's ▶ Play starts the biggest release TorBox has cached in your audio languages. Ask each time: the sources list.", "Лепшы кэшаваны: ▶ Глядзець у фільма запускае самую вялікую раздачу, якую TorBox трымае ў кэшы, на вашых мовах аўдыё. Пытацца кожны раз: спіс крыніц.", // app
        "The player set as default in Choose player. OK forgets it: Choose player asks each time again.", "Плэер, зададзены па змаўчанні ў «Выбары плэера». OK забывае яго: «Выбар плэера» зноў пытаецца кожны раз.", // app
        "Sources in these languages first. OK picks them.", "Спачатку крыніцы на гэтых мовах. OK выбірае іх.", // app
        "Home's rows of what this country watches this week: Netflix's Top 10 series and films, and what is popular on Disney+, HBO Max, Prime Video, Apple TV and SkyShowtime there; a film page's where to watch it there. OK picks.", "Рады галоўнай пра тое, што глядзяць у гэтай краіне на гэтым тыдні: Топ-10 серыялаў і фільмаў Netflix і папулярнае на Disney+, HBO Max, Prime Video, Apple TV і SkyShowtime; на старонцы фільма — дзе глядзець яго там. OK выбірае.", // app
        "Home shows what it watches this week, a film page where to watch it. OK picks.", "Галоўная паказвае, што там глядзяць на гэтым тыдні, старонка фільма — дзе гэта глядзець. OK выбірае.", // app
        "Falling snow, snow settling on the posters and shaken off by the focus. OK opens its settings.", "Снег, які падае, асядае на постарах і страсаецца фокусам. OK адкрывае яго налады.", // app
        "A garland along the top of the screen. OK opens its settings.", "Гірлянда ўздоўж верху экрана. OK адкрывае яе налады.", // app
        "How many flakes fall", "Колькі сняжынак падае", // app
        "Choose the flake style.", "Выбар выгляду сняжынак.", // app
        "Applies to all styles.", "Прымяняецца да ўсіх відаў.", // app
        "Speed of falling flakes.", "Хуткасць руху сняжынак, якія падаюць.", // app
        "Settling resets while scrolling.", "Пры пракрутцы асяданне скідаецца.", // app
        "How fast settled \"snow dots\" accumulate (works only when settling is enabled).", "Хуткасць назапашвання \"снежных кропак\" (працуе толькі калі асяданне ўключана).", // app
        "Your build was made by hand (another signature), so it can't be updated from here. See README, Updating.", "Ваша зборка зроблена ўручную (іншы подпіс), таму адсюль яе абнавіць нельга. Гл. README, Updating.", // app
        "Let LampaX install apps (Fire TV: Settings > My Fire TV > Developer options > Install unknown apps), then press OK on Update again.", "Дазвольце LampaX усталёўваць праграмы (Fire TV: Налады > Мой Fire TV > Параметры распрацоўшчыка > Усталяванне невядомых праграм), потым зноў націсніце OK на «Абнавіць».", // app
        "and more", "і яшчэ", // app
        "{v} is out", "Выйшла версія {v}", // app
        "You have {v}.", "У вас {v}.", // app
        "{size} from GitHub. OK downloads it and Fire TV asks to install. Your settings and history stay.", "{size} з GitHub. OK спампоўвае, і Fire TV прапануе ўсталяваць. Налады і гісторыя захаваюцца.", // app
        "New: {notes}", "Новае: {notes}", // app
        "The first time, Fire TV asks to let LampaX install apps.", "У першы раз Fire TV спытае, ці дазволіць LampaX усталёўваць праграмы.", // app
        "{n} KB", "{n} КБ", // app
        "{n} MB", "{n} МБ", // app
        "MB", "МБ", // lampa size_mb
        "GB", "ГБ", // lampa size_gb
        "That isn't LampaX, so it wasn't installed.", "Гэта не LampaX, таму не ўсталявана.", // app
        "Couldn't tell who signed the download, so it wasn't installed.", "Не ўдалося вызначыць, хто падпісаў загрузку, таму не ўсталявана.", // app
        "That isn't newer than what you have.", "Гэта не навей за ўсталяваную версію.", // app
        "Fire TV blocked the update", "Fire TV заблакіраваў абнаўленне", // app
        "Not enough free space for the update.", "Недастаткова месца для абнаўлення.", // app
        "Couldn't install the update.", "Не ўдалося ўсталяваць абнаўленне.", // app
        "Couldn't install the update: {m}", "Не ўдалося ўсталяваць абнаўленне: {m}", // app
        "Downloading…", "Загрузка…", // app
        "Checking for updates…", "Правяраю абнаўленні…", // app
        "Made by hand: it isn't updated from here (README, Updating).", "Зборка зроблена ўручную: яна не абнаўляецца адсюль (README, Updating).", // app
        "You have the latest version.", "У вас апошняя версія.", // app
        "Update {v} is out: the Update button is beside Search.", "Выйшла абнаўленне {v}: кнопка «Абнавіць» побач з пошукам.", // app
        "Couldn't check for updates. Try again later.", "Не ўдалося праверыць абнаўленні. Паспрабуйце пазней.", // app
        " OK checks for an update now.", " OK — праверыць абнаўленні зараз.", // app
        "Couldn't install the update. Try again later.", "Не ўдалося ўсталяваць абнаўленне. Паспрабуйце пазней.", // app
        "No DDD Player Plus release to download.", "Няма рэлізу DDD Player Plus для загрузкі.", // app
        "Couldn't download DDD Player Plus. Try again later.", "Не ўдалося спампаваць DDD Player Plus. Паспрабуйце пазней.", // app
        "Already downloading.", "Ужо загружаецца.", // app
        "The download doesn't match GitHub's checksum, so it wasn't installed.", "Загрузка не супадае з кантрольнай сумай GitHub, таму не ўсталявана.", // app
        "Couldn't read the download, so it wasn't installed.", "Не ўдалося прачытаць загрузку, таму не ўсталявана.", // app
        "That isn't DDD Player Plus, so it wasn't installed.", "Гэта не DDD Player Plus, таму не ўсталявана.", // app
        "Couldn't download the update. Try again later.", "Не ўдалося спампаваць абнаўленне. Паспрабуйце пазней.", // app
        "This TV can't ask to install the update. Use adb (README, Updating).", "Гэты тэлевізар не можа прапанаваць усталяваць абнаўленне. Скарыстайцеся adb (README, Updating).", // app
        "DDD Player Plus is installed.", "DDD Player Plus усталяваны.", // app
        "LampaX is updated to {v}", "LampaX абноўлены да {v}", // app
        "LampaX is updated. Open it again.", "LampaX абноўлены. Адкрыйце яго зноў.", // app
        "Sign in to CUB", "Уваход у CUB", // app
        "Sign in: a code on screen, entered on the phone", "Увайсці: код на экране, увесці на тэлефоне", // app
        "Connected. Press to sign out", "Падключаны. Націсніце, каб выйсці", // app
        "Open on your phone and enter the code:", "Адкрыйце на тэлефоне і ўвядзіце код:", // app
        "Google Drive connected", "Google Дыск падключаны", // app
        "Google Drive disconnected", "Google Дыск адключаны", // app
        "The code expired, try again", "Тэрмін дзеяння кода скончыўся, паспрабуйце яшчэ раз", // app
        "Google did not answer", "Google не адказаў", // app
        "Google Drive", "Google Дыск", // app
        "Synchronize", "Сінхранізаваць", // app
        "Send this device's marks and take the other devices'", "Адправіць адзнакі гэтай прылады і забраць з іншых", // app
        "Synchronizing…", "Сінхранізацыя…", // app
        "Synchronized", "Сінхранізавана", // app
        "Resume points, history, My list and marks on all your devices, through your Google Drive.", "Пункты працягу, гісторыя, «Маё» і адзнакі на ўсіх вашых прыладах праз ваш Google Дыск.", // app
        "On your phone, open", "На тэлефоне адкрыйце", // app
        "Getting a code…", "Атрымліваем код…", // app
        "and enter this code. Waiting for it…", "і ўвядзіце гэты код. Чакаем пацвярджэння…", // app
        "CUB doesn't answer. Trying again…", "CUB не адказвае. Паўтараем…", // app
        "Signed in. Which profile does Lampa use?", "Уваход выкананы. Які профіль выкарыстоўвае Lampa?", // app
        "Couldn't save the sign-in: ", "Не ўдалося захаваць уваход: ", // app
        "Not ready yet.", "Яшчэ не гатова.", // app
        "TorBox refused the key.", "TorBox не прыняў ключ.", // app
        "TorBox didn't answer.", "TorBox не адказвае.", // app
        "Torrentio unavailable.", "Torrentio недаступны.", // app
        "TorBox unavailable.", "TorBox недаступны.", // app
        "TorBox refused it.", "TorBox адмовіў.", // app
        "TorBox lost it.", "TorBox страціў торэнт.", // app
        "No S{s}E{e} in this release.", "У гэтай раздачы няма S{s}E{e}.", // app
        "No video in it.", "Відэафайлы не знойдзены", // app
        "No link.", "Не ўдалося атрымаць спасылку на файл", // app
        "Loading sources…", "Загружаем крыніцы…", // app
        "The rest of the sources didn't load. Press Back and try again.", "Астатнія крыніцы не загрузіліся. Націсніце «Назад» і паўтарыце.", // app
        "Can't load the sources. Press Back and try again.", "Не ўдалося загрузіць крыніцы. Націсніце «Назад» і паўтарыце.", // app
        "{n} found", "знойдзена: {n}", // app
        "{n} of {total}", "{n} з {total}", // app
        "{n} seeders", "сідаў: {n}", // app
        "Cached", "У кэшы", // app
        "Not cached", "Не ў кэшы", // app
        "cached", "у кэшы", // app
        "n/a", "н/д", // app
        "season pack", "сезон/серыял", // app
        "{value}s ago", "{value}с таму", // app
        "{value}m ago", "{value}хв таму", // app
        "{value}h ago", "{value}г таму", // app
        "{value}d ago", "{value}д таму", // app
        "Kodik doesn't answer", "Kodik не адказвае", // app
        "Kodik: its token could not be read from the plugin", "Kodik: не ўдалося прачытаць токен з плагіна", // app
        "Kodik: several titles fit this one and none is the sure one", "Kodik: падыходзіць некалькі назваў, дакладнага супадзення няма", // app
        "Kodik: no link for this one", "Kodik: не ўдалося атрымаць спасылку", // app
        "Kodik refused its token (HTTP {code})", "Kodik адхіліў токен (HTTP {code})", // app
        "Filmix doesn't answer", "Filmix не адказвае", // app
        "Filmix: no title there is the same as this one", "Filmix: няма адпаведнай назвы", // app
        "Filmix: not available at the copyright holders' request", "Filmix: недаступна па запыце праваўладальнікаў", // app
        "FanCDN doesn't answer", "FanCDN не адказвае", // app
        "AniLibria: not available at the copyright holders' request", "AniLibria: недаступна па запыце праваўладальнікаў", // app
        "AniLibria doesn't answer", "AniLibria не адказвае", // app
        "AniLibria: not available in your region", "AniLibria: недаступна ў вашым рэгіёне", // app
        "Naruto Based doesn't answer", "Naruto Based не адказвае", // app
        "The site gave no cookie", "Сайт не прыслаў кукі", // app
        "Authorization required FanSerials", "Патрабуецца аўтарызацыя FanSerials", // app
        "Enter it at https://filmix.gg/consoles in your authorized account!", "Увядзіце яго на старонцы https://filmix.gg/consoles у вашым аўтарызаваным акаўнце!", // app
        "HDrezka didn't accept it", "HDrezka не прыняў даныя", // app
        "HDrezka sent no session", "HDrezka не прыслаў сесію", // app
        "HDrezka doesn't answer", "HDrezka не адказвае", // app
        "HDrezka needs sign-in: Settings → HDrezka", "Патрэбны ўваход у HDrezka: Налады → HDrezka", // app
        "HDrezka: this voice needs Premium", "HDrezka: гэты пераклад даступны толькі з Premium", // app
        "HDrezka's bot check (Anubis) can't be passed by the app", "Праверку HDrezka на бота (Anubis) праграма прайсці не можа", // app
        "Sorry, this video is not available in your region", "Нажаль, гэта відэа не даступна ў вашым рэгіёне", // online_mod online_mod_blockedlink
        "Turbo asks to confirm you are human. Choose Pass the check.", "Turbo просіць пацвердзіць, што вы чалавек. Выберыце «Прайсці праверку».", // app
        "Move the cursor with the remote and press OK on the checkbox. Back closes.", "Навядзіце курсор пультам і націсніце OK на сцяжку. «Назад» закрывае.", // app
        "Turbo: done", "Turbo: гатова", // app
        "No address or id", "Адсутнічае адрас і/або ID балансера", // app
        "Coming up", "Хутка", // app
        "Searching", "Ідзе пошук", // lampa search_searching
        "Rate what you watched", "Ацаніце прагледжанае", // app
        "For you", "Для вас", // app
        "Can't load the home screen. Press OK to try again.", "Не ўдалося загрузіць галоўную. Націсніце OK, каб паўтарыць.", // app
        "New · ", "Новая серыя · ", // app
        "No app here plays YouTube videos (SmartTube does).", "Няма праграмы для прайгравання YouTube (падыдзе SmartTube).", // app
        "Sign in to CUB in Settings: what's coming comes from your history.", "Увайдзіце ў CUB у Наладах: расклад бярэцца з вашай гісторыі.", // app
        "Nothing new for the series you watch in the next four weeks.", "Нічога новага па серыялах, якія вы глядзіце, у бліжэйшыя чатыры тыдні.", // app
        "Next episodes of the series you watch, and films from My list, for the next four weeks. The days are when an episode airs; Out once a release of it is.", "Бліжэйшыя серыі серыялаў, якія вы глядзіце, і фільмы з «Майго спіса» на наступныя чатыры тыдні. Дні — калі выходзіць серыя; «Выйшла», калі ёсць яе рэліз.", // app
        "Next episodes of the series you watch, and films from My list, for the next four weeks. The days are when an episode airs in English; {audio} audio usually follows a few days later, and Out means a release with it is there.", "Бліжэйшыя серыі серыялаў, якія вы глядзіце, і фільмы з «Майго спіса» на наступныя чатыры тыдні. Дні — калі серыя выходзіць на англійскай; агучка ({audio}) звычайна з'яўляецца праз некалькі дзён, а «Выйшла» азначае, што рэліз з ёй ёсць.", // app
        "Waiting for a release", "Чакаем рэліз", // app
        "Waiting for {audio}", "Чакаем агучку: {audio}", // app
        "Out", "Выйшла", // app
        "Airs", "Выходзіць", // app
        "New episode", "Новая серыя", // app
        "Out in your voice", "Выйшла ў вашай агучцы", // app
        "Film", "Фільм", // app
        "Tomorrow", "Заўтра", // app
        "no date yet", "даты пакуль няма", // app
        "or", "або", // app
        "No episodes out yet.", "Серыі яшчэ не выйшлі.", // app
        "Finding a source…", "Шукаю крыніцу…", // app
        "The sources list", "Спіс крыніц", // app
        "Film page", "Старонка фільма", // app
        "Remove from My list", "Прыбраць з майго спіса", // app
        "Add to My list", "Дадаць у мой спіс", // app
        "My list", "Мой спіс", // app
        "None", "Няма", // app
        "Mark", "Метка", // app
        "Nothing cached: OK lists the sources", "Няма ў кэшы: OK адкрые спіс крыніц", // app
        "all languages", "усе мовы", // app
        "What's new", "Што новага", // app
        "Nothing since you last looked", "З мінулага разу нічога новага", // app
        "{n} since you last looked", "Новых з мінулага разу: {n}", // app
        "Trailer", "Трэйлер", // app
        "Wiki", "Вікі", // app
        "A: the name always · aA: under the focus · a: never", "A: назва заўсёды · aA: пад фокусам · a: ніколі", // app
        "Director", "Рэжысёр", // lampa title_producer
        "OK on the photo", "націсніце OK на фота", // app
        "TMDB didn't answer. Back, and {again} again.", "TMDB не адказаў. Вярніцеся назад і зноў {again}.", // app
        "Follow", "Падпісацца", // lampa title_subscribe
        "Nothing cached in {langs}: ▶ Play lists the sources", "Няма ў кэшы ({langs}): ▶ «Гуляць» адкрые спіс крыніц", // app
        "Plays", "Запусціць", // app
        "Marked: {name}", "Метка: {name}", // app
        "TMDB's, under the cast", "Ад TMDB, пад акцёрамі", // app
        "Lampa's Bookmarks, its Later too", "Закладкі Lampa, у тым ліку «Пазней»", // app
        "No mark", "Без меткі", // app
        "Back in Continue browsing while it's being watched", "Вернецца ў «Працягнуць прагляд», пакуль яго глядзяць", // app
        "Finish later", "Дагледзець пазней", // app
        "Out of Continue browsing, into its own row", "Сыдзе з «Працягнуць прагляд» у свой рад", // app
        "Not interested", "Не цікава", // app
        "Out of Continue browsing until a new episode", "Сыдзе з «Працягнуць прагляд» да новай серыі", // app
        "Out of Continue browsing", "Сыдзе з «Працягнуць прагляд»", // app
        "Watched it", "Ужо глядзеў", // app
        "Loved", "Выдатна", // lampa reactions_fire
        "Good", "Добра", // lampa reactions_nice
        "Didn't watch / not mine", "Не глядзеў / не маё", // app
        "Films like it first in For you", "Падобныя фільмы першымі ў «Для вас»", // app
        "Films like it in For you", "Падобныя фільмы ў «Для вас»", // app
        "Watched, no effect on suggestions", "Прагледжана, на падборку не ўплывае", // app
        "Fewer films like it", "Менш такіх фільмаў", // app
        "Off Rate what you watched, no effect on suggestions", "Знікае з «Ацаніце прагледжанае», на падборку не ўплывае", // app
        "Wikipedia: {name}", "Вікіпедыя: {name}", // app
        "Nothing found", "Па вашым запыце нічога не знойдзена", // lampa search_nofound
        "Wikipedia didn't answer. Back, and try again.", "Вікіпедыя не адказала. Вярніцеся назад і паспрабуйце зноў.", // app
        "No text in this article.", "У гэтым артыкуле няма тэксту.", // app
        "Saving…", "Захоўваю…", // app
        "CUB didn't take it. Try again.", "CUB не прыняў. Паспрабуйце яшчэ раз.", // app
        "Searching {name}…", "Ідзе пошук у {name}…", // app
        "Can't reach {name}. Pick another Balancer, or press Back.", "{name} не адказвае. Выберыце іншы Балансер або націсніце «Назад».", // app
        "Can't reach {name}", "{name} не адказвае", // app
        "On request ({query}) nothing found on {name}.", "Па запыце ({query}) няма вынікаў на {name}.", // app
        "Pass the check", "Прайсці праверку", // app
        "Torrents through your TorBox key", "Торэнты праз ваш ключ TorBox", // app
        "Torrents: a magnet to the player", "Торэнты: magnet у плэер", // app
        "Can't get the link. Try another one.", "Не ўдалося атрымаць спасылку. Паспрабуйце іншую.", // app
        "Can't get the link. Try again.", "Не ўдалося атрымаць спасылку. Паспрабуйце яшчэ раз.", // app
        "Nothing found on {name}.", "На {name} нічога не знойдзена.", // app
        "Getting the link…", "Атрымліваю спасылку…", // app
        "Preparing the episode list…", "Рыхтуем спіс серый…", // app
        "Preparing the episode list: {done} of {total}", "Рыхтуем спіс серый: {done} з {total}", // app
        "Still getting the link…", "Працуем над атрыманнем спасылкі, пачакайце…", // app
        "{n} episodes", "серый: {n}", // app
        "Couldn't save the mark. Try again.", "Не ўдалося захаваць адзнаку. Паспрабуйце яшчэ раз.", // app
        "Looking for the voice…", "Шукаю агучку…", // app
        "The voice is gone. Searching again…", "Агучка знікла. Шукаю зноў…", // app
        "Sub", "Субтытры", // lampa settings_player_subs
        "The player isn't installed.", "Плэер не знойдзены", // lampa player_not_found
        "Playing", "Прайграванне", // app
        "{n} ep left", "засталося {n} сер.", // app
        "{t} left", "засталося {t}", // app
        "Watching · {n} min left", "Гляджу · засталося {n} хв", // app
        "Watching", "Гляджу", // lampa title_look
        "all watched", "усе серыі прагледжаны", // lampa watch_history_finished
        "{n} watched", "прагледжана: {n}", // app
        "watching E{n}", "гляджу E{n}", // app
        "TorBox is downloading it: {n} %. Try again later.", "TorBox спампоўвае: {n} %. Паспрабуйце пазней.", // app
        "Can't get the link: {why}", "Не ўдалося атрымаць спасылку: {why}", // app
        "Airs tomorrow", "Выходзіць заўтра", // app
        "Airs {day}, {date}", "Выходзіць {day}, {date}", // app
        "No new episodes or announcements since you last looked.", "З мінулага разу няма новых серый і анонсаў.", // app
        "Do you really want to exit the application?", "Вы сапраўды хочаце выйсці з праграмы?", // app
        "Kids", "Дзіцячы", // lampa account_profile_child
        "then", "потым", // app
        "up next", "далей", // app
        "Name", "Імя", // app
        "Search the parsers by", "Шукаць у парсерах па", // app
        "Custom query", "Свой запыт", // app
        "Open parsers (MaxVol, Jacred)", "Адкрытыя парсеры (MaxVol, Jacred)", // app
        "More releases with dates and voices, sometimes other titles of the same name", "Больш раздач з датамі і агучкамі, часам іншыя фільмы з той жа назвай", // app
        "default: Kinopoisk first", "па змаўчанні: спачатку Кінапошук", // app
        "Kinopoisk", "Кінапошук", // app
        "Title", "Назва", // app
        "default", "па змаўчанні", // app
        "Change", "Змяніць", // app
        "Space", "Прабел", // app
        "On-screen keyboard", "Экранная клавіятура", // app
        "Device keyboard", "Клавіятура прылады", // app
        "Can't search now. Try again.", "Зараз не атрымліваецца шукаць. Паўтарыце.", // app
        "Recent searches", "Нядаўнія запыты", // app
        "Genres", "Жанры", // app
        "Try again", "Паўтарыць", // app
        "Adventure", "Прыгоды", // lampa filter_genre_ad
        "Animation", "Мультфільм", // lampa filter_genre_mv
        "Mystery", "Дэтэктыў", // lampa filter_genre_de
        "Science fiction", "Фантастыка", // lampa filter_genre_fa
        "War", "Ваенны", // lampa filter_genre_mi
        "Weak", "Слаба", // app
        "Start search", "Пачаць пошук", // lampa search_start
        "Type", "Тып", // lampa title_type
        "Rating from 8", "Рэйтынг ад 8", // app
        "Rating from 6", "Рэйтынг ад 6", // app
        "Rating from 4", "Рэйтынг ад 4", // app
        "Rating from 2", "Рэйтынг ад 2", // app
        "Rating from 1 to 3", "Рэйтынг ад 1 да 3", // app
        "Rating from 3 to 6", "Рэйтынг ад 3 да 6", // app
        "Rating from 6 to 8", "Рэйтынг ад 6 да 8", // app
        "Rating from 8 to 9", "Рэйтынг ад 8 да 9", // app
        "Nothing chosen", "Нічога не выбрана", // app
        "Children", "Дзіцячы", // lampa filter_genre_ch
        "Story", "Гісторыя", // lampa filter_genre_hi
        "TMDB didn't answer. Back, and open Persons again.", "TMDB не адказаў. Назад, і адкрыйце «Персоны» зноў.", // app
        "Played here and in Lampa", "Глядзелі тут і ў Lampa", // app
        "Played here and in Lampa, newest first · ≡ marks one unwatched or removes it", "Глядзелі тут і ў Lampa, спачатку новыя · ≡ адзначае непрагледжаным або выдаляе", // app
        "Can't load History. Back, then open it again.", "Не ўдалося загрузіць гісторыю. Назад, потым адкрыйце яе зноў.", // app
        "in Lampa", "у Lampa", // app
        "Series page", "Старонка серыяла", // app
        "Mark unwatched", "Пазначыць як непрагледжанае", // lampa episode_mark_unwatched
        "Back to the start, here and in Lampa", "Зноў з пачатку, тут і ў Lampa", // app
        "{what} back to the start, here and in Lampa", "{what}: зноў з пачатку, тут і ў Lampa", // app
        "Lampa's history loses it too", "З гісторыі Lampa таксама знікне", // app
        "The list is currently empty.", "На дадзены момант спіс пусты", // lampa empty_text_two
        "Argentina", "Аргенціна", // lampa country_ar
        "Australia", "Аўстралія", // lampa country_au
        "Austria", "Аўстрыя", // lampa country_at
        "Bahamas", "Багамскія а-вы", // lampa country_bs
        "Bahrain", "Бахрэйн", // lampa country_bh
        "Bangladesh", "Бангладэш", // lampa country_bd
        "Belgium", "Бельгія", // lampa country_be
        "Bolivia", "Балівія", // lampa country_bo
        "Brazil", "Бразілія", // lampa country_br
        "Bulgaria", "Балгарыя", // lampa country_bg
        "Canada", "Канада", // lampa country_ca
        "Chile", "Чылі", // lampa country_cl
        "Colombia", "Калумбія", // lampa country_co
        "Costa Rica", "Коста-Рыка", // lampa country_cr
        "Croatia", "Харватыя", // lampa country_hr
        "Cyprus", "Кіпр", // lampa country_cy
        "Czech Republic", "Чэхія", // lampa country_cz
        "Denmark", "Данія", // lampa country_dk
        "Dominican Republic", "Дамінікана", // lampa country_do
        "Ecuador", "Эквадор", // lampa country_ec
        "Egypt", "Егіпет", // lampa country_eg
        "El Salvador", "Сальвадор", // lampa country_sv
        "Estonia", "Эстонія", // lampa country_ee
        "Finland", "Фінляндыя", // lampa country_fi
        "France", "Францыя", // lampa country_fr
        "Germany", "Германія", // lampa country_de
        "Greece", "Грэцыя", // lampa country_gr
        "Guadeloupe", "Гвадэлупа", // lampa country_gp
        "Guatemala", "Гватэмала", // lampa country_gt
        "Honduras", "Гандурас", // app
        "Hong Kong", "Ганконг", // lampa country_hk
        "Hungary", "Венгрыя", // lampa country_hu
        "Iceland", "Ісландыя", // lampa country_is
        "India", "Індыя", // lampa country_in
        "Indonesia", "Інданезія", // lampa country_id
        "Ireland", "Ірландыя", // lampa country_ie
        "Israel", "Ізраіль", // lampa country_il
        "Italy", "Італія", // lampa country_it
        "Jamaica", "Ямайка", // lampa country_jm
        "Jordan", "Іарданія", // lampa country_jo
        "Kenya", "Кенія", // lampa country_ke
        "Kuwait", "Кувейт", // lampa country_kw
        "Latvia", "Латвія", // lampa country_lv
        "Lebanon", "Ліван", // lampa country_lb
        "Lithuania", "Літва", // lampa country_lt
        "Luxembourg", "Люксембург", // lampa country_lu
        "Malaysia", "Малайзія", // lampa country_my
        "Maldives", "Мальдывы", // lampa country_mv
        "Malta", "Мальта", // lampa country_mt
        "Martinique", "Марцініка", // app
        "Mauritius", "Маўрыкій", // lampa country_mu
        "Mexico", "Мексіка", // lampa country_mx
        "Morocco", "Марока", // lampa country_ma
        "Netherlands", "Нідэрланды", // lampa country_nl
        "New Caledonia", "Новая Каледонія", // app
        "New Zealand", "Новая Зеландыя", // lampa country_nz
        "Nicaragua", "Нікарагуа", // lampa country_ni
        "Nigeria", "Нігерыя", // lampa country_ng
        "Norway", "Нарвегія", // lampa country_no
        "Oman", "Аман", // lampa country_om
        "Pakistan", "Пакістан", // lampa country_pk
        "Panama", "Панама", // lampa country_pa
        "Paraguay", "Парагвай", // lampa country_py
        "Peru", "Пяру", // lampa country_pe
        "Philippines", "Філіпіны", // lampa country_ph
        "Poland", "Польшча", // lampa country_pl
        "Portugal", "Партугалія", // lampa country_pt
        "Qatar", "Катар", // lampa country_qa
        "Réunion", "Рэюньён", // app
        "Romania", "Румынія", // lampa country_ro
        "Russia", "Расія", // lampa country_ru
        "Saudi Arabia", "Саудаўская Аравія", // lampa country_sa
        "Serbia", "Сербія", // lampa country_rs
        "Singapore", "Сінгапур", // lampa country_sg
        "Slovakia", "Славакія", // lampa country_sk
        "Slovenia", "Славенія", // lampa country_si
        "South Africa", "ПАР", // lampa country_za
        "South Korea", "Паўднёвая Карэя", // lampa country_kr
        "Spain", "Іспанія", // lampa country_es
        "Sri Lanka", "Шры-Ланка", // lampa country_lk
        "Sweden", "Швецыя", // lampa country_se
        "Switzerland", "Швейцарыя", // lampa country_ch
        "Taiwan", "Тайвань", // lampa country_tw
        "Thailand", "Тайланд", // lampa country_th
        "Trinidad and Tobago", "Трынідад і Табага", // app
        "Turkey", "Турцыя", // lampa country_tr
        "Ukraine", "Украіна", // lampa country_ua
        "United Arab Emirates", "ААЭ", // lampa country_ae
        "United Kingdom", "Вялікабрытанія", // lampa country_gb
        "United States", "ЗША", // lampa country_us
        "Uruguay", "Уругвай", // lampa country_uy
        "Venezuela", "Венесуэла", // lampa country_ve
        "Vietnam", "В'етнам", // lampa country_vn
        "For you · because you {why}", "Для вас · таму што вы {why}", // app
        "Years: {value}", "Гады: {value}", // app
        "Score: {value}", "Ацэнка: {value}", // app
        "Watched: {state}", "Прагледжаныя: {state}", // app
        "Hidden", "схаваныя", // app
        "Shown", "паказаныя", // app
        "TMDB has no series in {genre}.", "У TMDB няма серыялаў у жанры «{genre}».", // app
        "TMDB has no films in {genre}.", "У TMDB няма фільмаў у жанры «{genre}».", // app
        "TMDB didn't answer. Change a filter to try again.", "TMDB не адказаў. Змяніце фільтр і паўтарыце.", // app
        "{service} didn't answer. Back, and open {section} again.", "{service} не адказаў. Назад, і адкрыйце «{section}» зноў.", // app
        "before 1980", "да 1980", // app
        "from the {years}s", "у {years}-х", // app
        "most popular first", "спачатку папулярныя", // app
        "newest first", "спачатку новыя", // app
        "best first", "спачатку лепшыя", // app
        "made in {country}", "краіна: {country}", // app
        "scored {score} and up", "ацэнка ад {score}", // app
        "without what you watched", "без прагледжаных", // app
        "Films", "Фільмы", // lampa menu_movies
        "Born {year}", "Год нараджэння: {year}", // app
        "2020s", "2020-я", // app
        "2010s", "2010-я", // app
        "2000s", "2000-я", // app
        "1990s", "1990-я", // app
        "1980s", "1980-я", // app
        "Older", "Старэйшыя", // app
        "Best rated", "Лепшыя па рэйтынгу", // app
        "Newest", "Самыя новыя", // app
        "Surprise me", "Здзіві мяне", // app
        "Years", "Гады", // app
        "Score", "Ацэнка", // app
        "New digital releases", "Новыя лічбавыя рэлізы", // app
        "PSS {total} MB · Java {java} · Native {native} · GPU {gpu} (5 min)", "PSS {total} МБ · Java {java} · Native {native} · GPU {gpu} (5 хв)", // app
        "{fps} frames/s, slowest {ms} ms", "{fps} кадраў/с, самы доўгі {ms} мс", // app
        "software drawing: no frame times", "праграмная адмалёўка: часу кадраў няма", // app
        "Measuring…", "Вымяраем…", // app
        "PSS, 15 min, max {n} MB", "PSS, 15 хв, макс. {n} МБ", // app
        "CPU, 1 min, max {n} %", "CPU, 1 хв, макс. {n} %", // app
        "YummyAnime didn't answer. Back, and open it again.", "YummyAnime не адказаў. Назад, і адкрыйце зноў.", // app
        "Full", "Поўнае", // app
        "Light", "Лёгкае", // app
        "Viewing is unavailable in your region as it may contain LGBT content. Such material may be prohibited or restricted in some countries.", "Прагляд недаступны ў вашым рэгіёне, так як магчыма змяшчае ЛГБТ-кантэнт. У некаторых краінах такія матэрыялы могуць быць забаронены ці абмежаваны.", // lampa dmca_descr_lgbt
        "Where the left menu's Collections come from: CUB, as in Lampa (Russian), or Trakt's popular lists (English titles). OK picks.", "Адкуль бяруцца «Падборкі» ў левым меню: CUB, як у Лампе (на рускай), або папулярныя спісы Trakt (назвы на англійскай). OK — выбраць.", // app
        "Resume points, history, My list and marks go to the file lampax.json in your Google Drive and come from it to your other devices: at a start, when the player comes back, and by this row.", "Пункты працягу, гісторыя, «Маё» і адзнакі ідуць у файл lampax.json на вашым Google Дыску і прыходзяць з яго на іншыя вашы прылады: пры запуску, пасля плэера і па гэтым радку.", // app
        "Looking", "Гляджу", // lampa title_look
        "Viewed", "Прагледжана", // lampa title_viewed
        "Scheduled", "Запланавана", // lampa title_scheduled
        "Continued", "Працяг будзе", // lampa title_continued
        "Thrown", "Выбрасена", // lampa title_thrown
        "TV Series", "Серыял", // app
        "Manage sources", "Кіраванне крыніцамі", // app
        "Which sources the app asks: remove one, bring it back, or add your own from a plugin repository.", "Якія крыніцы апытвае праграма: выдаліце лішнюю, вярніце або дадайце сваю з рэпазіторыя плагінаў.", // app
        "Plugin", "Плагін", // app
        "Built in", "Убудаваная", // app
        "The source's own settings. OK opens them.", "Налады гэтай крыніцы. OK адкрывае іх.", // app
        "Remove source", "Выдаліць крыніцу", // app
        "The app stops asking it. Manage sources brings it back.", "Праграма перастане яе апытваць. Вярнуць можна ў «Кіраванні крыніцамі».", // app
        "Plugin, version {n}", "Плагін, версія {n}", // app
        "Add a repository", "Дадаць рэпазіторый", // app
        "Plugins, by its author's GitHub name", "Плагіны, па адрасе на GitHub", // app
        "Removed. OK brings it back", "Выдалена. OK верне яе", // app
        "Plugin repository. OK removes it", "Рэпазіторый плагінаў. OK выдаліць яго", // app
        "Remove the repository? Its installed plugins stay, without updates.", "Выдаліць рэпазіторый? Усталяваныя з яго плагіны застануцца, але без абнаўленняў.", // app
        "Remove", "Выдаліць", // app
        "Install", "Усталяваць", // app
        "Install again", "Усталяваць нанова", // app
        "Remove the plugin and what was entered in its settings?", "Выдаліць плагін і ўсё, што ўведзена ў яго наладах?", // app
        "A plugin is someone else's program inside LampaX: it can read your TorBox key and your sign-ins. Add only a repository whose author you trust.", "Плагін — гэта чужая праграма ўнутры LampaX: яна можа прачытаць ваш ключ TorBox і ўваходы ў акаўнты. Дадавайце рэпазіторый, толькі калі давяраеце яго аўтару.", // app
        "Write it as owner/repo", "Увядзіце ў выглядзе owner/repo", // app
        "This isn't a plugin repository", "Гэта не рэпазіторый плагінаў", // app
        "The repository's signature has changed: it isn't trusted any more", "Подпіс рэпазіторыя змяніўся: давяраць яму больш нельга", // app
        "This plugin needs a newer LampaX", "Плагіну патрэбна навейшая версія LampaX", // app
        "The same plugin from another repository is installed", "Такі плагін ужо ўсталяваны з іншага рэпазіторыя", // app
        "There is a source with this name already", "Крыніца з такой назвай ужо ёсць", // app
        "{name} doesn't answer", "{name} не адказвае", // app
        "{name}: no link for this one", "{name}: не ўдалося атрымаць спасылку", // online_mod online_mod_nolink
        "Stopped: it closed the app", "Спынены: праз яго закрылася праграма", // app
        "Couldn't start", "Не ўдалося запусціць", // app
        "The download doesn't match the repository's checksum", "Загружаны файл не супаў з кантрольнай сумай рэпазіторыя", // app
        "Couldn't download the plugin. Try again later.", "Не ўдалося загрузіць плагін. Паспрабуйце пазней.", // app
        "Couldn't reach the repository", "Рэпазіторый не адказвае", // app
        "Update automatically", "Абнаўляць аўтаматычна", // app
        "New versions of this plugin install themselves from its repository.", "Новыя версіі плагіна ўсталёўваюцца з яго рэпазіторыя самі.", // app
        "Versions", "Версіі", // app
        "Version {n}", "Версія {n}", // app
        "Put another version of the plugin in place. An older one turns its automatic updates off.", "Паставіць іншую версію плагіна. Калі выбраць старэйшую, аўтаабнаўленне гэтага плагіна выключыцца.", // app
        "Its repository was removed", "Яго рэпазіторый выдалены", // app
        "LampaX's plugins", "Плагіны LampaX", // app
        "The app's own repository", "Рэпазіторый праграмы", // app
        "Removed", "Выдалена", // app
        "The app asks it again.", "Праграма зноў будзе яе апытваць.", // app
        "Bring the source back", "Вярнуць крыніцу", // app
        "Hold OK on a source: its settings and versions", "Утрымлівайце OK на крыніцы: яе налады і версіі", // app
        "It comes with the app and can't be removed. Its sources are turned off one by one, above.", "Ён ідзе разам з праграмай, выдаліць яго нельга. Крыніцы з яго адключаюцца па адной, вышэй.", // app
        "Interface plugins", "Плагіны інтэрфейсу", // app
        "Ratings, collections, snow and garland: turn one off, bring it back, or add your own from a plugin repository.", "Рэйтынгі, падборкі, снег і гірлянда: адключыце лішняе, верніце назад або дадайце сваё з рэпазіторыя плагінаў.", // app
        "Kinopoisk and IMDb", "Кінапошук і IMDb", // app
        "Shikimori", "Шыкіморы", // app
        "Disable", "Адключыць", // app
        "Turn on", "Уключыць", // app
        "Mark previous as watched", "Пазначыць папярэднія як прагледжаныя", // app
        "Mark previous as unwatched", "Пазначыць папярэднія як непрагледжаныя", // app
        "Excluded countries", "Выключыць краіны", // app
        "Without: {countries}", "Акрамя: {countries}", // app
        "Popular in a country", "Папулярнае ў краіне", // app
        "Worldwide", "Ва ўсім свеце", // app
        "Home, Movies, Series, TV shows and Cartoons show what is popular in this country. OK picks, and the app starts again.", "Галоўная, Фільмы, Серыялы, Шоу і Мультфільмы паказваюць папулярнае ў гэтай краіне. OK выбірае, і праграма запускаецца зноў.", // app
        "Popular in: {country}", "Папулярнае ў краіне: {country}", // app
        "Highest rated", "Паводле рэйтынгу", // app
        "Most votes", "Паводле колькасці адзнак", // app
        "Types and genres", "Тыпы і жанры", // app
        "Off, the app goes by its own rules.", "Калі выключаны, праграма працуе па сваіх правілах.", // app
        "The app stops asking it. Its settings stay.", "Праграма перастае да яго звяртацца. Яго налады застаюцца.", // app
        "Remove plugin", "Выдаліць плагін", // app
        "Hold OK on a plugin: its settings and versions", "Утрымлівайце OK на плагіне: яго налады і версіі", // app
        "It comes with the app and can't be removed.", "Ён ідзе разам з праграмай, выдаліць яго нельга.", // app
        "There is a plugin with this name already", "Плагін з такой назвай ужо ёсць", // app
        };
        for (int i = 0; i < rows.length; i += 2) TEXT.put(rows[i], rows[i + 1]);
    }
}
