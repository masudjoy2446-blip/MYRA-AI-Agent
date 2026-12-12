package com.example.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class GitHubUpdateStatus(
    val repoSlug: String,
    val installedVersionName: String,
    val installedVersionCode: Int,
    val defaultBranch: String = "main",
    val latestTagName: String? = null,
    val releaseTitle: String? = null,
    val releaseNotes: String? = null,
    val releasePublishedAt: String? = null,
    val apkAssetName: String? = null,
    val apkAssetSizeBytes: Long? = null,
    val apkDownloadUrl: String? = null,
    val releaseHtmlUrl: String? = null,
    val latestCommitShaShort: String? = null,
    val latestCommitMessage: String? = null,
    val latestCommitDate: String? = null,
    val workflowState: String? = null,
    val workflowConclusion: String? = null,
    val actionsHtmlUrl: String? = null,
    val hasNewRelease: Boolean = false,
    val checkedAtMs: Long = System.currentTimeMillis()
) {
    val isBuildRunning: Boolean
        get() = workflowState.equals("in_progress", ignoreCase = true) ||
            workflowState.equals("queued", ignoreCase = true)

    val bestInstallOrBrowseUrl: String
        get() = apkDownloadUrl
            ?: releaseHtmlUrl
            ?: "https://github.com/$repoSlug/releases"
}

