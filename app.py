import json
import logging
import os
import re
import threading
from datetime import datetime
from urllib.parse import quote
from xml.sax.saxutils import escape as xml_escape

from flask import Flask, Response, abort, jsonify, redirect, render_template, request

from config import (
    ENABLE_BACKGROUND_SCHEDULER,
    FREE_MOVIES_PER_LANG_LIMIT,
    GOOGLE_SITE_VERIFICATION,
    HOME_ROWS,
    IS_VERCEL,
    OTT_HUBS,
    OTT_SEARCH_URLS,
    PLACEHOLDER_POSTER_URL,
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
    get_free_movies_languages,
    get_latest_update_timestamp,
    get_movie_by_tmdb_id,
    get_movies_by_category,
    get_similar_movies,
    get_top_rated,
    init_db,
    purge_fake_and_excess_free_movies,
)
from update_data import fetch_and_update_all, is_key_configured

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
    """Enable smart Vercel CDN caching for read-only public HTML/XML/static routes."""
    if request.method == "GET" and response.status_code == 200:
        if request.path.startswith("/static/"):
            response.headers.setdefault("Cache-Control", "public, max-age=86400, s-maxage=86400, stale-while-revalidate=604800")
        elif not request.path.startswith(("/api/", "/trigger-update")):
            response.headers.setdefault("Cache-Control", "public, max-age=300, s-maxage=3600, stale-while-revalidate=86400")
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

