package app.inkdark.reader.engines.docs

import java.math.BigDecimal
import java.nio.charset.Charset

/** Legacy binary Office extractors: DOC (Word 97-2003), XLS (BIFF8/BIFF5), PPT (text atoms). */
object LegacyOffice {

    // ---------------------------------------------------------------------------------------
    // DOC — Word 97-2003 piece table
    // ---------------------------------------------------------------------------------------

    fun extractDoc(bytes: ByteArray): ExtractedText {
        val cfb = CfbFile.openOrThrow(bytes)
        val wd = cfb.stream("WordDocument")
            ?: throw ExtractionException("This DOC file is missing its WordDocument stream — it may be damaged.")
        if (wd.size < 0x240) throw ExtractionException("This DOC file is too small to be a valid Word document.")
        val ident = ByteHelpers.u16le(wd, 0)
        if (ident != 0xA5EC) {
            throw ExtractionException("This doesn't look like a Word 97-2003 document.")
        }
        val flags = ByteHelpers.u16le(wd, 0x0A)
        if (flags and 0x0100 != 0) {
            throw ExtractionException("This Word document is encrypted, so its text can't be extracted on-device.")
        }
        val tableName = if (flags and 0x0200 != 0) "1Table" else "0Table"
        val table = cfb.stream(tableName) ?: cfb.stream(if (tableName == "1Table") "0Table" else "1Table")
            ?: throw ExtractionException("This DOC file is missing its table stream — it may be damaged.")

        val csw = ByteHelpers.u16le(wd, 32)
        if (csw > 64) throw ExtractionException("This DOC file has an invalid header.")
        val cslwOff = 34 + csw * 2
        if (cslwOff + 2 > wd.size) throw ExtractionException("This DOC file has an invalid header.")
        val cslw = ByteHelpers.u16le(wd, cslwOff)
        val cbRgFcLcbOff = cslwOff + 2 + cslw * 4
        if (cbRgFcLcbOff + 2 > wd.size) throw ExtractionException("This DOC file has an invalid header.")
        val cbRgFcLcb = ByteHelpers.u16le(wd, cbRgFcLcbOff)
        val rgStart = cbRgFcLcbOff + 2
        if (cbRgFcLcb <= 33 || rgStart + 34 * 8 > wd.size) {
            throw ExtractionException("This Word document is in an older format that InkDark couldn't read. Re-save it as DOCX.")
        }
        val fcClx = ByteHelpers.u32le(wd, rgStart + 33 * 8)
        val lcbClx = ByteHelpers.u32le(wd, rgStart + 33 * 8 + 4)
        if (fcClx < 0 || lcbClx <= 0 || fcClx.toLong() + lcbClx.toLong() > table.size) {
            throw ExtractionException("This Word document's text index couldn't be located — the file may be damaged.")
        }
        val clx = table.copyOfRange(fcClx, fcClx + lcbClx)
        var p = 0
        var plcStart = -1
        var plcLen = 0
        while (p + 5 <= clx.size) {
            when (clx[p].toInt() and 0xFF) {
                0x01 -> {
                    val cb = ByteHelpers.u16le(clx, p + 1)
                    p += 3 + cb
                }
                0x02 -> {
                    plcLen = ByteHelpers.u32le(clx, p + 1)
                    plcStart = p + 5
                    break
                }
                else -> break
            }
        }
        if (plcStart < 0 || plcLen < 4 || plcStart + plcLen > clx.size) {
            throw ExtractionException("This Word document's text index is damaged and couldn't be read.")
        }
        val n = (plcLen - 4) / 12
        if (n <= 0) throw ExtractionException("This Word document contains no text pieces.")
        val cpStart = plcStart
        val pcdStart = plcStart + (n + 1) * 4
        val out = StringBuilder()
        val cp1252 = Charset.forName("windows-1252")
        for (i in 0 until n) {
            val cpFrom = ByteHelpers.u32le(clx, cpStart + i * 4)
            val cpTo = ByteHelpers.u32le(clx, cpStart + (i + 1) * 4)
            val chars = cpTo - cpFrom
            if (chars <= 0) continue
            val pcd = pcdStart + i * 8
            if (pcd + 8 > plcStart + plcLen) break
            val fcRaw = ByteHelpers.u32le(clx, pcd + 2)
            val compressed = (fcRaw.toLong() and 0x40000000L) != 0L
            val fc = ((fcRaw.toLong() and 0x3FFFFFFFL) / if (compressed) 2L else 1L).toInt()
            if (compressed) {
                // Long math: a damaged piece table can declare chars near Int.MAX_VALUE, and
                // fc + chars would overflow negative and crash String() below.
                val end = minOf(fc.toLong() + chars, wd.size.toLong()).toInt()
                if (fc < 0 || fc >= wd.size) continue
                val piece = String(wd, fc, end - fc, cp1252)
                for (ch in piece) out.append(docChar(ch.code))
            } else {
                val end = minOf(fc.toLong() + chars * 2L, wd.size.toLong()).toInt()
                if (fc < 0 || fc >= wd.size) continue
                for (k in 0 until (end - fc) / 2) {
                    out.append(docChar(ByteHelpers.u16le(wd, fc + k * 2)))
                }
            }
            if (out.length > TextSanitizer.MAX_CHARS + 65_536) break
        }
        val (text, cut) = TextSanitizer.normalize(out.toString())
        if (text.isBlank()) {
            throw ExtractionException("This Word document contains no readable text.")
        }
        return ExtractedText(text, "DOC · extracted text", cut)
    }

