package io.github.piper_plumber.spotube_plugin_youtube_music.metadata

import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.YouTube
import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.models.YouTubeLocale
import io.github.piper_plumber.spotube_plugin_youtube_music.test_utils.RealHttpClientAPI
import kotlinx.coroutines.test.runTest
import org.spotube.plugin_interfaces.plugin_apis.metadata.search.MetadataSearchResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkSearchTest {
    private val youTube = YouTube(YouTubeLocale("MY", "en"), RealHttpClientAPI())
    private val search = RealMetadataSearchAPI(youTube)

    @Test
    fun linksAreRecognised() {
        val song = YouTubeLink(videoId = "dQw4w9WgXcQ")
        listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            " https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=abc ",
            "youtu.be/dQw4w9WgXcQ?si=abc",
            "https://m.youtube.com/shorts/dQw4w9WgXcQ",
        ).forEach { assertEquals(song, parseYouTubeLink(it), it) }
        assertEquals(
            YouTubeLink(videoId = "dQw4w9WgXcQ", playlistId = "PL123"),
            parseYouTubeLink("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123"),
        )
        assertEquals(YouTubeLink(playlistId = "PL123"), parseYouTubeLink("https://youtube.com/playlist?list=PL123"))
        assertEquals(YouTubeLink(playlistId = "PL123"), parseYouTubeLink("https://music.youtube.com/browse/VLPL123"))
        assertEquals(YouTubeLink(albumId = "MPREb_abc"), parseYouTubeLink("https://music.youtube.com/browse/MPREb_abc"))
        assertEquals(YouTubeLink(artistId = "UCabc"), parseYouTubeLink("https://music.youtube.com/channel/UCabc"))
    }

    @Test
    fun ordinarySearchTextIsNotALink() {
        listOf("love song", "youtube.com", "https://notyoutube.com/watch?v=dQw4w9WgXcQ", "https://youtube.com/@someone")
            .forEach { assertNull(parseYouTubeLink(it), it) }
    }

    @Test
    fun aPastedSongLinkFindsThatSong() = runTest {
        val results = search.search("https://youtu.be/dQw4w9WgXcQ")
        assertEquals("dQw4w9WgXcQ", assertIs<MetadataSearchResult.Track>(results.single()).data.id)
        assertEquals(1, search.searchTracks("https://youtu.be/dQw4w9WgXcQ", null).items.size)
    }

    // An ordinary video, not a song on YouTube Music: the app plays its sound under this same id.
    @Test
    fun aPastedOrdinaryVideoLinkIsFoundToo() = runTest {
        val track = search.searchTracks("https://www.youtube.com/watch?v=jNQXAC9IVRw", null).items.single().data
        assertEquals("jNQXAC9IVRw", track.id)
        assertTrue(track.title.isNotBlank())
    }

    @Test
    fun aPastedPlaylistAlbumAndArtistLinkFindThem() = runTest {
        val playlist = "RDCLAK5uy_l1oO11DBO4FD8U7bOrqUKK5Y_PkISUMQM"
        assertEquals(1, search.searchPlaylists("https://music.youtube.com/playlist?list=$playlist", null).items.size)
        assertTrue(RealMetadataPlaylistAPI(youTube).getPlaylistTracks(playlist, null).items.isNotEmpty())

        val album = search.searchAlbums("Thriller Michael Jackson", null).items.first().data.id
        assertEquals(album, search.searchAlbums("https://music.youtube.com/browse/$album", null).items.single().data.id)

        val artist = search.searchArtists("Michael Jackson", null).items.first().data.id
        assertEquals(artist, search.searchArtists("https://music.youtube.com/channel/$artist", null).items.single().data.id)
    }
}
