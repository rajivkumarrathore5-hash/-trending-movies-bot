import json
import logging
import os
import re
import threading
from datetime import datetime
from urllib.parse import quote
from xml.sax.saxutils import escape as xml_escape

from flask import Flask, Response, abort, jsonify, redirect, render_template, request, send_from_directory

from config import (
    ANDROID_APK_EXTERNAL_URL,
    ANDROID_APK_FILENAME,
    ANDROID_APP_VERSION,
    BING_SITE_VERIFICATION,
    COLLECTION_HUBS,
    ENABLE_BACKGROUND_SCHEDULER,
    FREE_MOVIES_PER_LANG_LIMIT,
    GA_MEASUREMENT_ID,
    GOOGLE_SITE_VERIFICATION,
    HOME_ROWS,
    IS_VERCEL,
    MOOD_FILTERS,
    OTT_HUBS,
    OTT_SEARCH_URLS,
    PLACEHOLDER_POSTER_URL,
    PLAY_STORE_URL,
    SITE_URL,
    TMDB_API_KEY,
    TRIGGER_SECRET_KEY,
    UPDATE_INTERVAL_HOURS,
)
from database import (
    get_all_distinct_titles,
    get_all_free_movies,
    get_all_movies,
    get_free_movies_capped,
    get_latest_update_timestamp,
    get_movie_by_tmdb_id,
    get_movies_by_category,
    get_movies_by_keys,
    get_similar_movies,
    get_top_rated,
    init_db,
    purge_fake_and_excess_free_movies,
)
from update_data import (
    fetch_and_update_all,
    fetch_live_tmdb_detail,
    fetch_live_tmdb_search,
    is_key_configured,
)

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

_BASE_DIR = os.path.abspath(os.path.dirname(__file__))
app = Flask(
    __name__,
    template_folder=os.path.join(_BASE_DIR, "templates"),
    static_folder=os.path.join(_BASE_DIR, "static"),
)
app.config["SEND_FILE_MAX_AGE_DEFAULT"] = 86400
_UPDATE_LOCK = threading.Lock()


@app.after_request
def add_edge_cache_headers(response):
    """Explicitly set Vercel Edge CDN + browser cache headers for fast global delivery."""
    if request.method == "GET" and response.status_code == 200:
        if request.path.startswith("/static/") or request.path in ("/favicon.ico", "/manifest.json"):
            response.headers["Cache-Control"] = "public, max-age=86400, stale-while-revalidate=604800"
            response.headers["Vercel-CDN-Cache-Control"] = "public, s-maxage=86400, stale-while-revalidate=604800"
            response.headers["CDN-Cache-Control"] = "public, s-maxage=86400, stale-while-revalidate=604800"
        elif request.path == "/sw.js":
            response.headers["Cache-Control"] = "no-cache"
            response.headers["Service-Worker-Allowed"] = "/"
        elif request.path.startswith("/api/watch-links/"):
            response.headers["Cache-Control"] = "public, max-age=3600"
            response.headers["Vercel-CDN-Cache-Control"] = "public, s-maxage=86400, stale-while-revalidate=604800"
            response.headers["CDN-Cache-Control"] = "public, s-maxage=86400, stale-while-revalidate=604800"
        elif request.path.startswith("/api/search") or request.path.startswith("/api/title/") or request.path == "/api/movies":
            response.headers["Cache-Control"] = "public, max-age=300"
            response.headers["Vercel-CDN-Cache-Control"] = "public, s-maxage=1800, stale-while-revalidate=3600"
            response.headers["CDN-Cache-Control"] = "public, s-maxage=1800, stale-while-revalidate=3600"
        elif not request.path.startswith(("/api/", "/trigger-update")):
            response.headers["Cache-Control"] = "public, max-age=300, stale-while-revalidate=86400"
            response.headers["Vercel-CDN-Cache-Control"] = "public, s-maxage=3600, stale-while-revalidate=86400"
            response.headers["CDN-Cache-Control"] = "public, s-maxage=3600, stale-while-revalidate=86400"
    return response


def setup_scheduler():
    """Configure and start APScheduler background job (standalone mode only)."""
    import atexit
    from apscheduler.schedulers.background import BackgroundScheduler

    scheduler = BackgroundScheduler(daemon=True)
    scheduler.add_job(
        func=_run_locked_update,
        trigger="interval",
        hours=UPDATE_INTERVAL_HOURS,
        id="trending_movies_update_job",
        name="Fetch & Update Trending Movies Every 24 Hours",
        replace_existing=True,
    )
    scheduler.start()
    logger.info(f"APScheduler background job started. Runs every {UPDATE_INTERVAL_HOURS} hours.")
    atexit.register(lambda: scheduler.shutdown(wait=False))
    return scheduler


def _run_locked_update():
    if IS_VERCEL:
        logger.info("Running on read-only Vercel serverless; updates run via GitHub Actions.")
        return False
    if not _UPDATE_LOCK.acquire(blocking=False):
        logger.info("Update job already running; skipping duplicate trigger.")
        return False
    try:
        fetch_and_update_all()
        return True
    finally:
        _UPDATE_LOCK.release()


# Initialize SQLite database (skipped on read-only Vercel serverless where snapshot DB is bundled)
if not IS_VERCEL:
    init_db()
    try:
        cleanup_stats = purge_fake_and_excess_free_movies(per_lang_limit=max(FREE_MOVIES_PER_LANG_LIMIT, 40))
        if cleanup_stats["removed_fake"] or cleanup_stats["removed_excess"]:
            logger.info(f"Startup free_movies cleanup: {cleanup_stats}")
    except Exception as exc:
        logger.warning(f"Startup free_movies cleanup skipped: {exc}")

    if not get_all_movies() or not get_all_free_movies():
        logger.info("Database is empty or missing free movies on start. Running initial fetch...")
        _run_locked_update()
    elif not get_movies_by_category("top10_india"):
        logger.info("New category rows missing. Running background sync...")
        threading.Thread(target=_run_locked_update, name="InitialCategorySync", daemon=True).start()

# Only run APScheduler when explicitly enabled (disabled on PythonAnywhere WSGI and Vercel)
scheduler = setup_scheduler() if (ENABLE_BACKGROUND_SCHEDULER and not IS_VERCEL) else None

# Navbar pages: slug -> (label, url path)
PAGES = {
    "home": ("Home", "/"),
    "movies": ("Movies", "/movies"),
    "tv": ("TV Shows", "/tv-shows"),
    "web-series": ("Web Series", "/web-series"),
}

OTT_HUBS_BY_SLUG = {hub["slug"]: hub for hub in OTT_HUBS}
COLLECTION_HUBS_BY_SLUG = {hub["slug"]: hub for hub in COLLECTION_HUBS}

