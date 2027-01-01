package app.inkdark.reader.engines.text

/** One line of a line-based diff between two texts. */
data class DiffLine(val kind: Kind, val text: String, val leftNo: Int?, val rightNo: Int?) {
    enum class Kind { SAME, ADD, REMOVE }
}

/**
 * Bounded line diff for the compare view.
 *
 * Inputs are normalized to LF, split into lines, and any single trailing empty line is
 * dropped so a final newline difference does not show up as a change. Both sides are first
 * trimmed of their common prefix/suffix. What remains is diffed with a linear-space LCS
 * (Hirschberg) when both sides are at most [LCS_LIMIT] lines; larger inputs fall back to a
 * common-prefix/suffix plus replace-block strategy so the UI can never hang.
 */
object TextDiff {

    /** Above this many lines per side, skip quadratic-time LCS entirely. */
    private const val LCS_LIMIT = 4000

    fun lines(left: String, right: String, maxLines: Int = 20000): List<DiffLine> {
        val leftLines = normalize(left)
        val rightLines = normalize(right)
        val cap = maxLines.coerceAtLeast(1)
        val a = if (leftLines.size > cap) leftLines.subList(0, cap) else leftLines
        val b = if (rightLines.size > cap) rightLines.subList(0, cap) else rightLines
        val leftCut = leftLines.size > cap
        val rightCut = rightLines.size > cap

        val out = ArrayList<DiffLine>()
        // Common prefix.
        var prefix = 0
        val prefixMax = minOf(a.size, b.size)
        while (prefix < prefixMax && a[prefix] == b[prefix]) prefix++
        for (i in 0 until prefix) out.add(DiffLine(DiffLine.Kind.SAME, a[i], i + 1, i + 1))

        // Common suffix (not overlapping the prefix).
        var suffix = 0
        while (suffix < minOf(a.size, b.size) - prefix &&
            a[a.size - 1 - suffix] == b[b.size - 1 - suffix]
        ) suffix++

        val midA = a.subList(prefix, a.size - suffix)
        val midB = b.subList(prefix, b.size - suffix)

        if (midA.size <= LCS_LIMIT && midB.size <= LCS_LIMIT) {
            lcsDiff(midA, midB, out, prefix)
        } else {
            // Replace block: everything removed, then everything added.
            for (i in midA.indices) out.add(DiffLine(DiffLine.Kind.REMOVE, midA[i], prefix + i + 1, null))
            for (j in midB.indices) out.add(DiffLine(DiffLine.Kind.ADD, midB[j], null, prefix + j + 1))
        }

        for (k in 0 until suffix) {
            val la = a.size - suffix + k
            val rb = b.size - suffix + k
            out.add(DiffLine(DiffLine.Kind.SAME, a[la], la + 1, rb + 1))
        }

        // When either side was cut, say so explicitly: without this, two large files that
        // share their first [maxLines] lines but differ later would diff as "No changes".
        if (leftCut || rightCut) {
            val note = buildString {
                append("… comparison limited to the first $cap lines")
                if (leftCut) append(" (left: ${leftLines.size - cap} more lines not compared)")
                if (rightCut) append(" (right: ${rightLines.size - cap} more lines not compared)")
            }
            out.add(DiffLine(DiffLine.Kind.REMOVE, note, null, null))
        }
        return out
    }

    /**
     * Human-readable change summary, e.g. "+3 -2 ~1" where ~ counts lines that were replaced
     * (a removed line paired with an added line in the same changed region). Returns
     * "No changes" when the texts are identical.
     */
    fun summary(result: List<DiffLine>): String {
        var adds = 0
        var removes = 0
        var replaces = 0
        var regionAdds = 0
        var regionRemoves = 0
        fun flushRegion() {
            val paired = minOf(regionAdds, regionRemoves)
            replaces += paired
            adds += regionAdds - paired
            removes += regionRemoves - paired
            regionAdds = 0
            regionRemoves = 0
        }
        for (line in result) {
            when (line.kind) {
                DiffLine.Kind.SAME -> flushRegion()
                DiffLine.Kind.ADD -> regionAdds++
                DiffLine.Kind.REMOVE -> regionRemoves++
            }
        }
        flushRegion()
        if (adds == 0 && removes == 0 && replaces == 0) return "No changes"
        val parts = ArrayList<String>(3)
        if (replaces > 0) parts.add("~$replaces")
        if (adds > 0) parts.add("+$adds")
        if (removes > 0) parts.add("-$removes")
        return parts.joinToString(" ")
    }

