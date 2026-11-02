package io.github.fgomapper.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.fate_grand_automata.BuildConfig
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.Heading
import io.github.fgomapper.ui.readableWidth

private const val SOURCE_URL = "https://github.com/MSpider3/FGO-mapper"
private const val FGA_URL = "https://github.com/Fate-Grand-Automata/FGA"
private const val APACHE_URL = "https://www.apache.org/licenses/LICENSE-2.0"

/** ui-design §3.5, the parts built so far: setup, timing, server, about. */
@Composable
fun SettingsScreen(openSetup: () -> Unit, openTiming: () -> Unit, openLicenses: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .readableWidth()
            .padding(horizontal = 16.dp),
    ) {
        Heading(stringResource(R.string.mapper_settings_title))
        Row(Icons.Default.Checklist, R.string.mapper_settings_setup, stringResource(R.string.mapper_settings_setup_summary), openSetup)
        Row(Icons.Default.Timer, R.string.mapper_settings_timing, stringResource(R.string.mapper_settings_timing_summary), openTiming)
        Row(Icons.Default.Dns, R.string.mapper_settings_server, stringResource(R.string.mapper_settings_server_summary))

        Text(
            stringResource(R.string.mapper_settings_about),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
        )
        Row(Icons.Default.Info, R.string.mapper_settings_version, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        Row(Icons.Default.Code, R.string.mapper_settings_source, SOURCE_URL, { open(context, SOURCE_URL) }, external = true)
        Row(Icons.Default.Code, R.string.mapper_settings_fga, FGA_URL, { open(context, FGA_URL) }, external = true)
        Row(Icons.Default.Gavel, R.string.mapper_settings_licenses, null, openLicenses)
        Text(
            stringResource(R.string.mapper_settings_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun Row(icon: ImageVector, @StringRes title: Int, summary: String?, onClick: (() -> Unit)? = null, external: Boolean = false) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(stringResource(title)) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = onClick?.let {
            { Icon(if (external) Icons.AutoMirrored.Filled.OpenInNew else Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) }
        },
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

/** Rule 7: FGA's MIT notice ships in the app, read from a copy of the repo's LICENSE. */
@Composable
fun LicensesScreen() {
    val context = LocalContext.current
    val resources = LocalResources.current
    val mit = remember { resources.openRawResource(R.raw.license).bufferedReader().use { it.readText() } }
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .readableWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Heading(stringResource(R.string.mapper_settings_licenses))
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.mapper_licenses_fga), style = MaterialTheme.typography.titleMedium)
                Text(mit, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.mapper_licenses_apache), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.mapper_licenses_apache_body), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { open(context, APACHE_URL) }) { Text(stringResource(R.string.mapper_licenses_apache_open)) }
            }
        }
    }
}

private fun open(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (e: ActivityNotFoundException) {
        // No browser (bare Waydroid image): nothing to open it with.
    }
}
