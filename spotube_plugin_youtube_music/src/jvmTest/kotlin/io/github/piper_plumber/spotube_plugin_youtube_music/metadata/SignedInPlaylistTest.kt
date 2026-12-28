package io.github.piper_plumber.spotube_plugin_youtube_music.metadata

import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.YouTube
import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.models.YouTubeLocale
import io.github.piper_plumber.spotube_plugin_youtube_music.test_utils.RealHttpClientAPI
import kotlinx.coroutines.test.runTest
import org.spotube.plugin_interfaces.host_apis.HttpClientAPI
import org.spotube.plugin_interfaces.host_apis.HttpMethod
import org.spotube.plugin_interfaces.host_apis.HttpResponse
import kotlin.test.Test
import kotlin.test.assertTrue

class SignedInPlaylistTest {
    /** Answers signed-in requests with an empty page; the rest goes to YouTube Music. */
    private class NothingWhenSignedIn : HttpClientAPI {
        private val real = RealHttpClientAPI()
        var signedInRequests = 0

        override suspend fun request(
            method: HttpMethod,
            url: String,
            requestHeaders: Map<String, String>?,
            body: String?,
        ): HttpResponse {
            if (requestHeaders.orEmpty().keys.none { it.equals("cookie", ignoreCase = true) }) {
                return real.request(method, url, requestHeaders, body)
            }
            signedInRequests++
            return HttpResponse(statusCode = 200, headers = emptyMap(), body = """{"responseContext":{}}""")
        }
    }

    @Test
    fun aPlaylistThatIsEmptyWhenSignedInIsFetchedSignedOut() = runTest {
        val http = NothingWhenSignedIn()
        val youTube = YouTube(YouTubeLocale("MY", "en"), http).apply {
            cookie = "PREF=signed-in"
            useLoginForBrowse = true
        }

        val tracks = RealMetadataPlaylistAPI(youTube).getPlaylistTracks("RDCLAK5uy_l1oO11DBO4FD8U7bOrqUKK5Y_PkISUMQM", null)

        assertTrue(http.signedInRequests > 0)
        assertTrue(tracks.items.isNotEmpty())
    }
}
