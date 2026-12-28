package com.tether.app.client

import java.text.NumberFormat
import java.util.Locale
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * D3-15: `GET /api/storage` (owner-grade; lib/server/storage-http.ts:12-17, lib/storage-report-types.ts,
 * lib/storage-usage.ts:20-42, lib/claude-retention.ts:11-20) and the pure text of the Settings > Storage report
 * (components/storage-usage-section.tsx:11-43), byte for byte. Read-only: nothing here writes or deletes.
 */
data class StorageRoot(
    val id: String,
    val label: String,
    val path: String,
    val owned: Boolean,
    val present: Boolean,
    val apparentBytes: Long,
    val allocatedBytes: Long,
    val fileCount: Long,
    val sharedWith: List<String>,
    val incomplete: Boolean,
    /** At most [StorageReportJson.MAX_UNREADABLE_KEPT] entries kept; [unreadableCount] is the whole count. */
    val unreadable: List<Pair<String, String>>,
    val unreadableCount: Int,
    val reclaimable: String?,
)

data class StorageTotals(val apparentBytes: Long, val allocatedBytes: Long)

data class StorageRetention(val accountId: String, val label: String, val days: Long?, val source: String, val detail: String?)

data class StorageReport(
    val computedAt: Long,
    val roots: List<StorageRoot>,
    val owned: StorageTotals,
    val foreign: StorageTotals,
    val pictureTrashBytes: Long,
    val pictureTrashFiles: Long,
    val hostCodeDirs: Long,
    val hostCodeBytes: Long,
    val hostCodeUnavailable: String?,
    val retention: List<StorageRetention>,
    val retentionUnknownFor: List<String>,
)

object StorageReportJson {
    const val MAX_ROOTS = 64
    const val MAX_UNREADABLE_KEPT = 6
    const val MAX_RETENTION = 64
    const val MAX_TEXT = 512

    /** A body without `computedAt` or `roots` is a failure (never an empty report). */
    fun report(o: JsonObject): StorageReport? {
        val computedAt = num(o["computedAt"])?.toLong() ?: return null
        val roots = (o["roots"] as? JsonArray)?.asSequence()?.take(MAX_ROOTS * 4)?.mapNotNull { (it as? JsonObject)?.let(::root) }?.take(MAX_ROOTS)?.toList() ?: return null
        val reclaim = o["reclaimable"] as? JsonObject
        val trash = reclaim?.get("pictureTrash") as? JsonObject
        val host = reclaim?.get("hostCode") as? JsonObject
        return StorageReport(
            computedAt = computedAt,
            roots = roots,
            owned = totals(o["owned"]),
            foreign = totals(o["foreign"]),
            pictureTrashBytes = nonNeg(trash?.get("apparentBytes")),
            pictureTrashFiles = nonNeg(trash?.get("fileCount")),
            hostCodeDirs = nonNeg(host?.get("dirs")),
            hostCodeBytes = nonNeg(host?.get("bytes")),
            hostCodeUnavailable = str(host?.get("unavailable")),
            retention = (o["retention"] as? JsonArray)?.asSequence()?.take(MAX_RETENTION * 4)?.mapNotNull { (it as? JsonObject)?.let(::retention) }?.take(MAX_RETENTION)?.toList().orEmpty(),
            retentionUnknownFor = (o["retentionUnknownFor"] as? JsonArray)?.mapNotNull { str(it) }?.take(MAX_RETENTION).orEmpty(),
        )
    }

    private fun root(r: JsonObject): StorageRoot? {
        val id = str(r["id"]) ?: return null
        val unreadable = (r["unreadable"] as? JsonArray).orEmpty().mapNotNull { e ->
            val u = e as? JsonObject ?: return@mapNotNull null
            val path = str(u["path"]) ?: return@mapNotNull null
            path to (str(u["code"]) ?: "")
        }
        return StorageRoot(
            id = id,
            label = str(r["label"]) ?: id,
            path = str(r["path"]).orEmpty(),
            owned = bool(r["owned"]),
            present = bool(r["present"]),
            apparentBytes = nonNeg(r["apparentBytes"]),
            allocatedBytes = nonNeg(r["allocatedBytes"]),
            fileCount = nonNeg(r["fileCount"]),
            sharedWith = (r["sharedWith"] as? JsonArray).orEmpty().mapNotNull { str(it) }.take(MAX_RETENTION),
            incomplete = bool(r["incomplete"]),
            unreadable = unreadable.take(MAX_UNREADABLE_KEPT),
            unreadableCount = unreadable.size,
            reclaimable = str(r["reclaimable"]),
        )
    }

