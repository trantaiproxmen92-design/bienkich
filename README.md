# 🎬 Phòng Họp 7 AI Cinema Studio — Google AI Studio • Google Flow • Muse Cookie

Ứng dụng web **Pure Java 17** (không cần thư viện ngoài, không bắt buộc Maven/Gradle) mô phỏng **Phòng Họp Sản Xuất Phim 7 AI Chia Role Rạch Ròi**, tích hợp gọn sạch đúng 3 nền tảng thực chiến và **FFmpeg** để đi trọn mạch từ **1 dòng chủ đề → Kịch bản 7 bộ phận → Ảnh 16:9 → Video → Ghép `Final-Cut.mp4`**:

- **🌐 Google AI Studio** (`https://aistudio.google.com/prompts/new_chat`): Họp 7 AI không cần API Key — hỗ trợ cả **1-Lượt Trọn 7 AI** (tự tách 7 chặng) lẫn **Từng chặng lẻ** (song song Chặng 2 & Phản biện đối trọng v2).
- **🌊 Google Flow** (`flow.google.com`):
  - **Tạo ảnh 16:9**: cố định **Nano Banana 3** (kèm 3 *Flow Ingredients* đồng nhất nhân vật/bối cảnh/đạo cụ & upload ảnh trực tiếp lên từng Shot).
  - **Tạo video (3 tùy chọn)**: `Omni 1.2` | `Veo 3.1 Lite` | **`Veo 3.1 Lite [Lower Priority]`** *(mặc định)*.
- **🍪 Muse (Login Cookie)**: Hỗ trợ dán chuỗi Cookie phiên đăng nhập Muse (ẩn bảo mật trên UI) và ghép clip `.mp4` cùng Timeline.
- **⚡ Nút 1-Click Tự Động 4 Pha**: Chạy khép kín **Họp 7 AI & viết prompt → Tạo ảnh 16:9 → Tạo video (Muse Cookie / FFmpeg Ken Burns Animatic) → Ghép xuất `Final-Cut.mp4`**.

---

## 1. Luồng Sản Xuất 4 Pha Khép Kín

```mermaid
flowchart LR
    T["💡 1 Dòng Chủ Đề"] --> P1["Pha 1: 🤖 Họp 7 AI & Viết Prompt<br/>Google AI Studio (1-lượt / từng chặng)<br/>hoặc chạy tự động 1-Click"]
    P1 --> P2["Pha 2: 🍌 Tạo Ảnh 16:9<br/>3 Flow Ingredients + Shot List<br/>Nano Banana 3 / Khung 16:9"]
    P2 --> P3["Pha 3: 🎥 Tạo Video<br/>Google Flow (Veo 3.1 Lite [LP] / Veo 3.1 Lite / Omni 1.2)<br/>Muse Login Cookie / FFmpeg Animatic"]
    P3 --> P4["Pha 4: 🎞️ Ghép Final-Cut.mp4<br/>FFmpeg 1280×720 30fps H.264/AAC<br/>Trình phát Timeline & Tải về"]
```

---

## 2. Nguyên Tắc Chia Role Rạch Ròi (7 AI — 7 Chặng Bàn Giao)

