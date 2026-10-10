package com.slotremind.app.api

import com.slotremind.app.model.SessionExpiredException
import java.net.HttpURLConnection
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.Invocation

/**
 * Attaches the session's bearer token to every request and turns a 401 into one signal for the session store
 * (docs/app-ios.md §5.1, app-android.md §2): [onUnauthorized] runs with the token the request carried, then
 * [SessionExpiredException] is thrown so that no screen has to look at 401 responses itself. The token goes along
 * so that a 401 on a request sent with a session that has since been replaced — signing in to 42 again revokes the
 * old one — can be told from the current session expiring.
 *
 * An operation marked [NoAuth] (the spec's `security: []`: `exchangeLoginCode`, `demoLogin` …) is sent without a
 * token, signed in or not, and its 401 is returned as the documented response: a rejected code must not end the
 * session in use.
 *
 * @param token the current session token, or null when signed out; read on every request, on OkHttp's thread.
 * @param onUnauthorized what to do with the token of a request that came back 401, before the exception.
 */
class AuthInterceptor(
    private val token: () -> String?,
    private val onUnauthorized: (token: String) -> Unit,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val isPublic = request.tag(Invocation::class.java)?.method()?.isAnnotationPresent(NoAuth::class.java) == true
        val token = if (isPublic) null else token()?.takeIf { it.isNotEmpty() }
        val sent = if (token == null) request else request.newBuilder().header("Authorization", "Bearer $token").build()

        val response = chain.proceed(sent)
        if (response.code == HttpURLConnection.HTTP_UNAUTHORIZED && token != null) {
            response.close()
            onUnauthorized(token)
            throw SessionExpiredException()
        }
        return response
    }
}
