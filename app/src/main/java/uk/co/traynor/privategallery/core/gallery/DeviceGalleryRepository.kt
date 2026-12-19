package uk.co.traynor.privategallery.core.gallery

import uk.co.traynor.privategallery.core.ui.MediaSort
import uk.co.traynor.privategallery.core.ui.MediaOrder
import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.withContext

enum class DeviceMediaKind { IMAGE, VIDEO }

data class DeviceMediaItem(
    val id: Long,
    val uri: Uri,
    val kind: DeviceMediaKind,
    val displayName: String,
    val mimeType: String,
    val takenAtMillis: Long,
    val durationMillis: Long,
    val addedAtMillis:Long=0,
    val sizeBytes:Long=-1,
)

data class DeviceAlbum(val id: String, val name: String)

/** Bucket IDs come from MediaStore metadata, never from interpolated UI text. */
internal object DeviceAlbumQuery {
    fun selection(albumId: String?): Pair<String, Array<String>> {
        val mediaType = MediaStore.Files.FileColumns.MEDIA_TYPE
        val base = "($mediaType=? OR $mediaType=?)"
        val args = arrayOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
        return if (albumId == null) base to args else
            "$base AND ${MediaStore.Images.Media.BUCKET_ID}=?" to (args + albumId)
    }
}

data class DeviceGalleryGrantState(val imagesGranted:Boolean,val videosGranted:Boolean,val selectedGranted:Boolean)

/** Pure permission policy; the Android permission names stay at the Activity boundary. */
object DeviceGalleryPolicy {
    fun canBrowse(imagesGranted: Boolean, videosGranted: Boolean, selectedGranted: Boolean): Boolean =
        imagesGranted || videosGranted || selectedGranted

    /** Selected-media contents may change even when Android reports identical grant bits. */
    fun needsNewPresentation(previous:DeviceGalleryGrantState?,current:DeviceGalleryGrantState,recheckSelected:Boolean):Boolean =
        previous!=current || (recheckSelected && current.selectedGranted && !(current.imagesGranted && current.videosGranted))
}

/** Reads metadata only. Grid bitmaps are separately requested at thumbnail size. */
class DeviceGalleryRepository(context: Context) {
    private val appContext = context.applicationContext

    private val thumbnails = object : android.util.LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val thumbnailEpoch = DeviceThumbnailEpoch()
    fun captureThumbnailEpoch(): Long = thumbnailEpoch.snapshot()
    fun isThumbnailEpochCurrent(epoch: Long): Boolean = thumbnailEpoch.current(epoch)
    fun clearThumbnailCache() { thumbnailEpoch.retire { thumbnails.evictAll() } }
    /** One Pager preserves refresh anchors. Observers invalidate its source, not the whole flow. */
    fun pagedItems(albumId: String? = null, sort:MediaSort=MediaSort.NEWEST): Flow<PagingData<DeviceMediaItem>> = flow {
        var activeSource: MediaStorePagingSource? = null
        try { emitAll(Pager(
        config = PagingConfig(pageSize = DeviceGalleryPagePolicy.PAGE_SIZE,
            initialLoadSize = DeviceGalleryPagePolicy.PAGE_SIZE,
            prefetchDistance = DeviceGalleryPagePolicy.PAGE_SIZE / 2,
            maxSize = DeviceGalleryPagePolicy.MAX_RESIDENT_ITEMS, enablePlaceholders = false),
        pagingSourceFactory = { MediaStorePagingSource(appContext.contentResolver, albumId, sort) { clearThumbnailCache() }.also { activeSource = it } },
    ).flow) } finally { activeSource?.invalidate() }
    }

