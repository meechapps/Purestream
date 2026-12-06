# PureStream — Master Blueprint

PureStream is a neutral, native Android IPTV and media player built with Kotlin and Jetpack Compose.

## Core Principles

- **Neutral Player**: Ships with **no** playlists, **no** channels, **no** addons, and **no** content links. All sources are supplied by the user.
- **In-App AI Assistant (Gemini via Firebase AI Logic + App Check)**:
  - Chat and voice assistant (using Android speech recognition), reachable from a button on every screen, acting as the main search and control agent for the app via Gemini function calling.
  - Uses **Firebase AI Logic** with **Firebase App Check** — no raw API keys may ever be placed in the app.
  - **Shared Repository / Use-Case Layer**: Every feature exposes its actions through a clean repository or use-case layer called by both the UI and the assistant (no business logic hidden inside composables).
  - **Tool Registry (`assistant` package)**: Central `ToolRegistry` where each tool defines a name, description, typed parameters, and a handler. Planned tools (added incrementally per stage): `search_channels`, `search_guide`, `search_vod`, `search_addon_catalogs`, `get_details`, `play`, `add_favorite`, `remove_favorite`, `open_screen`, `set_reminder`.
  - **Strict Privacy Boundary**: The model may only receive search terms and result metadata (titles, groups, times, descriptions). It must **never** receive playlist URLs, stream URLs, usernames, passwords, tokens, or addon URLs.
  - **Destructive Action Confirmation**: Always ask the user to confirm before destructive or account-changing actions (e.g., deleting a playlist or clearing data).
  - **Graceful Failure**: Handles no internet, quota limits, and model errors gracefully; the app works completely without the assistant.
- **External Control (`iptvplayer://` & `CommandRouter`)**:
  - Controllable externally via deep links and exported intents (`iptvplayer://play/channel?name=...`, `iptvplayer://search?q=...`, `iptvplayer://open/guide`, `iptvplayer://favorites`) declared on both phone (`MainActivity`) and Android TV Leanback (`TvActivity`) activities.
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
- `player` — Media3 ExoPlayer playback, channel zapping, audio/subtitle track selection
- `navigation` — Top-level adaptive app shell and routes (`Live TV`, `Movies & Series`, `Settings`)
- `ui.theme` & `ui.components` — Material 3 theme, typography, colors, and reusable UI components

## Planned Roadmap (Built in Stages)

1. **Playlists & Channel Browsing (Done)**: M3U/M3U8 URL import, Xtream Codes login, multiple playlists, Room storage, groups, search, and channel detail view.
2. **Playback**: Media3 ExoPlayer, channel zapping, audio and subtitle track selection.
3. **TV Guide (EPG)**: XMLTV import, EPG grid view, now/next.
4. **Movies & Series (Stremio-style Addons)**: Paste addon URLs, read `manifest.json`, browse catalogs & details, and play direct-URL streams.
5. **AI Assistant Integration**: Voice & chat assistant wired to `ToolRegistry` across all implemented stages.
6. **Later**: Catch-up, recording, reminders, backup/restore, Picture-in-Picture.