| Chặng | Vai trò AI | Tag | Phụ trách chính | Ranh giới không lấn sân |
| :---: | :--- | :---: | :--- | :--- |
| **1 & 7** | **Đạo diễn & Sản xuất** | `@daodien` | Creative Brief, tầm nhìn 3 hồi, phân công 6 tổ, phân xử tranh luận & Tổng duyệt chốt bấm máy (`GREENLIT`). | Không viết thay thoại hay bảng Shot kỹ thuật. |
| **2A** *(Song song)* | **Nhân vật & Tâm lý** | `@nhanvat` | Hồ sơ nhân vật, vết xước tâm lý, hành vi nhỏ & Kiểm toán tâm lý kịch bản. | Không viết lời thoại hay thiết kế bối cảnh. |
| **2B** *(Song song)* | **Bối cảnh & Mỹ thuật** | `@mythuat` | Không gian, bảng màu mã `#HEX` 3 hồi, Hero Props & phục trang (nguồn cho *Nano Banana 3 Ingredients*). | Không quyết định góc máy hay cỡ cảnh. |
| **3** *(Phản biện v2)* | **Biên kịch & Thoại** | `@thoai` | Kịch bản phân cảnh chuẩn điện ảnh, hành động giàu subtext & thoại tinh gọn. | Không vẽ shot list quay phim hay trộn âm thanh hậu kỳ. |
| **4** | **Biên kịch & Âm thanh (Tiền kỳ)** | `@amthanh_kb` | Lời bình VO (130–150 từ/phút), Sonic Motifs & thẻ `[AMB]` `[SFX]` `[MUSIC]` `[SILENCE]`. | Không can thiệp kỹ thuật EQ/Ducking hậu kỳ. |
| **5** *(Phản biện v2)* | **Storyboard & Quay phim (DOP)** | `@quayphim` | Bảng Shot List 6 cột (cỡ cảnh, góc máy, chuyển động, ống kính, blocking, ánh sáng). | Không tự ý sửa cốt truyện hay lời thoại gốc. |
| **6** | **Dựng phim & Âm thanh (Hậu kỳ)** | `@dungphim` | Nhịp cắt (Pacing), `J-Cut / L-Cut`, EQ/Ducking, Stereo Panning & cảnh báo lỗi khó dựng. | Không viết lại lời bình VO hay đổi kịch bản gốc. |

---

## 3. Tính Năng Nổi Bật

### ⚡ 1-Click Tự Động 4 Pha & Hộp Đen Tiến Trình
- Chọn phạm vi tạo video ngay trên thanh tiêu đề hoặc hộp thoại tạo chủ đề: **`⚡ 2 Shot chính`** *(mặc định)*, **`🎬 Toàn bộ Shot`**, hoặc **`🖼 Chỉ Ảnh 16:9`**.
- Theo dõi trực tiếp 4 thẻ pha qua **SSE (Server-Sent Events)**; khi hoàn tất tự mở **Màn Hình Thành Phẩm** kèm trình phát **`Final-Cut.mp4`** (có sẵn ảnh bìa 16:9), tóm tắt Đạo diễn, lưới 16:9 từng Shot (Copy Prompt Nano Banana 3 / Copy Video Flow / Upload `.mp4` thay thế / Ghép lại Final Cut) và nút **`👁 Xem biên bản 7 AI & AI Studio`** chuyển qua lại tức thì.

### 🌐 Google AI Studio Bridge (Không Cần API Key)
- **Chế độ 1-Lượt Trọn 7 AI**: 1 click copy **Master Prompt 7 AI** mở ngay `aistudio.google.com/prompts/new_chat`, sau đó dán kết quả trả về để hệ thống tự tách đủ 7 chặng, 3 *Flow Ingredients* và toàn bộ bảng *Shot List*.
- **Chế độ Từng chặng lẻ**: Đóng gói đúng System Prompt + Hồ sơ bàn giao các chặng trước, hỗ trợ Chặng 2 song song, Phản biện đối trọng → Đạo diễn phân xử → Tác giả hoàn thiện `v2`, lưu lịch sử phiên bản (`v1`/`v2`/Chủ tọa sửa tay) và cảnh báo đồng bộ `STALE` cho các chặng phía sau.

