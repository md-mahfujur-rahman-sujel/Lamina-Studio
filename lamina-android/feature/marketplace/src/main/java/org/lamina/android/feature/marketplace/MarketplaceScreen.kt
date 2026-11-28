package org.lamina.android.feature.marketplace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.lamina.android.core.database.ThemeRepository
import org.lamina.android.core.designsystem.AmberWarning
import org.lamina.android.core.designsystem.CrimsonDanger
import org.lamina.android.core.designsystem.EmeraldSuccess
import org.lamina.android.core.designsystem.LaminaGlassCard
import org.lamina.android.core.designsystem.LaminaInfoBanner
import org.lamina.android.core.designsystem.LaminaStatusPill
import org.lamina.android.core.designsystem.LaminaTopBar
import org.lamina.android.core.model.InstalledTheme
import javax.inject.Inject

data class MarketplaceUiState(
    val baseUrl: String = MarketplaceApiClient.DEFAULT_LOCAL_BASE_URL,
    val query: String = "",
    val selectedCategorySlug: String? = null,
    val sortOption: MarketplaceSortOption = MarketplaceSortOption.POPULAR,
    val loading: Boolean = false,
    val themes: List<MarketplaceThemeSummary> = emptyList(),
    val selectedDetail: MarketplaceThemeDetail? = null,
    val installProgress: MarketplaceInstallProgress? = null,
    val availableUpdates: List<MarketplaceUpdateMatch> = emptyList(),
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)

@HiltViewModel
class MarketplaceViewModel @Inject constructor(
    private val apiClient: MarketplaceApiClient,
    private val installerBridge: MarketplacePackageInstallerBridge,
    private val themeRepository: ThemeRepository,
) : androidx.lifecycle.ViewModel() {

    private val _uiState = MutableStateFlow(MarketplaceUiState())
    val uiState: StateFlow<MarketplaceUiState> = _uiState.asStateFlow()
    private var lastInstalled: List<InstalledTheme> = emptyList()

    init {
        refreshCatalog()
    }

    fun syncInstalledThemes(installed: List<InstalledTheme>) {
        lastInstalled = installed
        val updates = apiClient.detectAvailableUpdates(installed, _uiState.value.themes)
        _uiState.update { it.copy(availableUpdates = updates) }
    }

    fun updateBaseUrl(url: String) {
        apiClient.baseUrl = url.trim().ifBlank { MarketplaceApiClient.DEFAULT_LOCAL_BASE_URL }
        _uiState.update { it.copy(baseUrl = apiClient.baseUrl) }
    }

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun selectCategory(slug: String?) {
        _uiState.update { it.copy(selectedCategorySlug = slug) }
        refreshCatalog()
    }

    fun selectSort(sort: MarketplaceSortOption) {
        _uiState.update { it.copy(sortOption = sort) }
        refreshCatalog()
    }

    fun refreshCatalog() {
        val current = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, errorMessage = null) }
            runCatching {
                apiClient.fetchCatalog(
                    query = current.query,
                    categorySlug = current.selectedCategorySlug,
                    sort = current.sortOption,
                )
            }.onSuccess { themes ->
                val updates = apiClient.detectAvailableUpdates(lastInstalled, themes)
                _uiState.update {
                    it.copy(
                        loading = false,
                        themes = themes,
                        availableUpdates = updates,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        errorMessage = err.message ?: "Unable to connect to Marketplace API",
                    )
                }
            }
        }
    }

    fun openDetail(themeId: String) {
        viewModelScope.launch {
            runCatching { apiClient.fetchThemeDetail(themeId) }
                .onSuccess { detail ->
                    _uiState.update { it.copy(selectedDetail = detail, errorMessage = null) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Failed to load theme details") }
                }
        }
    }

    fun dismissDetail() {
        _uiState.update { it.copy(selectedDetail = null, installProgress = null) }
    }

    fun installLatestVersion(detail: MarketplaceThemeDetail, replaceExisting: Boolean) {
        val version = detail.versions.firstOrNull() ?: return
        viewModelScope.launch {
            installerBridge.downloadVerifyAndInstall(
                detail = detail,
                version = version,
                replaceExisting = replaceExisting,
                baseUrl = _uiState.value.baseUrl,
            ).collect { progress ->
                _uiState.update { state ->
                    when (progress) {
                        is MarketplaceInstallProgress.Succeeded -> state.copy(
                            installProgress = progress,
                            statusMessage = "Installed ${progress.theme.name} (${progress.keyTrustStatus.name}) with ${progress.verifiedFiles} verified assets.",
                        )
                        is MarketplaceInstallProgress.Failed -> state.copy(
                            installProgress = progress,
                            errorMessage = progress.reason,
                        )
                        else -> state.copy(installProgress = progress)
                    }
                }
            }
        }
    }

    fun removeTheme(packageId: String) {
        viewModelScope.launch {
            val result = installerBridge.removeInstalledTheme(packageId)
            _uiState.update { it.copy(statusMessage = result.message) }
        }
    }
}

