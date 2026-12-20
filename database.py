import sqlite3
import os
from datetime import datetime, timedelta
from config import DATABASE_PATH, IS_VERCEL

def get_db_connection(read_only=None):
    """Create a database connection with dict-like row access (read-only immutable mode on Vercel)."""
    use_ro = IS_VERCEL if read_only is None else read_only
    if use_ro:
        # URI immutable mode ensures SQLite never tries to create journal/lock files on read-only serverless disk
        uri_path = DATABASE_PATH.replace("\\", "/")
        conn = sqlite3.connect(f"file:{uri_path}?mode=ro&immutable=1", uri=True)
    else:
        parent = os.path.dirname(DATABASE_PATH)
        if parent:
            os.makedirs(parent, exist_ok=True)
        conn = sqlite3.connect(DATABASE_PATH)
    conn.row_factory = sqlite3.Row
    return conn

def init_db():
    """Initialize the SQLite database and create tables if they do not exist."""
    if IS_VERCEL:
        return
    conn = get_db_connection(read_only=False)
    cursor = conn.cursor()
    
    cursor.execute("""
        CREATE TABLE IF NOT EXISTS movies (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            tmdb_id INTEGER,
            media_type TEXT DEFAULT 'movie',
            title TEXT NOT NULL,
            poster_url TEXT,
            backdrop_url TEXT,
            release_date TEXT,
            imdb_rating REAL,
            overview TEXT,
            genres TEXT,
            language TEXT,
            trailer_youtube_key TEXT,
            watch_provider TEXT,
            category TEXT NOT NULL,
            rank_order INTEGER,
            runtime INTEGER,
            cast_json TEXT,
            director TEXT,
            certification TEXT,
            tagline TEXT,
            vote_count INTEGER,
            last_updated TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
            UNIQUE(tmdb_id, media_type, category)
        )
    """)
    
    # Lightweight idempotent migrations for databases created before newer V3 columns existed
    cursor.execute("PRAGMA table_info(movies)")
    existing_cols = {row["name"] for row in cursor.fetchall()}
    migrations = [
        ("rank_order", "INTEGER"),
        ("runtime", "INTEGER"),
        ("cast_json", "TEXT"),
        ("director", "TEXT"),
        ("certification", "TEXT"),
        ("tagline", "TEXT"),
        ("vote_count", "INTEGER"),
    ]
    for col_name, col_type in migrations:
        if col_name not in existing_cols:
            cursor.execute(f"ALTER TABLE movies ADD COLUMN {col_name} {col_type}")
    
    cursor.execute("""
        CREATE TABLE IF NOT EXISTS free_movies (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            youtube_video_id TEXT NOT NULL UNIQUE,
            title TEXT NOT NULL,
            thumbnail_url TEXT,
            channel_name TEXT,
            channel_id TEXT,
            language TEXT NOT NULL,
            published_at TEXT,
            last_updated TIMESTAMP DEFAULT CURRENT_TIMESTAMP
        )
    """)
    
    cursor.execute("CREATE INDEX IF NOT EXISTS idx_category ON movies(category);")
    cursor.execute("CREATE INDEX IF NOT EXISTS idx_imdb_rating ON movies(imdb_rating);")
    cursor.execute("CREATE INDEX IF NOT EXISTS idx_tmdb_media ON movies(tmdb_id, media_type);")
    cursor.execute("CREATE INDEX IF NOT EXISTS idx_free_lang ON free_movies(language);")
    
    conn.commit()
    conn.close()

