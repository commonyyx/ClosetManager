package com.familywardrobe.app.data

import com.familywardrobe.app.data.repo.WeatherRepository
import com.familywardrobe.app.domain.weather.City
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class WeatherRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var repository: WeatherRepository
    private val city = City("hangzhou", "杭州", 30.2741, 120.1551)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = WeatherRepository(endpoint = server.url("/v1/forecast").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun fetchBuildsOpenMeteoRequestAndParsesCurrentAndDailyData() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "current": {"temperature_2m": 18.5, "apparent_temperature": 17.2, "weather_code": 3},
                  "daily": {
                    "time": ["2026-12-29", "2026-12-30"],
                    "weather_code": [3, 61],
                    "temperature_2m_max": [21.0, 19.0],
                    "temperature_2m_min": [10.0, 9.0]
                  }
                }
                """.trimIndent()
            )
        )
        val snapshot = repository.fetch(city, now = 123456789L)
        assertEquals("杭州", snapshot.city.name)
        assertEquals(18.5, snapshot.currentTempC, 0.0)
        assertEquals(17.2, snapshot.feelsLikeC, 0.0)
        assertEquals(3, snapshot.weatherCode)
        assertEquals(123456789L, snapshot.fetchedAt)
        assertEquals(2, snapshot.daily.size)
        assertEquals("2026-12-29", snapshot.daily[0].date)
        assertEquals(61, snapshot.daily[1].weatherCode)
        assertEquals(19.0, snapshot.daily[1].maxC, 0.0)
        assertEquals(9.0, snapshot.daily[1].minC, 0.0)

        val request = server.takeRequest()
        assertEquals("/v1/forecast", request.requestUrl?.encodedPath)
        assertEquals("30.2741", request.requestUrl?.queryParameter("latitude"))
        assertEquals("120.1551", request.requestUrl?.queryParameter("longitude"))
        assertEquals("temperature_2m,apparent_temperature,weather_code", request.requestUrl?.queryParameter("current"))
        assertEquals("weather_code,temperature_2m_max,temperature_2m_min", request.requestUrl?.queryParameter("daily"))
        assertEquals("auto", request.requestUrl?.queryParameter("timezone"))
        assertEquals("7", request.requestUrl?.queryParameter("forecast_days"))
        assertEquals("GET", request.method)
    }

    @Test
    fun httpFailureIsReportedAsIoExceptionWithoutHanging() {
        server.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))
        try {
            runBlocking { repository.fetch(city) }
            throw AssertionError("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("503"))
        }
    }

    @Test
    fun malformedBodyIsRejectedAsIoException() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"current":{}}"""))
        try {
            runBlocking { repository.fetch(city) }
            throw AssertionError("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("temperature_2m"))
        }
    }
}