@Composable
fun MarketplaceScreen(
    state: MarketplaceUiState,
    installedThemes: List<InstalledTheme>,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSelectCategory: (String?) -> Unit,
    onSelectSort: (MarketplaceSortOption) -> Unit,
    onUpdateServerUrl: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onDismissDetail: () -> Unit,
    onInstallTheme: (MarketplaceThemeDetail, Boolean) -> Unit,
    onRemoveTheme: (String) -> Unit,
) {
    val installedIds = remember(installedThemes) { installedThemes.map { it.packageId }.toSet() }
    var serverInput by remember(state.baseUrl) { mutableStateOf(state.baseUrl) }

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Theme Marketplace", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaInfoBanner(
                    title = "Verified Standard Package Delivery",
                    body = "Downloaded packages undergo SHA-256 checksum & publisher key verification, then import through Lamina's transactional package runtime. Creator-declared compatibility is shown separately from device-tested reports.",
                )
            }

            if (state.availableUpdates.isNotEmpty()) {
                item {
                    LaminaGlassCard {
                        Text(
                            "Updates Available (${state.availableUpdates.size})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        state.availableUpdates.forEach { upd ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${upd.installedTheme.name}: ${upd.installedTheme.version} -> ${upd.latestVersion}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { onOpenDetail(upd.remoteSummary.themeId) }) {
                                    Text("Inspect")
                                }
                            }
                        }
                    }
                }
            }

            item {
                LaminaGlassCard {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        label = { Text("Search Marketplace themes") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = serverInput,
                            onValueChange = { serverInput = it },
                            label = { Text("Marketplace Endpoint") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = {
                                onUpdateServerUrl(serverInput)
                                onSearchSubmit()
                            },
                            modifier = Modifier.align(Alignment.CenterVertically),
                        ) {
                            Text("Sync")
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = state.selectedCategorySlug == null,
                                onClick = { onSelectCategory(null) },
                                label = { Text("All") },
                            )
                        }
                        items(MarketplaceCategory.entries) { cat ->
                            FilterChip(
                                selected = state.selectedCategorySlug == cat.slug,
                                onClick = { onSelectCategory(cat.slug) },
                                label = { Text(cat.displayName) },
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MarketplaceSortOption.entries) { sort ->
                            FilterChip(
                                selected = state.sortOption == sort,
                                onClick = { onSelectSort(sort) },
                                label = { Text(sort.label) },
                            )
                        }
                    }
                }
            }

            if (state.loading) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            state.errorMessage?.let { err ->
                item {
                    LaminaInfoBanner(
                        title = "Marketplace Notice",
                        body = err,
                        accentColor = CrimsonDanger,
                    )
                }
            }

            items(state.themes, key = { it.themeId }) { item ->
                val isInstalled = item.packageId in installedIds
                LaminaGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${item.creatorDisplayName} (@${item.creatorHandle}) · v${item.latestVersion}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LaminaStatusPill(
                            text = when {
                                item.signingKeyRevoked -> "Key Revoked"
                                item.publisherSignaturePresent -> "Signed Key"
                                else -> "Unsigned"
                            },
                            containerColor = when {
                                item.signingKeyRevoked -> CrimsonDanger.copy(alpha = 0.16f)
                                item.publisherSignaturePresent -> EmeraldSuccess.copy(alpha = 0.16f)
                                else -> AmberWarning.copy(alpha = 0.16f)
                            },
                            contentColor = when {
                                item.signingKeyRevoked -> CrimsonDanger
                                item.publisherSignaturePresent -> EmeraldSuccess
                                else -> AmberWarning
                            },
                        )
                    }
                    Text(item.summary, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Declared: API ${item.declaredCompatibility.minAndroidApi}+ · Tested Reports: ${item.deviceTestedReportCount} · ★ ${item.averageRating} (${item.ratingCount}) · ${item.downloadCount} downloads",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (item.requiresRoot) {
                        Text(
                            "Root package flagged: requires manual Root Studio compatibility review",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWarning,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onOpenDetail(item.themeId) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (isInstalled) "Inspect / Update" else "View Details")
                        }
                        if (isInstalled) {
                            OutlinedButton(
                                onClick = { onRemoveTheme(item.packageId) },
                            ) {
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        }
    }

    state.selectedDetail?.let { detail ->
        val isInstalled = detail.summary.packageId in installedIds
        AlertDialog(
            onDismissRequest = onDismissDetail,
            title = { Text(detail.summary.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(detail.description, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Creator-Declared Compatibility: API ${detail.summary.declaredCompatibility.minAndroidApi}+ · ${detail.summary.declaredCompatibility.targetOemFamilies.joinToString()}",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        "Device-Tested Reports (${detail.deviceTestedReports.size}): " +
                            if (detail.deviceTestedReports.isEmpty()) {
                                "None submitted yet — not hardware-verified."
                            } else {
                                detail.deviceTestedReports.take(2).joinToString("; ") {
                                    "${it.manufacturer} ${it.model} (${it.outcome})"
                                }
                            },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (detail.deviceTestedReports.isEmpty()) AmberWarning else EmeraldSuccess,
                    )
                    detail.versions.firstOrNull()?.let { latest ->
                        Text(
                            "Latest Release: v${latest.version} · SHA-256 ${latest.sha256Hex.take(14)}…",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    when (val prog = state.installProgress) {
                        is MarketplaceInstallProgress.Downloading -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text("Downloading package (${prog.bytesRead} bytes)…", style = MaterialTheme.typography.labelSmall)
                        }
                        is MarketplaceInstallProgress.Verifying -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(prog.stage, style = MaterialTheme.typography.labelSmall)
                        }
                        is MarketplaceInstallProgress.Succeeded -> {
                            Text(
                                "Installed cleanly (${prog.keyTrustStatus.name}).",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldSuccess,
                            )
                        }
                        is MarketplaceInstallProgress.Failed -> {
                            Text(prog.reason, style = MaterialTheme.typography.labelMedium, color = CrimsonDanger)
                        }
                        null -> Unit
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onInstallTheme(detail, isInstalled) },
                    enabled = !detail.summary.signingKeyRevoked && !detail.summary.requiresRoot,
                ) {
                    Text(if (isInstalled) "Reinstall / Update" else "Download & Import")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDetail) { Text("Close") }
            },
        )
    }
}
