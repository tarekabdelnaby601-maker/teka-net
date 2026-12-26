package com.tarek.tekanet.core

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/**
 * A piece of text the view layer resolves. Keeps Android resources out of the view
 * models so their state classes stay plain data.
 */
sealed interface UiText {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Plural(@PluralsRes val id: Int, val count: Int) : UiText
    data class Raw(val value: String) : UiText
}

/** The same text outside a composition: alerts and notifications carry plain strings. */
fun UiText.resolve(context: android.content.Context): String = when (this) {
    is UiText.Res ->
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args.toTypedArray())
    is UiText.Plural -> context.resources.getQuantityString(id, count, count)
    is UiText.Raw -> value
}

@Composable
fun UiText.asString(): String = when (this) {
    is UiText.Res -> if (args.isEmpty()) stringResource(id) else stringResource(id, *args.toTypedArray())
    is UiText.Plural -> pluralStringResource(id, count, count)
    is UiText.Raw -> value
}
