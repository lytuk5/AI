package vn.jovi.assistant

import android.content.ActivityNotFoundException
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.function.Consumer

internal enum class HealthMetric(val title: Int, val permission: String) {
    STEPS(R.string.health_steps_title, HealthPermission.getReadPermission(StepsRecord::class)),
    SLEEP(R.string.health_sleep_title, HealthPermission.getReadPermission(SleepSessionRecord::class)),
    HEART(R.string.health_heart_title, HealthPermission.getReadPermission(HeartRateRecord::class));

    suspend fun read(client: HealthConnectClient, now: ZonedDateTime, resources: Resources): String = when (this) {
        STEPS -> {
            val start = now.toLocalDate().atStartOfDay(now.zone).toInstant()
            val count = if (start < now.toInstant()) {
                client.aggregate(AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(start, now.toInstant())
                ))[StepsRecord.COUNT_TOTAL]
            } else null
            if (count == null) resources.getString(R.string.health_steps_empty)
            else resources.getString(R.string.health_steps_result, count)
        }
        SLEEP -> {
            val date = now.toLocalDate()
            val start = date.minusDays(1).atTime(18, 0).atZone(now.zone).toInstant()
            val end = minOf(now.toInstant(), date.atTime(12, 0).atZone(now.zone).toInstant())
            val duration = client.aggregate(AggregateRequest(
                metrics = setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(start, end)
            ))[SleepSessionRecord.SLEEP_DURATION_TOTAL]
            if (duration == null) {
                resources.getString(R.string.health_sleep_empty)
            } else {
                resources.getString(R.string.health_sleep_result, duration.toHours(), duration.toMinutes() % 60)
            }
        }
        HEART -> {
            val sample = latestHeartRate(client, now.toInstant())
            if (sample == null) {
                resources.getString(R.string.health_heart_empty)
            } else {
                val time = sample.time.atZone(now.zone).format(
                    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                        .withLocale(resources.configuration.locales[0])
                )
                resources.getString(R.string.health_heart_result, sample.beatsPerMinute, time)
            }
        }
    }

    private suspend fun latestHeartRate(client: HealthConnectClient, now: Instant): HeartRateRecord.Sample? {
        val range = TimeRangeFilter.between(now.minus(Duration.ofDays(30)), now)
        var token: String? = null
        var latest: HeartRateRecord.Sample? = null
        do {
            val page = client.readRecords(ReadRecordsRequest(
                recordType = HeartRateRecord::class,
                timeRangeFilter = range,
                ascendingOrder = false,
                pageToken = token
            ))
            for (record in page.records) {
                for (sample in record.samples) {
                    if (sample.time <= now && (latest == null || sample.time > latest.time)) {
                        latest = sample
                    }
                }
            }
            token = page.pageToken
        } while (!token.isNullOrEmpty())
        return latest
    }
}

object HealthCommands {
    internal const val EXTRA_METRIC = "vn.jovi.assistant.extra.HEALTH_METRIC"
    private val accents = Regex("\\p{M}+")
    private val steps = Regex("\\b(buoc chan|bao nhieu buoc|may buoc|so buoc|steps|step count)\\b")
    private val sleep = Regex("\\b(giac ngu|ngu dem qua|dem qua (?:toi |minh )?ngu|ngu hom qua|last night.s sleep|sleep duration)\\b")
    private val heart = Regex("\\b(nhip tim|heart rate)\\b")
    private val setup = Regex("^(mo|ket noi|cai dat|open|set up) health connect$")
    private val negated = Regex("^(dung|khong|do not|don't|cancel|huy)\\b")
    private val definition = Regex("^what (?:is|are) (?:heart rate|steps?|sleep(?: duration)?)$| la gi$")

    @JvmStatic
    fun handles(phrase: String): Boolean {
        val text = CommandParser.foldAccents(CommandParser.command(phrase))
        return setup.matches(text) || (!definition.containsMatchIn(text) && !negated.containsMatchIn(text)
                && (steps.containsMatchIn(text) || sleep.containsMatchIn(text) || heart.containsMatchIn(text)))
    }

    @JvmStatic
    fun run(context: Context, phrase: String, feedback: Consumer<String>): Boolean {
        val command = accents.replace(
            Normalizer.normalize(CommandParser.command(phrase), Normalizer.Form.NFD), ""
        ).replace('đ', 'd')
        val metric = when {
            setup.matches(command) -> null
            negated.containsMatchIn(command) -> return false
            command.startsWith("mo ") || command.startsWith("open ") -> return false
            definition.containsMatchIn(command) -> return false
            steps.containsMatchIn(command) -> HealthMetric.STEPS
            sleep.containsMatchIn(command) -> HealthMetric.SLEEP
            heart.containsMatchIn(command) -> HealthMetric.HEART
            else -> return false
        }
        if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            feedback.accept(context.getString(R.string.wake_unlock))
            return true
        }
        val intent = Intent(context, HealthActivity::class.java)
        if (metric != null) intent.putExtra(EXTRA_METRIC, metric.name)
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            feedback.accept(context.getString(R.string.health_open_in_jovi))
        } catch (_: SecurityException) {
            feedback.accept(context.getString(R.string.health_open_in_jovi))
        }
        return true
    }
}
