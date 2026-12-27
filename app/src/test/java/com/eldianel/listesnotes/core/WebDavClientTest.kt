package com.eldianel.listesnotes.core

import com.eldianel.listesnotes.sync.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class WebDavClientTest {
    private val server = MockWebServer()
    @After fun stop() = server.shutdown()
    private val id = "0b0e7c1e-1111-4222-8333-444455556666"
    private fun client(cert: String? = null) = WebDavClient(WebDavConfig(server.url("/").toString(), "éric", "mdp", "home/Mes notes", cert))
    private val listing = """<?xml version="1.0"?><D:multistatus xmlns:D="DAV:"><D:response xmlns:lp1="DAV:"><D:href>/home/Mes%20notes/</D:href></D:response>
        <D:response><D:href>/home/Mes%20notes/$id.json</D:href><D:propstat><D:prop><D:getetag>"abc"</D:getetag></D:prop></D:propstat></D:response>
        <D:response><D:href>/home/Mes%20notes/photo.jpg</D:href></D:response></D:multistatus>"""
    private fun answer(code: Int, body: String = "") = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    @Test fun `lists only note files`() = runBlocking {
        answer(207, listing)
        assertEquals(mapOf(id to "\"abc\""), client().list())
        val r = server.takeRequest()
        assertEquals("PROPFIND /home/Mes%20notes/ 1", "${r.method} ${r.path} ${r.getHeader("Depth")}")
        assertEquals("Basic " + java.util.Base64.getEncoder().encodeToString("éric:mdp".toByteArray()), r.getHeader("Authorization"))
    }
    @Test fun `creates the missing folder`() = runBlocking {
        answer(404); answer(405); answer(201); answer(207, listing.replace(id, "x"))
        assertTrue(client().list().isEmpty())
        assertEquals(listOf("PROPFIND", "MKCOL", "MKCOL", "PROPFIND"), List(4) { server.takeRequest().method })
    }
    @Test fun `sends preconditions`() = runBlocking {
        answer(201); client().put(id, "{}", null, create = true)
        assertEquals("*", server.takeRequest().getHeader("If-None-Match"))
        answer(412)
        assertTrue(runCatching { client().put(id, "{}", "\"abc\"", create = false) }.exceptionOrNull() is RemoteChangedException)
        assertEquals("\"abc\"", server.takeRequest().getHeader("If-Match"))
    }
    @Test fun `explains a wrong password`() = runBlocking {
        answer(401)
        assertTrue("mot de passe" in runCatching { client().list() }.exceptionOrNull()!!.message!!)
    }
    @Test fun `self signed certificate needs approval, and only that one is accepted`() = runBlocking {
        // Nom différent de l'adresse, comme un accès par IP.
        val held = HeldCertificate.Builder().commonName("synology").addSubjectAlternativeName("synology").build()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(held).build().sslSocketFactory(), false)
        answer(207, listing)
        val refused = runCatching { client().list() }.exceptionOrNull() as UntrustedCertificateException
        assertTrue(runCatching { client("AA:BB").list() }.exceptionOrNull() is UntrustedCertificateException)
        assertEquals(1, client(refused.fingerprint).list().size)
    }
}
