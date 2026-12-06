package com.example.playlists.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream

class M3uStreamParserTest {

    @Test
    fun parse_readsAttributesCommasAndFallbackGroups() = runTest {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="bbc1.uk" tvg-name="BBC One, HD" tvg-logo="http://img.example/bbc1.png" group-title="UK News",BBC One HD
            #EXTVLCOPT:http-user-agent=PureStream
            http://stream.example/live/101.m3u8
            #EXTINF:-1 tvg-id="" tvg-name="Channel Two" group-title="",Channel Two
            #EXTGRP:Sports
            http://stream.example/live/102.ts
            #EXTINF:-1,Plain Channel
            http://stream.example/live/103.m3u8
        """.trimIndent()

        val parser = M3uStreamParser()
        val parsed = mutableListOf<com.example.core.database.ChannelEntity>()

        val count = parser.parse(
            inputStream = ByteArrayInputStream(m3u.toByteArray()),
            playlistId = 42L,
            batchSize = 2,
        ) { batch ->
            parsed.addAll(batch)
        }

        assertEquals(3, count)
        assertEquals(3, parsed.size)

        assertEquals("bbc1.uk", parsed[0].tvgId)
        assertEquals("BBC One, HD", parsed[0].tvgName)
        assertEquals("http://img.example/bbc1.png", parsed[0].logoUrl)
        assertEquals("UK News", parsed[0].groupTitle)
        assertEquals("BBC One HD", parsed[0].name)
        assertEquals("http://stream.example/live/101.m3u8", parsed[0].streamUrl)

        assertEquals("Sports", parsed[1].groupTitle)
        assertEquals("Channel Two", parsed[1].name)

        assertEquals("Uncategorized", parsed[2].groupTitle)
        assertEquals("Plain Channel", parsed[2].name)
    }

    @Test
    fun parseWithMetadata_extractsUrlTvgAndChannels() = runTest {
        val m3u = """
            #EXTM3U url-tvg="http://epg.example/guide.xml.gz" x-tvg-url="http://fallback.example/guide.xml"
            #EXTINF:-1 tvg-id="ch1",Channel 1
            http://stream.example/1.m3u8
        """.trimIndent()

        val parser = M3uStreamParser()
        val channels = mutableListOf<com.example.core.database.ChannelEntity>()

        val result = parser.parseWithMetadata(
            inputStream = ByteArrayInputStream(m3u.toByteArray()),
            playlistId = 10L,
            batchSize = 10,
        ) { batch ->
            channels.addAll(batch)
        }

        assertEquals("http://epg.example/guide.xml.gz", result.discoveredEpgUrl)
        assertEquals(1, result.channelCount)
        assertEquals(1, channels.size)
        assertEquals("Channel 1", channels.first().name)
    }
}