# Single shared UPSERT statement. UNIQUE(tmdb_id, media_type, category) guarantees no duplicates.
_UPSERT_SQL = """
    INSERT INTO movies (
        tmdb_id, media_type, title, poster_url, backdrop_url, release_date,
        imdb_rating, overview, genres, language, trailer_youtube_key,
        watch_provider, category, rank_order, runtime, cast_json, director,
        certification, tagline, vote_count, last_updated
    ) VALUES (
        :tmdb_id, :media_type, :title, :poster_url, :backdrop_url, :release_date,
        :imdb_rating, :overview, :genres, :language, :trailer_youtube_key,
        :watch_provider, :category, :rank_order, :runtime, :cast_json, :director,
        :certification, :tagline, :vote_count, :last_updated
    )
    ON CONFLICT(tmdb_id, media_type, category) DO UPDATE SET
        title = excluded.title,
        poster_url = excluded.poster_url,
        backdrop_url = excluded.backdrop_url,
        release_date = excluded.release_date,
        imdb_rating = excluded.imdb_rating,
        overview = excluded.overview,
        genres = excluded.genres,
        language = excluded.language,
        trailer_youtube_key = excluded.trailer_youtube_key,
        watch_provider = excluded.watch_provider,
        rank_order = excluded.rank_order,
        runtime = COALESCE(excluded.runtime, movies.runtime),
        cast_json = CASE WHEN excluded.cast_json IS NOT NULL AND excluded.cast_json != '' THEN excluded.cast_json ELSE movies.cast_json END,
        director = CASE WHEN excluded.director IS NOT NULL AND excluded.director != '' THEN excluded.director ELSE movies.director END,
        certification = CASE WHEN excluded.certification IS NOT NULL AND excluded.certification != '' THEN excluded.certification ELSE movies.certification END,
        tagline = CASE WHEN excluded.tagline IS NOT NULL AND excluded.tagline != '' THEN excluded.tagline ELSE movies.tagline END,
        vote_count = COALESCE(excluded.vote_count, movies.vote_count),
        last_updated = excluded.last_updated
"""

def _movie_params(movie_data, now):
    return {
        'tmdb_id': movie_data.get('tmdb_id'),
        'media_type': movie_data.get('media_type', 'movie'),
        'title': movie_data.get('title'),
        'poster_url': movie_data.get('poster_url', ''),
        'backdrop_url': movie_data.get('backdrop_url', ''),
        'release_date': movie_data.get('release_date', ''),
        'imdb_rating': movie_data.get('imdb_rating'),
        'overview': movie_data.get('overview', ''),
        'genres': movie_data.get('genres', ''),
        'language': movie_data.get('language', ''),
        'trailer_youtube_key': movie_data.get('trailer_youtube_key', ''),
        'watch_provider': movie_data.get('watch_provider', ''),
        'category': movie_data.get('category'),
        'rank_order': movie_data.get('rank_order'),
        'runtime': movie_data.get('runtime'),
        'cast_json': movie_data.get('cast_json', ''),
        'director': movie_data.get('director', ''),
        'certification': movie_data.get('certification', ''),
        'tagline': movie_data.get('tagline', ''),
        'vote_count': movie_data.get('vote_count'),
        'last_updated': now
    }

def upsert_movie(movie_data):
    """
    Insert or update a movie item in the database.
    movie_data is expected to be a dict containing keys matching table columns.
    """
    conn = get_db_connection()
    now = datetime.utcnow().isoformat()
    conn.execute(_UPSERT_SQL, _movie_params(movie_data, now))
    conn.commit()
    conn.close()

def upsert_movies_batch(movies_list):
    """Batch upsert multiple movies."""
    if not movies_list:
        return
    conn = get_db_connection()
    now = datetime.utcnow().isoformat()
    for movie in movies_list:
        conn.execute(_UPSERT_SQL, _movie_params(movie, now))
    conn.commit()
    conn.close()

def get_all_movies():
    """Retrieve all movies as a list of dicts."""
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute("SELECT * FROM movies ORDER BY imdb_rating DESC NULLS LAST, release_date DESC")
    rows = cursor.fetchall()
    conn.close()
    return [dict(row) for row in rows]

def get_movies_by_category(category):
    """
    Retrieve all movies for a given category.
    Ordered by the TMDb-derived rank (popularity position) when available,
    falling back to rating. 'coming_soon' is ordered by nearest release first.
    """
    conn = get_db_connection()
    cursor = conn.cursor()
    if category == "coming_soon":
        order = "release_date ASC, imdb_rating DESC NULLS LAST"
    else:
        order = ("CASE WHEN rank_order IS NULL THEN 1 ELSE 0 END, rank_order ASC, "
                 "imdb_rating DESC NULLS LAST, release_date DESC")
    cursor.execute(f"SELECT * FROM movies WHERE category = ? ORDER BY {order}", (category,))
    rows = cursor.fetchall()
    conn.close()
    return [dict(row) for row in rows]

