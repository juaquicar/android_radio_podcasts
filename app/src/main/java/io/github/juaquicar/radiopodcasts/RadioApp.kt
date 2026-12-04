package io.github.juaquicar.radiopodcasts

import android.app.Application
import io.github.juaquicar.radiopodcasts.data.AppDatabase
import io.github.juaquicar.radiopodcasts.data.PodcastApi
import io.github.juaquicar.radiopodcasts.data.PodcastDatabase
import io.github.juaquicar.radiopodcasts.data.PodcastRepository
import io.github.juaquicar.radiopodcasts.data.RadioBrowserApi
import io.github.juaquicar.radiopodcasts.data.RadioRepository

class RadioApp : Application() {
    /** Single shared instance: used by both the UI and the playback service. */
    val repository: RadioRepository by lazy {
        RadioRepository(AppDatabase.create(this).stationDao(), RadioBrowserApi())
    }

    val podcasts: PodcastRepository by lazy {
        PodcastRepository(PodcastDatabase.create(this).podcastDao(), PodcastApi())
    }
}
