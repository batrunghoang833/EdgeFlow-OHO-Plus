# EdgeFlow OHO+

**EdgeFlow OHO+** là ứng dụng cử chỉ vuốt cạnh một tay cho Android (viết bằng **100% Kotlin**), lấy cảm hứng từ **Samsung One Hand Operation + (Good Lock)** và tối ưu hóa độ mượt **120Hz** cùng độ ổn định nền cho **Xiaomi / Redmi (HyperOS)** cũng như mọi thiết bị Android 8.0 – Android 17 (`minSdk 26` – `compileSdk 37`).

## Tính năng mới (v2.2.0)

- **Tự động bật lại EdgeFlow ngay khi thoát app Ngân hàng / VNeID:**
  - Khi mở VNeID hoặc app Ngân hàng, EdgeFlow tự tắt thật 100% `AccessibilityService`; ngay khi bạn **thoát app Ngân hàng** (về Màn hình chính, chuyển sang ứng dụng khác hoặc thu nhỏ khỏi toàn màn hình), bộ theo dõi nhẹ `UsageStatsManager` tự động khôi phục lại Trợ năng trong <0.5 giây! (Chỉ cần bật *Truy cập dữ liệu sử dụng* 1 lần ngay trên điện thoại, không cần cắm lại PC).
- **Quick Panel căn đúng vị trí điểm vuốt & hỗ trợ xoay ngang (Landscape):**
  - Vuốt mở Quick Panel từ cạnh trái hoặc cạnh phải ở độ cao nào thì **tâm cạnh trái/phải của Quick Panel nằm ngay tại đúng điểm ngón tay bạn vuốt** (tự giới hạn an toàn trong mép màn hình).
  - Bổ sung bố cục **Quick Panel xoay ngang** (tùy chỉnh `4–6 cột`, mặc định `6 cột` gọn 2 hàng ngang) cùng giao diện chỉnh **Độ dày, Chiều dài, Vị trí tay nắm riêng cho màn hình nằm ngang** có mô phỏng điện thoại xoay ngang trực tiếp.
- **Giao diện chuẩn Samsung One UI 7 / Good Lock & Đồng bộ 100% kích thước Icon:**
  - Vẽ lại toàn bộ 21 icon nút tròn Quick Panel + cụm Độ sáng / Âm thanh trên cùng hệ lưới chuẩn `24×24` đồng đều tuyệt đối (không còn icon to icon nhỏ).
  - Thiết kế lại giao diện cài đặt theo phong cách Samsung One UI 7 / Good Lock (thanh công tắc tổng One UI Blue, thẻ bo góc `26dp`, hệ icon squircle `38dp` đồng bộ).
- **Kiểm thử tương thích đa phiên bản Android:** Đã kiểm thử thực tế trên **Android 15 (API 35), Android 16 (API 36) và Android 17 (API 37)**.

## Tính năng v2.1.0

- **Hoạt động độc lập 100% trong 1 ứng dụng duy nhất (Loại bỏ hoàn toàn Shizuku & Gỡ lỗi không dây):**
  - **VNeID & MB Bank / Ngân hàng vào thẳng không lỗi:**
    - Bấm ô **`EdgeFlow OHO+`** trên Control Center (hoặc gạt tắt công tắc tổng / nút Khiên) sẽ **tắt thật 100% `AccessibilityService`** (`disableSelf()` + xóa khỏi `Settings.Secure`), bấm lại ô **`EdgeFlow OHO+`** để **bật lại ngay trong 0.1 giây** (qua quyền `WRITE_SECURE_SETTINGS` cấp 1 lần rồi tắt sạch ADB — không bao giờ dính lỗi `CA-E010`).
    - **Tự động tắt Trợ năng khi mở VNeID / MB Bank từ màn hình chính:** Ngay khi phát hiện app ngân hàng / VNeID trong danh sách mở lên, EdgeFlow tự tắt Trợ năng tức thì và hiện thông báo nhẹ để chạm **Bật lại** sau khi giao dịch xong.
  - **Bật/tắt trực tiếp Wi-Fi, 4G/5G, Bluetooth, NFC ngay từ Quick Tools (không cần Shizuku):** Tự động điều khiển nhanh qua Control Center của HyperOS / Android 12–17 và tự đóng bảng trong tích tắc (chạm giữ vẫn mở trang Cài đặt chi tiết).

## Tính năng v2.0.2

- **Đồng bộ real-time cho thanh Độ sáng & Âm lượng trong Quick Tools:** Lắng nghe `ContentObserver` (`screen_brightness`, `screen_brightness_mode`, `screen_brightness_float` hỗ trợ dải `0..4095` của HyperOS) và `BroadcastReceiver` (`VOLUME_CHANGED_ACTION`, `RINGER_MODE_CHANGED_ACTION`). Khi bấm Auto (`A`), dùng phím cứng âm lượng hoặc chỉnh ở Control Center, thanh trượt Pill & icon Loa tự chạy theo tức thì mà không bị giật tay khi đang kéo.

## Tính năng v2.0.1