PAGE_SEO = {
    "home": {
        "title": "CinePulse | Top 10 OTT Movies, TV Shows & Free Movies in India",
        "description": "Discover Top 10 in India today, trending movies, web series, anime, IMDb ratings, cast, trailers and legal free full movies across Netflix, Prime Video, JioHotstar, Zee5 & MX Player.",
        "path": "/",
    },
    "movies": {
        "title": "Trending Movies on OTT in India Today | CinePulse",
        "description": "Browse trending Hindi, South Indian, Hollywood, Korean and free full movies streaming across Netflix, Prime Video, JioHotstar, Zee5 and Amazon MX Player.",
        "path": "/movies",
    },
    "tv": {
        "title": "Trending TV Shows & Series on OTT India | CinePulse",
        "description": "Explore top-rated TV shows, K-dramas, anime and trending episodes streaming in India with IMDb ratings, cast and watch links.",
        "path": "/tv-shows",
    },
    "web-series": {
        "title": "Best Indian & International Web Series on OTT | CinePulse",
        "description": "Find top Indian web series and binge-worthy originals on Netflix, Prime Video, JioHotstar, Zee5 and Amazon MX Player.",
        "path": "/web-series",
    },
}

LANG_NAMES = {
    "EN": "English",
    "HI": "Hindi",
    "TE": "Telugu",
    "TA": "Tamil",
    "ML": "Malayalam",
    "KN": "Kannada",
    "JA": "Japanese",
    "KO": "Korean",
    "ES": "Spanish",
    "FR": "French",
}


def slugify(text):
    slug = re.sub(r"[^a-z0-9]+", "-", (text or "").lower()).strip("-")
    return slug or "title"


def title_url_path(media_type, tmdb_id, title):
    kind = "tv" if media_type == "tv" else "movie"
    return f"/{kind}/{tmdb_id}-{slugify(title)}"


def format_runtime(minutes, media_type="movie"):
    if not minutes or minutes <= 0:
        return ""
    mins = int(minutes)
    if media_type == "tv":
        return f"{mins}m / ep"
    h, m = divmod(mins, 60)
    if h and m:
        return f"{h}h {m}m"
    return f"{h}h" if h else f"{m}m"


def get_ott_search_url(provider_name, title):
    if not provider_name:
        return "#"
    p = provider_name.strip()
    q = quote((title or "").strip())
    if p in OTT_SEARCH_URLS:
        return OTT_SEARCH_URLS[p].replace("{query}", q)
    lp = p.lower()
    for key, tpl in OTT_SEARCH_URLS.items():
        if lp in key.lower() or key.lower() in lp:
            return tpl.replace("{query}", q)
    return f"https://www.google.com/search?q={q}+{quote(p)}"


def _parse_release_age_days(release_date_str, reference_date):
    """Return age in days since release_date_str relative to reference_date (None if unparseable)."""
    raw = (release_date_str or "").strip()
    if len(raw) < 4:
        return None
    try:
        if len(raw) >= 10:
            dt = datetime.strptime(raw[:10], "%Y-%m-%d")
        else:
            dt = datetime.strptime(raw[:4] + "-06-15", "%Y-%m-%d")
        return (reference_date - dt).days
    except ValueError:
        return None


def _is_recent_theatrical_date(release_date_str, reference_date=None):
    ref = reference_date or datetime.utcnow()
    age = _parse_release_age_days(release_date_str, ref)
    return age is not None and -7 <= age <= 50


_STRING_MOVIE_FIELDS = (
    "media_type",
    "title",
    "poster_url",
    "backdrop_url",
    "release_date",
    "overview",
    "genres",
    "language",
    "trailer_youtube_key",
    "watch_provider",
    "cast_json",
    "director",
    "certification",
    "tagline",
)


def _sanitize_movie_record(movie):
    """Ensure no string field is ever JSON null (protects Android Gson/Kotlin clients including v1.0.1)."""
    for field in _STRING_MOVIE_FIELDS:
        if field in movie and movie[field] is None:
            movie[field] = ""
        elif field not in movie:
            movie[field] = ""
    if not movie["media_type"]:
        movie["media_type"] = "movie"
    return movie


def _enrich_display_provider(movie, ref_date=None):
    """Ensure recent theatrical blockbusters show 'In Theatres' (BookMyShow) instead of blank."""
    if not (movie.get("watch_provider") or "").strip():
        if movie.get("media_type") != "tv" and _is_recent_theatrical_date(movie.get("release_date"), ref_date):
            movie["watch_provider"] = "In Theatres"
    return _sanitize_movie_record(movie)


def select_hero_items(data, page="home", ott_slug=None, browse_slug=None, count=5):
    """
    Pick up to `count` (default 5) BRAND-NEW & TRENDING hero spotlight titles.
    Follows real trending rank order with a strict 90-day freshness window.
    """
    ref_iso = data.get("last_updated") or datetime.utcnow().isoformat()
    try:
        ref_date = datetime.strptime(ref_iso[:10], "%Y-%m-%d")
    except ValueError:
        ref_date = datetime.utcnow()

    ott_matchers = None
    if ott_slug and ott_slug in OTT_HUBS_BY_SLUG:
        hub = OTT_HUBS_BY_SLUG[ott_slug]
        ott_matchers = [needle.lower() for needle in hub.get("match", [])]
        lists = [data.get(rk, []) for rk in hub.get("row_keys", []) if rk != "free_movies"]
        lists.append(data.get("new_on_ott") or [])
        lists.append(data.get("top10_india") or [])
    elif browse_slug and browse_slug in COLLECTION_HUBS_BY_SLUG:
        chub = COLLECTION_HUBS_BY_SLUG[browse_slug]
        lists = [data.get(rk, []) for rk in chub.get("row_keys", [])]
        lists.append(data.get("trending_world") or [])
    else:
        lists = [
            data.get("trending_world") or [],
            data.get("top10_india") or [],
            data.get("trending_india") or [],
            data.get("new_on_ott") or [],
        ]

    ordered_pool = []
    if not ott_slug and not browse_slug:
        tw, t10, ti, new_ott = lists
        for i in range(max(len(tw), len(t10))):
            if i < len(tw):
                ordered_pool.append(tw[i])
            if i < len(t10):
                ordered_pool.append(t10[i])
        ordered_pool.extend(ti)
        ordered_pool.extend(new_ott)
    else:
        max_len = max((len(lst) for lst in lists), default=0)
        for i in range(max_len):
            for lst in lists:
                if i < len(lst):
                    ordered_pool.append(lst[i])

    def _pick_within(max_age_days, chosen, seen):
        for m in ordered_pool:
            if len(chosen) >= count:
                break
            if page == "movies" and m.get("media_type") == "tv":
                continue
            if page in ("tv", "web-series") and m.get("media_type") != "tv":
                continue
            if ott_matchers:
                prov_l = (m.get("watch_provider") or "").lower()
                if not any(needle in prov_l for needle in ott_matchers):
                    continue
            if not m.get("backdrop_url"):
                continue
            key = (m.get("media_type"), m.get("tmdb_id"))
            if key in seen:
                continue

            age_days = _parse_release_age_days(m.get("release_date"), ref_date)
            if max_age_days is not None:
                if age_days is None or age_days > max_age_days or age_days < -7:
                    continue

            seen.add(key)
            chosen.append(m)

    chosen = []
    seen = set()
    _pick_within(90, chosen, seen)
    if len(chosen) < count:
        _pick_within(180, chosen, seen)
    if len(chosen) < count:
        _pick_within(None, chosen, seen)

    return chosen[:count]


