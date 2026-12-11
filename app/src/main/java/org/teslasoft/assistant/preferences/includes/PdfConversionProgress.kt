package org.teslasoft.assistant.preferences.includes

/** One conversion job counts completed pages across all of its files. */
data class PdfConversionProgress(
    val pageCounts: List<Int>,
    val completedPages: List<Int> = pageCounts.map { 0 },
    val fileIndex: Int = 0
) {
    init {
        require(pageCounts.isNotEmpty() && pageCounts.all { it > 0 })
        require(completedPages.size == pageCounts.size)
        require(fileIndex in pageCounts.indices)
        require(completedPages.indices.all { completedPages[it] in 0..pageCounts[it] })
    }
    val singlePage: Boolean get() = pageCounts.size == 1 && pageCounts.single() == 1
    enum class Status { CONVERTING, PROCESSING, PROCESSING_FILE }
    val status: Status get() = when {
        singlePage -> Status.CONVERTING
        fileCount > 1 -> Status.PROCESSING_FILE
        else -> Status.PROCESSING
    }
    val fileNumber: Int get() = fileIndex + 1
    val fileCount: Int get() = pageCounts.size
    val percent: Int get() = (completedPages.sumOf { it.toLong() } * 100 / pageCounts.sumOf { it.toLong() }).toInt()

    fun update(index: Int, completed: Int, total: Int): PdfConversionProgress = copy(
        pageCounts = pageCounts.mapIndexed { i, old -> if (i == index) total else old },
        completedPages = completedPages.mapIndexed { i, old -> if (i == index) completed else old },
        fileIndex = index
    )
}
