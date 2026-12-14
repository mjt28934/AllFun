package app.allfun.data.source

/**
 * Turns the two genre shapes a Tachiyomi/Komikku extension can produce into one list.
 *
 * Extensions built against extensions-lib 1.6 set `SManga.genres` (a list) and leave the
 * deprecated `genre` string null. Older extensions do the opposite: one string, usually
 * comma separated. Reading only one of them drops the tags for the other generation, so
 * both are read here, with the list winning when it has anything in it.
 */
object Genres {

    fun merge(genres: List<String>, legacy: String?): List<String> {
        val source = if (genres.any { it.isNotBlank() }) {
            genres
        } else {
            legacy?.split(',', ';').orEmpty()
        }
        return source
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }
}