PAGE_SEO = {
    "home": {
        "title": "CinePulse | Top 10 OTT Movies, TV Shows & Free Movies in India",
        "description": "Discover Top 10 in India today, trending movies, web series, anime, IMDb ratings, trailers and legal free full movies across Netflix, Prime Video, JioHotstar, Zee5 & MX Player.",
        "path": "/",
    },
    "movies": {
        "title": "Trending Movies on OTT in India Today | CinePulse",
        "description": "Browse trending Hindi, South Indian, Hollywood, Korean and free full movies streaming across Netflix, Prime Video, JioHotstar, Zee5 and Amazon MX Player.",
        "path": "/movies",
    },
    "tv": {
        "title": "Trending TV Shows & Series on OTT India | CinePulse",
        "description": "Explore top-rated TV shows, K-dramas, anime and trending episodes streaming in India with IMDb ratings and watch links.",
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


def select_hero_items(data, page="home", ott_slug=None, count=5):
    """
    Pick up to `count` (default 5) BRAND-NEW & TRENDING hero spotlight titles.
    Follows real trending rank order (trending_world + top10_india + trending_india)
    with a strict 90-day (3-month) freshness window — no rating penalty that would drop
    brand-new trending hits like Blade Runner 2099 or Street Fighter.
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
    else:
        # True trending order first: trending_world interleaved with top10_india, then trending_india & new_on_ott
        lists = [
            data.get("trending_world") or [],
            data.get("top10_india") or [],
            data.get("trending_india") or [],
            data.get("new_on_ott") or [],
        ]

    # Build ordered stream: first interleave top trending_world & top10_india, then remaining lists
    ordered_pool = []
    if not ott_slug:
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
                # Only already-released (or releasing within 7 days) titles from the last `max_age_days`
                if age_days is None or age_days > max_age_days or age_days < -7:
                    continue

            seen.add(key)
            chosen.append(m)

    chosen = []
    seen = set()
    # Pass 1: Strictly brand-new releases (last 90 days / 3 months)
    _pick_within(90, chosen, seen)
    # Pass 2: If narrow page/OTT has < 5 titles, widen to 180 days (6 months)
    if len(chosen) < count:
        _pick_within(180, chosen, seen)
    # Pass 3: Final graceful fallback so hero never stays empty
    if len(chosen) < count:
        _pick_within(None, chosen, seen)

    return chosen[:count]


def get_grouped_movie_data():
    """Compile lean structured dictionary of movies organized by home-page rows and metadata."""
    all_movies = get_all_movies()

    data = {}
    for row in HOME_ROWS:
        key = row["key"]
        if row["type"] == "free":
            continue
        data[key] = get_top_rated(min_rating=8.0) if key == "top_rated" else get_movies_by_category(key)

    # Capped real free full movies from verified YouTube channels (no duplicate free_movies_by_language bloat)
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
            "last_updated": get_latest_update_timestamp(),
            "is_demo_mode": not is_key_configured(TMDB_API_KEY),
            "ott_search_urls": OTT_SEARCH_URLS,
            "ott_hubs": [
                {"slug": h["slug"], "label": h["label"], "match": h["match"], "row_keys": h["row_keys"]}
                for h in OTT_HUBS
            ],
        }
    )
    return data


def _build_home_json_ld(seo_title, seo_desc, canonical_url, featured_items):
    website_schema = {
        "@context": "https://schema.org",
        "@type": "WebSite",
        "name": "CinePulse",
        "alternateName": "CinePlus",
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


def render_page(page, ott_slug=None):
    """Render the Netflix-style UI with full SSR SEO metadata, 5-slide hero curation, and crawlable links."""
    data = get_grouped_movie_data()
    hero_items = select_hero_items(data, page=page, ott_slug=ott_slug, count=5)
    data["hero_items"] = hero_items

    if ott_slug and ott_slug in OTT_HUBS_BY_SLUG:
        hub = OTT_HUBS_BY_SLUG[ott_slug]
        seo_title = hub["seo_title"]
        seo_desc = hub["seo_desc"]
        canonical_url = f"{SITE_URL}/ott/{ott_slug}"
    else:
        meta = PAGE_SEO.get(page, PAGE_SEO["home"])
        seo_title = meta["title"]
        seo_desc = meta["description"]
        canonical_url = f"{SITE_URL}{meta['path']}"

    # Server-rendered crawlable directory links (white-hat visible links for users & Googlebot)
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

    compact_json = json.dumps(data, separators=(",", ":")).replace("</", "<\\/")

    return render_template(
        "index.html",
        initial_data_json=compact_json,
        last_updated=data["last_updated"],
        is_demo_mode=data["is_demo_mode"],
        active_page=page,
        active_ott=ott_slug or "",
        pages=PAGES,
        ott_hubs=OTT_HUBS,
        first_hero=first_hero,
        first_hero_url=title_url_path(first_hero.get("media_type"), first_hero.get("tmdb_id"), first_hero.get("title")) if first_hero else "/",
        ssr_titles=ssr_titles,
        seo_title=seo_title,
        seo_desc=seo_desc,
        canonical_url=canonical_url,
        og_image=og_image,
        site_url=SITE_URL,
        google_site_verification=GOOGLE_SITE_VERIFICATION,
        json_ld_str=json.dumps(json_ld, separators=(",", ":")).replace("</", "<\\/"),
    )


@app.route("/")
def index():
    """Home - all category rows."""
    return render_page("home")


@app.route("/movies")
def movies_page():
    """Movies only."""
    return render_page("movies")


@app.route("/tv-shows")
def tv_shows_page():
    """TV shows only."""
    return render_page("tv")


@app.route("/web-series")
def web_series_page():
    """Web series (TV titles from OTT / regional rows)."""
    return render_page("web-series")


@app.route("/ott/<slug>")
def ott_hub_page(slug):
    """Dedicated SEO landing page for an Indian OTT platform."""
    if slug not in OTT_HUBS_BY_SLUG:
        abort(404)
    return render_page("home", ott_slug=slug)


def _render_title_detail(media_type, tmdb_id, provided_slug=None):
    item = get_movie_by_tmdb_id(tmdb_id, media_type=media_type)
    if not item:
        # Fallback: try opposite media_type and redirect if found
        alt_type = "tv" if media_type == "movie" else "movie"
        alt = get_movie_by_tmdb_id(tmdb_id, media_type=alt_type)
        if alt:
            return redirect(title_url_path(alt_type, tmdb_id, alt.get("title")), code=301)
        abort(404)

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

    media_label = "Web Series / TV Show" if media_type == "tv" else "Movie"
    year_str = f" ({year})" if year else ""
    prov_snippet = f" on {providers[0]}" if providers else " on OTT in India"
    rating_snippet = f" • IMDb {float(item['imdb_rating']):.1f}/10" if item.get("imdb_rating") else ""

    seo_title = f"{item['title']}{year_str} — Where to Watch{prov_snippet}, Trailer & Rating | CinePulse"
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
    if item.get("imdb_rating"):
        schema_obj["aggregateRating"] = {
            "@type": "AggregateRating",
            "ratingValue": round(float(item["imdb_rating"]), 1),
            "bestRating": 10,
            "worstRating": 1,
            "ratingCount": 100,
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
        wa_text += f" streaming on {providers[0]}"
    wa_text += f": {canonical_url}"

    return render_template(
        "detail.html",
        item=item,
        media_type=media_type,
        media_label=media_label,
        year=year,
        lang_code=lang_code,
        lang_name=lang_name,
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
        whatsapp_share_url=f"https://wa.me/?text={quote(wa_text)}",
        google_site_verification=GOOGLE_SITE_VERIFICATION,
        json_ld_str=json.dumps([schema_obj, breadcrumb_schema], separators=(",", ":")).replace("</", "<\\/"),
        item_json=json.dumps(
            {
                "tmdb_id": item.get("tmdb_id"),
                "media_type": media_type,
                "title": item.get("title"),
                "poster_url": item.get("poster_url"),
                "imdb_rating": item.get("imdb_rating"),
                "release_date": item.get("release_date"),
                "watch_provider": item.get("watch_provider"),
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
    ]
    for hub in OTT_HUBS:
        urls.append((f"{SITE_URL}/ott/{hub['slug']}", last_upd, "daily", "0.85"))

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
    """API endpoint to get all structured movie data as JSON."""
    data = get_grouped_movie_data()
    data["hero_items"] = select_hero_items(data, page="home", count=5)
    return jsonify(data)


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
