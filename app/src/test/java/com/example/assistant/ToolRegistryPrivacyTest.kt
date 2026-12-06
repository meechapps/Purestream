package com.example.assistant

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.addons.data.AddonRepository
import com.example.addons.data.StremioHttpClient
import com.example.command.CommandRouter
import com.example.core.database.AddonEntity
import com.example.core.database.AppDatabase
import com.example.core.database.ChannelEntity
import com.example.core.database.GuideChannelEntity
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.core.database.ProgrammeEntity
import com.example.core.database.ProviderVodItemEntity
import com.example.core.database.ProviderVodMediaType
import com.example.guide.data.GuideRepository
import com.example.live.data.ChannelRepository
import com.example.playlists.data.XtreamClient
import com.example.settings.data.GuideSettingsRepository
import com.example.vod.data.PROVIDER_SOURCE_LABEL
import com.example.vod.data.PROVIDER_STREAM_GROUP_NAME
import com.example.vod.data.ProviderVodRepository
import com.example.vod.data.VodPlaybackSessionStore
import com.example.vod.data.VodRepository
import com.example.vod.data.VodTitleNormalizer
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ToolRegistryPrivacyTest {
    private lateinit var database: AppDatabase
    private lateinit var channelRepository: ChannelRepository
    private lateinit var guideRepository: GuideRepository
    private lateinit var providerVodRepository: ProviderVodRepository
    private lateinit var vodRepository: VodRepository
    private lateinit var commandRouter: CommandRouter
    private lateinit var toolRegistry: ToolRegistry

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        channelRepository = ChannelRepository(database.channelDao())
        val guideSettingsRepository = GuideSettingsRepository(context)
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url
                val path = url.encodedPath
                val action = url.queryParameter("action").orEmpty()
                val bodyJson = when {
                    action == "get_vod_info" -> """
                        {
                          "info": {
                            "name": "Galaxy Quest 2099",
                            "plot": "Provider VOD description",
                            "releasedate": "2024-01-01",
                            "imdb_id": "tt7654321",
                            "video": {"width": 3840, "codec_name": "hevc"}
                          },
                          "movie_data": {
                            "stream_id": 9001,
                            "container_extension": "mkv"
                          }
                        }
                    """.trimIndent()
                    action == "get_series_info" -> """
                        {
                          "info": {
                            "name": "Solar Drift",
                            "cover": "http://secret-xtream.example.com:8080/images/solar.jpg",
                            "plot": "Space crew drama at http://secret-xtream.example.com:8080/promo",
                            "cast": "Jane Doe",
                            "genre": "Sci-Fi",
                            "releaseDate": "2023-05-01"
                          },
                          "episodes": {
                            "1": [
                              {
                                "id": "88001",
                                "episode_num": 1,
                                "season": 1,
                                "title": "Liftoff",
                                "container_extension": "mp4"
                              }
                            ]
                          }
                        }
                    """.trimIndent()
                    path.contains("/catalog/") -> {
                        if (path.contains("Galaxy", ignoreCase = true)) {
                            """
                            {
                              "metas": [
                                {
                                  "id": "tt7654321",
                                  "type": "movie",
                                  "name": "Galaxy Quest 2099",
                                  "releaseInfo": "2024",
                                  "poster": "https://secret-poster.example.net/poster.jpg"
                                }
                              ]
                            }
                            """.trimIndent()
                        } else {
                            """{"metas": []}"""
                        }
                    }
                    path.contains("/meta/") -> """
                        {
                          "meta": {
                            "id": "tt7654321",
                            "type": "movie",
                            "name": "Galaxy Quest 2099",
                            "releaseInfo": "2024",
                            "imdbRating": "8.1",
                            "description": "See trailer at https://secret-trailer.example.net/watch and stream.",
                            "cast": ["Actor One", "Actor Two"],
                            "genres": ["Sci-Fi"],
                            "poster": "https://secret-poster.example.net/poster.jpg"
                          }
                        }
                    """.trimIndent()
                    path.contains("/stream/") -> """
                        {
                          "streams": [
                            {
                              "name": "FastCDN",
                              "title": "1080p WEB-DL HEVC",
                              "url": "https://secret-video-cdn.example.net/private_token_xyz/movie.mp4",
                              "behaviorHints": {
                                "proxyHeaders": {
                                  "request": {
                                    "Authorization": "Bearer super_secret_header_token"
                                  }
                                }
                              }
                            }
                          ]
                        }
                    """.trimIndent()
                    else -> "{}"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bodyJson.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        guideRepository = GuideRepository(
            database = database,
            okHttpClient = mockHttpClient,
            guideSettingsRepository = guideSettingsRepository,
        )
        val stremioHttpClient = StremioHttpClient(mockHttpClient)
        val addonRepository = AddonRepository(
            addonDao = database.addonDao(),
            httpClient = stremioHttpClient,
        )
        providerVodRepository = ProviderVodRepository(
            database = database,
            xtreamClient = XtreamClient(mockHttpClient),
        )
        vodRepository = VodRepository(
            addonRepository = addonRepository,
            httpClient = stremioHttpClient,
            vodLibraryDao = database.vodLibraryDao(),
            playbackSessionStore = VodPlaybackSessionStore(),
            providerVodRepository = providerVodRepository,
        )
        commandRouter = CommandRouter(channelRepository)
        toolRegistry = ToolRegistry().apply {
            registerLiveTvTools(
                toolRegistry = this,
                channelRepository = channelRepository,
                commandRouter = commandRouter,
                guideRepository = guideRepository,
                vodRepository = vodRepository,
            )
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun allToolResultsContainOnlyMetadataAndNeverIncludeHttpOrCredentials() = runTest {
        val playlistId = database.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Private IPTV",
                type = PlaylistType.XTREAM.name,
                m3uUrl = "http://secret-m3u.example.com/get.php?username=alice&password=secretpass",
                serverUrl = "http://secret-xtream.example.com:8080",
                username = "alice_secret",
                password = "password_999",
            ),
        )

        database.addonDao().insertAddon(
            AddonEntity(
                manifestUrl = "https://secret-addon-host.example.com/private-addon-token/manifest.json",
                domain = "secret-addon-host.example.com",
                manifestId = "com.example.secretaddon",
                name = "Friendly Media Addon",
                version = "1.0.0",
                description = "Test addon",
                manifestJson = """
                    {
                      "id": "com.example.secretaddon",
                      "name": "Friendly Media Addon",
                      "version": "1.0.0",
                      "types": ["movie", "series"],
                      "idPrefixes": ["tt"],
                      "resources": ["catalog", "meta", "stream"],
                      "catalogs": [
                        {
                          "type": "movie",
                          "id": "top",
                          "name": "Top Movies",
                          "extra": [{ "name": "search" }]
                        }
                      ]
                    }
                """.trimIndent(),
                isEnabled = true,
                sortOrder = 0,
            ),
        )

        // Seed provider VOD movie matching tt7654321 and provider-only series
        database.providerVodDao().insertItems(
            listOf(
                ProviderVodItemEntity(
                    playlistId = playlistId,
                    mediaType = ProviderVodMediaType.MOVIE,
                    remoteId = "9001",
                    title = "Galaxy Quest 2099",
                    normalizedTitle = VodTitleNormalizer.normalizeTitle("Galaxy Quest 2099"),
                    year = "2024",
                    posterUrl = "http://secret-xtream.example.com:8080/images/galaxy.jpg",
                    containerExtension = "mkv",
                    imdbId = "tt7654321",
                ),
                ProviderVodItemEntity(
                    playlistId = playlistId,
                    mediaType = ProviderVodMediaType.SERIES,
                    remoteId = "777",
                    title = "Solar Drift",
                    normalizedTitle = VodTitleNormalizer.normalizeTitle("Solar Drift"),
                    year = "2023",
                    posterUrl = "http://secret-xtream.example.com:8080/images/solar.jpg",
                ),
            ),
        )

        val channels = (1..15).map { index ->
            ChannelEntity(
                playlistId = playlistId,
                tvgId = "sport.$index",
                tvgName = "Sport HD $index",
                name = "ESPN Sports $index",
                logoUrl = "https://logos.secret-host.example.com/espn$index.png",
                groupTitle = "US Sports",
                streamUrl = "http://secret-xtream.example.com:8080/live/alice_secret/password_999/$index.m3u8",
                matchedGuidePlaylistId = playlistId,
                matchedGuideChannelId = "sport.$index",
                sortOrder = index,
            )
        }
        database.channelDao().insertChannels(channels)
        val inserted = channelRepository.searchChannels(query = "ESPN", limit = 10)
        assertEquals(10, inserted.size)
        val firstChannelId = inserted.first().id

        // Insert guide channels and programmes with adversarial URLs in descriptions to verify redaction
        val nowMs = System.currentTimeMillis()
        val guideChannels = (1..15).map { index ->
            GuideChannelEntity(
                playlistId = playlistId,
                xmltvId = "sport.$index",
                displayName = "Sport HD $index",
                normalizedName = "sport hd $index",
                iconUrl = "http://secret-icon.example.com/$index.png",
            )
        }
        database.guideDao().insertGuideChannels(guideChannels)

        val programmes = (1..15).map { index ->
            ProgrammeEntity(
                playlistId = playlistId,
                channelXmltvId = "sport.$index",
                title = "Live Hockey Match $index",
                description = "Watch highlights at http://secret-leaks.example.com/hockey$index.html or tune in live",
                category = "Sports",
                startTimeMs = nowMs - 30 * 60_000L,
                endTimeMs = nowMs + 90 * 60_000L,
            )
        }
        database.guideDao().insertProgrammes(programmes)

        val providerSeriesId = "xtream:$playlistId:777"
        val results = listOf(
            toolRegistry.execute(
                LiveAssistantToolNames.SEARCH_CHANNELS,
                ToolArguments(mapOf("query" to "ESPN", "group" to "Sports")),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.PLAY_CHANNEL,
                ToolArguments(mapOf("channel_id" to firstChannelId)),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.ADD_FAVORITE,
                ToolArguments(mapOf("channel_id" to firstChannelId)),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.REMOVE_FAVORITE,
                ToolArguments(mapOf("channel_id" to firstChannelId)),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.OPEN_SCREEN,
                ToolArguments(mapOf("screen" to "favorites")),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.OPEN_SCREEN,
                ToolArguments(mapOf("screen" to "playlists")),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.OPEN_SCREEN,
                ToolArguments(mapOf("screen" to "guide")),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.SEARCH_GUIDE,
                ToolArguments(mapOf("query" to "Hockey", "hours_ahead" to 24L)),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.WHATS_ON_NOW,
                ToolArguments(mapOf("channel_name" to "ESPN Sports 1")),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.SEARCH_TITLES,
                ToolArguments(mapOf("query" to "Galaxy")),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.GET_TITLE_DETAILS,
                ToolArguments(mapOf("id" to "tt7654321")),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.LIST_STREAMS,
                ToolArguments(mapOf("id" to "tt7654321")),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.PLAY_STREAM,
                ToolArguments(mapOf("index" to 0L)),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.SEARCH_TITLES,
                ToolArguments(mapOf("query" to "Solar")),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.GET_TITLE_DETAILS,
                ToolArguments(mapOf("id" to providerSeriesId)),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.LIST_STREAMS,
                ToolArguments(mapOf("id" to providerSeriesId, "season" to 1L, "episode" to 1L)),
            ),
            toolRegistry.execute(
                LiveAssistantToolNames.PLAY_STREAM,
                ToolArguments(mapOf("index" to 0L)),
            ),
        )

        for (result in results) {
            assertTrue("Expected Success result but got $result", result is ToolResult.Success)
            val serialized = serializeForInspection(result)
            assertFalse(
                "Tool result must never contain http URLs: $serialized",
                serialized.contains("http", ignoreCase = true),
            )
            assertFalse(
                "Tool result must never leak username: $serialized",
                serialized.contains("alice_secret", ignoreCase = true),
            )
            assertFalse(
                "Tool result must never leak password: $serialized",
                serialized.contains("password_999", ignoreCase = true),
            )
            assertFalse(
                "Tool result must never leak playlist server host: $serialized",
                serialized.contains("secret-xtream", ignoreCase = true),
            )
            assertFalse(
                "Tool result must never leak m3u host: $serialized",
                serialized.contains("secret-m3u", ignoreCase = true),
            )
            assertFalse(
                "Tool result must never leak addon domain: $serialized",
                serialized.contains("secret-addon-host", ignoreCase = true),
            )
            assertFalse(
                "Tool result must never leak addon token: $serialized",
                serialized.contains("private-addon-token", ignoreCase = true),
            )
            assertFalse(
                "Tool result must never leak stream CDN host: $serialized",
                serialized.contains("secret-video-cdn", ignoreCase = true),
            )
            assertFalse(
                "Tool result must never leak stream header token: $serialized",
                serialized.contains("super_secret_header_token", ignoreCase = true),
            )
        }

        // Verify search_channels returns at most 10 matches and only id, name, group fields.
        val searchResult = results.first() as ToolResult.Success
        @Suppress("UNCHECKED_CAST")
        val returnedChannels = searchResult.data["channels"] as List<Map<String, Any?>>
        assertEquals(10, returnedChannels.size)
        for (item in returnedChannels) {
            assertEquals(setOf("id", "name", "group"), item.keys)
        }

        // Verify search_guide returns up to 10 matches and correct fields
        val guideSearchResult = results[7] as ToolResult.Success
        @Suppress("UNCHECKED_CAST")
        val returnedProgrammes = guideSearchResult.data["programmes"] as List<Map<String, Any?>>
        assertEquals(10, returnedProgrammes.size)
        for (item in returnedProgrammes) {
            assertEquals(
                setOf("channel_id", "channel_name", "title", "start", "end", "short_description"),
                item.keys,
            )
        }

        // Verify search_titles returns both provider and addon matches with source labels
        val searchTitlesResult = results[9] as ToolResult.Success
        @Suppress("UNCHECKED_CAST")
        val returnedTitles = searchTitlesResult.data["titles"] as List<Map<String, Any?>>
        assertEquals(2, returnedTitles.size)
        for (item in returnedTitles) {
            assertEquals(setOf("id", "type", "name", "year", "source"), item.keys)
        }
        assertEquals(
            setOf(PROVIDER_SOURCE_LABEL, "Addon"),
            returnedTitles.map { it["source"] }.toSet(),
        )

        // Verify list_streams for addon movie prepends "From your provider" at index 0
        val listStreamsResult = results[11] as ToolResult.Success
        @Suppress("UNCHECKED_CAST")
        val returnedStreams = listStreamsResult.data["streams"] as List<Map<String, Any?>>
        assertEquals(2, returnedStreams.size)
        assertEquals(setOf("index", "addon_name", "quality_text"), returnedStreams.first().keys)
        assertEquals(PROVIDER_STREAM_GROUP_NAME, returnedStreams.first()["addon_name"])
        assertEquals("Friendly Media Addon", returnedStreams[1]["addon_name"])

        // Verify provider-only series search & streams
        val solarSearch = results[13] as ToolResult.Success
        @Suppress("UNCHECKED_CAST")
        val solarTitles = solarSearch.data["titles"] as List<Map<String, Any?>>
        assertEquals(1, solarTitles.size)
        assertEquals(PROVIDER_SOURCE_LABEL, solarTitles.first()["source"])

        val solarStreamsResult = results[15] as ToolResult.Success
        @Suppress("UNCHECKED_CAST")
        val solarStreams = solarStreamsResult.data["streams"] as List<Map<String, Any?>>
        assertEquals(1, solarStreams.size)
        assertEquals(PROVIDER_STREAM_GROUP_NAME, solarStreams.first()["addon_name"])
    }

    private fun serializeForInspection(value: Any?): String {
        return when (value) {
            null -> "null"
            is ToolResult.Success -> serializeForInspection(value.data)
            is ToolResult.Error -> value.message
            is ToolResult.RequiresConfirmation -> "${value.actionTitle} ${value.actionDescription}"
            is Map<*, *> -> value.entries.joinToString(prefix = "{", postfix = "}") { (k, v) ->
                "${serializeForInspection(k)}:${serializeForInspection(v)}"
            }
            is Iterable<*> -> value.joinToString(prefix = "[", postfix = "]") { item ->
                serializeForInspection(item)
            }
            else -> value.toString()
        }
    }
}
