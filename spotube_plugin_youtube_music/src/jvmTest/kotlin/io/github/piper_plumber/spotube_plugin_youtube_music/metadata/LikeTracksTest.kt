package io.github.piper_plumber.spotube_plugin_youtube_music.metadata

import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.YouTube
import io.github.piper_plumber.spotube_plugin_youtube_music.core.innertube.models.YouTubeLocale
import kotlinx.coroutines.test.runTest
import org.spotube.plugin_interfaces.host_apis.HttpClientAPI
import org.spotube.plugin_interfaces.host_apis.HttpMethod
import org.spotube.plugin_interfaces.host_apis.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class LikeTracksTest {
    private class FakeHttp(private val status: Int) : HttpClientAPI {
        val urls = mutableListOf<String>()

        override suspend fun request(
            method: HttpMethod,
            url: String,
            requestHeaders: Map<String, String>?,
            body: String?,
        ): HttpResponse {
            urls += url
            return HttpResponse(statusCode = status, headers = emptyMap(), body = "{}")
        }
    }

    private fun api(http: FakeHttp) = RealMetadataTrackAPI(YouTube(YouTubeLocale("US", "en"), http))

    @Test
    fun savingLikesAndRemovingUnlikes() = runTest {
        val http = FakeHttp(200)

        api(http).saveTracks(listOf("abc"))
        api(http).removeSavedTracks(listOf("abc"))

        assertEquals(listOf("like/like", "like/removelike"), http.urls.map { it.substringAfter("v1/").substringBefore("?") })
    }

    @Test
    fun aRefusedLikeIsReportedAsAFailure() = runTest {
        assertFails { api(FakeHttp(401)).saveTracks(listOf("abc")) }
    }
}
