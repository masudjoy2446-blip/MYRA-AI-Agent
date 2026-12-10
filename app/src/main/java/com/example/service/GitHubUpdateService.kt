package com.example.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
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
            if (repoResp.code == 401 || repoResp.code == 403) {
                return@withContext Result.failure(
                    IllegalStateException("GitHub অ্যাক্সেস অনুমোদিত নয় (${repoResp.code})। সঠিক GitHub Token দিয়ে আবার চেষ্টা করুন।")
                )
            }
            if (repoResp.code !in 200..299 || repoResp.body.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("GitHub সার্ভার থেকে সাড়া পাওয়া যায়নি (HTTP ${repoResp.code})।")
                )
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

            val latestTag = releaseObj?.optString("tag_name")?.ifBlank { null }
            val releaseTitle = releaseObj?.optString("name")?.ifBlank { null }
            val releaseNotes = releaseObj?.optString("body")?.ifBlank { null }
            val releasePublishedAt = releaseObj?.optString("published_at")?.ifBlank { null }
            val releaseHtmlUrl = releaseObj?.optString("html_url")?.ifBlank { null }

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

    private data class HttpResponseSnapshot(
        val code: Int,
        val body: String?
    )

    private fun getJson(url: String, token: String): HttpResponseSnapshot {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "MYRA-Android-Updater")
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

    companion object {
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
