package com.screen2sleep.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.screen2sleep.core.night.MeasuredNight
import com.screen2sleep.core.night.MeasuredSleep
import com.screen2sleep.core.night.SleepRecord
import java.time.Instant
import java.time.ZoneId

/**
 * Sleep from a watch or band through Health Connect: Galaxy Watch -> Samsung Health -> Health Connect, and
 * the same for Fitbit, Pixel Watch or anything else that writes sleep there. Only READ_SLEEP is asked for.
 */
class HealthSleep(
    private val context: Context,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    enum class Status { AVAILABLE, NOT_INSTALLED, UPDATE_REQUIRED }

    val readPermissions = setOf(HealthPermission.getReadPermission(SleepSessionRecord::class))

    /** Debug builds only: lets the diagnostics screen write a sample night to test the whole path. */
    val writePermissions = setOf(HealthPermission.getWritePermission(SleepSessionRecord::class))

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    fun status(): Status =
        when (HealthConnectClient.getSdkStatus(context, PROVIDER)) {
            HealthConnectClient.SDK_AVAILABLE -> Status.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Status.UPDATE_REQUIRED
            else -> Status.NOT_INSTALLED
        }

    suspend fun granted(): Boolean =
        status() == Status.AVAILABLE && client.permissionController.getGrantedPermissions().containsAll(readPermissions)

    suspend fun nights(
        fromMs: Long,
        toMs: Long,
    ): List<MeasuredNight> {
        if (!granted()) return emptyList()
        val out = mutableListOf<SleepRecord>()
        var token: String? = null
        do {
            val page =
                client.readRecords(
                    ReadRecordsRequest(
                        SleepSessionRecord::class,
                        TimeRangeFilter.between(Instant.ofEpochMilli(fromMs), Instant.ofEpochMilli(toMs)),
                        pageToken = token,
                    ),
                )
            page.records.forEach { r ->
                val awake =
                    r.stages
                        .filter { it.stage in AWAKE_STAGES }
                        .sumOf { it.endTime.toEpochMilli() - it.startTime.toEpochMilli() }
                out += SleepRecord(r.startTime.toEpochMilli(), r.endTime.toEpochMilli(), awake)
            }
            token = page.pageToken
        } while (token != null)
        return MeasuredSleep.mainNights(out, zone())
    }

    /** Debug only: one night 00:40-08:05 with 25 minutes awake, so the path can be tested without a watch. */
    suspend fun writeSampleNight(night: Long) {
        val midnight =
            java.time.LocalDate
                .ofEpochDay(night)
                .atStartOfDay(zone())
        val start = midnight.plusMinutes(1440 + 40L)
        val end = midnight.plusMinutes(1440 + 485L)
        val awakeFrom = midnight.plusMinutes(1440 + 200L)
        val offset = start.offset
        client.insertRecords(
            listOf(
                SleepSessionRecord(
                    startTime = start.toInstant(),
                    startZoneOffset = offset,
                    endTime = end.toInstant(),
                    endZoneOffset = offset,
                    metadata = Metadata.manualEntry(),
                    title = "Screen2Sleep test",
                    stages =
                        listOf(
                            SleepSessionRecord.Stage(start.toInstant(), awakeFrom.toInstant(), SleepSessionRecord.STAGE_TYPE_SLEEPING),
                            SleepSessionRecord.Stage(
                                awakeFrom.toInstant(),
                                awakeFrom.plusMinutes(25).toInstant(),
                                SleepSessionRecord.STAGE_TYPE_AWAKE,
                            ),
                            SleepSessionRecord.Stage(
                                awakeFrom.plusMinutes(25).toInstant(),
                                end.toInstant(),
                                SleepSessionRecord.STAGE_TYPE_SLEEPING,
                            ),
                        ),
                ),
            ),
        )
    }

    /** Health Connect is part of Android 14+; on older phones it is an app from the Play Store. */
    fun installIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent("android.health.connect.action.HEALTH_HOME_SETTINGS")
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PROVIDER&url=healthconnect%3A%2F%2Fonboarding"))
                .setPackage("com.android.vending")
        }

    companion object {
        const val PROVIDER = "com.google.android.apps.healthdata"
        private val AWAKE_STAGES =
            setOf(
                SleepSessionRecord.STAGE_TYPE_AWAKE,
                SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
                SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
            )

        fun permissionContract() = PermissionController.createRequestPermissionResultContract()
    }
}