    private fun docChar(code: Int): String = when (code) {
        0x0D, 0x0B, 0x0C -> "\n"
        0x07 -> "\t"
        0x1E -> "-"
        0x1F -> ""
        0x13, 0x14, 0x15 -> ""
        0x08, 0x01, 0x02, 0x05 -> ""
        0x00 -> ""
        else -> if (code < 0x20) "" else code.toChar().toString()
    }

    // ---------------------------------------------------------------------------------------
    // XLS — BIFF8 / BIFF5 records
    // ---------------------------------------------------------------------------------------

    private class ChunkReader(private val chunks: List<ByteArray>) {
        var ci = 0
        var pos = 0
        val eof: Boolean get() = ci >= chunks.size

        fun u8(): Int {
            while (ci < chunks.size && pos >= chunks[ci].size) { ci++; pos = 0 }
            if (ci >= chunks.size) return 0
            return chunks[ci][pos++].toInt() and 0xFF
        }

        fun u16(): Int = u8() or (u8() shl 8)
        fun u32(): Int = u16() or (u16() shl 16)

        fun skip(n: Int) {
            var left = n
            while (left > 0 && ci < chunks.size) {
                val avail = chunks[ci].size - pos
                if (avail <= 0) { ci++; pos = 0; continue }
                val take = minOf(left, avail)
                pos += take
                left -= take
            }
        }

        /** Reads [cch] characters of an XLUnicodeRichExtendedString, handling CONTINUE flag bytes. */
        fun readChars(cch: Int, highInitial: Boolean): String {
            val sb = StringBuilder(cch.coerceAtMost(4096))
            var high = highInitial
            var remaining = cch
            while (remaining > 0 && ci < chunks.size) {
                if (pos >= chunks[ci].size) {
                    ci++
                    pos = 0
                    while (ci < chunks.size && chunks[ci].isEmpty()) { ci++ }
                    if (ci >= chunks.size) break
                    val flag = chunks[ci][0].toInt() and 0xFF
                    high = (flag and 1) != 0
                    pos = 1
                    continue
                }
                val chunk = chunks[ci]
                val avail = chunk.size - pos
                if (high) {
                    if (avail < 2) {
                        // Never expected in well-formed files; stop this run gracefully.
                        pos = chunk.size
                        remaining = 0
                        break
                    }
                    val n = minOf(remaining, avail / 2)
                    for (k in 0 until n) {
                        sb.append(((chunk[pos + k * 2].toInt() and 0xFF) or ((chunk[pos + k * 2 + 1].toInt() and 0xFF) shl 8)).toChar())
                    }
                    pos += n * 2
                    remaining -= n
                } else {
                    val n = minOf(remaining, avail)
                    for (k in 0 until n) sb.append((chunk[pos + k].toInt() and 0xFF).toChar())
                    pos += n
                    remaining -= n
                }
            }
            return sb.toString()
        }
    }

