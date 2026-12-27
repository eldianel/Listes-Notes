package com.eldianel.listesnotes.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request

import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.internal.tls.OkHostnameVerifier
import org.w3c.dom.Element
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import javax.xml.parsers.DocumentBuilderFactory

data class WebDavConfig(
    val url: String,
    val user: String,
    val password: String,
    val folder: String,
    /** Empreinte SHA-256 d'un certificat auto-signé approuvé par l'utilisateur. */
    val trustedCert: String? = null,
)

/** Message destiné à l'utilisateur. */
class SyncException(message: String, cause: Throwable? = null) : IOException(message, cause)

class UntrustedCertificateException(val fingerprint: String) : IOException("Certificat non reconnu")

fun parseServerUrl(url: String): HttpUrl? {
    val t = url.trim()
    return (if ("://" in t) t else "https://$t").toHttpUrlOrNull()
}

class WebDavClient(private val config: WebDavConfig) : RemoteStore {
    private val trust = PinningTrustManager(config.trustedCert)
    private val auth = Credentials.basic(config.user, config.password, Charsets.UTF_8)
    private val segments = config.folder.split('/').filter { it.isNotBlank() }
    private val base = parseServerUrl(config.url) ?: throw SyncException("L'adresse du NAS n'est pas valide.")
    private val folderUrl = folder(segments.size)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .sslSocketFactory(
            SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory, trust
        )
        .hostnameVerifier { host, session ->
            if (OkHostnameVerifier.verify(host, session)) return@hostnameVerifier true
            // Par exemple un accès par adresse IP : même règle que pour un certificat auto-signé.
            val print = (session.peerCertificates.firstOrNull() as? X509Certificate)?.let { fingerprint(it) }
            val approved = print != null && print == config.trustedCert
            if (!approved) trust.rejected = print
            approved
        }
        .build()

    private fun folder(depth: Int): HttpUrl = base.newBuilder().apply {
        if (base.pathSegments.last().isEmpty()) removePathSegment(base.pathSize - 1)
        segments.take(depth).forEach { addPathSegment(it) }
        addPathSegment("")
    }.build()

    private fun fileUrl(id: String) = folderUrl.newBuilder().addPathSegment("$id.json").build()

    override suspend fun list(): Map<String, String?> {
        propfind()?.let { return it }
        // Dossier absent : on crée les niveaux manquants.
        for (depth in 1..segments.size) {
            call(request(folder(depth)).method("MKCOL", null).build()) { /* 405 : existe déjà */ }
        }
        return propfind() ?: throw SyncException(
            "Le dossier « ${config.folder} » n'a pas pu être créé. Vérifiez que son premier niveau est un dossier partagé du NAS."
        )
    }

    private suspend fun propfind(): Map<String, String?>? {
        val body = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:getetag/></d:prop></d:propfind>"""
        val req = request(folderUrl).header("Depth", "1").method("PROPFIND", body.toRequestBody(XML)).build()
        return call(req) { r ->
            when (r.code) {
                207 -> parseListing(r.body!!.bytes())
                404, 409 -> null
                else -> throw failure(r)
            }
        }
    }

    override suspend fun get(id: String): RemoteFile = call(request(fileUrl(id)).get().build()) { r ->
        if (!r.isSuccessful) throw failure(r)
        RemoteFile(r.body!!.string(), cleanTag(r.header("ETag")))
    }

    override suspend fun put(id: String, text: String, expectedEtag: String?, create: Boolean): String? {
        val req = request(fileUrl(id)).put(text.toRequestBody(JSON))
        if (create) req.header("If-None-Match", "*")
        else if (expectedEtag != null) req.header("If-Match", expectedEtag)
        return call(req.build()) { r ->
            if (r.code == 412) throw RemoteChangedException()
            if (!r.isSuccessful) throw failure(r)
            cleanTag(r.header("ETag"))
        }
    }

    private fun request(url: HttpUrl) = Request.Builder().url(url).header("Authorization", auth)

    private fun failure(r: Response) = SyncException(
        when (r.code) {
            401 -> "Nom d'utilisateur ou mot de passe refusé par le NAS."
            403 -> "Ce compte n'a pas le droit d'écrire dans ce dossier du NAS."
            404, 405 -> "Aucun service WebDAV à cette adresse. Vérifiez l'adresse, le port et le dossier."
            507 -> "Le NAS n'a plus d'espace disponible."
            else -> "Le NAS a répondu par une erreur (${r.code})."
        }
    )

    private suspend fun <T> call(request: Request, read: (Response) -> T): T = withContext(Dispatchers.IO) {
        try {
            http.newCall(request).execute().use(read)
        } catch (e: SyncException) {
            throw e
        } catch (e: javax.net.ssl.SSLException) {
            trust.rejected?.let { throw UntrustedCertificateException(it) }
            throw SyncException("La connexion sécurisée au NAS a échoué. Vérifiez l'adresse et le port.", e)
        } catch (e: IOException) {
            throw SyncException("Le NAS est injoignable. Vérifiez l'adresse, le port et votre connexion.", e)
        }
    }

    companion object {
        private val XML = "application/xml; charset=utf-8".toMediaType()
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val FILE = Regex("([0-9a-fA-F-]{36})\\.json")

        /** Seules les empreintes fortes conviennent à If-Match. */
        private fun cleanTag(tag: String?): String? = tag?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("W/") }

        fun fingerprint(cert: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }

        internal fun parseListing(xml: ByteArray): Map<String, String?> {
            val doc = try {
                DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
                    .newDocumentBuilder().parse(xml.inputStream())
            } catch (e: Exception) {
                throw SyncException("Réponse du NAS incompréhensible. Est-ce bien l'adresse WebDAV ?", e)
            }
            val out = mutableMapOf<String, String?>()
            val responses = doc.getElementsByTagNameNS("DAV:", "response")
            for (i in 0 until responses.length) {
                val el = responses.item(i) as Element
                val href = el.getElementsByTagNameNS("DAV:", "href").item(0)?.textContent?.trim() ?: continue
                val id = FILE.matchEntire(href.substringAfterLast('/'))?.groupValues?.get(1) ?: continue
                out[id] = cleanTag(el.getElementsByTagNameNS("DAV:", "getetag").item(0)?.textContent)
            }
            return out
        }
    }
}

/** Accepte les certificats reconnus par Android, plus celui que l'utilisateur a explicitement approuvé. */
private class PinningTrustManager(private val pinned: String?) : X509TrustManager {
    @Volatile var rejected: String? = null

    private val system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(null as KeyStore?) }.trustManagers.filterIsInstance<X509TrustManager>().first()

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        try {
            system.checkServerTrusted(chain, authType)
        } catch (e: CertificateException) {
            val print = WebDavClient.fingerprint(chain[0])
            if (print != pinned) {
                rejected = print
                throw e
            }
        }
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = throw CertificateException()
    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
}
