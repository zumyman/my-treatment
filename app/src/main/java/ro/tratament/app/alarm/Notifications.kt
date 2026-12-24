package ro.tratament.app.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ro.tratament.app.MainActivity
import ro.tratament.app.R
import ro.tratament.app.data.Lang
import ro.tratament.app.data.Medication
import ro.tratament.app.data.Schedule
import ro.tratament.app.data.num
import ro.tratament.app.data.tr

object Notifications {
    const val CH_DOSE = "doze"
    const val CH_STOCK = "stoc"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_DOSE, tr("Mementouri doze", "Dose reminders"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = tr("Te anunță când trebuie să iei un medicament", "Tells you when to take a medication")
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_STOCK, tr("Stoc medicamente", "Medication stock"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Te anunță când se termină un medicament", "Tells you when a medication is running out")
            }
        )
    }

    fun doseId(medId: String, at: Long) = "$medId@$at".hashCode()
    private fun stockId(medId: String) = "stock@$medId".hashCode()

    private fun canPost(ctx: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @SuppressLint("MissingPermission")
    fun showDose(ctx: Context, m: Medication, at: Long, site: String?) {
        if (!canPost(ctx)) return
        val lines = buildList {
            add("${Lang.dose(m.dose).ifBlank { m.type.label }} · ${tr("ora", "at")} ${Schedule.fmtT(at)}")
            if (m.instructions.isNotBlank()) add(m.instructions)
            if (site != null) add(tr("Loc sugerat: ", "Suggested site: ") + Lang.site(site))
            m.stock?.let { add(tr("Stoc: ", "Stock: ") + "${num(it)} ${m.type.unit}") }
        }
        fun act(a: String) = PendingIntent.getBroadcast(
            ctx, 0, ActionReceiver.intent(ctx, a, m.id, at),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CH_DOSE)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle("${m.type.label}: ${m.name}")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .setWhen(at)
            .setShowWhen(true)
            .addAction(0, tr("Am luat", "Mark taken"), act(ActionReceiver.TAKEN))
            .addAction(0, tr("Amână…", "Snooze…"), SnoozeActivity.pending(ctx, m.id, at))
            .addAction(0, tr("Sărit", "Skip"), act(ActionReceiver.SKIP))
            .build()
        NotificationManagerCompat.from(ctx).notify(doseId(m.id, at), n)
    }

    @SuppressLint("MissingPermission")
    fun showLowStock(ctx: Context, m: Medication) {
        if (!canPost(ctx)) return
        val left = Schedule.daysLeft(m)?.let { " (~${it.toInt()} ${tr("zile", "days")})" } ?: ""
        val n = NotificationCompat.Builder(ctx, CH_STOCK)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle(tr("Stoc scăzut: ", "Low stock: ") + m.name)
            .setContentText(tr("Mai ai {0} rămase. Cumpără sau cere rețeta.", "You have {0} left. Buy more or ask for a prescription.", "${num(m.stock ?: 0.0)} ${m.type.unit}$left"))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(stockId(m.id), n)
    }

    @SuppressLint("MissingPermission")
    fun showTest(ctx: Context): Boolean {
        if (!canPost(ctx)) return false
        val n = NotificationCompat.Builder(ctx, CH_DOSE)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle(tr("Notificare de test", "Test notification"))
            .setContentText(tr("Așa vor arăta mementourile pentru medicamente.", "This is how medication reminders will look."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(1, n)
        return true
    }

    fun cancelDose(ctx: Context, medId: String, at: Long) =
        NotificationManagerCompat.from(ctx).cancel(doseId(medId, at))
}