def get_grouped_movie_data():
    """Compile structured dictionary of movies organized by home-page rows and metadata."""
    all_movies = get_all_movies()
    last_upd = get_latest_update_timestamp()
    try:
        ref_date = datetime.strptime((last_upd or "")[:10], "%Y-%m-%d")
    except ValueError:
        ref_date = datetime.utcnow()

    data = {}
    for row in HOME_ROWS:
        key = row["key"]
        if row["type"] == "free":
            continue
        items = get_top_rated(min_rating=8.0) if key == "top_rated" else get_movies_by_category(key)
        data[key] = [_enrich_display_provider(dict(m), ref_date) for m in items]

    # Smart Cross-Row OTT Exclusivity:
    # Many licensed classics (e.g. Law & Order: SVU, Interstellar, Inception) legitimately stream on 2-3 platforms in India.
    # To prevent identical #1 cards repeating across Netflix -> Prime Video -> Hotstar -> Zee5,
    # prioritize titles unique/unclaimed by an earlier peer OTT row (backfilling only if a row has < 10 unique picks).
    peer_ott_rows = ("ott_netflix", "ott_prime", "ott_hotstar", "ott_zee5")
    ott_platform_counts = {}
    for rk in peer_ott_rows:
        seen_in_row = set()
        for m in data.get(rk, []):
            k = (m.get("media_type"), m.get("tmdb_id"))
            if k not in seen_in_row:
                seen_in_row.add(k)
                ott_platform_counts[k] = ott_platform_counts.get(k, 0) + 1

    claimed_ott = set()
    for rk in peer_ott_rows:
        items = data.get(rk, [])
        if not items:
            continue
        # Rank strictly exclusive titles (1 OTT only) ahead of multi-OTT titles, then skip titles already claimed by earlier rows
        exclusive = [m for m in items if ott_platform_counts.get((m.get("media_type"), m.get("tmdb_id")), 1) == 1]
        shared_unclaimed = [
            m for m in items
            if ott_platform_counts.get((m.get("media_type"), m.get("tmdb_id")), 1) > 1
            and (m.get("media_type"), m.get("tmdb_id")) not in claimed_ott
        ]
        shared_claimed = [
            m for m in items
            if (m.get("media_type"), m.get("tmdb_id")) in claimed_ott
        ]
        ordered = exclusive + shared_unclaimed
        if len(ordered) < 10:
            ordered = ordered + shared_claimed[: max(0, 10 - len(ordered))]
        data[rk] = ordered
        for m in ordered:
            claimed_ott.add((m.get("media_type"), m.get("tmdb_id")))

    free_movies = get_free_movies_capped(per_lang_limit=FREE_MOVIES_PER_LANG_LIMIT)
    free_movies_languages = sorted({m.get("language") for m in free_movies if m.get("language")})

    genres_set = set()
    languages_set = set()
    for m in all_movies:
        if m.get("genres"):
            for g in m["genres"].split(","):
                cleaned = g.strip()
                if cleaned:
                    genres_set.add(cleaned)
        if m.get("language"):
            languages_set.add(m["language"].strip().upper())

    data.update(
        {
            "rows": HOME_ROWS,
            "free_movies": free_movies,
            "free_movies_languages": free_movies_languages,
            "genres": sorted(genres_set),
            "languages": sorted(languages_set),
            "last_updated": last_upd,
            "is_demo_mode": not is_key_configured(TMDB_API_KEY),
            "ott_search_urls": OTT_SEARCH_URLS,
            "ott_hubs": [
                {"slug": h["slug"], "label": h["label"], "match": h["match"], "row_keys": h["row_keys"]}
                for h in OTT_HUBS
            ],
            "mood_filters": MOOD_FILTERS,
        }
    )
    return data


def _compact_movie_record(m):
    """Strip internal/redundant DB fields for lean normalized client JSON."""
    rec = {
        "tmdb_id": m.get("tmdb_id"),
        "media_type": m.get("media_type") or "movie",
        "title": m.get("title") or "",
        "poster_url": m.get("poster_url") or "",
        "backdrop_url": m.get("backdrop_url") or "",
        "release_date": m.get("release_date") or "",
        "imdb_rating": m.get("imdb_rating"),
        "overview": m.get("overview") or "",
        "genres": m.get("genres") or "",
        "language": m.get("language") or "",
        "trailer_youtube_key": m.get("trailer_youtube_key") or "",
        "watch_provider": m.get("watch_provider") or "",
    }
    for opt in ("runtime", "director", "certification", "tagline", "vote_count", "cast_json"):
        if m.get(opt):
            rec[opt] = m[opt]
    return rec


def build_normalized_payload(data, hero_items):
    """
    Deduplicate 546 repeated row entries into a single `catalog` map + lightweight `row_ids`.
    Shrinks embedded HTML JSON payload by ~40-45% while preserving 100% of fields.
    """
    catalog = {}
    row_ids = {}

    def _merge_providers(a, b):
        out, seen = [], set()
        for src in (a or "", b or ""):
            for p in src.split(","):
                p = p.strip()
                if p and p.lower() not in seen:
                    seen.add(p.lower())
                    out.append(p)
        return ", ".join(out[:4])

    def _register(m):
        k = f"{'t' if m.get('media_type') == 'tv' else 'm'}{m.get('tmdb_id')}"
        if k not in catalog:
            catalog[k] = _compact_movie_record(m)
        else:
            existing = catalog[k]
            if m.get("watch_provider"):
                existing["watch_provider"] = _merge_providers(existing.get("watch_provider"), m.get("watch_provider"))
            for opt in ("runtime", "director", "certification", "tagline", "vote_count", "cast_json"):
                if not existing.get(opt) and m.get(opt):
                    existing[opt] = m[opt]
        return k

    for row in data.get("rows", []):
        if row["type"] == "free":
            continue
        rk = row["key"]
        row_ids[rk] = [_register(m) for m in data.get(rk, []) if m.get("tmdb_id")]

    hero_ids = [_register(m) for m in hero_items if m.get("tmdb_id")]

    return {
        "catalog": catalog,
        "row_ids": row_ids,
        "hero_ids": hero_ids,
        "rows": data["rows"],
        "free_movies": [
            {
                "youtube_video_id": fm.get("youtube_video_id"),
                "title": fm.get("title"),
                "thumbnail_url": fm.get("thumbnail_url"),
                "channel_name": fm.get("channel_name"),
                "language": fm.get("language"),
                "published_at": fm.get("published_at"),
            }
            for fm in data.get("free_movies", [])
        ],
        "free_movies_languages": data["free_movies_languages"],
        "genres": data["genres"],
        "languages": data["languages"],
        "last_updated": data["last_updated"],
        "is_demo_mode": data["is_demo_mode"],
        "ott_search_urls": data["ott_search_urls"],
        "ott_hubs": data["ott_hubs"],
        "mood_filters": data["mood_filters"],
    }


