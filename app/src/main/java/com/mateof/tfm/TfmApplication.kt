package com.mateof.tfm

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class TfmApplication : Application(), ImageLoaderFactory {

    // The API client: images go to the configured server with the API key header,
    // so thumbnails, posters and avatars need no key in their URLs.
    @Inject lateinit var okHttp: OkHttpClient

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { okHttp }
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.20)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(128L * 1024 * 1024)
                .build()
        }
        .crossfade(250)
        // Thumbnails are cached for a week by the server; trust our disk cache
        // even when the headers say otherwise.
        .respectCacheHeaders(false)
        .build()
}