    private fun retention(r: JsonObject): StorageRetention? {
        val accountId = str(r["accountId"]) ?: return null
        val inner = r["retention"] as? JsonObject
        return StorageRetention(accountId, str(r["label"]) ?: accountId, num(inner?.get("days"))?.toLong(), str(inner?.get("source")).orEmpty(), str(inner?.get("detail"))?.takeIf { it.isNotEmpty() })
    }

    private fun totals(e: JsonElement?): StorageTotals {
        val o = e as? JsonObject
        return StorageTotals(nonNeg(o?.get("apparentBytes")), nonNeg(o?.get("allocatedBytes")))
    }

    private fun str(e: JsonElement?): String? {
        val p = e as? JsonPrimitive ?: return null
        return if (p.isString) TextCut.cut(p.content, MAX_TEXT) else null
    }

    private fun bool(e: JsonElement?): Boolean = (e as? JsonPrimitive)?.let { !it.isString && it.content == "true" } == true

    private fun num(e: JsonElement?): Double? {
        val p = e as? JsonPrimitive ?: return null
        if (p.isString) return null
        return p.content.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun nonNeg(e: JsonElement?): Long = num(e)?.takeIf { it >= 0 && it < 1e18 }?.toLong() ?: 0L
}

/** The report's words (storage-usage-section.tsx:11-43). */
object StorageText {
    const val STALE_MS = 600_000L

    /** :13-23 `formatStorageBytes`; the rounding is JavaScript `toFixed` on the exact double. */
    fun bytes(b: Long): String {
        if (b < 1024) return "$b B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = b / 1024.0
        var unit = 0
        while (value >= 1024 && unit < units.size - 1) {
            value /= 1024
            unit += 1
        }
        val digits = if (value >= 100) 0 else 1
        return I18n.decimalText(BigDecimal(value).setScale(digits, RoundingMode.HALF_UP).toPlainString()) + " " + units[unit]
    }

    private val ERRNO by perLanguage { mapOf(
        "EACCES" to tr("permission denied"), "EPERM" to tr("not permitted"), "ENOENT" to tr("not found"), "ENOTDIR" to tr("not a folder"),
        "EIO" to tr("read error"), "EMFILE" to tr("too many open files"), "ELOOP" to tr("too many links"),
    ) }

    fun errno(code: String): String = ERRNO[code]?.let { "$it ($code)" } ?: code
    fun files(n: Long): String = trn(selector(n), "{n} file", "{n} files", "n" to count(n))
    fun folders(n: Long): String = trn(selector(n), "{n} folder", "{n} folders", "n" to count(n))

    /** A whole count as written: bare in English, as the web's ICU `#` groups it in Portuguese (4.120). */
    private fun count(n: Long): String {
        val locale = I18n.locale(Locale.US)
        return if (locale == Locale.US) n.toString() else NumberFormat.getIntegerInstance(locale).format(n)
    }

    /** A count as the plural selector; the text keeps the whole number. */
    private fun selector(n: Long): Int = n.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    private val TRAILING_ERRNO = Regex(" \\((E[A-Z]+)\\)$")

    /** :35-37: a trailing " (EXXX)" becomes ": " + the code's words. */
    fun unavailable(text: String): String = TRAILING_ERRNO.replace(text) { ": " + errno(it.groupValues[1]) }

    /** :39-43 `retentionText`. */
    fun retention(r: StorageRetention): String {
        if (r.source == "unknown") return r.detail?.let { tr("Unknown ({detail})", "detail" to it) } ?: tr("Unknown")
        val where = when (r.source) {
            "own-setting" -> tr("own setting")
            "managed" -> tr("managed setting, overrides the account's own")
            else -> tr("CLI default, not set")
        }
        // English never had a singular here; the two forms are for the other languages.
        return trn(selector(r.days ?: 0L), "{n} days · {where}", "{n} days · {where}", "n" to r.days, "where" to where)
    }

    fun stale(report: StorageReport, now: Long): Boolean = now - report.computedAt > STALE_MS
}
