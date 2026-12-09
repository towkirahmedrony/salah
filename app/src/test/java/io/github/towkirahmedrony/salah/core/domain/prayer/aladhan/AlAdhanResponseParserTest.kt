package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Pins the parser's contract: the complete `timings` object is extracted, and every defect the app
 * must refuse — wrong date, missing prayer, malformed time, provider error, invalid JSON, foreign
 * zone — is a reported rejection rather than a schedule.
 */
class AlAdhanResponseParserTest {

    private val parser = AlAdhanResponseParser()
    private val date: LocalDate = LocalDate.of(2026, 12, 9)
    private val zone: ZoneId = ZoneId.of("Asia/Dhaka")

    private fun response(
        responseDate: String = "09-12-2026",
        fajr: String = "05:12 (BST)",
        declaredZone: String? = "Asia/Dhaka",
        code: Int = 200,
    ): String {
        val meta = if (declaredZone == null) {
            """"meta":{"latitude":23.8103,"longitude":90.4125}"""
        } else {
            """"meta":{"latitude":23.8103,"longitude":90.4125,"timezone":"$declaredZone"}"""
        }
        return """
            {"code":$code,"status":"OK","data":{
              "timings":{
                "Fajr":"$fajr",
                "Sunrise":"06:28 (BST)",
                "Dhuhr":"11:46 (BST)",
                "Asr":"15:05 (BST)",
                "Sunset":"17:16 (BST)",
                "Maghrib":"17:20 (BST)",
                "Isha":"18:38 (BST)",
                "Imsak":"05:02 (BST)",
                "Midnight":"23:44 (BST)",
                "Firstthird":"21:40 (BST)",
                "Lastthird":"01:49 (BST)"
              },
              "date":{"readable":"09 Dec 2026","gregorian":{"date":"$responseDate"}},
              $meta
            }}
        """.trimIndent()
    }

    @Test
    fun `extracts every documented timing field`() {
        val result = parser.parse(response(), date, zone)

        val timings = (result as AlAdhanParseResult.Success).timings
        assertEquals(date, timings.date)
        assertEquals(LocalTime.of(5, 12), timings.fajr)
        assertEquals(LocalTime.of(6, 28), timings.sunrise)
        assertEquals(LocalTime.of(11, 46), timings.dhuhr)
        assertEquals(LocalTime.of(15, 5), timings.asr)
        assertEquals(LocalTime.of(17, 20), timings.maghrib)
        assertEquals(LocalTime.of(18, 38), timings.isha)
        assertEquals(LocalTime.of(17, 16), timings.sunset)
        assertEquals(LocalTime.of(23, 44), timings.midnight)
        assertEquals(LocalTime.of(5, 2), timings.imsak)
        assertEquals(LocalTime.of(21, 40), timings.firstThird)
        assertEquals(LocalTime.of(1, 49), timings.lastThird)
        assertEquals("Asia/Dhaka", timings.timeZoneId)
    }

    @Test
    fun `accepts a clock time without the zone suffix`() {
        val result = parser.parse(response(fajr = "05:12"), date, zone)

        assertEquals(
            LocalTime.of(5, 12),
            (result as AlAdhanParseResult.Success).timings.fajr,
        )
    }

    @Test
    fun `rejects a response for another date`() {
        val result = parser.parse(response(responseDate = "10-12-2026"), date, zone)

        assertEquals(AlAdhanRejection.WRONG_DATE, (result as AlAdhanParseResult.Rejected).reason)
    }

    @Test
    fun `rejects a date field in the wrong format`() {
        val result = parser.parse(response(responseDate = "2026-12-09"), date, zone)

        assertEquals(AlAdhanRejection.WRONG_DATE, (result as AlAdhanParseResult.Rejected).reason)
    }

    @Test
    fun `rejects a missing prayer instead of returning a partial schedule`() {
        val body = response().replace("\"Fajr\":\"05:12 (BST)\",", "")

        val result = parser.parse(body, date, zone)

        assertEquals(AlAdhanRejection.MISSING_FIELD, (result as AlAdhanParseResult.Rejected).reason)
    }

    @Test
    fun `rejects a missing sunset because the prohibited window needs it`() {
        val body = response().replace("\"Sunset\":\"17:16 (BST)\",", "")

        val result = parser.parse(body, date, zone)

        assertEquals(AlAdhanRejection.MISSING_FIELD, (result as AlAdhanParseResult.Rejected).reason)
    }

    @Test
    fun `rejects an invalid clock time`() {
        val result = parser.parse(response(fajr = "25:12 (BST)"), date, zone)

        assertEquals(AlAdhanRejection.INVALID_TIME, (result as AlAdhanParseResult.Rejected).reason)
    }

    @Test
    fun `rejects a time that is not a clock time at all`() {
        val result = parser.parse(response(fajr = "5:12x"), date, zone)

        assertEquals(AlAdhanRejection.INVALID_TIME, (result as AlAdhanParseResult.Rejected).reason)
    }

    @Test
    fun `rejects a provider error code`() {
        val result = parser.parse(response(code = 400), date, zone)

        assertEquals(AlAdhanRejection.PROVIDER_ERROR, (result as AlAdhanParseResult.Rejected).reason)
    }

    @Test
    fun `rejects a body that is not JSON`() {
        val result = parser.parse("<html>bad gateway</html>", date, zone)

        assertEquals(AlAdhanRejection.INVALID_JSON, (result as AlAdhanParseResult.Rejected).reason)
    }

    @Test
    fun `rejects a document with no data object`() {
        val result = parser.parse("""{"code":200,"status":"OK"}""", date, zone)

        assertEquals(AlAdhanRejection.MISSING_FIELD, (result as AlAdhanParseResult.Rejected).reason)
    }

    @Test
    fun `rejects a response expressed in another zone`() {
        val result = parser.parse(response(declaredZone = "Europe/London"), date, zone)

        assertEquals(
            AlAdhanRejection.TIMEZONE_MISMATCH,
            (result as AlAdhanParseResult.Rejected).reason,
        )
    }

    @Test
    fun `accepts a response that omits the declared zone`() {
        val result = parser.parse(response(declaredZone = null), date, zone)

        assertTrue(result is AlAdhanParseResult.Success)
    }
}
