package com.poolaim.assistant

import android.app.Application
import android.content.Context
import com.poolaim.assistant.data.AppDatabase
import com.poolaim.assistant.data.SettingsRepository
import com.poolaim.assistant.data.ShotRepository
import com.poolaim.assistant.data.cloud.CloudSync

/** Manual dependency container – no DI framework needed for an app this size. */
class AppContainer(context: Context) {
    val database: AppDatabase = AppDatabase.create(context)
    val repository = ShotRepository(database)
    val settings = SettingsRepository(context)
    val cloud = CloudSync(context, repository, settings)
}

class PoolAimApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
