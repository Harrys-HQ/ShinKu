package com.shinku.reader.data.content

import com.shinku.reader.domain.content.UserContentProfile
import com.shinku.reader.domain.content.UserContentProfileEvaluator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.shinku.reader.core.common.preference.Preference
import com.shinku.reader.core.common.preference.PreferenceStore

/**
 * Persists [UserContentProfile] as JSON in [PreferenceStore].
 */
class UserContentProfileStore(
    private val preferenceStore: PreferenceStore,
) {
    private val rawPref: Preference<String> = preferenceStore.getString(
        key = "shinku_user_content_profile_json",
        defaultValue = "",
    )

    fun get(): UserContentProfile {
        val raw = rawPref.get()
        if (raw.isBlank()) return UserContentProfile()
        return UserContentProfileEvaluator.importJson(raw).getOrElse { UserContentProfile() }
    }

    fun changes(): Flow<UserContentProfile> = rawPref.changes().map { raw ->
        if (raw.isBlank()) {
            UserContentProfile()
        } else {
            UserContentProfileEvaluator.importJson(raw).getOrElse { UserContentProfile() }
        }
    }

    fun set(profile: UserContentProfile) {
        val normalized = profile.normalized()
        if (normalized.isEmpty) {
            rawPref.set("")
        } else {
            rawPref.set(UserContentProfileEvaluator.exportJson(normalized))
        }
    }

    fun update(transform: (UserContentProfile) -> UserContentProfile) {
        set(transform(get()))
    }

    fun reset() {
        rawPref.set("")
    }
}
