package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.ui.components.GlassCard
import com.example.viewmodel.StudioResearchViewModel

@Composable
fun StudioAndResearchScreen(viewModel: StudioResearchViewModel) {
    var activeTab by remember { mutableIntStateOf(0) }
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Web Studio & Research",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("tab_web_studio")
            ) {
                Text("Website Studio")
            }
            SegmentedButton(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("tab_web_research")
            ) {
                Text("News & Research")
            }
        }

        if (!statusBanner.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                onClick = { viewModel.clearBanner() }
            ) {
                Text(
                    text = statusBanner.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (activeTab == 0) {
            WebsiteStudioTab(viewModel)
        } else {
            WebResearchTab(viewModel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebsiteStudioTab(viewModel: StudioResearchViewModel) {
    val context = LocalContext.current
    val activeSite by viewModel.activeSite.collectAsStateWithLifecycle()
    val genState by viewModel.siteGenState.collectAsStateWithLifecycle()
    val savedSitesState by viewModel.savedWebsitesState.collectAsStateWithLifecycle()

    var promptText by remember { mutableStateOf("") }
    var codeViewTab by remember { mutableIntStateOf(0) } // 0=Preview, 1=HTML, 2=CSS, 3=JS, 4=Deploy

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("AI Website Generator", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                label = { Text("Describe the website or web app to build") },
                placeholder = { Text("e.g., Dark neon AI startup landing page with pricing table") },
                minLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("website_prompt_input")
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { viewModel.generateWebsite(promptText) },
                enabled = promptText.isNotBlank() && genState !is UiState.Loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("generate_website_button")
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Generate Frontend & Deploy Plan")
            }
        }

        if (genState is UiState.Loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else if (genState is UiState.Error) {
            GlassCard(modifier = Modifier.fillMaxWidth(), accentColor = MaterialTheme.colorScheme.error) {
                Text((genState as UiState.Error).message, color = MaterialTheme.colorScheme.error)
            }
        }

        activeSite?.let { site ->
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accentColor = MaterialTheme.colorScheme.primary
            ) {
                Text(site.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = { viewModel.exportActiveSiteToWorkspace() }) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Export HTML")
                    }
                    OutlinedButton(onClick = { viewModel.exportProjectStructureToWorkspace() }) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Project Folder")
                    }
                    Button(onClick = { viewModel.shareActiveSiteForPublishing(context) }) {
                        Icon(Icons.Rounded.Share, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Publish / Share")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Live Preview", "HTML", "CSS", "JS", "Deploy Guide").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = codeViewTab == idx,
                            onClick = { codeViewTab = idx },
                            label = { Text(label) },
                            leadingIcon = {
                                Icon(
                                    if (idx == 0) Icons.Rounded.Language else Icons.Rounded.Code,
                                    contentDescription = null
                                )
                            }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                when (codeViewTab) {
                    0 -> {
                        val combinedHtml = remember(site) { viewModel.buildSingleFileHtml(site) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                                .clip(MaterialTheme.shapes.medium)
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        webViewClient = WebViewClient()
                                        settings.javaScriptEnabled = true
                                    }
                                },
                                update = { webView ->
                                    webView.loadDataWithBaseURL(null, combinedHtml, "text/html", "UTF-8", null)
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    1 -> Text(site.htmlCode, style = MaterialTheme.typography.labelMedium)
                    2 -> Text(site.cssCode, style = MaterialTheme.typography.labelMedium)
                    3 -> Text(site.jsCode, style = MaterialTheme.typography.labelMedium)
                    else -> Text(site.deployGuide, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (savedSitesState is UiState.Success) {
            val sites = (savedSitesState as UiState.Success).data
            if (sites.isNotEmpty()) {
                Text("Saved Web Projects (${sites.size})", style = MaterialTheme.typography.titleMedium)
                sites.forEach { site ->
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(site.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    site.prompt,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            AssistChip(
                                onClick = { viewModel.loadSavedWebsite(site) },
                                label = { Text("Load") }
                            )
                            IconButton(onClick = { viewModel.deleteSavedWebsite(site.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete project")
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun WebResearchTab(viewModel: StudioResearchViewModel) {
    val researchState by viewModel.researchState.collectAsStateWithLifecycle()
    var queryText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Live News & Deep Research", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = queryText,
                onValueChange = { queryText = it },
                label = { Text("Research topic or breaking news query") },
                placeholder = { Text("e.g., Android XR, Gemini 3, Robotics") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("research_query_input")
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { viewModel.runWebResearch(queryText) },
                enabled = queryText.isNotBlank() && researchState !is UiState.Loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("run_research_button")
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Search Live Sources & Synthesize")
            }
        }

        when (val rs = researchState) {
            is UiState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            is UiState.Error -> GlassCard(modifier = Modifier.fillMaxWidth(), accentColor = MaterialTheme.colorScheme.error) {
                Text(rs.message, color = MaterialTheme.colorScheme.error)
            }
            is UiState.Success -> {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = MaterialTheme.colorScheme.primary
                ) {
                    Text("MYRA Research Brief", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(rs.data.synthesis, style = MaterialTheme.typography.bodyMedium)
                }

                if (rs.data.articles.isNotEmpty()) {
                    Text("Retrieved Sources (${rs.data.articles.size})", style = MaterialTheme.typography.titleMedium)
                    rs.data.articles.forEach { article ->
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        article.source,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(article.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        article.snippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3
                                    )
                                }
                                IconButton(onClick = { viewModel.openExternalUrl(article.url) }) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open source")
                                }
                            }
                        }
                    }
                }
            }
            null -> Unit
        }
        Spacer(Modifier.height(16.dp))
    }
}
