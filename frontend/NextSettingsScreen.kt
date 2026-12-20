// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.armsx2.GameInfo
import com.armsx2.config.Settings
import com.armsx2.navigation.SettingsCategory
import com.armsx2.navigation.AppRoute
import com.armsx2.navigation.UiNavigator
import com.armsx2.ui.InGameOverlay
import com.armsx2.ui.common.DriverManagerSection
import com.armsx2.ui.settings.*
import com.armsx2.ui.settingshub.SettingsCategoryNav
import com.armsx2.ui.settingshub.SettingsViewModel
import kotlin.math.abs

enum class NextSettingsPage(val title: String, val summary: String, val category: SettingsCategory) {
    Performance("Performance", "EE cycle rate and cycle skip", SettingsCategory.Performance),
    Graphics("Graphics Settings", "GPU, resolution, filtering and display", SettingsCategory.Graphics),
    Controls("Controls", "All controller, touch, profile and motion controls", SettingsCategory.Controls),
    Hotkeys("Hotkeys", "Shortcuts for saves, menus and game actions", SettingsCategory.Hotkeys),
    OnScreen("On-Screen Options", "Performance indicators and on-screen display", SettingsCategory.OnScreen),
    MemoryCards("Memory Cards", "Select cards for slot 1 and slot 2; create or import cards", SettingsCategory.Info),
}

object NextSettingsLinks {
    private var controllerGame: GameInfo? = null
    fun usesPlatformBack(): Boolean = when (val route = UiNavigator.route.value) {
        is AppRoute.Settings -> (route.game ?: com.armsx2.runtime.MainActivityRuntime.currentGame.value)?.serial == NextInstallation.SERIAL
        AppRoute.ControllerManager -> controllerGame != null
        else -> false
    }
    fun openControllers(game: GameInfo) {
        controllerGame = game
        UiNavigator.navigate(AppRoute.ControllerManager)
    }
    fun clearControllerReturn() { controllerGame = null }
    fun takeControllerReturn(): GameInfo? = controllerGame.also { controllerGame = null }
}

