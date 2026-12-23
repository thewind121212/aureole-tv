package dev.wliafdew.aureole.tv

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import dev.wliafdew.aureole.tv.data.AureoleApi
import dev.wliafdew.aureole.tv.data.LibraryRepository
import dev.wliafdew.aureole.tv.data.SessionStore
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AureoleApp : Application(), ImageLoaderFactory {

    lateinit var sessionStore: SessionStore
        private set
    lateinit var httpClient: OkHttpClient
        private set
    lateinit var mediaHttpClient: OkHttpClient
        private set
    lateinit var api: AureoleApi
        private set
    lateinit var libraryRepository: LibraryRepository
        private set

    override fun onCreate() {
        super.onCreate()
        sessionStore = SessionStore(this)
        val userAgent = "AureoleTV/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE}; ${Build.MODEL})"

        val authInterceptor = okhttp3.Interceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
                .header("User-Agent", userAgent)
            val token = sessionStore.token
            if (!token.isNullOrBlank() && original.header("Authorization") == null) {
                builder.header("Authorization", "Bearer $token")
            }
            chain.proceed(builder.build())
        }

        val apiDispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        httpClient = OkHttpClient.Builder()
            .dispatcher(apiDispatcher)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .build()

        // Dedicated HTTP client for ExoPlayer streaming so Coil image loads never starve video segments.
        val mediaDispatcher = Dispatcher().apply {
            maxRequests = 24
            maxRequestsPerHost = 12
        }
        mediaHttpClient = OkHttpClient.Builder()
            .dispatcher(mediaDispatcher)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .build()

        api = AureoleApi(sessionStore, httpClient)
        libraryRepository = LibraryRepository(api, sessionStore)
    }

    /**
     * Memory-conservative image loader tuned for low-RAM Android TV devices:
     * - Caps memory cache at 12% of heap so ExoPlayer has plenty of room.
     * - Uses hardware bitmaps and disables crossfade animations to avoid frame drops.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(httpClient)
        .components {
            add(SvgDecoder.Factory())
        }
        .allowHardware(true)
        .crossfade(false)
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.12)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(File(cacheDir, "artwork_cache"))
                .maxSizeBytes(32L * 1024L * 1024L)
                .build()
        }
        .build()

    companion object {
        fun from(context: android.content.Context): AureoleApp =
            context.applicationContext as AureoleApp
    }
}
