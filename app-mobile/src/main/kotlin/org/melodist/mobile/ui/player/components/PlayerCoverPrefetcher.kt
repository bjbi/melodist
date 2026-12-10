package org.melodist.mobile.ui.player.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.melodist.mobile.util.MobileCoverCacheResolver
import org.melodist.model.Song
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * 提前缓存后续曲目的封面与 Monet 配色。
 *
 * 切歌卡顿的大头是：新封面解码 + Palette 取色 + 首帧渲染同时发生。
 * 在播放页停留时提前把接下来几首的封面写进 Coil 缓存、把配色算好放进
 * [PlayerMonetCacheManager]，切歌时就能直接命中。
 */
object PlayerCoverPrefetcher {
    private const val TAG = "PlayerPrefetch"
    private const val DEFAULT_LIMIT = 5
    private const val COVER_SIZE_PX = 512

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /**
     * @param songs 待预取的歌曲（通常是当前曲目之后的几首，已按顺序排好）
     */
    fun prefetch(
        context: Context,
        songs: List<Song>,
        limit: Int = DEFAULT_LIMIT,
        wifiOnly: Boolean = true,
    ) {
        val appContext = context.applicationContext
        if (wifiOnly && !isOnWifi(appContext)) {
            Log.d(TAG, "skip prefetch: not on Wi-Fi")
            return
        }
        songs.asSequence()
            .filter { it.songMid.isNotBlank() }
            .distinctBy { it.songMid }
            .take(limit)
            .forEach { song ->
                val mid = song.songMid
                if (PlayerMonetCacheManager.get(mid) != null) return@forEach
                if (!inFlight.add(mid)) return@forEach
                scope.launch {
                    try {
                        PlayerMonetCacheManager.extractAndCache(appContext, song)
                        val loader = SingletonImageLoader.get(appContext)
                        // 预热封面到 Coil 缓存（尺寸取播放页量级，避免拉全尺寸解码）
                        MobileCoverCacheResolver.resolvePaletteCandidates(song).forEach { source ->
                            runCatching {
                                loader.execute(
                                    ImageRequest
                                        .Builder(appContext)
                                        .data(source)
                                        .size(COVER_SIZE_PX, COVER_SIZE_PX)
                                        .build(),
                                )
                            }
                        }
                        Log.d(TAG, "prefetched ${song.songMid} ${song.name}")
                    } catch (t: Throwable) {
                        Log.w(TAG, "prefetch failed for $mid", t)
                    } finally {
                        inFlight.remove(mid)
                    }
                }
            }
    }

    private fun isOnWifi(context: Context): Boolean =
        try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val capabilities = manager?.getNetworkCapabilities(manager.activeNetwork)
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        } catch (_: Throwable) {
            // 查询失败时不阻拦预取
            true
        }
}
