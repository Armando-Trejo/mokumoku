package eu.kanade.tachiyomi.network

import android.os.Build
import logcat.LogPriority
import okhttp3.OkHttpClient
import tachiyomi.core.common.util.system.logcat
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Always offers TLS 1.3. Google Play services puts its own security provider first, with TLS 1.2 at most, as soon as
 * Firebase starts, and MangaDex no longer accepts less than 1.3. Certificates are checked as always.
 */
internal fun OkHttpClient.Builder.withModernTls(): OkHttpClient.Builder = apply {
    try {
        val trustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers.filterIsInstance<X509TrustManager>().first()
        // Android has it since version 10; before that, the one the app brings.
        val provider = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "AndroidOpenSSL" else "Conscrypt"
        val tls = SSLContext.getInstance("TLS", provider).apply { init(null, arrayOf(trustManager), null) }
        sslSocketFactory(tls.socketFactory, trustManager)
    } catch (e: GeneralSecurityException) {
        logcat(LogPriority.WARN, e) { "Using the default TLS provider" }
    }
}
