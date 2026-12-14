@file:OptIn(ExperimentalTestApi::class)

package com.frigatetv.app.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import com.frigatetv.app.AppState
import com.frigatetv.app.Connection
import com.frigatetv.app.data.CameraInfo
import com.frigatetv.app.data.ServerProfile
import com.frigatetv.app.ui.live.LiveScreen
import org.junit.Test
import org.robolectric.annotation.Config

class LiveScreenTest : FrigateUiTest() {

    @Test
    @Config(qualifiers = "w360dp-h800dp-port")
    fun fullscreenTouchControlsWrapAndReturnToTheCurrentCamera() {
        showLiveCameras("door", "garage", "yard")
        compose.onNodeWithText("Yard").performScrollTo().performTouchInput { click() }
        compose.onNodeWithText("Next").performTouchInput { click() }
        compose.onNodeWithText("Door").assertIsDisplayed()
        compose.onNodeWithText("Previous").performTouchInput { click() }
        compose.onNodeWithText("Yard").assertIsDisplayed()
        compose.onNodeWithText("Camera grid").performTouchInput { click() }
        // The last fullscreen camera is now both the featured camera and a rail tile.
        compose.onAllNodesWithText("Yard").assertCountEquals(2)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port")
    fun singleCameraOffersOnlyTheGridNavigationButton() {
        showLiveCameras("door")
        compose.onNode(hasText("Door") and hasClickAction()).performTouchInput { click() }
        compose.onNodeWithText("Camera grid").assertIsDisplayed()
        compose.onAllNodesWithText("Previous").assertCountEquals(0)
        compose.onAllNodesWithText("Next").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television")
    fun fullscreenOnTvUsesRemoteInsteadOfTouchButtons() {
        showLiveCameras("door", "garage", "yard")
        compose.onNodeWithText("Garage").performClick()
        compose.onNodeWithText("Switch camera").assertIsDisplayed()
        compose.onAllNodesWithText("Next").assertCountEquals(0)
        compose.onNodeWithText("Garage").performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithText("Yard").assertIsDisplayed()
    }

    private fun showLiveCameras(vararg ids: String) {
        // Navigation does not need a network or a decoder.
        val state = AppState(
            active = ServerProfile(name = HOME_PROFILE_NAME, host = "localhost"),
            connection = Connection.Connected("test"),
            cameras = ids.map { CameraInfo(it, true, null, null, null, null) },
        )
        compose.setContent {
            FrigateTvTheme {
                LiveScreen(state, {}, {}, {}, {}, remember { FocusRequester() })
            }
        }
    }

    @Test
    fun gridRendersATileForEachCamera() {
        launchApp()
        waitForText("Front")
        // The featured camera also has a rail tile, so a name can match more than one node.
        listOf("Front", "Back", "Mailbox", "Driveway", "Reolink Camera").forEach { camera ->
            compose.onAllNodesWithText(camera).onFirst().assertIsDisplayed()
        }
        compose.onAllNodes(hasText("No enabled cameras on this server.")).assertCountEquals(0)
    }

    @Test
    fun tilesShowOfflineWhenTheirStreamFails() {
        // The RTSP port is closed, so each camera's stream errors out and its tile reports OFFLINE.
        launchApp()
        waitForText("OFFLINE", timeoutMs = 30_000)
        waitForTextContaining("Offline · retrying")
        compose.onAllNodesWithText("Front").onFirst().assertIsDisplayed()
    }

    @Test
    fun unreachableServerShowsRetryPanel() {
        launchApp(reachable = false)
        waitForText("Can't reach $HOME_PROFILE_NAME")
        compose.onNodeWithText("http://127.0.0.1:${frigate.port}").assertIsDisplayed()
        compose.onNodeWithText("Retry now").assertIsDisplayed()
        compose.onNodeWithText("Server profiles").assertIsDisplayed()
        compose.onNodeWithText("Retrying automatically.").assertIsDisplayed()
    }
}
