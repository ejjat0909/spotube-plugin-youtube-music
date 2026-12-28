package io.github.piper_plumber.spotube_plugin_youtube_music.metadata

/** What a pasted YouTube or YouTube Music link points at. A song opened from a playlist has both. */
internal data class YouTubeLink(
    val videoId: String? = null,
    val playlistId: String? = null,
    val albumId: String? = null,
    val artistId: String? = null,
)

private val LINK = Regex(
    """^(?:https?://)?(?:(?:www|m|music)\.)?(youtube\.com|youtu\.be)/([^\s?#]*)(?:\?([^\s#]*))?(?:#\S*)?$""",
    RegexOption.IGNORE_CASE,
)
private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
private val ID = Regex("[A-Za-z0-9_-]+")

/** Null when [query] is ordinary search text. Only YouTube's own hosts count as links. */
internal fun parseYouTubeLink(query: String): YouTubeLink? {
    val (host, path, search) = LINK.find(query.trim())?.destructured ?: return null
    val params = search.split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
    val segments = path.split('/').filter { it.isNotEmpty() }
    val first = segments.getOrNull(0)
    val second = segments.getOrNull(1)?.takeIf { ID.matches(it) }
    fun video(id: String?) = id?.takeIf { VIDEO_ID.matches(it) }
    val list = params["list"]?.takeIf { ID.matches(it) }

    val link =
        if (host.equals("youtu.be", ignoreCase = true)) {
            YouTubeLink(videoId = video(first), playlistId = list)
        } else {
            when (first) {
                "watch" -> YouTubeLink(videoId = video(params["v"]), playlistId = list)
                "playlist" -> YouTubeLink(playlistId = list)
                "shorts", "live", "embed" -> YouTubeLink(videoId = video(second))
                "channel" -> YouTubeLink(artistId = second)
                "browse" -> when {
                    second == null -> YouTubeLink()
                    second.startsWith("MPREb_") -> YouTubeLink(albumId = second)
                    second.startsWith("UC") -> YouTubeLink(artistId = second)
                    second.startsWith("VL") -> YouTubeLink(playlistId = second.removePrefix("VL"))
                    else -> YouTubeLink()
                }
                else -> YouTubeLink()
            }
        }
    return link.takeIf { it != YouTubeLink() }
}
