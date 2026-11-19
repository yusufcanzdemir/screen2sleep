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

    /**
     * Debug only: [count] watch-like nights ending with [lastNight], written to Health Connect as a watch would.
     * Bedtimes vary between about 23:30 and 02:00 and later nights are shorter, so Model B has something to learn.
     * Each night has a fixed client id, so writing again replaces it instead of adding a copy.
     */
    suspend fun writeSampleNights(
        lastNight: Long,
        count: Int = 14,
    ) {
        val records =
            (lastNight - count + 1..lastNight).map { night ->
                val r = java.util.Random(night * 7919)
                val bed = 1410 + r.nextInt(150) // 23:30-02:00
                val wake = 1440 + 450 + r.nextInt(60) - (bed - 1440) / 4 // later bed, a little later wake, less sleep
                val midnight = java.time.LocalDate.ofEpochDay(night).atStartOfDay(zone())
                val start = midnight.plusMinutes(bed.toLong())
                val end = midnight.plusMinutes(wake.toLong())
                val awakeFrom = start.plusMinutes(120L + r.nextInt(120))
                val awake = 5L + r.nextInt(25)
                SleepSessionRecord(
                    startTime = start.toInstant(),
                    startZoneOffset = start.offset,
                    endTime = end.toInstant(),
                    endZoneOffset = end.offset,
                    metadata = Metadata.manualEntry(clientRecordId = "s2s-test-$night"),
                    title = "Screen2Sleep test",
                    stages =
                        listOf(
                            SleepSessionRecord.Stage(start.toInstant(), awakeFrom.toInstant(), SleepSessionRecord.STAGE_TYPE_SLEEPING),
                            SleepSessionRecord.Stage(awakeFrom.toInstant(), awakeFrom.plusMinutes(awake).toInstant(), SleepSessionRecord.STAGE_TYPE_AWAKE),
                            SleepSessionRecord.Stage(awakeFrom.plusMinutes(awake).toInstant(), end.toInstant(), SleepSessionRecord.STAGE_TYPE_SLEEPING),
                        ),
                )
            }
        client.insertRecords(records)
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
