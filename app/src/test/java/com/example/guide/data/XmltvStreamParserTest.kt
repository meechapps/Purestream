package com.example.guide.data

import com.example.core.database.GuideChannelEntity
import com.example.core.database.ProgrammeEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
class XmltvStreamParserTest {

    @Test
    fun parse_readsChannelsAndProgrammesWithVariousTimezonesAndOffsets() = runTest {
        // Construct fixed anchor time: 2026-12-05 20:00:00 UTC
        val anchorCal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 5, 20, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = anchorCal.timeInMillis

        val xmltv = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE tv SYSTEM "xmltv.dtd">
            <tv generator-info-name="PureStreamTest">
                <channel id="espn.us">
                    <display-name>ESPN HD</display-name>
                    <icon src="http://img.example/espn.png" />
                </channel>
                <channel id="cnn.us">
                    <display-name>CNN News</display-name>
                </channel>

                <!-- Current show: 20:00 to 22:00 UTC (+0000) -->
                <programme start="20261205200000 +0000" stop="20261205220000 +0000" channel="espn.us">
                    <title lang="en">SportsCenter Live</title>
                    <desc lang="en">Live highlights and scores.</desc>
                    <category lang="en">Sports</category>
                </programme>

                <!-- Show with -0500 offset: 15:00 -0500 is 20:00:00 UTC -->
                <programme start="20261205150000 -0500" stop="20261205170000 -0500" channel="cnn.us">
                    <title>The Situation Room</title>
                    <desc>Breaking news coverage.</desc>
                    <category>News</category>
                </programme>

                <!-- Expired show (older than 12 hours ago): 2026-12-04 12:00 UTC -> should be skipped -->
                <programme start="20261204120000 +0000" stop="20261204130000 +0000" channel="espn.us">
                    <title>Old Highlights</title>
                </programme>

                <!-- Future show (more than 7 days ahead): 2026-12-25 12:00 UTC -> should be skipped -->
                <programme start="20261225120000 +0000" stop="20261225130000 +0000" channel="espn.us">
                    <title>Far Future Show</title>
                </programme>
            </tv>
        """.trimIndent()

        val parser = XmltvStreamParser()
        val channels = mutableListOf<GuideChannelEntity>()
        val programmes = mutableListOf<ProgrammeEntity>()

        val stats = parser.parse(
            inputStream = ByteArrayInputStream(xmltv.toByteArray()),
            playlistId = 1L,
            nowMs = nowMs,
            channelBatchSize = 1,
            programmeBatchSize = 1,
            onChannelsBatch = { channels.addAll(it) },
            onProgrammesBatch = { programmes.addAll(it) },
        )

        assertEquals(2, stats.channelCount)
        assertEquals(2, stats.programmeCount)

        assertEquals(2, channels.size)
        val espn = channels.first { it.xmltvId == "espn.us" }
        assertEquals("ESPN HD", espn.displayName)
        assertEquals("http://img.example/espn.png", espn.iconUrl)

        val cnn = channels.first { it.xmltvId == "cnn.us" }
        assertEquals("CNN News", cnn.displayName)

        assertEquals(2, programmes.size)
        val espnProg = programmes.first { it.channelXmltvId == "espn.us" }
        assertEquals("SportsCenter Live", espnProg.title)
        assertEquals("Live highlights and scores.", espnProg.description)
        assertEquals("Sports", espnProg.category)
        assertEquals(nowMs, espnProg.startTimeMs)
        assertEquals(nowMs + 2 * 3600_000L, espnProg.endTimeMs)

        val cnnProg = programmes.first { it.channelXmltvId == "cnn.us" }
        assertEquals("The Situation Room", cnnProg.title)
        // 15:00 -0500 == 20:00 UTC == nowMs
        assertEquals(nowMs, cnnProg.startTimeMs)
    }

    @Test
    fun parse_transparentlyDecompressesGzipStream() = runTest {
        val anchorCal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 5, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = anchorCal.timeInMillis

        val xmlContent = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
                <channel id="gzip.ch1">
                    <display-name>Gzip Channel 1</display-name>
                </channel>
                <programme start="20261205120000 +0000" stop="20261205130000 +0000" channel="gzip.ch1">
                    <title>Compressed Show</title>
                </programme>
            </tv>
        """.trimIndent()

        // Compress bytes into gzip
        val byteOut = ByteArrayOutputStream()
        GZIPOutputStream(byteOut).use { it.write(xmlContent.toByteArray(Charsets.UTF_8)) }
        val gzippedBytes = byteOut.toByteArray()

        val parser = XmltvStreamParser()
        val channels = mutableListOf<GuideChannelEntity>()
        val programmes = mutableListOf<ProgrammeEntity>()

        val stats = parser.parse(
            inputStream = ByteArrayInputStream(gzippedBytes),
            playlistId = 99L,
            nowMs = nowMs,
            onChannelsBatch = { channels.addAll(it) },
            onProgrammesBatch = { programmes.addAll(it) },
        )

        assertEquals(1, stats.channelCount)
        assertEquals(1, stats.programmeCount)
        assertEquals("gzip.ch1", channels.first().xmltvId)
        assertEquals("Compressed Show", programmes.first().title)
    }
}
