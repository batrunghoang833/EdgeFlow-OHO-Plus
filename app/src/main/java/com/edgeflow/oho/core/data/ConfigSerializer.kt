package com.edgeflow.oho.core.data

import com.edgeflow.oho.core.model.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure Kotlin + org.json serializer with strict bounds clamping and safe schema migration.
 * Never throws on malformed/partial backups; falls back to defaults gracefully.
 */
object ConfigSerializer {

    fun toJson(config: EdgeFlowConfig): String {
        val root = JSONObject()
        root.put("schemaVersion", config.schemaVersion)
        root.put("masterEnabled", config.masterEnabled)
        root.put("paused", config.paused)

        // Physics
        root.put("shortSwipeDistanceDp", config.shortSwipeDistanceDp.toDouble())
        root.put("longSwipeDistanceDp", config.longSwipeDistanceDp.toDouble())
        root.put("longSwipeHoldMs", config.longSwipeHoldMs)
        root.put("longSwipeTriggerOnHold", config.longSwipeTriggerOnHold)
        root.put("diagonalAngleDeg", config.diagonalAngleDeg.toDouble())
        root.put("cancelBackThresholdDp", config.cancelBackThresholdDp.toDouble())
        root.put("verticalScrollPassthrough", config.verticalScrollPassthrough)

        // Visuals
        root.put("animationStyle", config.animationStyle.name)
        root.put("animationColorArgb", config.animationColorArgb)
        root.put("animationIconColorArgb", config.animationIconColorArgb)
        root.put("animationOutlineEnabled", config.animationOutlineEnabled)
        root.put("animationSizePercent", config.animationSizePercent)
        root.put("showActionHintLabel", config.showActionHintLabel)

        // Haptics
        root.put("shortHaptic", config.shortHaptic.name)
        root.put("longHaptic", config.longHaptic.name)
        root.put("cancelHaptic", config.cancelHaptic.name)

        // Context rules
        root.put("keyboardMode", config.keyboardMode.name)
        root.put("landscapeMode", config.landscapeMode.name)
        root.put("lockScreenMode", config.lockScreenMode.name)
        root.put("excludedPackages", JSONArray(config.excludedPackages.toList()))
        root.put("bankPackages", JSONArray(config.bankPackages.toList()))
        root.put("autoBankModeOnForeground", config.autoBankModeOnForeground)
        root.put("autoRestoreAfterBankExit", config.autoRestoreAfterBankExit)
        root.put("dimExcludedInsteadOfHide", config.dimExcludedInsteadOfHide)

        // Reliability & Prefs
        root.put("keepAliveServiceEnabled", config.keepAliveServiceEnabled)
        root.put("showDebugLogs", config.showDebugLogs)
        root.put("themeMode", config.themeMode.name)
        root.put("language", config.language.name)

        // Quick Tools
        root.put("quickToolItems", JSONArray(config.quickToolItems.map { it.name }))
        root.put("showBrightnessSliderInQuickTools", config.showBrightnessSliderInQuickTools)
        root.put("showVolumeSliderInQuickTools", config.showVolumeSliderInQuickTools)
        root.put("showMediaControlsInQuickTools", config.showMediaControlsInQuickTools)
        root.put("quickToolsLandscapeColumns", config.quickToolsLandscapeColumns)

        // Handles
        val handlesArr = JSONArray()
        for (h in config.handles) {
            handlesArr.put(encodeHandle(h))
        }
        root.put("handles", handlesArr)

        // Touchpad
        root.put("touchpad", JSONObject().apply {
            put("sensitivity", config.touchpad.sensitivity.toDouble())
            put("cursorSizeDp", config.touchpad.cursorSizeDp.toDouble())
            put("cursorColorArgb", config.touchpad.cursorColorArgb)
            put("padOpacityPercent", config.touchpad.padOpacityPercent)
            put("padHeightDp", config.touchpad.padHeightDp.toDouble())
            put("autoHideSeconds", config.touchpad.autoHideSeconds)
        })

        // Quick Launcher
        root.put("quickLauncher", JSONObject().apply {
            put("apps", JSONArray(config.quickLauncher.apps))
            put("columns", config.quickLauncher.columns)
            put("rows", config.quickLauncher.rows)
            put("loopPages", config.quickLauncher.loopPages)
            put("closeOnLaunch", config.quickLauncher.closeOnLaunch)
        })

        // Pie Menu
        root.put("pieMenu", JSONObject().apply {
            put("radiusDp", config.pieMenu.radiusDp.toDouble())
            val arr = JSONArray()
            for (b in config.pieMenu.items) arr.put(encodeBinding(b))
            put("items", arr)
        })

        // Floating Nav
        root.put("floatingNav", JSONObject().apply {
            put("showLock", config.floatingNav.showLock)
            put("showPullDown", config.floatingNav.showPullDown)
            put("autoHideSeconds", config.floatingNav.autoHideSeconds)
            put("opacityPercent", config.floatingNav.opacityPercent)
            put("verticalPositionPercent", config.floatingNav.verticalPositionPercent.toDouble())
        })

        return root.toString(2)
    }

