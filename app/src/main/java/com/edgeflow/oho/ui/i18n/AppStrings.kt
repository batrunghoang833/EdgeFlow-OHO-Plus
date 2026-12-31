package com.edgeflow.oho.ui.i18n

import com.edgeflow.oho.core.model.*
import java.util.Locale

data class AppStrings(
    val isVi: Boolean
) {
    val appName = "EdgeFlow OHO+"
    val tabHome = if (isVi) "Tổng quan" else "Home"
    val tabHandles = if (isVi) "Tay nắm" else "Handles"
    val tabTools = if (isVi) "Công cụ" else "Tools"
    val tabStyle = if (isVi) "Giao diện" else "Style"
    val tabMore = if (isVi) "Hệ thống" else "System"

    val masterOn = if (isVi) "Đang bật cử chỉ" else "Gestures Enabled"
    val masterOff = if (isVi) "Đã tắt cử chỉ" else "Gestures Disabled"
    val pausedLabel = if (isVi) "Đang tạm dừng" else "Paused"
    val activeReady = if (isVi) "Sẵn sàng · Tối ưu 120Hz" else "Ready · 120Hz Optimized"
    val pauseBtn = if (isVi) "Tạm dừng" else "Pause"
    val resumeBtn = if (isVi) "Tiếp tục" else "Resume"

    val serviceStatusTitle = if (isVi) "Trạng thái dịch vụ" else "Service Status"
    val a11yGranted = if (isVi) "Trợ năng: Đã bật" else "Accessibility: Enabled"
    val a11yMissing = if (isVi) "Trợ năng: Chưa bật (bắt buộc)" else "Accessibility: Disabled (required)"
    val overlayGranted = if (isVi) "Hiển thị trên ứng dụng khác: OK" else "Display over apps: OK"
    val overlayMissing = if (isVi) "Hiển thị trên ứng dụng khác: Nên cấp" else "Display over apps: Recommended"
    val batteryGranted = if (isVi) "Pin không giới hạn: OK" else "Unrestricted battery: OK"
    val batteryMissing = if (isVi) "Pin: Cần đặt Không giới hạn" else "Battery: Set to No restrictions"
    val openHyperOsGuide = if (isVi) "Trung tâm tối ưu HyperOS / Redmi" else "HyperOS / Redmi Survival Guide"
    val hyperOsAlertDesc = if (isVi)
        "Phát hiện máy Xiaomi/Redmi. Bật Tự khởi chạy + Không giới hạn pin để HyperOS không kill cử chỉ."
    else
        "Xiaomi/Redmi detected. Enable Autostart + Unrestricted battery so HyperOS never kills gestures."

    val livePreview = if (isVi) "Xem trước trực tiếp" else "Live Preview"
    val livePreviewHint = if (isVi)
        "Chạm vào tay nắm trên hình để chỉnh nhanh, hoặc vuốt thử ngay ở cạnh màn hình."
    else
        "Tap a handle to edit, or swipe along your actual screen edge to test."

    val quickTestActions = if (isVi) "Thử nhanh công cụ nổi" else "Quick Launch Tools"

    // Handles
    val sideLeft = if (isVi) "Cạnh trái" else "Left Edge"
    val sideRight = if (isVi) "Cạnh phải" else "Right Edge"
    val handleMain = if (isVi) "Giữa (Chính)" else "Middle (Main)"
    val handleTop = if (isVi) "Trên" else "Top"
    val handleBottom = if (isVi) "Dưới" else "Bottom"
    val enableHandle = if (isVi) "Bật tay nắm này" else "Enable this handle"
    val widthDp = if (isVi) "Độ dày vùng chạm" else "Touch width"
    val heightPct = if (isVi) "Chiều dài tay nắm" else "Handle height"
    val positionPct = if (isVi) "Vị trí dọc" else "Vertical position"
    val opacityPct = if (isVi) "Độ đậm (0% = ẩn)" else "Opacity (0% = invisible)"
    val cornerRadius = if (isVi) "Bo góc" else "Corner radius"
    val strokeBorder = if (isVi) "Viền mảnh" else "Outline stroke"
    val handleColor = if (isVi) "Màu tay nắm" else "Handle color"
    val gesturesTitle = if (isVi) "Cử chỉ vuốt (6 thao tác)" else "Swipe Gestures (6 slots)"
    val shortSwipeTitle = if (isVi) "Vuốt ngắn" else "Short Swipe"
    val longSwipeTitle = if (isVi) "Vuốt dài / Giữ" else "Long Swipe / Hold"
    val pickActionTitle = if (isVi) "Chọn hành động" else "Choose Action"
    val pickAppTitle = if (isVi) "Chọn ứng dụng" else "Choose App"
    val enterUrlTitle = if (isVi) "Nhập đường dẫn URL" else "Enter URL"
    val searchHint = if (isVi) "Tìm kiếm..." else "Search..."
    val copyToOpposite = if (isVi) "Sao chép cử chỉ sang cạnh đối diện" else "Mirror gestures to opposite side"
    val copiedToast = if (isVi) "Đã sao chép!" else "Copied!"

    // Style & Physics
    val animSection = if (isVi) "Hiệu ứng vuốt (120Hz)" else "Swipe Animation (120Hz)"
    val animStyle = if (isVi) "Kiểu hiệu ứng" else "Animation style"
    val animColor = if (isVi) "Màu hiệu ứng" else "Animation color"
    val animSize = if (isVi) "Kích thước hiệu ứng" else "Animation size"
    val animOutline = if (isVi) "Viền sáng hiệu ứng" else "Animation outline"
    val animHintLabel = if (isVi) "Hiện tên hành động khi vuốt" else "Show action label hint"

    val hapticSection = if (isVi) "Phản hồi rung" else "Haptic Feedback"
    val hapticShort = if (isVi) "Rung vuốt ngắn" else "Short swipe haptic"
    val hapticLong = if (isVi) "Rung vuốt dài" else "Long swipe haptic"
    val hapticCancel = if (isVi) "Rung khi hủy" else "Cancel haptic"

    val physicsSection = if (isVi) "Độ nhạy & Góc vuốt" else "Sensitivity & Angles"
    val shortDist = if (isVi) "Quãng đường vuốt ngắn" else "Short swipe distance"
    val longDist = if (isVi) "Quãng đường vuốt dài" else "Long swipe distance"
    val diagAngle = if (isVi) "Góc tách chéo (chống nhầm)" else "Diagonal angle threshold"
    val cancelThreshold = if (isVi) "Ngưỡng kéo lùi để hủy" else "Slide-back cancel threshold"
    val longHoldTrigger = if (isVi) "Vuốt dài kích hoạt theo giữ ngón" else "Trigger long swipe by hold"
    val longHoldMs = if (isVi) "Thời gian giữ vuốt dài" else "Long swipe hold duration"
    val scrollPassthrough = if (isVi) "Ưu tiên cuộn dọc (không cướp scroll)" else "Vertical scroll pass-through"

    // Tools
    val quickToolsSection = if (isVi) "Quick Tools (Bảng công cụ nổi)" else "Quick Tools Panel"
    val qtBrightness = if (isVi) "Thanh độ sáng" else "Brightness slider"
    val qtVolume = if (isVi) "Thanh âm lượng" else "Volume slider"
    val qtMedia = if (isVi) "Điều khiển nhạc" else "Media controls"
    val qtButtons = if (isVi) "Nút tắt trên Quick Tools" else "Quick Tools toggles"

    val quickLauncherSection = if (isVi) "Quick Launcher (Khay app nhanh)" else "Quick Launcher"
    val manageLauncherApps = if (isVi) "Chọn ứng dụng yêu thích" else "Select favorite apps"
    val loopPages = if (isVi) "Cuộn vòng lặp giữa các trang" else "Loop pages infinitely"
    val closeOnLaunch = if (isVi) "Tự đóng sau khi mở app" else "Close after launching app"
    val columnsLabel = if (isVi) "Số cột" else "Columns"
    val rowsLabel = if (isVi) "Số hàng" else "Rows"

    val touchpadSection = if (isVi) "Virtual Touchpad (Chuột ảo)" else "Virtual Touchpad"
    val tpSensitivity = if (isVi) "Độ nhạy con trỏ" else "Cursor sensitivity"
    val tpCursorSize = if (isVi) "Cỡ con trỏ" else "Cursor size"
    val tpHeight = if (isVi) "Chiều cao vùng di chuột" else "Trackpad height"
    val tpOpacity = if (isVi) "Độ đậm nền bàn di" else "Pad opacity"
    val tpAutoHide = if (isVi) "Tự ẩn sau (0 = không)" else "Auto-hide seconds (0 = off)"

    val pieSection = if (isVi) "Radial Pie Menu (Mới từ Reddit!)" else "Radial Pie Menu"
    val pieRadius = if (isVi) "Bán kính vòng tròn" else "Menu radius"
    val pieSlots = if (isVi) "Chạm từng ô để gán hành động" else "Tap slot to bind action"

    val floatNavSection = if (isVi) "Thanh điều hướng nổi" else "Floating Navigation Bar"
    val fnLock = if (isVi) "Hiện nút Khóa màn hình" else "Show Lock button"
    val fnPullDown = if (isVi) "Hiện nút Kéo màn hình" else "Show Pull-down button"
    val fnOpacity = if (isVi) "Độ đậm thanh nổi" else "Bar opacity"

    // Context rules & HyperOS
    val contextSection = if (isVi) "Ngữ cảnh thông minh" else "Smart Context Rules"
    val keyboardModeTitle = if (isVi) "Khi mở bàn phím" else "When keyboard is open"
    val landscapeModeTitle = if (isVi) "Khi xoay ngang màn hình" else "In landscape mode"
    val lockScreenModeTitle = if (isVi) "Trên màn hình khóa" else "On lock screen"
    val excludedAppsTitle = if (isVi) "Ứng dụng ngoại lệ (game / vẽ)" else "Excluded apps (games / draw)"
    val excludedAppsManage = if (isVi) "Chọn app loại trừ" else "Manage excluded apps"
    val dimExcluded = if (isVi) "Làm mờ thay vì ẩn hẳn" else "Dim handles instead of hiding"
    val gamesFilter = if (isVi) "Game" else "Games"
    val allFilter = if (isVi) "Tất cả" else "All"
    val selectedFilter = if (isVi) "Đã chọn" else "Selected"

    val prefsSection = if (isVi) "Tùy chọn & Sao lưu" else "Preferences & Backup"
    val themeTitle = if (isVi) "Giao diện sáng / tối" else "Theme"
    val langTitle = if (isVi) "Ngôn ngữ" else "Language"
    val keepAliveTitle = if (isVi) "Dịch vụ giữ nền (khuyên bật trên HyperOS)" else "Keep-alive notification service"
    val keepAliveDesc = if (isVi) "Thông báo cực nhẹ giúp HyperOS không kill cử chỉ và thêm nút Tạm dừng nhanh." else "Lightweight foreground notification prevents killing & adds quick Pause."
    val exportBtn = if (isVi) "Xuất sao lưu JSON" else "Export JSON Backup"
    val importBtn = if (isVi) "Nhập sao lưu JSON" else "Import JSON Backup"
    val resetBtn = if (isVi) "Khôi phục mặc định" else "Reset to defaults"
    val debugLogsTitle = if (isVi) "Nhật ký gỡ lỗi (Debug Log)" else "Debug Event Log"
    val clearLogs = if (isVi) "Xóa log" else "Clear logs"
    val exportOk = if (isVi) "Đã xuất cấu hình!" else "Backup exported!"
    val importOk = if (isVi) "Đã khôi phục cấu hình!" else "Backup restored!"
    val importFail = if (isVi) "File sao lưu không hợp lệ." else "Invalid backup file."
    val resetOk = if (isVi) "Đã đặt lại mặc định." else "Reset to defaults."
    val openSettings = if (isVi) "Mở cài đặt" else "Open"
    val done = if (isVi) "Xong" else "Done"
    val cancel = if (isVi) "Hủy" else "Cancel"
    val save = if (isVi) "Lưu" else "Save"
    val grant = if (isVi) "Cấp quyền" else "Grant"
    val granted = if (isVi) "Đã cấp" else "Granted"
    val manual = if (isVi) "Tự bật" else "Check"

    // Helpers
    fun slotLabel(slot: GestureSlot): String = when (slot) {
        GestureSlot.SHORT_STRAIGHT -> if (isVi) "Ngắn · Thẳng" else "Short · Straight"
        GestureSlot.SHORT_UP -> if (isVi) "Ngắn · Chéo lên" else "Short · Diagonal Up"
        GestureSlot.SHORT_DOWN -> if (isVi) "Ngắn · Chéo xuống" else "Short · Diagonal Down"
        GestureSlot.LONG_STRAIGHT -> if (isVi) "Dài · Thẳng" else "Long · Straight"
        GestureSlot.LONG_UP -> if (isVi) "Dài · Chéo lên" else "Long · Diagonal Up"
        GestureSlot.LONG_DOWN -> if (isVi) "Dài · Chéo xuống" else "Long · Diagonal Down"
    }

    fun handleLabel(h: HandleConfig): String {
        val side = if (h.side == EdgeSide.LEFT) (if (isVi) "Trái" else "Left") else (if (isVi) "Phải" else "Right")
        val slot = when (h.slot) {
            HandleSlot.MAIN -> handleMain
            HandleSlot.TOP -> handleTop
            HandleSlot.BOTTOM -> handleBottom
        }
        return "$side · $slot"
    }

    fun categoryLabel(cat: ActionCategory): String = when (cat) {
        ActionCategory.NAVIGATION -> if (isVi) "Điều hướng" else "Navigation"
        ActionCategory.PANELS -> if (isVi) "Bảng & Tầm với" else "Panels & Reach"
        ActionCategory.SYSTEM -> if (isVi) "Hệ thống" else "System"
        ActionCategory.MEDIA -> if (isVi) "Âm lượng & Nhạc" else "Media & Volume"
        ActionCategory.TOOLS -> if (isVi) "Công cụ nâng cao" else "Power Tools"
        ActionCategory.APPS -> if (isVi) "Ứng dụng & Link" else "Apps & Links"
    }

    fun actionLabel(action: ActionType): String = when (action) {
        ActionType.NONE -> if (isVi) "Không làm gì" else "None"
        ActionType.BACK -> if (isVi) "Quay lại (Back)" else "Back"
        ActionType.HOME -> if (isVi) "Màn hình chính (Home)" else "Home"
        ActionType.RECENTS -> if (isVi) "Đa nhiệm (Recents)" else "Recents"
        ActionType.PREVIOUS_APP -> if (isVi) "Ứng dụng vừa dùng" else "Previous app"
        ActionType.BROWSER_FORWARD -> if (isVi) "Tiến trang (Forward)" else "Forward swipe"
        ActionType.ALL_APPS -> if (isVi) "Ngăn kéo ứng dụng" else "All apps drawer"
        ActionType.SCROLL_TOP -> if (isVi) "Cuộn lên đầu" else "Scroll to top"
        ActionType.SCROLL_UP -> if (isVi) "Cuộn lên" else "Scroll up"
        ActionType.SCROLL_DOWN -> if (isVi) "Cuộn xuống" else "Scroll down"
        ActionType.NOTIFICATIONS -> if (isVi) "Mở thông báo" else "Notification panel"
        ActionType.QUICK_SETTINGS -> if (isVi) "Cài đặt nhanh" else "Quick settings"
        ActionType.PULL_SCREEN_DOWN -> if (isVi) "Kéo màn hình xuống" else "Pull screen down"
        ActionType.POWER_MENU -> if (isVi) "Menu nguồn" else "Power menu"
        ActionType.LOCK_SCREEN -> if (isVi) "Khóa màn hình" else "Lock screen"
        ActionType.SCREENSHOT -> if (isVi) "Chụp màn hình" else "Screenshot"
        ActionType.SPLIT_SCREEN -> if (isVi) "Chia đôi màn hình" else "Split screen"
        ActionType.FLASHLIGHT -> if (isVi) "Bật/tắt đèn pin" else "Flashlight"
        ActionType.TOGGLE_AUTO_ROTATE -> if (isVi) "Xoay màn hình" else "Auto-rotate toggle"
        ActionType.TOGGLE_DND -> if (isVi) "Không làm phiền" else "Do Not Disturb"
        ActionType.ASSISTANT -> if (isVi) "Trợ lý ảo" else "Voice assistant"
        ActionType.WEB_SEARCH -> if (isVi) "Tìm kiếm nhanh" else "Web search"
        ActionType.TOGGLE_PAUSE -> if (isVi) "Tạm dừng EdgeFlow" else "Pause / Resume"
        ActionType.BANK_MODE -> if (isVi) "Chế độ Ngân hàng / VNeID" else "Bank / VNeID Mode"
        ActionType.VOLUME_PANEL -> if (isVi) "Bảng âm lượng" else "Volume panel"
        ActionType.VOLUME_UP -> if (isVi) "Tăng âm lượng" else "Volume up"
        ActionType.VOLUME_DOWN -> if (isVi) "Giảm âm lượng" else "Volume down"
        ActionType.TOGGLE_MUTE -> if (isVi) "Chuyển Chuông/Rung/Im lặng" else "Cycle Sound/Vibrate/Mute"
        ActionType.MEDIA_PLAY_PAUSE -> if (isVi) "Phát / Tạm dừng nhạc" else "Media Play / Pause"
        ActionType.MEDIA_NEXT -> if (isVi) "Bài tiếp theo" else "Next track"
        ActionType.MEDIA_PREV -> if (isVi) "Bài trước" else "Previous track"
        ActionType.QUICK_TOOLS -> "Quick Tools"
        ActionType.TASK_SWITCHER -> "Task Switcher"
        ActionType.VIRTUAL_TOUCHPAD -> "Virtual Touchpad"
        ActionType.QUICK_LAUNCHER -> "Quick Launcher"
        ActionType.FLOATING_NAV -> if (isVi) "Thanh điều hướng nổi" else "Floating Nav Bar"
        ActionType.PIE_MENU -> "Radial Pie Menu"
        ActionType.LAUNCH_APP -> if (isVi) "Mở ứng dụng..." else "Launch app..."
        ActionType.OPEN_URL -> if (isVi) "Mở liên kết URL..." else "Open URL..."
    }

    fun animationLabel(style: AnimationStyle): String = when (style) {
        AnimationStyle.NONE -> if (isVi) "Tắt" else "None"
        AnimationStyle.CURVED_LINE -> if (isVi) "Đường cong OHO+" else "Curved line"
        AnimationStyle.ARROW -> if (isVi) "Mũi tên" else "Arrow"
        AnimationStyle.BUBBLE_ICON -> if (isVi) "Bong bóng icon" else "Bubble icon"
        AnimationStyle.MINIMAL_LINE -> if (isVi) "Đường mảnh" else "Minimal line"
    }

    fun hapticLabel(style: HapticStyle): String = when (style) {
        HapticStyle.OFF -> if (isVi) "Tắt" else "Off"
        HapticStyle.LIGHT -> if (isVi) "Nhẹ" else "Light"
        HapticStyle.MEDIUM -> if (isVi) "Vừa" else "Medium"
        HapticStyle.STRONG -> if (isVi) "Mạnh" else "Strong"
    }

    fun keyboardModeLabel(mode: KeyboardMode): String = when (mode) {
        KeyboardMode.ADJUST_ABOVE -> if (isVi) "Đẩy lên trên phím" else "Fit above keyboard"
        KeyboardMode.HIDE -> if (isVi) "Ẩn khi gõ phím" else "Hide while typing"
        KeyboardMode.KEEP -> if (isVi) "Giữ nguyên" else "Keep unchanged"
    }

    fun landscapeModeLabel(mode: LandscapeMode): String = when (mode) {
        LandscapeMode.ACTIVE_SEPARATE -> if (isVi) "Bật (cỡ riêng)" else "Active (separate layout)"
        LandscapeMode.SHRINK -> if (isVi) "Thu nhỏ 65%" else "Shrink to 65%"
        LandscapeMode.DISABLE -> if (isVi) "Tắt khi xoay ngang" else "Disable in landscape"
    }

    fun lockScreenModeLabel(mode: LockScreenMode): String = when (mode) {
        LockScreenMode.ENABLED -> if (isVi) "Bật đầy đủ" else "Full access"
        LockScreenMode.SAFE_ONLY -> if (isVi) "Chỉ thao tác an toàn (đèn pin, back)" else "Safe actions only"
        LockScreenMode.DISABLED -> if (isVi) "Tắt trên màn hình khóa" else "Disabled on lock screen"
    }

    fun quickToolLabel(item: QuickToolItem): String = when (item) {
        QuickToolItem.WIFI_PANEL -> "Wi-Fi"
        QuickToolItem.BLUETOOTH_PANEL -> "Bluetooth"
        QuickToolItem.MOBILE_DATA_PANEL -> if (isVi) "Dữ liệu 4G/5G" else "Mobile Data"
        QuickToolItem.NFC_PANEL -> "NFC"
        QuickToolItem.FLASHLIGHT -> if (isVi) "Đèn pin" else "Flashlight"
        QuickToolItem.AUTO_ROTATE -> if (isVi) "Xoay MH" else "Rotate"
        QuickToolItem.DND -> "DND"
        QuickToolItem.SOUND_MODE -> if (isVi) "Âm thanh" else "Sound"
        QuickToolItem.SCREENSHOT -> if (isVi) "Chụp MH" else "Screenshot"
        QuickToolItem.LOCK_SCREEN -> if (isVi) "Khóa MH" else "Lock"
        QuickToolItem.SPLIT_SCREEN -> if (isVi) "Chia đôi" else "Split"
        QuickToolItem.NOTIFICATIONS -> if (isVi) "Thông báo" else "Notify"
        QuickToolItem.QUICK_SETTINGS -> if (isVi) "Cài đặt" else "Panel"
        QuickToolItem.POWER_MENU -> if (isVi) "Nguồn" else "Power"
        QuickToolItem.VIRTUAL_TOUCHPAD -> "Touchpad"
        QuickToolItem.TASK_SWITCHER -> "Tasks"
        QuickToolItem.QUICK_LAUNCHER -> "Launcher"
        QuickToolItem.FLOATING_NAV -> "Float Nav"
        QuickToolItem.PIE_MENU -> "Pie Menu"
        QuickToolItem.PAUSE_HANDLES -> if (isVi) "Tạm dừng" else "Pause"
        QuickToolItem.BANK_MODE -> if (isVi) "Ngân hàng" else "Bank Mode"
    }

    fun bindingDisplayName(binding: GestureBinding, appNameLookup: (String) -> String): String {
        return when (binding.action) {
            ActionType.LAUNCH_APP -> {
                val label = appNameLookup(binding.appPackage).ifBlank { binding.appPackage }
                if (label.isNotBlank()) label else actionLabel(binding.action)
            }
            ActionType.OPEN_URL -> binding.url.ifBlank { actionLabel(binding.action) }
            else -> binding.customLabel.ifBlank { actionLabel(binding.action) }
        }
    }

    companion object {
        fun resolve(language: AppLanguage): AppStrings {
            val isVi = when (language) {
                AppLanguage.VI -> true
                AppLanguage.EN -> false
                AppLanguage.SYSTEM -> Locale.getDefault().language.lowercase().startsWith("vi")
            }
            return AppStrings(isVi)
        }
    }
}
