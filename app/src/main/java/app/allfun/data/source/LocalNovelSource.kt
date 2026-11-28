package app.allfun.data.source

import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.MediaDao
import app.allfun.data.model.SourceType

/** Local EPUB entries are stored in AllFun's private book directory. */
class LocalNovelSource(mediaDao: MediaDao, episodeDao: EpisodeDao) :
    DbBackedSource(mediaDao, episodeDao) {
    override val id = SourceIds.LOCAL_NOVEL
    override val name = "Imported books"
    override val type = SourceType.NOVEL
}