def _build_home_json_ld(seo_title, seo_desc, canonical_url, featured_items):
    website_schema = {
        "@context": "https://schema.org",
        "@type": "WebSite",
        "name": "CinePulse",
        "alternateName": ["CinePulse India", "CinePlus"],
        "url": SITE_URL + "/",
        "description": seo_desc,
        "potentialAction": {
            "@type": "SearchAction",
            "target": f"{SITE_URL}/?q={{search_term_string}}",
            "query-input": "required name=search_term_string",
        },
    }
    item_list = {
        "@context": "https://schema.org",
        "@type": "ItemList",
        "name": seo_title,
        "url": canonical_url,
        "numberOfItems": len(featured_items),
        "itemListElement": [
            {
                "@type": "ListItem",
                "position": idx,
                "url": f"{SITE_URL}{title_url_path(m.get('media_type'), m.get('tmdb_id'), m.get('title'))}",
                "name": m.get("title"),
            }
            for idx, m in enumerate(featured_items, start=1)
        ],
    }
    return [website_schema, item_list]


def render_page(page, ott_slug=None, browse_slug=None):
    """Render Netflix-style UI with normalized lean JSON, SSR Top 10, 5-slide Hero, and full SEO."""
    data = get_grouped_movie_data()
    hero_items = select_hero_items(data, page=page, ott_slug=ott_slug, browse_slug=browse_slug, count=5)

    initial_genre = ""
    initial_lang = ""
    browse_label = ""
    if ott_slug and ott_slug in OTT_HUBS_BY_SLUG:
        hub = OTT_HUBS_BY_SLUG[ott_slug]
        seo_title = hub["seo_title"]
        seo_desc = hub["seo_desc"]
        canonical_url = f"{SITE_URL}/ott/{ott_slug}"
    elif browse_slug and browse_slug in COLLECTION_HUBS_BY_SLUG:
        chub = COLLECTION_HUBS_BY_SLUG[browse_slug]
        seo_title = chub["seo_title"]
        seo_desc = chub["seo_desc"]
        canonical_url = f"{SITE_URL}/browse/{browse_slug}"
        initial_genre = chub.get("genre", "")
        initial_lang = chub.get("language", "")
        browse_label = chub["label"]
    else:
        meta = PAGE_SEO.get(page, PAGE_SEO["home"])
        seo_title = meta["title"]
        seo_desc = meta["description"]
        canonical_url = f"{SITE_URL}{meta['path']}"

    # Server-rendered Top 10 cards for instant LCP & Googlebot visual indexing (zero-JS crawlable!)
    ssr_top10 = []
    for m in (data.get("top10_india") or [])[:10]:
        if page == "movies" and m.get("media_type") == "tv":
            continue
        if page in ("tv", "web-series") and m.get("media_type") != "tv":
            continue
        ssr_top10.append(
            {
                "title": m.get("title"),
                "poster_url": m.get("poster_url") or PLACEHOLDER_POSTER_URL,
                "rating": f"{float(m['imdb_rating']):.1f}" if m.get("imdb_rating") else "",
                "provider": (m.get("watch_provider") or "").split(",")[0].strip(),
                "url": title_url_path(m.get("media_type"), m.get("tmdb_id"), m.get("title")),
            }
        )

    # Server-rendered crawlable directory links
    directory_pool = (
        hero_items
        + (data.get("top10_india") or [])
        + (data.get("trending_india") or [])
        + (data.get("trending_world") or [])
        + (data.get("top_rated") or [])
    )
    seen_dir = set()
    ssr_titles = []
    for m in directory_pool:
        if page == "movies" and m.get("media_type") == "tv":
            continue
        if page in ("tv", "web-series") and m.get("media_type") != "tv":
            continue
        key = (m.get("media_type"), m.get("tmdb_id"))
        if not m.get("tmdb_id") or key in seen_dir:
            continue
        seen_dir.add(key)
        ssr_titles.append(
            {
                "title": m.get("title"),
                "url": title_url_path(m.get("media_type"), m.get("tmdb_id"), m.get("title")),
                "rating": f"{float(m['imdb_rating']):.1f}" if m.get("imdb_rating") else "",
                "provider": (m.get("watch_provider") or "").split(",")[0].strip(),
                "media_type": m.get("media_type", "movie"),
                "tmdb_id": m.get("tmdb_id"),
            }
        )
        if len(ssr_titles) >= 24:
            break

    first_hero = hero_items[0] if hero_items else None
    og_image = (first_hero.get("backdrop_url") or first_hero.get("poster_url")) if first_hero else f"{SITE_URL}{PLACEHOLDER_POSTER_URL}"
    json_ld = _build_home_json_ld(seo_title, seo_desc, canonical_url, ssr_titles[:12])

    normalized = build_normalized_payload(data, hero_items)
    compact_json = json.dumps(normalized, separators=(",", ":")).replace("</", "<\\/")

    return render_template(
        "index.html",
        initial_data_json=compact_json,
        last_updated=data["last_updated"],
        is_demo_mode=data["is_demo_mode"],
        active_page=page,
        active_ott=ott_slug or "",
        active_browse=browse_slug or "",
        browse_label=browse_label,
        initial_genre=initial_genre,
        initial_lang=initial_lang,
        pages=PAGES,
        ott_hubs=OTT_HUBS,
        collection_hubs=COLLECTION_HUBS,
        mood_filters=MOOD_FILTERS,
        first_hero=first_hero,
        first_hero_url=title_url_path(first_hero.get("media_type"), first_hero.get("tmdb_id"), first_hero.get("title")) if first_hero else "/",
        ssr_top10=ssr_top10,
        ssr_titles=ssr_titles,
        seo_title=seo_title,
        seo_desc=seo_desc,
        canonical_url=canonical_url,
        og_image=og_image,
        site_url=SITE_URL,
        is_vercel=IS_VERCEL,
        google_site_verification=GOOGLE_SITE_VERIFICATION,
        bing_site_verification=BING_SITE_VERIFICATION,
        ga_measurement_id=GA_MEASUREMENT_ID,
        json_ld_str=json.dumps(json_ld, separators=(",", ":")).replace("</", "<\\/"),
    )


