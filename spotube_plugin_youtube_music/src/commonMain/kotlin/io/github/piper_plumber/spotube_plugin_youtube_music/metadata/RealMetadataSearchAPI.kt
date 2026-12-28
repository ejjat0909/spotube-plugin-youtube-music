package io.github.piper_plumber.spotube_plugin_youtube_music.metadata

import org.spotube.plugin_interfaces.plugin_apis.metadata.common.PaginationResult
import org.spotube.plugin_interfaces.plugin_apis.metadata.common.PaginationStrategy
import org.spotube.plugin_interfaces.plugin_apis.metadata.common.Thumbnail
import org.spotube.plugin_interfaces.plugin_apis.metadata.search.MetadataSearchAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.search.MetadataSearchResult
import org.spotube.plugin_interfaces.plugin_apis.metadata.search.MetadataSupportedSearchType
import org.spotube.plugin_interfaces.plugin_apis.metadata.user.MetadataUser
import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.YouTube
import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.models.AlbumItem
import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.models.ArtistItem
import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.models.PlaylistItem
import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.models.SongItem
import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.models.WatchEndpoint
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

internal fun PlaylistItem.toMetadataPlaylist(): org.spotube.plugin_interfaces.plugin_apis.metadata.playlist.MetadataPlaylist {
    val songCount = songCountText?.let {
        Regex("\\d+").find(it)?.value?.toIntOrNull()
    } ?: 0

    val owner = author?.let { artist ->
        MetadataUser(
            id = artist.id ?: if (artist.name == "YouTube Music") "youtube_music" else "",
            username = artist.name,
            displayName = artist.name,
            thumbnails = emptyList(),
            externalUri = artist.id?.let { "https://music.youtube.com/channel/$it" }
        )
    }

    return org.spotube.plugin_interfaces.plugin_apis.metadata.playlist.MetadataPlaylist(
        id = id,
        title = title,
        description = null,
        thumbnails = thumbnail?.let {
            listOf(Thumbnail(url = it, width = 540, height = 540))
        }.orEmpty(),
        trackCount = songCount,
        externalUri = "https://music.youtube.com/playlist?list=$id",
        owner = owner
    )
}

class RealMetadataSearchAPI(private val youTube: YouTube) : MetadataSearchAPI {
    private companion object {
        const val PLAYLIST_TOKEN_PREFIX = "playlists:"
        // Not a character YouTube continuation tokens contain
        const val PLAYLIST_TOKEN_SEPARATOR = "|"
    }

    override val supportedSearchTypes: List<MetadataSupportedSearchType>
        get() = listOf(
            MetadataSupportedSearchType.TRACK,
            MetadataSupportedSearchType.ARTIST,
            MetadataSupportedSearchType.ALBUM,
            MetadataSupportedSearchType.PLAYLIST,
            MetadataSupportedSearchType.USER,
            MetadataSupportedSearchType.ALL
        )

    // A pasted link is looked up directly: YouTube's text search doesn't understand URLs.
    private suspend fun linkedTrack(link: YouTubeLink): MetadataSearchResult.Track? {
        val id = link.videoId ?: return null
        val song = youTube.next(WatchEndpoint(videoId = id), loadAutomix = false).getOrThrow().items.find { it.id == id }
        return song?.let { MetadataSearchResult.Track(it.toMetadataTrack()) }
    }

    // Mixes and private lists can't be opened: they give no playlist rather than failing the song beside them.
    private suspend fun linkedPlaylist(link: YouTubeLink): MetadataSearchResult.Playlist? =
        link.playlistId?.let { youTube.playlist(it).getOrNull() }
            ?.let { MetadataSearchResult.Playlist(it.playlist.toMetadataPlaylist()) }

    private suspend fun linkedAlbum(link: YouTubeLink): MetadataSearchResult.Album? =
        link.albumId?.let { youTube.album(it, withSongs = false).getOrThrow() }
            ?.let { MetadataSearchResult.Album(it.album.toMetadataAlbumBasic()) }