    fun fromJsonOrNull(json: String): EdgeFlowConfig? {
        return try {
            val root = JSONObject(json)
            val defaults = EdgeFlowConfig()

            val shortDist = root.optDouble("shortSwipeDistanceDp", defaults.shortSwipeDistanceDp.toDouble())
                .toFloat().coerceIn(18f, 90f)
            val longDist = root.optDouble("longSwipeDistanceDp", defaults.longSwipeDistanceDp.toDouble())
                .toFloat().coerceIn(shortDist + 20f, 200f)

            val excluded = mutableSetOf<String>()
            val exArr = root.optJSONArray("excludedPackages")
            if (exArr != null) {
                for (i in 0 until exArr.length()) {
                    val pkg = exArr.optString(i, "")
                    if (pkg.isNotBlank()) excluded.add(pkg)
                }
            }

            val savedSchema = root.optInt("schemaVersion", 1)
            val bankPkgs = if (root.has("bankPackages")) {
                val set = mutableSetOf<String>()
                val bArr = root.optJSONArray("bankPackages")
                if (bArr != null) {
                    for (i in 0 until bArr.length()) {
                        val pkg = bArr.optString(i, "")
                        if (pkg.isNotBlank()) set.add(pkg)
                    }
                }
                if (savedSchema < 3) {
                    set.addAll(defaults.bankPackages)
                }
                set
            } else defaults.bankPackages

            val qtItems = mutableListOf<QuickToolItem>()
            val qtArr = root.optJSONArray("quickToolItems")
            if (qtArr != null) {
                for (i in 0 until qtArr.length()) {
                    enumOrNull<QuickToolItem>(qtArr.optString(i))?.let {
                        if (it !in qtItems) qtItems.add(it)
                    }
                }
            }

            val parsedHandles = mutableMapOf<String, HandleConfig>()
            val hArr = root.optJSONArray("handles")
            if (hArr != null) {
                for (i in 0 until hArr.length()) {
                    val obj = hArr.optJSONObject(i) ?: continue
                    val h = decodeHandle(obj) ?: continue
                    parsedHandles[h.id] = h
                }
            }
            // Guarantee all 6 handle slots exist even when importing partial/older configs
            val mergedHandles = defaults.handles.map { base -> parsedHandles[base.id] ?: base }

            val tpObj = root.optJSONObject("touchpad")
            val touchpad = if (tpObj != null) {
                TouchpadConfig(
                    sensitivity = tpObj.optDouble("sensitivity", defaults.touchpad.sensitivity.toDouble()).toFloat().coerceIn(0.6f, 3.5f),
                    cursorSizeDp = tpObj.optDouble("cursorSizeDp", defaults.touchpad.cursorSizeDp.toDouble()).toFloat().coerceIn(14f, 44f),
                    cursorColorArgb = tpObj.optLong("cursorColorArgb", defaults.touchpad.cursorColorArgb),
                    padOpacityPercent = tpObj.optInt("padOpacityPercent", defaults.touchpad.padOpacityPercent).coerceIn(30, 100),
                    padHeightDp = tpObj.optDouble("padHeightDp", defaults.touchpad.padHeightDp.toDouble()).toFloat().coerceIn(120f, 320f),
                    autoHideSeconds = tpObj.optInt("autoHideSeconds", defaults.touchpad.autoHideSeconds).coerceIn(0, 120)
                )
            } else defaults.touchpad

            val qlObj = root.optJSONObject("quickLauncher")
            val quickLauncher = if (qlObj != null) {
                val apps = mutableListOf<String>()
                val aArr = qlObj.optJSONArray("apps")
                if (aArr != null) {
                    for (i in 0 until aArr.length()) {
                        val pkg = aArr.optString(i, "")
                        if (pkg.isNotBlank() && pkg !in apps) apps.add(pkg)
                    }
                }
                QuickLauncherConfig(
                    apps = apps,
                    columns = qlObj.optInt("columns", defaults.quickLauncher.columns).coerceIn(3, 5),
                    rows = qlObj.optInt("rows", defaults.quickLauncher.rows).coerceIn(2, 4),
                    loopPages = qlObj.optBoolean("loopPages", defaults.quickLauncher.loopPages),
                    closeOnLaunch = qlObj.optBoolean("closeOnLaunch", defaults.quickLauncher.closeOnLaunch)
                )
            } else defaults.quickLauncher

            val pieObj = root.optJSONObject("pieMenu")
            val pieMenu = if (pieObj != null) {
                val items = mutableListOf<GestureBinding>()
                val pArr = pieObj.optJSONArray("items")
                if (pArr != null) {
                    for (i in 0 until minOf(8, pArr.length())) {
                        pArr.optJSONObject(i)?.let { items.add(decodeBinding(it)) }
                    }
                }
                PieMenuConfig(
                    items = if (items.isNotEmpty()) items else defaults.pieMenu.items,
                    radiusDp = pieObj.optDouble("radiusDp", defaults.pieMenu.radiusDp.toDouble()).toFloat().coerceIn(95f, 175f)
                )
            } else defaults.pieMenu

            val fnObj = root.optJSONObject("floatingNav")
            val floatingNav = if (fnObj != null) {
                FloatingNavConfig(
                    showLock = fnObj.optBoolean("showLock", defaults.floatingNav.showLock),
                    showPullDown = fnObj.optBoolean("showPullDown", defaults.floatingNav.showPullDown),
                    autoHideSeconds = fnObj.optInt("autoHideSeconds", defaults.floatingNav.autoHideSeconds).coerceIn(0, 60),
                    opacityPercent = fnObj.optInt("opacityPercent", defaults.floatingNav.opacityPercent).coerceIn(30, 100),
                    verticalPositionPercent = fnObj.optDouble("verticalPositionPercent", defaults.floatingNav.verticalPositionPercent.toDouble())
                        .toFloat().coerceIn(10f, 92f)
                )
            } else defaults.floatingNav

            EdgeFlowConfig(
                schemaVersion = EdgeFlowConfig.CURRENT_SCHEMA_VERSION,
                masterEnabled = root.optBoolean("masterEnabled", defaults.masterEnabled),
                paused = root.optBoolean("paused", defaults.paused),
                handles = mergedHandles,
                shortSwipeDistanceDp = shortDist,
                longSwipeDistanceDp = longDist,
                longSwipeHoldMs = root.optLong("longSwipeHoldMs", defaults.longSwipeHoldMs).coerceIn(80L, 800L),
                longSwipeTriggerOnHold = root.optBoolean("longSwipeTriggerOnHold", defaults.longSwipeTriggerOnHold),
                diagonalAngleDeg = root.optDouble("diagonalAngleDeg", defaults.diagonalAngleDeg.toDouble()).toFloat().coerceIn(15f, 55f),
                cancelBackThresholdDp = root.optDouble("cancelBackThresholdDp", defaults.cancelBackThresholdDp.toDouble()).toFloat().coerceIn(6f, 48f),
                verticalScrollPassthrough = root.optBoolean("verticalScrollPassthrough", defaults.verticalScrollPassthrough),
                animationStyle = enumOrDefault(root.optString("animationStyle"), defaults.animationStyle),
                animationColorArgb = root.optLong("animationColorArgb", defaults.animationColorArgb),
                animationIconColorArgb = root.optLong("animationIconColorArgb", defaults.animationIconColorArgb),
                animationOutlineEnabled = root.optBoolean("animationOutlineEnabled", defaults.animationOutlineEnabled),
                animationSizePercent = root.optInt("animationSizePercent", defaults.animationSizePercent).coerceIn(60, 160),
                showActionHintLabel = root.optBoolean("showActionHintLabel", defaults.showActionHintLabel),
                shortHaptic = enumOrDefault(root.optString("shortHaptic"), defaults.shortHaptic),
                longHaptic = enumOrDefault(root.optString("longHaptic"), defaults.longHaptic),
                cancelHaptic = enumOrDefault(root.optString("cancelHaptic"), defaults.cancelHaptic),
                keyboardMode = enumOrDefault(root.optString("keyboardMode"), defaults.keyboardMode),
                landscapeMode = enumOrDefault(root.optString("landscapeMode"), defaults.landscapeMode),
                lockScreenMode = enumOrDefault(root.optString("lockScreenMode"), defaults.lockScreenMode),
                excludedPackages = excluded,
                bankPackages = bankPkgs,
                autoBankModeOnForeground = root.optBoolean("autoBankModeOnForeground", defaults.autoBankModeOnForeground),
                autoRestoreAfterBankExit = root.optBoolean("autoRestoreAfterBankExit", defaults.autoRestoreAfterBankExit),
                dimExcludedInsteadOfHide = root.optBoolean("dimExcludedInsteadOfHide", defaults.dimExcludedInsteadOfHide),
                keepAliveServiceEnabled = root.optBoolean("keepAliveServiceEnabled", defaults.keepAliveServiceEnabled),
                showDebugLogs = root.optBoolean("showDebugLogs", defaults.showDebugLogs),
                themeMode = enumOrDefault(root.optString("themeMode"), defaults.themeMode),
                language = enumOrDefault(root.optString("language"), defaults.language),
                quickToolItems = if (qtItems.isNotEmpty()) qtItems else defaults.quickToolItems,
                showBrightnessSliderInQuickTools = root.optBoolean("showBrightnessSliderInQuickTools", defaults.showBrightnessSliderInQuickTools),
                showVolumeSliderInQuickTools = root.optBoolean("showVolumeSliderInQuickTools", defaults.showVolumeSliderInQuickTools),
                showMediaControlsInQuickTools = root.optBoolean("showMediaControlsInQuickTools", defaults.showMediaControlsInQuickTools),
                quickToolsLandscapeColumns = root.optInt("quickToolsLandscapeColumns", defaults.quickToolsLandscapeColumns).coerceIn(4, 6),
                touchpad = touchpad,
                quickLauncher = quickLauncher,
                pieMenu = pieMenu,
                floatingNav = floatingNav
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun encodeHandle(h: HandleConfig): JSONObject {
        val obj = JSONObject()
        obj.put("id", h.id)
        obj.put("side", h.side.name)
        obj.put("slot", h.slot.name)
        obj.put("enabled", h.enabled)
        obj.put("widthDp", h.widthDp.toDouble())
        obj.put("heightPercent", h.heightPercent.toDouble())
        obj.put("positionPercent", h.positionPercent.toDouble())
        obj.put("landscapeWidthDp", h.landscapeWidthDp.toDouble())
        obj.put("landscapeHeightPercent", h.landscapeHeightPercent.toDouble())
        obj.put("landscapePositionPercent", h.landscapePositionPercent.toDouble())
        obj.put("colorArgb", h.colorArgb)
        obj.put("opacityPercent", h.opacityPercent)
        obj.put("cornerRadiusDp", h.cornerRadiusDp.toDouble())
        obj.put("strokeEnabled", h.strokeEnabled)
        obj.put("strokeColorArgb", h.strokeColorArgb)
        val bObj = JSONObject()
        for ((slot, binding) in h.bindings) {
            bObj.put(slot.name, encodeBinding(binding))
        }
        obj.put("bindings", bObj)
        return obj
    }

    private fun decodeHandle(obj: JSONObject): HandleConfig? {
        val id = obj.optString("id", "")
        if (id.isBlank()) return null
        val side = enumOrNull<EdgeSide>(obj.optString("side")) ?: return null
        val slot = enumOrNull<HandleSlot>(obj.optString("slot")) ?: return null
        val bindings = mutableMapOf<GestureSlot, GestureBinding>()
        val bObj = obj.optJSONObject("bindings")
        if (bObj != null) {
            for (gSlot in GestureSlot.entries) {
                val bo = bObj.optJSONObject(gSlot.name)
                if (bo != null) {
                    bindings[gSlot] = decodeBinding(bo)
                }
            }
        }
        val widthVal = obj.optDouble("widthDp", 14.0).toFloat().coerceIn(4f, 32f)
        return HandleConfig(
            id = id,
            side = side,
            slot = slot,
            enabled = obj.optBoolean("enabled", slot == HandleSlot.MAIN),
            widthDp = widthVal,
            heightPercent = obj.optDouble("heightPercent", 40.0).toFloat().coerceIn(8f, 92f),
            positionPercent = obj.optDouble("positionPercent", 65.0).toFloat().coerceIn(5f, 98f),
            landscapeWidthDp = obj.optDouble("landscapeWidthDp", widthVal.coerceAtLeast(14f).toDouble()).toFloat().coerceIn(6f, 36f),
            landscapeHeightPercent = obj.optDouble("landscapeHeightPercent", 44.0).toFloat().coerceIn(10f, 92f),
            landscapePositionPercent = obj.optDouble("landscapePositionPercent", 55.0).toFloat().coerceIn(8f, 95f),
            colorArgb = obj.optLong("colorArgb", 0xFF4FC3F7L),
            opacityPercent = obj.optInt("opacityPercent", 32).coerceIn(0, 100),
            cornerRadiusDp = obj.optDouble("cornerRadiusDp", 12.0).toFloat().coerceIn(0f, 24f),
            strokeEnabled = obj.optBoolean("strokeEnabled", false),
            strokeColorArgb = obj.optLong("strokeColorArgb", 0xFFFFFFFFL),
            bindings = bindings
        )
    }

    private fun encodeBinding(b: GestureBinding): JSONObject = JSONObject().apply {
        put("action", b.action.name)
        if (b.appPackage.isNotEmpty()) put("appPackage", b.appPackage)
        if (b.url.isNotEmpty()) put("url", b.url)
        if (b.customLabel.isNotEmpty()) put("customLabel", b.customLabel)
    }

    private fun decodeBinding(obj: JSONObject): GestureBinding = GestureBinding(
        action = enumOrDefault(obj.optString("action"), ActionType.NONE),
        appPackage = obj.optString("appPackage", ""),
        url = obj.optString("url", ""),
        customLabel = obj.optString("customLabel", "")
    )

    private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? {
        if (name.isNullOrBlank()) return null
        return try {
            enumValueOf<T>(name)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        enumOrNull<T>(name) ?: default
}
