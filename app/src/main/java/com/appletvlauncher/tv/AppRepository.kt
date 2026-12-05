package com.appletvlauncher.tv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.net.Uri

data class AppItem(
    val packageName: String,
    val label: String,
    val banner: Drawable?,
    val icon: Drawable,
    val isPinned: Boolean
)

data class ContinueItem(
    val title: String,
    val subtitle: String,
    val packageName: String,
    val intentUri: String?,
    val poster: Drawable?,
    val fallbackIcon: Drawable?,
    val isSquareArt: Boolean = false
)

/**
 * Loads installed TV/Launcher apps and persists Top Shelf pins and hidden packages.
 */
class AppRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("apple_tv_launcher_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_PINNED = "pinned_packages_order"
        private const val KEY_HIDDEN = "hidden_packages"
        private const val KEY_RECENT = "recent_packages"
        private const val KEY_LOCKED = "locked_packages"
        private const val KEY_LARGE_TEXT = "large_text"
        private const val DEFAULT_PINNED =
            "com.apple.atve.androidtv.appletv,com.netflix.ninja,com.google.android.youtube.tv,tw.com.gamer.android.animad,com.disney.disneyplus,com.spotify.tv.android"
    }

    fun recordRecent(packageName: String) {
        val raw = prefs.getString(KEY_RECENT, "") ?: ""
        val list = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() && it != packageName }.toMutableList()
        list.add(0, packageName)
        prefs.edit().putString(KEY_RECENT, list.take(6).joinToString(",")).apply()
    }

    fun loadContinueWatching(allApps: List<AppItem>): List<ContinueItem> {
        val results = mutableListOf<ContinueItem>()
        try {
            val uri = Uri.parse("content://android.media.tv/watch_next_program")
            val cursor = context.contentResolver.query(
                uri,
                arrayOf("title", "short_description", "package_name", "intent_uri", "poster_art_uri"),
                null,
                null,
                null
            )
            cursor?.use { c ->
                val idxTitle = c.getColumnIndex("title")
                val idxDesc = c.getColumnIndex("short_description")
                val idxPkg = c.getColumnIndex("package_name")
                val idxIntent = c.getColumnIndex("intent_uri")
                val idxPoster = c.getColumnIndex("poster_art_uri")
                while (c.moveToNext() && results.size < 6) {
                    val title = if (idxTitle >= 0) c.getString(idxTitle) ?: "" else ""
                    val desc = if (idxDesc >= 0) c.getString(idxDesc) ?: "" else ""
                    val pkg = if (idxPkg >= 0) c.getString(idxPkg) ?: "" else ""
                    val intentUri = if (idxIntent >= 0) c.getString(idxIntent) else null
                    val posterStr = if (idxPoster >= 0) c.getString(idxPoster) else null
                    val poster = loadUriDrawable(posterStr)
                    val appMatch = allApps.firstOrNull { it.packageName == pkg }
                    if (title.isNotEmpty() && pkg.isNotEmpty()) {
                        results.add(
                            ContinueItem(
                                title = title,
                                subtitle = desc.ifEmpty { appMatch?.label ?: "" },
                                packageName = pkg,
                                intentUri = intentUri,
                                poster = poster ?: appMatch?.banner,
                                fallbackIcon = appMatch?.icon
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // Provider unavailable or permission denied; fall back to recent apps
        }

        // Only include real Continue Watching items:
        // 1) Apps that publish to Android TV Watch Next (TvProvider)
        // 2) Direct Continue Watching sync from Media (ContinueSyncReceiver)
        // Do not mimic Continue Watching from transient MediaSessions (e.g. YouTube, Spotify).
        val cached = loadCachedContinueItems(allApps)
        for (item in cached) {
            if (results.size >= 6) break
            if (results.none { it.packageName == item.packageName && it.title == item.title }) {
                results.add(item)
            }
        }

        return results
    }

    private fun loadCachedContinueItems(allApps: List<AppItem>): List<ContinueItem> {
        val raw = prefs.getString("cached_cw_list", "") ?: return emptyList()
        val byPkg = allApps.associateBy { it.packageName }
        val dir = java.io.File(context.cacheDir, "cw_art")
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 4) return@mapNotNull null
            val pkg = parts[0]
            if (pkg != "com.appletvmedia.tv") return@mapNotNull null
            val appMatch = byPkg[pkg] ?: return@mapNotNull null
            val artFile = java.io.File(dir, "$pkg.png")
            val isMusic = pkg == "com.applemusicktv" ||
                pkg.contains("music", ignoreCase = true) || pkg.contains("spotify", ignoreCase = true)
            val artist = parts[2].substringBefore(" · ").takeIf { parts[2].contains(" · ") } ?: ""
            val cacheKey = if (isMusic && artist.isNotEmpty()) "${parts[1]} $artist" else parts[1]
            val fetched = loadFetchedPoster(cacheKey)
            val directArt = prefs.getString("cached_cw_art_${pkg}_${parts[1].hashCode()}", null)
                ?: prefs.getString("cached_cw_art_$pkg", null)
            if (fetched == null && !artFile.exists()) {
                fetchPosterInBackground(
                    cacheKey = cacheKey,
                    query = if (isMusic && artist.isNotEmpty()) "$artist ${parts[1]}" else parts[1],
                    directUrl = directArt,
                    isMusic = isMusic
                )
            }
            val artDrawable = fetched ?: if (artFile.exists()) {
                decodeDownscaled(artFile.absolutePath)?.let { BitmapDrawable(context.resources, it) }
            } else null
            ContinueItem(
                title = parts[1],
                subtitle = parts[2],
                packageName = pkg,
                intentUri = null,
                poster = artDrawable ?: appMatch.banner,
                fallbackIcon = appMatch.icon,
                isSquareArt = false
            )
        }
    }

    var onPosterFetched: (() -> Unit)? = null
    private val inFlightFetches = mutableSetOf<String>()

    private fun decodeDownscaled(path: String): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun posterCacheFile(title: String): java.io.File {
        val safe = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(60)
        val dir = java.io.File(context.cacheDir, "cw_posters").apply { mkdirs() }
        return java.io.File(dir, "$safe.jpg")
    }

    private fun loadFetchedPoster(title: String): Drawable? {
        val f = posterCacheFile(title)
        if (!f.exists() || f.length() == 0L) return null
        return decodeDownscaled(f.absolutePath)?.let { BitmapDrawable(context.resources, it) }
    }

    private fun fetchPosterInBackground(
        cacheKey: String,
        query: String = cacheKey,
        directUrl: String? = null,
        isMusic: Boolean = false
    ) {
        val file = posterCacheFile(cacheKey)
        if (file.exists() && file.length() > 0L) return
        synchronized(inFlightFetches) {
            if (!inFlightFetches.add(cacheKey)) return
        }
        Thread {
            try {
                val urlStr = directUrl ?: if (isMusic) {
                    queryItunesImage(query, "music")
                } else {
                    queryTvMazeImage(query) ?: queryItunesImage(query, "tvShow,movie")
                }
                if (urlStr != null) {
                    val conn = java.net.URL(urlStr).openConnection() as java.net.HttpURLConnection
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                    conn.connectTimeout = 5000
                    conn.readTimeout = 5000
                    val bytes = conn.inputStream.use { it.readBytes() }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) {
                        val maxW = 480
                        val scaled = if (bmp.width > maxW) {
                            val h = (bmp.height * maxW) / bmp.width
                            Bitmap.createScaledBitmap(bmp, maxW, h, true).also { bmp.recycle() }
                        } else bmp
                        file.outputStream().use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 85, out) }
                        scaled.recycle()
                        onPosterFetched?.invoke()
                    }
                }
            } catch (_: Exception) {
            } finally {
                synchronized(inFlightFetches) { inFlightFetches.remove(cacheKey) }
            }
        }.start()
    }

    private fun queryTvMazeImage(title: String): String? {
        return try {
            val q = java.net.URLEncoder.encode(title, "UTF-8")
            val conn = java.net.URL("https://api.tvmaze.com/singlesearch/shows?q=$q").openConnection() as java.net.HttpURLConnection
            conn.setRequestProperty("User-Agent", "Mozilla/5.0")
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            val json = conn.inputStream.bufferedReader().use { it.readText() }
            val obj = org.json.JSONObject(json)
            val img = obj.optJSONObject("image") ?: return null
            img.optString("medium").takeIf { it.isNotEmpty() }
                ?: img.optString("original").takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryItunesImage(title: String, media: String = "tvShow,movie"): String? {
        return try {
            val q = java.net.URLEncoder.encode(title, "UTF-8")
            val conn = java.net.URL("https://itunes.apple.com/search?term=$q&media=$media&limit=1").openConnection() as java.net.HttpURLConnection
            conn.setRequestProperty("User-Agent", "Mozilla/5.0")
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            val json = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = org.json.JSONObject(json).optJSONArray("results") ?: return null
            if (arr.length() == 0) return null
            val art = arr.getJSONObject(0).optString("artworkUrl100")
            art.takeIf { it.isNotEmpty() }?.replace("100x100bb", "600x600bb")
        } catch (_: Exception) {
            null
        }
    }

    private fun loadUriDrawable(uriStr: String?): Drawable? {
        if (uriStr.isNullOrEmpty()) return null
        return try {
            val uri = Uri.parse(uriStr)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            if (bounds.outWidth > 640) {
                while ((bounds.outWidth / sample) > 640) sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            context.contentResolver.openInputStream(uri)?.use {
                val bmp: Bitmap? = BitmapFactory.decodeStream(it, null, opts)
                bmp?.let { b -> BitmapDrawable(context.resources, b) }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun loadApps(includeHidden: Boolean = false): Pair<List<AppItem>, List<AppItem>> {
        val pm = context.packageManager
        val selfPkg = context.packageName

        val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val resolved = LinkedHashMap<String, ResolveInfo>()
        for (info in pm.queryIntentActivities(leanbackIntent, PackageManager.MATCH_ALL)) {
            val pkg = info.activityInfo.packageName
            if (pkg != selfPkg) resolved[pkg] = info
        }
        for (info in pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)) {
            val pkg = info.activityInfo.packageName
            if (pkg != selfPkg && !resolved.containsKey(pkg)) {
                resolved[pkg] = info
            }
        }

        val hidden = getHiddenPackages()
        val pinnedOrder = getPinnedOrder()

        val allItems = resolved.values
            .filter { pkg ->
                val p = pkg.activityInfo.packageName
                (includeHidden || (!hidden.contains(p) && p != "com.smartdevice.livetv" && p != "com.smartdevice.dailyshortcut" && p != "com.android.tv.settings"))
            }
            .map { info ->
                val pkg = info.activityInfo.packageName
                val banner = if (pkg == "com.applemusicktv") {
                    context.getDrawable(R.drawable.banner_apple_music)
                } else {
                    try {
                        info.activityInfo.loadBanner(pm) ?: pm.getApplicationBanner(pkg)
                    } catch (_: Exception) {
                        null
                    }
                }
                val icon = try {
                    info.loadIcon(pm)
                } catch (_: Exception) {
                    pm.defaultActivityIcon
                }
                AppItem(
                    packageName = pkg,
                    label = info.loadLabel(pm).toString(),
                    banner = banner,
                    icon = icon,
                    isPinned = pinnedOrder.contains(pkg)
                )
            }

        val itemByPkg = allItems.associateBy { it.packageName }
        val topShelf = pinnedOrder.mapNotNull { itemByPkg[it] }
        val grid = allItems
            .filter { !pinnedOrder.contains(it.packageName) }
            .sortedBy { it.label.lowercase() }

        return Pair(topShelf, grid)
    }

    fun getPinnedOrder(): MutableList<String> {
        val raw = prefs.getString(KEY_PINNED, DEFAULT_PINNED) ?: ""
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
    }

    fun togglePin(packageName: String) {
        val list = getPinnedOrder()
        if (list.contains(packageName)) {
            list.remove(packageName)
        } else {
            list.add(packageName)
        }
        prefs.edit().putString(KEY_PINNED, list.joinToString(",")).apply()
    }

    fun movePinned(packageName: String, delta: Int) {
        val list = getPinnedOrder()
        val idx = list.indexOf(packageName)
        if (idx == -1) return
        val target = (idx + delta).coerceIn(0, list.size - 1)
        if (target == idx) return
        list.removeAt(idx)
        list.add(target, packageName)
        prefs.edit().putString(KEY_PINNED, list.joinToString(",")).apply()
    }

    fun getHiddenPackages(): MutableSet<String> {
        return prefs.getStringSet(KEY_HIDDEN, emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    fun toggleHidden(packageName: String) {
        val set = getHiddenPackages()
        if (set.contains(packageName)) set.remove(packageName) else set.add(packageName)
        prefs.edit().putStringSet(KEY_HIDDEN, set).apply()
    }

    fun getLockedPackages(): MutableSet<String> {
        return prefs.getStringSet(KEY_LOCKED, emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    fun isLocked(packageName: String): Boolean = getLockedPackages().contains(packageName)

    fun toggleLocked(packageName: String) {
        val set = getLockedPackages()
        if (set.contains(packageName)) set.remove(packageName) else set.add(packageName)
        prefs.edit().putStringSet(KEY_LOCKED, set).apply()
    }

    fun isLargeText(): Boolean = prefs.getBoolean(KEY_LARGE_TEXT, false)

    fun toggleLargeText(): Boolean {
        val next = !isLargeText()
        prefs.edit().putBoolean(KEY_LARGE_TEXT, next).apply()
        return next
    }
}
