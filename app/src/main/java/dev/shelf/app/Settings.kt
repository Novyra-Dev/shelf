package dev.shelf.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(store: BookStore, onBack: () -> Unit, onBooksChanged: (List<Book>) -> Unit = {}) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    var awake by remember { mutableStateOf(store.keepAwake) }
    var theme by remember { mutableStateOf(store.epubTheme) }
    var defaultRtl by remember { mutableStateOf(store.defaultRtl) }
    var swapTaps by remember { mutableStateOf(store.swapTaps) }
    var backupStatus by remember { mutableStateOf("") }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            backupStatus = try {
                store.flush()
                val text = store.backupJson(store.load())
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                ctx.getString(R.string.backup_saved)
            } catch (e: Exception) {
                ctx.getString(R.string.backup_failed)
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            backupStatus = try {
                store.flush()
                val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: throw IllegalStateException("empty")
                val (updated, matched) = store.restoreJson(text, store.load())
                onBooksChanged(updated)
                ctx.getString(R.string.backup_restored_fmt, matched)
            } catch (e: Exception) {
                ctx.getString(R.string.backup_failed)
            }
        }
    }
    val version = remember {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                val themes = LocalThemeControl.current
                Text(
                    stringResource(R.string.app_theme),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                AppTheme.entries.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = themes.current == option,
                            onClick = { themes.select(option) },
                            role = Role.RadioButton,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = themes.current == option, onClick = null, modifier = Modifier.padding(12.dp))
                        Text(stringResource(option.label))
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 16.dp))

                Text(
                    stringResource(R.string.reading),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.keep_screen_on), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.keep_screen_on_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = awake, onCheckedChange = { awake = it; store.keepAwake = it })
                }

                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.swap_taps), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.swap_taps_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = swapTaps, onCheckedChange = { swapTaps = it; store.swapTaps = it })
                }

                var pageTurn by remember { mutableStateOf(store.pageTurn) }
                Text(
                    stringResource(R.string.page_turn),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 12.dp),
                )
                listOf(0 to R.string.page_turn_slide, 1 to R.string.page_turn_instant).forEach { (v, res) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = pageTurn == v,
                            onClick = { pageTurn = v; store.pageTurn = v },
                            role = Role.RadioButton,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = pageTurn == v, onClick = null, modifier = Modifier.padding(12.dp))
                        Text(stringResource(res))
                    }
                }

                Text(
                    stringResource(R.string.default_direction),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 12.dp),
                )
                listOf(false to R.string.dir_ltr, true to R.string.dir_rtl).forEach { (rtl, res) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = defaultRtl == rtl,
                            onClick = { defaultRtl = rtl; store.defaultRtl = rtl },
                            role = Role.RadioButton,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = defaultRtl == rtl, onClick = null, modifier = Modifier.padding(12.dp))
                        Text(stringResource(res))
                    }
                }

                Text(
                    stringResource(R.string.epub_theme),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 12.dp),
                )
                listOf(R.string.theme_light, R.string.theme_sepia, R.string.theme_dark, R.string.theme_auto).forEachIndexed { i, res ->
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = theme == i,
                            onClick = { theme = i; store.epubTheme = i },
                            role = Role.RadioButton,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = theme == i, onClick = null, modifier = Modifier.padding(12.dp))
                        Text(stringResource(res))
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                Text(
                    stringResource(R.string.stats_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    stringResource(R.string.stats_week, store.unitsLastWeek()),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    stringResource(R.string.stats_finished, store.load().count { isFinished(it.last, it.pages) }),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 4.dp),
                )
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text(
                    stringResource(R.string.backup_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.backup_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    TextButton(onClick = { exportLauncher.launch("shelf-backup.json") }) {
                        Text(stringResource(R.string.backup_export))
                    }
                    TextButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) }) {
                        Text(stringResource(R.string.backup_import))
                    }
                }
                if (backupStatus.isNotEmpty()) {
                    Text(
                        backupStatus,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                Text(
                    stringResource(R.string.about),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.app_name) + " " + stringResource(R.string.version_fmt, version),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    stringResource(R.string.about_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            FromNovyra(Modifier.fillMaxWidth().padding(vertical = 20.dp))
        }
    }
}
