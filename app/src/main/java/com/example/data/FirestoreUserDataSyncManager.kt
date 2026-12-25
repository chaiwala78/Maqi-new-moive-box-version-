package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.AnimeDatabase
import com.example.data.local.AnimeEntity
import com.example.data.local.ContinueWatchingEntity
import com.example.ui.theme.AppThemeConfig
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Firestore Real-time Two-Way Cloud Synchronization Engine.
 *
 * Structure:
 * 1. users/{uid}
 *    - Document ID: Firebase Auth UID
 *    - Fields: displayName, email, bioStatus, avatarThemeColor, activeTheme, createdAt, lastLoginAt, updatedAt
 * 2. users/{uid}/watchlist/{id}
 *    - Sub-collection containing all user saved watchlist items
 * 3. users/{uid}/continue_watching/{animeId}
 *    - Sub-collection containing user playback progress & history
 * 4. app_config/global
 *    - Centralized app configurations (shareUrl, minAppVersion, latestVersion, isMaintenance, etc.)
 */
object FirestoreUserDataSyncManager {
    private const val TAG = "FirestoreSyncManager"

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var firestore: FirebaseFirestore? = null

    // Real-time snapshot listeners (scoped strictly to authenticated users)
    private var watchlistListener: ListenerRegistration? = null
    private var continueWatchingListener: ListenerRegistration? = null

    // Per-title throttle map for Continue Watching cloud writes (animeId -> Pair(episodeNumber, lastWriteMs))
    // Local Room DB saves instantaneously; Firestore syncs at most once per 10m per episode to fit Spark free tier
    private val lastContinueWatchingCloudWrite = java.util.concurrent.ConcurrentHashMap<Int, Pair<Int, Long>>()
    // Tracks which episode was already pushed at >=90% completion so it never spams on every tick above 90%
    private val lastCompletedCloudEpisode = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    private const val CONTINUE_WATCHING_CLOUD_THROTTLE_MS = 10L * 60 * 1000L
    private const val USER_LOGIN_STAMP_THROTTLE_MS = 12L * 60 * 60 * 1000L
    private const val SESSION_SYNC_THROTTLE_MS = 12L * 60 * 60 * 1000L
    private const val SYNC_PREFS_NAME = "maqi_sync_prefs"
    private const val KEY_LAST_SESSION_SYNC_MS = "last_session_sync_ms"
    private const val KEY_LAST_SESSION_SYNC_UID = "last_session_sync_uid"

    // Live snapshot listeners are intentionally disabled for 30k DAU free-tier scaling.

    fun init(context: Context) {
        try {
            firestore = FirebaseFirestore.getInstance()
            // Note: app_config/global (including shareUrl) is synced via RemoteConfigManager's 6h cache
            Log.d(TAG, "FirestoreUserDataSyncManager initialized successfully")
        } catch (e: Exception) {
            Log.w(TAG, "Firestore initialization fallback: ${e.message}")
        }
    }

