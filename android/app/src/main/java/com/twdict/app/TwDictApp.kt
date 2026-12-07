package com.twdict.app

import android.app.Application
import com.twdict.app.core.db.DictionaryDatabase
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.db.UserDataDatabase
import com.twdict.app.core.db.UserDataRepository
import com.twdict.app.core.tts.TaiwanTtsEngine
import com.twdict.app.core.update.ApkUpdateWorker
import com.twdict.app.core.update.UpdateNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TwDictApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var dictionaryDatabase: DictionaryDatabase
        private set

    lateinit var dictionaryRepository: DictionaryRepository
        private set

    lateinit var userDataDatabase: UserDataDatabase
        private set

    lateinit var userDataRepository: UserDataRepository
        private set

    lateinit var ttsEngine: TaiwanTtsEngine
        private set

    override fun onCreate() {
        super.onCreate()
        dictionaryDatabase = DictionaryDatabase.getInstance(this)
        dictionaryRepository = DictionaryRepository(dictionaryDatabase)

        userDataDatabase = UserDataDatabase.getInstance(this)
        userDataRepository = UserDataRepository(userDataDatabase.userDataDao())

        ttsEngine = TaiwanTtsEngine(this)

        // Warm up read-only dictionary.db and seed default user folders off the main thread
        appScope.launch {
            runCatching { userDataRepository.ensureDefaultFolders() }
            runCatching { dictionaryRepository.warmup() }
        }

        // Schedule non-blocking background differential APK update check
        UpdateNotificationHelper.ensureChannel(this)
        ApkUpdateWorker.enqueue(this)
    }

    override fun onTerminate() {
        super.onTerminate()
        ttsEngine.shutdown()
        dictionaryDatabase.close()
    }
}