    private suspend fun linkedArtist(link: YouTubeLink): MetadataSearchResult.Artist? =
        link.artistId?.let { youTube.artist(it).getOrThrow() }
            ?.let { MetadataSearchResult.Artist(it.artist.toMetadataArtistBasic()) }

    private fun <T> single(item: T?) =
        PaginationResult(items = listOfNotNull(item), totalCount = -1, nextPagination = null)

    override suspend fun search(query: String): List<MetadataSearchResult> {
        parseYouTubeLink(query)?.let { link ->
            return listOfNotNull(linkedTrack(link), linkedPlaylist(link), linkedAlbum(link), linkedArtist(link))
        }
        val summaryPage = youTube.searchSummary(query).getOrThrow()
        return summaryPage.summaries
            .flatMap { summary -> summary.items }
            .mapNotNull { item ->
                when (item) {
                    is SongItem -> MetadataSearchResult.Track(item.toMetadataTrack())
                    is ArtistItem -> MetadataSearchResult.Artist(item.toMetadataArtistBasic())
                    is AlbumItem -> MetadataSearchResult.Album(item.toMetadataAlbumBasic())
                    is PlaylistItem -> MetadataSearchResult.Playlist(item.toMetadataPlaylist())
                    else -> null
                }
            }
    }

    override suspend fun searchTracks(
        query: String,
        pagination: PaginationStrategy?
    ): PaginationResult<MetadataSearchResult.Track> {
        parseYouTubeLink(query)?.let { return single(linkedTrack(it)) }
        val continuationToken = when (pagination) {
            is PaginationStrategy.Continuation -> pagination.continuationToken
            else -> null
        }

        val searchResult = if (continuationToken != null) {
            youTube.searchContinuation(continuationToken).getOrThrow()
        } else {
            youTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrThrow()
        }

        val tracks = searchResult.items
            .filterIsInstance<SongItem>()
            .map { MetadataSearchResult.Track(it.toMetadataTrack()) }

        return PaginationResult(
            items = tracks,
            totalCount = -1,
            nextPagination = searchResult.continuation?.let { PaginationStrategy.Continuation(it) }
        )
    }

    override suspend fun searchArtists(
        query: String,
        pagination: PaginationStrategy?
    ): PaginationResult<MetadataSearchResult.Artist> {
        parseYouTubeLink(query)?.let { return single(linkedArtist(it)) }
        val continuationToken = when (pagination) {
            is PaginationStrategy.Continuation -> pagination.continuationToken
            else -> null
        }

        val searchResult = if (continuationToken != null) {
            youTube.searchContinuation(continuationToken).getOrThrow()
        } else {
            youTube.search(query, YouTube.SearchFilter.FILTER_ARTIST).getOrThrow()
        }

        val artists = searchResult.items
            .filterIsInstance<ArtistItem>()
            .map { MetadataSearchResult.Artist(it.toMetadataArtistBasic()) }

        return PaginationResult(
            items = artists,
            totalCount = -1,
            nextPagination = searchResult.continuation?.let { PaginationStrategy.Continuation(it) }
        )
    }

    override suspend fun searchAlbums(
        query: String,
        pagination: PaginationStrategy?
    ): PaginationResult<MetadataSearchResult.Album> {
        parseYouTubeLink(query)?.let { return single(linkedAlbum(it)) }
        val continuationToken = when (pagination) {
            is PaginationStrategy.Continuation -> pagination.continuationToken
            else -> null
        }

        val searchResult = if (continuationToken != null) {
            youTube.searchContinuation(continuationToken).getOrThrow()
        } else {
            youTube.search(query, YouTube.SearchFilter.FILTER_ALBUM).getOrThrow()
        }

        val albums = searchResult.items
            .filterIsInstance<AlbumItem>()
            .map { MetadataSearchResult.Album(it.toMetadataAlbumBasic()) }

        return PaginationResult(
            items = albums,
            totalCount = -1,
            nextPagination = searchResult.continuation?.let { PaginationStrategy.Continuation(it) }
        )
    }

