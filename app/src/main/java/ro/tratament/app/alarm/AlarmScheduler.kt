package ro.tratament.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import ro.tratament.app.data.AppData
import ro.tratament.app.data.Medication
import ro.tratament.app.data.Schedule

/** O alarmă pentru următoarea doză a fiecărui medicament activ; la declanșare se programează următoarea. */
object AlarmScheduler {
    const val ACTION_DOSE = "ro.tratament.app.DOSE"
    const val EXTRA_MED = "medId"
    const val EXTRA_AT = "at"
    const val EXTRA_SNOOZE = "snooze"

    private fun am(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    private fun intent(ctx: Context, medId: String, snooze: Boolean) =
        Intent(ctx, AlarmReceiver::class.java)
            .setAction(ACTION_DOSE)
            .setData(Uri.parse("tratament://${if (snooze) "snooze" else "dose"}/$medId"))

    fun canExact(ctx: Context): Boolean = Build.VERSION.SDK_INT < 31 || am(ctx).canScheduleExactAlarms()

    private fun setAt(ctx: Context, at: Long, pi: PendingIntent) {
        val a = am(ctx)
        try {
            if (canExact(ctx)) a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun scheduleMed(ctx: Context, m: Medication, after: Long = System.currentTimeMillis()) {
        val next = Schedule.nextOccurrence(m, after)
        if (next == null) {
            cancel(ctx, m.id, includeSnooze = false)
            return
        }
        val i = intent(ctx, m.id, false).putExtra(EXTRA_MED, m.id).putExtra(EXTRA_AT, next)
        val pi = PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        setAt(ctx, next, pi)
    }

    fun cancel(ctx: Context, medId: String, includeSnooze: Boolean) {
        val kinds = if (includeSnooze) listOf(false, true) else listOf(false)
        for (s in kinds) {
            PendingIntent.getBroadcast(
                ctx, 0, intent(ctx, medId, s),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )?.let {
                am(ctx).cancel(it)
                it.cancel()
            }
        }
    }

    fun rescheduleAll(ctx: Context, data: AppData, removedIds: Collection<String> = emptyList()) {
        removedIds.forEach { cancel(ctx, it, includeSnooze = true) }
        data.meds.forEach { if (it.active) scheduleMed(ctx, it) else cancel(ctx, it.id, includeSnooze = true) }
    }

    /** Variantele de amânare, în minute. */
    val SNOOZE_MINUTES = listOf(30, 60, 120, 240)

    fun snooze(ctx: Context, medId: String, at: Long, minutes: Int) {
        val i = intent(ctx, medId, true)
            .putExtra(EXTRA_MED, medId).putExtra(EXTRA_AT, at).putExtra(EXTRA_SNOOZE, true)
        val pi = PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        setAt(ctx, System.currentTimeMillis() + minutes * 60_000L, pi)
    }
}
