package app.allfun.data.download

import app.allfun.data.db.DownloadEntity

/**
 * Where a batch of newly queued chapters goes in the queue order.
 *
 * The queue order is one global sequence, and the downloads screen draws a title's rows as
 * one block in the position of its first queued row. Appending every new chapter at the
 * global end broke that: queueing chapter 40 for a title sitting at the top of the queue put
 * its row above another title's rows on screen while it sat behind them in the queue, so the
 * order the user saw was not the order downloads started in.
 *
 * A chapter therefore joins the block its title already holds. [shiftAfter] is that block's
 * last slot and the rows below it move down by [shiftBy]; a title with nothing queued still
 * appends at the end, which is what makes a fresh title appear below the existing queue.
 */
internal data class QueueInsertion(
    /** The order of the last row above the new ones; the batch starts at this plus one. */
    val startAt: Long,
    /** The slot after which the rows below must move, or null when appending. */
    val shiftAfter: Long?,
    /** How far those rows move. */
    val shiftBy: Long
)

/**
 * Plans the slots for [count] new chapters of [mediaId].
 *
 * @param active the queue as it stands, which is what decides the title's block.
 * @param maxOrder the highest order in the whole table, used only when the title has nothing
 *   queued and the batch appends.
 */
internal fun queueInsertion(
    active: List<DownloadEntity>,
    mediaId: String,
    maxOrder: Long,
    count: Int
): QueueInsertion {
    val anchor = active.asSequence()
        .filter { it.mediaId == mediaId }
        .maxOfOrNull { it.queueOrder }
        ?: return QueueInsertion(startAt = maxOrder, shiftAfter = null, shiftBy = 0)
    return QueueInsertion(startAt = anchor, shiftAfter = anchor, shiftBy = count.toLong())
}
