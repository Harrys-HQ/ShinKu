package com.shinku.reader.ui.reader.model

import android.graphics.RectF

class InsertPage(
    val parent: ReaderPage,
    val panelIndex: Int = 0,
    val panelRect: RectF? = null,
    val panelCount: Int = 0,
) : ReaderPage(parent.index, parent.url, parent.imageUrl) {

    override var chapter: ReaderChapter = parent.chapter

    init {
        status = State.Ready
        stream = parent.stream
    }
}
