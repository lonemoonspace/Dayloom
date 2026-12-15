package io.github.lonemoonspace.dayloom.feature.blanket.data

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.json.AppJson
import io.github.lonemoonspace.dayloom.core.network.decodeOrBadData
import io.github.lonemoonspace.dayloom.core.network.executeOrAppError
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Open-Meteo daily mean temperatures (free for non-commercial use, no key, data under CC BY 4.0): past days from the
 * historical archive, and the last few days, which the archive does not have yet, from the forecast service. Days are cut at
 * local midnight of the place itself. Coordinates go out with two decimals (about a kilometre), plenty for a daily mean.
 * Blocking calls: the refresh coordinator runs them on the IO dispatcher.
 * Open-Meteo 的日平均气温（非商业免费、无需 Key，数据为 CC BY 4.0 许可）：过去的日子来自历史存档，存档还没有的最近几天来自
 * 预报服务。按地点自己的当地午夜分日。坐标只发两位小数（约一公里），算日平均足够了。阻塞调用：刷新协调器在 IO 调度器上运行。
 */
class OpenMeteoApi(
    private val http: OkHttpClient,
    private val archiveUrl: HttpUrl = "https://archive-api.open-meteo.com/v1/archive".toHttpUrl(),
    private val forecastUrl: HttpUrl = "https://api.open-meteo.com/v1/forecast".toHttpUrl(),
) {
    fun archive(lat: Double, lon: Double, range: ClosedRange<LocalDate>): Map<LocalDate, Double?> = get(
        query(archiveUrl, lat, lon)
            .addQueryParameter("start_date", range.start.toString())
            .addQueryParameter("end_date", range.endInclusive.toString())
            .build(),
    )

    /** The last [pastDays] days, plus today, which the caller leaves out. / 最近 [pastDays] 天，外加今天（调用方不用）。 */
    fun recent(lat: Double, lon: Double, pastDays: Int): Map<LocalDate, Double?> = get(
        query(forecastUrl, lat, lon)
            .addQueryParameter("past_days", pastDays.toString())
            .addQueryParameter("forecast_days", "1")
            .build(),
    )

    private fun query(base: HttpUrl, lat: Double, lon: Double): HttpUrl.Builder = base.newBuilder()
        .addQueryParameter("latitude", formatCoordinate(lat))
        .addQueryParameter("longitude", formatCoordinate(lon))
        .addQueryParameter("daily", "temperature_2m_mean")
        .addQueryParameter("timezone", "auto")

    private fun get(url: HttpUrl): Map<LocalDate, Double?> {
        http.newCall(Request.Builder().url(url).build()).executeOrAppError().use { response ->
            if (!response.isSuccessful) throw AppError.Http(SERVICE, response.code)
            val body = response.body.string()
            val dto = decodeOrBadData(SERVICE, "daily response") {
                AppJson.standard.decodeFromString(DailyResponse.serializer(), body)
            }
            return parse(dto)
        }
    }

    companion object {
        const val SERVICE = "Open-Meteo"

        /** Two decimals with a dot. / 两位小数、小数点。 */
        fun formatCoordinate(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

        /**
         * Pairs each day with its value; a list of values that does not match the days is broken data, not missing days.
         * 把每一天和它的数值配对；数值个数与日子对不上是数据坏了，而不是缺了几天。
         */
        internal fun parse(dto: DailyResponse): Map<LocalDate, Double?> {
            val daily = dto.daily ?: throw AppError.BadData(SERVICE, "no daily values")
            if (daily.time.size != daily.mean.size) throw AppError.BadData(SERVICE, "daily values do not match the days")
            return daily.time.zip(daily.mean).mapNotNull { (day, mean) -> parseDate(day)?.let { it to mean } }.toMap()
        }

        private fun parseDate(value: String): LocalDate? = try {
            LocalDate.parse(value)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

@Serializable
internal data class DailyResponse(val daily: Daily? = null) {
    @Serializable
    data class Daily(
        val time: List<String> = emptyList(),
        @SerialName("temperature_2m_mean") val mean: List<Double?> = emptyList(),
    )
}