    suspend fun albums(): List<DeviceAlbum> = withContext(Dispatchers.IO) {
        val (selection, args) = DeviceAlbumQuery.selection(null)
        val query = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
            putInt(ContentResolver.QUERY_ARG_LIMIT, 100_000)
        }
        appContext.contentResolver.query(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
            arrayOf(MediaStore.Images.Media.BUCKET_ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME), query, null)
            ?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
                val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                buildMap<String, DeviceAlbum> {
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(idIndex) ?: continue
                        putIfAbsent(id, DeviceAlbum(id, cursor.getString(nameIndex).orEmpty().ifBlank { "Other" }))
                    }
                }.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            }.orEmpty()
    }

    private class MediaStorePagingSource(
        private val contentResolver: ContentResolver,
        private val albumId: String?,
        private val sort:MediaSort,
        private val onChanged: () -> Unit,
    ) : PagingSource<Int, DeviceMediaItem>() {
        private val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean, uri: Uri?) { onChanged(); invalidate() }
        }
        init {
            contentResolver.registerContentObserver(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), true, observer)
            registerInvalidatedCallback { contentResolver.unregisterContentObserver(observer) }
        }
        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, DeviceMediaItem> = withContext(Dispatchers.IO) {
            runCatching {
                val page = params.key ?: 0
                val data = queryPage(page, params.loadSize)
                LoadResult.Page(
                    data = data,
                    prevKey = if (page == 0) null else page - 1,
                    nextKey = if (DeviceGalleryPagePolicy.hasNextPage(data.size)) page + 1 else null,
                )
            }.getOrElse { LoadResult.Error(it) }
        }

        override fun getRefreshKey(state: PagingState<Int, DeviceMediaItem>): Int? =
            state.anchorPosition?.let { anchor -> state.closestPageToPosition(anchor)?.let { it.prevKey?.plus(1) ?: it.nextKey?.minus(1) ?: 0 } }

        private fun queryPage(page: Int, requestedSize: Int): List<DeviceMediaItem> {
            val limit = requestedSize.coerceIn(1, DeviceGalleryPagePolicy.PAGE_SIZE)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.Video.VideoColumns.DURATION,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
        )
        val query = Bundle().apply {
            val (selection, args) = DeviceAlbumQuery.selection(albumId)
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, MediaOrder.sql(sort.order))
            putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
            putInt(ContentResolver.QUERY_ARG_OFFSET, DeviceGalleryPagePolicy.offsetForPage(page))
        }
        return contentResolver.query(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
            projection,
            query,
            null,
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val takenIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val addedIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val durationIndex = cursor.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.DURATION)
            val mediaTypeIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            buildList {
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIndex)
                    val kind = if (cursor.getInt(mediaTypeIndex) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) DeviceMediaKind.VIDEO else DeviceMediaKind.IMAGE
                    val uri = if (kind == DeviceMediaKind.VIDEO) {
                        Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id.toString())
                    } else {
                        Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id.toString())
                    }
                    add(DeviceMediaItem(
                        id = id,
                        uri = uri,
                        kind = kind,
                        displayName = cursor.getString(nameIndex).orEmpty(),
                        mimeType = cursor.getString(mimeIndex).orEmpty(),
                        takenAtMillis = cursor.getLong(takenIndex).takeIf { it > 0 } ?: cursor.getLong(addedIndex) * 1000,
                        durationMillis = cursor.getLong(durationIndex),
                        sizeBytes = if(cursor.isNull(sizeIndex)) -1 else cursor.getLong(sizeIndex),
                        addedAtMillis = MediaOrder.valid(cursor.getLong(addedIndex).coerceAtLeast(0)*1000),
                    ))
                }
            }
        }.orEmpty()
        }
    }

    /**
     * MediaStore permissions can narrow while the process remains alive. A cache hit is never a
     * replacement for current provider access, and a retired decode cannot refill the cache.
     */
    suspend fun thumbnail(item: DeviceMediaItem, size: Int, epoch: Long = captureThumbnailEpoch()): Bitmap? = withContext(Dispatchers.IO) {
        if(size !in 1..1024 || !thumbnailEpoch.current(epoch))return@withContext null
        val cacheKey = "${item.uri}:$size"
        val readable = runCatching {
            appContext.contentResolver.openFileDescriptor(item.uri,"r")?.use { true } ?: false
        }.getOrDefault(false)
        currentCoroutineContext().ensureActive()
        if(!readable) {
            thumbnailEpoch.ifCurrent(epoch) { thumbnails.remove(cacheKey) }
            return@withContext null
        }
        thumbnailEpoch.ifCurrent(epoch) { thumbnails.get(cacheKey) }?.let { return@withContext it }
        if(!thumbnailEpoch.current(epoch))return@withContext null
        var decoded:Bitmap?=null
        try {
            decoded = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appContext.contentResolver.loadThumbnail(item.uri, Size(size, size), null)
                } else {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    appContext.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val largest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                    var sample = 1
                    while (largest / (sample * 2) >= size) sample *= 2
                    appContext.contentResolver.openInputStream(item.uri)?.use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                }
            }.getOrNull()
            currentCoroutineContext().ensureActive()
            val owned=decoded ?: return@withContext null
            if(thumbnailEpoch.ifCurrent(epoch) { thumbnails.put(cacheKey,owned);true }==true) {
                decoded=null // cache and caller may now both own references
                owned
            } else null
        } finally { decoded?.recycle() }
    }
}