    fun extractXls(bytes: ByteArray): ExtractedText {
        val cfb = CfbFile.openOrThrow(bytes)
        val wb = cfb.stream("Workbook") ?: cfb.stream("Book")
            ?: throw ExtractionException("This XLS file is missing its Workbook stream — it may be damaged.")
        val sst = ArrayList<String>()
        data class SheetInfo(val name: String, val offset: Int, val type: Int)
        val boundsheets = ArrayList<SheetInfo>()
        // sheetIndex -> row -> col -> text
        val cells = HashMap<Int, HashMap<Int, HashMap<Int, String>>>()
        var biff8 = false
        var sheetOffsetToIndex = HashMap<Int, Int>()
        var currentSheetIdx = -1
        var pendingFormulaCell: Triple<Int, Int, Int>? = null
        var p = 0
        var totalRecords = 0

        fun putValue(row: Int, col: Int, value: String, sheetIdx: Int = currentSheetIdx) {
            if (sheetIdx < 0 || row < 0 || col < 0 || col > 16_383 || row > 1_048_575) return
            if (value.isEmpty()) return
            cells.getOrPut(sheetIdx) { HashMap() }.getOrPut(row) { HashMap() }[col] = value
        }

        try {
            while (p + 4 <= wb.size && totalRecords++ < 4_000_000) {
                val recStart = p
                val id = ByteHelpers.u16le(wb, p)
                val len = ByteHelpers.u16le(wb, p + 2)
                val dataStart = p + 4
                if (dataStart + len > wb.size) break
                p = dataStart + len
                // Records other than STRING clear a pending formula string target.
                if (id != 0x0207) pendingFormulaCell = null

                when (id) {
                    0x002F -> throw ExtractionException("This Excel workbook is encrypted, so its cells can't be read on-device.")
                    0x0809 -> { // BOF
                        if (len >= 4) {
                            val version = ByteHelpers.u16le(wb, dataStart)
                            val dt = ByteHelpers.u16le(wb, dataStart + 2)
                            if (version >= 0x0600) biff8 = true
                            if (dt == 0x0010) { // worksheet
                                currentSheetIdx = sheetOffsetToIndex[recStart] ?: (sheetOffsetToIndex.size)
                                pendingFormulaCell = null
                            }
                        }
                    }
                    0x0085 -> { // BOUNDSHEET
                        if (len >= 8) {
                            val offset = ByteHelpers.u32le(wb, dataStart)
                            val type = wb[dataStart + 5].toInt() and 0xFF
                            val cch = wb[dataStart + 6].toInt() and 0xFF
                            val high = (wb[dataStart + 7].toInt() and 1) != 0
                            val nameBytes = minOf(if (high) cch * 2 else cch, len - 8)
                            val name = if (high) {
                                val sb = StringBuilder()
                                for (k in 0 until nameBytes / 2) sb.append(ByteHelpers.u16le(wb, dataStart + 8 + k * 2).toChar())
                                sb.toString()
                            } else {
                                String(wb, dataStart + 8, nameBytes, Charset.forName("windows-1252"))
                            }
                            val idx = boundsheets.size
                            boundsheets += SheetInfo(name.ifBlank { "Sheet ${idx + 1}" }, offset, type)
                            sheetOffsetToIndex[offset] = idx
                        }
                    }
                    0x00FC -> { // SST + CONTINUE records
                        val chunks = ArrayList<ByteArray>()
                        chunks += wb.copyOfRange(dataStart, dataStart + len)
                        var q = p
                        while (q + 4 <= wb.size && ByteHelpers.u16le(wb, q) == 0x003C) {
                            val clen = ByteHelpers.u16le(wb, q + 2)
                            val cstart = q + 4
                            if (cstart + clen > wb.size) break
                            chunks += wb.copyOfRange(cstart, cstart + clen)
                            q = cstart + clen
                        }
                        p = q
                        val r = ChunkReader(chunks)
                        r.u32() // total
                        val unique = r.u32().coerceIn(0, 500_000)
                        var count = 0
                        while (count < unique && !r.eof) {
                            val cch = r.u16()
                            val flags = r.u8()
                            val high = (flags and 1) != 0
                            val ext = (flags and 4) != 0
                            val rich = (flags and 8) != 0
                            val cRun = if (rich) r.u16() else 0
                            val cbExt = if (ext) r.u32() else 0
                            val s = r.readChars(cch, high)
                            sst += s
                            if (cRun > 0) r.skip(cRun * 4)
                            if (cbExt > 0) r.skip(cbExt.coerceAtLeast(0))
                            count++
                        }
                    }
                    // Cell records — only inside a worksheet.
                    in setOf(0x00FD, 0x0204, 0x0203, 0x027E, 0x00BD, 0x0006, 0x0205) -> {
                        if (currentSheetIdx < 0 || len < 6) continue
                        val row = ByteHelpers.u16le(wb, dataStart)
                        val col = ByteHelpers.u16le(wb, dataStart + 2)
                        when (id) {
                            0x00FD -> { // LABELSST
                                if (len >= 10) {
                                    val idx = ByteHelpers.u32le(wb, dataStart + 6)
                                    sst.getOrNull(idx)?.let { putValue(row, col, it) }
                                }
                            }
                            0x0204 -> { // LABEL
                                val s = readBiffString(wb, dataStart + 6, len - 6, biff8)
                                putValue(row, col, s)
                            }
                            0x0203 -> { // NUMBER
                                if (len >= 14) {
                                    val d = java.lang.Double.longBitsToDouble(ByteHelpers.u64le(wb, dataStart + 6))
                                    putValue(row, col, formatXlsNumber(d))
                                }
                            }
                            0x027E -> { // RK
                                if (len >= 10) {
                                    val rk = ByteHelpers.u32le(wb, dataStart + 6)
                                    putValue(row, col, formatXlsNumber(rkToDouble(rk)))
                                }
                            }
                            0x00BD -> { // MULRK
                                if (len >= 6) {
                                    val n = (len - 6) / 6
                                    for (k in 0 until n) {
                                        val off = dataStart + 4 + k * 6
                                        if (off + 6 > dataStart + len) break
                                        val rk = ByteHelpers.u32le(wb, off + 2)
                                        putValue(row, col + k, formatXlsNumber(rkToDouble(rk)))
                                    }
                                }
                            }
                            0x0006 -> { // FORMULA
                                if (len >= 20) {
                                    val b6 = wb[dataStart + 6].toInt() and 0xFF
                                    val b12 = wb[dataStart + 12].toInt() and 0xFF
                                    val b13 = wb[dataStart + 13].toInt() and 0xFF
                                    if (b12 == 0xFF && b13 == 0xFF) {
                                        when (b6) {
                                            0 -> pendingFormulaCell = Triple(currentSheetIdx, row, col)
                                            1 -> putValue(row, col, if (wb[dataStart + 8].toInt() != 0) "TRUE" else "FALSE")
                                            2 -> putValue(row, col, xlsError(wb[dataStart + 8].toInt() and 0xFF))
                                            // 3 = string result: the cached string payload is not
                                            // decoded here; the cell is left blank on purpose.
                                            else -> Unit
                                        }
                                    } else {
                                        val d = java.lang.Double.longBitsToDouble(ByteHelpers.u64le(wb, dataStart + 6))
                                        putValue(row, col, formatXlsNumber(d))
                                    }
                                }
                            }
                            0x0205 -> { // BOOLERR
                                if (len >= 8) {
                                    val v = wb[dataStart + 6].toInt() and 0xFF
                                    val isError = (wb[dataStart + 7].toInt() and 0xFF) != 0
                                    putValue(row, col, if (isError) xlsError(v) else if (v != 0) "TRUE" else "FALSE")
                                }
                            }
                        }
                    }
                    0x0207 -> { // STRING (result of a formula)
                        val target = pendingFormulaCell
                        if (target != null) {
                            val s = readBiffString(wb, dataStart, len, biff8)
                            putValue(target.second, target.third, s, target.first)
                        }
                        pendingFormulaCell = null
                    }
                    0x000A -> { // EOF
                        pendingFormulaCell = null
                    }
                }
                if (id == 0x0809 && len >= 4) {
                    val dt = ByteHelpers.u16le(wb, dataStart + 2)
                    if (dt != 0x0010) currentSheetIdx = -1
                }
            }
        } catch (e: ExtractionException) {
            throw e
        } catch (_: Exception) {
            // Fall through with what was parsed.
        }

        if (cells.isEmpty()) {
            throw ExtractionException("This Excel workbook has no readable cell data.")
        }
        val out = StringBuilder()
        var usedSheets = 0
        val sheetNames = boundsheets.map { it.name }.toMutableList()
        while (sheetNames.size <= (cells.keys.maxOrNull() ?: 0)) sheetNames += "Sheet ${sheetNames.size + 1}"
        for (sheetIdx in cells.keys.sorted()) {
            val rows = cells[sheetIdx] ?: continue
            val sheetText = StringBuilder()
            for (rowIdx in rows.keys.sorted()) {
                val cols = rows[rowIdx] ?: continue
                if (cols.isEmpty()) continue
                val minCol = cols.keys.min()
                val maxCol = cols.keys.max()
                val line = StringBuilder()
                for (col in minCol..maxCol) {
                    if (col > minCol) line.append('\t')
                    line.append(cols[col].orEmpty().replace('\n', ' ').replace('\t', ' '))
                }
                sheetText.append(line.toString().trimEnd('\t')).append('\n')
                if (out.length + sheetText.length > TextSanitizer.MAX_CHARS + 512_000) break
            }
            if (sheetText.isBlank()) continue
            usedSheets++
            if (out.isNotEmpty()) out.append('\n')
            out.append("## Sheet: ").append(sheetNames.getOrElse(sheetIdx) { "Sheet ${sheetIdx + 1}" }).append('\n').append(sheetText)
        }
        if (out.isBlank()) throw ExtractionException("This Excel workbook has no readable cell data.")
        val (text, cut) = TextSanitizer.normalize(out.toString(), collapseSpaces = false)
        return ExtractedText(text, "XLS · $usedSheets ${if (usedSheets == 1) "sheet" else "sheets"} · extracted text", cut)
    }

