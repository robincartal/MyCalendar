package com.robincartal.mycalendar.work

import android.content.Context
import android.provider.CalendarContract
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.robincartal.mycalendar.widget.MonthWidget
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Redessine tous les widgets (l'agenda est relu à cette occasion), puis réarme son déclencheur si besoin. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        MonthWidget().updateAll(applicationContext)
        when (inputData.getString(KIND)) {
            // un déclencheur ne sert qu'une fois : on le réarme pour le prochain changement, ou le prochain minuit
            KIND_CALENDAR -> WidgetRefresh.watchCalendar(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
            KIND_MIDNIGHT -> WidgetRefresh.scheduleMidnight(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }

    companion object {
        const val KIND = "kind"
        const val KIND_CALENDAR = "calendar"
        const val KIND_MIDNIGHT = "midnight"
        const val KIND_PERIODIC = "periodic"
    }
}

/**
 * Les mises à jour automatiques du widget, sans service permanent (WorkManager, économe en batterie) :
 * - dès qu'un événement change dans l'agenda du téléphone (synchronisation Google comprise) ;
 * - juste après minuit, pour que « aujourd'hui » avance ;
 * - toutes les heures, en secours (certains téléphones retardent les tâches de fond).
 */
object WidgetRefresh {
    private const val CALENDAR_WORK = "refresh-on-calendar-change"
    private const val MIDNIGHT_WORK = "refresh-at-midnight"
    private const val PERIODIC_WORK = "refresh-periodic"

    /** Lance les mises à jour automatiques (sans effet si elles tournent déjà). */
    fun start(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.HOURS)
                .setInputData(workDataOf(RefreshWorker.KIND to RefreshWorker.KIND_PERIODIC))
                .build(),
        )
        watchCalendar(context, ExistingWorkPolicy.KEEP)
        scheduleMidnight(context, ExistingWorkPolicy.KEEP)
    }

    /** Plus aucun widget : plus de mises à jour. */
    fun stop(context: Context) {
        val manager = WorkManager.getInstance(context)
        listOf(CALENDAR_WORK, MIDNIGHT_WORK, PERIODIC_WORK).forEach(manager::cancelUniqueWork)
    }

    /** Attend un changement dans l'agenda (attendu quelques secondes, pour regrouper une synchronisation entière). */
    fun watchCalendar(context: Context, policy: ExistingWorkPolicy) {
        val constraints = Constraints.Builder()
            .addContentUriTrigger(CalendarContract.CONTENT_URI, true)
            .setTriggerContentUpdateDelay(Duration.ofSeconds(5))
            .setTriggerContentMaxDelay(Duration.ofSeconds(30))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            CALENDAR_WORK,
            policy,
            OneTimeWorkRequestBuilder<RefreshWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(RefreshWorker.KIND to RefreshWorker.KIND_CALENDAR))
                .build(),
        )
    }

    /** Une mise à jour à 0 h 01. */
    fun scheduleMidnight(context: Context, policy: ExistingWorkPolicy) {
        val now = LocalDateTime.now()
        val next = LocalDate.now().plusDays(1).atTime(0, 1)
        WorkManager.getInstance(context).enqueueUniqueWork(
            MIDNIGHT_WORK,
            policy,
            OneTimeWorkRequestBuilder<RefreshWorker>()
                .setInitialDelay(Duration.between(now, next))
                .setInputData(workDataOf(RefreshWorker.KIND to RefreshWorker.KIND_MIDNIGHT))
                .build(),
        )
    }
}
