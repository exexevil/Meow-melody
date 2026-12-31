package com.meowmelody.music.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.meowmelody.music.MainActivity
import com.meowmelody.music.R
import com.meowmelody.music.playback.PlaybackService

abstract class BaseMeowMelodyWidgetProvider(
    private val layoutResId: Int,
    private val showPrevNext: Boolean = true,
    private val showArtwork: Boolean = true
) : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val state = WidgetStateStore.read(context)
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId, state)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_UPDATE) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, this::class.java))
            onUpdate(context, mgr, ids)
        }
    }

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        state: WidgetSnapshot
    ) {
        val views = RemoteViews(context.packageName, layoutResId)
        views.setTextViewText(R.id.widget_title, state.title.ifBlank { context.getString(R.string.widget_no_track) })
        views.setTextViewText(R.id.widget_artist, state.artist.ifBlank { context.getString(R.string.widget_tap_to_play) })
        views.setImageViewResource(
            R.id.widget_play_pause,
            if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        )

        if (showArtwork) {
            if (!state.artworkUri.isNullOrBlank()) {
                views.setViewVisibility(R.id.widget_artwork, android.view.View.VISIBLE)
                runCatching { views.setImageViewUri(R.id.widget_artwork, Uri.parse(state.artworkUri)) }
                    .onFailure {
                        views.setViewVisibility(R.id.widget_artwork, android.view.View.GONE)
                    }
            } else {
                // Do not leave the previous track's album art visible when the next track
                // has no embedded artwork.
                views.setViewVisibility(R.id.widget_artwork, android.view.View.GONE)
            }
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, openPending)

        views.setOnClickPendingIntent(
            R.id.widget_play_pause,
            serviceActionIntent(context, PlaybackService.ACTION_WIDGET_PLAY_PAUSE, 201)
        )
        if (showPrevNext) {
            views.setOnClickPendingIntent(
                R.id.widget_prev,
                serviceActionIntent(context, PlaybackService.ACTION_WIDGET_PREV, 202)
            )
            views.setOnClickPendingIntent(
                R.id.widget_next,
                serviceActionIntent(context, PlaybackService.ACTION_WIDGET_NEXT, 203)
            )
        }

        manager.updateAppWidget(appWidgetId, views)
    }

    private fun serviceActionIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, PlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val ACTION_WIDGET_UPDATE = "com.meowmelody.music.ACTION_WIDGET_UPDATE"

        fun broadcastUpdate(context: Context) {
            val providers = listOf(
                MinimalWidgetProvider::class.java,
                CompactWidgetProvider::class.java,
                StandardWidgetProvider::class.java,
                ArtworkWidgetProvider::class.java,
                GlassWidgetProvider::class.java
            )
            for (provider in providers) {
                val intent = Intent(context, provider).apply { action = ACTION_WIDGET_UPDATE }
                context.sendBroadcast(intent)
            }
        }
    }
}

class MinimalWidgetProvider : BaseMeowMelodyWidgetProvider(
    layoutResId = R.layout.widget_minimal,
    showPrevNext = false,
    showArtwork = false
)

class CompactWidgetProvider : BaseMeowMelodyWidgetProvider(
    layoutResId = R.layout.widget_compact,
    showPrevNext = true,
    showArtwork = true
)

class StandardWidgetProvider : BaseMeowMelodyWidgetProvider(
    layoutResId = R.layout.widget_standard,
    showPrevNext = true,
    showArtwork = true
)

class ArtworkWidgetProvider : BaseMeowMelodyWidgetProvider(
    layoutResId = R.layout.widget_artwork,
    showPrevNext = true,
    showArtwork = true
)

class GlassWidgetProvider : BaseMeowMelodyWidgetProvider(
    layoutResId = R.layout.widget_glass,
    showPrevNext = true,
    showArtwork = true
)

data class WidgetSnapshot(
    val title: String = "",
    val artist: String = "",
    val artworkUri: String? = null,
    val isPlaying: Boolean = false
)

object WidgetStateStore {
    private const val PREFS = "meow_widget_state"

    fun write(context: Context, snapshot: WidgetSnapshot) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("title", snapshot.title)
            .putString("artist", snapshot.artist)
            .putString("artworkUri", snapshot.artworkUri)
            .putBoolean("isPlaying", snapshot.isPlaying)
            .apply()
    }

    fun read(context: Context): WidgetSnapshot {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetSnapshot(
            title = prefs.getString("title", "").orEmpty(),
            artist = prefs.getString("artist", "").orEmpty(),
            artworkUri = prefs.getString("artworkUri", null),
            isPlaying = prefs.getBoolean("isPlaying", false)
        )
    }
}
