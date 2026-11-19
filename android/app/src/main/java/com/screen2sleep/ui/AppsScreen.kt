package com.screen2sleep.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import com.screen2sleep.R
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Apps left out of reminders and of the minutes past bedtime: sleep sounds, alarms, navigation, a call with family.
 * Lists the apps used in the last two weeks plus any already left out.
 */
@Composable
fun AppsScreen(
    settings: UserSettings,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    val apps by produceState<List<Pair<String, String>>?>(null) {
        value =
            withContext(Dispatchers.IO) {
                val recent = app.sleep.recentApps(app.live::isIgnored)
                (recent + settings.excludedApps.filterNot { it in recent }).map { it to app.sleep.label(it) }
            }
    }
    SheetPage(stringResource(R.string.excluded_apps), onCancel = onClose, action = stringResource(R.string.done), onAction = onClose) {
        SectionFooter(stringResource(R.string.excluded_intro))
        VSpace(12.dp)
        val list = apps
        when {
            list == null -> {}
            list.isEmpty() ->
                Text(
                    stringResource(R.string.excluded_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = T.secondary,
                    modifier = Modifier.padding(16.dp),
                )
            else ->
                Group {
                    Rows(
                        *list.map { (pkg, label) ->
                            @Composable {
                                ToggleRow(label, pkg in settings.excludedApps, { leaveOut ->
                                    scope.launch {
                                        app.settings.update {
                                            it.copy(excludedApps = if (leaveOut) it.excludedApps + pkg else it.excludedApps - pkg)
                                        }
                                    }
                                })
                            }
                        }.toTypedArray(),
                    )
                }
        }
        SectionFooter(stringResource(R.string.excluded_footer))
    }
}