def get_top_rated(min_rating=8.0, limit=60):
    """Retrieve distinct titles with an IMDb rating of min_rating or higher."""
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute(
        """
        SELECT * FROM movies 
        WHERE imdb_rating >= ? AND poster_url IS NOT NULL AND poster_url != ''
        GROUP BY tmdb_id, media_type
        ORDER BY imdb_rating DESC, release_date DESC
        LIMIT ?
        """,
        (min_rating, limit)
    )
    rows = cursor.fetchall()
    conn.close()
    return [dict(row) for row in rows]

def get_latest_update_timestamp():
    """Retrieve the most recent last_updated timestamp in the database."""
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute("SELECT MAX(last_updated) as max_updated FROM movies")
    row = cursor.fetchone()
    conn.close()
    return row['max_updated'] if row and row['max_updated'] else None

def purge_stale_category_rows(category, before_ts):
    """
    Remove rows of a category that were not refreshed in the current sync run
    (last_updated older than before_ts). Keeps daily-refreshed rows (Top 10, trending...) current.
    """
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute(
        "DELETE FROM movies WHERE category = ? AND last_updated < ?",
        (category, before_ts)
    )
    deleted = cursor.rowcount
    conn.commit()
    conn.close()
    return deleted

def cleanup_stale_category_movies(today_str=None):
    """
    Remove stale entries from 'coming_soon' (where release_date is today or in the past)
    and from 'today_release' (where release_date is not today).
    """
    if not today_str:
        today_str = datetime.now().strftime("%Y-%m-%d")
    
    conn = get_db_connection()
    cursor = conn.cursor()
    
    # 1. Remove items from coming_soon that are released today or earlier, or have no valid future date
    cursor.execute("""
        DELETE FROM movies 
        WHERE category = 'coming_soon' 
          AND (release_date <= ? OR release_date IS NULL OR release_date = '')
    """, (today_str,))
    deleted_coming_soon = cursor.rowcount
    
    # 2. Remove items from today_release that do not match today's date
    cursor.execute("""
        DELETE FROM movies 
        WHERE category = 'today_release' 
          AND (release_date != ? OR release_date IS NULL OR release_date = '')
    """, (today_str,))
    deleted_today_release = cursor.rowcount
    
    conn.commit()
    conn.close()
    return {"coming_soon": deleted_coming_soon, "today_release": deleted_today_release}


def upsert_free_movie(movie_data):
    """Insert or update a free full YouTube movie."""
    conn = get_db_connection()
    cursor = conn.cursor()
    now = datetime.utcnow().isoformat()
    
    cursor.execute("""
        INSERT INTO free_movies (
            youtube_video_id, title, thumbnail_url, channel_name,
            channel_id, language, published_at, last_updated
        ) VALUES (
            :youtube_video_id, :title, :thumbnail_url, :channel_name,
            :channel_id, :language, :published_at, :last_updated
        )
        ON CONFLICT(youtube_video_id) DO UPDATE SET
            title = excluded.title,
            thumbnail_url = excluded.thumbnail_url,
            channel_name = excluded.channel_name,
            channel_id = excluded.channel_id,
            language = excluded.language,
            published_at = excluded.published_at,
            last_updated = excluded.last_updated
    """, {
        'youtube_video_id': movie_data.get('youtube_video_id'),
        'title': movie_data.get('title'),
        'thumbnail_url': movie_data.get('thumbnail_url', ''),
        'channel_name': movie_data.get('channel_name', ''),
        'channel_id': movie_data.get('channel_id', ''),
        'language': movie_data.get('language', 'Hindi'),
        'published_at': movie_data.get('published_at', ''),
        'last_updated': now
    })
    conn.commit()
    conn.close()

def get_all_free_movies():
    """Retrieve all free movies sorted by publish date / id."""
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute("SELECT * FROM free_movies ORDER BY published_at DESC, id DESC")
    rows = cursor.fetchall()
    conn.close()
    return [dict(row) for row in rows]

def get_free_movies(language=None):
    """Retrieve free movies filtered by language, or all if language is None."""
    conn = get_db_connection()
    cursor = conn.cursor()
    if language:
        cursor.execute("SELECT * FROM free_movies WHERE language = ? ORDER BY published_at DESC, id DESC", (language,))
    else:
        cursor.execute("SELECT * FROM free_movies ORDER BY published_at DESC, id DESC")
    rows = cursor.fetchall()
    conn.close()
    return [dict(row) for row in rows]

