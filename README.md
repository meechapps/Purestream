# PureStream — Master Blueprint

PureStream is a neutral, native Android IPTV and media player built with Kotlin and Jetpack Compose.

## Core Principles

- **Neutral Player**: Ships with **no** playlists, **no** channels, and **no** video stream links (all IPTV and playable stream sources are supplied by the user; Cinemeta `v3-cinemeta.strem.io` is pre-configured solely for movie/series catalogs and metadata and can be disabled or removed).
- **In-App AI Assistant (Gemini via Firebase AI Logic + App Check)**:
  - Chat and voice assistant (using Android speech recognition), reachable from a button on every screen, acting as the main search and control agent for the app via Gemini function calling.
  - Uses **Firebase AI Logic** with **Firebase App Check** — no raw API keys may ever be placed in the app.
  - **Shared Repository / Use-Case Layer**: Every feature exposes its actions through a clean repository or use-case layer called by both the UI and the assistant (no business logic hidden inside composables).
  - **Tool Registry (`assistant` package)**: Central `ToolRegistry` where each tool defines a name, description, typed parameters, and a handler. Planned tools (added incrementally per stage): `search_channels`, `search_guide`, `search_vod`, `search_addon_catalogs`, `get_details`, `play`, `add_favorite`, `remove_favorite`, `open_screen`, `set_reminder`.
  - **Strict Privacy Boundary**: The model may only receive search terms and result metadata (titles, groups, times, descriptions). It must **never** receive playlist URLs, stream URLs, usernames, passwords, tokens, or addon URLs.
  - **Destructive Action Confirmation**: Always ask the user to confirm before destructive or account-changing actions (e.g., deleting a playlist or clearing data).
  - **Graceful Failure**: Handles no internet, quota limits, and model errors gracefully; the app works completely without the assistant.
- **External Control (`iptvplayer://` & `CommandRouter`)**:
  - Controllable externally via deep links and exported intents (`iptvplayer://play/channel?name=...`, `iptvplayer://search?q=...`, `iptvplayer://open/guide`, `iptvplayer://favorites`) declared on the single-activity launcher (`MainActivity`, supporting both handheld `LAUNCHER` and Android TV `LEANBACK_LAUNCHER`).
  - Central `CommandRouter` routes commands from deep links, intents, and the AI assistant through the same repository layer used by the UI.
  - Static shortcuts (`res/xml/shortcuts.xml`) for Open Live TV, Open Guide, and Favorites ready for Google App Actions.
  - Never includes credentials in any link or intent; unknown or malformed commands fail safely.
- **Tech Stack**: Kotlin, Jetpack Compose, Material 3, MVVM, Coroutines & Flow, Room database, OkHttp, Media3 ExoPlayer, and Firebase AI Logic + App Check.
- **Cleartext HTTP Support**: Configured via `res/xml/network_security_config.xml` (`cleartextTrafficPermitted="true"`) because many IPTV streams use `http://`.
- **Large Playlist Performance**: Designed to handle 50,000+ playlist entries smoothly via streaming parsers, Room storage, and paged/lazy Compose lists.
- **Adaptive & Focus-Friendly UI**: Phone and tablet first, with separated UI composables and focus-friendly navigation (`NavigationBar` on phones, `NavigationRail` on wide screens) so Android TV / Fire TV D-pad remote layouts can be added later without relying on touch-only gestures.

## Package Structure

All features live under `com.example` in separate packages with clear boundaries:

- `assistant` — `ToolRegistry`, typed tool definitions, and future Gemini function-calling chat/voice assistant
- `command` — `CommandParser`, `CommandRouter`, and typed external/internal command routing
- `playlists` — User-provided M3U/M3U8 URLs, Xtream Codes login, and multiple playlists
- `live` — Live TV channels, groups, search, favorites, and last-watched
- `guide` — XMLTV EPG import, grid view, and now/next program info
- `vod` — Movies & Series browsing powered by user-added Stremio-compatible addons
- `addons` — Stremio-style addon URL management (`manifest.json`, catalogs, details, streams)
- `settings` — App settings, playlist/addon management, backup/restore
- `search` — Unified Search across Live TV channels, TV guide, and Movies & Series
- `player` — Media3 ExoPlayer playback, channel zapping, audio/subtitle track selection
- `navigation` — Top-level adaptive app shell and routes (`Live TV`, `Guide`, `Movies & Series`, `Search`, `Settings`)
- `ui.theme` & `ui.components` — Material 3 theme, typography, colors, and reusable UI components

## Planned Roadmap (Built in Stages)

