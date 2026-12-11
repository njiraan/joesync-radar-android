package com.joesync.radar.data

import com.clerk.api.Clerk
import com.clerk.api.network.serialization.ClerkResult
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import com.joesync.radar.BuildConfig

/**
 * Supabase Data API client authenticated with the active Clerk session.
 *
 * The Supabase Third-Party Auth integration must be configured for the matching
 * Clerk instance, and Clerk session tokens must include role=authenticated,
 * before authenticated database requests can succeed.
 *
 * Only public client configuration is embedded in the Android app. Privileged
 * discovery and provider credentials must remain server-side.
 */
object SupabaseClientProvider {
    val client by lazy {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
        ) {
            accessToken = {
                if (Clerk.session == null) {
                    null
                } else {
                    when (val tokenResult = Clerk.auth.getToken()) {
                        is ClerkResult.Success -> tokenResult.value
                        is ClerkResult.Failure -> throw tokenResult.throwable
                            ?: IllegalStateException(
                                tokenResult.error?.firstOrNull()?.message
                                    ?: "Unable to retrieve the active Clerk session token."
                            )
                    }
                }
            }

            install(Postgrest)
        }
    }
}
