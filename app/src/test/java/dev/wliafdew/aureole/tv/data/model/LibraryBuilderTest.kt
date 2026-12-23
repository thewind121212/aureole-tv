package dev.wliafdew.aureole.tv.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryBuilderTest {

    @Test
    fun groupsShowsMoviesAndRanksRecommendations() {
        val titles = listOf(
            TitleSummary(
                id = 10,
                kind = "movie",
                name = "One Night Only",
                nameVi = "Một Đêm Duy Nhất",
                year = 2026,
                originalLanguage = "en",
                genres = listOf("Comedy", "Drama"),
                score = 7.4f,
                posterUrl = "/api/artwork/poster10",
                backdropUrl = "/api/artwork/back10",
            ),
            TitleSummary(
                id = 20,
                kind = "movie",
                name = "Mai",
                year = 2024,
                originalLanguage = "vi",
                genres = listOf("Drama", "Romance"),
                score = 8.1f,
                posterUrl = "/api/artwork/poster20",
            ),
            TitleSummary(
                id = 30,
                kind = "show",
                name = "Cupertino",
                year = 2026,
                genres = listOf("Drama"),
                score = 7.9f,
                posterUrl = "/api/artwork/poster30",
                backdropUrl = "/api/artwork/back30",
            ),
        )
        val movies = listOf(
            MovieSummary(
                id = "m1",
                title = "One Night Only (2026) 1080p",
                filename = "One Night Only (2026) [1080p].mkv",
                titleId = 10,
            ),
            MovieSummary(
                id = "m2",
                title = "Mai (2024) 1080p",
                filename = "Mai.2024.1080p.mkv",
                titleId = 20,
            ),
            MovieSummary(
                id = "e1",
                title = "Cupertino - S01E01 - Pilot 1080p",
                filename = "Cupertino.S01E01.mkv",
                titleId = 30,
                season = 1,
                episode = 1,
                episodeTitle = "Pilot",
            ),
            MovieSummary(
                id = "e2",
                title = "Cupertino - S01E02 - Trial 1080p",
                filename = "Cupertino.S01E02.mkv",
                titleId = 30,
                season = 1,
                episode = 2,
                episodeTitle = "Trial",
            ),
        )
        val progress = listOf(
            ProgressResponse(
                movieId = "e1",
                positionSecs = 1200.0,
                durationSecs = 3000.0,
                resumeSecs = 1195.0,
                finished = false,
                updatedAt = 100L,
            ),
        )

        val snap = LibraryBuilder.build(movies, titles, progress)

        assertEquals(2, snap.movies.size)
        assertEquals("Một Đêm Duy Nhất", snap.itemById["m1"]?.name)
        assertEquals(1, snap.vietnameseMovies.size)
        assertEquals("Mai", snap.vietnameseMovies.first().name)
        assertEquals(1, snap.shows.size)
        assertEquals(2, snap.shows.first().episodes.size)
        assertEquals(1, snap.continueEntries.size)
        assertEquals("S01E01", snap.continueEntries.first().item.episodeCode)
        assertTrue(snap.recommendedCards.isNotEmpty())

        val next = LibraryBuilder.nextUp(snap.shows.first(), snap.progressById)
        assertEquals("e1", next?.item?.id)
        assertTrue(next?.resume == true)
    }

    @Test
    fun matchesLanguageCodesAndFormatsLabels() {
        assertTrue(LanguageLabels.matchesLanguage("vie", "vi"))
        assertTrue(LanguageLabels.matchesLanguage("vi-VN", "vie"))
        assertTrue(LanguageLabels.matchesLanguage("eng", "en"))
        assertFalse(LanguageLabels.matchesLanguage("jpn", "vi"))

        val audio = AudioTrackResponse(
            trackId = 0,
            label = "English",
            language = "eng",
            codec = JsonPrimitive("Aac"),
            channels = 6,
            isDefault = true,
        )
        assertEquals("Tiếng Anh (AAC 5.1)", LanguageLabels.formatAudioTrack(audio))

        val sub = SubtitleTrackResponse(
            trackId = 1,
            label = "Vietnamese",
            language = "vie",
            isForced = false,
            isText = true,
            vttUrl = "/api/movies/m1/subtitles/1.vtt",
        )
        assertEquals("Tiếng Việt", LanguageLabels.formatSubtitleTrack(sub))
    }

    @Test
    fun parsesDirectPlayAndTranscodeSessionDecisions() {
        val json = Json { ignoreUnknownKeys = true }
        val direct = json.decodeFromString<SessionResponse>(
            """{"session_id":"s1","decision":"DirectPlay","direct_url":"/api/movies/m1/direct","audio_tracks":[]}""",
        )
        assertTrue(direct.isDirectPlay)
        assertFalse(direct.isRemux)

        val transcode = json.decodeFromString<SessionResponse>(
            """{"session_id":"s2","decision":{"Transcode":{"tier_name":"720p-4m"}},"playlist_url":"/hls/s2/index.m3u8","audio_tracks":[]}""",
        )
        assertFalse(transcode.isDirectPlay)
        assertEquals("720p-4m", transcode.transcodeTier)
    }

    @Test
    fun parsesQrDeviceLoginPayloads() {
        val json = Json { ignoreUnknownKeys = true }
        val start = json.decodeFromString<StartDeviceResponse>(
            """{"device_id":"abc123","code":"ABCD-2345","verify_path":"/tv?code=ABCD-2345","expires_in_secs":300,"poll_interval_secs":2}""",
        )
        assertEquals("ABCD-2345", start.code)
        assertEquals("/tv?code=ABCD-2345", start.verifyPath)

        val approved = json.decodeFromString<PollDeviceResponse>(
            """{"status":"approved","token":"tok-xyz","user":{"id":1,"name":"alex","role":"super_admin"}}""",
        )
        assertEquals("approved", approved.status)
        assertEquals("tok-xyz", approved.token)
        assertEquals("alex", approved.user?.name)
    }
}
