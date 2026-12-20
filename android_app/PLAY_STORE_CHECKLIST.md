# CinePulse Android App — Google Play Console Publish Guide

## 1. Built Output Files
- **Play Store App Bundle (Upload this to Google Play Console)**:
  `android_app/app/build/outputs/bundle/release/app-release.aab`
- **Direct Installable Signed APK (Install on phone / share on WhatsApp)**:
  `android_app/app/build/outputs/apk/release/app-release.apk`
- **Play Store 512x512 App Icon**:
  `android_app/play_store_assets/cinepulse_icon_512.png`
- **Play Store 1024x500 Feature Graphic**:
  `android_app/play_store_assets/cinepulse_feature_1024x500.png`

## 2. CRITICAL: Back Up Your Release Keystore!
- File: `android_app/cinepulse-release.jks` + `android_app/keystore.properties`
- Both are `.gitignore`d for security so they are NEVER pushed to public GitHub.
- Copy `cinepulse-release.jks` and `keystore.properties` to a safe private backup (Google Drive / USB). If you lose this file, you cannot publish future updates under the same Play Store app ID (`in.cinepulse.app`).

## 3. Ready-to-Paste Google Play Store Listing Copy
- **App Name**: `CinePulse: India OTT Guide`
- **Package ID**: `in.cinepulse.app`
- **Short Description (<= 80 chars)**:
  `Discover Top 10 OTT movies, web series, IMDb ratings, trailers & free movies.`
- **Full Description**:
  `CinePulse is India's fast, clean OTT discovery guide for movies, web series, TV shows, anime, and legal free full movies.

  Key Features:
  • Daily Top 10 in India & Trending Worldwide spotlight
  • Instant OTT filters for Netflix, Amazon Prime Video, JioHotstar, Zee5, and Amazon MX Player
  • 1-Tap Mood Picker (Mind-Bending, Mass Action, Feel-Good, Late-Night Horror, Date Night, Desi Binge, Under 2 Hrs)
  • Global Live Search across millions of movies, web series, and actors
  • Rich detail pages with Top Cast, Director, Runtime, IMDb ratings, official YouTube trailers, and direct OTT watch links
  • Personal Watchlist ("My List") saved on-device with 1-tap WhatsApp list sharing — zero login required!
  • "Surprise Me" random picker to solve weekend movie fatigue
  • Curated legal Free Full Movies from verified official YouTube channels

  Disclaimer: CinePulse is a streaming guide and discovery platform. We do not host or stream copyrighted movies. This product uses the TMDB API but is not endorsed or certified by TMDB.`
- **Category**: `Entertainment`
- **Privacy Policy URL**: `https://cinepulse-in.vercel.app/privacy-policy`
- **Data Safety Form**:
  - Does your app collect or share any of the required user data types? → **No**
- **Content Rating**: Complete IARC questionnaire → Typically **Teen / 12+** (movie trailers & ratings metadata).
- **Ads Declaration**: **No, my app does not contain ads.**
