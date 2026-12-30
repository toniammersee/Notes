package de.toniammersee.notes.data

import android.graphics.pdf.PdfDocument
import de.toniammersee.notes.core.*
import de.toniammersee.notes.ink.PageRenderer
import java.io.OutputStream

/** PDF mit Vektorschrift; importierte PDF-Seiten liegen als Bild in Druckauflösung darunter. */
object PdfExport {
    fun write(repo: Repo, pages: List<Page>, out: OutputStream) {
        val doc = PdfDocument(); val r = PageRenderer(repo.files); val k = 595f / PAGE_W
        try {
            pages.forEachIndexed { i, p ->
                val pg = doc.startPage(PdfDocument.PageInfo.Builder(595, Math.round(p.h * k), i + 1).create())
                pg.canvas.scale(k, k); r.draw(pg.canvas, p, false, 1.8f); doc.finishPage(pg)
            }
            doc.writeTo(out)
        } finally { doc.close() }
    }
}
