package com.tether.app.ui.chat

/*
 * tth-3cso: a picture an agent wrote relative to the chat's folder (`plans/a.png`, `./a%20b.png`, `../a.png`), in an
 * image or a link. The rule is the web's (lib/file-mentions.ts `relativePicturePath`), and the file is asked for by the
 * same `/api/files?path=` route and login as an absolute path; the server's gate decides. One addition: a decoded
 * path with any control character is refused.
 */

private val PICTURE = Regex("(?i)\\.(?:png|jpe?g|gif|webp|avif|bmp|svg|ico)\\z")
private val SCHEME = Regex("(?i)^[a-z][a-z0-9+.-]*:")
private val FILE_SCHEME = Regex("(?i)^file:")

/** [path] is the decoded text, [absPath] the lexical join under the folder. */
internal data class RelativePicture(val path: String, val absPath: String)

/** The picture [target] names under the folder [cwd], or null when it is not a relative picture path. */
internal fun relativePicturePath(target: String, cwd: String?): RelativePicture? {
    if (cwd == null || !cwd.startsWith("/") || target.isEmpty()) return null
    val first = target.first()
    if (first in "/\\#?~" || isJsWhitespace(first) || isJsWhitespace(target.last()) || SCHEME.containsMatchIn(target)) return null
    val path = decodeUriComponent(target) ?: return null
    if (path.isEmpty()) return null
    // Decoding must not turn it into a root, a home path or a `file:` URL.
    if (path.first() in "/~" || isJsWhitespace(path.first()) || FILE_SCHEME.containsMatchIn(path)) return null
    if (path.any { it.isISOControl() } || !PICTURE.containsMatchIn(path)) return null
    return RelativePicture(path, collapse("$cwd/$path"))
}

/** `.`, `..` and empty segments folded, never above `/`. */
private fun collapse(path: String): String {
    val parts = ArrayList<String>()
    for (segment in path.split('/')) {
        when (segment) {
            "", "." -> Unit
            ".." -> parts.removeLastOrNull()
            else -> parts.add(segment)
        }
    }
    return "/" + parts.joinToString("/")
}

/**
 * [blocks] as a chat whose folder is [cwd] draws them: a relative picture image becomes a picture (its old text if it
 * cannot be loaded), a relative picture link a file link once the server says the file is there. Without an absolute
 * folder, and for everything else, the blocks are the same objects.
 */
internal fun withRelativePictures(blocks: List<MdBlock>, cwd: String?): List<MdBlock> {
    if (cwd == null || !cwd.startsWith("/")) return blocks
    return blocks.mapSame { block ->
        fun line(nodes: List<MdInline>) = resolve(nodes, cwd)
        fun lines(all: List<List<MdInline>>) = all.mapSame(::line)
        when (block) {
            is MdBlock.Paragraph -> lines(block.lines).let { if (it === block.lines) block else MdBlock.Paragraph(it) }
            is MdBlock.Heading -> line(block.inlines).let { if (it === block.inlines) block else block.copy(inlines = it) }
            is MdBlock.Quote -> lines(block.paragraph.lines).let { if (it === block.paragraph.lines) block else MdBlock.Quote(MdBlock.Paragraph(it)) }
            is MdBlock.OrderedList -> lines(block.items).let { if (it === block.items) block else MdBlock.OrderedList(it) }
            is MdBlock.BulletList -> lines(block.items).let { if (it === block.items) block else MdBlock.BulletList(it) }
            is MdBlock.Table -> {
                val headers = lines(block.headers)
                val rows = block.rows.mapSame(::lines)
                if (headers === block.headers && rows === block.rows) block else block.copy(headers = headers, rows = rows)
            }
            is MdBlock.Code, MdBlock.Rule -> block
        }
    }
}

private fun resolve(nodes: List<MdInline>, cwd: String): List<MdInline> = nodes.mapSame { node ->
    fun inner(children: List<MdInline>) = resolve(children, cwd)
    when (node) {
        is MdInline.Span -> {
            val ref = node.picture
            val found = ref?.let { relativePicturePath(it.target, cwd) }
            when {
                ref == null || found == null -> inner(node.children).let { if (it === node.children) node else node.copy(children = it) }
                ref.image -> MdInline.Image(
                    src = FILES_ROUTE_PREFIX + encodeUriComponent(found.absPath),
                    alt = ref.label.ifEmpty { imageBasename(found.path) },
                    target = ref.target,
                    fallback = node.children,
                )
                else -> MdInline.FileLink(FileTarget(found.absPath), ref.target, parseInline(ref.label), checkExists = true)
            }
        }
        is MdInline.Link -> inner(node.children).let { if (it === node.children) node else node.copy(children = it) }
        is MdInline.FileLink -> inner(node.children).let { if (it === node.children) node else node.copy(children = it) }
        is MdInline.Strong -> inner(node.children).let { if (it === node.children) node else node.copy(children = it) }
        is MdInline.Em -> inner(node.children).let { if (it === node.children) node else node.copy(children = it) }
        is MdInline.Text, is MdInline.Code, is MdInline.Target, is MdInline.Image -> node
    }
}

/** [map] that hands back this list itself when no element changed. */
private inline fun <T> List<T>.mapSame(transform: (T) -> T): List<T> {
    var out: ArrayList<T>? = null
    for (i in indices) {
        val item = this[i]
        val next = transform(item)
        if (out == null && next !== item) out = ArrayList(subList(0, i))
        out?.add(next)
    }
    return out ?: this
}
