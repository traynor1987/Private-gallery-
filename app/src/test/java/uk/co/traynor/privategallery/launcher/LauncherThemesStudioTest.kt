package uk.co.traynor.privategallery.launcher

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LauncherThemesStudioTest {
    @Test fun presetsChangeOnlyAppearanceAndKeepBothLayouts() {
        val homeApp = LauncherItem.App("example.notes/.Main")
        val previous = NovaLauncherState(
            configured = true,
            cover = LauncherLayout(pages = listOf(listOf(homeApp))),
            inner = LauncherLayout(pages = listOf(listOf(LauncherItem.Workspace, LauncherItem.Folder(
                "Work", listOf(homeApp.component, "example.calendar/.Main"),
            ))), dock = listOf(homeApp)),
            widgets = listOf(LauncherWidget(25, "example.widgets/.Clock", true)),
            launchCounts = mapOf(homeApp.component to 4),
            hideBlocked = true,
        )
        val presets = LauncherLook.entries.map { it.preset(previous.appearance) }
        assertEquals(3, presets.toSet().size)
        for (preset in presets) {
            val updated = previous.copy(appearance = preset)
            assertNotEquals(previous.appearance, updated.appearance)
            assertEquals(previous, updated.copy(appearance = previous.appearance))
            assertEquals(updated, LauncherLayoutCodec.decode(LauncherLayoutCodec.encode(updated, false), false))
        }
    }

    @Test fun portableAppearanceRoundTripsWithoutLauncherContents() {
        val appearance = LauncherLook.FLOATING.preset(LauncherAppearance(theme = LauncherTheme.LIGHT)).copy(
            studio = LauncherStudioStyle(
                look = LauncherLook.FLOATING, typeface = LauncherTypeface.EDITORIAL, widgetFrame = LauncherWidgetFrame.GLASS,
                motion = LauncherMotion.SMOOTH, innerGrid = LauncherGrid.COMPACT, customAccent = 0xAA5500,
                schedule = LauncherColourSchedule(6, 22), folder = LauncherFolderAppearance(LauncherFolderMode.LIST),
            ),
        )
        val bytes = LauncherThemePresetCodec.encode(appearance)
        assertEquals(appearance, LauncherThemePresetCodec.decode(bytes))
        val root = JSONObject(bytes.decodeToString())
        assertEquals(setOf("type", "schema", "appearance"), root.keys().asSequence().toSet())
        assertFalse(bytes.decodeToString().contains("launchCounts"))
    }

    @Test fun malformedThemeCannotMutateOrReplaceLauncherData() {
        val good = LauncherThemePresetCodec.encode(LauncherAppearance(studio = LauncherStudioStyle(customAccent = 34)))
        val extra = JSONObject(good.decodeToString()).put("cover", JSONObject())
        val badColor = JSONObject(good.decodeToString()).apply {
            getJSONObject("appearance").getJSONObject("studio").put("customAccent", -1)
        }
        val deep = "{\"data\":${"[".repeat(18)}0${"]".repeat(18)}}".encodeToByteArray()
        val invalid = listOf(extra.toString().encodeToByteArray(), badColor.toString().encodeToByteArray(),
            deep, good + 0.toByte(), ByteArray(LauncherThemePresetCodec.MAX_BYTES + 1), byteArrayOf(0xC3.toByte()),
            LauncherLayoutCodec.encode(NovaLauncherState(), true).encodeToByteArray())
        for (bytes in invalid) assertThrows(Exception::class.java) { LauncherThemePresetCodec.decode(bytes) }
    }

    @Test fun optionalStyleCanRecoverLocallyWithoutDiscardingLegacyLayout() {
        val original = NovaLauncherState(configured = true, cover = LauncherLayout(pages = listOf(listOf(
            LauncherItem.App("example.app/.Main"),
        ))))
        val raw = LauncherLayoutCodec.encode(original, false)
        assertEquals(original, LauncherLayoutCodec.decode(raw, false))
        val changed = JSONObject(raw).apply { getJSONObject("appearance").put("studio", JSONObject().put("unexpected", true)) }
        assertEquals(original, LauncherLayoutCodec.decode(changed.toString(), false))
    }

    @Test fun localHoursAndIndependentFoldGridUseExistingFallbacks() {
        val lightDay = LauncherColourSchedule(7, 20)
        assertEquals(LauncherTheme.DARK, lightDay.themeAt(6))
        assertEquals(LauncherTheme.LIGHT, lightDay.themeAt(7))
        assertEquals(LauncherTheme.DARK, lightDay.themeAt(20))
        val lightNight = LauncherColourSchedule(20, 7)
        assertEquals(LauncherTheme.LIGHT, lightNight.themeAt(0))
        assertEquals(LauncherTheme.DARK, lightNight.themeAt(11))
        assertThrows(IllegalArgumentException::class.java) { LauncherColourSchedule(7, 7) }
        val cover = LauncherAppearance(grid = LauncherGrid.STANDARD)
        val split = cover.copy(studio = LauncherStudioStyle(innerGrid = LauncherGrid.COMPACT))
        assertEquals(4, split.gridFor(false).columns(false))
        assertEquals(5, split.gridFor(true).columns(true))
        assertEquals(4, cover.gridFor(true).columns(true))
    }

    @Test fun oldInactiveSnowRemainsOffAndExplicitOwnerWallpaperSnowPersists() {
        val old = LauncherAppearance(wallpaper = LauncherWallpaper.DEVICE, snowfall = LauncherSnowfall.LIGHT)
        assertEquals(LauncherSnowfall.OFF, old.effectiveSnowfall())
        val oldBytes = LauncherThemePresetCodec.encode(old)
        assertFalse(JSONObject(oldBytes.decodeToString()).getJSONObject("appearance").has("snowOnOwnerWallpaper"))
        assertEquals(old, LauncherThemePresetCodec.decode(oldBytes))
        val chosen = old.withSnowfall(LauncherSnowfall.MEDIUM)
        assertEquals(LauncherSnowfall.MEDIUM, chosen.effectiveSnowfall())
        assertEquals(LauncherWallpaper.DEVICE, chosen.wallpaper)
        assertEquals(chosen, LauncherThemePresetCodec.decode(LauncherThemePresetCodec.encode(chosen)))
        val state = NovaLauncherState(configured = true, appearance = chosen)
        assertEquals(state, LauncherLayoutCodec.decode(LauncherLayoutCodec.encode(state, false), false))
        assertEquals(LauncherSnowfall.OFF, chosen.withSnowfall(LauncherSnowfall.OFF).effectiveSnowfall())
        assertFalse(chosen.withSnowfall(LauncherSnowfall.OFF).snowOnOwnerWallpaper)
        val paletteOnly = old.copy(christmasPalette = LauncherChristmasPalette.MIDNIGHT_BLUE)
        assertEquals(LauncherSnowfall.LIGHT, paletteOnly.effectiveSnowfall())
        assertEquals(LauncherSnowfall.OFF, paletteOnly.copy(christmasPalette = LauncherChristmasPalette.OFF).effectiveSnowfall())
    }

    @Test fun malformedIndependentSnowOptInCannotBeActivated() {
        val selected = LauncherAppearance(snowfall = LauncherSnowfall.HEAVY, snowOnOwnerWallpaper = true)
        val invalid = JSONObject(LauncherLayoutCodec.encode(NovaLauncherState(appearance = selected), false)).apply {
            getJSONObject("appearance").put("snowOnOwnerWallpaper", "true")
        }
        val recovered = LauncherLayoutCodec.decode(invalid.toString(), false).appearance
        assertFalse(recovered.snowOnOwnerWallpaper)
        assertEquals(LauncherSnowfall.OFF, recovered.effectiveSnowfall())
        val preset = JSONObject(LauncherThemePresetCodec.encode(selected).decodeToString()).apply {
            getJSONObject("appearance").put("snowOnOwnerWallpaper", "true")
        }
        assertThrows(Exception::class.java) { LauncherThemePresetCodec.decode(preset.toString().encodeToByteArray()) }
    }

    @Test fun legacyPortableLayoutAndBackupOmitOnlyIndependentSnowOptIn() {
        val selected = LauncherAppearance(wallpaper = LauncherWallpaper.DEVICE,
            snowfall = LauncherSnowfall.HEAVY, snowOnOwnerWallpaper = true)
        val original = NovaLauncherState(configured = true, appearance = selected,
            cover = LauncherLayout(pages = listOf(listOf(LauncherItem.App("example.notes/.Main")))))
        val legacyProjection = original.copy(appearance = selected.copy(snowOnOwnerWallpaper = false))
        val portable = LauncherLayoutCodec.encode(original, portable = true)
        assertEquals(LauncherLayoutCodec.encode(legacyProjection, portable = true), portable)
        val appearance = JSONObject(portable).getJSONObject("appearance")
        // Exact Build 106 optional appearance key inventory, in addition to required keys.
        val required = setOf("wallpaper", "theme", "accent", "iconShape", "iconSize", "labels", "grid", "dock")
        val legacyAllowed = required + setOf("iconStyle", "studio", "christmasPalette", "snowfall").filter(appearance::has)
        assertEquals(legacyAllowed, appearance.keys().asSequence().toSet())
        assertFalse(appearance.has("snowOnOwnerWallpaper"))
        assertEquals("HEAVY", appearance.getString("snowfall"))
        val restored = LauncherLayoutCodec.decode(portable, portable = true)
        assertEquals(legacyProjection.appearance, restored.appearance)
        assertEquals(original.cover, restored.cover)
        assertEquals(original.inner, restored.inner)
        assertEquals(LauncherSnowfall.OFF, restored.appearance.effectiveSnowfall())
        assertEquals(selected, LauncherLayoutCodec.decode(LauncherLayoutCodec.encode(original, false), false).appearance)
        assertEquals(selected, LauncherThemePresetCodec.decode(LauncherThemePresetCodec.encode(selected)))

        val archive = uk.co.traynor.privategallery.core.backup.PortableLauncherWorkspace.encode(original)
        val legacyArchive = uk.co.traynor.privategallery.core.backup.PortableLauncherWorkspace.encode(legacyProjection)
        assertEquals(legacyArchive.decodeToString(), archive.decodeToString())
        assertEquals(portable, JSONObject(archive.decodeToString()).getJSONObject("layout").toString())
        assertFalse(JSONObject(archive.decodeToString()).getJSONObject("layout").getJSONObject("appearance").has("snowOnOwnerWallpaper"))

        val seasonal = original.copy(appearance = selected.copy(christmasPalette = LauncherChristmasPalette.WINTER_WHITE))
        val seasonalLegacy = seasonal.copy(appearance = seasonal.appearance.copy(snowOnOwnerWallpaper = false))
        val seasonalPortable = LauncherLayoutCodec.encode(seasonal, portable = true)
        assertEquals(LauncherLayoutCodec.encode(seasonalLegacy, portable = true), seasonalPortable)
        val seasonalRestored = LauncherLayoutCodec.decode(seasonalPortable, portable = true)
        assertEquals(LauncherChristmasPalette.WINTER_WHITE, seasonalRestored.appearance.christmasPalette)
        assertEquals(LauncherSnowfall.HEAVY, seasonalRestored.appearance.effectiveSnowfall())
        assertEquals(seasonal.appearance, LauncherLayoutCodec.decode(LauncherLayoutCodec.encode(seasonal, false), false).appearance)
        assertEquals(seasonal.appearance, LauncherThemePresetCodec.decode(LauncherThemePresetCodec.encode(seasonal.appearance)))
        assertEquals(uk.co.traynor.privategallery.core.backup.PortableLauncherWorkspace.encode(seasonalLegacy).decodeToString(),
            uk.co.traynor.privategallery.core.backup.PortableLauncherWorkspace.encode(seasonal).decodeToString())
    }

    @Test fun denseFolderPreviewIsLocalAndPortableLayoutKeepsLegacyFolderKeys() {
        val folder = LauncherFolderAppearance(mode = LauncherFolderMode.EXPANDED, labels = false, opaque = false,
            iconSize = LauncherIconSize.LARGE, previewDensity = LauncherFolderPreviewDensity.THREE_BY_THREE)
        val appearance = LauncherAppearance(studio = LauncherStudioStyle(folder = folder))
        val state = NovaLauncherState(configured = true, appearance = appearance,
            cover = LauncherLayout(pages = listOf(listOf(LauncherItem.App("example.notes/.Main")))))
        val legacy = state.copy(appearance = appearance.copy(studio = appearance.studio.copy(
            folder = folder.copy(previewDensity = LauncherFolderPreviewDensity.TWO_BY_TWO))))
        assertEquals(state, LauncherLayoutCodec.decode(LauncherLayoutCodec.encode(state, false), false))
        assertEquals(appearance, LauncherThemePresetCodec.decode(LauncherThemePresetCodec.encode(appearance)))
        val portable = LauncherLayoutCodec.encode(state, true)
        assertEquals(LauncherLayoutCodec.encode(legacy, true), portable)
        val keys = JSONObject(portable).getJSONObject("appearance").getJSONObject("studio").getJSONObject("folder").keys().asSequence().toSet()
        assertEquals(setOf("mode", "labels", "opaque", "iconSize"), keys)
        val restored = LauncherLayoutCodec.decode(portable, true)
        assertEquals(legacy.appearance, restored.appearance)
        assertEquals(state.cover, restored.cover)
        assertEquals(state.inner, restored.inner)
        assertEquals(uk.co.traynor.privategallery.core.backup.PortableLauncherWorkspace.encode(legacy).decodeToString(),
            uk.co.traynor.privategallery.core.backup.PortableLauncherWorkspace.encode(state).decodeToString())
    }

    @Test fun malformedDensePreferenceFallsBackLocallyWithoutLosingOtherFolderSettings() {
        val folder = LauncherFolderAppearance(mode = LauncherFolderMode.LIST, labels = false, opaque = false,
            previewDensity = LauncherFolderPreviewDensity.THREE_BY_THREE)
        val appearance = LauncherAppearance(studio = LauncherStudioStyle(folder = folder, look = LauncherLook.FLOATING))
        val state = NovaLauncherState(appearance = appearance)
        val local = JSONObject(LauncherLayoutCodec.encode(state, false)).apply {
            getJSONObject("appearance").getJSONObject("studio").getJSONObject("folder").put("previewDensity", "UNKNOWN")
        }
        val recovered = LauncherLayoutCodec.decode(local.toString(), false).appearance
        assertEquals(appearance.copy(studio = appearance.studio.copy(folder =
            folder.copy(previewDensity = LauncherFolderPreviewDensity.TWO_BY_TWO))), recovered)
        val preset = JSONObject(LauncherThemePresetCodec.encode(appearance).decodeToString()).apply {
            getJSONObject("appearance").getJSONObject("studio").getJSONObject("folder").put("previewDensity", "UNKNOWN")
        }
        assertThrows(Exception::class.java) { LauncherThemePresetCodec.decode(preset.toString().encodeToByteArray()) }
    }

    @Test fun independentFolderTileStylePersistsLocallyAndPresetsWithoutChangingLayouts() {
        val folder = LauncherFolderAppearance(mode = LauncherFolderMode.LIST, labels = false,
            tileShape = LauncherFolderTileShape.CIRCLE, tileFinish = LauncherFolderTileFinish.GLASS, tileColor = 0x7044CC)
        val appearance = LauncherAppearance(iconShape = LauncherIconShape.ROUNDED,
            studio = LauncherStudioStyle(folder = folder))
        val state = NovaLauncherState(configured = true, appearance = appearance,
            cover = LauncherLayout(pages = listOf(listOf(LauncherItem.Folder("Work", listOf("example.notes/.Main"))))))
        assertEquals(state, LauncherLayoutCodec.decode(LauncherLayoutCodec.encode(state, false), false))
        assertEquals(appearance, LauncherThemePresetCodec.decode(LauncherThemePresetCodec.encode(appearance)))
        val legacy = state.copy(appearance = appearance.copy(studio = appearance.studio.copy(folder = folder.copy(
            tileShape = LauncherFolderTileShape.MATCH_HOME, tileFinish = LauncherFolderTileFinish.MATCH_THEME, tileColor = null))))
        assertEquals(LauncherLayoutCodec.encode(legacy, true), LauncherLayoutCodec.encode(state, true))
        assertEquals(uk.co.traynor.privategallery.core.backup.PortableLauncherWorkspace.encode(legacy).decodeToString(),
            uk.co.traynor.privategallery.core.backup.PortableLauncherWorkspace.encode(state).decodeToString())
        val restored = LauncherLayoutCodec.decode(LauncherLayoutCodec.encode(state, true), true)
        assertEquals(legacy.appearance, restored.appearance)
        assertEquals(state.cover, restored.cover)
        val visual = launcherFolderTileVisual(appearance, folder)
        assertEquals(.50f, visual.cornerFraction, .001f)
        assertEquals(.20f, visual.background.alpha, .005f)
        assertEquals(.26f, visual.border!!.alpha, .005f)
        assertEquals(androidx.compose.ui.graphics.Color.Black, launcherFolderTileVisual(appearance,
            folder.copy(tileFinish = LauncherFolderTileFinish.SOLID, tileColor = 0xffffff)).foreground)
    }

    @Test fun matchingFolderMaskUsesSelectedShapeAtEveryTileSize() {
        val defaults = LauncherFolderAppearance()
        for ((shape, fraction) in listOf(LauncherIconShape.ROUNDED to .30f,
            LauncherIconShape.CIRCLE to .50f, LauncherIconShape.SQUIRCLE to .41f)) {
            for (size in LauncherIconSize.entries) {
                val appearance = LauncherAppearance(iconShape = shape, iconSize = size)
                val standard = launcherFolderTileVisual(appearance, defaults)
                val full = launcherFolderTileVisual(appearance, defaults, fullTileIcon = true)
                assertEquals(fraction, standard.cornerFraction, .001f)
                assertEquals(standard, full)
                val explicit = defaults.copy(tileShape = LauncherFolderTileShape.CIRCLE)
                assertEquals(.50f, launcherFolderTileVisual(appearance, explicit, true).cornerFraction, .001f)
            }
        }
    }

    @Test fun invalidFolderTileFieldsRecoverLocallyAndRejectStrictPreset() {
        val folder = LauncherFolderAppearance(mode = LauncherFolderMode.LIST, labels = false,
            tileShape = LauncherFolderTileShape.CIRCLE, tileColor = 0x000000)
        val appearance = LauncherAppearance(studio = LauncherStudioStyle(folder = folder))
        val state = NovaLauncherState(appearance = appearance)
        val badLocal = JSONObject(LauncherLayoutCodec.encode(state, false)).apply {
            getJSONObject("appearance").getJSONObject("studio").getJSONObject("folder")
                .put("tileColor", -1).put("tileFinish", "UNKNOWN")
        }
        val recovered = LauncherLayoutCodec.decode(badLocal.toString(), false).appearance
        assertEquals(appearance.copy(studio = appearance.studio.copy(folder = folder.copy(tileColor = null))), recovered)
        val preset = JSONObject(LauncherThemePresetCodec.encode(appearance).decodeToString()).apply {
            getJSONObject("appearance").getJSONObject("studio").getJSONObject("folder").put("tileColor", 0x1000000)
        }
        assertThrows(Exception::class.java) { LauncherThemePresetCodec.decode(preset.toString().encodeToByteArray()) }

        // Local optional recovery accepts only the well-formed negative decimal tileColor token.
        val localText = badLocal.toString()
        listOf("--1", "-01", "-1.0", "-1e1", "-0", "-").forEach { invalid ->
            val malformed = localText.replace("\"tileColor\":-1", "\"tileColor\":$invalid")
            assertNotEquals(localText, malformed)
            assertThrows(Exception::class.java) { LauncherLayoutCodec.decode(malformed, false) }
        }
        val duplicate = localText.replace("\"tileColor\":-1", "\"tileColor\":-1,\"tileColor\":-2")
        assertThrows(Exception::class.java) { LauncherLayoutCodec.decode(duplicate, false) }
        val wrongPath = JSONObject(LauncherLayoutCodec.encode(state, false)).apply {
            getJSONObject("appearance").getJSONObject("studio").apply {
                remove("folder")
                put("other", JSONObject().put("tileColor", -1))
            }
        }
        assertThrows(Exception::class.java) { LauncherLayoutCodec.decode(wrongPath.toString(), false) }
        val negativeSchema = JSONObject(LauncherLayoutCodec.encode(state, false)).put("schema", -1)
        assertThrows(Exception::class.java) { LauncherLayoutCodec.decode(negativeSchema.toString(), false) }
        val negativePortable = JSONObject(LauncherLayoutCodec.encode(state, true)).apply {
            getJSONObject("appearance").getJSONObject("studio").getJSONObject("folder").put("tileColor", -1)
        }
        assertThrows(Exception::class.java) { LauncherLayoutCodec.decode(negativePortable.toString(), true) }
        val negativePreset = JSONObject(LauncherThemePresetCodec.encode(appearance).decodeToString()).apply {
            getJSONObject("appearance").getJSONObject("studio").getJSONObject("folder").put("tileColor", -1)
        }
        assertThrows(Exception::class.java) { LauncherThemePresetCodec.decode(negativePreset.toString().encodeToByteArray()) }
    }
}