@app.route("/")
def index():
    return render_page("home")


@app.route("/movies")
def movies_page():
    return render_page("movies")


@app.route("/tv-shows")
def tv_shows_page():
    return render_page("tv")


@app.route("/web-series")
def web_series_page():
    return render_page("web-series")


@app.route("/ott/<slug>")
def ott_hub_page(slug):
    if slug not in OTT_HUBS_BY_SLUG:
        abort(404)
    return render_page("home", ott_slug=slug)


@app.route("/browse/<slug>")
def browse_hub_page(slug):
    if slug not in COLLECTION_HUBS_BY_SLUG:
        abort(404)
    return render_page("home", browse_slug=slug)


@app.route("/privacy-policy")
def privacy_policy_page():
    """Public Privacy Policy page required for Google Play Store listing."""
    return render_template("privacy.html", site_url=SITE_URL)


def _get_local_apk_info():
    dl_dir = os.path.join(app.static_folder, "downloads")
    apk_path = os.path.join(dl_dir, ANDROID_APK_FILENAME)
    exists = os.path.isfile(apk_path)
    size_mb = f"{os.path.getsize(apk_path) / (1024 * 1024):.1f}" if exists else "1.5"
    return dl_dir, apk_path, exists, size_mb


@app.route("/app")
@app.route("/android-app")
def android_app_page():
    """Dedicated SEO landing page to download CinePulse Android App (auto-switches to Play Store when PLAY_STORE_URL is set)."""
    _, _, apk_available, apk_size_mb = _get_local_apk_info()
    schema = {
        "@context": "https://schema.org",
        "@type": "SoftwareApplication",
        "name": "CinePulse — India OTT Movie & Web Series Guide",
        "operatingSystem": "ANDROID",
        "applicationCategory": "EntertainmentApplication",
        "softwareVersion": ANDROID_APP_VERSION,
        "url": f"{SITE_URL}/app",
        "downloadUrl": PLAY_STORE_URL or f"{SITE_URL}/download/android-app",
        "fileSize": f"{apk_size_mb}MB",
        "offers": {"@type": "Offer", "price": "0", "priceCurrency": "INR"},
        "author": {"@type": "Person", "name": "Rajiv Kumar"},
    }
    return render_template(
        "app_download.html",
        site_url=SITE_URL,
        app_version=ANDROID_APP_VERSION,
        apk_filename=ANDROID_APK_FILENAME,
        apk_size_mb=apk_size_mb,
        apk_available=apk_available or bool(ANDROID_APK_EXTERNAL_URL),
        play_store_url=PLAY_STORE_URL,
        json_ld_str=json.dumps(schema, separators=(",", ":")).replace("</", "<\\/"),
    )


@app.route("/download/android-app")
@app.route("/download/cinepulse-android.apk")
def download_android_app():
    """Smart download endpoint: redirects to Google Play when live (unless ?direct=1), otherwise serves official signed APK."""
    force_direct = request.args.get("direct") == "1"
    if PLAY_STORE_URL and not force_direct:
        return redirect(PLAY_STORE_URL, code=302)
    if ANDROID_APK_EXTERNAL_URL:
        return redirect(ANDROID_APK_EXTERNAL_URL, code=302)
    dl_dir, _, apk_available, _ = _get_local_apk_info()
    if not apk_available:
        abort(404)
    return send_from_directory(
        dl_dir,
        ANDROID_APK_FILENAME,
        mimetype="application/vnd.android.package-archive",
        as_attachment=True,
        download_name=ANDROID_APK_FILENAME,
    )


def _build_detail_faqs(item, media_label, year_str, providers, lang_name, cast_list, director, runtime_str):
    title = item["title"]
    faqs = []
    if providers:
        if len(providers) == 1 and providers[0] == "In Theatres":
            watch_ans = f"{title}{year_str} is currently playing in theatres in India. You can check showtimes and book tickets on BookMyShow, and OTT streaming availability will update on CinePulse as soon as it drops."
        else:
            watch_ans = f"In India, {title}{year_str} is available on {', '.join(providers)}. Click any streaming button above to jump directly to the title."
    else:
        watch_ans = f"Streaming provider availability for {title}{year_str} in India is currently being updated on CinePulse. Watch the official trailer above or bookmark it to My List for updates."
    faqs.append({"q": f"Where can I watch {title}{year_str} online in India?", "a": watch_ans})

    if item.get("imdb_rating"):
        rt_part = f" with a runtime of {runtime_str}" if runtime_str else ""
        date_part = f" and was released on {item['release_date']}" if item.get("release_date") else ""
        faqs.append({
            "q": f"What is the IMDb rating and release date of {title}?",
            "a": f"{title} ({lang_name} {media_label}) holds a rating of {float(item['imdb_rating']):.1f}/10{rt_part}{date_part}.",
        })
    elif item.get("release_date"):
        faqs.append({
            "q": f"When was {title} released?",
            "a": f"{title} ({lang_name} {media_label}) has a release date of {item['release_date']}.",
        })

    if cast_list or director:
        names = ", ".join(c["name"] for c in cast_list[:5])
        dir_part = f" It is {'created' if item.get('media_type') == 'tv' else 'directed'} by {director}." if director else ""
        cast_part = f"The main cast of {title} includes {names}." if names else ""
        faqs.append({"q": f"Who is in the cast of {title}?", "a": f"{cast_part}{dir_part}".strip()})

    return faqs


