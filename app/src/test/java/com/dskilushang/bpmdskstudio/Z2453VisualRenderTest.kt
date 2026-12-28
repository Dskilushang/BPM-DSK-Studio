package com.dskilushang.bpmdskstudio

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.components.TempoStatusBadge
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareColors
import com.dskilushang.bpmdskstudio.ui.theme.ConsoleResponsiveCalculator
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksTheme
import com.dskilushang.bpmdskstudio.ui.theme.bpmBrushedFaceplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Real Jetpack Compose UI layout verification and native Skia PNG capture tests
 * targeting the exact ZTE Blade A35 (Z2453, Android 14, 720x1600 @ 320dpi -> 800x360 dp)
 * and Tablet (1280x800 dp) viewports.
 *
 * NOTE: These are JVM/Robolectric Compose layout & render proofs executed in GitHub Actions CI,
 * NOT physical hardware tests on a USB-attached Z2453 device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Z2453VisualRenderTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun fixturePads(): List<SamplePadConfig> = SamplePadEngineMath.createDefaultPads().mapIndexed { idx, pad ->
        when (idx) {
            0 -> pad.copy(uri = "content://s/1", title = "Airhorn", triggerMode = SampleTriggerMode.ONE_SHOT, playing = true)
            1 -> pad.copy(uri = "content://s/2", title = "Drop", triggerMode = SampleTriggerMode.HOLD)
            6 -> pad.copy(uri = "content://s/7", title = "Loop128", triggerMode = SampleTriggerMode.LOOP)
            else -> pad
        }
    }

    private fun fixtureSnapshot(): LibrarySnapshot {
        val tracks = listOf(
            LibraryTrack(
                uri = "content://t/1",
                title = "Luanda Sunset",
                artist = "DJ DSK",
                album = "Live Set",
                durationSeconds = 245.0,
                bpm = 126.0,
                format = "flac",
                fileName = "luanda.flac",
                available = true,
                metadataLoaded = true
            ),
            LibraryTrack(
                uri = "content://t/2",
                title = "Midnight Semba",
                artist = "Kalu Beat",
                album = "Club Vol 2",
                durationSeconds = 212.0,
                bpm = 128.0,
                format = "wav",
                fileName = "semba.wav",
                available = true,
                metadataLoaded = true
            )
        )
        return LibrarySnapshot(
            library = tracks,
            playlists = listOf(PlaylistCollection(id = "p1", name = "Set Principal", trackUris = tracks.map { it.uri })),
            activePlaylistId = "p1"
        )
    }

    @Composable
    private fun ConsoleFixture(
        workspaceOpen: Boolean,
        leftModule: WorkspaceModule? = if (workspaceOpen) WorkspaceModule.PLAYLIST else null,
        rightModule: WorkspaceModule? = if (workspaceOpen) WorkspaceModule.LIBRARY else null,
        onAutoFadeTriggered: (AutoFadeDirection) -> Unit = {},
        onDeckAMuteClicked: () -> Unit = {},
        onEqToggleClicked: (Int) -> Unit = {},
        onEqResetClicked: (Int) -> Unit = {}
    ) {
        val telemetry = remember {
            StudioTelemetryState().apply {
                deckAPositionSeconds = 92f
                deckBPositionSeconds = 45f
                deckALevel = 0.72f
                deckBLevel = 0.58f
                masterLevel = 0.76f
            }
        }
        val deckA = DeckUiState(
            metadata = DeckTrackMetadata(
                uri = "content://t/1",
                title = "Luanda Sunset",
                artist = "DJ DSK",
                album = "Live Set",
                bpm = 126.0,
                format = "FLAC",
                durationSeconds = 245.0
            ),
            loaded = true,
            playing = true,
            durationSeconds = 245f,
            cueSeconds = 16f,
            trackNumber = 1
        )
        val deckB = DeckUiState(
            metadata = DeckTrackMetadata(
                uri = "content://t/2",
                title = "Midnight Semba",
                artist = "Kalu Beat",
                album = "Club Vol 2",
                bpm = 128.0,
                format = "WAV",
                durationSeconds = 212.0
            ),
            loaded = true,
            playing = false,
            durationSeconds = 212f,
            cueSeconds = 0f,
            trackNumber = 2
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(BpmHardwareColors.ChassisBg)
        ) {
            val metrics = ConsoleResponsiveCalculator.calculate(maxWidth.value, maxHeight.value)
            TempoDecksTheme(metrics = metrics) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = metrics.outerHorizontalPaddingDp.dp,
                            vertical = metrics.outerVerticalPaddingDp.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(metrics.sectionGapDp.dp)
                ) {
                    // Authentic TopBar matching MainActivity vertical budget
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(metrics.topBarHeightDp.dp)
                            .bpmBrushedFaceplate(cornerRadius = 5.dp)
                            .padding(horizontal = TempoDecksSpacing.Md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (metrics.isCompact) "BPM-DSK PRO" else "BPM-DSK STUDIO PRO",
                            color = BpmHardwareColors.LcdAmber,
                            fontSize = if (metrics.isCompact) 11.sp else metrics.titleFontSp.sp,
                            fontWeight = FontWeight.Black
                        )
                        TempoStatusBadge(
                            label = "AUDIO OK",
                            accent = TempoDecksColors.SuccessAccent,
                            active = true,
                            showLed = true
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(if (workspaceOpen) metrics.upperConsoleWeightOpen else 1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(metrics.sectionGapDp.dp)
                    ) {
                        DeckPanel(
                            deckIndex = 0,
                            title = "PLAYER A",
                            state = deckA,
                            positionProvider = { telemetry.deckAPositionSeconds },
                            levelProvider = { telemetry.deckALevel },
                            accent = BpmHardwareColors.LcdAmber,
                            hasPlaylistTracks = true,
                            workspaceOpen = workspaceOpen,
                            onSeek = {},
                            onLoad = {},
                            onPlay = {},
                            onPause = {},
                            onStop = {},
                            onCue = {},
                            onCup = {},
                            onTrackPrev = {},
                            onTrackNext = {},
                            onSearchBack = {},
                            onSearchForward = {},
                            onToggleAutoNext = {},
                            onToggleRepeat = {},
                            onToggleShuffle = {},
                            modifier = Modifier.weight(1f)
                        )
                        MixerPanel(
                            state = MixerConsoleState(),
                            telemetry = telemetry,
                            samplePads = fixturePads(),
                            compact = metrics.isCompact,
                            workspaceOpen = workspaceOpen,
                            onDeckAVolumeChange = {},
                            onDeckBVolumeChange = {},
                            onMasterVolumeChange = {},
                            onCrossfaderChange = {},
                            onFadeCurveChange = {},
                            onFadeDurationChange = {},
                            onStartAutoFadeDirection = onAutoFadeTriggered,
                            onCancelAutoFade = {},
                            onDeckGainChange = { _, _ -> },
                            onDeckEqChange = { _, _, _ -> },
                            onResetEq = {},
                            onLoadSamplePad = {},
                            onTriggerSamplePad = {},
                            onReleaseSamplePad = {},
                            onStopSamplePad = {},
                            onStopAllSamplePads = {},
                            onSamplePadVolumeChange = { _, _ -> },
                            onSamplePadModeChange = { _, _ -> },
                            onClearSamplePad = {},
                            modifier = Modifier.width(metrics.mixerWidthDp.dp)
                        )
                        DeckPanel(
                            deckIndex = 1,
                            title = "PLAYER B",
                            state = deckB,
                            positionProvider = { telemetry.deckBPositionSeconds },
                            levelProvider = { telemetry.deckBLevel },
                            accent = BpmHardwareColors.LcdCurveCyan,
                            hasPlaylistTracks = true,
                            workspaceOpen = workspaceOpen,
                            onSeek = {},
                            onLoad = {},
                            onPlay = {},
                            onPause = {},
                            onStop = {},
                            onCue = {},
                            onCup = {},
                            onTrackPrev = {},
                            onTrackNext = {},
                            onSearchBack = {},
                            onSearchForward = {},
                            onToggleAutoNext = {},
                            onToggleRepeat = {},
                            onToggleShuffle = {},
                            modifier = Modifier.weight(1f)
                        )
                    }
                    WorkspaceArea(
                        leftModule = leftModule,
                        rightModule = rightModule,
                        onLeftModuleChange = {},
                        onRightModuleChange = {},
                        snapshot = fixtureSnapshot(),
                        libraryBusy = false,
                        deckAEq = DeckEqState(gainDb = 1.5f, lowDb = 4.5f, midDb = -2.0f, highDb = 3.0f),
                        deckBEq = DeckEqState(gainDb = 0f, lowDb = -3.0f, midDb = 2.0f, highDb = 1.5f),
                        compact = metrics.isCompact,
                        onSelectPlaylist = {},
                        onCreatePlaylist = {},
                        onRenamePlaylist = { _, _ -> },
                        onDeletePlaylist = {},
                        onImportLibraryFiles = {},
                        onRefreshLibrary = {},
                        onAddLibraryTrackToActivePlaylist = {},
                        onRemoveLibraryTrack = {},
                        onMovePlaylistTrack = { _, _ -> },
                        onRemovePlaylistTrack = {},
                        onLoadTrackToDeck = { _, _ -> },
                        onRelinkSingleTrack = {},
                        onBatchRelinkMissing = {},
                        onExportActivePlaylist = {},
                        onImportPlaylistJson = {},
                        onDeckGainChange = { _, _ -> },
                        onDeckEqChange = { _, _, _ -> },
                        onResetEq = {},
                        mixerState = MixerConsoleState(
                            deckAVolume = 0.88f,
                            deckBVolume = 0.78f,
                            masterVolume = 0.90f,
                            deckAEq = DeckEqState(gainDb = 1.5f, lowDb = 4.5f, midDb = -2.0f, highDb = 3.0f),
                            deckBEq = DeckEqState(gainDb = 0f, lowDb = -3.0f, midDb = 2.0f, highDb = 1.5f)
                        ),
                        telemetry = telemetry,
                        samplePads = fixturePads(),
                        onToggleDeckAMute = onDeckAMuteClicked,
                        onToggleDeckEqEnabled = onEqToggleClicked,
                        onResetDeckEq = onEqResetClicked,
                        modifier = if (workspaceOpen) {
                            Modifier.weight(metrics.lowerWorkspaceWeightOpen)
                        } else {
                            Modifier.height(metrics.collapsedDockHeightDp.dp)
                        }
                    )
                }
            }
        }
    }

    private fun saveRenderPng(fileName: String) {
        composeRule.waitForIdle()
        val rootView = composeRule.activity.window.decorView.rootView
        if (rootView.width <= 0 || rootView.height <= 0) return
        val outDir = File("build/outputs/visual-renders")
        outDir.mkdirs()
        val bitmap = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        rootView.draw(canvas)
        FileOutputStream(File(outDir, fileName)).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()
    }

    private fun assertThreeColumnOrderingAndNoOverflow(viewportWidthDp: Float, viewportHeightDp: Float) {
        val deckA = composeRule.onNodeWithTag("deck_a_panel").assertIsDisplayed().getUnclippedBoundsInRoot()
        val center = composeRule.onNodeWithTag("central_console_column").assertIsDisplayed().getUnclippedBoundsInRoot()
        val deckB = composeRule.onNodeWithTag("deck_b_panel").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("Deck A left >= 0", deckA.left.value >= -0.5f)
        assertTrue("Deck A right <= center left", deckA.right.value <= center.left.value + 0.5f)
        assertTrue("Center right <= Deck B left", center.right.value <= deckB.left.value + 0.5f)
        assertTrue("Deck B right <= viewport ($viewportWidthDp), was ${deckB.right.value}", deckB.right.value <= viewportWidthDp + 1.5f)
        assertTrue("Deck A bottom <= viewport ($viewportHeightDp)", deckA.bottom.value <= viewportHeightDp + 1.5f)

        // Essential Deck controls exist with usable non-collapsed bounds
        for (tag in listOf("deck_a_play_pause", "deck_a_cue", "deck_a_cup", "deck_b_play_pause", "deck_b_cue", "deck_b_cup")) {
            val b = composeRule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag width must be >= 24dp, was ${b.right.value - b.left.value}", (b.right.value - b.left.value) >= 24f)
            assertTrue("$tag height must be >= 18dp, was ${b.bottom.value - b.top.value}", (b.bottom.value - b.top.value) >= 18f)
        }
    }

    private fun assertAuthentic789456123PadGeometry() {
        val p7 = composeRule.onNodeWithTag("sample_pad_7").assertIsDisplayed().getUnclippedBoundsInRoot()
        val p8 = composeRule.onNodeWithTag("sample_pad_8").assertIsDisplayed().getUnclippedBoundsInRoot()
        val p9 = composeRule.onNodeWithTag("sample_pad_9").assertIsDisplayed().getUnclippedBoundsInRoot()
        val p4 = composeRule.onNodeWithTag("sample_pad_4").assertIsDisplayed().getUnclippedBoundsInRoot()
        val p1 = composeRule.onNodeWithTag("sample_pad_1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val p3 = composeRule.onNodeWithTag("sample_pad_3").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("7 left of 8", p7.left.value < p8.left.value)
        assertTrue("8 left of 9", p8.left.value < p9.left.value)
        assertTrue("Row 7-8-9 above Row 4-5-6", p7.bottom.value <= p4.top.value + 1f)
        assertTrue("Row 4-5-6 above Row 1-2-3", p4.bottom.value <= p1.top.value + 1f)
        assertTrue("1 left of 3", p1.left.value < p3.left.value)
        assertTrue("Pad height must remain touchable (>= 16dp), was ${p7.bottom.value - p7.top.value}", (p7.bottom.value - p7.top.value) >= 16f)
        assertTrue("Pad width must remain touchable (>= 40dp), was ${p7.right.value - p7.left.value}", (p7.right.value - p7.left.value) >= 40f)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi")
    fun z2453_workspaceOpen_directAutoFadeAndZeroOverflow() {
        val fired = mutableListOf<AutoFadeDirection>()
        composeRule.setContent {
            ConsoleFixture(workspaceOpen = true, onAutoFadeTriggered = { fired.add(it) })
        }

        assertThreeColumnOrderingAndNoOverflow(800f, 360f)
        assertAuthentic789456123PadGeometry()

        // Direct 1-tap A->B and B->A triggers accessible without any menu
        composeRule.onNodeWithTag("autofade_a_to_b").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("autofade_b_to_a").assertIsDisplayed().performClick()
        assertEquals(listOf(AutoFadeDirection.A_TO_B, AutoFadeDirection.B_TO_A), fired)

        saveRenderPng("z2453_800x360_open.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi")
    fun z2453_workspaceCollapsed_rendersSamplePlayerAboveCrossfadeSimultaneously() {
        composeRule.setContent {
            ConsoleFixture(workspaceOpen = false)
        }

        assertThreeColumnOrderingAndNoOverflow(800f, 360f)
        assertAuthentic789456123PadGeometry()

        val sample = composeRule.onNodeWithTag("central_sample_player").assertIsDisplayed().getUnclippedBoundsInRoot()
        val xfade = composeRule.onNodeWithTag("central_crossfade_panel").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "SAMPLE PLAYER must sit directly above CROSSFADE (sample.bottom=${sample.bottom.value}, xfade.top=${xfade.top.value})",
            sample.bottom.value <= xfade.top.value + 1f
        )

        saveRenderPng("z2453_800x360_collapsed_simultaneous.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w760dp-h336dp-land-xhdpi")
    fun z2453SafeViewport_workspaceOpen_fitsCleanlyWithoutOverflow() {
        composeRule.setContent {
            ConsoleFixture(workspaceOpen = true)
        }

        assertThreeColumnOrderingAndNoOverflow(760f, 336f)
        assertAuthentic789456123PadGeometry()
        composeRule.onNodeWithTag("autofade_a_to_b").assertIsDisplayed()
        composeRule.onNodeWithTag("autofade_b_to_a").assertIsDisplayed()

        saveRenderPng("z2453_760x336_safe_open.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tablet1280x800_rendersFullSimultaneousBpmStudioProLayout() {
        val fired = mutableListOf<AutoFadeDirection>()
        composeRule.setContent {
            ConsoleFixture(workspaceOpen = true, onAutoFadeTriggered = { fired.add(it) })
        }

        assertThreeColumnOrderingAndNoOverflow(1280f, 800f)
        assertAuthentic789456123PadGeometry()

        val sample = composeRule.onNodeWithTag("central_sample_player").assertIsDisplayed().getUnclippedBoundsInRoot()
        val xfade = composeRule.onNodeWithTag("central_crossfade_panel").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Tablet must display SAMPLE PLAYER above CROSSFADE simultaneously", sample.bottom.value <= xfade.top.value + 1f)

        composeRule.onNodeWithTag("autofade_a_to_b").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("autofade_b_to_a").assertIsDisplayed().performClick()
        assertEquals(listOf(AutoFadeDirection.A_TO_B, AutoFadeDirection.B_TO_A), fired)

        saveRenderPng("tablet_1280x800_simultaneous.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi")
    fun z2453_mixerAndEqualizerRack_rendersAllFiveModulesAndControlsWithoutOverflow() {
        var muteCount = 0
        val toggledEq = mutableListOf<Int>()
        val resetEq = mutableListOf<Int>()
        composeRule.setContent {
            ConsoleFixture(
                workspaceOpen = true,
                leftModule = WorkspaceModule.MIXER,
                rightModule = WorkspaceModule.EQ_FX,
                onDeckAMuteClicked = { muteCount++ },
                onEqToggleClicked = { toggledEq.add(it) },
                onEqResetClicked = { resetEq.add(it) }
            )
        }

        assertThreeColumnOrderingAndNoOverflow(800f, 360f)
        assertAuthentic789456123PadGeometry()

        // Verify authentic BPM Studio Pro 4-strip Mixer + Graphic Equalizer rack
        composeRule.onNodeWithTag("bpm_mixer_rack").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_strip_a").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_strip_b").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_strip_sampler").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_strip_master").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_mute_a").assertIsDisplayed().performClick()
        assertEquals(1, muteCount)

        composeRule.onNodeWithTag("bpm_equalizer_rack").assertIsDisplayed()
        composeRule.onNodeWithTag("eq_curve_lcd").assertIsDisplayed()
        composeRule.onNodeWithTag("eq_fader_low").assertIsDisplayed()
        composeRule.onNodeWithTag("eq_fader_mid").assertIsDisplayed()
        composeRule.onNodeWithTag("eq_fader_high").assertIsDisplayed()
        composeRule.onNodeWithTag("eq_select_deck_b").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("eq_toggle_on").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("eq_reset_btn").assertIsDisplayed().performClick()
        assertEquals(listOf(1), toggledEq)
        assertEquals(listOf(1), resetEq)

        saveRenderPng("z2453_800x360_mixer_equalizer.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tablet1280x800_mixerAndEqualizerRack_rendersAllFiveBpmStudioProModules() {
        composeRule.setContent {
            ConsoleFixture(
                workspaceOpen = true,
                leftModule = WorkspaceModule.MIXER,
                rightModule = WorkspaceModule.EQ_FX
            )
        }

        assertThreeColumnOrderingAndNoOverflow(1280f, 800f)
        assertAuthentic789456123PadGeometry()
        composeRule.onNodeWithTag("central_sample_player").assertIsDisplayed()
        composeRule.onNodeWithTag("central_crossfade_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("bpm_mixer_rack").assertIsDisplayed()
        composeRule.onNodeWithTag("bpm_equalizer_rack").assertIsDisplayed()
        composeRule.onNodeWithTag("eq_curve_lcd").assertIsDisplayed()
        composeRule.onNodeWithTag("eq_over_led").assertIsDisplayed()

        saveRenderPng("tablet_1280x800_mixer_equalizer.png")
    }
}
