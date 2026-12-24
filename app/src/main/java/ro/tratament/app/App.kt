package ro.tratament.app

import ro.tratament.app.data.Lang
import android.app.Application
import ro.tratament.app.alarm.AlarmScheduler
import ro.tratament.app.alarm.Notifications
import ro.tratament.app.data.Repo
import ro.tratament.app.sync.SyncWorker

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Lang.apply(Repo.get(this).settings.value.language)
        Notifications.createChannels(this)
        AlarmScheduler.rescheduleAll(this, Repo.get(this).data.value)
        SyncWorker.schedulePeriodic(this)
    }
}