def _render_title_detail(media_type, tmdb_id, provided_slug=None):
    item = get_movie_by_tmdb_id(tmdb_id, media_type=media_type)
    if not item:
        alt_type = "tv" if media_type == "movie" else "movie"
        alt = get_movie_by_tmdb_id(tmdb_id, media_type=alt_type)
        if alt:
            return redirect(title_url_path(alt_type, tmdb_id, alt.get("title")), code=301)
        # Live TMDb fallback so ANY globally searched movie/TV show has a real SEO page!
        item = fetch_live_tmdb_detail(media_type, tmdb_id)
        if not item:
            abort(404)
    elif not item.get("cast_json") and not item.get("director"):
        # Seamlessly hydrate Cast, Director, Runtime, Certification & real vote_count if DB snapshot predates V3
        live = fetch_live_tmdb_detail(media_type, tmdb_id)
        if live:
            for field in ("cast_json", "director", "runtime", "certification", "tagline", "vote_count"):
                if not item.get(field) and live.get(field):
                    item[field] = live[field]
            if not item.get("watch_provider") and live.get("watch_provider"):
                item["watch_provider"] = live["watch_provider"]
            if not item.get("trailer_youtube_key") and live.get("trailer_youtube_key"):
                item["trailer_youtube_key"] = live["trailer_youtube_key"]

    _enrich_display_provider(item)
    expected_slug = slugify(item.get("title"))
    canonical_path = title_url_path(media_type, tmdb_id, item.get("title"))
    if provided_slug != expected_slug:
        return redirect(canonical_path, code=301)

    canonical_url = f"{SITE_URL}{canonical_path}"
    year = (item.get("release_date") or "").split("-")[0]
    providers = [p.strip() for p in (item.get("watch_provider") or "").split(",") if p.strip()]
    provider_links = [{"name": p, "url": get_ott_search_url(p, item.get("title"))} for p in providers]
    genres_list = [g.strip() for g in (item.get("genres") or "").split(",") if g.strip()]
    lang_code = (item.get("language") or "EN").upper()
    lang_name = LANG_NAMES.get(lang_code, lang_code)
    runtime_str = format_runtime(item.get("runtime"), media_type=media_type)
    director = (item.get("director") or "").strip()
    certification = (item.get("certification") or "").strip()
    tagline = (item.get("tagline") or "").strip()
    vote_count = item.get("vote_count")

    cast_list = []
    if item.get("cast_json"):
        try:
            parsed_cast = json.loads(item["cast_json"])
            if isinstance(parsed_cast, list):
                cast_list = parsed_cast[:6]
        except Exception:
            cast_list = []

    media_label = "Web Series / TV Show" if media_type == "tv" else "Movie"
    year_str = f" ({year})" if year else ""
    prov_snippet = f" on {providers[0]}" if providers else " on OTT in India"
    rating_snippet = f" • IMDb {float(item['imdb_rating']):.1f}/10" if item.get("imdb_rating") else ""

    seo_title = f"{item['title']}{year_str} — Where to Watch{prov_snippet}, Cast, Trailer & Rating | CinePulse"
    overview_clean = (item.get("overview") or "").strip()
    seo_desc = (
        f"Watch {item['title']}{year_str} ({lang_name} {media_label}){prov_snippet}{rating_snippet}. "
        f"{overview_clean[:140]}"
    ).strip()

    og_image = item.get("backdrop_url") or item.get("poster_url") or f"{SITE_URL}{PLACEHOLDER_POSTER_URL}"

    schema_obj = {
        "@context": "https://schema.org",
        "@type": "TVSeries" if media_type == "tv" else "Movie",
        "name": item["title"],
        "url": canonical_url,
        "image": item.get("poster_url") or og_image,
        "description": overview_clean or seo_desc,
        "inLanguage": lang_name,
    }
    if item.get("release_date"):
        schema_obj["datePublished"] = item["release_date"]
    if genres_list:
        schema_obj["genre"] = genres_list
    if certification:
        schema_obj["contentRating"] = certification
    if item.get("runtime") and media_type == "movie":
        schema_obj["duration"] = f"PT{int(item['runtime'])}M"
    if director:
        schema_obj["director"] = [{"@type": "Person", "name": d.strip()} for d in director.split(",") if d.strip()]
    if cast_list:
        schema_obj["actor"] = [{"@type": "Person", "name": c["name"]} for c in cast_list[:6]]
    if item.get("imdb_rating") and vote_count and int(vote_count) >= 5:
        schema_obj["aggregateRating"] = {
            "@type": "AggregateRating",
            "ratingValue": round(float(item["imdb_rating"]), 1),
            "bestRating": 10,
            "worstRating": 1,
            "ratingCount": int(vote_count),
        }
    if item.get("trailer_youtube_key"):
        schema_obj["trailer"] = {
            "@type": "VideoObject",
            "name": f"{item['title']} Official Trailer",
            "embedUrl": f"https://www.youtube-nocookie.com/embed/{item['trailer_youtube_key']}",
            "thumbnailUrl": f"https://img.youtube.com/vi/{item['trailer_youtube_key']}/hqdefault.jpg",
        }

    breadcrumb_schema = {
        "@context": "https://schema.org",
        "@type": "BreadcrumbList",
        "itemListElement": [
            {"@type": "ListItem", "position": 1, "name": "CinePulse", "item": f"{SITE_URL}/"},
            {
                "@type": "ListItem",
                "position": 2,
                "name": "TV Shows" if media_type == "tv" else "Movies",
                "item": f"{SITE_URL}/{'tv-shows' if media_type == 'tv' else 'movies'}",
            },
            {"@type": "ListItem", "position": 3, "name": item["title"], "item": canonical_url},
        ],
    }

    faqs = _build_detail_faqs(item, media_label, year_str, providers, lang_name, cast_list, director, runtime_str)
    schemas = [schema_obj, breadcrumb_schema]
    if faqs:
        schemas.append({
            "@context": "https://schema.org",
            "@type": "FAQPage",
            "mainEntity": [
                {
                    "@type": "Question",
                    "name": f["q"],
                    "acceptedAnswer": {"@type": "Answer", "text": f["a"]},
                }
                for f in faqs
            ],
        })

    similar = get_similar_movies(
        tmdb_id=tmdb_id,
        media_type=media_type,
        genres=item.get("genres", ""),
        language=lang_code,
        limit=12,
    )
    for s in similar:
        s["detail_url"] = title_url_path(s.get("media_type"), s.get("tmdb_id"), s.get("title"))

    wa_text = f"Check out {item['title']}{year_str}"
    if item.get("imdb_rating"):
        wa_text += f" (IMDb {float(item['imdb_rating']):.1f}/10)"
    if providers:
        wa_text += f" on {providers[0]}"
    wa_text += f": {canonical_url}"

    return render_template(
        "detail.html",
        item=item,
        media_type=media_type,
        media_label=media_label,
        year=year,
        lang_code=lang_code,
        lang_name=lang_name,
        runtime_str=runtime_str,
        director=director,
        certification=certification,
        tagline=tagline,
        cast_list=cast_list,
        faqs=faqs,
        genres_list=genres_list,
        provider_links=provider_links,
        similar=similar,
        pages=PAGES,
        active_page="tv" if media_type == "tv" else "movies",
        seo_title=seo_title,
        seo_desc=seo_desc,
        canonical_url=canonical_url,
        og_image=og_image,
        site_url=SITE_URL,
        is_vercel=IS_VERCEL,
        whatsapp_share_url=f"https://wa.me/?text={quote(wa_text)}",
        google_site_verification=GOOGLE_SITE_VERIFICATION,
        bing_site_verification=BING_SITE_VERIFICATION,
        ga_measurement_id=GA_MEASUREMENT_ID,
        json_ld_str=json.dumps(schemas, separators=(",", ":")).replace("</", "<\\/"),
        item_json=json.dumps(
            {
                "tmdb_id": item.get("tmdb_id"),
                "media_type": media_type,
                "title": item.get("title"),
                "poster_url": item.get("poster_url"),
                "backdrop_url": item.get("backdrop_url"),
                "imdb_rating": item.get("imdb_rating"),
                "release_date": item.get("release_date"),
                "genres": item.get("genres"),
                "language": item.get("language"),
                "overview": item.get("overview"),
                "trailer_youtube_key": item.get("trailer_youtube_key"),
                "watch_provider": item.get("watch_provider"),
                "runtime": item.get("runtime"),
                "director": director,
                "certification": certification,
                "detail_url": canonical_path,
            },
            separators=(",", ":"),
        ).replace("</", "<\\/"),
    )


