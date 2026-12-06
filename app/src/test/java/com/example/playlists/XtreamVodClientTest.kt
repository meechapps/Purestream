package com.example.playlists

import com.example.core.database.ProviderVodCategoryEntity
import com.example.core.database.ProviderVodItemEntity
import com.example.playlists.data.XtreamClient
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class XtreamVodClientTest {

    @Test
    fun parsesVodSeriesCatalogsAndInfoAndBuildsPlayUrls() = runTest {
        val mockHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url
                val action = url.queryParameter("action").orEmpty()
                val bodyJson = when (action) {
                    "get_vod_categories" -> """
                        [
                          {"category_id": "10", "category_name": "Sci-Fi"},
                          {"category_id": "20", "category_name": "Action"}
                        ]
                    """.trimIndent()
                    "get_vod_streams" -> """
                        [
                          {
                            "stream_id": 5001,
                            "name": "Interstellar (2014)",
                            "stream_icon": "http://img.example.com/interstellar.jpg",
                            "category_id": "10",
                            "container_extension": "mkv",
                            "rating": "8.7",
                            "tmdb": "157336",
                            "imdb_id": "tt0816692"
                          },
                          {
                            "stream_id": 5002,
                            "name": "Mad Max Fury Road",
                            "stream_icon": "http://img.example.com/madmax.jpg",
                            "category_id": "20",
                            "container_extension": "mp4",
                            "rating_5based": "4.5"
                          }
                        ]
                    """.trimIndent()
                    "get_vod_info" -> """
                        {
                          "info": {
                            "name": "Interstellar",
                            "movie_image": "http://img.example.com/interstellar_big.jpg",
                            "backdrop_path": ["http://img.example.com/interstellar_bg.jpg"],
                            "plot": "A team of explorers travel through a wormhole.",
                            "cast": "Matthew McConaughey, Anne Hathaway",
                            "genre": "Adventure, Drama, Sci-Fi",
                            "releasedate": "2014-11-05",
                            "rating": "8.7",
                            "imdb_id": "tt0816692",
                            "tmdb_id": "157336",
                            "video": {"width": 3840, "codec_name": "hevc"}
                          },
                          "movie_data": {
                            "stream_id": 5001,
                            "container_extension": "mkv"
                          }
                        }
                    """.trimIndent()
                    "get_series_categories" -> """
                        [{"category_id": "30", "category_name": "Drama"}]
                    """.trimIndent()
                    "get_series" -> """
                        [
                          {
                            "series_id": 88,
                            "name": "Chernobyl (2019)",
                            "cover": "http://img.example.com/chernobyl.jpg",
                            "category_id": "30",
                            "releaseDate": "2019-05-06",
                            "tmdb": "87108"
                          }
                        ]
                    """.trimIndent()
                    "get_series_info" -> """
                        {
                          "info": {
                            "name": "Chernobyl",
                            "cover": "http://img.example.com/chernobyl.jpg",
                            "plot": "In April 1986, an explosion at Chernobyl nuclear power plant...",
                            "cast": "Jared Harris, Stellan Skarsgard",
                            "genre": "Drama, History",
                            "releaseDate": "2019-05-06",
                            "rating": "9.3",
                            "tmdb": "87108"
                          },
                          "episodes": {
                            "1": [
                              {
                                "id": "90010",
                                "episode_num": 1,
                                "season": 1,
                                "title": "1:23:45",
                                "container_extension": "mkv",
                                "info": {"plot": "Plant workers react to an explosion.", "video": {"width": 1920, "codec_name": "h264"}}
                              },
                              {
                                "id": "90011",
                                "episode_num": 2,
                                "season": 1,
                                "title": "Please Remain Calm",
                                "container_extension": "mp4"
                              }
                            ]
                          }
                        }
                    """.trimIndent()
                    else -> "[]"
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

        val client = XtreamClient(mockHttp)
        val vodCats = mutableListOf<ProviderVodCategoryEntity>()
        val vodItems = mutableListOf<ProviderVodItemEntity>()
        val vodRes = client.fetchVodStreams(
            serverUrl = "http://xtream.test:8080",
            username = "u1",
            password = "p1",
            playlistId = 1L,
            batchSize = 1,
            onCategories = { vodCats.addAll(it) },
            onBatch = { vodItems.addAll(it) },
        )
        assertEquals(2, vodRes.categoryCount)
        assertEquals(2, vodRes.itemCount)
        assertEquals("Sci-Fi", vodItems.first().categoryName)
        assertEquals("tt0816692", vodItems.first().imdbId)
        assertEquals("157336", vodItems.first().tmdbId)
        assertEquals("2014", vodItems.first().year)

        val vodInfo = client.fetchVodInfo("http://xtream.test:8080", "u1", "p1", "5001")
        assertNotNull(vodInfo)
        assertEquals("mkv", vodInfo!!.containerExtension)
        assertEquals("4K • HEVC", vodInfo.qualityLabel)
        assertEquals(listOf("Matthew McConaughey", "Anne Hathaway"), vodInfo.cast)

        val seriesItems = mutableListOf<ProviderVodItemEntity>()
        val seriesRes = client.fetchSeriesCatalog(
            serverUrl = "http://xtream.test:8080",
            username = "u1",
            password = "p1",
            playlistId = 1L,
            onCategories = {},
            onBatch = { seriesItems.addAll(it) },
        )
        assertEquals(1, seriesRes.itemCount)
        assertEquals("87108", seriesItems.first().tmdbId)

        val seriesInfo = client.fetchSeriesInfo("http://xtream.test:8080", "u1", "p1", "88")
        assertNotNull(seriesInfo)
        assertEquals(2, seriesInfo!!.episodes.size)
        assertEquals("90010", seriesInfo.episodes.first().episodeId)
        assertEquals("1080p • H264", seriesInfo.episodes.first().qualityLabel)

        assertEquals(
            "http://xtream.test:8080/movie/u1/p1/5001.mkv",
            XtreamClient.buildVodPlayUrl("http://xtream.test:8080", "u1", "p1", "5001", "mkv"),
        )
        assertEquals(
            "http://xtream.test:8080/series/u1/p1/90010.mkv",
            XtreamClient.buildSeriesPlayUrl("http://xtream.test:8080", "u1", "p1", "90010", "mkv"),
        )
    }

    @Test
    fun handlesEmptyOr404ProviderVodGracefully() = runTest {
        val mockHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not Found")
                    .body("".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val client = XtreamClient(mockHttp)
        val vodRes = client.fetchVodStreams(
            serverUrl = "http://xtream.test:8080",
            username = "u1",
            password = "p1",
            playlistId = 1L,
            onCategories = {},
            onBatch = {},
        )
        assertEquals(0, vodRes.itemCount)
    }
}
