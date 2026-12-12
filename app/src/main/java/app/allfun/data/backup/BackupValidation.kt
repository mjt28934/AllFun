package app.allfun.data.backup

import app.allfun.data.db.CollectionEntity
import app.allfun.data.db.CollectionMediaEntity
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.MediaEntity
import app.allfun.data.db.ProgressEntity
import app.allfun.data.db.ReadingMarkEntity
import app.allfun.data.model.MediaKind
import app.allfun.data.settings.RepositoryConfig
import app.allfun.data.settings.RepositoryKind
import java.net.URI

/**
 * Everything a restore will write, already validated and de-duplicated. Building this
 * before touching the database is what makes the import atomic: malformed rows are
 * counted as [skipped], never partially written.
 */
data class ValidatedBackup(
    val media: List<MediaEntity> = emptyList(),
    val episodes: List<EpisodeEntity> = emptyList(),
    val progress: List<ProgressEntity> = emptyList(),
    val marks: List<ReadingMarkEntity> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val memberships: List<CollectionMediaEntity> = emptyList(),
    val repositories: List<RepositoryConfig> = emptyList(),
    val skipped: Int = 0
)

/**
 * Pure validation for [BackupFile]. It receives the ids already on the device so a
 * partial backup can still restore progress and marks for titles the user already has,
 * instead of silently dropping them as orphans.
 */
object BackupValidation {

    fun validate(
        file: BackupFile,
        existingMediaIds: Set<String> = emptySet(),
        existingEpisodeKeys: Set<String> = emptySet()
    ): ValidatedBackup {
        var skipped = 0

        // Later rows win on duplicate ids; a duplicate is a conflict, not a crash.
        val media = LinkedHashMap<String, MediaEntity>()
        file.media.forEach { item ->
            val kind = MediaKind.entries.firstOrNull { it.name == item.kind }
            if (kind == null || item.id.isBlank() || item.title.isBlank()) {
                skipped++
            } else {
                media[item.id] = item.toEntity(kind)
            }
        }
        val knownMedia = existingMediaIds + media.keys

        val episodes = LinkedHashMap<String, EpisodeEntity>()
        file.episodes.forEach { item ->
            if (item.mediaId.isBlank() || item.id.isBlank() || item.mediaId !in knownMedia) {
                skipped++
            } else {
                episodes[episodeKey(item.mediaId, item.id)] = item.toEntity()
            }
        }
        val knownEpisodes = existingEpisodeKeys + episodes.keys

        val progress = LinkedHashMap<String, ProgressEntity>()
        file.progress.forEach { item ->
            if (item.mediaId.isBlank() || item.episodeId.isBlank() ||
                item.mediaId !in knownMedia ||
                episodeKey(item.mediaId, item.episodeId) !in knownEpisodes
            ) {
                skipped++
            } else {
                progress[item.mediaId] = item.toEntity()
            }
        }

        val marks = LinkedHashMap<String, ReadingMarkEntity>()
        file.readingMarks.forEach { item ->
            if (item.id.isBlank() || item.mediaId.isBlank() || item.episodeId.isBlank() ||
                item.mediaId !in knownMedia ||
                episodeKey(item.mediaId, item.episodeId) !in knownEpisodes
            ) {
                skipped++
            } else {
                marks[item.id] = item.toEntity()
            }
        }

        val collections = LinkedHashMap<String, CollectionEntity>()
        file.collections.forEach { item ->
            if (item.id.isBlank() || item.name.isBlank()) {
                skipped++
            } else {
                collections[item.id] = item.toEntity()
            }
        }

        val memberships = LinkedHashMap<String, CollectionMediaEntity>()
        file.collectionMedia.forEach { item ->
            if (item.collectionId !in collections || item.mediaId !in knownMedia) {
                skipped++
            } else {
                memberships[item.collectionId + "\u0000" + item.mediaId] = item.toEntity()
            }
        }

        val repositories = repositories(file.settings?.repositories.orEmpty())

        return ValidatedBackup(
            media = media.values.toList(),
            episodes = episodes.values.toList(),
            progress = progress.values.toList(),
            marks = marks.values.toList(),
            collections = collections.values.toList(),
            memberships = memberships.values.toList(),
            repositories = repositories,
            skipped = skipped
        )
    }

    /** Accepts only well-formed http(s) URLs and drops duplicate kind+URL pairs. */
    fun repositories(rows: List<BackupRepository>): List<RepositoryConfig> {
        val result = LinkedHashMap<String, RepositoryConfig>()
        rows.forEach { repo ->
            val kind = RepositoryKind.entries.firstOrNull { it.name == repo.kind } ?: return@forEach
            val url = repo.url.trim().trimEnd('/')
            if (!isWebUrl(url)) return@forEach
            result[kind.name + "\u0000" + url.lowercase()] = RepositoryConfig(kind, url)
        }
        return result.values.toList()
    }

    private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "::1", "10.0.2.2")

    fun isWebUrl(value: String): Boolean {
        if (value.isBlank()) return false
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        if (host.isNullOrBlank() || uri.userInfo != null) return false
        return when (scheme) {
            "https" -> true
            "http" -> host in LOCAL_HOSTS
            else -> false
        }
    }

    private fun episodeKey(mediaId: String, episodeId: String) = mediaId + "\u0000" + episodeId

    private fun BackupMedia.toEntity(kind: MediaKind) = MediaEntity(
        id = id,
        kind = kind,
        sourceId = sourceId,
        sourceKey = sourceKey,
        title = title,
        author = author,
        description = description,
        coverUrl = coverUrl,
        status = status,
        year = year,
        genres = genres,
        totalUnits = totalUnits,
        unitLabel = unitLabel,
        inLibrary = inLibrary,
        favorite = favorite,
        addedAt = addedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
        updatedAt = updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
        lastOpenedAt = lastOpenedAt,
        memo = memo,
        artist = artist,
        backdropUrl = backdropUrl,
        cast = cast,
        newChapterCount = newChapterCount,
        lastCheckedAt = lastCheckedAt
    )

    private fun BackupEpisode.toEntity() = EpisodeEntity(
        mediaId = mediaId,
        id = id,
        orderIndex = orderIndex,
        title = title,
        season = season,
        number = number,
        url = url,
        payload = payload,
        durationMs = durationMs,
        pageCount = pageCount,
        sourceUnitId = sourceUnitId,
        memo = memo,
        read = read
    )

    private fun BackupProgress.toEntity() = ProgressEntity(
        mediaId = mediaId,
        episodeId = episodeId,
        position = position.coerceAtLeast(0L),
        total = total.coerceAtLeast(0L),
        updatedAt = updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
    )

    private fun BackupReadingMark.toEntity() = ReadingMarkEntity(
        id = id,
        mediaId = mediaId,
        episodeId = episodeId,
        position = position.coerceIn(0, 1000),
        quote = quote,
        note = note,
        createdAt = createdAt.takeIf { it > 0L } ?: System.currentTimeMillis()
    )

    private fun BackupCollection.toEntity() = CollectionEntity(
        id = id,
        name = name.trim(),
        createdAt = createdAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
        updatedAt = updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
    )

    private fun BackupCollectionMedia.toEntity() = CollectionMediaEntity(
        collectionId, mediaId, addedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
    )
}
