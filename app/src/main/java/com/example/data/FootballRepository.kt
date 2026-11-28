package com.example.data

import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class EspnScoreboardResponse(
    @Json(name = "leagues") val leagues: List<EspnLeagueDto>?,
    @Json(name = "events") val events: List<EspnEventDto>?
)

data class EspnLeagueDto(
    @Json(name = "name") val name: String?,
    @Json(name = "shortName") val shortName: String?
)

data class EspnEventDto(
    @Json(name = "id") val id: String?,
    @Json(name = "name") val name: String?,
    @Json(name = "date") val date: String?,
    @Json(name = "competitions") val competitions: List<EspnCompetitionDto>?,
    @Json(name = "status") val status: EspnStatusDto?,
    @Json(name = "links") val links: List<EspnLinkDto>?
)

data class EspnCompetitionDto(
    @Json(name = "competitors") val competitors: List<EspnCompetitorDto>?
)

data class EspnCompetitorDto(
    @Json(name = "homeAway") val homeAway: String?,
    @Json(name = "score") val score: String?,
    @Json(name = "team") val team: EspnTeamDto?
)

data class EspnTeamDto(
    @Json(name = "displayName") val displayName: String?,
    @Json(name = "shortDisplayName") val shortDisplayName: String?
)

data class EspnStatusDto(
    @Json(name = "displayClock") val displayClock: String?,
    @Json(name = "type") val type: EspnStatusTypeDto?
)

data class EspnStatusTypeDto(
    @Json(name = "state") val state: String?,
    @Json(name = "shortDetail") val shortDetail: String?
)

data class EspnLinkDto(
    @Json(name = "href") val href: String?
)

interface EspnSoccerService {
    @GET("apis/site/v2/sports/soccer/{league}/scoreboard")
    suspend fun getScoreboard(@Path("league") leagueSlug: String): EspnScoreboardResponse
}

data class FootballMatch(
    val id: String,
    val leagueName: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeScore: String,
    val awayScore: String,
    val statusText: String,
    val isLive: Boolean,
    val detailUrl: String?
)

class FootballRepository {

    private val api: EspnSoccerService by lazy {
        val moshi = Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
        Retrofit.Builder()
            .baseUrl("https://site.api.espn.com/")
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(EspnSoccerService::class.java)
    }

    suspend fun fetchMatches(leagueSlug: String): Result<List<FootballMatch>> =
        withContext(Dispatchers.IO) {
            try {
                val response = api.getScoreboard(leagueSlug)
                val defaultLeague = response.leagues?.firstOrNull()?.shortName
                    ?: response.leagues?.firstOrNull()?.name
                    ?: "Football"

                val matches = response.events.orEmpty().mapNotNull { event ->
                    val comp = event.competitions?.firstOrNull() ?: return@mapNotNull null
                    val competitors = comp.competitors.orEmpty()
                    val home = competitors.firstOrNull { it.homeAway == "home" }
                        ?: competitors.getOrNull(0)
                    val away = competitors.firstOrNull { it.homeAway == "away" }
                        ?: competitors.getOrNull(1)
                    if (home == null || away == null) return@mapNotNull null

                    val state = event.status?.type?.state.orEmpty()
                    val isLive = state.equals("in", ignoreCase = true)
                    val statusDetail = event.status?.type?.shortDetail?.takeIf { it.isNotBlank() }
                        ?: formatKickoff(event.date)

                    FootballMatch(
                        id = event.id ?: "${home.team?.displayName}_${away.team?.displayName}",
                        leagueName = defaultLeague,
                        homeTeam = home.team?.shortDisplayName ?: home.team?.displayName ?: "Home",
                        awayTeam = away.team?.shortDisplayName ?: away.team?.displayName ?: "Away",
                        homeScore = if (state == "pre") "-" else (home.score ?: "0"),
                        awayScore = if (state == "pre") "-" else (away.score ?: "0"),
                        statusText = statusDetail,
                        isLive = isLive,
                        detailUrl = event.links?.firstOrNull()?.href
                    )
                }.sortedByDescending { it.isLive }

                Result.success(matches)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun formatKickoff(isoDate: String?): String {
        if (isoDate.isNullOrBlank()) return "Segera"
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = parser.parse(isoDate) ?: return isoDate
            SimpleDateFormat("dd MMM • HH:mm", Locale.getDefault()).format(parsed)
        } catch (_: Exception) {
            isoDate
        }
    }

    companion object {
        const val LEAGUE_ALL = "all"
        const val LEAGUE_EPL = "eng.1"
        const val LEAGUE_LALIGA = "esp.1"
        const val LEAGUE_UCL = "uefa.champions"
        const val LEAGUE_SERIEA = "ita.1"
    }
}
