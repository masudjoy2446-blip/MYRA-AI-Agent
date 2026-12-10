package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.LocalJsonStore
import com.example.data.model.GeneratedWebsite
import com.example.data.model.NewsArticle
import com.example.data.model.UiState
import com.example.data.model.WebsiteGenerationResult
import com.example.data.repository.MyraFirestoreRepository
import com.example.service.GeminiAiService
import com.example.service.OpenRouterAndWebService
import com.example.service.SystemControlEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ResearchBundle(
    val query: String,
    val synthesis: String,
    val articles: List<NewsArticle>
)

class StudioResearchViewModel(
    private val currentUserId: String,
    private val repository: MyraFirestoreRepository?,
    private val geminiService: GeminiAiService,
    private val webService: OpenRouterAndWebService,
    private val systemControl: SystemControlEngine,
    private val localJsonStore: LocalJsonStore? = null
) : ViewModel() {

    private val cloudWebsitesFlow = repository?.observeWebsites(currentUserId)
        ?.onEach { list -> localJsonStore?.syncWebsitesFromCloud(list) }
        ?.catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Websites stream fallback to local JSON", fsErr ?: error)
            emit(localJsonStore?.cachedWebsites?.value.orEmpty())
        }
        ?: flowOf(emptyList())

    val savedWebsitesState: StateFlow<UiState<List<GeneratedWebsite>>> = combine(
        localJsonStore?.cachedWebsites ?: flowOf(emptyList()),
        cloudWebsitesFlow
    ) { localList, cloudList ->
        val merged = if (repository != null && cloudList.isNotEmpty()) cloudList else localList
        UiState.Success(merged) as UiState<List<GeneratedWebsite>>
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UiState.Success(localJsonStore?.cachedWebsites?.value.orEmpty())
    )

    private val _activeSite = MutableStateFlow<WebsiteGenerationResult?>(null)
    val activeSite: StateFlow<WebsiteGenerationResult?> = _activeSite.asStateFlow()

    private val _siteGenState = MutableStateFlow<UiState<WebsiteGenerationResult>?>(null)
    val siteGenState: StateFlow<UiState<WebsiteGenerationResult>?> = _siteGenState.asStateFlow()

    private val _researchState = MutableStateFlow<UiState<ResearchBundle>?>(null)
    val researchState: StateFlow<UiState<ResearchBundle>?> = _researchState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun generateWebsite(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _siteGenState.value = UiState.Loading
            try {
                val result = geminiService.generateWebsite(trimmed)
                _activeSite.value = result
                _siteGenState.value = UiState.Success(result)
                localJsonStore?.addLocalWebsite(
                    GeneratedWebsite(
                        userId = currentUserId,
                        title = result.title,
                        prompt = trimmed,
                        htmlCode = result.htmlCode,
                        cssCode = result.cssCode,
                        jsCode = result.jsCode,
                        deployGuide = result.deployGuide
                    )
                )
                repository?.saveWebsite(
                    userId = currentUserId,
                    title = result.title,
                    prompt = trimmed,
                    htmlCode = result.htmlCode,
                    cssCode = result.cssCode,
                    jsCode = result.jsCode,
                    deployGuide = result.deployGuide
                )
                _statusBanner.value = "Website '${result.title}' generated and saved."
            } catch (e: TimeoutCancellationException) {
                _siteGenState.value = UiState.Error("Website generation timed out. Try a simpler prompt.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Website generation failed", e)
                _siteGenState.value = UiState.Error(e.localizedMessage ?: "Website generation failed.")
            }
        }
    }

    fun loadSavedWebsite(site: GeneratedWebsite) {
        val loaded = WebsiteGenerationResult(
            title = site.title,
            htmlCode = site.htmlCode,
            cssCode = site.cssCode,
            jsCode = site.jsCode,
            deployGuide = site.deployGuide
        )
        _activeSite.value = loaded
        _siteGenState.value = UiState.Success(loaded)
    }

    fun deleteSavedWebsite(siteId: String) {
        viewModelScope.launch {
            localJsonStore?.deleteLocalWebsite(siteId)
            repository?.deleteWebsite(currentUserId, siteId)
        }
    }

    fun exportActiveSiteToWorkspace() {
        val site = _activeSite.value ?: return
        val fileName = site.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            .ifBlank { "myra_site" } + ".html"
        val fullHtml = buildSingleFileHtml(site)
        if (systemControl.createWorkspaceFile("", fileName, fullHtml)) {
            _statusBanner.value = "Exported '$fileName' to MYRA Workspace."
        }
    }

    fun exportProjectStructureToWorkspace() {
        val site = _activeSite.value ?: return
        val slug = site.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            .ifBlank { "myra_web_project" }
        systemControl.createWorkspaceFolder("", slug)
        val indexHtml = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>${site.title}</title>
              <link rel="stylesheet" href="styles.css" />
            </head>
            <body>
              ${site.htmlCode}
              <script src="app.js"></script>
            </body>
            </html>
        """.trimIndent()
        val okHtml = systemControl.createWorkspaceFile(slug, "index.html", indexHtml)
        val okCss = systemControl.createWorkspaceFile(slug, "styles.css", site.cssCode)
        val okJs = systemControl.createWorkspaceFile(slug, "app.js", site.jsCode)
        val okReadme = systemControl.createWorkspaceFile(slug, "README_DEPLOY.md", "# ${site.title}\n\n${site.deployGuide}")
        _statusBanner.value = if (okHtml && okCss && okJs && okReadme) {
            "Created project folder 'Workspace/$slug/' (index.html, styles.css, app.js, README_DEPLOY.md)."
        } else {
            "Failed to create full project structure."
        }
    }

    fun shareActiveSiteForPublishing(context: Context) {
        val site = _activeSite.value ?: return
        val payload = buildString {
            appendLine("=== ${site.title} ===")
            appendLine("Deploy Guide:\n${site.deployGuide}\n")
            appendLine("--- index.html ---\n${buildSingleFileHtml(site)}")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${site.title} - MYRA Web Project")
            putExtra(Intent.EXTRA_TEXT, payload)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Publish / Share Web Project"))
    }

    fun buildSingleFileHtml(site: WebsiteGenerationResult): String {
        val hasHtmlTag = site.htmlCode.contains("<html", ignoreCase = true)
        return if (hasHtmlTag) {
            site.htmlCode
                .replace("</head>", "<style>${site.cssCode}</style></head>", ignoreCase = true)
                .replace("</body>", "<script>${site.jsCode}</script></body>", ignoreCase = true)
        } else {
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>${site.title}</title>
              <style>${site.cssCode}</style>
            </head>
            <body>
              ${site.htmlCode}
              <script>${site.jsCode}</script>
            </body>
            </html>
            """.trimIndent()
        }
    }

    fun runWebResearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _researchState.value = UiState.Loading
            try {
                val articles = webService.searchLiveNewsAndInfo(trimmed)
                val snippets = if (articles.isEmpty()) {
                    "No external search snippets returned; synthesize directly from model knowledge."
                } else {
                    articles.joinToString("\n") { "- [${it.source}] ${it.title}: ${it.snippet}" }
                }
                val synthesis = geminiService.synthesizeResearch(trimmed, snippets)
                _researchState.value = UiState.Success(
                    ResearchBundle(query = trimmed, synthesis = synthesis, articles = articles)
                )
            } catch (e: TimeoutCancellationException) {
                _researchState.value = UiState.Error("Research timed out.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Research failed", e)
                _researchState.value = UiState.Error(e.localizedMessage ?: "Research failed.")
            }
        }
    }

    fun openExternalUrl(url: String) {
        systemControl.openWebUrl(url)
    }

    private companion object {
        const val TAG = "StudioResearchVM"
    }
}
