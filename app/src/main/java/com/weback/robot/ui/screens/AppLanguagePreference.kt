package com.weback.robot.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.weback.robot.R
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppLanguagePreference(onSelect: (Locale) -> Unit) {
    val language = LocalConfiguration.current.locales[0].language
    Text(stringResource(R.string.app_language_session))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((tag, label) in listOf("en" to R.string.app_language_en, "vi" to R.string.app_language_vi)) {
            FilterChip(
                selected = language == tag,
                onClick = { if (language != tag) onSelect(Locale.forLanguageTag(tag)) },
                label = { Text(stringResource(label)) }
            )
        }
    }
}