    /**
     * Called when a user logs in, signs up, or opens the app with an active auth session.
     * Auto startup syncs are throttled to once per 12h per UID; explicit login passes force = true.
     */
    fun startUserSessionSync(context: Context, uid: String, email: String?, force: Boolean = false) {
        val db = firestore ?: return
        syncScope.launch {
            try {
                val syncPrefs = context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val lastSyncMs = syncPrefs.getLong(KEY_LAST_SESSION_SYNC_MS, 0L)
                val lastSyncUid = syncPrefs.getString(KEY_LAST_SESSION_SYNC_UID, null)
                if (!force && lastSyncUid == uid && (now - lastSyncMs) in 0 until SESSION_SYNC_THROTTLE_MS) {
                    Log.d(TAG, "Skipping session cloud sync (cached within 12h window)")
                    return@launch
                }

                Log.d(TAG, "Starting one-shot cloud sync for user UID: $uid (force=$force)")

                // 1. Ensure/Update users/{uid} doc (single read also hydrates ProfileSyncManager!)
                val userDocRef = db.collection("users").document(uid)
                com.example.data.notification.NotificationHelper.initializeFcm(context)
                val currentTheme = AppThemeConfig.characterThemeState.value
                val currentName = ProfileSyncManager.displayName.value
                val currentBio = ProfileSyncManager.bioStatus.value
                val currentColor = ProfileSyncManager.avatarColor.value

                val userMeta = hashMapOf<String, Any>(
                    "displayName" to currentName,
                    "bioStatus" to currentBio,
                    "avatarThemeColor" to currentColor,
                    "activeTheme" to currentTheme,
                    "lastLoginAt" to now,
                    "updatedAt" to now
                )
                if (!email.isNullOrBlank()) {
                    userMeta["email"] = email
                }

                // Check if user already exists
                val userSnapshot = userDocRef.get().await()
                if (!userSnapshot.exists()) {
                    userMeta["createdAt"] = now
                    userDocRef.set(userMeta, SetOptions.merge()).await()
                } else {
                    // Hydrate ProfileSyncManager locally from this single read (zero duplicate users/{uid} read)
                    ProfileSyncManager.applyRemoteProfile(
                        context = context,
                        name = userSnapshot.getString("displayName"),
                        bio = userSnapshot.getString("bioStatus"),
                        color = userSnapshot.getString("avatarThemeColor")
                    )

                    // Pull remote user preferences if available
                    val remoteTheme = userSnapshot.getString("activeTheme")
                    if (!remoteTheme.isNullOrBlank() && remoteTheme != currentTheme) {
                        launch(Dispatchers.Main) {
                            AppThemeConfig.updateTheme(context, remoteTheme)
                        }
                    }
                    // Only write users/{uid} metadata if fields changed or >12h since last login stamp
                    val lastLogin = userSnapshot.getLong("lastLoginAt") ?: 0L
                    val metaChanged = (userSnapshot.getString("displayName") != currentName) ||
                        (userSnapshot.getString("bioStatus") != currentBio) ||
                        (userSnapshot.getString("avatarThemeColor") != currentColor)
                    if (metaChanged || (now - lastLogin >= USER_LOGIN_STAMP_THROTTLE_MS)) {
                        userDocRef.set(userMeta, SetOptions.merge()).await()
                    }
                }

                // 2. Two-way Watchlist Sync (one-shot, no live listener)
                syncWatchlistTwoWay(context, uid)

                // 3. Two-way Continue Watching Sync (one-shot, no live listener)
                syncContinueWatchingTwoWay(context, uid)

                syncPrefs.edit()
                    .putLong(KEY_LAST_SESSION_SYNC_MS, now)
                    .putString(KEY_LAST_SESSION_SYNC_UID, uid)
                    .apply()

            } catch (e: Exception) {
                Log.e(TAG, "Error in startUserSessionSync: ${e.message}", e)
            }
        }
    }

    private fun normalizeWatchlistType(id: Int, rawType: String?): String {
        val t = rawType?.trim()?.lowercase() ?: ""
        return when {
            t == "anime" || t in listOf("releasing", "finished", "not_yet_released", "cancelled", "hiatus") -> "anime"
            t == "movie" -> "movie"
            t == "tv" || t == "series" -> "tv"
            com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(id) -> {
                val resolved = com.example.data.moviebox.MovieBoxCatalogBridge.resolve(id)
                when {
                    resolved != null && resolved.isSeries -> "tv"
                    resolved != null && !resolved.isSeries -> "movie"
                    else -> "tv"
                }
            }
            id >= 10_000_000 -> "movie"
            else -> "tv"
        }
    }

