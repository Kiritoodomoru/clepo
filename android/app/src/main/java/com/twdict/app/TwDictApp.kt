package com.twdict.app

import android.app.Application
import com.twdict.app.core.db.DictionaryDatabase
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.tts.TaiwanTtsEngine

class TwDictApp : Application() {

    lateinit var dictionaryDatabase: DictionaryDatabase
        private set

    lateinit var dictionaryRepository: DictionaryRepository
        private set

    lateinit var ttsEngine: TaiwanTtsEngine
        private set

    override fun onCreate() {
        super.onCreate()
        dictionaryDatabase = DictionaryDatabase.getInstance(this)
        dictionaryRepository = DictionaryRepository(dictionaryDatabase.dictionaryDao())
        ttsEngine = TaiwanTtsEngine(this)
    }

    override fun onTerminate() {
        super.onTerminate()
        ttsEngine.shutdown()
    }
}