def get_free_movies_languages():
    """Retrieve distinct languages available in free_movies."""
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute("SELECT DISTINCT language FROM free_movies ORDER BY language ASC")
    rows = cursor.fetchall()
    conn.close()
    return [row['language'] for row in rows if row['language']]


def _is_fake_seed_channel(channel_id):
    cid = (channel_id or "").strip()
    return cid.startswith(("UC_hindi_", "UC_eng_", "UC_kor_"))


def purge_fake_and_excess_free_movies(per_lang_limit=40):
    """
    Remove hardcoded fake placeholder seed entries whenever real YouTube movies
    exist for that language, and cap stored rows per language so the SQLite table
    and HTML payload never grow unbounded.
    """
    conn = get_db_connection()
    cursor = conn.cursor()

    cursor.execute("SELECT DISTINCT language FROM free_movies")
    langs = [r["language"] for r in cursor.fetchall() if r["language"]]

    removed_fake = 0
    removed_excess = 0
    for lang in langs:
        cursor.execute(
            """
            SELECT COUNT(*) as cnt FROM free_movies
            WHERE language = ?
              AND (channel_id IS NULL OR (channel_id NOT LIKE 'UC_hindi_%' AND channel_id NOT LIKE 'UC_eng_%' AND channel_id NOT LIKE 'UC_kor_%'))
            """,
            (lang,),
        )
        real_cnt = cursor.fetchone()["cnt"]
        if real_cnt > 0:
            cursor.execute(
                """
                DELETE FROM free_movies
                WHERE language = ?
                  AND (channel_id LIKE 'UC_hindi_%' OR channel_id LIKE 'UC_eng_%' OR channel_id LIKE 'UC_kor_%')
                """,
                (lang,),
            )
            removed_fake += cursor.rowcount

        if per_lang_limit and per_lang_limit > 0:
            cursor.execute(
                """
                DELETE FROM free_movies
                WHERE language = ?
                  AND id NOT IN (
                      SELECT id FROM free_movies
                      WHERE language = ?
                      ORDER BY published_at DESC, id DESC
                      LIMIT ?
                  )
                """,
                (lang, lang, per_lang_limit),
            )
            removed_excess += cursor.rowcount

    conn.commit()
    conn.close()
    return {"removed_fake": removed_fake, "removed_excess": removed_excess}


def get_free_movies_capped(per_lang_limit=30):
    """Retrieve at most per_lang_limit real free movies per language (newest first)."""
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute("SELECT DISTINCT language FROM free_movies ORDER BY language ASC")
    langs = [r["language"] for r in cursor.fetchall() if r["language"]]

    result = []
    for lang in langs:
        cursor.execute(
            """
            SELECT * FROM free_movies
            WHERE language = ?
              AND (channel_id IS NULL OR (channel_id NOT LIKE 'UC_hindi_%' AND channel_id NOT LIKE 'UC_eng_%' AND channel_id NOT LIKE 'UC_kor_%'))
            ORDER BY published_at DESC, id DESC
            LIMIT ?
            """,
            (lang, per_lang_limit),
        )
        rows = [dict(r) for r in cursor.fetchall()]
        if not rows:
            cursor.execute(
                """
                SELECT * FROM free_movies
                WHERE language = ?
                ORDER BY published_at DESC, id DESC
                LIMIT ?
                """,
                (lang, per_lang_limit),
            )
            rows = [dict(r) for r in cursor.fetchall()]
        result.extend(rows)

    conn.close()
    result.sort(key=lambda m: (m.get("published_at") or "", m.get("id") or 0), reverse=True)
    return result


def get_cached_ratings(max_age_days=7):
    """Return {(media_type, tmdb_id): imdb_rating} for recently refreshed titles with valid ratings."""
    cutoff = (datetime.utcnow() - timedelta(days=max_age_days)).isoformat()
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute(
        """
        SELECT media_type, tmdb_id, MAX(imdb_rating) as rating
        FROM movies
        WHERE imdb_rating IS NOT NULL AND imdb_rating > 0 AND last_updated >= ?
        GROUP BY media_type, tmdb_id
        """,
        (cutoff,),
    )
    ratings = {(r["media_type"], r["tmdb_id"]): float(r["rating"]) for r in cursor.fetchall()}
    conn.close()
    return ratings


