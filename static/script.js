/**
 * CINEPULSE - Netflix-style client
 * Features: 5-slide curated Hero Spotlight with manual arrows, Quick OTT Platform filter pills,
 * Personal Watchlist (localStorage), "Surprise Me" picker, WhatsApp/Copy share + shareable detail links,
 * Top 10 big-number row, horizontal sliders, genre/language/search filters, and More Apps dropdown.
 */
document.addEventListener("DOMContentLoaded", () => {
    const PLACEHOLDER_POSTER_URL = "/static/placeholder_poster.svg";
    const WATCHLIST_STORAGE_KEY = "cinepulse_watchlist_v1";
    const PAGE = document.body.dataset.page || "home";
    const INITIAL_OTT = document.body.dataset.ott || "";
    const SITE_URL = (document.body.dataset.siteUrl || window.location.origin).replace(/\/$/, "");

    const OTT_SEARCH_URLS_FALLBACK = {
        "Netflix": "https://www.netflix.com/search?q={query}",
        "Amazon Prime Video": "https://www.primevideo.com/search/?phrase={query}",
        "Prime Video": "https://www.primevideo.com/search/?phrase={query}",
        "Amazon Video": "https://www.primevideo.com/search/?phrase={query}",
        "Amazon MX Player": "https://www.mxplayer.in/?search=true&q={query}",
        "MX Player": "https://www.mxplayer.in/?search=true&q={query}",
        "JioCinema": "https://www.jiocinema.com/search/{query}",
        "JioHotstar": "https://www.hotstar.com/in/search?q={query}",
        "Disney+ Hotstar": "https://www.hotstar.com/in/search?q={query}",
        "Hotstar": "https://www.hotstar.com/in/search?q={query}",
        "SonyLIV": "https://www.sonyliv.com/search/{query}",
        "Sony LIV": "https://www.sonyliv.com/search/{query}",
        "Sony Liv": "https://www.sonyliv.com/search/{query}",
        "ZEE5": "https://www.zee5.com/search/{query}",
        "Zee5": "https://www.zee5.com/search/{query}",
        "TVFPlay": "https://tvfplay.com/search?q={query}",
        "TVF Play": "https://tvfplay.com/search?q={query}",
        "Aha": "https://www.aha.video/search?q={query}",
        "Apple TV": "https://tv.apple.com/search?term={query}",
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
        ott_hubs: []
    };
    let activeFilters = { search: "", genre: "", language: "", ott: INITIAL_OTT };
    let activeFreeLanguage = "all";
    let showWatchlistOnly = false;
    let currentModalMovie = null;

    // --- DOM ---
    const $ = (id) => document.getElementById(id);
    const rowsContainer = $("rows-container");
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

    function getAbsoluteShareUrl(movie) {
        const origin = window.location.hostname === "127.0.0.1" || window.location.hostname === "localhost"
            ? window.location.origin
            : SITE_URL;
        return `${origin}${getDetailPath(movie)}`;
    }

    function showToast(msg) {
        if (!toastEl) return;
        toastEl.textContent = msg;
        toastEl.classList.add("show");
        clearTimeout(window._cpToastTimer);
        window._cpToastTimer = setTimeout(() => toastEl.classList.remove("show"), 2400);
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

    // --- Watchlist (localStorage) ---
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
                watch_provider: movie.watch_provider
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

    // --- OTT & Page-level filtering ---
    function getActiveOttHub() {
        if (!activeFilters.ott || activeFilters.ott === "imdb8") return null;
        return (appData.ott_hubs || []).find(h => h.slug === activeFilters.ott) || null;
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

    function matchesFilters(m, rowKey = "") {
        if (activeFilters.search) {
            const t = activeFilters.search.toLowerCase();
            if (!((m.title || "").toLowerCase().includes(t) || (m.overview || "").toLowerCase().includes(t) || (m.watch_provider || "").toLowerCase().includes(t))) {
                return false;
            }
        }
        if (activeFilters.genre && !(m.genres || "").toLowerCase().includes(activeFilters.genre.toLowerCase())) return false;
        if (activeFilters.language && (m.language || "").toUpperCase() !== activeFilters.language.toUpperCase()) return false;
        if (!matchesOttFilter(m, rowKey)) return false;
        return true;
    }

    // --- Cards ---
    function createMovieCard(movie) {
        const card = document.createElement("article");
        card.className = "movie-card";
        card.tabIndex = 0;

        const rating = movie.imdb_rating ? Number(movie.imdb_rating).toFixed(1) : null;
        const year = movie.release_date ? movie.release_date.split("-")[0] : "";
        const genres = movie.genres ? movie.genres.split(",").slice(0, 2).map(g => g.trim()).join(" • ") : "";
        const poster = (movie.poster_url && movie.poster_url.trim()) ? movie.poster_url : PLACEHOLDER_POSTER_URL;
        const saved = isInWatchlist(movie);
        const detailPath = getDetailPath(movie);

        let providerHtml = "";
        if (movie.watch_provider && movie.watch_provider.trim()) {
            const first = movie.watch_provider.split(",")[0].trim();
            providerHtml = `<a href="${escapeHtml(getOttSearchUrl(first, movie.title))}" target="_blank" rel="noopener noreferrer"
                class="badge-provider-card" title="Watch ${escapeHtml(movie.title)} on ${escapeHtml(first)}">
                <i class="fa-solid fa-circle-play"></i><span>${escapeHtml(first)}</span></a>`;
        }

        card.innerHTML = `
            <div class="card-poster-wrap">
                <img class="card-poster" src="${escapeHtml(poster)}" alt="${escapeHtml(movie.title)} poster" width="200" height="300"
                     loading="lazy" decoding="async">
                ${rating ? `<span class="badge-imdb card-rating"><i class="fa-solid fa-star"></i> ${rating}</span>` : ""}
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
        section.className = `movie-section ${row.type === "top10" ? "top10-section" : ""} ${row.type === "watchlist" ? "watchlist-section" : ""}`;
        section.id = `section-${row.key.replace(/_/g, "-")}`;

        const header = document.createElement("div");
        header.className = "section-header";
        header.innerHTML = `<h2 class="section-title">${escapeHtml(row.title)}</h2>`;

        if (row.type === "watchlist") {
            const clearWlBtn = document.createElement("button");
            clearWlBtn.type = "button";
            clearWlBtn.className = "watchlist-clear-btn";
            clearWlBtn.innerHTML = '<i class="fa-solid fa-trash-can"></i> Clear List';
            clearWlBtn.addEventListener("click", () => {
                saveWatchlist([]);
                showWatchlistOnly = false;
                updateWatchlistCountUI();
                showToast("Watchlist cleared");
                renderAll();
            });
            header.appendChild(clearWlBtn);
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
            else scroller.appendChild(createMovieCard(m));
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

        // Render personal Watchlist row at the top when saved items exist (or when user clicks My List)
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
        } else if (wlItems.length > 0 && !activeFilters.search && !activeFilters.ott && !activeFilters.genre && !activeFilters.language) {
            rowsContainer.appendChild(
                buildSection({ key: "my_watchlist", title: `My Watchlist (${wlItems.length})`, type: "watchlist" }, wlItems, false)
            );
        }

        const hasFilters = Boolean(activeFilters.search || activeFilters.genre || activeFilters.language || activeFilters.ott);

        pageRows().forEach(row => {
            if (row.type === "free") {
                if (activeFilters.ott && activeFilters.ott !== "free") return;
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
            if (activeFilters.search) d.push(`"${activeFilters.search}"`);
            if (activeFilters.genre) d.push(activeFilters.genre);
            if (activeFilters.language) d.push(getLanguageDisplayName(activeFilters.language));
            filterStatusText.textContent = `${d.join(" • ")} — ${total} results`;
        }
        noResultsBox.style.display = total === 0 ? "block" : "none";
    }

    function populateDropdowns() {
        genreFilter.innerHTML = '<option value="">All Genres</option>';
        (appData.genres || []).forEach(g => genreFilter.add(new Option(g, g)));
        languageFilter.innerHTML = '<option value="">All Languages</option>';
        (appData.languages || []).forEach(l => languageFilter.add(new Option(getLanguageDisplayName(l), l)));
    }

    // --- Hero (5 curated diverse trending titles, auto-slider + manual controls) ---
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
        // Prefer server-curated 5 diverse hero items; fallback to client curation if needed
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
            hero.year.textContent = m.release_date ? m.release_date.split("-")[0] : "";
            hero.genre.textContent = m.genres ? m.genres.split(",").slice(0, 3).map(g => g.trim()).join(" • ") : "";
            hero.overview.textContent = m.overview || "";
            if (m.watch_provider && m.watch_provider.trim()) {
                const first = m.watch_provider.split(",")[0].trim();
                hero.provider.href = getOttSearchUrl(first, m.title);
                hero.provider.innerHTML = `<i class="fa-solid fa-tv"></i> ${escapeHtml(first)}`;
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

    // --- Modal ---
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

        const wrap = $("modal-provider-wrap"), badges = $("modal-watch-provider");
        badges.innerHTML = "";
        const providers = (movie.watch_provider || "").split(",").map(p => p.trim()).filter(Boolean);
        providers.forEach(p => {
            const a = document.createElement("a");
            a.href = getOttSearchUrl(p, movie.title);
            a.target = "_blank";
            a.rel = "noopener noreferrer";
            a.className = "badge-provider-large";
            a.innerHTML = `<i class="fa-solid fa-play"></i> <span>${escapeHtml(p)}</span>`;
            badges.appendChild(a);
        });
        wrap.style.display = providers.length ? "block" : "none";

        $("modal-backdrop-img").style.backgroundImage = `url('${movie.backdrop_url || movie.poster_url || PLACEHOLDER_POSTER_URL}')`;

        if (autoplay && movie.trailer_youtube_key) playTrailer(movie.trailer_youtube_key); else stopTrailer();
        if (movie.trailer_youtube_key) {
            modalPlayTrailerBtn.style.display = "inline-flex";
            modalPlayTrailerBtn.innerHTML = '<i class="fa-solid fa-play"></i> Watch Trailer';
            modalPlayTrailerBtn.onclick = () => playTrailer(movie.trailer_youtube_key);
        } else {
            modalPlayTrailerBtn.style.display = "none";
        }

        // Watchlist, Share, Full Page, Surprise Again buttons
        syncModalWatchlistBtn(movie);
        const shareUrl = getAbsoluteShareUrl(movie);
        const ratingPart = movie.imdb_rating ? ` (IMDb ${Number(movie.imdb_rating).toFixed(1)}/10)` : "";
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
    }

    function openFreeMovieModal(movie) {
        currentModalMovie = null;
        $("modal-movie-title").textContent = movie.title;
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

    // --- OTT Platform Pills ---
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
        clearSearchBtn.style.display = e.target.value ? "block" : "none";
        clearTimeout(searchTimer);
        searchTimer = setTimeout(() => { activeFilters.search = e.target.value.trim(); updateWatchlistCountUI(); renderAll(); }, 150);
    });
    clearSearchBtn.addEventListener("click", () => {
        searchInput.value = "";
        clearSearchBtn.style.display = "none";
        activeFilters.search = "";
        renderAll();
    });
    genreFilter.addEventListener("change", (e) => { showWatchlistOnly = false; activeFilters.genre = e.target.value; updateWatchlistCountUI(); renderAll(); });
    languageFilter.addEventListener("change", (e) => { showWatchlistOnly = false; activeFilters.language = e.target.value; updateWatchlistCountUI(); renderAll(); });

    function resetFilters() {
        showWatchlistOnly = false;
        activeFilters = { search: "", genre: "", language: "", ott: "" };
        searchInput.value = "";
        clearSearchBtn.style.display = "none";
        genreFilter.value = "";
        languageFilter.value = "";
        syncOttPillsUI();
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

    // --- Init (including ?q=... search URL support for Google Sitelinks SearchAction) ---
    try {
        appData = { ...appData, ...JSON.parse($("initial-data").textContent) };
    } catch (err) {
        console.error("Error parsing initial data:", err);
    }

    const urlQuery = new URLSearchParams(window.location.search).get("q");
    if (urlQuery && urlQuery.trim()) {
        activeFilters.search = urlQuery.trim();
        searchInput.value = activeFilters.search;
        clearSearchBtn.style.display = "block";
    }

    populateDropdowns();
    syncOttPillsUI();
    updateWatchlistCountUI();
    initHero();
    renderAll();
    updateTimestamps();
});
