package com.pambilabs.feature.family

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Words a screen will show, decided in plain Kotlin (so it can be unit-tested) and turned into text from the app's
 * own string resources when drawn. Arguments may be other [UiText]s. [Raw] is for values only: a name, an amount.
 */
sealed interface UiText {
    data class Res(
        @param:StringRes val id: Int,
        val args: List<Any> = emptyList(),
    ) : UiText

    data class Plural(
        @param:PluralsRes val id: Int,
        val count: Int,
        val args: List<Any> = emptyList(),
    ) : UiText

    data class Raw(
        val value: String,
    ) : UiText

    fun resolve(resources: Resources): String =
        when (this) {
            is Res -> resources.getString(id, *args.map { it.resolveArg(resources) }.toTypedArray())
            is Plural -> resources.getQuantityString(id, count, *args.map { it.resolveArg(resources) }.toTypedArray())
            is Raw -> value
        }

    private fun Any.resolveArg(resources: Resources): Any = if (this is UiText) resolve(resources) else this
}

fun text(
    @StringRes id: Int,
    vararg args: Any,
): UiText = UiText.Res(id, args.toList())

fun plural(
    @PluralsRes id: Int,
    count: Int,
    vararg args: Any,
): UiText = UiText.Plural(id, count, args.toList())

@Composable
fun UiText.asString(): String = resolve(LocalContext.current.resources)