    /**
     * YouTube Music splits playlist search into "Featured playlists" (small, curated) and
     * "Community playlists" (huge, paginated). Both are searched and merged; the continuation token
     * packs the pending token of each source so every page keeps following whichever has more.
     */
    override suspend fun searchPlaylists(
        query: String,
        pagination: PaginationStrategy?
    ): PaginationResult<MetadataSearchResult.Playlist> {
        parseYouTubeLink(query)?.let { return single(linkedPlaylist(it)) }
        val token = (pagination as? PaginationStrategy.Continuation)?.continuationToken

        val (featured, community) = coroutineScope {
            if (token == null) {
                val featured = async { youTube.search(query, YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST).getOrNull() }
                val community = async { youTube.search(query, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST).getOrThrow() }
                featured.await() to community.await()
            } else {
                val (featuredToken, communityToken) = unpackPlaylistToken(token)
                val featured = async { featuredToken?.let { youTube.searchContinuation(it).getOrNull() } }
                val community = async { communityToken?.let { youTube.searchContinuation(it).getOrThrow() } }
                featured.await() to community.await()
            }
        }

        val playlists = (featured?.items.orEmpty() + community?.items.orEmpty())
            .filterIsInstance<PlaylistItem>()
            .distinctBy { it.id }
            .map { MetadataSearchResult.Playlist(it.toMetadataPlaylist()) }

        val next = packPlaylistToken(featured?.continuation, community?.continuation)

        return PaginationResult(
            items = playlists,
            totalCount = -1,
            nextPagination = next?.let { PaginationStrategy.Continuation(it) }
        )
    }

    private fun packPlaylistToken(featured: String?, community: String?): String? =
        if (featured == null && community == null) null
        else "$PLAYLIST_TOKEN_PREFIX${featured.orEmpty()}$PLAYLIST_TOKEN_SEPARATOR${community.orEmpty()}"

    private fun unpackPlaylistToken(token: String): Pair<String?, String?> {
        // Tokens that were not produced by packPlaylistToken are community continuations
        if (!token.startsWith(PLAYLIST_TOKEN_PREFIX)) return null to token
        val (featured, community) = token.removePrefix(PLAYLIST_TOKEN_PREFIX).split(PLAYLIST_TOKEN_SEPARATOR, limit = 2)
        return featured.ifEmpty { null } to community.ifEmpty { null }
    }

    override suspend fun searchUsers(
        query: String,
        pagination: PaginationStrategy?
    ): PaginationResult<MetadataSearchResult.User> {
        if (parseYouTubeLink(query) != null) return single<MetadataSearchResult.User>(null)
        val continuationToken = when (pagination) {
            is PaginationStrategy.Continuation -> pagination.continuationToken
            else -> null
        }

        val searchResult = if (continuationToken != null) {
            youTube.searchContinuation(continuationToken).getOrThrow()
        } else {
            youTube.search(query, YouTube.SearchFilter.FILTER_PROFILE).getOrThrow()
        }

        val users = searchResult.items
            .filterIsInstance<ArtistItem>()
            .map { artistItem ->
                MetadataSearchResult.User(
                    MetadataUser(
                        id = artistItem.id,
                        username = artistItem.title,
                        displayName = artistItem.title,
                        thumbnails = artistItem.thumbnail?.let {
                            listOf(
                                Thumbnail(
                                    url = it,
                                    width = 540,
                                    height = 540
                                )
                            )
                        }.orEmpty(),
                        externalUri = "https://music.youtube.com/channel/${artistItem.id}"
                    )
                )
            }

        return PaginationResult(
            items = users,
            totalCount = -1,
            nextPagination = searchResult.continuation?.let { PaginationStrategy.Continuation(it) }
        )
    }
}
