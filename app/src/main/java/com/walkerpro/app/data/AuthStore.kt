package com.walkerpro.app.data

import android.content.Context
import okhttp3.Interceptor
import okhttp3.Response

/** M3: identity + auth headers (userid / usertoken / usertype), mirroring AppUtilsKotlin.a(). */
object Auth {
    private const val P = "stepclone_prefs"
    private lateinit var prefs: android.content.SharedPreferences

    fun init(c: Context) { prefs = c.getSharedPreferences(P, Context.MODE_PRIVATE) }

    var userId: String?
        get() = prefs.getString("userid", null)
        private set(v) = prefs.edit().putString("userid", v).apply()
    var userToken: String?
        get() = prefs.getString("usertoken", null)
        private set(v) = prefs.edit().putString("usertoken", v).apply()
    var userType: String?
        get() = prefs.getString("usertype", null)
        private set(v) = prefs.edit().putString("usertype", v).apply()

    fun signIn(id: String, token: String, type: String = "google") {
        userId = id; userToken = token; userType = type
    }

    fun signOut() { userId = null; userToken = null; userType = null }

    val isSignedIn: Boolean get() = !userId.isNullOrBlank() && !userToken.isNullOrBlank()

    val interceptor = Interceptor { chain ->
        val b = chain.request().newBuilder()
        userId?.let { b.addHeader("userid", it) }
        userToken?.let { b.addHeader("usertoken", it) }
        userType?.let { b.addHeader("usertype", it) }
        chain.proceed(b.build())
    }
}

class AuthInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = Auth.interceptor.intercept(chain)
}
