package com.armsx2.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import com.armsx2.GameInfo
import com.armsx2.ui.touch.TouchControls
import com.armsx2.navigation.AppRoute
import com.armsx2.navigation.UiNavigator

@Composable
fun SettingsQuickAccess(game: GameInfo?, onMemoryCards: () -> Unit = {
    UiNavigator.navigate(AppRoute.MemoryCardManager(game))
}) {
    TouchControls.ensureLoaded()
    Column {
        ToggleRow("On-screen controls", TouchControls.visibilityMode.intValue != 0,
            "Off keeps gamepad buttons hidden across taps and restarts. On uses automatic visibility. Shared across games.") {
            TouchControls.setVisibilityMode(if (it) 11 else 0)
        }
        OutlinedButton(onClick = onMemoryCards) { Text("Select / manage memory cards") }
        Text("Choose a card for slot 1 or slot 2, or create and import cards.")
    }
}
