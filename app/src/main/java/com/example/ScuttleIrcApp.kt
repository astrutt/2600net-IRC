package com.example

import android.app.Application
import com.example.data.IrcRepository
import com.example.data.db.ScuttleDatabase
import com.example.data.prefs.AppPreferencesRepository
import com.example.irc.IrcConnectionManager
import com.example.irc.IrcNotificationHelper

import com.example.security.AndroidKeyStoreKeyProvider
import com.example.security.CredentialCipher
import com.example.security.SharedPrefsWrappedKeyStore

class ScuttleIrcApp : Application() {
  lateinit var database: ScuttleDatabase
    private set
  lateinit var repository: IrcRepository
    private set
  lateinit var preferences: AppPreferencesRepository
    private set
  lateinit var notificationHelper: IrcNotificationHelper
    private set
  lateinit var connectionManager: IrcConnectionManager
    private set

  override fun onCreate() {
    super.onCreate()
    database = ScuttleDatabase.getInstance(this)
    val credentialCipher = CredentialCipher(
      keyProvider = AndroidKeyStoreKeyProvider(),
      wrappedKeyStore = SharedPrefsWrappedKeyStore(this)
    )
    repository = IrcRepository(database, credentialCipher)
    preferences = AppPreferencesRepository(this)
    notificationHelper = IrcNotificationHelper(this)
    connectionManager = IrcConnectionManager(
      appContext = this,
      repository = repository,
      preferences = preferences,
      notificationHelper = notificationHelper
    )
  }
}
