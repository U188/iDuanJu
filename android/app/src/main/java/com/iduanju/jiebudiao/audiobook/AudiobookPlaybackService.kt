package com.iduanju.jiebudiao.audiobook

import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.DefaultMediaNotificationProvider
import com.iduanju.jiebudiao.IdjApp

@androidx.annotation.OptIn(UnstableApi::class)
class AudiobookPlaybackService : MediaSessionService() {
    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(1003).setChannelId("idj-audiobook").build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = IdjApp.instance.audiobookPlayer.mediaSession ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        if (session !in sessions) addSession(session)
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        IdjApp.instance.audiobookPlayer.mediaSession

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        super.onUpdateNotification(session, startInForegroundRequired || IdjApp.instance.audiobookPlayer.loading)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        IdjApp.instance.audiobookPlayer.saveProgress()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        IdjApp.instance.audiobookPlayer.saveProgress()
        super.onDestroy()
    }
}