    /**
     * Syncs watchlist between local Room DB and `users/{uid}/watchlist` in Firestore.
     */
    private suspend fun syncWatchlistTwoWay(context: Context, uid: String) {
        val db = firestore ?: return
        val animeDao = AnimeDatabase.getDatabase(context).animeDao()

        try {
            val watchlistCol = db.collection("users").document(uid).collection("watchlist")
            val remoteDocs = watchlistCol.get().await()

            val remoteMap = remoteDocs.documents.associateBy { it.id }

            // 1. Merge Local items -> Firestore (if not present or type/status/progress differs)
            val localItems = animeDao.getAllWatchlistOnce()
            val localMap = localItems.associateBy { it.id }
            var batch = db.batch()
            var batchOps = 0
            for (local in localItems) {
                val canonicalType = normalizeWatchlistType(local.id, local.type)
                if (local.type != canonicalType) {
                    animeDao.addToWatchlist(local.copy(type = canonicalType))
                }
                val doc = watchlistCol.document(local.id.toString())
                val remoteItem = remoteMap[local.id.toString()]
                val remoteType = remoteItem?.getString("type")
                val remoteStatus = remoteItem?.getString("status")
                val remoteProgress = remoteItem?.getLong("episodeProgress")?.toInt()
                val shouldPushLocal = remoteItem == null ||
                    remoteType != canonicalType ||
                    (local.episodeProgress > (remoteProgress ?: 0)) ||
                    (remoteStatus != local.status && local.addedAt >= (remoteItem.getLong("addedAt") ?: 0L))
                if (shouldPushLocal) {
                    val data = hashMapOf(
                        "id" to local.id,
                        "title" to local.title,
                        "coverImage" to local.coverImage,
                        "bannerImage" to local.bannerImage,
                        "type" to canonicalType,
                        "status" to local.status,
                        "episodeProgress" to maxOf(local.episodeProgress, remoteProgress ?: 0),
                        "totalEpisodes" to local.totalEpisodes,
                        "score" to local.score,
                        "addedAt" to local.addedAt
                    )
                    batch.set(doc, data, SetOptions.merge())
                    batchOps++
                    if (batchOps >= 450) {
                        batch.commit().await()
                        batch = db.batch()
                        batchOps = 0
                    }
                }
            }

            // 2. Merge Remote items -> Local Room DB (without clobbering newer local progress)
            for (doc in remoteDocs.documents) {
                val id = doc.getLong("id")?.toInt() ?: doc.id.toIntOrNull() ?: continue
                val title = doc.getString("title") ?: ""
                val cover = doc.getString("coverImage") ?: ""
                val banner = doc.getString("bannerImage")
                val rawType = doc.getString("type")
                val canonicalType = normalizeWatchlistType(id, rawType)
                val remoteStatus = doc.getString("status") ?: "PLAN_TO_WATCH"
                val remoteProgress = doc.getLong("episodeProgress")?.toInt() ?: 0
                val totalEpisodes = doc.getLong("totalEpisodes")?.toInt()
                val score = doc.getDouble("score") ?: 0.0
                val remoteAddedAt = doc.getLong("addedAt") ?: System.currentTimeMillis()

                val localExisting = localMap[id]
                val finalType = if (localExisting?.type?.equals("anime", ignoreCase = true) == true) {
                    "anime"
                } else {
                    canonicalType
                }
                val finalProgress = maxOf(localExisting?.episodeProgress ?: 0, remoteProgress)
                val finalStatus = if (localExisting != null && localExisting.addedAt > remoteAddedAt) {
                    localExisting.status
                } else {
                    remoteStatus
                }

                val entity = AnimeEntity(
                    id = id,
                    title = title,
                    coverImage = cover,
                    bannerImage = banner,
                    type = finalType,
                    status = finalStatus,
                    episodeProgress = finalProgress,
                    totalEpisodes = totalEpisodes ?: localExisting?.totalEpisodes,
                    score = score,
                    addedAt = maxOf(localExisting?.addedAt ?: 0L, remoteAddedAt)
                )
                animeDao.addToWatchlist(entity)
                if (rawType != finalType) {
                    batch.set(watchlistCol.document(id.toString()), mapOf("type" to finalType), SetOptions.merge())
                    batchOps++
                    if (batchOps >= 450) {
                        batch.commit().await()
                        batch = db.batch()
                        batchOps = 0
                    }
                }
            }
            if (batchOps > 0) {
                batch.commit().await()
            }

            // 3. Attach Real-time Snapshot Listener for live changes from other devices
            // Live addSnapshotListener intentionally skipped for 30k DAU Firestore Spark free-tier scaling.
            // Two-way one-shot sync runs on login and every 12h on startup.

        } catch (e: Exception) {
            Log.e(TAG, "Error during watchlist two-way sync: ${e.message}")
        }
    }

