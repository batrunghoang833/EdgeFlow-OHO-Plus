# EdgeFlow OHO+

**EdgeFlow OHO+** là ứng dụng cử chỉ vuốt cạnh một tay cho Android (viết bằng **100% Kotlin**), lấy cảm hứng từ **Samsung One Hand Operation + (Good Lock)** và tối ưu hóa độ mượt **120Hz** cùng độ ổn định nền cho **Xiaomi / Redmi (HyperOS)** cũng như mọi thiết bị Android 8.0 – Android 17 (`minSdk 26` – `compileSdk 37`).

## Tính năng chính (v1.0.0)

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
