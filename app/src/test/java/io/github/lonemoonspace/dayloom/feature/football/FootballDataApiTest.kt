package io.github.lonemoonspace.dayloom.feature.football

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.feature.football.data.FootballDataApi
import io.github.lonemoonspace.dayloom.feature.football.data.fetchEach
import io.github.lonemoonspace.dayloom.feature.football.domain.MatchStatus
import io.github.lonemoonspace.dayloom.feature.football.ui.CrestLoader
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FootballDataApiTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun api() = FootballDataApi(OkHttpClient(), server.url("/v4/"))

    private val matchesBody = """
        {"matches":[
          {"id":11,"utcDate":"2026-10-04T19:00:00Z","status":"FINISHED","matchday":7,
           "competition":{"name":"League A","code":"PL"},
           "homeTeam":{"id":1,"name":"Team A FC","shortName":"Team A","tla":"TMA","crest":"https://crests.example/1.svg"},
           "awayTeam":{"id":2,"name":"Team B FC","shortName":"Team B","tla":"TMB","crest":null},
           "score":{"winner":"AWAY_TEAM","duration":"PENALTY_SHOOTOUT","fullTime":{"home":5,"away":6},
             "regularTime":{"home":1,"away":1},"extraTime":{"home":0,"away":0},"penalties":{"home":4,"away":5}}},
          {"id":12,"utcDate":"2026-10-12T17:30:00Z","status":"TIMED","matchday":8,
           "competition":{"name":"League A","code":"PL"},
           "homeTeam":{"id":3,"name":"Team C FC"},"awayTeam":{"id":1,"name":"Team A FC"},
           "score":{"fullTime":{"home":null,"away":null}}},
          {"id":13,"utcDate":"2026-10-14T19:00:00Z","status":"LIVE","minute":90,"injuryTime":4,"homeTeam":{"id":1},"awayTeam":{"id":4},"score":{"fullTime":{"home":0,"away":0}}},
          {"id":14,"utcDate":null,"status":"SCHEDULED"},
          {"id":15,"utcDate":"2026-10-20T19:00:00Z","status":"SOMETHING_NEW","minute":"45+2","injuryTime":null}
        ]}
    """.trimIndent()

    @Test
    fun `team matches send the key in a header and parse score, shoot-out and status`() = runTest {
        server.enqueue(MockResponse().setBody(matchesBody))

        val matches = api().teamMatches("test-key", 1, LocalDate.of(2026, 9, 12), LocalDate.of(2026, 11, 14))

        val request = server.takeRequest()
        assertEquals("test-key", request.getHeader("X-Auth-Token"))
        assertEquals("/v4/teams/1/matches?dateFrom=2026-09-12&dateTo=2026-11-14", request.path)
        assertEquals(listOf(11L, 12L, 13L, 15L), matches.map { it.id })
        val final = matches.first()
        assertEquals(MatchStatus.FINISHED, final.status)
        assertEquals(1 to 1, final.homeGoals to final.awayGoals)
        assertEquals(4 to 5, final.homePens to final.awayPens)
        assertEquals("Team A", final.home.label)
        assertEquals("", final.away.crest)
        assertNull("no shoot-out, no pens", matches[1].homePens)
        assertEquals(MatchStatus.IN_PLAY, matches[2].status)
        assertEquals(MatchStatus.UNKNOWN, matches[3].status)
        assertEquals(90 to 4, matches[2].minute to matches[2].injuryTime)
        // An odd minute is read, not fatal. / 异常的分钟值照样读出，不会让解码失败。
        assertEquals(45, matches[3].minute)
        assertNull(matches[3].injuryTime)
        assertNull(matches[0].minute)
    }

    @Test
    fun `extra time and the shoot-out are part of a match being played`() {
        for (status in listOf("LIVE", "IN_PLAY", "EXTRA_TIME", "PENALTY_SHOOTOUT")) assertEquals(status, MatchStatus.IN_PLAY, FootballDataApi.status(status))
        assertEquals(MatchStatus.UNKNOWN, FootballDataApi.status("SOMETHING_NEW"))
    }

    @Test
    fun `standings keep only the overall tables`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"competition":{"name":"League A","code":"PL"},"standings":[
                  {"type":"TOTAL","group":null,"table":[{"position":1,"team":{"id":1,"shortName":"Team A"},"playedGames":7,"won":6,"draw":1,"lost":0,"points":19,"goalDifference":12}]},
                  {"type":"HOME","group":null,"table":[{"position":1,"team":{"id":1}}]},
                  {"type":"TOTAL","group":"GROUP_B","table":[]}
                ]}""",
            ),
        )
        val standings = api().standings("k", "PL")
        assertEquals(listOf("", "GROUP_B"), standings.groups.map { it.group })
        assertEquals(19, standings.groups.first().rows.single().points)
        assertEquals("League A", standings.competition)
        assertEquals("/v4/competitions/PL/standings", server.takeRequest().path)
    }

    @Test
    fun `standings carry the current matchday, and scorers keep missing counts empty`() = runTest {
        server.enqueue(MockResponse().setBody("""{"competition":{"name":"League A","code":"PL"},"season":{"currentMatchday":8},"standings":[]}"""))
        server.enqueue(
            MockResponse().setBody(
                """{"competition":{"name":"League A","code":"PL"},"season":{"currentMatchday":8},"scorers":[
                  {"player":{"name":"Player A"},"team":{"id":1,"shortName":"Team A"},"playedMatches":7,"goals":12,"penalties":3},
                  {"player":{"name":"Player B"},"team":{"id":2,"shortName":"Team B"},"goals":7}
                ]}""",
            ),
        )

        assertEquals(8, api().standings("k", "PL").matchday)
        val scorers = api().scorers("k", "PL")

        assertEquals(8, scorers.matchday)
        assertEquals(listOf("Player A", "Player B"), scorers.scorers.map { it.player })
        assertEquals(3, scorers.scorers[0].penalties)
        // Absent counts stay unknown rather than zero. / 没给的数字保持未知，而不是 0。
        assertNull(scorers.scorers[1].penalties)
        assertNull(scorers.scorers[1].playedMatches)
        server.takeRequest()
        assertEquals("/v4/competitions/PL/scorers?limit=${FootballDataApi.SCORERS_LIMIT}", server.takeRequest().path)
    }

    @Test
    fun `running competitions come from the team, and a league phase table keeps its stage`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"id":1,"runningCompetitions":[{"name":"League A","code":"PD"},{"name":"Cup","code":"CDR"},{"name":"Europe","code":"CL"},{"name":"x"}]}""",
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """{"competition":{"name":"Europe","code":"CL"},"standings":[{"stage":"LEAGUE_STAGE","type":"TOTAL","table":[]}]}""",
            ),
        )

        assertEquals(listOf("PD", "CDR", "CL"), api().runningCompetitions("k", 1))
        assertEquals("/v4/teams/1", server.takeRequest().path)
        assertEquals("LEAGUE_STAGE", api().standings("k", "CL").stage)
    }

    @Test
    fun `the league must load, other competitions fall back to their previous entry`() = runTest {
        val previous = mapOf("CL" to "old CL", "EC" to "old EC")
        val result = fetchEach(listOf("PD", "CL", "BL1"), previous) { code ->
            if (code == "PD") "new PD" else throw AppError.Http(FootballDataApi.SERVICE, 429, "")
        }
        assertEquals(listOf("new PD", "old CL"), result)

        val failed = runCatching { fetchEach(listOf("PD", "CL"), previous) { throw AppError.Http(FootballDataApi.SERVICE, 429, "") } }
        assertTrue(failed.exceptionOrNull() is AppError.Http)
    }

    @Test
    fun `a body cut off halfway is a network error, so the next competition can fall back`() = runTest {
        server.enqueue(MockResponse().setBody("{\"scorers\":[" + " ".repeat(64 * 1024) + "]}").setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))

        val error = runCatching { api().scorers("k", "CL") }.exceptionOrNull()

        assertTrue("was $error", error is AppError.Network)
    }

    @Test
    fun `errors keep the service's message`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"The resource you are looking for is restricted"}"""))
        val error = runCatching { api().teams("k", "XYZ") }.exceptionOrNull() as AppError.Http
        assertEquals(403, error.code)
        assertTrue(error.detail.contains("restricted"))
        server.enqueue(MockResponse().setBody("<html>"))
        assertTrue(runCatching { api().teams("k", "PL") }.exceptionOrNull() is AppError.BadData)
    }

    @Test
    fun `svg crests are fetched as png, other urls are left alone`() {
        assertEquals("https://crests.example/86.png", CrestLoader.pngOf("https://crests.example/86.svg"))
        assertEquals("https://crests.example/86.png", CrestLoader.pngOf("https://crests.example/86.png"))
        assertNull(CrestLoader.pngOf(""))
        // Decoded near the shown size: 1024 px halves twice to 256, a small crest is kept as it is.
        // 按接近显示的尺寸解码：1024 像素减半两次到 256，小队徽保持原样。
        assertEquals(4, CrestLoader.sampleSize(1024, 1024, 192))
        assertEquals(1, CrestLoader.sampleSize(120, 120, 192))
        assertEquals("a thin strip is sampled by its long side", 32, CrestLoader.sampleSize(8000, 40, 192))
        assertEquals(32, CrestLoader.sampleSize(40, 8000, 192))
        assertNull(CrestLoader.pngOf("file:///etc/passwd"))
    }
}