    private fun readBiffString(wb: ByteArray, start: Int, available: Int, biff8: Boolean): String {
        if (available <= 0) return ""
        if (biff8) {
            if (available < 3) return ""
            val cch = ByteHelpers.u16le(wb, start)
            val flags = wb[start + 2].toInt() and 0xFF
            val high = (flags and 1) != 0
            val off = start + 3
            if (high) {
                val chars = minOf(cch, (available - 3) / 2)
                val sb = StringBuilder(chars)
                for (k in 0 until chars) sb.append(ByteHelpers.u16le(wb, off + k * 2).toChar())
                return sb.toString()
            }
            val chars = minOf(cch, available - 3)
            return String(wb, off, chars.coerceAtLeast(0), Charset.forName("windows-1252"))
        }
        if (available < 2) return ""
        val cch = ByteHelpers.u16le(wb, start)
        val chars = minOf(cch, available - 2)
        return String(wb, start + 2, chars.coerceAtLeast(0), Charset.forName("windows-1252")).trimEnd('\u0000')
    }

    private fun rkToDouble(rk: Int): Double {
        val cents = (rk and 1) != 0
        var d: Double = if ((rk and 2) != 0) {
            (rk shr 2).toDouble()
        } else {
            java.lang.Double.longBitsToDouble((rk.toLong() and 0xFFFFFFFCL) shl 32)
        }
        if (cents) d /= 100.0
        return d
    }

