package com.fittrack.app.data.importer

/**
 * Minimal RFC-4180 reader: quoted fields, doubled quotes, newlines inside
 * quotes. The delimiter is whichever of `,` `;` tab is most frequent in the
 * header line, so Strong's older semicolon exports and Hevy's TSVs both load.
 */
object CsvTable {
    fun detectDelimiter(text: String): Char {
        val header = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        return listOf(',', ';', '\t').maxByOrNull { d -> header.count { it == d } } ?: ','
    }

    /** Rows of fields. Blank lines are dropped; a UTF-8 BOM is stripped. */
    fun parse(raw: String, delimiter: Char = detectDelimiter(raw.removePrefix("﻿"))): List<List<String>> {
        val text = raw.removePrefix("﻿")
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endField() {
            row.add(field.toString())
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (row.size > 1 || row[0].isNotBlank()) rows.add(row)
            row = ArrayList()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> when {
                    c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }
                    c == '"' -> inQuotes = false
                    else -> field.append(c)
                }
                c == '"' -> inQuotes = true
                c == delimiter -> endField()
                c == '\r' -> { /* swallowed; \n ends the row */ if (i + 1 >= text.length || text[i + 1] != '\n') endRow() }
                c == '\n' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}