@Composable
fun NextSettingsScreen(game: GameInfo, initialCategory: SettingsCategory, onBack: () -> Unit,
                       viewModel: SettingsViewModel = viewModel()) {
    val page = NextSettingsPage.entries.firstOrNull { it.category == initialCategory }
    val pageName = page?.name
    fun select(value: NextSettingsPage) { UiNavigator.navigate(AppRoute.Settings(value.category, game)) }
    fun back() { if (page != null) UiNavigator.navigate(AppRoute.Settings(SettingsCategory.General, game)) else onBack() }
    BackHandler { back() }
    LaunchedEffect(game.settingsKey) { viewModel.load(SettingsCategory.Performance, game) }
    DisposableEffect(pageName) {
        val cycle: (Int) -> Unit = { direction ->
            val index = page?.ordinal ?: 0
            val count = NextSettingsPage.entries.size
            select(NextSettingsPage.entries[(index + direction + count) % count])
        }
        SettingsCategoryNav.cycle = cycle
        onDispose {
            if (SettingsCategoryNav.cycle === cycle) SettingsCategoryNav.cycle = null
        }
    }
    MaterialTheme(colorScheme = nextColors()) {
    if (page == NextSettingsPage.MemoryCards) {
        com.armsx2.ui.memorycards.MemoryCardScreen(onBack = { back() }, game = game)
    } else {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                NextButton(onClick = { back() }) { Text(if (page == null) "Back to NEXT" else "Back") }
                Column(Modifier.weight(1f)) {
                    Text(page?.title ?: "NCAA NEXT Settings", style = MaterialTheme.typography.titleLarge)
                    Text(when (page) {
                        NextSettingsPage.Hotkeys -> "Shared controller shortcuts"
                        NextSettingsPage.Controls -> "NEXT controls & device preferences"
                        null -> "Game settings & controls"
                        else -> "NCAA NEXT game profile"
                    }, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
            if (viewModel.uiState.value.game?.settingsKey != game.settingsKey) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 840.dp
                Row(Modifier.fillMaxSize()) {
                    if (wide) Column(Modifier.width(232.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        NextPageButtons(page, ::select)
                    }
                    key(pageName) {
                        val scroll = rememberScrollState()
                        if (page == NextSettingsPage.Performance || page == NextSettingsPage.Graphics) ControllerAutoScroll(scroll)
                        CompositionLocalProvider(LocalSettingsScrollState provides scroll) {
                            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                if (page == null) {
                                    Text("Make the game work for your device.", style = MaterialTheme.typography.headlineSmall)
                                    Text("Choose a category. Changes save automatically. Graphics API, GPU driver and thread changes take effect the next time you start the game.")
                                    if (!wide) NextPageButtons(null, ::select)
                                    SettingsQuickAccess(game, onMemoryCards = { select(NextSettingsPage.MemoryCards) })
                                    NextSettingsGroup("Starting defaults") {
                                        Text("Deinterlacing: None · Mipmapping: Off\nTexture replacement: Legacy · Async: On · Precache: Off\nBilinear / Trilinear: PS2 · MTVU: On\nSkip BIOS, GameDB fixes and compatibility patches: On")
                                        Text("Vulkan is the default graphics API. The options in each category remain editable.", style = MaterialTheme.typography.bodySmall)
                                    }
                                } else {
                                    Text("Changes save automatically. Restart the game after changing graphics options.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    when (page) {
                                        NextSettingsPage.Performance -> NextPerformanceSettings(viewModel.settings)
                                        NextSettingsPage.Graphics -> NextGraphicsSettings(viewModel.settings)
                                        NextSettingsPage.Controls -> {
                                            SettingsQuickAccess(game, onMemoryCards = { select(NextSettingsPage.MemoryCards) })
                                            NextButton(onClick = { NextSettingsLinks.openControllers(game) }) { Text("Controller devices & bindings") }
                                            PadTab(viewModel.settings)
                                        }
                                        NextSettingsPage.Hotkeys -> HotkeysTab(viewModel.settings)
                                        NextSettingsPage.OnScreen -> OverlayTab(viewModel.settings)
                                        NextSettingsPage.MemoryCards -> Unit
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
    }
}

@Composable
private fun NextPageButtons(selected: NextSettingsPage?, onSelect: (NextSettingsPage) -> Unit) {
    NextSettingsPage.entries.forEach { page ->
        OutlinedCard(onClick = { onSelect(page) }, modifier = Modifier.fillMaxWidth()
            .controllerFocusable("next.settings.${page.name}", onConfirm = { onSelect(page) }),
            colors = CardDefaults.outlinedCardColors(containerColor = if (page == selected)
                MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(page.title, style = MaterialTheme.typography.titleMedium)
                Text(page.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NextSettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

private fun edit(state: MutableState<Settings>, field: String, value: Any) {
    InGameOverlay.saveSettings(state.value.withJson { put(field, value) })
}

@Composable
private fun NextChoice(label: String, options: List<String>, selected: Int, description: String? = null, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val id = "next.choice.$label"
    fun choose(index: Int) {
        com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.SELECT)
        onChange(index); open = false
    }
    OutlinedCard(onClick = { open = true }, modifier = Modifier.fillMaxWidth().controllerFocusable(
        id, onConfirm = { open = true }, onLeft = { choose((selected - 1).coerceIn(0, options.lastIndex)) },
        onRight = { choose((selected + 1).coerceIn(0, options.lastIndex)) })) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(options.getOrNull(selected) ?: "Custom", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Change", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
    if (open) {
        val scroll = rememberScrollState()
        val height = (LocalConfiguration.current.screenHeightDp - 32).coerceAtLeast(180).dp
        com.armsx2.ui.common.PadModal(id, onDismiss = { open = false },
            initialFocusId = "$id.option.${selected.coerceIn(0, options.lastIndex)}", scrollState = scroll) {
            MaterialTheme(colorScheme = nextColors()) {
                Surface(Modifier.padding(16.dp).widthIn(max = 520.dp).heightIn(max = height),
                    shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(label, style = MaterialTheme.typography.titleLarge)
                        Column(Modifier.weight(1f, fill = false).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            options.forEachIndexed { index, option ->
                                OutlinedButton(onClick = { choose(index) }, modifier = Modifier.fillMaxWidth()
                                    .controllerFocusable("$id.option.$index", onConfirm = { choose(index) })) {
                                    Text(if (index == selected) "$option  •  Selected" else option)
                                }
                            }
                        }
                        NextButton(onClick = { open = false }, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
                    }
                }
            }
        }
    }
}

@Composable
private fun NextPerformanceSettings(state: MutableState<Settings>) {
    val s = state.value
    NextSettingsGroup("CPU performance") {
        IntSliderRow("EE Cycle Rate", s.eeCycleRate, -3, 3,
            description = "Lower rates can help slower devices, but may reduce the game's speed or accuracy.",
            valueFormatter = { listOf("50%", "60%", "75%", "100%", "130%", "180%", "300%").getOrNull(it + 3) ?: it.toString() },
            onChange = { edit(state, "eeCycleRate", it) })
        SettingsDivider()
        IntSliderRow("EE Cycle Skip", s.eeCycleSkip, 0, 3,
            description = "0 is off. Higher values can improve speed at the cost of smoothness and timing.",
            onChange = { edit(state, "eeCycleSkip", it) })
    }
}

@Composable
private fun NextGraphicsSettings(state: MutableState<Settings>) {
    val s = state.value
    NextSettingsGroup("Graphics API & GPU driver") {
        val apis = listOf("vulkan", "opengl", "software", "auto")
        NextChoice("Graphics API", listOf("Vulkan", "OpenGL", "Software", "Auto"), apis.indexOf(s.renderer),
            "Vulkan is the NEXT default. A change takes effect after restarting the game.") { edit(state, "renderer", apis[it]) }
        if (s.renderer == "vulkan") DriverManagerSection()
        else if (s.renderer == "opengl") com.armsx2.ui.common.AngleDriverSection(s.useAngleOpenGL) { edit(state, "useAngleOpenGL", it) }
        else Text("Select Vulkan to import a downloaded GPU driver ZIP or choose an installed Vulkan driver.", style = MaterialTheme.typography.bodySmall)
    }
    NextSettingsGroup("Resolution & filtering") {
        val scales = UPSCALE_OPTIONS
        NextChoice("Upscale Resolution", scales.map { it.label }, scales.indexOfFirst { abs(it.value - s.upscaleFloat) < 0.001f },
            "Higher resolution is sharper and increases GPU load.") { edit(state, "upscaleFloat", scales[it].value) }
        IntSliderRow("Custom upscale resolution", (s.upscaleFloat * 100).toInt().coerceIn(25, 800), 25, 800,
            valueFormatter = { "%.2fx".format(it / 100f) }, onChange = { edit(state, "upscaleFloat", it / 100f) })
        val aniso = listOf(0, 2, 4, 8, 16)
        NextChoice("Anisotropic Filtering", listOf("Off", "2x", "4x", "8x", "16x"), aniso.indexOf(s.maxAnisotropy)) { edit(state, "maxAnisotropy", aniso[it]) }
        NextChoice("Texture Filtering", listOf("Nearest", "Forced", "PS2", "Sprite"), s.textureFiltering) { edit(state, "textureFiltering", it) }
        ToggleRow("GS Multi-Thread", s.gsBackThreadMode >= 3,
            "Moves graphics work to a separate thread. Requires a game restart.") { edit(state, "gsBackThreadMode", if (it) 3 else 0) }
    }
    NextSettingsGroup("Display") {
        NextChoice("Display Mode", listOf("Stretch", "Auto", "4:3", "16:9", "10:7", "21:9", "20:9", "19.5:9", "Custom"), s.aspectRatio) { edit(state, "aspectRatio", it) }
        if (s.aspectRatio == 8) IntSliderRow("Custom aspect ratio", (s.customAspectRatio * 100).toInt().coerceIn(50, 500), 50, 500,
            valueFormatter = { "%.2f:1".format(it / 100f) }, onChange = { edit(state, "customAspectRatio", it / 100f) })
        NextChoice("Display Filter", listOf("Nearest", "Smooth", "Sharp"), s.displayBilinear) { edit(state, "displayBilinear", it) }
        ToggleRow("VSync", s.vsyncEnable) { edit(state, "vsyncEnable", it) }
        ToggleRow("Shadeboost", s.shadeBoost) { edit(state, "shadeBoost", it) }
        if (s.shadeBoost) {
            IntSliderRow("Brightness", s.shadeBoostBrightness, 1, 100, onChange = { edit(state, "shadeBoostBrightness", it) })
            IntSliderRow("Contrast", s.shadeBoostContrast, 1, 100, onChange = { edit(state, "shadeBoostContrast", it) })
            IntSliderRow("Saturation", s.shadeBoostSaturation, 1, 100, onChange = { edit(state, "shadeBoostSaturation", it) })
            IntSliderRow("Gamma", s.shadeBoostGamma, 1, 100, onChange = { edit(state, "shadeBoostGamma", it) })
        }
        ToggleRow("FXAA", s.fxaa) { edit(state, "fxaa", it) }
        val upscalers = listOf(Settings.UPSCALER_OFF, Settings.UPSCALER_FSR1, Settings.UPSCALER_SGSR, Settings.UPSCALER_SGSR_EDGE)
        NextChoice("Display Upscaler", listOf("Off", "FSR 1", "SGSR", "SGSR Edge"), upscalers.indexOf(s.upscaler)) { edit(state, "upscaler", upscalers[it]) }
        when (s.upscaler) {
            Settings.UPSCALER_FSR1 -> IntSliderRow("FSR sharpness", s.fsrSharpness, 0, 100, onChange = { edit(state, "fsrSharpness", it) })
            Settings.UPSCALER_SGSR, Settings.UPSCALER_SGSR_EDGE -> IntSliderRow("SGSR sharpness", s.sgsrSharpness, 0, 200, onChange = { edit(state, "sgsrSharpness", it) })
            else -> {
                NextChoice("CAS Sharpening", listOf("Off", "Sharpen", "Sharpen & Resize"), s.casMode) { edit(state, "casMode", it) }
                if (s.casMode != 0) IntSliderRow("CAS strength", s.casSharpness, 0, 100, onChange = { edit(state, "casSharpness", it) })
            }
        }
        if (s.upscaler in upscalers.drop(1)) Text("The selected display upscaler supplies sharpening. Turn it off to use CAS sharpening.", style = MaterialTheme.typography.bodySmall)
    }
    NextSettingsGroup("Blending & anti-aliasing") {
        NextChoice("Blending Accuracy", listOf("Minimum", "Basic", "Medium", "High", "Full", "Maximum"), s.accurateBlendingUnit,
            "Higher accuracy can fix rendering issues and increases GPU load.") { edit(state, "accurateBlendingUnit", it) }
        ToggleRow("HW AA1", s.hwAa1, "PS2 edge anti-aliasing. Requires a game restart.") { edit(state, "hwAa1", it) }
    }
    NextSettingsGroup("Advanced graphics") {
        ToggleRow("Anti-Blur", s.antiBlur) { edit(state, "antiBlur", it) }
        ToggleRow("Sync to Host Refresh", s.syncToHostRefresh) { edit(state, "syncToHostRefresh", it) }
        NextChoice("Dithering", listOf("Off", "Scaled", "Unscaled", "Force 32-bit"), s.dithering) { edit(state, "dithering", it) }
    }
}
