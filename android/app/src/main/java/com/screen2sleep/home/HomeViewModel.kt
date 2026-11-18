package com.screen2sleep.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.session.AppSession
import com.screen2sleep.core.session.SessionBuilder
import com.screen2sleep.core.usage.ReadLog
import com.screen2sleep.core.usage.toAppEvent
import com.screen2sleep.usage.UsageSyncWorker
import com.screen2sleep.usage.hasUsageAccess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

class HomeViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val app = application as Screen2SleepApp
    private val dao = app.database.usageDao()

    private val _hasAccess = MutableStateFlow(hasUsageAccess(app))
    val hasAccess: StateFlow<Boolean> = _hasAccess.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _todaySessions = MutableStateFlow<List<AppSession>>(emptyList())
    val todaySessions: StateFlow<List<AppSession>> = _todaySessions.asStateFlow()

    val latestLog: StateFlow<ReadLog?> =
        dao
            .latestLog()
            .map { it?.toLog() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val eventCount: StateFlow<Int> =
        dao.eventCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Called on every resume, because the user may have just granted or revoked access in settings. */
    fun onResume() {
        val granted = hasUsageAccess(app)
        _hasAccess.value = granted
        if (granted) {
            UsageSyncWorker.schedule(app)
            syncNow()
        }
    }

    fun syncNow() {
        if (_syncing.value) return
        _syncing.value = true
        viewModelScope.launch {
            try {
                app.usageSync.sync()
                loadTodaySessions()
            } finally {
                _syncing.value = false
            }
        }
    }

    private suspend fun loadTodaySessions() {
        val zone = ZoneId.systemDefault()
        val midnight =
            LocalDate
                .now(zone)
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
        val events = dao.eventsBetween(midnight, Long.MAX_VALUE).mapNotNull { it.toRaw().toAppEvent() }
        _todaySessions.value = SessionBuilder.build(events).sortedByDescending { it.startMs }
    }
}
