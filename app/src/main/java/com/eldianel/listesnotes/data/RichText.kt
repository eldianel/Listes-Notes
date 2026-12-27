package com.eldianel.listesnotes.data

/** Opérations sur la mise en forme, indépendantes d'Android. */
object RichText {

    fun isActive(spans: List<TextSpan>, start: Int, end: Int, kind: TextStyleKind): Boolean {
        if (start >= end) return false
        var pos = start
        for (s in normalize(spans).filter { it.kind == kind }) {
            if (s.start > pos) return false
            if (s.end > pos) pos = s.end
            if (pos >= end) return true
        }
        return false
    }

    /** Applique le style à toute la sélection, ou le retire si elle l'a déjà partout. */
    fun toggle(spans: List<TextSpan>, start: Int, end: Int, kind: TextStyleKind): List<TextSpan> {
        if (start >= end) return spans
        val cleared = clear(spans, start, end, kind)
        return normalize(
            if (isActive(spans, start, end, kind)) cleared else cleared + TextSpan(start, end, kind)
        )
    }

    /** Couleur de la sélection ; `null` rend la couleur normale. */
    fun setColor(spans: List<TextSpan>, start: Int, end: Int, color: Int?): List<TextSpan> {
        if (start >= end) return spans
        val cleared = clear(spans, start, end, TextStyleKind.COLOR)
        return normalize(
            if (color == null) cleared else cleared + TextSpan(start, end, TextStyleKind.COLOR, color)
        )
    }

    /** Fusionne les morceaux voisins identiques et retire les morceaux vides. */
    fun normalize(spans: List<TextSpan>): List<TextSpan> =
        spans.filter { it.start < it.end }
            .groupBy { it.kind to it.color }
            .flatMap { (_, group) ->
                val out = mutableListOf<TextSpan>()
                for (s in group.sortedBy { it.start }) {
                    val last = out.lastOrNull()
                    if (last != null && s.start <= last.end) {
                        out[out.size - 1] = last.copy(end = maxOf(last.end, s.end))
                    } else out += s
                }
                out
            }
            .sortedWith(compareBy({ it.start }, { it.end }, { it.kind }))

    private fun clear(spans: List<TextSpan>, start: Int, end: Int, kind: TextStyleKind) =
        spans.flatMap { s ->
            if (s.kind != kind || s.end <= start || s.start >= end) listOf(s)
            else listOf(s.copy(end = start), s.copy(start = end)).filter { it.start < it.end }
        }
}
