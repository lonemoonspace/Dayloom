package io.github.lonemoonspace.dayloom.core.update

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.json.AppJson
import io.github.lonemoonspace.dayloom.core.network.decodeOrBadData
import io.github.lonemoonspace.dayloom.core.network.executeOrAppError
import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The latest release of this repository from GitHub's public REST API: no key and nothing about the user, only the shared
 * User-Agent (app name, version, repository) and the two headers GitHub's API asks for. Without a key GitHub allows 60
 * requests an hour per address, far above one check a day. Blocking call: the refresh coordinator runs it on the IO
 * dispatcher.
 * 通过 GitHub 公开的 REST API 读取本仓库的最新发布：不需要 Key，也不带任何用户信息，只有共用的 User-Agent（App 名、版本、
 * 仓库地址）和 GitHub 接口要求的两个请求头。没有 Key 时 GitHub 允许每个地址每小时 60 次请求，远多于每天一次。阻塞调用：刷新
 * 协调器在 IO 调度器上运行。
 */
class GitHubReleaseApi(
    private val http: OkHttpClient,
    private val url: HttpUrl = "https://api.github.com/repos/lonemoonspace/dayloom/releases/latest".toHttpUrl(),
) {
    fun latest(): Release {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .build()
        http.newCall(request).executeOrAppError().use { response ->
            if (!response.isSuccessful) throw AppError.Http(SERVICE, response.code)
            val body = response.body.string()
            val dto = decodeOrBadData(SERVICE, "latest release") { AppJson.standard.decodeFromString(ReleaseDto.serializer(), body) }
            return parse(dto)
        }
    }

    companion object {
        const val SERVICE = "GitHub"

        /**
         * A tag that is not a version is broken data rather than "no update", so the About page can say the check failed.
         * Only https links are kept: they are handed to the browser as they are.
         * 不是版本号的 tag 算数据有问题，而不是「没有更新」，「关于」页因此能说检查失败。只保留 https 链接：它们会原样交给浏览器。
         */
        internal fun parse(dto: ReleaseDto): Release {
            val version = dto.tagName.trim().removePrefix("v").removePrefix("V")
            if (UpdatePolicy.version(version) == null) throw AppError.BadData(SERVICE, "tag ${dto.tagName} is not a version")
            val apk = dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) && it.url.startsWith("https://") }
            return Release(
                version = version,
                publishedAt = dto.publishedAt?.let(::epochMillis) ?: 0,
                notes = dto.body.orEmpty(),
                apkUrl = apk?.url.orEmpty(),
                apkBytes = apk?.size ?: 0,
                pageUrl = dto.htmlUrl.takeIf { it.startsWith("https://") }.orEmpty(),
            )
        }

        private fun epochMillis(text: String): Long? = try {
            Instant.parse(text).toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

@Serializable
internal data class ReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val body: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<AssetDto> = emptyList(),
) {
    @Serializable
    data class AssetDto(
        val name: String = "",
        val size: Long = 0,
        @SerialName("browser_download_url") val url: String = "",
    )
}