    /** CRLF/CR to LF, split, drop one trailing empty line. */
    private fun normalize(text: String): List<String> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalized.split('\n')
        if (lines.size > 1 && lines[lines.size - 1].isEmpty()) {
            return lines.subList(0, lines.size - 1)
        }
        return lines
    }

    /**
     * Hirschberg linear-space LCS: emits SAME/REMOVE/ADD lines for [a] vs [b], appending to
     * [out]. Line numbers are 1-based within the original inputs; [offset] is the number of
     * lines already emitted for [a] (equivalently for [b], the mid slices start at the same
     * index in both originals).
     */
    private fun lcsDiff(a: List<String>, b: List<String>, out: MutableList<DiffLine>, offset: Int) {
        if (a.isEmpty() && b.isEmpty()) return
        if (a.isEmpty()) {
            for (j in b.indices) out.add(DiffLine(DiffLine.Kind.ADD, b[j], null, offset + j + 1))
            return
        }
        if (b.isEmpty()) {
            for (i in a.indices) out.add(DiffLine(DiffLine.Kind.REMOVE, a[i], offset + i + 1, null))
            return
        }
        if (a.size == 1) {
            // LCS of one line against b is a single SAME at its first occurrence, if any.
            val idx = b.indexOf(a[0])
            if (idx >= 0) {
                for (j in 0 until idx) out.add(DiffLine(DiffLine.Kind.ADD, b[j], null, offset + j + 1))
                out.add(DiffLine(DiffLine.Kind.SAME, a[0], offset + 1, offset + idx + 1))
                for (j in idx + 1 until b.size) out.add(DiffLine(DiffLine.Kind.ADD, b[j], null, offset + j + 1))
            } else {
                // Removals first, then additions: the conventional diff display order.
                out.add(DiffLine(DiffLine.Kind.REMOVE, a[0], offset + 1, null))
                for (j in b.indices) out.add(DiffLine(DiffLine.Kind.ADD, b[j], null, offset + j + 1))
            }
            return
        }
        if (b.size == 1) {
            val idx = a.indexOf(b[0])
            if (idx >= 0) {
                for (i in 0 until idx) out.add(DiffLine(DiffLine.Kind.REMOVE, a[i], offset + i + 1, null))
                out.add(DiffLine(DiffLine.Kind.SAME, b[0], offset + idx + 1, offset + 1))
                for (i in idx + 1 until a.size) out.add(DiffLine(DiffLine.Kind.REMOVE, a[i], offset + i + 1, null))
            } else {
                for (i in a.indices) out.add(DiffLine(DiffLine.Kind.REMOVE, a[i], offset + i + 1, null))
                out.add(DiffLine(DiffLine.Kind.ADD, b[0], null, offset + 1))
            }
            return
        }
        // Split a in half; rowBottomRev[k] = LCS(rightA, last k lines of b).
        val half = a.size / 2
        val leftA = a.subList(0, half)
        val rightA = a.subList(half, a.size)
        val rowTop = lcsLengths(leftA, b)
        val rowBottomRev = lcsLengths(rightA.reversed(), b.reversed())
        var bestJ = 0
        var bestSum = -1
        for (j in 0..b.size) {
            val sum = rowTop[j] + rowBottomRev[b.size - j]
            if (sum > bestSum) {
                bestSum = sum
                bestJ = j
            }
        }
        // Each level halves [a], so recursion depth stays around log2(LCS_LIMIT).
        lcsDiff(leftA, b.subList(0, bestJ), out, offset)
        lcsDiff(rightA, b.subList(bestJ, b.size), out, offset + half)
    }

    /** lengths[j] = LCS length of the full [a] against the prefix b[0..j). */
    private fun lcsLengths(a: List<String>, b: List<String>): IntArray {
        val prev = IntArray(b.size + 1)
        val curr = IntArray(b.size + 1)
        for (i in a.indices) {
            for (j in b.indices) {
                curr[j + 1] = if (a[i] == b[j]) prev[j] + 1 else maxOf(prev[j + 1], curr[j])
            }
            System.arraycopy(curr, 0, prev, 0, prev.size)
        }
        return prev
    }
}