### 🎬 Google Flow & Muse Cookie Studio + FFmpeg Final Cut
- **Thanh chọn Model trực tiếp**: Cố định ảnh **`🍌 Nano Banana 3 (16:9)`** và chọn nhanh 3 model video **`Omni 1.2`**, **`Veo 3.1 Lite`**, **`Veo 3.1 Lite [Lower Priority]`** *(mặc định)*.
- **Muse (Login Cookie)**: Dán chuỗi Cookie phiên đăng nhập Muse (tự động che bảo mật trên giao diện), kiểm tra kết nối qua header `Cookie` hoặc mở nhanh Web Muse.
- **Trình phát Nối Tiếp Timeline & FFmpeg**: Stream video mượt với HTTP Range `206 Partial Content`, dựng nhanh **FFmpeg Ken Burns Animatic** từ ảnh 16:9 từng Shot và ghép xuất 1 file **`Final-Cut.mp4`** chuẩn `1280×720 30fps H.264/AAC`.
- **Xuất hồ sơ đa định dạng**: Production Bible (`.md`), Shot List Excel (`.csv` UTF-8 BOM), Bản in **Production Book & Storyboard Deck (PDF)**, giao diện **Dark Cinema / Light Studio** có thể thu gọn Sidebar và thanh 7 chặng.

---

## 4. Yêu Cầu Hệ Thống & Cách Chạy Nhanh

### Yêu cầu
- **JDK 17+** (không cần tải dependency hay cài Maven/Gradle để chạy).
- **FFmpeg** *(khuyến nghị, có sẵn trên PATH hoặc cài qua WinGet `winget install Gyan.FFmpeg`)* để dựng Animatic `.mp4` và ghép xuất `Final-Cut.mp4`.

### Chạy trên Windows
- **Nhấn đúp:** [`run.bat`](run.bat)
- **Hoặc chạy bằng PowerShell:**
  ```powershell
  # Biên dịch và khởi động máy chủ tại http://localhost:8080
  .\run.ps1

  # Đổi cổng tùy chọn (VD: 9090)
  .\run.ps1 -Port 9090

  # Chạy toàn bộ bộ kiểm thử tự động (Unit + FFmpeg + HTTP 206 + 1-Click)
  .\run.ps1 -TestOnly

  # Chỉ chạy kiểm thử đơn vị không mở socket
  .\run.ps1 -TestOnly -UnitOnly
  ```
- Sau khi khởi động, mở trình duyệt tại **http://localhost:8080**.

---

## 5. Cấu Trúc Dự Án

```text
bienkich/
├── pom.xml                                        # Cấu hình Maven chuẩn JDK 17 (tùy chọn)
├── run.ps1 / run.bat                              # Script biên dịch, chạy test và khởi động 1 lệnh
├── src/
│   ├── main/
│   │   ├── java/com/bienkich/
│   │   │   ├── Main.java                          # Điểm khởi chạy HttpServer & Wiring các service
│   │   │   ├── model/                             # AgentRole, MeetingRoom, PipelineStage, StageDeliverable,
│   │   │   │                                      # DeliverableVersion, MeetingMessage, FlowIngredient,
│   │   │   │                                      # StoryboardShot, OneClickState, VideoConfig, LlmConfig
│   │   │   ├── repository/
│   │   │   │   └── StorageRepository.java         # Lưu trữ JSON UTF-8 thread-safe (atomic write) + media
│   │   │   ├── service/
│   │   │   │   ├── DefaultAgentsFactory.java      # 7 System Prompt gốc & phòng mẫu "Vẫn Còn Nóng"
│   │   │   │   ├── AiStudioBridgeService.java     # Đóng gói Prompt AI Studio (1-lượt & từng chặng) + parser
│   │   │   │   ├── MeetingOrchestrator.java       # Điều phối 7 chặng, song song Chặng 2, phản biện v2 & xuất file
│   │   │   │   ├── OneClickProductionService.java # Điều phối 1-Click 4 Pha (Họp → Ảnh → Video → Final Cut)
│   │   │   │   ├── StoryboardService.java         # Tách Shot List, 3 Flow Ingredients & dựng khung 16:9 SVG
│   │   │   │   ├── VideoStudioService.java        # Upload Nano Banana 3/.mp4, Muse Cookie, FFmpeg Animatic & Stitch
│   │   │   │   ├── SseEventBus.java               # Phát sự kiện trực tiếp (SSE) tới trình duyệt
│   │   │   │   ├── DemoSimulatorService.java      # Bộ giả lập cục bộ cho kiểm thử & dựng nháp nhanh
│   │   │   │   └── LlmClientService.java          # Tầng HTTP client (Java 17 HttpClient)
│   │   │   ├── util/
│   │   │   │   └── JsonCodec.java                 # Bộ parse/serialize JSON RFC-8259 thuần Java (0 dependency)
│   │   │   └── web/
│   │   │       ├── WebServer.java                 # Máy chủ HTTP nhúng (com.sun.net.httpserver) + static files
│   │   │       └── ApiController.java             # REST API, SSE stream & HTTP Range 206 media streaming
│   │   └── resources/static/
│   │       ├── index.html                         # Giao diện Studio đơn trang (AI Studio + Flow + Muse Cookie)
│   │       ├── css/styles.css                     # Hệ thống giao diện Dark Cinema / Light Studio
│   │       └── js/
│   │           ├── app.js                         # Logic giao diện, SSE, Sequence Player & Hộp Đen 4 Pha
│   │           └── markdown.js                    # Bộ render Markdown + tô màu mã Hex & thẻ âm thanh
│   └── test/java/com/bienkich/
│       └── AppSelfTest.java                       # 7 bộ kiểm thử tự động End-to-End (Unit + FFmpeg + HTTP)
└── data/                                          # Dữ liệu runtime cục bộ (đã loại trừ trong .gitignore)
```

