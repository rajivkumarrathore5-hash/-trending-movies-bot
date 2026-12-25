/**
 * CINEPULSE V3 - Netflix-style client
 * Features: Normalized lean payload hydration, 5-slide fresh Hero Spotlight,
 * Quick OTT Platform filter pills, 1-Tap Mood Picker, Global Live TMDb Search (/api/search),
 * Shareable Personal Watchlist (?list=...), Coming Soon countdowns, Rich Cast/Runtime modal,
 * Surprise Me picker, WhatsApp/Copy share, and PWA install prompt.
 */
document.addEventListener("DOMContentLoaded", () => {
    const PLACEHOLDER_POSTER_URL = "/static/placeholder_poster.svg";
    const WATCHLIST_STORAGE_KEY = "cinepulse_watchlist_v1";
    const PAGE = document.body.dataset.page || "home";
    const INITIAL_OTT = document.body.dataset.ott || "";
    const INITIAL_BROWSE = document.body.dataset.browse || "";
    const INITIAL_GENRE = document.body.dataset.initialGenre || "";
    const INITIAL_LANG = document.body.dataset.initialLang || "";
    const SITE_URL = (document.body.dataset.siteUrl || window.location.origin).replace(/\/$/, "");

    const OTT_SEARCH_URLS_FALLBACK = {
        "Netflix": "https://www.netflix.com/search?q={query}",
        "Amazon Prime Video": "https://www.primevideo.com/search/?phrase={query}",
        "Prime Video": "https://www.primevideo.com/search/?phrase={query}",
        "Amazon Video": "https://www.primevideo.com/search/?phrase={query}",
        "Amazon Prime Video with Ads": "https://www.primevideo.com/search/?phrase={query}",
        "Amazon Prime Video Free with Ads": "https://www.primevideo.com/search/?phrase={query}",
        "Amazon MX Player": "https://www.primevideo.com/search/?phrase={query}",
        "MX Player": "https://www.primevideo.com/search/?phrase={query}",
        "JioCinema": "https://www.hotstar.com/in/search?q={query}",
        "JioHotstar": "https://www.hotstar.com/in/search?q={query}",
        "Disney+ Hotstar": "https://www.hotstar.com/in/search?q={query}",
        "Hotstar": "https://www.hotstar.com/in/search?q={query}",
        "SonyLIV": "https://www.sonyliv.com/search?q={query}",
        "Sony LIV": "https://www.sonyliv.com/search?q={query}",
        "Sony Liv": "https://www.sonyliv.com/search?q={query}",
        "ZEE5": "https://www.zee5.com/search?q={query}",
        "Zee5": "https://www.zee5.com/search?q={query}",
        "TVFPlay": "https://tvfplay.com/search?q={query}",
        "TVF Play": "https://tvfplay.com/search?q={query}",
        "Aha": "https://www.aha.video/search?q={query}",
        "Apple TV": "https://tv.apple.com/in/search?term={query}",
        "YouTube": "https://www.youtube.com/results?search_query={query}",
        "BookMyShow": "https://in.bookmyshow.com/explore/movies?search={query}",
        "In Theatres": "https://in.bookmyshow.com/explore/movies?search={query}"
    };

    // --- State ---
    let appData = {
        rows: [],
        hero_items: [],
        free_movies: [],
        free_movies_languages: [],
        genres: [],
        languages: [],
        last_updated: null,
        ott_search_urls: {},
        ott_hubs: [],
        mood_filters: []
    };
    let activeFilters = { search: "", genre: INITIAL_GENRE, language: INITIAL_LANG, ott: INITIAL_OTT, mood: "" };
    let activeFreeLanguage = "all";
    let showWatchlistOnly = false;
    let currentModalMovie = null;
    let liveSearchController = null;
    let liveSearchTimer = null;

    // --- DOM ---
    const $ = (id) => document.getElementById(id);
    const rowsContainer = $("rows-container");
    const globalSearchContainer = $("global-search-container");
    const sharedWatchlistContainer = $("shared-watchlist-container");
    const searchInput = $("search-input");
    const clearSearchBtn = $("clear-search-btn");
    const genreFilter = $("genre-filter");
    const languageFilter = $("language-filter");
    const filterStatusBar = $("filter-status-bar");
    const filterStatusText = $("filter-status-text");
    const noResultsBox = $("no-results-box");
    const navbar = $("navbar");
    const toastEl = $("toast-msg");

    const movieModal = $("movie-modal");
    const modalVideoContainer = $("modal-video-container");
    const modalYoutubeIframe = $("modal-youtube-iframe");
    const modalPlayTrailerBtn = $("modal-play-trailer-btn");
    const modalWatchlistBtn = $("modal-watchlist-btn");
    const modalWhatsappBtn = $("modal-whatsapp-btn");
    const modalCopyLinkBtn = $("modal-copy-link-btn");
    const modalFullPageBtn = $("modal-full-page-btn");
    const modalSurpriseAgainBtn = $("modal-surprise-again-btn");

    // --- Helpers ---
    function escapeHtml(str) {
        if (!str) return "";
        return String(str).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;").replace(/'/g, "&#039;");
    }

    function slugify(str) {
        return String(str || "")
            .toLowerCase()
            .replace(/[^a-z0-9]+/g, "-")
            .replace(/^-+|-+$/g, "") || "title";
    }

    function getDetailPath(movie) {
        if (!movie || !movie.tmdb_id) return "/";
        const kind = movie.media_type === "tv" ? "tv" : "movie";
        return `/${kind}/${movie.tmdb_id}-${slugify(movie.title)}`;
    }

    function getSiteOrigin() {
        return (window.location.hostname === "127.0.0.1" || window.location.hostname === "localhost")
            ? window.location.origin
            : SITE_URL;
    }

    function getAbsoluteShareUrl(movie) {
        return `${getSiteOrigin()}${getDetailPath(movie)}`;
    }

    function formatRuntime(mins, mediaType) {
        if (!mins || Number(mins) <= 0) return "";
        const m = Math.round(Number(mins));
        if (mediaType === "tv") return `${m}m / ep`;
        const h = Math.floor(m / 60);
        const rem = m % 60;
        if (h && rem) return `${h}h ${rem}m`;
        return h ? `${h}h` : `${rem}m`;
    }

    function getComingSoonCountdown(releaseDateStr) {
        if (!releaseDateStr || releaseDateStr.length < 10) return "";
        const target = new Date(releaseDateStr.slice(0, 10) + "T00:00:00");
        const now = new Date();
        now.setHours(0, 0, 0, 0);
        const diffDays = Math.round((target - now) / 86400000);
        if (diffDays <= 0 || diffDays > 60) return "";
        if (diffDays === 1) return "Tomorrow";
        return `In ${diffDays}d`;
    }

    function showToast(msg) {
        if (!toastEl) return;
        toastEl.textContent = msg;
        toastEl.classList.add("show");
        clearTimeout(window._cpToastTimer);
        window._cpToastTimer = setTimeout(() => toastEl.classList.remove("show"), 2600);
    }

    function getOttSearchUrl(providerName, title) {
        if (!providerName) return "#";
        const p = providerName.trim();
        const q = encodeURIComponent((title || "").trim());
        const mapping = Object.keys(appData.ott_search_urls || {}).length ? appData.ott_search_urls : OTT_SEARCH_URLS_FALLBACK;
        if (mapping[p]) return mapping[p].replace("{query}", q);
        const lp = p.toLowerCase();
        for (const [key, tpl] of Object.entries(mapping)) {
            if (lp.includes(key.toLowerCase()) || key.toLowerCase().includes(lp)) return tpl.replace("{query}", q);
        }
        return `https://www.google.com/search?q=${q}+${encodeURIComponent(p)}`;
    }

    function formatTimeAgo(iso) {
        if (!iso) return "Updated recently";
        const s = Math.floor((Date.now() - new Date(iso + (iso.endsWith("Z") ? "" : "Z")).getTime()) / 1000);
        if (isNaN(s) || s < 60) return "Updated just now";
        const m = Math.floor(s / 60);
        if (m < 60) return `Updated ${m}m ago`;
        const h = Math.floor(m / 60);
        if (h < 24) return `Updated ${h}h ago`;
        const d = Math.floor(h / 24);
        return d === 1 ? "Updated yesterday" : `Updated ${d} days ago`;
    }

    function updateTimestamps() {
        const text = formatTimeAgo(appData.last_updated);
        const f = $("footer-update-text");
        if (f) f.textContent = `${text} • Auto-syncs daily`;
    }

    function getLanguageDisplayName(code) {
        const map = {
            EN: "English", HI: "Hindi", TE: "Telugu", TA: "Tamil", ML: "Malayalam", KN: "Kannada",
            JA: "Japanese", KO: "Korean", ES: "Spanish", FR: "French"
        };
        return map[code] ? `${map[code]} (${code})` : code;
    }

    // --- Hydrate Normalized Payload (catalog + row_ids -> hydrated rows) ---
    function hydratePayload(raw) {
        const out = { ...appData, ...raw };
        if (raw.catalog && raw.row_ids) {
            for (const [rk, ids] of Object.entries(raw.row_ids)) {
                out[rk] = (ids || []).map(id => raw.catalog[id]).filter(Boolean);
            }
            out.hero_items = (raw.hero_ids || []).map(id => raw.catalog[id]).filter(Boolean);
        }
        return out;
    }

    // --- Watchlist (localStorage + Shareable ?list=...) ---
    function getWatchlist() {
        try {
            const parsed = JSON.parse(localStorage.getItem(WATCHLIST_STORAGE_KEY) || "[]");
            return Array.isArray(parsed) ? parsed : [];
        } catch {
            return [];
        }
    }

    function saveWatchlist(list) {
        try { localStorage.setItem(WATCHLIST_STORAGE_KEY, JSON.stringify(list)); } catch {}
        updateWatchlistCountUI();
    }

    function movieKey(m) {
        return `${m.media_type || "movie"}-${m.tmdb_id}`;
    }

    function shortCode(m) {
        return `${m.media_type === "tv" ? "t" : "m"}${m.tmdb_id}`;
    }

    function getShareableWatchlistUrl(items) {
        const codes = (items || []).slice(0, 20).map(shortCode).join(",");
        return `${getSiteOrigin()}/?list=${encodeURIComponent(codes)}`;
    }

    function isInWatchlist(m) {
        if (!m || !m.tmdb_id) return false;
        const k = movieKey(m);
        return getWatchlist().some(x => movieKey(x) === k);
    }

    function toggleWatchlist(movie) {
        if (!movie || !movie.tmdb_id) return false;
        let list = getWatchlist();
        const k = movieKey(movie);
        const idx = list.findIndex(x => movieKey(x) === k);
        let added = false;
        if (idx >= 0) {
            list.splice(idx, 1);
            showToast(`Removed "${movie.title}" from My List`);
        } else {
            list.unshift({
                tmdb_id: movie.tmdb_id,
                media_type: movie.media_type || "movie",
                title: movie.title,
                poster_url: movie.poster_url,
                backdrop_url: movie.backdrop_url,
                imdb_rating: movie.imdb_rating,
                release_date: movie.release_date,
                genres: movie.genres,
                language: movie.language,
                overview: movie.overview,
                trailer_youtube_key: movie.trailer_youtube_key,
                watch_provider: movie.watch_provider,
                runtime: movie.runtime,
                director: movie.director,
                certification: movie.certification,
                tagline: movie.tagline,
                cast_json: movie.cast_json
            });
            added = true;
            showToast(`Saved "${movie.title}" to My List`);
        }
        saveWatchlist(list);
        syncHeroWatchlistBtn();
        if (currentModalMovie && movieKey(currentModalMovie) === k) {
            syncModalWatchlistBtn(currentModalMovie);
        }
        renderAll();
        return added;
    }

    function updateWatchlistCountUI() {
        const count = getWatchlist().length;
        const badge = $("nav-watchlist-count");
        const navBtn = $("btn-watchlist-nav");
        if (badge) badge.textContent = String(count);
        if (navBtn) {
            navBtn.classList.toggle("has-items", count > 0);
            navBtn.classList.toggle("active", showWatchlistOnly);
        }
    }

    // --- Shared Watchlist (?list=m550,t1399) Loader ---
    async function loadSharedWatchlistFromUrl() {
        const listParam = new URLSearchParams(window.location.search).get("list");
        if (!listParam || !listParam.trim() || !sharedWatchlistContainer) return;
        try {
            const res = await fetch(`/api/watchlist-lookup?ids=${encodeURIComponent(listParam.trim())}`);
            if (!res.ok) return;
            const payload = await res.json();
            const items = payload.items || [];
            if (!items.length) return;

            sharedWatchlistContainer.innerHTML = "";
            const sec = buildSection({
                key: "shared_watchlist",
                title: `Shared Watchlist (${items.length} picks)`,
                type: "shared_watchlist"
            }, items, false);
            sharedWatchlistContainer.appendChild(sec);
        } catch (err) {
            console.error("Shared watchlist lookup failed:", err);
        }
    }

    // --- OTT, Mood & Page-level filtering ---
    function getActiveOttHub() {
        if (!activeFilters.ott || activeFilters.ott === "imdb8") return null;
        return (appData.ott_hubs || []).find(h => h.slug === activeFilters.ott) || null;
    }

    function getActiveMood() {
        if (!activeFilters.mood) return null;
        return (appData.mood_filters || []).find(m => m.slug === activeFilters.mood) || null;
    }

    function pageRows() {
        const rows = appData.rows || [];
        if (PAGE === "web-series") return rows.filter(r => r.series);
        if (PAGE === "tv") return rows.filter(r => r.type !== "free");
        return rows;
    }

    function pageItems(list) {
        if (PAGE === "movies") return list.filter(m => m.media_type !== "tv");
        if (PAGE === "tv" || PAGE === "web-series") return list.filter(m => m.media_type === "tv");
        return list;
    }

    function matchesOttFilter(m, rowKey) {
        const ott = activeFilters.ott;
        if (!ott) return true;
        if (ott === "imdb8") return Number(m.imdb_rating || 0) >= 8.0;
        const hub = getActiveOttHub();
        if (!hub) return true;
        if (rowKey && (hub.row_keys || []).includes(rowKey)) return true;
        const prov = (m.watch_provider || "").toLowerCase();
        return (hub.match || []).some(needle => prov.includes(needle));
    }

    function matchesMoodFilter(m) {
        const mood = getActiveMood();
        if (!mood) return true;
        if (mood.genres && mood.genres.length) {
            const mg = (m.genres || "").toLowerCase();
            if (!mood.genres.some(g => mg.includes(g.toLowerCase()))) return false;
        }
        if (mood.languages && mood.languages.length) {
            if (!mood.languages.includes((m.language || "").toUpperCase())) return false;
        }
        if (mood.min_rating && Number(m.imdb_rating || 0) < mood.min_rating) return false;
        if (mood.max_runtime) {
            if (m.media_type === "tv") return false;
            const rt = Number(m.runtime || 0);
            if (!rt || rt > mood.max_runtime) return false;
        }
        return true;
    }

    function matchesFilters(m, rowKey = "") {
        if (activeFilters.search) {
            const t = activeFilters.search.toLowerCase();
            const hay = `${m.title || ""} ${m.overview || ""} ${m.watch_provider || ""} ${m.director || ""} ${m.cast_json || ""}`.toLowerCase();
            if (!hay.includes(t)) return false;
        }
        if (activeFilters.genre && !(m.genres || "").toLowerCase().includes(activeFilters.genre.toLowerCase())) return false;
        if (activeFilters.language && (m.language || "").toUpperCase() !== activeFilters.language.toUpperCase()) return false;
        if (!matchesOttFilter(m, rowKey)) return false;
        if (!matchesMoodFilter(m)) return false;
        return true;
    }

    const ROW_PLATFORM_LABEL = {
        ott_netflix: "Netflix",
        ott_prime: "Amazon Prime Video",
        ott_hotstar: "JioHotstar",
        ott_zee5: "Zee5",
        mx_player_movies: "Amazon MX Player",
        mx_player_series: "Amazon MX Player"
    };

    // --- Cards ---
    function createMovieCard(movie, rowKey = "") {
        const card = document.createElement("article");
        card.className = "movie-card";
        card.tabIndex = 0;

        const rating = movie.imdb_rating ? Number(movie.imdb_rating).toFixed(1) : null;
        const year = movie.release_date ? movie.release_date.split("-")[0] : "";
        const genres = movie.genres ? movie.genres.split(",").slice(0, 2).map(g => g.trim()).join(" • ") : "";
        const poster = (movie.poster_url && movie.poster_url.trim()) ? movie.poster_url : PLACEHOLDER_POSTER_URL;
        const saved = isInWatchlist(movie);
        const detailPath = getDetailPath(movie);
        const countdown = getComingSoonCountdown(movie.release_date);

        const rowPlatform = rowKey ? (ROW_PLATFORM_LABEL[rowKey] || "") : "";
        const displayProvider = rowPlatform || ((movie.watch_provider && movie.watch_provider.trim()) ? movie.watch_provider.split(",")[0].trim() : "");
        let providerHtml = "";
        if (displayProvider) {
            const first = displayProvider;
            const isTheatre = first === "In Theatres";
            providerHtml = `<a href="${escapeHtml(getOttSearchUrl(first, movie.title))}" target="_blank" rel="noopener noreferrer"
                class="badge-provider-card ${isTheatre ? "badge-theatre" : ""}" title="${isTheatre ? "Book tickets on BookMyShow" : "Watch " + escapeHtml(movie.title) + " on " + escapeHtml(first)}">
                <i class="fa-solid ${isTheatre ? "fa-ticket" : "fa-circle-play"}"></i><span>${escapeHtml(first)}</span></a>`;
        }

        const topLeftBadge = countdown
            ? `<span class="badge-countdown card-rating"><i class="fa-regular fa-calendar"></i> ${escapeHtml(countdown)}</span>`
            : (rating ? `<span class="badge-imdb card-rating"><i class="fa-solid fa-star"></i> ${rating}</span>` : "");

        card.innerHTML = `
            <div class="card-poster-wrap">
                <img class="card-poster" src="${escapeHtml(poster)}" alt="${escapeHtml(movie.title)} poster" width="200" height="300"
                     loading="lazy" decoding="async">
                ${topLeftBadge}
                <button type="button" class="card-wl-btn ${saved ? "saved" : ""}" title="${saved ? "Remove from My List" : "Save to My List"}" aria-label="${saved ? "Remove from My List" : "Save to My List"}">
                    <i class="fa-${saved ? "solid" : "regular"} fa-bookmark"></i>
                </button>
                ${providerHtml}
                <div class="card-overlay">
                    <p class="card-overlay-meta">${year}${year && genres ? " • " : ""}${escapeHtml(genres)}</p>
                    <div class="card-actions">
                        <button type="button" class="card-btn card-btn-play" title="Watch trailer" aria-label="Watch trailer of ${escapeHtml(movie.title)}"><i class="fa-solid fa-play"></i></button>
                        <button type="button" class="card-btn card-btn-info" title="Quick info" aria-label="Quick info about ${escapeHtml(movie.title)}"><i class="fa-solid fa-chevron-down"></i></button>
                        <a href="${escapeHtml(detailPath)}" class="card-btn card-btn-page" title="Open full page" aria-label="Open full page for ${escapeHtml(movie.title)}"><i class="fa-solid fa-arrow-up-right-from-square"></i></a>
                    </div>
                </div>
            </div>
            <h3 class="card-title" title="${escapeHtml(movie.title)}">${escapeHtml(movie.title)}</h3>`;

        const img = card.querySelector("img");
        img.addEventListener("error", () => { img.onerror = null; img.src = PLACEHOLDER_POSTER_URL; img.classList.add("placeholder-poster"); }, { once: true });
        const stop = (e) => e.stopPropagation();
        const prov = card.querySelector(".badge-provider-card");
        if (prov) prov.addEventListener("click", stop);
        card.querySelector(".card-btn-page").addEventListener("click", stop);
        card.querySelector(".card-wl-btn").addEventListener("click", (e) => { stop(e); toggleWatchlist(movie); });
        card.querySelector(".card-btn-play").addEventListener("click", (e) => { stop(e); openModal(movie, true); });
        card.querySelector(".card-btn-info").addEventListener("click", (e) => { stop(e); openModal(movie, false); });
        card.addEventListener("click", () => openModal(movie, false));
        card.addEventListener("keydown", (e) => { if (e.key === "Enter") openModal(movie, false); });
        return card;
    }

    function createTop10Card(movie, index) {
        const wrap = document.createElement("div");
        wrap.className = `top10-item ${index + 1 >= 10 ? "two-digit" : ""}`;
        const num = document.createElement("span");
        num.className = "top10-number";
        num.setAttribute("aria-hidden", "true");
        num.textContent = index + 1;
        wrap.appendChild(num);
        wrap.appendChild(createMovieCard(movie));
        return wrap;
    }

    function createFreeMovieCard(movie) {
        const card = document.createElement("article");
        card.className = "free-movie-card";
        card.tabIndex = 0;
        const thumb = (movie.thumbnail_url && movie.thumbnail_url.trim()) ? movie.thumbnail_url : PLACEHOLDER_POSTER_URL;
        card.innerHTML = `
            <div class="free-card-poster-wrap">
                <img src="${escapeHtml(thumb)}" alt="${escapeHtml(movie.title)}" width="320" height="180" loading="lazy" decoding="async">
                <span class="badge-free-tag"><i class="fa-solid fa-play"></i> Free</span>
                <div class="card-overlay center"><div class="card-btn card-btn-play big"><i class="fa-solid fa-play"></i></div></div>
            </div>
            <h3 class="card-title" title="${escapeHtml(movie.title)}">${escapeHtml(movie.title)}</h3>
            <p class="free-card-meta">${escapeHtml(movie.language || "")} • ${escapeHtml(movie.channel_name || "YouTube")}</p>`;
        const img = card.querySelector("img");
        img.addEventListener("error", () => { img.onerror = null; img.src = PLACEHOLDER_POSTER_URL; }, { once: true });
        card.addEventListener("click", () => openFreeMovieModal(movie));
        card.addEventListener("keydown", (e) => { if (e.key === "Enter") openFreeMovieModal(movie); });
        return card;
    }

    // --- Section / slider builder ---
    function buildSection(row, items, isFree) {
        const section = document.createElement("section");
        section.className = `movie-section ${row.type === "top10" ? "top10-section" : ""} ${row.type === "watchlist" || row.type === "shared_watchlist" ? "watchlist-section" : ""}`;
        section.id = `section-${row.key.replace(/_/g, "-")}`;

        const header = document.createElement("div");
        header.className = "section-header";
        header.innerHTML = `<h2 class="section-title">${escapeHtml(row.title)}</h2>`;

        if (row.type === "watchlist") {
            const actionsWrap = document.createElement("div");
            actionsWrap.className = "watchlist-header-actions";
            const shareUrl = getShareableWatchlistUrl(items);

            const waShare = document.createElement("a");
            waShare.className = "watchlist-share-btn wa";
            waShare.href = `https://wa.me/?text=${encodeURIComponent(`Check out my weekend watchlist on CinePulse (${items.length} picks): ${shareUrl}`)}`;
            waShare.target = "_blank";
            waShare.rel = "noopener noreferrer";
            waShare.innerHTML = '<i class="fa-brands fa-whatsapp"></i> Share List';

            const copyShare = document.createElement("button");
            copyShare.type = "button";
            copyShare.className = "watchlist-share-btn";
            copyShare.innerHTML = '<i class="fa-solid fa-link"></i> Copy Link';
            copyShare.addEventListener("click", async () => {
                try { await navigator.clipboard.writeText(shareUrl); showToast("Watchlist link copied! Share with friends."); } catch {}
            });

            const clearWlBtn = document.createElement("button");
            clearWlBtn.type = "button";
            clearWlBtn.className = "watchlist-clear-btn";
            clearWlBtn.innerHTML = '<i class="fa-solid fa-trash-can"></i> Clear';
            clearWlBtn.addEventListener("click", () => {
                saveWatchlist([]);
                showWatchlistOnly = false;
                updateWatchlistCountUI();
                showToast("Watchlist cleared");
                renderAll();
            });
            actionsWrap.append(waShare, copyShare, clearWlBtn);
            header.appendChild(actionsWrap);
        }

        if (row.type === "shared_watchlist") {
            const saveAllBtn = document.createElement("button");
            saveAllBtn.type = "button";
            saveAllBtn.className = "watchlist-share-btn wa";
            saveAllBtn.innerHTML = '<i class="fa-solid fa-bookmark"></i> Save All to My List';
            saveAllBtn.addEventListener("click", () => {
                const cur = getWatchlist();
                const existing = new Set(cur.map(movieKey));
                let addedCount = 0;
                items.forEach(m => {
                    if (!existing.has(movieKey(m))) {
                        cur.unshift(m);
                        existing.add(movieKey(m));
                        addedCount++;
                    }
                });
                saveWatchlist(cur);
                showToast(addedCount ? `Added ${addedCount} titles to My List!` : "All titles are already in My List");
                renderAll();
            });
            header.appendChild(saveAllBtn);
        }

        if (isFree) {
            const langs = ["all", ...(appData.free_movies_languages || [])];
            const tabs = document.createElement("div");
            tabs.className = "free-movies-tabs";
            tabs.id = "free-movies-tabs";
            langs.forEach(l => {
                const b = document.createElement("button");
                b.type = "button";
                b.className = `tab-pill ${l === activeFreeLanguage ? "active" : ""}`;
                b.textContent = l === "all" ? "All" : l;
                b.addEventListener("click", () => { activeFreeLanguage = l; renderAll(); });
                tabs.appendChild(b);
            });
            header.appendChild(tabs);
        }
        section.appendChild(header);

        const wrapper = document.createElement("div");
        wrapper.className = "row-wrapper";
        const scroller = document.createElement("div");
        scroller.className = `card-row ${isFree ? "free-row" : ""} ${row.type === "top10" ? "top10-row" : ""}`;
        scroller.id = `row-${row.key.replace(/_/g, "-")}`;

        items.forEach((m, i) => {
            if (isFree) scroller.appendChild(createFreeMovieCard(m));
            else if (row.type === "top10") scroller.appendChild(createTop10Card(m, i));
            else scroller.appendChild(createMovieCard(m, row.key));
        });

        const mkBtn = (dir) => {
            const b = document.createElement("button");
            b.type = "button";
            b.className = `row-arrow row-arrow-${dir}`;
            b.setAttribute("aria-label", dir === "left" ? "Scroll left" : "Scroll right");
            b.innerHTML = `<i class="fa-solid fa-chevron-${dir}"></i>`;
            b.addEventListener("click", () => scroller.scrollBy({ left: (dir === "left" ? -1 : 1) * scroller.clientWidth * 0.85, behavior: "smooth" }));
            return b;
        };
        const left = mkBtn("left"), right = mkBtn("right");
        const updateArrows = () => {
            left.classList.toggle("hidden", scroller.scrollLeft < 8);
            right.classList.toggle("hidden", scroller.scrollLeft + scroller.clientWidth >= scroller.scrollWidth - 8);
        };
        scroller.addEventListener("scroll", updateArrows, { passive: true });
        wrapper.append(left, scroller, right);
        section.appendChild(wrapper);
        requestAnimationFrame(updateArrows);
        return section;
    }

    function renderAll() {
        rowsContainer.innerHTML = "";
        let total = 0;

        const wlItems = getWatchlist().filter(m => matchesFilters(m));
        if (showWatchlistOnly) {
            if (wlItems.length > 0) {
                rowsContainer.appendChild(
                    buildSection({ key: "my_watchlist", title: `My Watchlist (${wlItems.length})`, type: "watchlist" }, wlItems, false)
                );
                total += wlItems.length;
            }
            filterStatusBar.style.display = "flex";
            filterStatusText.textContent = `Showing My Watchlist — ${wlItems.length} saved`;
            noResultsBox.style.display = wlItems.length === 0 ? "block" : "none";
            return;
        } else if (wlItems.length > 0 && !activeFilters.search && !activeFilters.ott && !activeFilters.genre && !activeFilters.language && !activeFilters.mood) {
            rowsContainer.appendChild(
                buildSection({ key: "my_watchlist", title: `My Watchlist (${wlItems.length})`, type: "watchlist" }, wlItems, false)
            );
        }

        const hasFilters = Boolean(activeFilters.search || activeFilters.genre || activeFilters.language || activeFilters.ott || activeFilters.mood);

        pageRows().forEach(row => {
            if (row.type === "free") {
                if ((activeFilters.ott && activeFilters.ott !== "free") || activeFilters.mood) return;
                let list = appData.free_movies || [];
                if (activeFreeLanguage !== "all") list = list.filter(m => (m.language || "").toLowerCase() === activeFreeLanguage.toLowerCase());
                if (activeFilters.search) {
                    const t = activeFilters.search.toLowerCase();
                    list = list.filter(m => (m.title || "").toLowerCase().includes(t) || (m.channel_name || "").toLowerCase().includes(t));
                }
                if (activeFilters.genre || activeFilters.language) list = [];
                const minFree = hasFilters ? 1 : 5;
                if (list.length >= minFree) { rowsContainer.appendChild(buildSection(row, list, true)); total += list.length; }
                return;
            }
            let list = pageItems(appData[row.key] || []).filter(m => matchesFilters(m, row.key));
            if (row.type === "top10") list = list.slice(0, 10);
            const minRequired = (row.type === "top10" || hasFilters) ? 1 : 5;
            if (list.length >= minRequired) { rowsContainer.appendChild(buildSection(row, list, false)); total += list.length; }
        });

        filterStatusBar.style.display = hasFilters ? "flex" : "none";
        if (hasFilters) {
            const d = [];
            if (activeFilters.ott) {
                const hub = getActiveOttHub();
                d.push(activeFilters.ott === "imdb8" ? "IMDb 8+" : (hub ? hub.label : activeFilters.ott));
            }
            if (activeFilters.mood) {
                const mood = getActiveMood();
                if (mood) d.push(mood.label);
            }
            if (activeFilters.search) d.push(`"${activeFilters.search}"`);
            if (activeFilters.genre) d.push(activeFilters.genre);
            if (activeFilters.language) d.push(getLanguageDisplayName(activeFilters.language));
            filterStatusText.textContent = `${d.join(" • ")} — ${total} curated results`;
        }
        const hasGlobalResults = globalSearchContainer && globalSearchContainer.childElementCount > 0;
        noResultsBox.style.display = (total === 0 && !hasGlobalResults) ? "block" : "none";
    }

    // --- Global Live TMDb Search (/api/search) ---
    function clearGlobalSearch() {
        if (liveSearchController) { liveSearchController.abort(); liveSearchController = null; }
        if (globalSearchContainer) globalSearchContainer.innerHTML = "";
    }

    async function runGlobalSearch(query) {
        if (!globalSearchContainer) return;
        const q = (query || "").trim();
        if (q.length < 2) {
            clearGlobalSearch();
            return;
        }
        if (liveSearchController) liveSearchController.abort();
        liveSearchController = new AbortController();

        try {
            const res = await fetch(`/api/search?q=${encodeURIComponent(q)}`, { signal: liveSearchController.signal });
            if (!res.ok) return;
            const payload = await res.json();
            if ((searchInput.value || "").trim() !== q) return;
            const hits = payload.results || [];
            globalSearchContainer.innerHTML = "";
            if (hits.length > 0) {
                globalSearchContainer.appendChild(
                    buildSection({
                        key: "global_search",
                        title: `Global Results for "${q}" (${hits.length})`,
                        type: "row"
                    }, hits, false)
                );
                noResultsBox.style.display = "none";
            }
        } catch (err) {
            if (err.name !== "AbortError") console.error("Global search error:", err);
        }
    }

    function populateDropdowns() {
        genreFilter.innerHTML = '<option value="">All Genres</option>';
        (appData.genres || []).forEach(g => genreFilter.add(new Option(g, g)));
        languageFilter.innerHTML = '<option value="">All Languages</option>';
        (appData.languages || []).forEach(l => languageFilter.add(new Option(getLanguageDisplayName(l), l)));
        if (activeFilters.genre) genreFilter.value = activeFilters.genre;
        if (activeFilters.language) languageFilter.value = activeFilters.language;
    }

    // --- Hero (5 curated brand-new trending titles, auto-slider + manual controls) ---
    let heroItems = [], heroIndex = 0, heroTimer = null, heroLayer = 1;
    const hero = {
        section: $("hero-spotlight"),
        b1: $("hero-backdrop-1"),
        b2: $("hero-backdrop-2"),
        content: $("hero-content"),
        badge: $("hero-badge"),
        title: $("hero-title"),
        imdb: $("hero-imdb"),
        year: $("hero-year"),
        genre: $("hero-genre"),
        provider: $("hero-provider"),
        overview: $("hero-overview"),
        dots: $("hero-indicators"),
        wlBtn: $("hero-watchlist-btn"),
        pageLink: $("hero-page-link"),
        prevBtn: $("hero-prev"),
        nextBtn: $("hero-next")
    };

    function syncHeroWatchlistBtn() {
        const m = heroItems[heroIndex];
        if (!hero.wlBtn || !m) return;
        const saved = isInWatchlist(m);
        hero.wlBtn.classList.toggle("active-wl", saved);
        hero.wlBtn.innerHTML = saved
            ? '<i class="fa-solid fa-bookmark"></i> <span>In My List</span>'
            : '<i class="fa-regular fa-bookmark"></i> <span>My List</span>';
    }

    function initHero() {
        let chosen = Array.isArray(appData.hero_items) ? appData.hero_items.filter(m => m && m.backdrop_url) : [];
        if (chosen.length < 5) {
            const pool = [
                ...(appData.trending_world || []),
                ...(appData.top10_india || []),
                ...(appData.trending_india || []),
                ...(appData.new_on_ott || [])
            ];
            const seen = new Set(chosen.map(movieKey));
            for (const m of pageItems(pool)) {
                const k = movieKey(m);
                if (seen.has(k) || !m.backdrop_url) continue;
                seen.add(k);
                chosen.push(m);
                if (chosen.length >= 5) break;
            }
        }
        heroItems = chosen.slice(0, 5);
        hero.section.style.display = heroItems.length ? "" : "none";
        if (!heroItems.length) return;

        hero.dots.innerHTML = "";
        heroItems.forEach((item, i) => {
            const d = document.createElement("button");
            d.type = "button";
            d.className = `hero-dot ${i === 0 ? "active" : ""}`;
            d.title = item.title || `Featured title ${i + 1}`;
            d.setAttribute("aria-label", `Show featured title ${i + 1}: ${item.title || ""}`);
            d.addEventListener("click", () => { showHero(i); startHeroTimer(); });
            hero.dots.appendChild(d);
        });
        heroIndex = 0;
        showHero(0, false);
        startHeroTimer();
    }

    function showHero(idx, animate = true) {
        heroIndex = (idx + heroItems.length) % heroItems.length;
        const m = heroItems[heroIndex];
        const [show, hide] = heroLayer === 1 ? [hero.b2, hero.b1] : [hero.b1, hero.b2];
        show.style.backgroundImage = `url('${m.backdrop_url}')`;
        show.classList.add("active");
        hide.classList.remove("active");
        heroLayer = heroLayer === 1 ? 2 : 1;

        const apply = () => {
            const relYear = m.release_date ? m.release_date.split("-")[0] : "";
            const freshTag = relYear ? ` • NEW ${relYear}` : "";
            hero.badge.textContent = `#${heroIndex + 1} Trending${freshTag}`;
            hero.title.textContent = m.title;
            hero.imdb.innerHTML = `<i class="fa-solid fa-star"></i> ${m.imdb_rating ? Number(m.imdb_rating).toFixed(1) : "N/A"}`;
            hero.year.textContent = relYear;
            hero.genre.textContent = m.genres ? m.genres.split(",").slice(0, 3).map(g => g.trim()).join(" • ") : "";
            hero.overview.textContent = m.overview || "";
            if (m.watch_provider && m.watch_provider.trim()) {
                const first = m.watch_provider.split(",")[0].trim();
                const isTheatre = first === "In Theatres";
                hero.provider.href = getOttSearchUrl(first, m.title);
                hero.provider.innerHTML = `<i class="fa-solid ${isTheatre ? "fa-ticket" : "fa-tv"}"></i> ${escapeHtml(first)}`;
                hero.provider.style.display = "inline-flex";
            } else {
                hero.provider.style.display = "none";
            }
            if (hero.pageLink) hero.pageLink.href = getDetailPath(m);
            syncHeroWatchlistBtn();
        };
        if (animate) {
            hero.content.classList.add("fading");
            setTimeout(() => { apply(); hero.content.classList.remove("fading"); }, 220);
        } else apply();
        hero.dots.querySelectorAll(".hero-dot").forEach((d, i) => d.classList.toggle("active", i === heroIndex));
    }

    function startHeroTimer() {
        clearInterval(heroTimer);
        if (heroItems.length > 1) heroTimer = setInterval(() => showHero(heroIndex + 1), 6500);
    }

    hero.section.addEventListener("mouseenter", () => clearInterval(heroTimer));
    hero.section.addEventListener("mouseleave", startHeroTimer);
    if (hero.prevBtn) hero.prevBtn.addEventListener("click", () => { showHero(heroIndex - 1); startHeroTimer(); });
    if (hero.nextBtn) hero.nextBtn.addEventListener("click", () => { showHero(heroIndex + 1); startHeroTimer(); });
    $("hero-trailer-btn").addEventListener("click", () => heroItems[heroIndex] && openModal(heroItems[heroIndex], true));
    $("hero-details-btn").addEventListener("click", () => heroItems[heroIndex] && openModal(heroItems[heroIndex], false));
    if (hero.wlBtn) hero.wlBtn.addEventListener("click", () => heroItems[heroIndex] && toggleWatchlist(heroItems[heroIndex]));

    // --- Surprise Me ("What Should I Watch Tonight?") ---
    function pickSurpriseMovie() {
        const seen = new Set();
        const pool = [];
        pageRows().forEach(row => {
            if (row.type === "free") return;
            pageItems(appData[row.key] || []).filter(m => matchesFilters(m, row.key)).forEach(m => {
                const k = movieKey(m);
                if (!seen.has(k)) {
                    seen.add(k);
                    pool.push(m);
                }
            });
        });
        if (!pool.length) {
            showToast("No titles match current filters — try clearing filters!");
            return;
        }
        const highRated = pool.filter(m => Number(m.imdb_rating || 0) >= 7.0);
        const candidates = highRated.length >= 3 ? highRated : pool;
        const pick = candidates[Math.floor(Math.random() * candidates.length)];
        showToast(`🎲 Tonight's Pick: ${pick.title}`);
        openModal(pick, false, true);
    }

    if ($("btn-surprise-me")) $("btn-surprise-me").addEventListener("click", pickSurpriseMovie);
    if (modalSurpriseAgainBtn) modalSurpriseAgainBtn.addEventListener("click", pickSurpriseMovie);

    // --- Modal (with Rich Runtime, Certification, Director, Cast + Live Enrichment for Global Search) ---
    function showModalShell() {
        movieModal.classList.add("active");
        movieModal.setAttribute("aria-hidden", "false");
        document.body.style.overflow = "hidden";
    }

    function playTrailer(key) {
        if (!key) return;
        modalYoutubeIframe.src = `https://www.youtube-nocookie.com/embed/${key}?autoplay=1&rel=0&modestbranding=1`;
        modalVideoContainer.style.display = "block";
    }

    function stopTrailer() {
        modalYoutubeIframe.src = "";
        modalVideoContainer.style.display = "none";
    }

    function syncModalWatchlistBtn(movie) {
        if (!modalWatchlistBtn) return;
        if (!movie || !movie.tmdb_id) {
            modalWatchlistBtn.style.display = "none";
            return;
        }
        modalWatchlistBtn.style.display = "inline-flex";
        const saved = isInWatchlist(movie);
        modalWatchlistBtn.classList.toggle("active-wl", saved);
        modalWatchlistBtn.innerHTML = saved
            ? '<i class="fa-solid fa-bookmark"></i> <span>In My List</span>'
            : '<i class="fa-regular fa-bookmark"></i> <span>My List</span>';
    }

    function renderModalRichExtras(movie) {
        const taglineEl = $("modal-tagline");
        if (taglineEl) {
            if (movie.tagline) {
                taglineEl.textContent = `"${movie.tagline}"`;
                taglineEl.style.display = "block";
            } else {
                taglineEl.style.display = "none";
            }
        }

        const rtEl = $("modal-runtime");
        const rtStr = formatRuntime(movie.runtime, movie.media_type);
        if (rtEl) {
            if (rtStr) {
                rtEl.innerHTML = `<i class="fa-regular fa-clock"></i> ${escapeHtml(rtStr)}`;
                rtEl.style.display = "inline-flex";
            } else {
                rtEl.style.display = "none";
            }
        }

        const certEl = $("modal-cert");
        if (certEl) {
            if (movie.certification) {
                certEl.textContent = movie.certification;
                certEl.style.display = "inline-flex";
            } else {
                certEl.style.display = "none";
            }
        }

        const creditsEl = $("modal-credits-line");
        if (creditsEl) {
            if (movie.director) {
                const lbl = movie.media_type === "tv" ? "Created by" : "Directed by";
                creditsEl.innerHTML = `<strong>${lbl}:</strong> ${escapeHtml(movie.director)}`;
                creditsEl.style.display = "block";
            } else {
                creditsEl.style.display = "none";
            }
        }

        const castSec = $("modal-cast-section");
        const castStrip = $("modal-cast-strip");
        if (castSec && castStrip) {
            let castArr = [];
            if (movie.cast_json) {
                try { castArr = JSON.parse(movie.cast_json) || []; } catch { castArr = []; }
            }
            if (castArr.length) {
                castStrip.innerHTML = castArr.slice(0, 6).map(c => `
                    <div class="modal-cast-pill">
                        ${c.photo ? `<img src="${escapeHtml(c.photo)}" alt="${escapeHtml(c.name)}" loading="lazy">` : `<span class="cast-mini-av">${escapeHtml((c.name || "?")[0])}</span>`}
                        <span><strong>${escapeHtml(c.name)}</strong>${c.character ? `<small>${escapeHtml(c.character)}</small>` : ""}</span>
                    </div>`).join("");
                castSec.style.display = "block";
            } else {
                castSec.style.display = "none";
            }
        }
    }

    const _directWatchCache = new Map();

    function resolveDirectOttLink(providerName, map) {
        if (!map) return "";
        const p = (providerName || "").trim();
        if (map[p] && map[p].url) return map[p].url;
        const lp = p.toLowerCase();
        for (const [k, info] of Object.entries(map)) {
            const lk = k.toLowerCase();
            if (info && info.url && (lp === lk || (lk.length >= 4 && (lp.includes(lk) || lk.includes(lp))))) {
                return info.url;
            }
        }
        return "";
    }

    async function hydrateDirectModalWatchLinks(movie) {
        if (!movie || !movie.tmdb_id || !movie.title) return;
        const targetKey = movieKey(movie);
        const kind = movie.media_type === "tv" ? "tv" : "movie";
        let map = _directWatchCache.get(targetKey);
        if (!map) {
            try {
                const res = await fetch(`/api/watch-links/${kind}/${movie.tmdb_id}?title=${encodeURIComponent(movie.title)}`);
                if (!res.ok) return;
                const data = await res.json();
                map = data.providers || {};
                _directWatchCache.set(targetKey, map);
            } catch {
                return;
            }
        }
        if (!currentModalMovie || movieKey(currentModalMovie) !== targetKey) return;
        document.querySelectorAll("#modal-watch-provider a.badge-provider-large").forEach(a => {
            const prov = a.dataset.provider || "";
            const direct = resolveDirectOttLink(prov, map);
            if (direct) {
                a.href = direct;
                a.title = `Open ${movie.title} directly on ${prov}`;
            }
        });
    }

    function applyModalProvidersAndTrailer(movie, autoplay) {
        const wrap = $("modal-provider-wrap"), badges = $("modal-watch-provider");
        badges.innerHTML = "";
        const providers = (movie.watch_provider || "").split(",").map(p => p.trim()).filter(Boolean);
        providers.forEach(p => {
            const a = document.createElement("a");
            const isTheatre = p === "In Theatres";
            a.href = getOttSearchUrl(p, movie.title);
            a.dataset.provider = p;
            a.target = "_blank";
            a.rel = "noopener noreferrer";
            a.className = "badge-provider-large";
            a.innerHTML = `<i class="fa-solid ${isTheatre ? "fa-ticket" : "fa-play"}"></i> <span>${escapeHtml(isTheatre ? "Book on BookMyShow" : p)}</span>`;
            badges.appendChild(a);
        });
        wrap.style.display = providers.length ? "block" : "none";
        if (providers.length && !(providers.length === 1 && providers[0] === "In Theatres")) {
            hydrateDirectModalWatchLinks(movie);
        }

        if (autoplay && movie.trailer_youtube_key) playTrailer(movie.trailer_youtube_key);
        if (movie.trailer_youtube_key) {
            modalPlayTrailerBtn.style.display = "inline-flex";
            modalPlayTrailerBtn.innerHTML = '<i class="fa-solid fa-play"></i> Watch Trailer';
            modalPlayTrailerBtn.onclick = () => playTrailer(movie.trailer_youtube_key);
        } else {
            modalPlayTrailerBtn.style.display = "none";
        }
    }

    async function enrichLiveSearchModal(movie, autoplay) {
        if (!movie || !movie.tmdb_id) return;
        const targetKey = movieKey(movie);
        try {
            const kind = movie.media_type === "tv" ? "tv" : "movie";
            const res = await fetch(`/api/title/${kind}/${movie.tmdb_id}`);
            if (!res.ok) return;
            const rich = await res.json();
            if (!currentModalMovie || movieKey(currentModalMovie) !== targetKey) return;
            Object.assign(movie, rich);
            currentModalMovie = movie;
            renderModalRichExtras(movie);
            applyModalProvidersAndTrailer(movie, autoplay);
        } catch {}
    }

    function openModal(movie, autoplay, fromSurprise = false) {
        currentModalMovie = movie;
        $("modal-movie-title").textContent = movie.title;
        const imdb = $("modal-imdb");
        imdb.className = "badge-imdb";
        imdb.innerHTML = `<i class="fa-solid fa-star"></i> ${movie.imdb_rating ? Number(movie.imdb_rating).toFixed(1) : "N/A"}`;
        $("modal-release-date").textContent = movie.release_date || "Coming Soon";
        $("modal-language").textContent = (movie.language || "EN").toUpperCase();
        $("modal-media-type").textContent = movie.media_type === "tv" ? "TV SERIES" : "MOVIE";

        const genres = $("modal-genres");
        genres.innerHTML = "";
        (movie.genres || "").split(",").map(g => g.trim()).filter(Boolean).forEach(g => {
            const s = document.createElement("span");
            s.className = "genre-pill";
            s.textContent = g;
            genres.appendChild(s);
        });
        $("modal-overview").textContent = movie.overview || "No overview available.";
        $("modal-backdrop-img").style.backgroundImage = `url('${movie.backdrop_url || movie.poster_url || PLACEHOLDER_POSTER_URL}')`;

        stopTrailer();
        renderModalRichExtras(movie);
        applyModalProvidersAndTrailer(movie, autoplay);

        syncModalWatchlistBtn(movie);
        const shareUrl = getAbsoluteShareUrl(movie);
        const ratingPart = movie.imdb_rating ? ` (IMDb ${Number(movie.imdb_rating).toFixed(1)}/10)` : "";
        const providers = (movie.watch_provider || "").split(",").map(p => p.trim()).filter(Boolean);
        const provPart = providers.length ? ` on ${providers[0]}` : "";
        const waText = `Check out ${movie.title}${ratingPart}${provPart}: ${shareUrl}`;
        if (modalWhatsappBtn) {
            modalWhatsappBtn.href = `https://wa.me/?text=${encodeURIComponent(waText)}`;
            modalWhatsappBtn.style.display = "inline-flex";
        }
        if (modalCopyLinkBtn) {
            modalCopyLinkBtn.style.display = "inline-flex";
            modalCopyLinkBtn.onclick = async () => {
                try {
                    await navigator.clipboard.writeText(shareUrl);
                    showToast("Shareable movie link copied!");
                } catch {
                    showToast(shareUrl);
                }
            };
        }
        if (modalFullPageBtn) {
            modalFullPageBtn.href = getDetailPath(movie);
            modalFullPageBtn.style.display = "inline-flex";
        }
        if (modalSurpriseAgainBtn) {
            modalSurpriseAgainBtn.style.display = fromSurprise ? "inline-flex" : "none";
        }
        showModalShell();

        // If title came from live search (or lacks trailer/cast), hydrate live from TMDb!
        if (movie.is_live_search || (!movie.cast_json && !movie.director)) {
            enrichLiveSearchModal(movie, autoplay);
        }
    }

    function openFreeMovieModal(movie) {
        currentModalMovie = null;
        $("modal-movie-title").textContent = movie.title;
        renderModalRichExtras({});
        const imdb = $("modal-imdb");
        imdb.className = "badge-imdb badge-free-movie";
        imdb.innerHTML = '<i class="fa-solid fa-circle-check"></i> FREE';
        $("modal-release-date").textContent = movie.published_at ? movie.published_at.split("T")[0] : "Official Upload";
        $("modal-language").textContent = (movie.language || "Hindi").toUpperCase();
        $("modal-media-type").textContent = "FULL MOVIE";
        $("modal-genres").innerHTML = `<span class="genre-pill">Free Full Movie</span><span class="genre-pill">${escapeHtml(movie.language || "Cinema")}</span>`;
        $("modal-overview").textContent = `Full-length movie streaming officially and legally courtesy of ${movie.channel_name || "the official channel"} on YouTube.`;
        const ytUrl = `https://www.youtube.com/watch?v=${encodeURIComponent(movie.youtube_video_id)}`;
        $("modal-watch-provider").innerHTML = `<a href="${ytUrl}" target="_blank" rel="noopener noreferrer" class="badge-provider-large"><i class="fa-brands fa-youtube" style="color:#ff0000"></i> <span>${escapeHtml(movie.channel_name || "YouTube")}</span></a>`;
        $("modal-provider-wrap").style.display = "block";
        $("modal-backdrop-img").style.backgroundImage = `url('${movie.thumbnail_url || PLACEHOLDER_POSTER_URL}')`;
        playTrailer(movie.youtube_video_id);
        modalPlayTrailerBtn.style.display = "inline-flex";
        modalPlayTrailerBtn.innerHTML = '<i class="fa-brands fa-youtube"></i> Watch on YouTube';
        modalPlayTrailerBtn.onclick = () => window.open(ytUrl, "_blank");

        if (modalWatchlistBtn) modalWatchlistBtn.style.display = "none";
        if (modalFullPageBtn) modalFullPageBtn.style.display = "none";
        if (modalSurpriseAgainBtn) modalSurpriseAgainBtn.style.display = "none";
        if (modalWhatsappBtn) {
            modalWhatsappBtn.href = `https://wa.me/?text=${encodeURIComponent(`Watch "${movie.title}" free on CinePulse: ${ytUrl}`)}`;
            modalWhatsappBtn.style.display = "inline-flex";
        }
        if (modalCopyLinkBtn) {
            modalCopyLinkBtn.style.display = "inline-flex";
            modalCopyLinkBtn.onclick = async () => {
                try { await navigator.clipboard.writeText(ytUrl); showToast("YouTube movie link copied!"); } catch {}
            };
        }
        showModalShell();
    }

    function closeModal() {
        movieModal.classList.remove("active");
        movieModal.setAttribute("aria-hidden", "true");
        document.body.style.overflow = "";
        stopTrailer();
    }

    if (modalWatchlistBtn) modalWatchlistBtn.addEventListener("click", () => currentModalMovie && toggleWatchlist(currentModalMovie));
    $("modal-close-btn").addEventListener("click", closeModal);
    movieModal.addEventListener("click", (e) => { if (e.target === movieModal) closeModal(); });
    document.addEventListener("keydown", (e) => { if (e.key === "Escape" && movieModal.classList.contains("active")) closeModal(); });

    // --- OTT & Mood Pills ---
    const ottPills = document.querySelectorAll(".ott-pill");
    function syncOttPillsUI() {
        ottPills.forEach(p => p.classList.toggle("active", (p.dataset.ott || "") === (activeFilters.ott || "")));
    }
    ottPills.forEach(pill => {
        pill.addEventListener("click", () => {
            showWatchlistOnly = false;
            activeFilters.ott = pill.dataset.ott || "";
            syncOttPillsUI();
            updateWatchlistCountUI();
            renderAll();
        });
    });

    const moodPills = document.querySelectorAll(".mood-pill");
    function syncMoodPillsUI() {
        moodPills.forEach(p => p.classList.toggle("active", (p.dataset.mood || "") === (activeFilters.mood || "")));
    }
    moodPills.forEach(pill => {
        pill.addEventListener("click", () => {
            showWatchlistOnly = false;
            const slug = pill.dataset.mood || "";
            activeFilters.mood = activeFilters.mood === slug ? "" : slug;
            syncMoodPillsUI();
            updateWatchlistCountUI();
            renderAll();
        });
    });

    // --- Watchlist Nav Toggle ---
    if ($("btn-watchlist-nav")) {
        $("btn-watchlist-nav").addEventListener("click", () => {
            showWatchlistOnly = !showWatchlistOnly;
            updateWatchlistCountUI();
            renderAll();
            if (showWatchlistOnly) {
                $("main-content").scrollIntoView({ behavior: "smooth", block: "start" });
            }
        });
    }

    // --- Search & filters ---
    let searchTimer = null;
    searchInput.addEventListener("input", (e) => {
        showWatchlistOnly = false;
        const val = e.target.value;
        clearSearchBtn.style.display = val ? "block" : "none";
        clearTimeout(searchTimer);
        clearTimeout(liveSearchTimer);
        searchTimer = setTimeout(() => {
            activeFilters.search = val.trim();
            updateWatchlistCountUI();
            if (activeFilters.search.length < 2) clearGlobalSearch();
            renderAll();
        }, 120);
        if (val.trim().length >= 2) {
            liveSearchTimer = setTimeout(() => runGlobalSearch(val.trim()), 320);
        }
    });
    clearSearchBtn.addEventListener("click", () => {
        searchInput.value = "";
        clearSearchBtn.style.display = "none";
        activeFilters.search = "";
        clearGlobalSearch();
        renderAll();
    });
    genreFilter.addEventListener("change", (e) => { showWatchlistOnly = false; activeFilters.genre = e.target.value; updateWatchlistCountUI(); renderAll(); });
    languageFilter.addEventListener("change", (e) => { showWatchlistOnly = false; activeFilters.language = e.target.value; updateWatchlistCountUI(); renderAll(); });

    function resetFilters() {
        showWatchlistOnly = false;
        activeFilters = { search: "", genre: "", language: "", ott: "", mood: "" };
        searchInput.value = "";
        clearSearchBtn.style.display = "none";
        genreFilter.value = "";
        languageFilter.value = "";
        clearGlobalSearch();
        syncOttPillsUI();
        syncMoodPillsUI();
        updateWatchlistCountUI();
        renderAll();
    }
    $("btn-reset-filters").addEventListener("click", resetFilters);
    $("clear-all-filters-link").addEventListener("click", resetFilters);
    $("btn-clear-empty-filter").addEventListener("click", resetFilters);

    // --- Navbar: scroll state, mobile menu, More Apps dropdown ---
    window.addEventListener("scroll", () => navbar.classList.toggle("scrolled", window.scrollY > 20), { passive: true });
    $("nav-toggle").addEventListener("click", () => {
        const open = navbar.classList.toggle("menu-open");
        $("nav-toggle").setAttribute("aria-expanded", String(open));
    });

    const moreDropdown = $("nav-more-dropdown");
    const moreBtn = $("nav-more-btn");
    function closeMoreDropdown() {
        if (!moreDropdown) return;
        moreDropdown.classList.remove("open");
        if (moreBtn) moreBtn.setAttribute("aria-expanded", "false");
    }
    if (moreBtn && moreDropdown) {
        moreBtn.addEventListener("click", (e) => {
            e.stopPropagation();
            const isOpen = moreDropdown.classList.toggle("open");
            moreBtn.setAttribute("aria-expanded", String(isOpen));
        });
        document.addEventListener("click", (e) => {
            if (!moreDropdown.contains(e.target)) closeMoreDropdown();
        });
    }

    // --- Creator / Kids Shorts / ClassDesk Modals ---
    function wireModal(modalId, openBtnId, closeBtnId) {
        const modal = $(modalId);
        const openBtn = $(openBtnId);
        const closeBtn = $(closeBtnId);
        if (!modal) return () => {};
        const open = () => {
            closeMoreDropdown();
            modal.classList.add("active");
            modal.setAttribute("aria-hidden", "false");
            document.body.style.overflow = "hidden";
        };
        const close = () => {
            modal.classList.remove("active");
            modal.setAttribute("aria-hidden", "true");
            document.body.style.overflow = "";
        };
        if (openBtn) openBtn.addEventListener("click", open);
        if (closeBtn) closeBtn.addEventListener("click", close);
        modal.addEventListener("click", (e) => { if (e.target === modal) close(); });
        return close;
    }

    const closeCreatorModal = wireModal("creator-modal", "btn-creator", "creator-modal-close-btn");
    const closeKidsShortsModal = wireModal("kids-shorts-modal", "btn-open-kids-shorts", "kids-shorts-close-btn");
    const closeClassdeskModal = wireModal("classdesk-modal", "btn-open-classdesk", "classdesk-close-btn");

    document.addEventListener("keydown", (e) => {
        if (e.key === "Escape") {
            closeMoreDropdown();
            if ($("creator-modal")?.classList.contains("active")) closeCreatorModal();
            if ($("kids-shorts-modal")?.classList.contains("active")) closeKidsShortsModal();
            if ($("classdesk-modal")?.classList.contains("active")) closeClassdeskModal();
        }
    });

    // --- PWA Service Worker & Install App Prompt ---
    if ("serviceWorker" in navigator) {
        navigator.serviceWorker.register("/sw.js").catch(() => {});
    }
    let deferredInstallPrompt = null;
    const pwaInstallBtn = $("btn-install-pwa");
    window.addEventListener("beforeinstallprompt", (e) => {
        e.preventDefault();
        deferredInstallPrompt = e;
        if (pwaInstallBtn) pwaInstallBtn.style.display = "flex";
    });
    if (pwaInstallBtn) {
        pwaInstallBtn.addEventListener("click", async () => {
            closeMoreDropdown();
            if (!deferredInstallPrompt) return;
            deferredInstallPrompt.prompt();
            await deferredInstallPrompt.userChoice;
            deferredInstallPrompt = null;
            pwaInstallBtn.style.display = "none";
        });
    }

    // --- Smart Android Mobile App Banner (Android browsers only, dismissible) ---
    const androidBanner = $("android-app-banner");
    const androidBannerClose = $("android-banner-close");
    const ANDROID_BANNER_KEY = "cinepulse_android_banner_dismissed_v1";
    if (androidBanner) {
        const isAndroid = /Android/i.test(navigator.userAgent || "");
        const isStandalone = window.matchMedia && window.matchMedia("(display-mode: standalone)").matches;
        let dismissed = false;
        try { dismissed = localStorage.getItem(ANDROID_BANNER_KEY) === "1"; } catch {}
        if (isAndroid && !isStandalone && !dismissed) {
            setTimeout(() => { androidBanner.style.display = "flex"; }, 1800);
        }
        if (androidBannerClose) {
            androidBannerClose.addEventListener("click", () => {
                androidBanner.style.display = "none";
                try { localStorage.setItem(ANDROID_BANNER_KEY, "1"); } catch {}
            });
        }
    }

    // --- Init ---
    try {
        appData = hydratePayload(JSON.parse($("initial-data").textContent));
    } catch (err) {
        console.error("Error parsing initial data:", err);
    }

    const urlQuery = new URLSearchParams(window.location.search).get("q");
    if (urlQuery && urlQuery.trim()) {
        activeFilters.search = urlQuery.trim();
        searchInput.value = activeFilters.search;
        clearSearchBtn.style.display = "block";
        runGlobalSearch(activeFilters.search);
    }

    populateDropdowns();
    syncOttPillsUI();
    syncMoodPillsUI();
    updateWatchlistCountUI();
    initHero();
    renderAll();
    updateTimestamps();
    loadSharedWatchlistFromUrl();
});