def get_movie_by_tmdb_id(tmdb_id, media_type=None):
    """
    Fetch the best-enriched record for a title across categories, combining
    all known watch providers and category labels for dedicated SEO detail pages.
    """
    conn = get_db_connection()
    cursor = conn.cursor()
    if media_type:
        cursor.execute(
            "SELECT * FROM movies WHERE tmdb_id = ? AND media_type = ? ORDER BY last_updated DESC",
            (tmdb_id, media_type),
        )
    else:
        cursor.execute(
            "SELECT * FROM movies WHERE tmdb_id = ? ORDER BY last_updated DESC",
            (tmdb_id,),
        )
    rows = [dict(r) for r in cursor.fetchall()]
    conn.close()
    if not rows:
        return None

    # Score rows to pick the richest primary record
    def _richness(r):
        return (
            1 if r.get("cast_json") else 0,
            1 if r.get("backdrop_url") else 0,
            1 if r.get("trailer_youtube_key") else 0,
            1 if r.get("watch_provider") else 0,
            1 if r.get("imdb_rating") else 0,
            len(r.get("overview") or ""),
        )

    best = dict(max(rows, key=_richness))

    # Merge unique providers, categories, and any missing rich metadata across all rows for this title
    providers = []
    categories = []
    for r in rows:
        cat = r.get("category")
        if cat and cat not in categories:
            categories.append(cat)
        for p in (r.get("watch_provider") or "").split(","):
            p_clean = p.strip()
            if p_clean and p_clean.lower() != "free to watch" and p_clean not in providers:
                providers.append(p_clean)
        for field in ("runtime", "cast_json", "director", "certification", "tagline", "vote_count"):
            if not best.get(field) and r.get(field):
                best[field] = r.get(field)
    if providers:
        best["watch_provider"] = ", ".join(providers[:5])
    best["categories"] = categories
    return best


def get_movies_by_keys(keys):
    """Fetch distinct movies for a list of (media_type, tmdb_id) tuples (used by Shareable Watchlist URLs)."""
    results = []
    for media_type, tmdb_id in keys[:30]:
        item = get_movie_by_tmdb_id(tmdb_id, media_type=media_type)
        if item:
            results.append(item)
    return results


def get_similar_movies(tmdb_id, media_type, genres="", language="", limit=12):
    """Return distinct related titles matching genre or language for internal SEO linking."""
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute(
        """
        SELECT * FROM movies
        WHERE NOT (tmdb_id = ? AND media_type = ?)
          AND poster_url IS NOT NULL AND poster_url != ''
        GROUP BY tmdb_id, media_type
        ORDER BY imdb_rating DESC NULLS LAST, release_date DESC
        LIMIT 120
        """,
        (tmdb_id, media_type),
    )
    pool = [dict(r) for r in cursor.fetchall()]
    conn.close()

    target_genres = {g.strip().lower() for g in (genres or "").split(",") if g.strip()}
    target_lang = (language or "").strip().upper()

    def _sim_score(m):
        m_genres = {g.strip().lower() for g in (m.get("genres") or "").split(",") if g.strip()}
        overlap = len(target_genres & m_genres)
        same_type = 1 if m.get("media_type") == media_type else 0
        same_lang = 1 if (m.get("language") or "").strip().upper() == target_lang else 0
        rating = float(m.get("imdb_rating") or 0)
        return (overlap * 3 + same_type * 2 + same_lang * 2, rating)

    pool.sort(key=_sim_score, reverse=True)
    return pool[:limit]


def get_all_distinct_titles():
    """Return distinct titles for sitemap.xml and SEO directory generation."""
    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute(
        """
        SELECT tmdb_id, media_type, title, MAX(last_updated) as last_updated,
               MAX(imdb_rating) as imdb_rating, MAX(watch_provider) as watch_provider
        FROM movies
        WHERE tmdb_id IS NOT NULL AND title IS NOT NULL AND title != ''
        GROUP BY tmdb_id, media_type
        ORDER BY imdb_rating DESC NULLS LAST, last_updated DESC
        """
    )
    rows = [dict(r) for r in cursor.fetchall()]
    conn.close()
    return rows

