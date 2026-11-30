package dev.johnoreilly.confetti.wear.auth

import dev.johnoreilly.confetti.auth.Authentication
import dev.johnoreilly.confetti.auth.User
import dev.johnoreilly.confetti.wear.settings.PhoneSettingsSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Authentication implementation for Wear OS that leverages phone authentication.
 *
 * This class primarily uses a default local authentication mechanism but adds the ability to
 * seamlessly sign in and sign out using an ID token synced from the user's phone.
 *
 * @param settingsSync An instance of [PhoneSettingsSync] to access phone settings,
 * specifically the ID token.
 * @param defaultAuthentication The default authentication mechanism to be used when
 * phone authentication is not available or fails.
 * @param coroutineScope The coroutine scope in which the authentication operations are performed.
 */
class WearAuthentication private constructor(
    private val mobileTokenFlow: Flow<String?>,
    val defaultAuthentication: Authentication,
    val coroutineScope: CoroutineScope,
) : Authentication by defaultAuthentication {
    constructor(
        settingsSync: PhoneSettingsSync,
        defaultAuthentication: Authentication,
        coroutineScope: CoroutineScope,
    ) : this(
        mobileTokenFlow = settingsSync.settingsFlow.map { it.idToken },
        defaultAuthentication = defaultAuthentication,
        coroutineScope = coroutineScope,
    )

    internal companion object {
        fun forTokenFlow(
            mobileTokenFlow: Flow<String?>,
            defaultAuthentication: Authentication,
            coroutineScope: CoroutineScope,
        ): WearAuthentication = WearAuthentication(
            mobileTokenFlow = mobileTokenFlow,
            defaultAuthentication = defaultAuthentication,
            coroutineScope = coroutineScope,
        )
    }

    override val currentUser: StateFlow<User?> = flow {
        val syncJob = coroutineScope.launch {
            var lastSyncedToken: String? = null
            mobileTokenFlow.distinctUntilChanged().collect { mobileToken ->
                if (mobileToken != null && mobileToken != lastSyncedToken) {
                    if (defaultAuthentication.currentUser.value == null || lastSyncedToken != null) {
                        defaultAuthentication.signIn(mobileToken)
                    }
                    lastSyncedToken = mobileToken
                } else if (mobileToken == null && lastSyncedToken != null) {
                    lastSyncedToken = null
                    defaultAuthentication.signOut()
                }
            }
        }
        try {
            emitAll(defaultAuthentication.currentUser)
        } finally {
            syncJob.cancel()
        }
    }.stateIn(
        coroutineScope,
        started = SharingStarted.Lazily,
        initialValue = defaultAuthentication.currentUser.value
    )
}