package ro.tratament.app.sync

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet6Address
import java.net.Inet4Address
import java.net.InetAddress
import ro.tratament.app.data.tr
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import ro.tratament.app.data.AppData
import ro.tratament.app.data.AppSettings
import ro.tratament.app.data.DoseStatus
import ro.tratament.app.data.Schedule
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/** Client WebDAV minimal (orice server WebDAV: NAS, Nextcloud etc.). */
object WebDav {
    private const val DIR = "TratamentulMeu"

    /**
     * Rețea locală: localhost, nume .local/.lan/.home.arpa, IP-uri private (10.x, 172.16–31.x, 192.168.x),
     * link-local, Tailscale/CGNAT (100.64–127.x) și IPv6 locale (fc00::/7, fe80::/10).
     * Un nume obișnuit (ex. nas.exemplu.ro) contează ca local doar dacă toate adresele lui sunt locale.
     */
    fun isLocalHost(host: String, resolve: Boolean = true): Boolean {
        val h = host.trim().trim('[', ']').lowercase().trimEnd('.')
        if (h.isEmpty()) return false
        if (h == "localhost" || listOf(".local", ".lan", ".home.arpa", ".localdomain", ".internal").any { h.endsWith(it) }) return true
        val literal = h.all { it.isDigit() || it == '.' } || ':' in h
        // Un nume fără punct (ex. „nas”) există doar în rețeaua locală.
        if (!literal && '.' !in h) return true
        val addrs = try {
            if (literal) arrayOf(InetAddress.getByName(h)) else if (resolve) InetAddress.getAllByName(h) else return false
        } catch (e: Exception) {
            return false
        }
        return addrs.isNotEmpty() && addrs.all(::isLocalAddress)
    }

    private fun isLocalAddress(a: InetAddress): Boolean {
        if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress) return true
        val b = a.address
        return when (a) {
            is Inet4Address -> (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64 // 100.64.0.0/10
            is Inet6Address -> (b[0].toInt() and 0xFE) == 0xFC // fc00::/7
            else -> false
        }
    }

    /**
     * Protecție: HTTP fără criptare și „certificat propriu” sunt permise doar în rețeaua locală,
     * ca parola și datele medicale să nu treacă necriptate (sau fără verificare) prin internet.
     */
    private fun checkSafe(s: AppSettings) {
        val url = root(s).toHttpUrlOrNull() ?: throw IOException(tr("Adresa nu e validă.", "The address is not valid."))
        val local = isLocalHost(url.host)
        if (!url.isHttps && !local) throw IOException(
            tr(
                "Adresa folosește HTTP necriptat și nu e în rețeaua locală. Folosește o adresă https://.",
                "The address uses unencrypted HTTP and is not on the local network. Use an https:// address.",
            )
        )
        if (s.trustAll && !local) throw IOException(
            tr(
                "„Certificat propriu” e permis doar pentru un server din rețeaua locală. Dezactivează opțiunea sau folosește un certificat valid.",
                "“Own certificate” is only allowed for a server on the local network. Turn the option off or use a valid certificate.",
            )
        )
    }

