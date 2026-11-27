package com.screen2sleep.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.screen2sleep.R
import com.screen2sleep.core.session.AppSession
import com.screen2sleep.core.usage.ReadLog
import com.screen2sleep.usage.usageAccessSettingsIntent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(),
) {
    val context = LocalContext.current
    val hasAccess by viewModel.hasAccess.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val latestLog by viewModel.latestLog.collectAsStateWithLifecycle()
    val eventCount by viewModel.eventCount.collectAsStateWithLifecycle()
    val sessions by viewModel.todaySessions.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        if (!hasAccess) {
            item {
                UsageAccessCard(onOpenSettings = { context.startActivity(usageAccessSettingsIntent()) })
            }
        } else {
            item {
                SyncStatus(latestLog, eventCount, syncing, onSync = viewModel::syncNow)
            }
            item {
                Text(
                    stringResource(R.string.debug_today_sessions, sessions.size),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(sessions) { SessionRow(it) }
        }
    }
}

@Composable
private fun UsageAccessCard(onOpenSettings: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.usage_access_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.usage_access_body))
            Button(onClick = onOpenSettings) { Text(stringResource(R.string.usage_access_open_settings)) }
        }
    }
}

@Composable
private fun SyncStatus(
    log: ReadLog?,
    eventCount: Int,
    syncing: Boolean,
    onSync: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val status =
                log?.let {
                    stringResource(
                        R.string.last_read,
                        timeFormat.format(Instant.ofEpochMilli(it.readAtMs)),
                        it.status.name,
                        it.eventCount,
                    )
                } ?: stringResource(R.string.no_read_yet)
            Text(status)
            Text(stringResource(R.string.stored_events, eventCount))
            log?.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedButton(onClick = onSync, enabled = !syncing) {
                Text(stringResource(if (syncing) R.string.reading else R.string.read_now))
            }
        }
    }
}

@Composable
private fun SessionRow(session: AppSession) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(session.app, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("%.1f %s".format(session.durationMin, stringResource(R.string.unit_min)), style = MaterialTheme.typography.bodyMedium)
        }
        val start = timeFormat.format(Instant.ofEpochMilli(session.startMs))
        val flags =
            buildList {
                if (session.censored) add(stringResource(R.string.session_open))
                if (session.nParts > 1) add(stringResource(R.string.session_parts, session.nParts))
            }.joinToString(" · ")
        Text(
            if (flags.isEmpty()) start else "$start · $flags",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}