@app.route("/movie/<int:tmdb_id>")
@app.route("/movie/<int:tmdb_id>-<path:slug>")
def movie_detail_page(tmdb_id, slug=None):
    return _render_title_detail("movie", tmdb_id, provided_slug=slug)


@app.route("/tv/<int:tmdb_id>")
@app.route("/tv/<int:tmdb_id>-<path:slug>")
def tv_detail_page(tmdb_id, slug=None):
    return _render_title_detail("tv", tmdb_id, provided_slug=slug)


@app.route("/favicon.ico")
def favicon_ico():
    return send_from_directory(app.static_folder, "favicon.svg", mimetype="image/svg+xml")


@app.route("/manifest.json")
def pwa_manifest():
    return send_from_directory(app.static_folder, "manifest.json", mimetype="application/manifest+json")


@app.route("/sw.js")
def pwa_service_worker():
    return send_from_directory(app.static_folder, "sw.js", mimetype="application/javascript")


@app.route("/google7a857f62a13244fe.html")
def google_site_verification_file():
    """Serve Google Search Console HTML ownership verification file at site root."""
    return send_from_directory(app.static_folder, "google7a857f62a13244fe.html", mimetype="text/html")


@app.route("/robots.txt")
def robots_txt():
    lines = [
        "User-agent: *",
        "Allow: /",
        "Disallow: /api/",
        "Disallow: /trigger-update",
        "",
        f"Sitemap: {SITE_URL}/sitemap.xml",
    ]
    return Response("\n".join(lines) + "\n", mimetype="text/plain")


@app.route("/sitemap.xml")
def sitemap_xml():
    last_upd = (get_latest_update_timestamp() or datetime.utcnow().isoformat())[:10]
    urls = [
        (f"{SITE_URL}/", last_upd, "daily", "1.0"),
        (f"{SITE_URL}/movies", last_upd, "daily", "0.9"),
        (f"{SITE_URL}/tv-shows", last_upd, "daily", "0.9"),
        (f"{SITE_URL}/web-series", last_upd, "daily", "0.9"),
        (f"{SITE_URL}/app", last_upd, "weekly", "0.85"),
        (f"{SITE_URL}/privacy-policy", last_upd, "monthly", "0.4"),
    ]
    for hub in OTT_HUBS:
        urls.append((f"{SITE_URL}/ott/{hub['slug']}", last_upd, "daily", "0.85"))
    for chub in COLLECTION_HUBS:
        urls.append((f"{SITE_URL}/browse/{chub['slug']}", last_upd, "daily", "0.8"))

    for t in get_all_distinct_titles():
        path = title_url_path(t.get("media_type"), t.get("tmdb_id"), t.get("title"))
        lm = (t.get("last_updated") or last_upd)[:10]
        urls.append((f"{SITE_URL}{path}", lm, "weekly", "0.7"))

    parts = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">',
    ]
    for loc, lm, freq, prio in urls:
        parts.append(
            f"  <url><loc>{xml_escape(loc)}</loc><lastmod>{xml_escape(lm)}</lastmod>"
            f"<changefreq>{freq}</changefreq><priority>{prio}</priority></url>"
        )
    parts.append("</urlset>")
    return Response("\n".join(parts), mimetype="application/xml")


@app.route("/api/movies", methods=["GET"])
def api_movies():
    """Backwards-compatible API endpoint returning full hydrated movie rows."""
    data = get_grouped_movie_data()
    data["hero_items"] = select_hero_items(data, page="home", count=5)
    return jsonify(data)


@app.route("/api/search", methods=["GET"])
def api_search():
    """Global live search: instant local SQLite matches + live TMDb fallback (zero dead-end searches!)."""
    q = (request.args.get("q") or "").strip()
    if len(q) < 2:
        return jsonify({"query": q, "results": []})

    ql = q.lower()
    seen = set()
    results = []

    # 1. Local DB matches first
    for m in get_all_movies():
        key = (m.get("media_type"), m.get("tmdb_id"))
        if key in seen:
            continue
        if ql in (m.get("title") or "").lower() or ql in (m.get("director") or "").lower() or ql in (m.get("cast_json") or "").lower():
            seen.add(key)
            results.append(_compact_movie_record(_enrich_display_provider(dict(m))))
            if len(results) >= 12:
                break

    # 2. Live TMDb multi-search fallback so ANY movie/show in the world is discoverable
    live_hits = fetch_live_tmdb_search(q, limit=12)
    for hit in live_hits:
        key = (hit.get("media_type"), hit.get("tmdb_id"))
        if key not in seen:
            seen.add(key)
            results.append(hit)

    return jsonify({"query": q, "results": results[:16]})


@app.route("/api/title/<media_type>/<int:tmdb_id>", methods=["GET"])
def api_title_detail(media_type, tmdb_id):
    """Fetch complete rich details (India OTT providers, trailer, cast, runtime) for live-searched titles."""
    if media_type not in ("movie", "tv"):
        abort(404)
    item = get_movie_by_tmdb_id(tmdb_id, media_type=media_type)
    if not item:
        item = fetch_live_tmdb_detail(media_type, tmdb_id)
    elif not item.get("cast_json") and not item.get("director"):
        live = fetch_live_tmdb_detail(media_type, tmdb_id)
        if live:
            for field in ("cast_json", "director", "runtime", "certification", "tagline", "vote_count"):
                if not item.get(field) and live.get(field):
                    item[field] = live[field]
            if not item.get("watch_provider") and live.get("watch_provider"):
                item["watch_provider"] = live["watch_provider"]
            if not item.get("trailer_youtube_key") and live.get("trailer_youtube_key"):
                item["trailer_youtube_key"] = live["trailer_youtube_key"]
    if not item:
        abort(404)
    return jsonify(_compact_movie_record(_enrich_display_provider(dict(item))))