    private fun client(s: AppSettings): OkHttpClient {
        checkSafe(s)
        val b = OkHttpClient.Builder()
            // Fără redirecționări de la HTTPS la HTTP.
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
        if (s.user.isNotBlank()) {
            val cred = Credentials.basic(s.user, s.password, Charsets.UTF_8)
            b.addInterceptor { ch -> ch.proceed(ch.request().newBuilder().header("Authorization", cred).build()) }
        }
        if (s.trustAll) {
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            }
            val ssl = SSLContext.getInstance("TLS")
            ssl.init(null, arrayOf<TrustManager>(tm), SecureRandom())
            b.sslSocketFactory(ssl.socketFactory, tm).hostnameVerifier { _, _ -> true }
        }
        return b.build()
    }

    private fun root(s: AppSettings) = s.url.trim().trimEnd('/')
    private fun dir(s: AppSettings) = "${root(s)}/$DIR"

    private fun call(c: OkHttpClient, r: Request): Pair<Int, String> =
        c.newCall(r).execute().use { it.code to (it.body?.string() ?: "") }

    private fun httpMsg(code: Int, what: String) = when (code) {
        401 -> tr("utilizator sau parolă greșită (401)", "wrong user or password (401)")
        403 -> tr("acces interzis la folder (403)", "access to the folder denied (403)")
        404 -> tr("adresa sau folderul partajat nu există (404)", "the address or shared folder does not exist (404)")
        405 -> tr("metodă refuzată – verifică adresa WebDAV (405)", "method refused – check the WebDAV address (405)")
        409 -> tr("folderul părinte nu există (409)", "the parent folder does not exist (409)")
        507 -> tr("spațiu insuficient pe server (507)", "not enough space on the server (507)")
        else -> tr("{0} eșuat (HTTP {1})", "{0} failed (HTTP {1})", what, code)
    }

    fun explain(e: Throwable): String = when (e) {
        is UnknownHostException -> tr("serverul nu a fost găsit (adresă greșită sau nu ești în rețeaua lui)", "server not found (wrong address or you're not on its network)")
        is ConnectException -> tr("nu se poate conecta la server (port închis sau WebDAV oprit)", "cannot connect to the server (port closed or WebDAV off)")
        is SocketTimeoutException -> tr("serverul nu răspunde (timeout)", "the server is not responding (timeout)")
        is SSLException -> tr("problemă cu certificatul HTTPS – activează opțiunea „certificat propriu” sau folosește HTTP", "HTTPS certificate problem – enable the “own certificate” option or use HTTP")
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun mkcol(c: OkHttpClient, url: String) {
        val (code, _) = call(c, Request.Builder().url("$url/").method("MKCOL", null).build())
        if (code !in setOf(200, 201, 301, 405)) throw IOException(httpMsg(code, tr("Crearea folderului", "Creating the folder")))
    }

    private fun put(c: OkHttpClient, url: String, bytes: ByteArray, type: String) {
        val (code, _) = call(c, Request.Builder().url(url).put(bytes.toRequestBody(type.toMediaType())).build())
        if (code !in 200..299) throw IOException(httpMsg(code, tr("Încărcarea", "Upload")))
    }

    fun test(s: AppSettings): String = try {
        val c = client(s)
        val (code, _) = call(c, Request.Builder().url(root(s) + "/").method("PROPFIND", null).header("Depth", "0").build())
        if (code == 207 || code in 200..299) {
            mkcol(c, dir(s))
            put(c, "${dir(s)}/test-conexiune.txt", "OK ${Schedule.fmtDT(System.currentTimeMillis())}".toByteArray(), "text/plain")
            tr("Conexiune reușită ✓ – folderul TratamentulMeu e pregătit", "Connection successful ✓ – the TratamentulMeu folder is ready")
        } else tr("Eroare: ", "Error: ") + httpMsg(code, tr("Conectarea", "Connecting"))
    } catch (e: Exception) {
        tr("Eroare: ", "Error: ") + explain(e)
    }

    fun uploadAll(s: AppSettings, data: AppData, json: String) {
        val c = client(s)
        val d = dir(s)
        mkcol(c, d)
        mkcol(c, "$d/backup")
        val bytes = json.toByteArray()
        put(c, "$d/data.json", bytes, "application/json")
        put(c, "$d/backup/data-${LocalDate.now()}.json", bytes, "application/json")
        put(c, "$d/istoric-doze.csv", dosesCsv(data).toByteArray(), "text/csv; charset=utf-8")
        put(c, "$d/modificari-tratament.csv", changesCsv(data).toByteArray(), "text/csv; charset=utf-8")
    }

    fun uploadReport(s: AppSettings, f: File) {
        val c = client(s)
        val d = dir(s)
        mkcol(c, d)
        mkcol(c, "$d/rapoarte")
        put(c, "$d/rapoarte/${f.name}", f.readBytes(), "application/pdf")
    }

    /** null dacă nu există încă un fișier pe NAS. */
    fun download(s: AppSettings): String? {
        val (code, body) = call(client(s), Request.Builder().url("${dir(s)}/data.json").get().build())
        if (code == 404) return null
        if (code !in 200..299) throw IOException(httpMsg(code, tr("Descărcarea", "Download")))
        return body
    }

    private fun row(vararg f: String) = f.joinToString(";") { "\"" + it.replace("\"", "\"\"") + "\"" }

    private fun dosesCsv(data: AppData): String = buildString {
        append('﻿')
        appendLine(row("Data", "Ora programată", "Medicament", "Doză", "Status", "Confirmat la", "Loc injectare"))
        data.doses.sortedByDescending { it.scheduledAt }.forEach {
            appendLine(
                row(
                    Schedule.fmtD(it.scheduledAt), Schedule.fmtT(it.scheduledAt), it.medName, it.dose,
                    it.status.label,
                    Schedule.fmtDT(it.actedAt), it.site ?: "",
                )
            )
        }
    }

    private fun changesCsv(data: AppData): String = buildString {
        append('﻿')
        appendLine(row("Data", "Medicament", "Tip", "Detalii", "Motiv"))
        data.changes.sortedByDescending { it.at }.forEach {
            appendLine(row(Schedule.fmtDT(it.at), it.medName, it.kind, it.details.replace("\n", " | "), it.reason))
        }
    }
}
