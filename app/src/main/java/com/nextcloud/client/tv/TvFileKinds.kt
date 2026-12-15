/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

/**
 * How the TV shows each kind of file. Decided by MIME type first and by the
 * name's extension when the server only says "application/octet-stream".
 */
object TvFileKinds {

    enum class Kind { FOLDER, IMAGE, VIDEO, AUDIO, PDF, TEXT, OFFICE, OTHER }

    private val TEXT_TYPES = setOf(
        "application/json", "application/xml", "application/javascript", "application/x-sh",
        "application/x-yaml", "application/yaml", "application/toml", "application/x-subrip",
        "application/sql", "application/x-php", "application/x-python"
    )

    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "markdown", "log", "csv", "tsv", "json", "xml", "yml", "yaml", "toml", "ini", "conf",
        "cfg", "srt", "vtt", "ass", "sh", "bat", "ps1", "py", "js", "kt", "java", "c", "h", "cpp", "cs",
        "go", "rs", "rb", "php", "html", "htm", "css", "sql", "gradle", "properties", "nfo", "m3u", "m3u8"
    )

    private val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "m4v", "mov", "avi", "wmv", "webm", "flv", "ts", "m2ts", "mts", "mpg", "mpeg", "vob",
        "3gp", "ogv", "divx", "rmvb", "asf"
    )

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "wma", "alac", "aiff", "aif", "ape", "dsf",
        "dff", "mka", "mid", "midi", "amr"
    )

    private val IMAGE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif", "bmp", "tif", "tiff", "svg", "ico",
        "dng", "cr2", "cr3", "nef", "arw", "orf", "rw2", "raf"
    )

    private val OFFICE_EXTENSIONS = setOf(
        "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "ppt", "pptx", "odp", "odg", "pages", "numbers", "key"
    )

    fun of(mimeType: String?, path: String?, isFolder: Boolean = false, officeTypes: Set<String> = emptySet()): Kind {
        if (isFolder || mimeType == "DIR" || mimeType == "httpd/unix-directory") return Kind.FOLDER
        val mime = mimeType.orEmpty().lowercase()
        val ext = path.orEmpty().substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return when {
            mime == "application/pdf" || ext == "pdf" -> Kind.PDF
            mime in officeTypes || ext in OFFICE_EXTENSIONS -> Kind.OFFICE
            mime.startsWith("image/") || ext in IMAGE_EXTENSIONS -> Kind.IMAGE
            mime.startsWith("video/") || ext in VIDEO_EXTENSIONS -> Kind.VIDEO
            mime.startsWith("audio/") || ext in AUDIO_EXTENSIONS -> Kind.AUDIO
            mime.startsWith("text/") || mime in TEXT_TYPES || ext in TEXT_EXTENSIONS -> Kind.TEXT
            else -> Kind.OTHER
        }
    }

    /** Images the TV can decode itself; the rest (RAW, TIFF...) use the server's preview. */
    fun decodesLocally(mimeType: String?, path: String?): Boolean {
        val ext = path.orEmpty().substringAfterLast('.', "").lowercase()
        return ext in setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif", "bmp") ||
            mimeType.orEmpty().lowercase() in setOf(
                "image/jpeg", "image/png", "image/gif", "image/webp", "image/heic", "image/heif", "image/avif", "image/bmp"
            )
    }
}
