package za.co.aftrhrs.data

import android.content.Context
import androidx.core.content.edit
import android.content.SharedPreferences
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl

object Network {
    private lateinit var cookieJar: PersistentCookieJar
    lateinit var http: OkHttpClient
        private set

    fun initialize(context: Context) {
        if (::http.isInitialized) return
        cookieJar = PersistentCookieJar(context.getSharedPreferences("aftrhrs_session", Context.MODE_PRIVATE))
        http = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .addInterceptor { chain ->
                val request = chain.request()
                val requestHadSession = cookieHeader().contains("ah_session=")
                val response = chain.proceed(request)
                if (response.code == 401 && requestHadSession) {
                    clearSessionCookie()
                    ApiClient.onAuthenticationExpired?.invoke()
                }
                response
            }
            .build()
    }

    fun cookieHeader(): String = cookieJar.loadForRequest(ApiClient.ORIGIN.toHttpUrl())
        .joinToString("; ") { "${it.name}=${it.value}" }

    fun hasSessionCookie(): Boolean = cookieJar.hasSessionCookie()

    fun clearSessionCookie() = cookieJar.clearSessionCookie()
}

private class PersistentCookieJar(private val preferences: SharedPreferences) : CookieJar {
    private val cookies = mutableListOf<Cookie>()

    init {
        preferences.getStringSet(KEY, emptySet()).orEmpty().forEach { encoded ->
            Cookie.parse(ApiClient.ORIGIN.toHttpUrl(), encoded)?.let(cookies::add)
        }
        removeExpired()
    }

    @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { fresh ->
            this.cookies.removeAll { it.name == fresh.name && it.domain == fresh.domain && it.path == fresh.path }
            if (fresh.expiresAt > System.currentTimeMillis()) this.cookies += fresh
        }
        persist()
    }

    @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (removeExpired()) persist()
        return cookies.filter { it.matches(url) }
    }

    @Synchronized fun clearSessionCookie() {
        cookies.removeAll { it.name == "ah_session" }
        persist()
    }

    @Synchronized fun hasSessionCookie(): Boolean {
        removeExpired().also { if (it) persist() }
        return cookies.any { it.name == "ah_session" }
    }

    private fun removeExpired(): Boolean = cookies.removeAll { it.expiresAt <= System.currentTimeMillis() }
    private fun persist() = preferences.edit { putStringSet(KEY, cookies.map { it.toString() }.toSet()) }

    private companion object { const val KEY = "cookies" }
}