class GitHubUpdateService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val noRedirectClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun checkForUpdates(
        repoInput: String,
        token: String,
        installedVersionName: String,
        installedVersionCode: Int
    ): Result<GitHubUpdateStatus> = withContext(Dispatchers.IO) {
        val slugPair = parseRepoSlug(repoInput)
            ?: return@withContext Result.failure(
                IllegalArgumentException("সঠিক GitHub রিপোজিটরি লিংক দিন (যেমন: username/myra-app বা https://github.com/username/repo)")
            )

        val (owner, repo) = slugPair
        val repoSlug = "$owner/$repo"
        val cleanToken = token.trim()

        try {
            val repoResp = getJson("https://api.github.com/repos/$repoSlug", cleanToken)
            if (repoResp.code == 404) {
                return@withContext Result.failure(
                    IllegalStateException("রিপোজিটরি '$repoSlug' পাওয়া যায়নি। রিপোটি Private হলে GitHub Token দিন।")
                )
            }
            if (repoResp.code == 401) {
                val webFallback = checkPublicWebFallback(
                    repoSlug = repoSlug,
                    installedVersionName = installedVersionName,
                    installedVersionCode = installedVersionCode
                )
                if (webFallback != null) {
                    return@withContext Result.success(webFallback)
                }
                return@withContext Result.failure(
                    IllegalStateException("GitHub Token সঠিক নয় (401)। Public রিপো হলে Token খালি রেখে আবার চেষ্টা করুন।")
                )
            }
            if (repoResp.code == 403 || repoResp.code !in 200..299 || repoResp.body.isNullOrBlank()) {
                // Public repos hit unauthenticated 60/hr IP rate limit on api.github.com (especially on mobile 4G+ IPs);
                // bypass via github.com public web/Atom endpoints so users are never blocked!
                val webFallback = checkPublicWebFallback(
                    repoSlug = repoSlug,
                    installedVersionName = installedVersionName,
                    installedVersionCode = installedVersionCode
                )
                if (webFallback != null) {
                    return@withContext Result.success(webFallback)
                }
                val msg = if (repoResp.code == 403) {
                    "GitHub API সীমা সাময়িকভাবে পূর্ণ হয়েছে (403)। নিচের Releases বাটনে চাপুন অথবা একটি GitHub Token দিন।"
                } else {
                    "GitHub সার্ভার থেকে সাড়া পাওয়া যায়নি (HTTP ${repoResp.code})।"
                }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val repoJson = JSONObject(repoResp.body)
            val defaultBranch = repoJson.optString("default_branch").ifBlank { "main" }

            // 1. Latest commit on default branch
            var commitShaShort: String? = null
            var commitMessage: String? = null
            var commitDate: String? = null
            val commitResp = getJson(
                "https://api.github.com/repos/$repoSlug/commits/$defaultBranch",
                cleanToken
            )
            if (commitResp.code in 200..299 && !commitResp.body.isNullOrBlank()) {
                val cJson = JSONObject(commitResp.body)
                commitShaShort = cJson.optString("sha").take(7).ifBlank { null }
                val innerCommit = cJson.optJSONObject("commit")
                commitMessage = innerCommit?.optString("message")
                    ?.lineSequence()
                    ?.firstOrNull()
                    ?.trim()
                    ?.ifBlank { null }
                commitDate = innerCommit?.optJSONObject("committer")
                    ?.optString("date")
                    ?.ifBlank { null }
            }

            // 2. Latest published GitHub Release & attached .apk asset
            var releaseObj: JSONObject? = null
            val latestRelResp = getJson(
                "https://api.github.com/repos/$repoSlug/releases/latest",
                cleanToken
            )
            if (latestRelResp.code in 200..299 && !latestRelResp.body.isNullOrBlank()) {
                releaseObj = JSONObject(latestRelResp.body)
            } else {
                val listRelResp = getJson(
                    "https://api.github.com/repos/$repoSlug/releases?per_page=3",
                    cleanToken
                )
                if (listRelResp.code in 200..299 && !listRelResp.body.isNullOrBlank()) {
                    val arr = JSONArray(listRelResp.body)
                    for (i in 0 until arr.length()) {
                        val candidate = arr.optJSONObject(i) ?: continue
                        if (!candidate.optBoolean("draft", false)) {
                            releaseObj = candidate
                            break
                        }
                    }
                }
            }

            var latestTag = releaseObj?.optString("tag_name")?.ifBlank { null }
            val releaseTitle = releaseObj?.optString("name")?.ifBlank { null }
            val releaseNotes = releaseObj?.optString("body")?.ifBlank { null }
            val releasePublishedAt = releaseObj?.optString("published_at")?.ifBlank { null }
            var releaseHtmlUrl = releaseObj?.optString("html_url")?.ifBlank { null }

            var apkName: String? = null
            var apkSize: Long? = null
            var apkDownloadUrl: String? = null
            val assets = releaseObj?.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    if (name.lowercase(Locale.ROOT).endsWith(".apk")) {
                        apkName = name
                        apkSize = asset.optLong("size").takeIf { it > 0L }
                        apkDownloadUrl = asset.optString("browser_download_url").ifBlank { null }
                        break
                    }
                }
            }

            // If API sub-calls hit rate limit partway through, supplement from public web
            if (latestTag == null || commitShaShort == null || apkDownloadUrl == null) {
                val webExtra = checkPublicWebFallback(
                    repoSlug = repoSlug,
                    installedVersionName = installedVersionName,
                    installedVersionCode = installedVersionCode
                )
                if (webExtra != null) {
                    if (commitShaShort == null) {
                        commitShaShort = webExtra.latestCommitShaShort
                        commitMessage = webExtra.latestCommitMessage
                        commitDate = webExtra.latestCommitDate
                    }
                    if (latestTag == null && webExtra.latestTagName != null) {
                        latestTag = webExtra.latestTagName
                        releaseHtmlUrl = webExtra.releaseHtmlUrl
                    }
                    if (apkDownloadUrl == null && webExtra.apkDownloadUrl != null) {
                        apkName = webExtra.apkAssetName
                        apkDownloadUrl = webExtra.apkDownloadUrl
                    }
                }
            }

            // 3. Latest GitHub Actions build run status
            var wfState: String? = null
            var wfConclusion: String? = null
            var actionsUrl: String? = "https://github.com/$repoSlug/actions"
            val runsResp = getJson(
                "https://api.github.com/repos/$repoSlug/actions/runs?per_page=1",
                cleanToken
            )
            if (runsResp.code in 200..299 && !runsResp.body.isNullOrBlank()) {
                val runsJson = JSONObject(runsResp.body)
                val runsArr = runsJson.optJSONArray("workflow_runs")
                val latestRun = runsArr?.optJSONObject(0)
                if (latestRun != null) {
                    wfState = latestRun.optString("status").ifBlank { null }
                    wfConclusion = latestRun.optString("conclusion").ifBlank { null }
                    actionsUrl = latestRun.optString("html_url").ifBlank { actionsUrl }
                }
            }

            val hasNewRelease = if (!latestTag.isNullOrBlank()) {
                isRemoteVersionNewer(
                    remoteTag = latestTag,
                    installedVersionName = installedVersionName,
                    installedVersionCode = installedVersionCode
                )
            } else {
                false
            }

            Result.success(
                GitHubUpdateStatus(
                    repoSlug = repoSlug,
                    installedVersionName = installedVersionName,
                    installedVersionCode = installedVersionCode,
                    defaultBranch = defaultBranch,
                    latestTagName = latestTag,
                    releaseTitle = releaseTitle,
                    releaseNotes = releaseNotes,
                    releasePublishedAt = releasePublishedAt,
                    apkAssetName = apkName,
                    apkAssetSizeBytes = apkSize,
                    apkDownloadUrl = apkDownloadUrl,
                    releaseHtmlUrl = releaseHtmlUrl,
                    latestCommitShaShort = commitShaShort,
                    latestCommitMessage = commitMessage,
                    latestCommitDate = commitDate,
                    workflowState = wfState,
                    workflowConclusion = wfConclusion,
                    actionsHtmlUrl = actionsUrl,
                    hasNewRelease = hasNewRelease,
                    checkedAtMs = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "GitHub-এর সাথে সংযোগ ব্যর্থ হয়েছে: ${e.message ?: "নেটওয়ার্ক ত্রুটি"}"
                )
            )
        }
    }

    private fun checkPublicWebFallback(
        repoSlug: String,
        installedVersionName: String,
        installedVersionCode: Int
    ): GitHubUpdateStatus? {
        return try {
            // Confirm public repo exists & get latest commit from Atom feed (never rate-limited by api.github.com)
            var branch = "main"
            var commitAtom = getWeb("https://github.com/$repoSlug/commits/main.atom")
            if (commitAtom.code == 404) {
                branch = "master"
                commitAtom = getWeb("https://github.com/$repoSlug/commits/master.atom")
            }
            if (commitAtom.code !in 200..299 || commitAtom.body.isNullOrBlank()) {
                val homeResp = getWeb("https://github.com/$repoSlug")
                if (homeResp.code !in 200..299) return null
            }

            var commitShaShort: String? = null
            var commitMessage: String? = null
            var commitDate: String? = null
            val atomBody = commitAtom.body.orEmpty()
            if (atomBody.contains("<entry>")) {
                val entry = atomBody.substringAfter("<entry>").substringBefore("</entry>")
                val sha = Regex("/Commit/([0-9a-fA-F]{7,40})").find(entry)?.groupValues?.getOrNull(1)
                commitShaShort = sha?.take(7)
                commitMessage = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
                    .find(entry)?.groupValues?.getOrNull(1)?.let(::decodeXmlEntities)?.trim()
                commitDate = Regex("<updated>(.*?)</updated>")
                    .find(entry)?.groupValues?.getOrNull(1)?.trim()
            }

            // Check latest release tag via redirect (no API rate limit)
            var latestTag: String? = null
            var releaseHtmlUrl: String? = null
            val req = Request.Builder()
                .url("https://github.com/$repoSlug/releases/latest")
                .header("User-Agent", WEB_USER_AGENT)
                .build()
            noRedirectClient.newCall(req).execute().use { resp ->
                val loc = resp.header("Location").orEmpty()
                if (loc.contains("/releases/tag/")) {
                    val encodedTag = loc.substringAfter("/releases/tag/").substringBefore("?").trim('/')
                    latestTag = runCatching { URLDecoder.decode(encodedTag, "UTF-8") }.getOrDefault(encodedTag)
                    releaseHtmlUrl = "https://github.com/$repoSlug/releases/tag/$encodedTag"
                }
            }

            // Fallback to releases.atom if /releases/latest didn't redirect
            if (latestTag == null) {
                val relAtom = getWeb("https://github.com/$repoSlug/releases.atom")
                val relBody = relAtom.body.orEmpty()
                if (relAtom.code in 200..299 && relBody.contains("<entry>")) {
                    val entry = relBody.substringAfter("<entry>").substringBefore("</entry>")
                    val linkHref = Regex("href=\"([^\"]*/releases/tag/[^\"]+)\"").find(entry)?.groupValues?.getOrNull(1)
                    if (!linkHref.isNullOrBlank()) {
                        val encodedTag = linkHref.substringAfter("/releases/tag/").substringBefore("?").trim('/')
                        latestTag = runCatching { URLDecoder.decode(encodedTag, "UTF-8") }.getOrDefault(encodedTag)
                        releaseHtmlUrl = "https://github.com/$repoSlug/releases/tag/$encodedTag"
                    }
                }
            }

            var apkName: String? = null
            var apkDownloadUrl: String? = null
            if (!latestTag.isNullOrBlank()) {
                val assetsHtml = getWeb("https://github.com/$repoSlug/releases/expanded_assets/$latestTag")
                val body = assetsHtml.body.orEmpty()
                val apkHrefMatch = Regex("href=\"([^\"]*?/releases/download/[^\"]*?\\.apk)\"", RegexOption.IGNORE_CASE)
                    .find(body)
                val href = apkHrefMatch?.groupValues?.getOrNull(1)
                if (!href.isNullOrBlank()) {
                    apkDownloadUrl = if (href.startsWith("http")) href else "https://github.com$href"
                    apkName = href.substringAfterLast('/')
                }
            }

            // 3rd fallback: scrape /releases HTML directly if tag or APK asset is still missing
            if (latestTag == null || apkDownloadUrl == null) {
                val relHtml = getWeb("https://github.com/$repoSlug/releases").body.orEmpty()
                if (latestTag == null) {
                    val tagMatch = Regex("/$repoSlug/releases/tag/([^\"?#\\s]+)", RegexOption.IGNORE_CASE).find(relHtml)
                    val encodedTag = tagMatch?.groupValues?.getOrNull(1)
                    if (!encodedTag.isNullOrBlank()) {
                        latestTag = runCatching { URLDecoder.decode(encodedTag, "UTF-8") }.getOrDefault(encodedTag)
                        releaseHtmlUrl = "https://github.com/$repoSlug/releases/tag/$encodedTag"
                    }
                }
                if (apkDownloadUrl == null) {
                    val apkHref = Regex("href=\"([^\"]*?/releases/download/[^\"]*?\\.apk)\"", RegexOption.IGNORE_CASE)
                        .find(relHtml)?.groupValues?.getOrNull(1)
                    if (!apkHref.isNullOrBlank()) {
                        apkDownloadUrl = if (apkHref.startsWith("http")) apkHref else "https://github.com$apkHref"
                        apkName = apkHref.substringAfterLast('/')
                    }
                }
            }

            val hasNewRelease = if (!latestTag.isNullOrBlank()) {
                isRemoteVersionNewer(
                    remoteTag = latestTag,
                    installedVersionName = installedVersionName,
                    installedVersionCode = installedVersionCode
                )
            } else {
                false
            }

            GitHubUpdateStatus(
                repoSlug = repoSlug,
                installedVersionName = installedVersionName,
                installedVersionCode = installedVersionCode,
                defaultBranch = branch,
                latestTagName = latestTag,
                apkAssetName = apkName,
                apkDownloadUrl = apkDownloadUrl,
                releaseHtmlUrl = releaseHtmlUrl,
                latestCommitShaShort = commitShaShort,
                latestCommitMessage = commitMessage,
                latestCommitDate = commitDate,
                actionsHtmlUrl = "https://github.com/$repoSlug/actions",
                hasNewRelease = hasNewRelease,
                checkedAtMs = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeXmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
    }

    private data class HttpResponseSnapshot(
        val code: Int,
        val body: String?
    )

    private fun getJson(url: String, token: String): HttpResponseSnapshot {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", WEB_USER_AGENT)
        if (token.isNotBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        client.newCall(builder.build()).execute().use { resp ->
            return HttpResponseSnapshot(
                code = resp.code,
                body = resp.body?.string()
            )
        }
    }

    private fun getWeb(url: String): HttpResponseSnapshot {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", WEB_USER_AGENT)
            .build()
        client.newCall(req).execute().use { resp ->
            return HttpResponseSnapshot(
                code = resp.code,
                body = resp.body?.string()
            )
        }
    }

    companion object {
        private const val WEB_USER_AGENT = "Mozilla/5.0 (Linux; Android 14) MYRA-Updater/1.0"

        fun parseRepoSlug(rawInput: String): Pair<String, String>? {
            var cleaned = rawInput.trim()
            if (cleaned.isBlank()) return null

            cleaned = cleaned
                .removePrefix("git@github.com:")
                .removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")
                .removePrefix("github.com/")
                .trim('/')

            val parts = cleaned.split('/').filter { it.isNotBlank() }
            if (parts.size < 2) return null

            val owner = parts[0].trim()
            val repo = parts[1].removeSuffix(".git").trim()
            if (owner.isBlank() || repo.isBlank()) return null
            if (!owner.matches(Regex("[A-Za-z0-9_.-]+")) || !repo.matches(Regex("[A-Za-z0-9_.-]+"))) {
                return null
            }
            return owner to repo
        }

        fun isRemoteVersionNewer(
            remoteTag: String,
            installedVersionName: String,
            installedVersionCode: Int
        ): Boolean {
            val remoteParts = extractNumericParts(remoteTag)
            val localParts = extractNumericParts(installedVersionName)
            if (remoteParts.isEmpty()) return false
            if (localParts.isEmpty()) return true

            val maxLen = maxOf(remoteParts.size, localParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = localParts.getOrElse(i) { 0 }
                if (r > l) return true
                if (r < l) return false
            }
            // Fallback check if tags equal on major.minor but run number > versionCode
            val remoteTail = remoteParts.lastOrNull() ?: 0
            return remoteParts.size >= 3 && remoteTail > installedVersionCode
        }

        private fun extractNumericParts(raw: String): List<Int> {
            return Regex("\\d+")
                .findAll(raw)
                .mapNotNull { it.value.toIntOrNull() }
                .toList()
        }
    }
}
