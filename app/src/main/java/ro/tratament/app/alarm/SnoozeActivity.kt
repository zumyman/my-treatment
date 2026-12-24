package ro.tratament.app.alarm

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ro.tratament.app.data.Repo
import ro.tratament.app.data.tr
import ro.tratament.app.ui.AppTheme
import ro.tratament.app.ui.SnoozeDialog
import ro.tratament.app.ui.snoozeLabel
import ro.tratament.app.ui.toast

/** Fereastra mică deschisă de butonul „Amână…” din notificare: alegi peste cât timp să sune din nou. */
class SnoozeActivity : ComponentActivity() {
    companion object {
        fun pending(ctx: Context, medId: String, at: Long): PendingIntent = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, SnoozeActivity::class.java)
                .setData(Uri.parse("tratament://snooze-ask/$medId/$at"))
                .putExtra(AlarmScheduler.EXTRA_MED, medId)
                .putExtra(AlarmScheduler.EXTRA_AT, at)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val medId = intent.getStringExtra(AlarmScheduler.EXTRA_MED)
        val at = intent.getLongExtra(AlarmScheduler.EXTRA_AT, 0L)
        if (medId == null) {
            finish()
            return
        }
        val name = Repo.get(this).data.value.meds.find { it.id == medId }?.name ?: ""
        setContent {
            AppTheme {
                SnoozeDialog(
                    name,
                    onPick = { min ->
                        Notifications.cancelDose(this, medId, at)
                        AlarmScheduler.snooze(this, medId, at, min)
                        toast(applicationContext, tr("Îți amintesc din nou peste ", "I'll remind you again in ") + snoozeLabel(min))
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }
}