    private fun formatXlsNumber(d: Double): String {
        if (d.isNaN() || d.isInfinite()) return ""
        return runCatching {
            if (d == Math.floor(d) && kotlin.math.abs(d) < 1e15) {
                d.toLong().toString()
            } else {
                BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()
            }
        }.getOrDefault(d.toString())
    }

    private fun xlsError(code: Int): String = when (code) {
        0x00 -> "#NULL!"
        0x07 -> "#DIV/0!"
        0x0F -> "#VALUE!"
        0x17 -> "#REF!"
        0x1D -> "#NAME?"
        0x24 -> "#NUM!"
        0x2A -> "#N/A"
        else -> "#ERR"
    }

    // ---------------------------------------------------------------------------------------
    // PPT — best-effort text atom scan
    // ---------------------------------------------------------------------------------------

    fun extractPpt(bytes: ByteArray): ExtractedText {
        val cfb = CfbFile.openOrThrow(bytes)
        val stream = cfb.stream("PowerPoint Document")
            ?: throw ExtractionException("This PPT file is missing its PowerPoint Document stream — it may be damaged or use a format InkDark can't read.")
        val blocks = ArrayList<String>()
        val current = StringBuilder()
        val cp1252 = Charset.forName("windows-1252")
        var recordCount = 0

        fun flush() {
            val s = current.toString().trim()
            if (s.isNotEmpty()) blocks += s
            current.setLength(0)
        }

        fun walk(start: Int, end: Int, depth: Int) {
            if (depth > 40) return
            var p = start
            while (p + 8 <= end && recordCount++ < 2_000_000) {
                val verInst = ByteHelpers.u16le(stream, p)
                val recType = ByteHelpers.u16le(stream, p + 2)
                val recLen = ByteHelpers.u32le(stream, p + 4)
                // OfficeArt container records — where ALL text in real PowerPoint 97-2003
                // files lives — are identified by RecInstance == 0xF in the high 12 bits
                // (MS-OART 2.1), with RecVersion 0. Testing the version nibble instead meant
                // no real .ppt container was ever entered and extraction found nothing.
                val isOfficeArtContainer = (verInst and 0xFFF0) == 0x00F0
                val dataStart = p + 8
                if (recLen < 0) break
                val recEnd = dataStart.toLong() + recLen.toLong()
                if (recEnd > end) break
                val dEnd = recEnd.toInt()
                when {
                    isOfficeArtContainer -> walk(dataStart, dEnd, depth + 1)
                    recType == 0x0F9F -> flush() // TextHeaderAtom starts a new text block
                    recType == 0x0FA0 -> { // TextCharsAtom (UTF-16LE)
                        val n = (recLen / 2) * 2
                        if (n > 0) current.append(ByteHelpers.decodeUtf16le(stream, dataStart, n))
                    }
                    recType == 0x0FA8 -> { // TextBytesAtom (ANSI/Windows-1252)
                        if (recLen > 0) current.append(String(stream, dataStart, recLen, cp1252))
                    }
                }
                p = dEnd
            }
        }
        walk(0, stream.size, 0)
        flush()
        if (blocks.isEmpty()) {
            throw ExtractionException("This PowerPoint presentation has no extractable text, or uses structures InkDark couldn't read.")
        }
        val (text, cut) = TextSanitizer.normalize(blocks.joinToString("\n\n"))
        if (text.isBlank()) {
            throw ExtractionException("This PowerPoint presentation has no readable text.")
        }
        return ExtractedText(text, "PPT · legacy slides text (best-effort)", cut)
    }
}
