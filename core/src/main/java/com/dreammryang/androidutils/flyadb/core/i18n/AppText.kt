package com.dreammryang.androidutils.flyadb.core.i18n

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.dreammryang.androidutils.flyadb.core.CoreServices

/**
 * Deferred UI text resolved against the active per-app locales.
 * Prefer [Res] for static copy; use [Plain] only for dynamic/user/device content.
 */
@Immutable
sealed interface AppText {
    data class Res(@param:StringRes val id: Int, val args: List<Any> = emptyList()) : AppText {
        constructor(@StringRes id: Int, vararg args: Any) : this(id, args.toList())
    }

    data class Plain(val value: String) : AppText

    fun resolve(context: Context): String = when (this) {
        is Res -> {
            if (args.isEmpty()) {
                context.getString(id)
            } else {
                context.getString(id, *args.resolveNested(context))
            }
        }
        is Plain -> value
    }
}

/** Allows a [Res] arg (e.g. a nested label resource) to resolve before formatting. */
private fun List<Any>.resolveNested(context: Context): Array<Any> {
    return map { arg -> if (arg is AppText) arg.resolve(context) else arg }.toTypedArray()
}

/** Resolve using the active per-app language even outside an Activity. */
fun appString(@StringRes id: Int): String = ContextCompat.getContextForLanguage(CoreServices.context).getString(id)

fun appString(@StringRes id: Int, vararg formatArgs: Any): String =
    ContextCompat.getContextForLanguage(CoreServices.context).getString(id, *formatArgs)
