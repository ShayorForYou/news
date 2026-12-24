package com.shayor.meridian

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.shayor.meridian.alerts.Alerts
import com.shayor.meridian.data.PrefStore
import com.shayor.meridian.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class MeridianApp : Application(), SingletonImageLoader.Factory {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var prefs: PrefStore private set
    lateinit var repository: Repository private set
    lateinit var alerts: Alerts private set
    lateinit var updater: Updater private set

    override fun onCreate() {
        super.onCreate()
        prefs = PrefStore(this)
        repository = Repository(this, prefs, scope)
        alerts = Alerts(this, prefs, repository, scope)
        updater = Updater(this, repository.http, scope)
        repository.onFresh = { alerts.onFresh(it) }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        // Pictures have a disk cache of their own, so they shouldn't also fill the one for feeds.
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { repository.http.newBuilder().cache(null).build() })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("pictures")).maxSizeBytes(160L * 1024 * 1024).build() }
        .build()
}