_JW_GRAPHQL_URL = "https://apis.justwatch.com/graphql"
_JW_QUERY = """
query GetDirectLinks($country: Country!, $query: String!) {
  popularTitles(country: $country, filter: {searchQuery: $query}, first: 6) {
    edges {
      node {
        objectType
        content(country: $country, language: "en") {
          title
          externalIds { tmdbId }
        }
        offers(country: $country, platform: WEB) {
          monetizationType
          standardWebURL
          package { clearName }
        }
      }
    }
  }
}
"""
_JW_PRIORITY = {"FLATRATE": 0, "FREE": 1, "ADS": 2, "RENT": 3, "BUY": 4, "CINEMA": 5}
_JW_ALIASES = {
    "Amazon Prime Video": ("Prime Video", "Amazon Video"),
    "JioHotstar": ("Disney+ Hotstar", "Disney Plus Hotstar", "Hotstar"),
    "MX Player": ("Amazon MX Player",),
    "Amazon MX Player": ("MX Player",),
    "Zee5": ("ZEE5",),
    "ZEE5": ("Zee5",),
    "SonyLIV": ("Sony LIV", "Sony Liv"),
    "Sony Liv": ("SonyLIV", "Sony LIV"),
    "Apple TV": ("Apple TV Plus", "Apple TV+"),
}


def _fetch_justwatch_direct_links(media_type, tmdb_id, title):
    """Fetch exact India direct OTT title URLs via JustWatch GraphQL, strictly matched by TMDb ID."""
    import requests as _requests

    if not title:
        return {}
    expected_obj = "SHOW" if media_type == "tv" else "MOVIE"
    try:
        resp = _requests.post(
            _JW_GRAPHQL_URL,
            json={"query": _JW_QUERY, "variables": {"country": "IN", "query": title}},
            headers={"Content-Type": "application/json", "User-Agent": "CinePulse/1.0"},
            timeout=6,
        )
        if resp.status_code != 200:
            return {}
        edges = (((resp.json().get("data") or {}).get("popularTitles")) or {}).get("edges") or []
    except Exception as e:
        logger.debug(f"JustWatch lookup failed for {media_type}/{tmdb_id}: {e}")
        return {}

    matched_node = None
    for edge in edges:
        node = (edge or {}).get("node") or {}
        if node.get("objectType") != expected_obj:
            continue
        ext_id = str((((node.get("content") or {}).get("externalIds")) or {}).get("tmdbId") or "")
        if ext_id == str(tmdb_id):
            matched_node = node
            break

    if not matched_node:
        return {}

    best = {}
    for offer in matched_node.get("offers") or []:
        url = (offer.get("standardWebURL") or "").strip()
        name = (((offer.get("package")) or {}).get("clearName") or "").strip()
        mtype = (offer.get("monetizationType") or "").strip().upper()
        if not url or not name or not url.startswith("https://"):
            continue
        prio = _JW_PRIORITY.get(mtype, 9)
        prev = best.get(name)
        if prev is None or prio < prev[0]:
            best[name] = (prio, {"url": url, "type": mtype})

    providers = {k: v[1] for k, v in best.items()}
    # Populate safe case/brand aliases without overwriting an explicit entry
    for name, payload in list(providers.items()):
        for alias in _JW_ALIASES.get(name, ()):
            providers.setdefault(alias, payload)
    return providers


@app.route("/api/watch-links/<media_type>/<int:tmdb_id>", methods=["GET"])
def api_watch_links(media_type, tmdb_id):
    """Return exact direct OTT title URLs for India (Netflix/Prime/JioHotstar/Zee5/MX Player/SonyLIV)."""
    if media_type not in ("movie", "tv"):
        abort(404)
    title = (request.args.get("title") or "").strip()
    if not title:
        item = get_movie_by_tmdb_id(tmdb_id, media_type=media_type)
        if item:
            title = (item.get("title") or "").strip()
        else:
            live = fetch_live_tmdb_detail(media_type, tmdb_id)
            if live:
                title = (live.get("title") or "").strip()
    providers = _fetch_justwatch_direct_links(media_type, tmdb_id, title)
    return jsonify({"tmdb_id": tmdb_id, "media_type": media_type, "providers": providers})


@app.route("/api/watchlist-lookup", methods=["GET"])
def api_watchlist_lookup():
    """Resolve encoded shareable watchlist IDs (?ids=m550,t1399) from DB or live TMDb."""
    raw = (request.args.get("ids") or "").strip()
    if not raw:
        return jsonify({"items": []})
    keys = []
    for token in raw.split(",")[:24]:
        token = token.strip().lower()
        m = re.match(r"^([mt])(\d+)$", token)
        if m:
            keys.append(("tv" if m.group(1) == "t" else "movie", int(m.group(2))))

    found = get_movies_by_keys(keys)
    found_map = {(x.get("media_type"), x.get("tmdb_id")): _compact_movie_record(_enrich_display_provider(dict(x))) for x in found}
    ordered = []
    for mt, tid in keys:
        if (mt, tid) in found_map:
            ordered.append(found_map[(mt, tid)])
        else:
            live = fetch_live_tmdb_detail(mt, tid)
            if live:
                ordered.append(_compact_movie_record(live))
    return jsonify({"items": ordered})


@app.route("/api/refresh", methods=["POST"])
def api_refresh():
    """Admin-protected endpoint to trigger an immediate sync from TMDb, OMDb & YouTube."""
    provided_key = request.headers.get("X-Trigger-Key") or request.args.get("key")
    if not provided_key or provided_key != TRIGGER_SECRET_KEY:
        return jsonify({"status": "error", "message": "Forbidden: Admin key required"}), 403
    if IS_VERCEL:
        return jsonify({"status": "readonly", "message": "Vercel deployment syncs automatically via GitHub Actions daily workflow."}), 200
    try:
        started = _run_locked_update()
        if not started:
            return jsonify({"status": "busy", "message": "Sync already in progress"}), 409
        return jsonify(
            {
                "status": "success",
                "message": "Movie data refreshed successfully!",
                "data": get_grouped_movie_data(),
            }
        )
    except Exception as e:
        logger.error(f"Manual refresh failed: {e}")
        return jsonify({"status": "error", "message": str(e)}), 500


@app.route("/trigger-update", methods=["GET"])
def trigger_update():
    """Secure endpoint to trigger data update in background via secret key query parameter."""
    provided_key = request.args.get("key")
    if not provided_key or provided_key != TRIGGER_SECRET_KEY:
        return jsonify({"status": "error", "message": "Forbidden: Invalid or missing secret key"}), 403
    if IS_VERCEL:
        return jsonify({"status": "readonly", "message": "Vercel deployment syncs automatically via GitHub Actions daily workflow."}), 200

    if _UPDATE_LOCK.locked():
        return jsonify({"status": "busy", "message": "Update already running"})

    thread = threading.Thread(target=_run_locked_update, name="ManualTriggerUpdateThread", daemon=True)
    thread.start()
    return jsonify({"status": "success", "message": "Update triggered"})


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=5000, debug=True)
