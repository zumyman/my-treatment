package ro.tratament.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import ro.tratament.app.data.DoseStatus
import ro.tratament.app.data.Repo
import ro.tratament.app.data.Schedule

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val medId = intent.getStringExtra(AlarmScheduler.EXTRA_MED) ?: return
        val at = intent.getLongExtra(AlarmScheduler.EXTRA_AT, 0L)
        val snooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE, false)
        val repo = Repo.get(ctx)
        val data = repo.data.value
        val med = data.meds.find { it.id == medId } ?: return
        val alreadyLogged = data.doses.any { it.medId == medId && it.scheduledAt == at }
        if (med.active && !alreadyLogged) {
            val eff = Schedule.effective(med, Schedule.dateOf(at))
            Notifications.showDose(ctx, eff, at, if (med.trackSites) repo.suggestedSite(medId) else null)
        }
        if (!snooze) AlarmScheduler.scheduleMed(ctx, med, maxOf(at, System.currentTimeMillis()))
    }
}

class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val TAKEN = "ro.tratament.app.TAKEN"
        const val SKIP = "ro.tratament.app.SKIP"
        const val SNOOZE = "ro.tratament.app.SNOOZE"

        fun intent(ctx: Context, action: String, medId: String, at: Long): Intent =
            Intent(ctx, ActionReceiver::class.java)
                .setAction(action)
                .setData(Uri.parse("tratament://act/${action.substringAfterLast('.')}/$medId/$at"))
                .putExtra(AlarmScheduler.EXTRA_MED, medId)
                .putExtra(AlarmScheduler.EXTRA_AT, at)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        val medId = intent.getStringExtra(AlarmScheduler.EXTRA_MED) ?: return
        val at = intent.getLongExtra(AlarmScheduler.EXTRA_AT, 0L)
        val repo = Repo.get(ctx)
        Notifications.cancelDose(ctx, medId, at)
        when (intent.action) {
            TAKEN -> {
                val m = repo.data.value.meds.find { it.id == medId } ?: return
                val site = if (m.trackSites) repo.suggestedSite(medId) else null
                repo.logDose(medId, at, DoseStatus.TAKEN, site)
            }
            SKIP -> repo.logDose(medId, at, DoseStatus.SKIPPED, null)
            // Doar pentru notificările vechi (înainte de alegerea duratei).
            SNOOZE -> AlarmScheduler.snooze(ctx, medId, at, AlarmScheduler.SNOOZE_MINUTES.first())
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        AlarmScheduler.rescheduleAll(ctx, Repo.get(ctx).data.value)
    }
}
