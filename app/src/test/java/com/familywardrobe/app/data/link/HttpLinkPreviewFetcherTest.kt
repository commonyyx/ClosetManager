package com.familywardrobe.app.data.link

import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress

class HttpLinkPreviewFetcherTest {
    private lateinit var server: MockWebServer
    private lateinit var fetcher: HttpLinkPreviewFetcher
    private lateinit var pageUrl: String

    @Before
    fun setUp() {
        val held = HeldCertificate.Builder().addSubjectAlternativeName("shop.example.test").build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(held).build()
        val clientCertificates = HandshakeCertificates.Builder().addTrustedCertificate(held.certificate).build()
        server = MockWebServer()
        server.useHttps(serverCertificates.sslSocketFactory(), false)
        server.start()
        val testHttp = OkHttpClient.Builder()
            .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager)
            .hostnameVerifier { _, _ -> true }
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = listOf(InetAddress.getByName("127.0.0.1"))
            })
            .build()
        fetcher = HttpLinkPreviewFetcher(testHttp)
        pageUrl = server.url("/item/1").newBuilder().host("shop.example.test").build().toString()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun followsRelativeRedirectAndExtractsProductMetadataAndImage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/product/1"))
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "text/html; charset=utf-8").setBody(
                """
                <html><head><title>测试羽绒服 - 示例商城</title>
                <meta property="og:description" content="加厚连帽羽绒服">
                <meta property="og:image" content="/img/p.png">
                </head><body></body></html>
                """.trimIndent()
            )
        )
        val preview = fetcher.fetch(pageUrl)
        assertEquals("测试羽绒服 - 示例商城", preview.title)
        assertEquals("加厚连帽羽绒服", preview.description)
        val expectedImage = server.url("/img/p.png").newBuilder().host("shop.example.test").build().toString()
        assertEquals(expectedImage, preview.imageUrl)
        assertNull(preview.error)
        val first = server.takeRequest()
        assertEquals("/item/1", first.path)
        assertTrue(first.getHeader("User-Agent")!!.contains("Android"))
        val second = server.takeRequest()
        assertEquals("/product/1", second.path)
    }

    @Test
    fun downloadsOnlyBoundedImageResponses() = runBlocking {
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "image/png").setBody(Buffer().write(bytes)))
        assertArrayEquals(bytes, fetcher.downloadImage(pageUrl))
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "text/html").setBody("<html>not an image</html>"))
        assertNull(fetcher.downloadImage(pageUrl))
    }

    @Test
    fun rejectsCleartextLocalhostAndLiteralIpBeforeAnyRequest() = runBlocking {
        val cleartext = fetcher.fetch("http://shop.example.test/item")
        assertNotNull(cleartext.error)
        assertTrue(cleartext.error!!.contains("https"))
        val local = fetcher.fetch("https://localhost/item")
        assertNotNull(local.error)
        val literalIp = fetcher.fetch("https://127.0.0.1/item")
        assertNotNull(literalIp.error)
        assertEquals(0, server.requestCount)
    }
}