---

## 6. Các Nhóm REST API Chính

| Nhóm | Endpoint tiêu biểu | Chức năng |
| :--- | :--- | :--- |
| **Hệ thống** | `GET /api/health`, `GET /api/bootstrap` | Kiểm tra trạng thái, FFmpeg, nạp 7 Agent, cấu hình Flow/Muse & danh sách phòng. |
| **Phòng họp & 1-Click** | `POST /api/rooms`, `POST /api/rooms/one-click-launch`, `POST /api/rooms/{id}/one-click`, `GET /api/rooms/{id}/stream` | Tạo phòng, khởi chạy 1-Click 4 Pha và nhận cập nhật trực tiếp qua SSE. |
| **Google AI Studio Bridge** | `GET /api/rooms/{id}/aistudio/master-packet`, `POST .../submit-master`, `GET .../packet`, `POST .../submit` | Tạo Master Prompt 7 AI / Prompt từng lượt và nạp kết quả dán từ Google AI Studio. |
| **Google Flow & Storyboard** | `POST /api/rooms/{id}/storyboard/extract`, `POST .../shots/{n}/upload-image`, `POST .../video/upload/{n}`, `POST .../video/ingredients/{ingId}/upload` | Tách Shot & Ingredients, upload ảnh **Nano Banana 3** và clip `.mp4` từ Google Flow. |
| **Muse Cookie & FFmpeg** | `GET/PUT /api/video-config`, `POST /api/video-config/test`, `POST .../generate-muse`, `POST .../generate-animatic`, `POST .../video/stitch` | Lưu/kiểm tra cấu hình Google Flow & Muse Login Cookie, dựng Animatic & ghép `Final-Cut.mp4`. |
| **Media & Xuất hồ sơ** | `GET /api/media/{roomId}/{file}` (`206 Partial Content`), `GET .../export`, `.../export/csv`, `.../export/print` | Stream video tua mượt và xuất Markdown, Excel CSV, bản in PDF. |

---

## 7. Bảo Mật & Lưu Trữ Cục Bộ
- Toàn bộ thư mục runtime `data/` (gồm phòng họp, file ảnh/video tải lên, `video_config.json`, `config.json`) đã được loại trừ trong [`.gitignore`](.gitignore) để không bao giờ đẩy dữ liệu cá nhân hay Cookie lên GitHub.
- Chuỗi **Muse Login Cookie** chỉ lưu cục bộ trên máy người dùng và luôn được che ký tự (`museCookieMasked`) khi trả về giao diện web.