1. **Playlists & Channel Browsing (Done)**: M3U/M3U8 URL import, Xtream Codes login, multiple playlists, Room storage, groups, search, and channel browsing.
2. **Playback & Favorites (Done)**: Media3 ExoPlayer (HLS & MPEG-TS fallback), full-screen overlay, audio/subtitle tracks, aspect ratio, channel zapping, Favorites, Recents, User-Agent & buffer settings.
3. **AI Assistant v1 — Live TV (Done)**: Gemini via Firebase AI Logic + App Check (no raw API key), Live TV tools (`search_channels`, `play_channel`, `add_favorite`, `remove_favorite`, `open_screen`), voice input, tappable channel chips, privacy boundary, and Settings toggle.
4. **TV Guide (EPG) (Done)**: Auto XMLTV discovery (M3U `url-tvg`/`x-tvg-url`, Xtream `xmltv.php`) and custom XMLTV URLs (.xml and .xml.gz), streaming XmlPullParser with memory-safe batching into Room and 12h-7d window retention, WorkManager 12h periodic refresh + manual sync, priority channel matching (`tvg-id` exact/case-insensitive > normalized channel name > manual fix match dialog), timezone offset handling & Settings > Guide manual time shift (-12h..+12h), full Guide grid screen with synchronized horizontal/vertical scrolling, Now indicator line, Jump to now, program info, Now/Next progress bars in channel list and player overlay, and AI assistant tools `search_guide` and `whats_on_now`.
5. **Movies & Series (Stremio-style Addons) (Done)**: Settings > Addons (paste `https://.../manifest.json` or `stremio://` links, show domain only, never log or leak addon URLs, enable/disable, reorder, remove), Stremio protocol routing (`catalog`, `meta`, `stream`, `subtitles`, series `id:season:episode`), adaptive Movies & Series tab (Home catalog rows, Discover type/genre filters & Load more, parallel catalog search), Details screen (poster, backdrop, year, rating, cast, season/episode picker, Watch & My list), parallel Stream lookup (direct playback with `behaviorHints.proxyHeaders`, side-loaded subtitles, external link intent, torrent marked unsupported), 8s per-addon timeout & 10m catalog cache, Continue Watching position persistence, and AI assistant tools `search_titles`, `get_title_details`, `list_streams`, and `play_stream`.
6. **IPTV Provider On-Demand Library — Xtream VOD & Series (Done)**: Streaming `player_api.php` import (`get_vod_categories`, `get_vod_streams`, `get_vod_info`, `get_series_categories`, `get_series`, `get_series_info`) in Room batches with progress banner and 24-hour WorkManager refresh + on-demand sync, `"My Provider"` source alongside addon catalogs in Movies & Series (category rows, Discover category/type filters with paged Room loading, `All` / `Addons` / `My Provider` source filter, parallel unified search with source badges), automatic provider title matching by IMDb/TMDB ID or normalized title + year prepending `"From your provider"` at the top of addon stream lists, season/episode picking and direct ExoPlayer playback with Continue Watching & My List support, strict privacy redaction (no provider credentials or URLs exposed), graceful handling of empty/partial VOD playlists, and extended AI assistant tools `search_titles` (with source label) and `list_streams`.
7. **TV Experience for Android TV, Google TV & Fire TV (Done)**: Single-activity (`MainActivity`) with both `LAUNCHER` and `LEANBACK_LAUNCHER` filters, optional `leanback`/`touchscreen` features, and 320×180 banner; automatic TV detection via `UiModeManager` or missing touchscreen plus Settings > Developer > **Force TV mode**; 5% overscan safe margins, collapsing left navigation rail (including **Search** and Assistant) with reusable immersive screen slide-out on **Guide** (Back reveals sidebar on Guide; second Back exits), 3-meter typography scaling, `PureStreamTextField` OK-to-edit TV behavior, chartreuse focus border & spring scale-up with `TvFocusMemory` restoration across screens; redesigned TV **Guide** screen with top 16:9 debounced preview window & focused program details, 30-min timeline grid anchored 30 minutes before now, chartreuse focused cells, continuous vertical now line, `MediaFastForward`/`MediaRewind` ±2h jumping, and Long-press OK / Menu Options panel (Jump to now, Refresh guide, Group picker, Only channels with guide, Favorite toggle, Fix guide match); unified **Search** screen (`All`, `Channels`, `Guide`, `Movies & Series`); Live TV forced two-pane groups/channels with long-press OK / Menu action sheet; TV player remote support (Up/Down/Channel keys zap, `0`–`9` numeric jump OSD, Left/Right seek or Now/Next guide strip, OK & Fire TV Menu key overlay, Play/Pause/Rewind/FF/Stop media keys, and screen-saver-safe wake lock only during active playback); and `KEYCODE_ASSIST`/`KEYCODE_SEARCH` shortcut.
8. **Later**: Catch-up, recording, reminders, backup/restore, Picture-in-Picture.

