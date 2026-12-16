package com.joesync.radar.data.remote

import com.clerk.api.Clerk
import com.clerk.api.network.serialization.ClerkResult
import com.joesync.radar.BuildConfig
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest

/**
 * Supabase Data API client authenticated by the active Clerk session.
 *
 * Do not install the Supabase Auth plugin here: Clerk owns authentication and
 * Supabase receives its short-lived session JWT through the access-token
 * provider. The publishable API key is public client configuration; privileged
 * credentials must remain in trusted server-side functions.
 */
object SupabaseClientProvider {
    val client by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
        ) {
            accessToken = {
                when (val result = Clerk.auth.getToken()) {
                    is ClerkResult.Success -> result.value
                    is ClerkResult.Failure -> null
                }
            }
            install(Postgrest)
        }
    }
}
