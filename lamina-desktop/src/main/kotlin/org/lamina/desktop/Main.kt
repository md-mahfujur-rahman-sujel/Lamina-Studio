package org.lamina.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.Base64
import kotlin.system.exitProcess
import javax.imageio.ImageIO

fun main(args: Array<String>) {
    if (args.firstOrNull() == "--lamina-apply-profile") {
        val encodedName = args.getOrNull(1) ?: exitProcess(2)
        val profileName = runCatching {
            String(Base64.getUrlDecoder().decode(encodedName), Charsets.UTF_8)
        }.getOrElse { exitProcess(2) }
        exitProcess(runScheduledProfile(profileName))
    }
    application {
    val dataDir = remember { defaultDataDirectory() }
    val library = remember { ThemePackageLibrary(File(dataDir, "themes")) }
    val profileStore = remember { DesktopProfileStore(File(dataDir, "appearance-profiles.properties")) }
    val favoriteStore = remember { DesktopFavoriteWallpaperStore(File(dataDir, "favorite-wallpapers")) }
    val autoSaveSettings = remember { DesktopWallpaperAutoSaveSettings(File(dataDir, "wallpaper-autosave.properties")) }
    val currentCapture = remember { arrayOfNulls<DesktopCurrentWallpaperCapture>(1) }
    val wallpaperService = remember {
        DesktopWallpaperService(onBeforeReplace = { previous ->
            if (autoSaveSettings.isEnabled()) currentCapture[0]?.saveFile(previous)
        })
    }
    val wallpaperCapture = remember {
        DesktopCurrentWallpaperCapture(favoriteStore, autoSaveSettings, wallpaperService::currentWallpaperFile)
            .also { currentCapture[0] = it }
    }
    val autoSaveEnabled = remember { mutableStateOf(true) }
    val colorSchemeService = remember { DesktopColorSchemeService() }
    val shortcutIconService = remember { DesktopShortcutIconService() }
    val shortcutIconCapability = remember { shortcutIconService.capability() }
    val profileActivator = remember { DesktopProfileActivationService(library, wallpaperService, colorSchemeService) }
    val backgroundTaskService = remember { DesktopBackgroundWallpaperTaskService() }
    val favoriteService = remember { DesktopFavoriteWallpaperService(favoriteStore, wallpaperService) }
    val favorites = remember { mutableStateListOf<DesktopFavoriteWallpaper>() }
    val backgroundTaskCapability = remember { backgroundTaskService.capability() }
    val themes = remember { mutableStateListOf<DesktopTheme>() }
    val wallpaperScheduler = remember {
        DesktopWallpaperScheduler(
            profileStore = profileStore,
            applyProfile = { profile -> profileActivator.activateWallpaper(profile, themes.toList()) },
        )
    }
    val selectedThemeId = remember { mutableStateOf<String?>(null) }
    val profileName = remember { mutableStateOf("") }
    val wallpaperScheduleTime = remember { mutableStateOf("09:00") }
    val selectedShortcut = remember { mutableStateOf<File?>(null) }
    val selectedIconPath = remember { mutableStateOf<String?>(null) }
    val shortcutHasOverride = remember { mutableStateOf(false) }
    val profiles = remember { mutableStateListOf<DesktopAppearanceProfile>() }
    val status = remember { mutableStateOf("Import a Standard Theme Package v2 ZIP exported by Lamina Studio.") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        // First launch (or a new library version): install the themes bundled inside the app.
        val seeded = withContext(Dispatchers.IO) { runCatching { DesktopBundledLibrary.seedIfNeeded(library, dataDir) } }
        themes.clear()
        themes.addAll(withContext(Dispatchers.IO) { library.listInstalled() })
        selectedThemeId.value = themes.firstOrNull()?.id
        seeded.getOrNull()?.takeIf { it.installed > 0 }?.let {
            status.value = "Installed ${it.installed} themes from the built-in library."
        }
        profiles.clear()
        profiles.addAll(withContext(Dispatchers.IO) { profileStore.list() })
        autoSaveEnabled.value = withContext(Dispatchers.IO) { autoSaveSettings.isEnabled() }
        val firstCapture = withContext(Dispatchers.IO) { wallpaperCapture.captureIfEnabled() }
        favorites.clear()
        favorites.addAll(withContext(Dispatchers.IO) { favoriteStore.list() })
        when (firstCapture) {
            is DesktopCaptureResult.Saved -> status.value = "Saved your current wallpaper as \"${firstCapture.wallpaper.displayName}\". It stays in My favorite wallpapers until you remove it."
            is DesktopCaptureResult.Unavailable -> status.value = "Current wallpaper was not saved: ${firstCapture.reason}"
            else -> Unit
        }
        withContext(Dispatchers.IO) {
            wallpaperScheduler.runDue { profile, result ->
                scope.launch {
                    status.value = result.fold(
                        onSuccess = { "Scheduled wallpaper: $it" },
                        onFailure = { "Scheduled wallpaper for ${profile.name} failed: ${it.message ?: "unknown error"}" },
                    )
                }
            }
        }
        if (backgroundTaskCapability.supported) {
            profiles.filter { it.dailyWallpaperTime != null }.forEach { profile ->
                withContext(Dispatchers.IO) {
                    backgroundTaskService.schedule(profile.name, profile.dailyWallpaperTime!!)
                }.onFailure { status.value = "Could not restore Windows wallpaper task for ${profile.name}: ${it.message}" }
            }
        }
    }

    DisposableEffect(wallpaperScheduler) {
        if (!backgroundTaskCapability.supported) {
            wallpaperScheduler.start { profile, result ->
                scope.launch {
                    status.value = result.fold(
                        onSuccess = { "Scheduled wallpaper: $it" },
                        onFailure = { "Scheduled wallpaper for ${profile.name} failed: ${it.message ?: "unknown error"}" },
                    )
                }
            }
        }
        onDispose { wallpaperScheduler.close() }
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "Lamina Desktop",
        state = rememberWindowState(width = 1120.dp, height = 800.dp),
    ) {
        LaminaDesktopTheme {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(Modifier.fillMaxWidth().laminaAppear(), verticalAlignment = Alignment.CenterVertically) {
                        LaminaMark(Modifier.size(46.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Lamina Desktop", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "Windows and Linux theme profiles",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(onClick = {
                            val dialog = FileDialog(null as Frame?, "Import Lamina theme package", FileDialog.LOAD).apply {
                                setFilenameFilter { _, filename -> filename.endsWith(".zip", ignoreCase = true) }
                                isVisible = true
                            }
                            val chosen = dialog.file?.let { File(dialog.directory, it) } ?: return@Button
                            scope.launch {
                                val result = runCatching { withContext(Dispatchers.IO) { library.importPackage(chosen) } }
                                result.onSuccess { theme ->
                                    themes.add(theme)
                                    selectedThemeId.value = theme.id
                                    status.value = "Imported ${theme.name} v${theme.version}. Package assets passed SHA-256 checks."
                                }.onFailure { status.value = it.message ?: "Theme import failed." }
                            }
                        }) { Text("Import ZIP") }
                    }

                    val capability = wallpaperService.capability()
                    val colorCapability = colorSchemeService.capability()
                    Card(Modifier.fillMaxWidth().laminaAppear(60)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (capability.supported) "Wallpaper integration available" else "Wallpaper integration unavailable", style = MaterialTheme.typography.titleMedium)
                            Text(capability.message, style = MaterialTheme.typography.bodySmall)
                            Text(if (colorCapability.supported) colorCapability.message else "Theme appearance setting: ${colorCapability.message}", style = MaterialTheme.typography.bodySmall)
                            Text(if (backgroundTaskCapability.supported) backgroundTaskCapability.message else "Schedule behavior: wallpaper profiles run only while Lamina Desktop is open.", style = MaterialTheme.typography.bodySmall)
                            Text("Profile activation may set GNOME's application color preference when the package declares light or dark. This does not change shell icons, widgets, or taskbar.", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = profileName.value,
                            onValueChange = { profileName.value = it.take(48) },
                            label = { Text("Profile name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(enabled = selectedThemeId.value != null, onClick = {
                            val selectedId = selectedThemeId.value ?: return@OutlinedButton
                            runCatching { profileStore.save(profileName.value, selectedId) }
                                .onSuccess {
                                    profiles.clear()
                                    profiles.addAll(profileStore.list())
                                    status.value = "Saved appearance profile ${profileName.value.trim()}."
                                }
                                .onFailure { status.value = it.message ?: "Profile could not be saved." }
                        }) { Text("Save profile") }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = wallpaperScheduleTime.value,
                            onValueChange = { wallpaperScheduleTime.value = it.take(5) },
                            label = { Text("Daily wallpaper time (HH:mm)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(enabled = profileName.value.trim().length in 2..48, onClick = {
                            val time = runCatching { LocalTime.parse(wallpaperScheduleTime.value) }.getOrNull()
                            if (time == null) {
                                status.value = "Enter a valid 24-hour time such as 09:00."
                            } else {
                                val name = profileName.value.trim()
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            profileStore.setDailyWallpaperSchedule(name, time)
                                            val taskResult = if (backgroundTaskCapability.supported) {
                                                backgroundTaskService.schedule(name, time)
                                            } else Result.success("Daily schedule runs while Lamina Desktop is open.")
                                            taskResult.getOrElse { failure ->
                                                profileStore.clearWallpaperSchedule(name)
                                                throw failure
                                            }
                                        }
                                    }
                                    result.onSuccess { message ->
                                        profiles.clear()
                                        profiles.addAll(withContext(Dispatchers.IO) { profileStore.list() })
                                        status.value = "Scheduled $name at $time. $message"
                                    }.onFailure { status.value = it.message ?: "Wallpaper schedule could not be saved." }
                                }
                            }
                        }) { Text("Schedule profile") }
                        OutlinedButton(enabled = profileName.value.trim().isNotEmpty(), onClick = {
                            val name = profileName.value.trim()
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val message = if (backgroundTaskCapability.supported) {
                                            backgroundTaskService.clear(name).getOrThrow()
                                        } else "In-app schedule cleared."
                                        profileStore.clearWallpaperSchedule(name)
                                        message
                                    }
                                }
                                result.onSuccess { message ->
                                    profiles.clear()
                                    profiles.addAll(withContext(Dispatchers.IO) { profileStore.list() })
                                    status.value = "Cleared schedule for $name. $message"
                                }.onFailure { status.value = it.message ?: "Wallpaper schedule could not be cleared." }
                            }
                        }) { Text("Clear schedule") }
                    }
                    Text("Daily schedules use local time. Windows uses the signed-in user's Task Scheduler; Linux may use a persistent systemd user timer. Other environments run schedules while Lamina Desktop is open.", style = MaterialTheme.typography.bodySmall)
                    if (profiles.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(profiles, key = DesktopAppearanceProfile::name) { profile ->
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(onClick = {
                                        if (themes.any { it.id == profile.themeId }) {
                                            selectedThemeId.value = profile.themeId
                                            profileName.value = profile.name
                                        } else status.value = "The theme for profile ${profile.name} is no longer installed."
                                    }) { Text(profile.name) }
                                    Button(enabled = capability.supported, onClick = {
                                        val themeExists = themes.any { it.id == profile.themeId }
                                        if (themeExists) {
                                        selectedThemeId.value = profile.themeId
                                        profileName.value = profile.name
                                        }
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                profileActivator.activateWallpaper(profile, themes.toList())
                                            }
                                            favorites.clear()
                                            favorites.addAll(withContext(Dispatchers.IO) { favoriteStore.list() })
                                            status.value = result.getOrElse { it.message ?: "Profile wallpaper could not be applied." }
                                        }
                                    }) { Text("Apply profile") }
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            val removal = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    if (backgroundTaskCapability.supported && profile.dailyWallpaperTime != null) {
                                                        backgroundTaskService.clear(profile.name).getOrThrow()
                                                    }
                                                    profileStore.remove(profile.name)
                                                }
                                            }
                                            removal.onSuccess {
                                                profiles.remove(profile)
                                                if (profileName.value.trim() == profile.name) profileName.value = ""
                                                status.value = "Removed profile ${profile.name} and its scheduled wallpaper task."
                                            }.onFailure { status.value = "Profile ${profile.name} was kept because cleanup failed: ${it.message}" }
                                        }
                                    }) { Text("Remove profile") }
                                }
                            }
                        }
                    }

                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("My favorite wallpapers (${favorites.size})", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Upload JPEG, PNG or WebP images (up to 25 MB). Lamina keeps a private copy. Applying uses the same backup and restore as theme wallpapers; WebP support depends on your operating system.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) { wallpaperCapture.capture() }
                                        favorites.clear()
                                        favorites.addAll(withContext(Dispatchers.IO) { favoriteStore.list() })
                                        status.value = when (result) {
                                            is DesktopCaptureResult.Saved -> "Saved your current wallpaper as \"${result.wallpaper.displayName}\"."
                                            is DesktopCaptureResult.AlreadySaved -> "Your current wallpaper is already saved as \"${result.wallpaper.displayName}\"."
                                            is DesktopCaptureResult.Unavailable -> result.reason
                                            DesktopCaptureResult.Disabled -> "Auto-save is off."
                                        }
                                    }
                                }) { Text("Save current") }
                                Button(onClick = {
                                    val dialog = FileDialog(null as Frame?, "Upload favorite wallpaper", FileDialog.LOAD).apply {
                                        setFilenameFilter { _, filename ->
                                            filename.lowercase().let { it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".webp") }
                                        }
                                        isVisible = true
                                    }
                                    val chosen = dialog.file?.let { File(dialog.directory, it) } ?: return@Button
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) { favoriteStore.importFile(chosen) }
                                        val latest = withContext(Dispatchers.IO) { favoriteStore.list() }
                                        favorites.clear()
                                        favorites.addAll(latest)
                                        status.value = when (result) {
                                            is DesktopFavoriteImportResult.Saved -> "Saved \"${result.wallpaper.displayName}\" to your favorite wallpapers."
                                            is DesktopFavoriteImportResult.Rejected -> result.reason
                                        }
                                    }
                                }) { Text("Upload wallpaper") }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                androidx.compose.material3.Switch(
                                    checked = autoSaveEnabled.value,
                                    onCheckedChange = { on ->
                                        autoSaveEnabled.value = on
                                        scope.launch(Dispatchers.IO) { runCatching { autoSaveSettings.setEnabled(on) } }
                                    },
                                )
                                Text("Automatically save my current wallpaper when Lamina opens or before it changes it", style = MaterialTheme.typography.bodySmall)
                            }
                            if (favorites.isEmpty()) {
                                Text("No favorite wallpapers saved yet.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(favorites, key = DesktopFavoriteWallpaper::id) { fav ->
                                        Card(Modifier.width(210.dp)) {
                                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                val thumbnail by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, fav.id) {
                                                    value = withContext(Dispatchers.IO) {
                                                        favoriteStore.thumbnailFor(fav)?.let { file ->
                                                            runCatching { ImageIO.read(file)?.toComposeImageBitmap() }.getOrNull()
                                                        }
                                                    }
                                                }
                                                val loadedThumbnail = thumbnail
                                                if (loadedThumbnail != null) {
                                                    Image(
                                                        loadedThumbnail,
                                                        contentDescription = "Favorite wallpaper ${fav.displayName}",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxWidth().height(96.dp),
                                                    )
                                                } else {
                                                    Surface(
                                                        modifier = Modifier.fillMaxWidth().height(96.dp),
                                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                                        shape = RoundedCornerShape(8.dp),
                                                    ) {
                                                        Text("No preview (${fav.format.uppercase()})", modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.labelMedium)
                                                    }
                                                }
                                                Text(fav.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${fav.width}x${fav.height} · ${fav.format.uppercase()}", style = MaterialTheme.typography.labelSmall)
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Button(enabled = capability.supported, onClick = {
                                                        scope.launch {
                                                            val result = withContext(Dispatchers.IO) { favoriteService.apply(fav) }
                                                            favorites.clear()
                                                            favorites.addAll(withContext(Dispatchers.IO) { favoriteStore.list() })
                                                            status.value = result.getOrElse { it.message ?: "Wallpaper could not be applied." }
                                                        }
                                                    }) { Text("Apply") }
                                                    OutlinedButton(onClick = {
                                                        scope.launch {
                                                            val removed = withContext(Dispatchers.IO) { favoriteStore.delete(fav.id) }
                                                            if (removed) {
                                                                favorites.remove(fav)
                                                                status.value = "Removed ${fav.displayName} from favorites. Your current desktop wallpaper is unchanged."
                                                            } else {
                                                                status.value = "Could not remove that wallpaper."
                                                            }
                                                        }
                                                    }) { Text("Remove") }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text("Installed themes (${themes.size})", style = MaterialTheme.typography.titleLarge)
                    LazyColumn(Modifier.fillMaxWidth().height(280.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(themes, key = DesktopTheme::id) { theme ->
                            val selected = selectedThemeId.value == theme.id
                            val hoverSource = remember { MutableInteractionSource() }
                            val hovered by hoverSource.collectIsHoveredAsState()
                            val cardContainer by animateColorAsState(
                                when {
                                    selected -> MaterialTheme.colorScheme.secondaryContainer
                                    hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    else -> MaterialTheme.colorScheme.surface
                                },
                                label = "themeCardContainer",
                            )
                            Card(
                                onClick = { selectedThemeId.value = theme.id },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hoverable(hoverSource)
                                    .pointerHoverIcon(PointerIcon.Hand),
                                colors = CardDefaults.cardColors(containerColor = cardContainer),
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                            ) {
                                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    val wallpaper = theme.homeWallpaper
                                    if (wallpaper != null && wallpaper.extension.lowercase() in setOf("png", "jpg", "jpeg")) {
                                        val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, wallpaper.absolutePath, wallpaper.lastModified()) {
                                            value = withContext(Dispatchers.IO) { runCatching { ImageIO.read(wallpaper)?.toComposeImageBitmap() }.getOrNull() }
                                        }
                                        val previewBitmap = bitmap
                                        if (previewBitmap != null) {
                                            Image(
                                                previewBitmap,
                                                contentDescription = "${theme.name} wallpaper preview",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(70.dp).clip(RoundedCornerShape(14.dp)),
                                            )
                                        }
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(theme.name, style = MaterialTheme.typography.titleMedium)
                                        Text("${theme.category} · v${theme.version}", style = MaterialTheme.typography.bodySmall)
                                        val packageName = theme.packageDirectory.name
                                        Text(
                                            if (packageName == theme.id) theme.id else "${theme.id} · package $packageName",
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                    if (selected) Text("Selected", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    val selected = themes.firstOrNull { it.id == selectedThemeId.value }
                    if (selected != null) {
                        val preview = remember(selected.id) { library.previewMetadata(selected.id) }
                        val shortcutIcons = remember(selected.id) { library.shortcutIconAssets(selected.id) }
                        if (preview != null) {
                            val accent = colorFromHex(preview.accentHex)
                            Card(Modifier.fillMaxWidth().laminaAppear()) {
                                Row(
                                    Modifier.fillMaxWidth().padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(color = accent, shape = RoundedCornerShape(14.dp)) {
                                        Text("Aa", color = Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("Theme preview · ${preview.appearance}", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Accent ${preview.accentHex} · ${preview.glassPreset ?: "no glass preset"}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Text(
                                            "Font ${DesktopBundledLibrary.fontLabel(preview.fontFamily)} · ${preview.iconPackStyle ?: "no icon pack"} (${preview.iconCount} icons)",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Text("Metadata preview. Profile activation applies wallpapers and a supported GNOME app color preference.", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        // Shortcut icons only exist on Linux, so the card is hidden on Windows.
                        if (shortcutIconCapability.supported) Card(Modifier.fillMaxWidth().laminaAppear(80)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Linux application shortcut icon", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (shortcutIconCapability.supported) shortcutIconCapability.message
                                    else "${shortcutIconCapability.message} This does not replace icons inside applications or system UI.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(enabled = shortcutIconCapability.supported, onClick = {
                                        val dialog = FileDialog(null as Frame?, "Choose a user application shortcut", FileDialog.LOAD).apply {
                                            setFilenameFilter { _, filename -> filename.endsWith(".desktop", ignoreCase = true) }
                                            isVisible = true
                                        }
                                        val chosen = dialog.file?.let { File(dialog.directory, it) }
                                        selectedShortcut.value = chosen
                                        shortcutHasOverride.value = chosen?.let(shortcutIconService::hasOverride) ?: false
                                    }) { Text(selectedShortcut.value?.name ?: "Choose .desktop shortcut") }
                                    Text(selectedShortcut.value?.absolutePath ?: "Only files in ~/.local/share/applications are accepted.", style = MaterialTheme.typography.labelSmall)
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(shortcutIcons, key = DesktopShortcutIconAsset::packagePath) { iconAsset ->
                                        OutlinedButton(onClick = { selectedIconPath.value = iconAsset.packagePath }) {
                                            Text(if (selectedIconPath.value == iconAsset.packagePath) "✓ ${iconAsset.label}" else iconAsset.label)
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = shortcutIconCapability.supported && selectedShortcut.value != null && shortcutIcons.any { it.packagePath == selectedIconPath.value },
                                        onClick = {
                                            val shortcut = selectedShortcut.value ?: return@Button
                                            val iconAsset = shortcutIcons.firstOrNull { it.packagePath == selectedIconPath.value } ?: return@Button
                                            scope.launch {
                                                val result = withContext(Dispatchers.IO) {
                                                    shortcutIconService.applyIcon(shortcut, selected.id, iconAsset, library)
                                                }
                                                status.value = result.getOrElse { it.message ?: "Shortcut icon could not be applied." }
                                                shortcutHasOverride.value = result.isSuccess || shortcutHasOverride.value
                                            }
                                        },
                                    ) { Text("Apply icon to shortcut") }
                                    OutlinedButton(
                                        enabled = shortcutIconCapability.supported && selectedShortcut.value != null && shortcutHasOverride.value,
                                        onClick = {
                                            val shortcut = selectedShortcut.value ?: return@OutlinedButton
                                            scope.launch {
                                                val result = withContext(Dispatchers.IO) { shortcutIconService.restoreIcon(shortcut) }
                                                status.value = result.getOrElse { it.message ?: "Shortcut icon could not be restored." }
                                                if (result.isSuccess) shortcutHasOverride.value = false
                                            }
                                        },
                                    ) { Text("Restore shortcut icon") }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(enabled = selected != null, onClick = {
                            val theme = selected ?: return@OutlinedButton
                            val dialog = FileDialog(null as Frame?, "Export Lamina theme package", FileDialog.SAVE).apply {
                                file = "${theme.name.replace(Regex("[^A-Za-z0-9._-]"), "_")}-${theme.version}.zip"
                                isVisible = true
                            }
                            val destination = dialog.file?.let { File(dialog.directory, it) } ?: return@OutlinedButton
                            status.value = runCatching { library.exportPackage(theme.id, destination); "Exported package to ${destination.absolutePath}." }
                                .getOrElse { it.message ?: "Theme export failed." }
                        }) { Text("Export ZIP") }
                        Button(enabled = selected?.homeWallpaper?.isFile == true && capability.supported, onClick = {
                            val theme = selected ?: return@Button
                            val wallpaper = theme.homeWallpaper ?: return@Button
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    if (!library.verifyAssetIntegrity(theme.id, wallpaper)) {
                                        Result.failure(IllegalStateException("Wallpaper SHA-256 verification failed; the file was not applied."))
                                    } else wallpaperService.applyWallpaper(wallpaper)
                                }
                                favorites.clear()
                                favorites.addAll(withContext(Dispatchers.IO) { favoriteStore.list() })
                                status.value = result.getOrElse { it.message ?: "Wallpaper could not be applied." }
                            }
                        }) { Text("Apply wallpaper") }
                        OutlinedButton(enabled = capability.supported, onClick = {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { wallpaperService.restorePreviousWallpaper() }
                                val appearance = withContext(Dispatchers.IO) { colorSchemeService.restorePreviousAppearance() }
                                status.value = result.fold(
                                    onSuccess = { wallpaperMessage ->
                                        appearance.fold(
                                            onSuccess = { colorMessage -> listOfNotNull(wallpaperMessage, colorMessage).joinToString(" ").ifBlank { "Previous appearance restored." } },
                                            onFailure = { "Wallpaper restored; appearance restore failed: ${it.message}" },
                                        )
                                    },
                                    onFailure = { it.message ?: "Wallpaper could not be restored." },
                                )
                            }
                        }) { Text("Restore previous") }
                        OutlinedButton(enabled = selected != null, onClick = {
                            val theme = selected ?: return@OutlinedButton
                            val removed = runCatching { library.remove(theme.id) }.getOrDefault(false)
                            if (removed) {
                                themes.remove(theme)
                                selectedThemeId.value = themes.firstOrNull()?.id
                                status.value = "Removed ${theme.name} from the local theme library."
                            } else status.value = "Theme removal failed."
                        }) { Text("Remove theme") }
                    }
                    Crossfade(targetState = status.value, label = "statusMessage") { message ->
                        Text(message, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}
}

private fun runScheduledProfile(profileName: String): Int = runCatching {
    val dataDir = defaultDataDirectory()
    val profileStore = DesktopProfileStore(File(dataDir, "appearance-profiles.properties"))
    val profile = profileStore.list().firstOrNull { it.name == profileName && it.dailyWallpaperTime != null }
        ?: error("The scheduled profile is missing or its schedule was cleared.")
    val now = LocalTime.now()
    check(!now.isBefore(profile.dailyWallpaperTime!!)) { "The scheduled time has not arrived in the local time zone." }
    val today = LocalDate.now()
    if (profileStore.lastScheduledRunDate(profile.name) == today) return 0
    profileStore.markScheduledRun(profile.name, today)
    val library = ThemePackageLibrary(File(dataDir, "themes"))
    val favoriteStore = DesktopFavoriteWallpaperStore(File(dataDir, "favorite-wallpapers"))
    val autoSave = DesktopWallpaperAutoSaveSettings(File(dataDir, "wallpaper-autosave.properties"))
    val keepPrevious = DesktopCurrentWallpaperCapture(favoriteStore, autoSave, { null })
    val result = DesktopProfileActivationService(
        library,
        DesktopWallpaperService(onBeforeReplace = { previous -> if (autoSave.isEnabled()) keepPrevious.saveFile(previous) }),
        DesktopColorSchemeService(),
    ).activateWallpaper(profile, library.listInstalled())
    val log = File(dataDir, "scheduled-wallpaper.log")
    log.parentFile?.mkdirs()
    log.appendText("${LocalDate.now()} ${LocalTime.now()} ${profile.name}: ${result.fold({ "success: $it" }, { "failure: ${it.message}" })}\n")
    result.fold({ 0 }, { 1 })
}.getOrElse { failure ->
    val log = File(defaultDataDirectory(), "scheduled-wallpaper.log")
    runCatching {
        log.parentFile?.mkdirs()
        log.appendText("${LocalDate.now()} ${LocalTime.now()} $profileName: failure: ${failure.message}\n")
    }
    1
}

private fun colorFromHex(hex: String): Color {
    val value = hex.removePrefix("#").take(6).toLongOrNull(16) ?: return Color(0xFF007AFF)
    return Color(
        red = ((value shr 16) and 0xFF).toFloat() / 255f,
        green = ((value shr 8) and 0xFF).toFloat() / 255f,
        blue = (value and 0xFF).toFloat() / 255f,
    )
}