- **VNeID / MB Bank siêu gọn (không cần Shizuku chạy ngầm, không dính lỗi `CA-E010`):** Hỗ trợ quyền chuẩn `WRITE_SECURE_SETTINGS` (cấp 1 lần qua laptop/ADB rồi tắt sạch ADB & Tùy chọn nhà phát triển) để bật lại Trợ năng 1 chạm sau khi thoát Chế độ Ngân hàng.
- **Quick Tools gọn kiểu Samsung OHO+:** Thu nhỏ kích thước vừa vặn 1 ngón cái (`248dp`), bộ icon vector giống Samsung (đèn pin, chụp MH, xoay MH, khóa MH, loa, Wi-Fi, 4G `↓↑`, Bluetooth, NFC, khiên Bank Mode).
- **Mũi tên `︿ / ﹀` tăng/giảm ±10% âm lượng mỗi chạm** (cập nhật thanh trượt Pill ngay lập tức thay vì phải kéo thả).

## Tính năng v2.0.0

- **Quick Tools kiểu Samsung OHO+:** Thanh Độ sáng + Âm lượng dạng Pill dày 120Hz, hộp Media/Âm thanh mở rộng 4 kênh (Chuông, Thông báo, Hệ thống, Báo thức) và lưới 12 nút tròn chỉ hiển thị icon.
- **Tích hợp Shizuku (tùy chọn, không cần Root):** Chạm ngắn bật/tắt trực tiếp **Wi-Fi, 4G/5G, Bluetooth, NFC** ngay trên Quick Tools (chạm giữ mở cài đặt chi tiết).
- **Chế độ Ngân hàng / VNeID (`disableSelf()`):** Tắt thật Trợ năng 1 chạm (hoặc tự tắt khi mở VNeID / MB Bank / app ngân hàng đã chọn từ Quick Launcher), kèm thông báo & Control Center Tile bật lại 1 chạm qua Shizuku.
- **Giao diện cài đặt chuẩn Good Lock:** Gom gọn về 1 trang chính trực quan (Công tắc tổng → Xem trước tay nắm → Tay nắm trái/phải → Nhóm cài đặt Cử chỉ, Công cụ nổi, Nâng cao/Shizuku).
- **Tối ưu gọn nhẹ:** Bỏ `navigation-compose`, chuyển cache icon sang `LruCache(48)`, lắng nghe `TYPE_WINDOWS_CHANGED` động theo cài đặt bàn phím.

## Tính năng cốt lõi

- **Kiến trúc Hybrid siêu nhẹ (~34 MB RAM chạy nền, APK Release ~1.4 MB):**
  - **Tầng Engine & Overlays:** Pure Kotlin + `View`/`Canvas` tăng tốc phần cứng (`LAYER_TYPE_HARDWARE`), không cấp phát bộ nhớ trong `onTouchEvent`/`onDraw` ở 120Hz.
  - **Tầng Cài đặt:** Jetpack Compose + Material 3, hỗ trợ **Tiếng Việt / English** và giao diện **Tối / Sáng / Theo hệ thống**.
- **Tối đa 6 vùng vuốt độc lập** (Trái/Phải × Giữa/Trên/Dưới), mỗi vùng hỗ trợ **6 thao tác** (Vuốt thẳng, Chéo lên, Chéo xuống × Ngắn / Dài).
- **Hơn 35 hành động & bộ công cụ nổi (Power Tools):**
  - **Quick Tools:** Thanh độ sáng, âm lượng, điều khiển nhạc và lưới phím tắt nhanh.
  - **Quick Launcher:** Khay mở nhanh ứng dụng yêu thích nhiều trang (hỗ trợ cuộn vòng lặp).
  - **Task Switcher:** Chuyển đổi nhanh ứng dụng vừa dùng bằng một tay.
  - **Virtual Touchpad:** Bàn di chuột ảo + con trỏ để thao tác góc trên màn hình lớn bằng một ngón cái.
  - **Floating Navigation Bar:** Thanh điều hướng nổi kéo thả được.
  - **Radial Pie Menu:** Menu quạt tròn 8 hướng quanh ngón cái.
- **Tối ưu ngữ cảnh & HyperOS:**
  - Tự động tránh bàn phím ảo (đẩy lên trên hoặc ẩn khi gõ phím).
  - Cấu hình riêng cho màn hình ngang, màn hình khóa và danh sách ngoại lệ theo ứng dụng/game.
  - Quick Settings Tile tạm dừng 1 chạm từ Control Center + **Trung tâm tối ưu HyperOS / Redmi**.
  - Sao lưu & khôi phục cấu hình ra file JSON.

## Build từ mã nguồn

Yêu cầu: **JDK 21+** (hoặc JDK 25), **Android SDK Platform 37**.

```bash
./gradlew testDebugUnitTest assembleDebug
```

Để ký bản Release, khai báo thông tin keystore qua biến môi trường hoặc `local.properties` (`EDGEFLOW_STORE_FILE`, `EDGEFLOW_STORE_PASSWORD`, `EDGEFLOW_KEY_ALIAS`, `EDGEFLOW_KEY_PASSWORD`), sau đó chạy:

```bash
./gradlew assembleRelease
```

## Tải về

Tải file `.apk` mới nhất tại mục **[Releases](https://github.com/batrunghoang833/EdgeFlow-OHO-Plus/releases)**.