    private fun setupWatchlistRealtimeListener(context: Context, uid: String) {
        val db = firestore ?: return
        watchlistListener?.remove()

        try {
            val animeDao = AnimeDatabase.getDatabase(context).animeDao()
            watchlistListener = db.collection("users").document(uid).collection("watchlist")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        Log.w(TAG, "Watchlist snapshot listen error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshots == null) return@addSnapshotListener

                    syncScope.launch {
                        try {
                            for (docChange in snapshots.documentChanges) {
                                val doc = docChange.document
                                val id = doc.getLong("id")?.toInt() ?: doc.id.toIntOrNull() ?: continue

                                when (docChange.type) {
                                    com.google.firebase.firestore.DocumentChange.Type.ADDED,
                                    com.google.firebase.firestore.DocumentChange.Type.MODIFIED -> {
                                        val canonicalType = normalizeWatchlistType(id, doc.getString("type"))
                                        val entity = AnimeEntity(
                                            id = id,
                                            title = doc.getString("title") ?: "",
                                            coverImage = doc.getString("coverImage") ?: "",
                                            bannerImage = doc.getString("bannerImage"),
                                            type = canonicalType,
                                            status = doc.getString("status") ?: "PLAN_TO_WATCH",
                                            episodeProgress = doc.getLong("episodeProgress")?.toInt() ?: 0,
                                            totalEpisodes = doc.getLong("totalEpisodes")?.toInt(),
                                            score = doc.getDouble("score") ?: 0.0,
                                            addedAt = doc.getLong("addedAt") ?: System.currentTimeMillis()
                                        )
                                        animeDao.addToWatchlist(entity)
                                    }
                                    com.google.firebase.firestore.DocumentChange.Type.REMOVED -> {
                                        animeDao.deleteById(id)
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error applying remote watchlist changes: ${e.message}")
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach watchlist listener: ${e.message}")
        }
    }

    /**
     * Syncs continue watching between local Room DB and `users/{uid}/continue_watching` in Firestore.
     */
    private suspend fun syncContinueWatchingTwoWay(context: Context, uid: String) {
        val db = firestore ?: return
        val animeDao = AnimeDatabase.getDatabase(context).animeDao()

        try {
            val cwCol = db.collection("users").document(uid).collection("continue_watching")
            val remoteDocs = cwCol.get().await()

            val remoteMap = remoteDocs.documents.associateBy { it.id }

            // 1. Merge Local items -> Firestore (last-write-wins so offline progress is never reverted!)
            val localItems = animeDao.getAllContinueWatchingOnce()
            val localMap = localItems.associateBy { it.animeId }
            var batch = db.batch()
            var batchOps = 0
            for (local in localItems) {
                val remoteItem = remoteMap[local.animeId.toString()]
                val remoteLastWatchedAt = remoteItem?.getLong("lastWatchedAt") ?: 0L
                val isLocalNewer = remoteItem == null || local.lastWatchedAt > remoteLastWatchedAt
                if (isLocalNewer) {
                    val data = hashMapOf(
                        "animeId" to local.animeId,
                        "title" to local.title,
                        "coverImage" to local.coverImage,
                        "bannerImage" to local.bannerImage,
                        "episodeNumber" to local.episodeNumber,
                        "episodeTitle" to local.episodeTitle,
                        "progressSeconds" to local.progressSeconds,
                        "totalSeconds" to local.totalSeconds,
                        "isAnime" to local.isAnime,
                        "lastWatchedAt" to local.lastWatchedAt,
                        "playerType" to local.playerType
                    )
                    batch.set(cwCol.document(local.animeId.toString()), data, SetOptions.merge())
                    batchOps++
                    if (batchOps >= 450) {
                        batch.commit().await()
                        batch = db.batch()
                        batchOps = 0
                    }
                }
            }
            if (batchOps > 0) {
                batch.commit().await()
            }

            // 2. Merge Remote items -> Local Room DB (only if remote is newer or missing locally)
            for (doc in remoteDocs.documents) {
                val animeId = doc.getLong("animeId")?.toInt() ?: doc.id.toIntOrNull() ?: continue
                val remoteLastWatchedAt = doc.getLong("lastWatchedAt") ?: 0L
                val localExisting = localMap[animeId]
                if (localExisting != null && localExisting.lastWatchedAt > remoteLastWatchedAt) {
                    continue
                }
                val entity = ContinueWatchingEntity(
                    animeId = animeId,
                    title = doc.getString("title") ?: "",
                    coverImage = doc.getString("coverImage") ?: "",
                    bannerImage = doc.getString("bannerImage"),
                    episodeNumber = doc.getLong("episodeNumber")?.toInt() ?: 1,
                    episodeTitle = doc.getString("episodeTitle") ?: "",
                    progressSeconds = doc.getLong("progressSeconds")?.toInt() ?: 0,
                    totalSeconds = doc.getLong("totalSeconds")?.toInt() ?: 0,
                    isAnime = doc.getBoolean("isAnime") ?: false,
                    lastWatchedAt = if (remoteLastWatchedAt > 0L) remoteLastWatchedAt else System.currentTimeMillis(),
                    playerType = doc.getString("playerType") ?: ""
                )
                animeDao.saveContinueWatching(entity)
            }

            // 3. Attach Real-time Snapshot Listener
            // Live addSnapshotListener intentionally skipped for 30k DAU Firestore Spark free-tier scaling.
            // Two-way one-shot sync runs on login and every 12h on startup.

        } catch (e: Exception) {
            Log.e(TAG, "Error during continue watching two-way sync: ${e.message}")
        }
    }

    private fun setupContinueWatchingRealtimeListener(context: Context, uid: String) {
        val db = firestore ?: return
        continueWatchingListener?.remove()

        try {
            val animeDao = AnimeDatabase.getDatabase(context).animeDao()
            continueWatchingListener = db.collection("users").document(uid).collection("continue_watching")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        Log.w(TAG, "Continue watching snapshot listen error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshots == null) return@addSnapshotListener

                    syncScope.launch {
                        try {
                            for (docChange in snapshots.documentChanges) {
                                val doc = docChange.document
                                val animeId = doc.getLong("animeId")?.toInt() ?: doc.id.toIntOrNull() ?: continue

                                when (docChange.type) {
                                    com.google.firebase.firestore.DocumentChange.Type.ADDED,
                                    com.google.firebase.firestore.DocumentChange.Type.MODIFIED -> {
                                        val entity = ContinueWatchingEntity(
                                            animeId = animeId,
                                            title = doc.getString("title") ?: "",
                                            coverImage = doc.getString("coverImage") ?: "",
                                            bannerImage = doc.getString("bannerImage"),
                                            episodeNumber = doc.getLong("episodeNumber")?.toInt() ?: 1,
                                            episodeTitle = doc.getString("episodeTitle") ?: "",
                                            progressSeconds = doc.getLong("progressSeconds")?.toInt() ?: 0,
                                            totalSeconds = doc.getLong("totalSeconds")?.toInt() ?: 0,
                                            isAnime = doc.getBoolean("isAnime") ?: false,
                                            lastWatchedAt = doc.getLong("lastWatchedAt") ?: System.currentTimeMillis(),
                                            playerType = doc.getString("playerType") ?: ""
                                        )
                                        animeDao.saveContinueWatching(entity)
                                    }
                                    com.google.firebase.firestore.DocumentChange.Type.REMOVED -> {
                                        animeDao.deleteContinueWatchingById(animeId)
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error applying remote continue watching changes: ${e.message}")
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach continue watching listener: ${e.message}")
        }
    }

    // Global app_config is managed centrally by RemoteConfigManager (6h cached one-shot read).

    // ==========================================
    // Outbound mutation methods (Local -> Cloud)
    // ==========================================

    fun onSaveWatchlist(entity: AnimeEntity) {
        val uid = ProfileSyncManager.currentUserUid.value ?: return
        val db = firestore ?: return

        syncScope.launch {
            try {
                val canonicalType = normalizeWatchlistType(entity.id, entity.type)
                val data = hashMapOf(
                    "id" to entity.id,
                    "title" to entity.title,
                    "coverImage" to entity.coverImage,
                    "bannerImage" to entity.bannerImage,
                    "type" to canonicalType,
                    "status" to entity.status,
                    "episodeProgress" to entity.episodeProgress,
                    "totalEpisodes" to entity.totalEpisodes,
                    "score" to entity.score,
                    "addedAt" to entity.addedAt
                )
                db.collection("users").document(uid)
                    .collection("watchlist").document(entity.id.toString())
                    .set(data, SetOptions.merge())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write watch item to Firestore: ${e.message}")
            }
        }
    }

    fun onDeleteWatchlist(id: Int) {
        val uid = ProfileSyncManager.currentUserUid.value ?: return
        val db = firestore ?: return

        syncScope.launch {
            try {
                db.collection("users").document(uid)
                    .collection("watchlist").document(id.toString())
                    .delete()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete watch item from Firestore: ${e.message}")
            }
        }
    }

    fun onClearWatchlist() {
        val uid = ProfileSyncManager.currentUserUid.value ?: return
        val db = firestore ?: return

        syncScope.launch {
            try {
                val col = db.collection("users").document(uid).collection("watchlist")
                val docs = col.get().await()
                val chunks = docs.documents.chunked(400)
                for (chunk in chunks) {
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear Firestore watchlist: ${e.message}")
            }
        }
    }

    fun onSaveContinueWatching(entity: ContinueWatchingEntity) {
        val uid = ProfileSyncManager.currentUserUid.value ?: return
        val db = firestore ?: return

        val now = System.currentTimeMillis()
        val prev = lastContinueWatchingCloudWrite[entity.animeId]
        val isNearCompletion = entity.totalSeconds > 0 &&
            (entity.progressSeconds.toFloat() / entity.totalSeconds.toFloat()) >= 0.90f
        val shouldWriteCompletionOnce = isNearCompletion &&
            lastCompletedCloudEpisode[entity.animeId] != entity.episodeNumber
        val shouldWriteCloud = prev == null ||
            prev.first != entity.episodeNumber ||
            shouldWriteCompletionOnce ||
            (now - prev.second >= CONTINUE_WATCHING_CLOUD_THROTTLE_MS)

        if (!shouldWriteCloud) return
        lastContinueWatchingCloudWrite[entity.animeId] = entity.episodeNumber to now
        if (shouldWriteCompletionOnce) {
            lastCompletedCloudEpisode[entity.animeId] = entity.episodeNumber
        }

        syncScope.launch {
            try {
                val data = hashMapOf(
                    "animeId" to entity.animeId,
                    "title" to entity.title,
                    "coverImage" to entity.coverImage,
                    "bannerImage" to entity.bannerImage,
                    "episodeNumber" to entity.episodeNumber,
                    "episodeTitle" to entity.episodeTitle,
                    "progressSeconds" to entity.progressSeconds,
                    "totalSeconds" to entity.totalSeconds,
                    "isAnime" to entity.isAnime,
                    "lastWatchedAt" to entity.lastWatchedAt,
                    "playerType" to entity.playerType
                )
                db.collection("users").document(uid)
                    .collection("continue_watching").document(entity.animeId.toString())
                    .set(data, SetOptions.merge())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write continue watching to Firestore: ${e.message}")
            }
        }
    }

    fun onDeleteContinueWatching(animeId: Int) {
        val uid = ProfileSyncManager.currentUserUid.value ?: return
        val db = firestore ?: return

        syncScope.launch {
            try {
                db.collection("users").document(uid)
                    .collection("continue_watching").document(animeId.toString())
                    .delete()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete continue watching from Firestore: ${e.message}")
            }
        }
    }

    fun onClearContinueWatching() {
        val uid = ProfileSyncManager.currentUserUid.value ?: return
        val db = firestore ?: return

        syncScope.launch {
            try {
                val col = db.collection("users").document(uid).collection("continue_watching")
                val docs = col.get().await()
                val chunks = docs.documents.chunked(400)
                for (chunk in chunks) {
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear continue watching from Firestore: ${e.message}")
            }
        }
    }

    fun onUserThemeChanged(theme: String) {
        val uid = ProfileSyncManager.currentUserUid.value ?: return
        val db = firestore ?: return

        syncScope.launch {
            try {
                val data = hashMapOf<String, Any>(
                    "activeTheme" to theme,
                    "updatedAt" to System.currentTimeMillis()
                )
                db.collection("users").document(uid)
                    .set(data, SetOptions.merge())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to sync user theme to Firestore: ${e.message}")
            }
        }
    }

    fun onUserSignedOut(context: Context) {
        watchlistListener?.remove()
        continueWatchingListener?.remove()
        watchlistListener = null
        continueWatchingListener = null
        lastContinueWatchingCloudWrite.clear()
        lastCompletedCloudEpisode.clear()
        context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_LAST_SESSION_SYNC_MS)
            .remove(KEY_LAST_SESSION_SYNC_UID)
            .apply()
        syncScope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }

        syncScope.launch {
            try {
                val animeDao = AnimeDatabase.getDatabase(context).animeDao()
                animeDao.clearWatchlist()
                animeDao.clearContinueWatching()
            } catch (e: Exception) {
                Log.w(TAG, "Error cleaning local database on sign-out", e)
            }
        }
    }
}
