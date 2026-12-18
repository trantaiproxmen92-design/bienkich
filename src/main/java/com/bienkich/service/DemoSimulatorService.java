package com.bienkich.service;

import com.bienkich.model.AgentRole;
import com.bienkich.model.MeetingRoom;
import com.bienkich.model.PipelineStage;

/**
 * Rich built-in Demo Simulator that works out-of-the-box without any API key.
 * - Produces the exact canonical outputs from the Gemini chat for "Vẫn Còn Nóng".
 * - Dynamically generates strict role-separated outputs tailored to ANY custom film premise,
 *   including direct @mention Q&A, Psychological Audit, Editing Audit, and Director Sign-off.
 */
public class DemoSimulatorService {

    public static final String VAN_CON_NONG_STAGE_1 = """
### Tầm nhìn đạo diễn (Director's Vision)
- **Chủ đề:** Tình thương không cần lời nói; sự ân hận muộn màng khi người trẻ trút áp lực công việc lên người thân nhất.
- **Cảm xúc chủ đạo:** Đi từ ngột ngạt, cáu gắt (lạnh) → lẻ loi, mệt mỏi (trung tính) → vỡ òa, ấm áp (nóng).
- **Phong cách tham chiếu:** Hiện thực tối giản (Minimalist Realism), nhịp chậm dần về cuối, kể chuyện bằng âm thanh và ánh sáng thay vì thoại dài dòng.

### Định hướng phối hợp (Department Notes)
- **Nhân vật & Tâm lý:** Tránh biến nhân vật chính thành đứa con bất hiếu; sự gắt gỏng phải xuất phát từ tự ti và kiệt sức.
- **Bối cảnh & Mỹ thuật:** Tạo tương phản nhiệt độ màu rõ rệt giữa văn phòng lạnh lẽo và ánh đèn vàng ở cửa phòng trọ.
- **Biên kịch & Thoại:** Tối đa 4 câu thoại ngắn; giấu lý do thực sự của cuộc gọi đến giây thứ 50.
- **Biên kịch & Âm thanh:** Dùng tiếng nổ máy xe cũ của bố làm mô-típ âm thanh (Sonic Motif) xuyên suốt.
- **Quay phim & Dựng:** Tổng đúng 8 cú máy (60 giây), tận dụng cắt nối bằng âm thanh (J-Cut/L-Cut) để chuyển không gian mượt.

### Đánh giá sản xuất (Production Feasibility)
- **Rủi ro lớn nhất:** Quay cảnh mưa đêm ngoài trời dễ tốn chi phí máy phun mưa và ảnh hưởng thiết bị thu âm.
- **Phương án tinh gọn:** Chọn bối cảnh mặt đường vừa tạnh mưa (xịt nước làm ướt mặt ngõ hẹp để phản chiếu ánh đèn) kết hợp tiếng mưa hậu kỳ; chỉ cần 1 diễn viên chính và 1 diễn viên đóng thế chạy xe máy ở xa (không cần lộ mặt bố).

### Quyết định / Bước tiếp theo
1. Giao đồng thời cho tổ **Nhân vật & Tâm lý** và **Bối cảnh & Mỹ thuật** dựng nền tảng trong cùng Chặng 2 (song song).
2. Sau khi chốt Character Bible và Color Script, bàn giao cho tổ **Biên kịch & Thoại** viết phân cảnh.""";

    public static final String VAN_CON_NONG_STAGE_2_CHAR = """
### Bản sắc lõi (Nhân vật chính: Minh, 26 tuổi — Nhân viên thiết kế tại Hà Nội)
- **Want (Mục tiêu bề mặt):** Hoàn thành deadline để chứng minh mình tự lập, không cần ai lo lắng.
- **Need (Nhu cầu sâu thẳm):** Cho phép bản thân được yếu đuối và đón nhận sự chăm sóc từ gia đình.
- **Vết thương quá khứ & Niềm tin sai lệch:** Minh từng cãi lời bố để theo nghề tự do; anh luôn mang niềm tin sai lệch rằng *"Nếu mình tỏ ra vất vả, bố sẽ nghĩ mình thất bại."*

### Tâm lý & Hành vi
- **Cơ chế phòng vệ:** Đẩy người thân ra xa bằng thái độ cộc lốc mỗi khi áp lực chạm ngưỡng (phản ứng né tránh để giấu sự bất lực).
- **Thói quen vô thức:** Day ấn thái dương khi stress, thở hắt ra sau khi làm người khác tổn thương.

### Giọng nói (Voice Profile)
- **Minh:** Nói nhanh, ngắt chữ, hay lặp từ *"rồi, rồi"*, né tránh câu hỏi về chuyện ăn uống hay sức khỏe.
- **Ông Hùng (58 tuổi — giọng qua điện thoại):** Chậm rãi, câu ngắn, không bao giờ nói *"bố thương con"* mà luôn hỏi bằng hành động thực tế (*"Về chưa?"*, *"Ăn chưa?"*).

### Cung phát triển (Character Arc)
Gồng mình phòng vệ (cắt ngang lời bố) → Khựng lại hoài nghi (nghe tiếng xe quen) → Buông bỏ lớp vỏ cứng rắn (chạm vào hơi ấm cặp lồng và chủ động gọi lại).

### Ma trận quan hệ
Minh ↔ Ông Hùng là mối quan hệ lệch pha giao tiếp — bố dùng sự hiện diện âm thầm để yêu thương, còn con lại hiểu nhầm đó là sự kiểm soát gây thêm áp lực.""";

    public static final String VAN_CON_NONG_STAGE_2_ART = """
### Khái niệm thị giác (Visual Concept & Mood)
- **Từ khóa:** Đô thị khuya, ẩm ướt, tương phản nóng–lạnh, chân thực gần gũi.
- **Chất liệu (Texture):** Kính văn phòng phản chiếu ánh đèn huỳnh quang sắc lạnh đối lập với mặt tường vôi ngõ nhỏ tróc nhẹ, nhựa áo mưa cũ bóng nước và hơi nước mờ ấm áp.

### Hệ thống màu sắc (Color Palette)
- **Hồi 1 (Văn phòng):** Xanh thép `#2C3E50` + Trắng huỳnh quang `#D6EAF8` — tạo cảm giác áp lực, khô khan, cô lập.
- **Hồi 2 (Con ngõ đêm):** Xám ướt `#1C2833` + Điểm nhấn Đỏ đèn hậu `#C0392B` — báo hiệu sự bỏ lỡ và khoảng cách.
- **Hồi 3 (Cửa phòng trọ):** Vàng hổ phách `#E67E22` + Nâu ấm `#6E2C00` — sự bao bọc, hơi ấm gia đình.

### Chi tiết bối cảnh & Đạo cụ (Set & Props Breakdown)
- **Văn phòng:** Bàn làm việc bừa bộn giấy nhớ, ly cà phê đá đã tan hết nước, màn hình máy tính mở file thiết kế dày đặc.
- **Hero Props (Đạo cụ biểu tượng):** Chiếc cặp lồng inox 3 ngăn đã trầy xước nhẹ, được bọc kín cẩn thận bằng chiếc áo mưa bộ đội màu xanh rêu cũ (chi tiết giúp Minh nhận ra ngay của bố mà không cần lời giải thích).
- **Practical Lights:** Bóng đèn sợi đốt vàng treo trên cửa phòng trọ chập chờn nhẹ.

### Phục trang & Tạo hình (Costume & Styling)
- **Minh:** Sơ mi xanh nhạt nhăn ở khuỷu tay, xắn tay áo lỡ, cổ áo mở cúc, quầng mắt thâm nhẹ, ba lô sờn vai đeo lệch một bên.""";

    public static final String VAN_CON_NONG_STAGE_3 = """
```screenplay
INT. VĂN PHÒNG - ĐÊM (22:45)

Màn hình máy tính sáng gắt. Ngón tay MINH (26) gõ phím dồn dập.
Cạnh bàn phím, chiếc điện thoại rung bần bật: "BỐ".

Minh nhíu mày, day thái dương rồi nhấn nghe, kẹp máy vào vai.

                    MINH
          Alo, con nghe đây.

                    ÔNG HÙNG (V.O. - QUA ĐIỆN THOẠI)
          Minh à... nay về chưa con?

                    MINH
          (ngắt lời, giọng gấp)
          Con đang chạy nốt file, chắc muộn. Con ăn
          ngoài rồi, bố ngủ trước đi, đêm hôm gọi
          làm gì mất giấc.

Đầu dây bên kia im lặng nửa nhịp.

                    ÔNG HÙNG (V.O.)
          Ừ... thế cố làm rồi về sớm.

Minh tắt máy ngay lập tức, thả mạnh điện thoại xuống bàn.

EXT. CON NGÕ NHỎ - ĐÊM (23:30)

Mặt đường ướt loáng ánh đèn. Minh đeo ba lô lầm lũi đi vào ngõ.
Phía cuối ngõ, một chiếc xe máy cũ nổ máy LẠCH TẠCH quen thuộc
rồi rẽ khuất góc tường, chỉ còn vệt đèn hậu đỏ mờ dần.

Minh khựng lại, nheo mắt nhìn theo khoảng trống, rồi lắc đầu
thở dài bước tiếp.

EXT. CỬA PHÒNG TRỌ - ĐÊM (LIỀN MẠCH)

Minh dừng trước cánh cửa tối. Trên tay nắm cửa treo một bọc
áo mưa màu xanh rêu cũ, còn đọng vài giọt nước.

Minh sững người. Anh tháo nút buộc, mở nắp cặp lồng inox bên
trong. Một làn khói trắng mỏng bốc lên trước mặt anh.

Điện thoại trong túi rung nhẹ. Minh rút ra. Tin nhắn gửi 5
phút trước từ "BỐ":
"Canh cá rô bố bọc áo mưa cho đỡ nguội. Về ăn rồi hãy ngủ."

Cằm Minh hơi run. Anh mím môi, ấn ngón tay vào nút GỌI LẠI.
```

### Mục tiêu cảnh & Ẩn ý (Scene Objective & Subtext)
- **Mục tiêu:** Chuyển dịch giá trị từ *Cự tuyệt sự quan tâm* sang *Nhận ra mình đã vô tâm*.
- **Ẩn ý:** Khi ông Hùng hỏi *"Nay về chưa con?"*, ông không hỏi để kiểm soát mà đang đứng ngay đầu ngõ chờ đưa cơm. Sự im lặng nửa nhịp trước khi ông nói *"Ừ..."* là khoảnh khắc ông quyết định không làm phiền con nữa mà lặng lẽ treo cơm ngoài cửa.""";

    public static final String VAN_CON_NONG_STAGE_4 = """
### Hệ thống Sonic Motif (Mô-típ âm thanh)
- **Motif Áp lực:** Tiếng gõ bàn phím cơ dồn dập + tiếng ù tần số thấp của đèn huỳnh quang.
- **Motif Người cha:** Tiếng động cơ xe máy cũ nổ giòn, hơi hụt nhịp đặc trưng (báo hiệu sự hiện diện dù không thấy mặt).

### Kịch bản Âm thanh Tiền kỳ (Audio-First Script)
- **00:00 – 00:20 | CẢNH VĂN PHÒNG**
  - `[AMB]` Tiếng điều hòa rì rầm đều đều, tiếng mưa nặng hạt gõ đều lên kính cửa sổ.
  - `[SFX]` Tiếng gõ phím dồn dập, gấp gáp. Tiếng điện thoại rung rè trên mặt gỗ (2 hồi).
  - `[VO / THOẠI - Minh | Khô, nhanh, hơi gắt, không dừng lấy hơi]:` "Alo / con nghe đây."
  - `[VO / THOẠI - Ông Hùng (qua loa điện thoại, hơi rè, lẫn tiếng mưa ngoài trời nhẹ) | Trầm, chậm, hơi ngập ngừng]:` "Minh à // nay về chưa con?"
  - `[VO / THOẠI - Minh | Cắt ngang ngay lập tức, nhịp gấp]:` "Con đang chạy nốt file / chắc muộn. Con ăn ngoài rồi / bố ngủ trước đi / đêm hôm gọi làm gì mất giấc."
  - `[SILENCE - 1 giây]` *(Chỉ còn tiếng mưa lạo xạo rất nhỏ từ đầu dây ông Hùng — manh mối ẩn).*
  - `[VO / THOẠI - Ông Hùng | Nhẹ hẳn xuống, nén tiếng thở]:` "Ừ // thế cố làm rồi về sớm."
  - `[SFX]` Tiếng "tút" cúp máy gọn lỏn. Tiếng điện thoại đặt cạch xuống bàn.

- **00:20 – 00:40 | CẢNH CON NGÕ**
  - `[AMB]` Tiếng mưa đã tạnh hẳn, chỉ còn tiếng nước nhỏ giọt từ mái tôn xuống vũng nước.
  - `[SFX]` Tiếng bước chân lê nặng nề trên mặt nhựa ướt.
  - `[SFX]` *(SONIC MOTIF)* Từ xa vọng lại tiếng pô xe máy cũ nổ "bạch bạch bạch" hơi khàn rồi nhỏ dần, tan vào tiếng đêm.

- **00:40 – 01:00 | CẢNH CỬA PHÒNG TRỌ**
  - `[SFX]` Tiếng sột soạt rất gần của vải áo mưa nhựa. Tiếng bật khóa cặp lồng inox "tách – tách" trong trẻo.
  - `[SILENCE - 2 giây]` *(Toàn bộ tạp âm phố xá rút sạch khi làn khói bốc lên).*
  - `[SFX]` Tiếng tin nhắn đến "ting" rất khẽ.
  - `[MUSIC]` Một nốt piano đơn mộc mạc bắt đầu ngân lên, chậm rãi, ấm áp, nối tiếp bằng tiếng cello kéo dài nhẹ nhàng.
  - `[SFX]` Tiếng chuông chờ điện thoại "tút... tút..." vang lên khi màn hình chuyển đen (Fade to Black).""";

    public static final String VAN_CON_NONG_STAGE_5 = """
### Bảng Shot List & Storyboard (8 cú máy — Tổng 60 giây)

| Shot # | Cỡ cảnh & Góc máy | Chuyển động & Ống kính | Mô tả khung hình & Blocking | Ánh sáng & Tâm trạng | Thời lượng (s) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | ECU (Đặc tả) / High-angle | Static / 85mm | Ngón tay Minh gõ phím loạn xạ; góc khung hình mờ (foreground) là điện thoại sáng tên "BỐ". | Ánh sáng xanh lạnh hắt từ màn hình. Căng thẳng, ngột ngạt. | 5s |
| 2 | MS (Trung cảnh) / Eye-level | Slow Push-in / 50mm | Minh kẹp điện thoại lên vai, vừa nhìn màn hình vừa cắt lời bố rồi cúp máy cái rụp. | Đèn huỳnh quang chiếu đỉnh đầu tạo bóng sâu dưới hốc mắt. Lạnh lẽo. | 10s |
| 3 | CU (Cận cảnh) / High-angle | Static / 50mm | Tay Minh thả mạnh điện thoại xuống bàn; màn hình tối đen phản chiếu bóng cửa sổ mưa. | Tương phản cao (Low-key). Hụt hẫng, câm lặng. | 5s |
| 4 | WS (Toàn cảnh) / Eye-level | Static / 35mm | Con ngõ sâu hun hút; Minh nhỏ bé bước vào tiền cảnh; cuối ngõ ánh đèn hậu đỏ xe máy vừa khuất góc tường. | Đường ướt phản chiếu đèn đường vàng mờ và vệt đỏ xa. Cô đơn, lỡ nhịp. | 8s |
| 5 | MS-OTS (Qua vai) / Eye-level | Handheld nhẹ / 50mm | Minh khựng lại, ngoái đầu nhìn khoảng trống cuối ngõ như nghe tiếng quen, rồi lắc đầu đi tiếp. | Ánh sáng cạnh (Rim light) lên vai Minh từ đèn cột điện. Hoài nghi, mệt mỏi. | 7s |
| 6 | CU (Cận cảnh) / Eye-level | Pan nhẹ theo tay / 50mm | Ánh nhìn dừng ở tay nắm cửa có bọc áo mưa xanh rêu cũ; tay Minh đưa lên chạm nhẹ rồi khựng lại. | Đèn vàng hành lang (Practical) bắt đầu bao phủ khung hình. Chuyển tông ấm. | 8s |
| 7 | CU (Cận cảnh) / Low-angle nhẹ | Slow Tilt-up / 50mm | Minh mở nắp cặp lồng inox; làn khói trắng bắt đèn vàng bay ngược lên gương mặt ngỡ ngàng của anh. | Backlight chiếu xuyên làn khói trắng ấm áp. Vỡ òa cảm xúc. | 9s |
| 8 | Insert → CU / Eye-level | Static / 85mm | Màn hình điện thoại hiện tin nhắn của bố (4s), cắt sang cận mặt Minh mắt hoe đỏ mím môi ấn gọi lại (4s). | Vàng hổ phách dịu ấm áp bao trọn mặt. Ân hận, gắn kết. | 8s |

### Lưu ý Continuity cho Tổ Dựng phim
- Hướng di chuyển của Minh từ Shot 4 → Shot 6 giữ nhất quán từ trái sang phải màn hình để tạo cảm giác tiến dần về phía nguồn sáng ấm.
- Shot 7 cần quay sẵn 2 take: 1 take nét vào làn khói, 1 take rack-focus từ cặp lồng lên mắt Minh để tổ Dựng có dư nhịp cắt.""";

    public static final String VAN_CON_NONG_STAGE_6 = """
### Phân đoạn 1: Văn phòng (00:00 – 00:20)
- **Mục tiêu nhịp điệu (Pacing & Rhythm):** Dồn dập, gãy gọn, tạo cảm giác bức bối không có chỗ thở.
- **Chiến lược cắt dựng (Editing Notes):** Cắt thẳng (Hard Cut) từ Shot 1 sang Shot 2 đúng lúc Minh nhấn nút nghe. Sử dụng **J-Cut** ở giây 18: cho tiếng mưa nhỏ giọt ngoài ngõ len vào 2 giây trước khi hình ảnh chuyển từ màn hình điện thoại đen (Shot 3) sang con ngõ (Shot 4).
- **Thiết kế âm thanh đa lớp (Audio Layers):**
  - *Dialogue/VO:* Giọng ông Hùng xử lý bộ lọc EQ băng thông hẹp (`300Hz–3kHz`) tạo hiệu ứng loa điện thoại, giữ lại rất nhỏ tiếng mưa rơi ngoài trời lẫn trong mic ông Hùng (chi tiết đắt để khán giả tinh ý nhận ra bố đang ở ngoài đường).
  - *Ambience & Foley:* Tiếng gõ phím đẩy nổi (close-mic), tiếng đèn ù `60Hz` rất nhỏ gây khó chịu tiềm thức.
  - *SFX & Music:* Tuyệt đối không dùng nhạc nền để giữ sự khô khốc thực tế.

### Phân đoạn 2: Con ngõ đêm (00:20 – 00:40)
- **Mục tiêu nhịp điệu (Pacing & Rhythm):** Chậm rãi, kéo giãn thời gian để khán giả cảm nhận sự kiệt sức.
- **Chiến lược cắt dựng (Editing Notes):** Giữ Shot 4 trọn 8 giây không cắt sớm để người xem tự bắt kịp chi tiết đèn hậu đỏ biến mất; cắt sang Shot 5 theo chuyển động xoay đầu của Minh (**Cut on Action**).
- **Thiết kế âm thanh đa lớp (Audio Layers):**
  - *Dialogue/VO:* Không thoại.
  - *Ambience & Foley:* Tiếng bước chân ướt đều đặn, tiếng nước nhỏ từ mái tôn tạo nhịp tích tắc cô độc.
  - *SFX & Music:* Tiếng pô xe máy cũ (Sonic Motif) pan âm thanh từ giữa sang phải (**Stereo Panning**) rồi nhỏ dần theo khoảng cách (Low-pass filter tăng dần khi xa).

### Phân đoạn 3: Cửa phòng trọ & Cao trào (00:40 – 01:00)
- **Mục tiêu nhịp điệu (Pacing & Rhythm):** Chậm hẳn lại, tạo khoảng thở để cảm xúc lắng đọng.
- **Chiến lược cắt dựng (Editing Notes):** Dùng **L-Cut** ở điểm cuối Shot 8: cắt đen màn hình sớm hơn 1.5 giây nhưng vẫn giữ tiếng chuông chờ điện thoại vang lên trên nền đen cùng dòng tên phim **"Vẫn Còn Nóng"**.
- **Thiết kế âm thanh đa lớp (Audio Layers):**
  - *Dialogue/VO:* Không thoại (để cảm xúc hoàn toàn bằng hình ảnh và tin nhắn).
  - *Ambience & Foley:* Khi nắp cặp lồng bật mở ở Shot 7, dùng kỹ thuật tự động giảm âm lượng (**Ducking / Fade out**) rút toàn bộ tạp âm thành phố về 0 trong 2 giây để tạo điểm nhấn cảm xúc tuyệt đối.
  - *SFX & Music:* Nhạc nền Piano + Cello vào đúng nhịp sau tiếng "ting" tin nhắn ở giây 52, tăng nhẹ cường độ rồi dừng mở ở nốt treo (unresolved chord) hòa cùng tiếng chuông chờ "tút... tút...".""";

    public static final String VAN_CON_NONG_STAGE_7 = """
### TỔNG DUYỆT ĐẠO DIỄN & SẢN XUẤT (FINAL SIGN-OFF)
- **Kiểm tra nhất quán 7 bộ phận:** Toàn bộ 7 khâu khớp 100% về tổng thời lượng (**60 giây / 8 shots**), đường dây tâm lý (Minh cộc cằn vì tự ti, không phải vô tình), chi tiết thị giác–âm thanh liên kết chặt chẽ (*tiếng mưa trong mic bố + tiếng xe cũ đầu ngõ + áo mưa xanh rêu + làn khói ấm*).
- **Kiểm tra ranh giới vai trò:**
  - *Biên kịch & Âm thanh* giữ đúng vai trò tiền kỳ (Sonic Motifs + thẻ âm thanh kể chuyện).
  - *Dựng phim & Âm thanh* tập trung chuẩn xác vào hậu kỳ (J-Cut/L-Cut, EQ `300Hz–3kHz`, Stereo Panning, Ducking).
  - *Mỹ thuật* và *Quay phim* phân tách rõ ràng giữa Color Script/Hero Props và góc máy/ống kính.
- **Chấm điểm khả thi:** Đạt mức quay gọn trong **1 đêm (6 tiếng)** với 2 bối cảnh gần nhau (văn phòng + một con ngõ nhỏ) và tối đa 2 diễn viên.
- **Quyết định:** **ĐỦ ĐIỀU KIỆN BẤM MÁY (GREENLIT).**""";

    public String simulateStage(MeetingRoom room, AgentRole agent, PipelineStage stage, String hostExtraNote) {
        boolean isVanConNong = isVanConNongRoom(room) && (hostExtraNote == null || hostExtraNote.isBlank());
        if (isVanConNong) {
            return switch (stage) {
                case STAGE_1_DIRECTOR_VISION -> VAN_CON_NONG_STAGE_1;
                case STAGE_2_WORLD_AND_CHARACTER -> "character".equals(agent.getId()) ? VAN_CON_NONG_STAGE_2_CHAR : VAN_CON_NONG_STAGE_2_ART;
                case STAGE_3_SCREENPLAY_DIALOGUE -> VAN_CON_NONG_STAGE_3;
                case STAGE_4_AUDIO_SCRIPT -> VAN_CON_NONG_STAGE_4;
                case STAGE_5_STORYBOARD_DOP -> VAN_CON_NONG_STAGE_5;
                case STAGE_6_POST_EDIT_SOUND -> VAN_CON_NONG_STAGE_6;
                case STAGE_7_DIRECTOR_SIGNOFF -> VAN_CON_NONG_STAGE_7;
            };
        }

        String title = safe(room.getTitle(), "Dự án phim mới");
        String premise = safe(room.getPremise(), "Câu chuyện điện ảnh ngắn");
        String duration = safe(room.getTargetDuration(), "60–90 giây");
        String audience = safe(room.getTargetAudience(), "Khán giả đại chúng trẻ");
        String scale = safe(room.getProductionScale(), "Ngân sách tinh gọn, 1–2 bối cảnh");
        String noteBlock = (hostExtraNote != null && !hostExtraNote.isBlank())
                ? "\n> **Đã cập nhật theo chỉ đạo Chủ tọa:** " + hostExtraNote + "\n"
                : "";

        return switch (stage) {
            case STAGE_1_DIRECTOR_VISION -> """
### Tầm nhìn đạo diễn (Director's Vision)
- **Dự án:** %s%s
- **Chủ đề & Linh hồn tác phẩm:** Khai thác trực diện mâu thuẫn cảm xúc từ đề bài *"%s"*, đẩy cao sự đối lập giữa vẻ ngoài thường nhật và xung đột bên trong.
- **Cảm xúc chủ đạo:** Mở đầu căng/tò mò → giữa phim chùng xuống để đào sâu khoảng lặng → kết phim bùng mở bằng một chi tiết thị giác–âm thanh đắt giá.
- **Phong cách tham chiếu:** Điện ảnh hiện đại tối giản, ưu tiên kể chuyện bằng hành động và âm thanh hơn là lời giải thích.

### Định hướng phối hợp (Department Notes)
- **Nhân vật & Tâm lý:** Xây rõ xung đột *Want vs. Need* để mọi hành động đều có động cơ nội tâm, tuyệt đối không gượng ép theo cốt truyện.
- **Bối cảnh & Mỹ thuật:** Dựng bảng màu biến chuyển 3 nhịp (lạnh/trung tính/ấm) và chọn 1 **Hero Prop** gắn chặt với cú chuyển cảm xúc cuối phim.
- **Biên kịch & Thoại:** Giữ đúng khung thời lượng **%s**, tiết chế thoại giải thích (on-the-nose), ưu tiên ẩn ý (subtext).
- **Biên kịch & Âm thanh:** Thiết kế 1 **Sonic Motif** đại diện cho nút thắt câu chuyện và cài sẵn thẻ âm thanh tiền kỳ.
- **Quay phim & Dựng:** Đảm bảo tổng thời lượng khớp **%s** với số cú máy gọn gàng, tạo khoảng trống cho J-Cut/L-Cut mượt.

### Đánh giá sản xuất (Production Feasibility)
- **Thông số chốt:** Thời lượng `%s` | Khán giả `%s` | Quy mô `%s`.
- **Rủi ro chính:** Dàn trải bối cảnh hoặc lạm dụng cảnh quay phức tạp vượt quá quy mô `%s`.
- **Phương án tinh gọn:** Gom câu chuyện vào tối đa 2 không gian liền kề, tận dụng ánh sáng thực (practical lights) và âm thanh gợi không gian ngoài khung hình.

### Quyết định / Bước tiếp theo
1. Khởi chạy **Chặng 2 song song**: tổ *Nhân vật & Tâm lý* và tổ *Bối cảnh & Mỹ thuật* dựng nền tảng.
2. Sau khi chốt Character Bible & Visual Bible, bàn giao tổ *Biên kịch & Thoại* viết phân cảnh.

*(Chế độ Demo Simulator — Kết nối Gemini API hoặc OpenAI/Ollama trong mục Cài đặt AI để sinh kịch bản hoàn toàn từ LLM thật.)*"""
                    .formatted(title, noteBlock, premise, duration, duration, duration, audience, scale, scale);

            case STAGE_2_WORLD_AND_CHARACTER -> "character".equals(agent.getId()) ? """
### Bản sắc lõi (Character Bible — Dự án "%s")%s
- **Nhân vật trung tâm (An):** Người gánh áp lực trực tiếp từ bối cảnh *"%s"*.
  - **Want (Mục tiêu bề mặt):** Kiểm soát tình huống thật nhanh để chứng tỏ mình đủ vững vàng.
  - **Need (Nhu cầu sâu thẳm):** Dám đối diện sự thật cảm xúc và chấp nhận sự kết nối chân thành.
  - **Vết thương quá khứ & Niềm tin sai lệch:** Từng bị đánh giá là yếu đuối khi mở lòng, nên tin rằng *"Càng giữ khoảng cách thì càng an toàn."*

### Tâm lý & Hành vi
- **Cơ chế phòng vệ:** Lý trí hóa, né tránh ánh mắt khi bị chạm đúng nỗi sợ, phản ứng cộc gọn khi áp lực dâng cao.
- **Ngôn ngữ cơ thể đặc trưng:** Siết nhẹ vật cầm trên tay, hít sâu rồi ngắt câu đột ngột trước khi định nói điều thật lòng.

### Giọng nói (Voice Profile)
- Câu ngắn, nhịp nhanh ở đầu phim; về cuối phim giãn nhịp, bỏ bớt từ đệm phòng thủ và nhường chỗ cho khoảng lặng.

### Cung phát triển (Character Arc)
Khép kín phòng vệ (đầu phim) → Biến cố kích hoạt chạm vào Hero Prop (giữa phim) → Chấp nhận buông lớp vỏ cứng rắn (cuối phim).

### Ma trận quan hệ
Mối quan hệ trung tâm bị lệch pha vì hai bên thể hiện sự quan tâm bằng hai "ngôn ngữ" khác nhau — tạo xung đột tự nhiên mà không cần phản diện cực đoan."""
                    .formatted(title, noteBlock, premise)
                    : """
### Khái niệm thị giác (Visual Concept & Mood — "%s")%s
- **Từ khóa chủ đạo:** Chân thực điện ảnh, đối lập ánh sáng–bóng tối, không gian biết nói, tập trung vào kết cấu (texture).
- **Cảm giác bề mặt:** Tương phản giữa bề mặt kim loại/kính lạnh của áp lực hiện tại và chất liệu mộc/vải cũ mang hơi ấm ký ức.

### Hệ thống màu sắc (Color Palette)
- **Hồi 1 (Khởi đầu & Áp lực):** Xanh đá phiến `#1E293B` + Xám lạnh `#94A3B8` — cô lập, căng thẳng.
- **Hồi 2 (Chuyển biến & Nghi vấn):** Than trầm `#27272A` + Điểm nhấn Đỏ gạch `#DC2626` — báo hiệu rạn nứt/lỡ nhịp.
- **Hồi 3 (Chạm cảm xúc & Giải tỏa):** Hổ phách ấm `#D97706` + Kem sáng `#FEF3C7` — mở lòng, hàn gắn.

### Chi tiết bối cảnh & Đạo cụ (Set & Props Breakdown)
- **Không gian chính:** Bố trí theo quy mô `%s`, tối ưu chiều sâu tiền cảnh – trung cảnh – hậu cảnh bằng đồ vật thật.
- **Hero Prop (Đạo cụ biểu tượng):** Một vật dụng đời thường có dấu vết thời gian gắn với đề bài *"%s"*, xuất hiện kín đáo ở đầu phim và trở thành tâm điểm thị giác ở cao trào.
- **Practical Lights:** Đèn bàn/đèn hành lang ánh vàng ấm tạo nguồn sáng có động lực tự nhiên.

### Phục trang & Tạo hình (Costume & Styling)
- Phục trang mang tông màu trung tính hơi sờn tự nhiên (light distressing), không quá bóng bẩy, phản ánh đúng nghề nghiệp và hoàn cảnh kinh tế của nhân vật."""
                    .formatted(title, noteBlock, scale, premise);

            case STAGE_3_SCREENPLAY_DIALOGUE -> """
```screenplay
INT. KHÔNG GIAN ÁP LỰC - ĐÊM

Ánh đèn lạnh phủ xuống căn phòng chật. AN đứng bất động trước
món đồ dang dở, ngón tay siết chặt mép bàn.

Tiếng thông báo vang lên liên tiếp. An liếc nhanh rồi úp mặt
điện thoại xuống.

                    GIỌNG NÓI BÊN NGOÀI (O.S.)
          Còn thức à? Xong việc chưa?

                    AN
          (không quay lại, giọng gọn)
          Gần xong rồi. Đừng chờ, cứ nghỉ trước đi.

Một nhịp im lặng nặng nề trôi qua.

EXT. KHOẢNG KHÔNG CHUYỂN TIẾP - ĐÊM

An bước ra hành lang vắng. Gió lùa làm tấm biển/cánh cửa khẽ
va nhẹ. An dừng bước khi ánh mắt chạm vào Hero Prop đặt ngay
lối đi — vẫn còn dấu vết mới nguyên.

An chậm rãi nhặt lên. Ngón tay chạm vào bề mặt ấm/cũ kỹ của
vật thể. Hơi thở An chùng hẳn xuống.

                    AN
          (khẽ, như nói với chính mình)
          Lúc nào cũng vậy...

An lấy điện thoại ra, mở màn hình và bấm gọi.
```

### Mục tiêu cảnh & Ẩn ý (Scene Objective & Subtext)%s
- **Thời lượng kiểm soát:** Căn chuẩn khung **%s** cho khán giả **%s**.
- **Chuyển dịch giá trị (Value Shift):** Từ *Khép kín/từ chối* sang *Chủ động kết nối*.
- **Ẩn ý (Subtext):** Câu *"Đừng chờ, cứ nghỉ trước đi"* bề mặt là sự gạt đi, nhưng bên dưới là nỗi sợ làm người khác thấy sự chật vật của mình. Hành động nhặt Hero Prop thay cho mọi lời xin lỗi sáo rỗng."""
                    .formatted(noteBlock, duration, audience);

            case STAGE_4_AUDIO_SCRIPT -> """
### Hệ thống Sonic Motif (Mô-típ âm thanh — "%s")%s
- **Motif Áp lực:** Nhịp âm thanh cơ học lặp đều (tiếng quạt/đồng hồ/nhịp gõ) tạo cảm giác thời gian dồn ép.
- **Motif Kết nối:** Một âm thanh đời thường đặc trưng gắn với Hero Prop, xuất hiện mờ ở đầu phim và vang rõ trong trẻo ở cao trào.

### Kịch bản Âm thanh Tiền kỳ (Audio-First Script)
- **Phân đoạn 1 — Mở đầu (00:00 – 35%% thời lượng)**
  - `[AMB]` Tiếng không gian kín hơi nặng, tiếng nền đô thị xa xăm.
  - `[SFX]` Tiếng vật dụng/thông báo dồn dập, nhấn mạnh sự bức bối.
  - `[VO / THOẠI - An | Nhịp nhanh, hơi khô, ngắt gọn]:` "Gần xong rồi / đừng chờ // cứ nghỉ trước đi."
  - `[SILENCE - 1 giây]` *(Khoảng lặng tạo cảm giác hụt hẫng giữa hai nhân vật).*

- **Phân đoạn 2 — Chuyển không gian (35%% – 70%% thời lượng)**
  - `[AMB]` Gió nhẹ ngoài hành lang/đường vắng, độ vang mở rộng hơn.
  - `[SFX]` Tiếng bước chân chậm dần rồi khựng lại đúng nhịp phát hiện Hero Prop.

- **Phân đoạn 3 — Cao trào & Lắng đọng (70%% – 100%% thời lượng)**
  - `[SFX]` *(SONIC MOTIF)* Âm thanh chạm vào Hero Prop thật gần, giàu chi tiết.
  - `[SILENCE - 2 giây]` *(Rút sạch tạp âm để cảm xúc vỡ ra tự nhiên).*
  - `[MUSIC]` Piano mộc mạc kết hợp dây (strings) ấm áp vào nhẹ ở nốt treo, kéo dài sang phần chữ kết phim.

*(Ghi chú ranh giới: Chỉ thiết kế kịch bản âm học tiền kỳ & Sonic Motifs; kỹ thuật EQ, Ducking, Mix bàn giao tổ Dựng phim & Âm thanh.)*"""
                    .formatted(title, noteBlock);

            case STAGE_5_STORYBOARD_DOP -> buildScaledShotList(title, duration, noteBlock);

            case STAGE_6_POST_EDIT_SOUND -> """
### Phương án Dựng phim & Thiết kế Âm thanh Hậu kỳ — "%s"%s

#### Phân đoạn 1: Không gian Áp lực (Shot 1 – Shot 3)
- **Mục tiêu nhịp điệu (Pacing & Rhythm):** Cắt gọn, dứt khoát, giữ nhịp hơi gấp để khán giả cảm nhận áp lực.
- **Chiến lược cắt dựng (Editing Notes):** Dùng Hard Cut giữa Shot 1 và Shot 2 đúng điểm thoại; dùng **J-Cut** kéo tiếng gió/hành lang của Shot 4 vào sớm 1.5 giây ở cuối Shot 3.
- **Thiết kế âm thanh đa lớp (Audio Layers):**
  - *Dialogue/VO:* Giữ thoại khô, cắt nhẹ tần số trầm dưới `100Hz` để thoại sắc và tạo cảm giác lạnh.
  - *Ambience & Foley:* Nhấn tiếng động hiện trường ở cự ly gần (close-mic) kết hợp room tone hơi căng.
  - *SFX & Music:* Không dùng nhạc nền ở hồi 1 để tương phản mạnh với hồi 3.

#### Phân đoạn 2: Chuyển tiếp & Phát hiện (Shot 4 – Shot 5)
- **Mục tiêu nhịp điệu (Pacing & Rhythm):** Giãn nhịp dần, cho mỗi cú máy thở trọn vẹn.
- **Chiến lược cắt dựng (Editing Notes):** Cắt **Cut on Action** ngay khoảnh khắc An dừng bước và quay vai hướng về Hero Prop.
- **Thiết kế âm thanh đa lớp (Audio Layers):**
  - *Dialogue/VO:* Không thoại.
  - *Ambience & Foley:* Tiếng bước chân giãn nhịp; dùng **Stereo Panning** nhẹ theo hướng di chuyển trái → phải.
  - *SFX & Music:* Giảm dần tiếng ồn nền đô thị qua Low-pass filter nhẹ.

#### Phân đoạn 3: Cao trào & Kết (Shot 6 – Shot 7)
- **Mục tiêu nhịp điệu (Pacing & Rhythm):** Chậm, sâu, đọng cảm xúc.
- **Chiến lược cắt dựng (Editing Notes):** Dùng **L-Cut** ở cuối Shot 7 — cắt đen màn hình nhưng giữ âm thanh kết nối ngân thêm 1.5 giây cùng tiêu đề phim.
- **Thiết kế âm thanh đa lớp (Audio Layers):**
  - *Dialogue/VO:* Thoại khẽ được đẩy ấm vùng `200Hz–500Hz`.
  - *Ambience & Foley:* Áp dụng **Ducking** giảm `-12dB` toàn bộ tạp âm nền trong 2 giây ngay khi nhân vật chạm vào Hero Prop.
  - *SFX & Music:* Nhạc Piano + Strings vào êm ở giây chuyển cảm xúc, dừng ở hợp âm mở."""
                    .formatted(title, noteBlock);

            case STAGE_7_DIRECTOR_SIGNOFF -> """
### TỔNG DUYỆT ĐẠO DIỄN & SẢN XUẤT (FINAL SIGN-OFF) — "%s"%s
- **Đánh giá nhất quán 7 bộ phận:**
  1. **Tâm lý & Mỹ thuật:** Khớp chặt giữa vòng cung mở lòng của nhân vật và chuyển dịch bảng màu từ `#1E293B` (lạnh) sang `#D97706` (ấm).
  2. **Kịch bản Thoại & Kịch bản Âm thanh:** Lời thoại tối giản, nhường không gian cho Sonic Motif và khoảng lặng `[SILENCE - 2 giây]`.
  3. **Quay phim & Dựng phim:** 7 cú máy khớp khung thời lượng **%s**, bố trí J-Cut/L-Cut và Continuity rõ ràng.
- **Khả thi sản xuất:** Phù hợp quy mô **%s**, không phát sinh đại cảnh hay kỹ xảo phức tạp.
- **Quyết định cuối cùng:** **PHÊ DUYỆT HỒ SƠ TIỀN KỲ — SẴN SÀNG BẤM MÁY (GREENLIT).**"""
                    .formatted(title, noteBlock, duration, scale);
        };
    }

    public String simulateDirectReply(MeetingRoom room, AgentRole agent, String userQuestion) {
        String title = safe(room.getTitle(), "Dự án phim");
        return switch (agent.getId()) {
            case "director" -> """
### Phản hồi Đạo diễn & Sản xuất (`%s`)
- **Tiếp nhận ý kiến Chủ tọa:** *"%s"*
- **Quyết định điều phối:** Đề xuất này giữ vững linh hồn cảm xúc của **%s** và vẫn đảm bảo tính khả thi trong quy mô `%s`.
- **Chỉ dẫn phân công:**
  - Nếu điều chỉnh liên quan nhịp thoại/nút thắt → chuyển `@thoai` cập nhật phân cảnh.
  - Nếu ảnh hưởng đạo cụ/màu sắc → chuyển `@mythuat` rà lại bảng màu và Hero Props.
  - Sau khi các tổ cập nhật, tôi sẽ tổng duyệt lại để chốt bản bấm máy.

*(Chế độ Demo Simulator — Kết nối Gemini/OpenAI API trong Cài đặt AI để AI phân tích sâu trực tiếp câu hỏi của bạn.)*"""
                    .formatted(agent.getName(), userQuestion, title, safe(room.getProductionScale(), "tinh gọn"));

            case "character" -> """
### Kiểm toán & Tư vấn Tâm lý (`%s`)
- **Phân tích theo yêu cầu:** *"%s"*
- **Góc nhìn tâm lý nhân vật:**
  - Kiểm tra **Want vs. Need**: Mọi phản ứng của nhân vật trong **%s** cần bắt nguồn từ cơ chế phòng vệ thực sự thay vì "bị ép làm theo kịch bản".
  - **Đề xuất chỉnh tinh tế:** Thêm một hành vi vô thức nhỏ (ngập ngừng 1 nhịp, tránh ánh mắt hoặc nắm chặt vật cầm tay) trước câu thoại then chốt để khán giả *cảm thấy* xung đột nội tâm mà không cần nhân vật giải thích.
- **Ranh giới vai trò:** Tôi chỉ chốt động cơ tâm lý & giọng điệu; phần viết lại câu thoại chi tiết xin bàn giao tổ **Biên kịch & Thoại**."""
                    .formatted(agent.getName(), userQuestion, title);

            case "art" -> """
### Đề xuất Mỹ thuật & Bối cảnh (`%s`)
- **Theo yêu cầu Chủ tọa:** *"%s"*
- **Điều chỉnh Visual Bible cho "%s":**
  - Tăng tương phản nhiệt độ màu giữa mảng lạnh `#1E293B` (áp lực) và điểm nhấn ấm `#E67E22` (kết nối cảm xúc).
  - Tập trung làm rõ chất liệu bề mặt (texture) của **Hero Prop** để khán giả nhận diện chỉ trong 2 giây.
- **Ranh giới vai trò:** Tôi chốt không gian, màu sắc, đạo cụ và phục trang; phần chọn cỡ cảnh & góc máy quay Hero Prop xin chuyển tổ **Storyboard & Quay phim**."""
                    .formatted(agent.getName(), userQuestion, title);

            case "screenwriter" -> """
### Biên tập Kịch bản & Thoại (`%s`)
- **Yêu cầu chỉnh sửa:** *"%s"*
- **Đề xuất nâng cấp Subtext cho "%s":**
  - Cắt gọn những từ mang tính giải thích cảm xúc trực tiếp (on-the-nose), giữ câu thoại ngắn gọn, lệch nhịp nhẹ để tăng hàm ý.
  - Thay mô tả nội tâm bằng một hành động quay được (Show, don't tell) gắn với đạo cụ hiện trường.
- **Ranh giới vai trò:** Tôi giữ định dạng kịch bản thuần hành động & thoại, không chèn chỉ dẫn góc máy hay mix âm thanh hậu kỳ."""
                    .formatted(agent.getName(), userQuestion, title);

            case "audio_script" -> """
### Thiết kế Kịch bản Âm học Tiền kỳ (`%s`)
- **Yêu cầu từ Chủ tọa:** *"%s"*
- **Bổ sung âm thanh kể chuyện cho "%s":**
  - `[AMB]` Giảm lớp tạp âm nền trước điểm chuyển cảm xúc để tai người nghe nhạy hơn với chi tiết đắt giá.
  - `[SFX]` Nhấn mạnh lại **Sonic Motif** như dấu hiệu báo trước (foreshadowing).
  - `[SILENCE - 1.5 giây]` Đặt khoảng lặng chủ đích ngay trước câu thoại/hành động bước ngoặt.
- **Ranh giới vai trò:** Chỉ thiết kế kịch bản âm học & Voice Direction; phần EQ, Ducking, Stereo Panning xin chuyển tổ **Dựng phim & Âm thanh (Hậu kỳ)**."""
                    .formatted(agent.getName(), userQuestion, title);

            case "cinematographer" -> """
### Tư vấn Storyboard & Quay phim (`%s`)
- **Yêu cầu Chủ tọa:** *"%s"*
- **Phương án hình ảnh hóa cho "%s":**
  - Giữ nhịp chuyển từ góc rộng cô lập (`35mm WS`) sang đặc tả cảm xúc (`50mm–85mm CU/ECU`) ở cao trào.
  - Sử dụng **Motivated Lighting** từ nguồn sáng thực trong bối cảnh để giữ độ chân thực và tối ưu thời gian set đèn.
  - Đảm bảo **Continuity** hướng nhìn (eyeline) và quay dư 2 giây đầu/cuối mỗi cú máy cho tổ Dựng phim."""
                    .formatted(agent.getName(), userQuestion, title);

            default -> """
### Rà soát Dựng phim & Âm thanh Hậu kỳ (`%s`)
- **Yêu cầu Chủ tọa:** *"%s"*
- **Phân tích Pacing & Mix cho "%s":**
  - **Cảnh báo dựng:** Kiểm tra kỹ các điểm nối giữa cảnh áp lực và cảnh lắng đọng — nên dùng **J-Cut** (kéo âm thanh bối cảnh mới vào trước 1.5–2s) để chuyển không gian mượt không bị hẫng.
  - **Mix đa lớp:** Ưu tiên khoảng tần số giọng nói (`300Hz–3kHz`), áp dụng **Ducking** nhẹ tiếng nền ở điểm nhấn cảm xúc và giữ **L-Cut** âm thanh ở giây kết để dư âm lắng lâu hơn."""
                    .formatted(agent.getName(), userQuestion, title);
        };
    }

    public String simulateRoundtableTurn(MeetingRoom room, AgentRole agent, boolean isClosingLock, String liveInterjection) {
        String title = safe(room.getTitle(), "Dự án phim");
        String premise = safe(room.getPremise(), "ý tưởng phim ngắn");
        String duration = safe(room.getTargetDuration(), "60 giây");
        String interjectNote = (liveInterjection != null && !liveInterjection.isBlank())
                ? "\n> 🎤 **Tiếp thu ngay chỉ đạo xen ngang từ Chủ tọa:** *\"" + liveInterjection.trim() + "\"* — tôi sẽ điều chỉnh ngay theo hướng này.\n"
                : "";

        if (isClosingLock) {
            return """
**Chốt Bàn Tròn (Creative Lock — Đạo diễn tổng hợp):**%s
Cả 6 tổ đã khớp hoàn toàn về linh hồn cảm xúc cho **"%s"**:
- **Tâm lý (`@nhanvat`):** Đi từ phòng vệ/khép kín sang buông bỏ qua một chi tiết đời thường chân thực, không kể lể.
- **Thị giác (`@mythuat` + `@quayphim`):** Tương phản nóng–lạnh rõ rệt, tập trung vào **1 Hero Prop** biểu tượng, giữ gọn trong khung **%s**.
- **Kịch bản & Âm học (`@thoai` + `@amthanh_kb` + `@dungphim`):** Tối giản lời thoại, cài **Sonic Motif** dẫn chuyện và khoảng lặng `[SILENCE]` trước cao trào, chuyển cảnh bằng **J-Cut / L-Cut**.

→ **Quyết định:** Khóa Creative Lock, toàn đoàn chuyển ngay sang **Hồi 2** triển khai hồ sơ sản xuất chi tiết!"""
                    .formatted(interjectNote, title, duration);
        }

        return switch (agent.getId()) {
            case "director" -> """
Chào cả đoàn! Chủ đề hôm nay là **"%s"** (*%s*).%s
Để không phải làm phiền Chủ tọa, tôi chốt tạm khung thực chiến gọn sắc: thời lượng **%s**, tối đa 2 bối cảnh gần nhau, kể bằng cảm xúc thật thay vì dàn trải.
Mời `@nhanvat` và `@mythuat` lên tiếng trước: nút thắt tâm lý nào khiến khán giả thấy chính mình, và vật thể nào đủ sức làm **Hero Prop**?"""
                    .formatted(title, premise, interjectNote, duration);

            case "character" -> """
Đồng ý với hướng tối giản của `@daodien`!%s
Để câu chuyện **"%s"** chạm sâu mà không sáo rỗng, nhân vật chính không được hành động vô tâm — sự gắt gỏng/khép kín ở đầu phim phải xuất phát từ **nỗi sợ bị coi là yếu đuối** (Want: tự gồng gánh ↔ Need: được sẻ chia).
`@thoai` lưu ý: đừng cho nhân vật nói thẳng cảm xúc, hãy để họ né tránh bằng các câu cụt ngắn ở Hồi 1 rồi khựng lại ở Hồi 3 nhé!"""
                    .formatted(interjectNote, title);

            case "art" -> """
Tiếp ý `@nhanvat` rất đắt!%s
Về thế giới thị giác, tôi đề xuất **Color Script đối lập 2 thái cực**: Hồi 1 phủ ánh sáng lạnh cô lập (`#2C3E50` / `#D6EAF8`), Hồi 3 mở dần sang vàng hổ phách ấm (`#E67E22`) ngay khoảnh khắc lộ **Hero Prop**.
`@quayphim` nhớ dành 1 cú cận đặc tả (CU/ECU) vào kết cấu bề mặt (texture) của Hero Prop để khán giả nhận ra ngay không cần lời thoại giải thích!"""
                    .formatted(interjectNote);

            case "screenwriter" -> """
Đã nắm chặt tâm lý của `@nhanvat` và Hero Prop của `@mythuat`!%s
Tôi sẽ cắt gọn xuống tối đa **3–4 câu thoại giàu ẩn ý (subtext)**, giữ cú twist cảm xúc tới tận 1/3 cuối phim để tạo **Value Shift** mạnh nhất.
`@amthanh_kb` phối hợp với tôi nhé: tôi sẽ để trống 1–2 nhịp im lặng giữa thoại để bên bạn cài manh mối âm thanh ẩn ngay trong bối cảnh!"""
                    .formatted(interjectNote);

            case "audio_script" -> """
Tuyệt vời `@thoai`, đúng đất dụng võ kể chuyện bằng tai!%s
Tôi sẽ thiết kế **2 Sonic Motifs đối lập**: một âm thanh cơ học dồn ép ở Hồi 1 và một âm thanh đời thường quen thuộc báo hiệu sự hiện diện âm thầm xuyên suốt phim, cộng thêm khoảng `[SILENCE - 2 giây]` ngay trước cao trào.
Tôi giữ đúng ranh giới tiền kỳ trên kịch bản; phần EQ, Ducking và Panning xin bàn giao đẹp sang `@dungphim`."""
                    .formatted(interjectNote);

            case "cinematographer" -> """
Nghe hướng màu của `@mythuat` và nhịp âm của `@amthanh_kb` là thấy ngay đường máy!%s
Tôi sẽ chia khung **%s** thành 7–8 cú máy gọn gàng: mở bằng **ECU/MS góc tĩnh áp lực** (`85mm/50mm`), chuyển sang **WS cô lập** (`35mm`) ở giữa, và kết bằng **Low-angle nhẹ + Backlight ấm** tôn Hero Prop.
Tôi sẽ giữ hướng di chuyển trái → phải xuyên suốt để đảm bảo **Continuity** cho `@dungphim`."""
                    .formatted(interjectNote, duration);

            default -> """
Rất đồng thuận với `@quayphim` và `@amthanh_kb`!%s
Để nhịp phim thở mượt trong **%s**, tôi đề xuất `@quayphim` quay dư **2 giây tail** cuối Hồi 1 để tôi cắt **J-Cut** kéo tiếng không gian mới sang trước hình; đoạn cao trào tôi sẽ **Ducking** rút sạch tạp âm nền trong 2 giây rồi thả **L-Cut** âm thanh ngân qua màn hình đen kết phim.
Mời `@daodien` chốt Creative Lock để cả đoàn triển khai hồ sơ!"""
                    .formatted(interjectNote, duration);
        };
    }

    public String simulateCounterpartCritique(MeetingRoom room, AgentRole critic, AgentRole author, PipelineStage stage) {
        String title = safe(room.getTitle(), "Dự án phim");
        return switch (critic.getId()) {
            case "character" -> """
### ⚔ Phản biện đối trọng — Kiểm toán Tâm lý cho `%s`
- **Điểm đạt:** Nhịp đối đáp ở bản nháp v1 của **%s** gọn gàng, không giải thích lộ liễu cảm xúc.
- **Điểm cần chỉnh để tránh gượng ép (plot-driven):**
  1. Trước câu thoại phòng vệ ở Hồi 1, nhân vật cần **1 hành vi vô thức nhỏ** (ngừng gõ 1 nhịp / siết chặt mép bàn / né ánh mắt) để khán giả cảm nhận áp lực nội tâm chứ không hiểu lầm là vô tình.
  2. Khoảnh khắc chuyển cảm xúc khi thấy **Hero Prop** cần có khoảng trễ nửa nhịp (hoài nghi → nhận ra → buông phòng vệ) thay vì thay đổi quá nhanh.
- **Đề xuất bàn giao cho %s:** Giữ nguyên cấu trúc 3 cảnh, tinh chỉnh 2 chi tiết Action và làm sắc nét khoảng im lặng giữa 2 lời thoại."""
                    .formatted(title, author.getName(), author.getName());

            case "editor" -> """
### ⚔ Phản biện đối trọng — Rà soát Dựng phim & Continuity cho `%s`
- **Đánh giá bảng Shot List v1 của %s:** Đường dây cỡ cảnh chuyển từ rộng/căng sang cận/ấm có chủ đích rõ ràng.
- **Cảnh báo rủi ro khó dựng (Editing Traps):**
  1. Chuyển từ không gian áp lực sang không gian chuyển tiếp đang thiếu **điểm mồi J-Cut (1.5s–2s)** ở cuối Shot 3; cần quay dư tail 2 giây tĩnh để kéo tiếng nền sang mượt.
  2. Giữa Shot 5 và Shot 6 cần 1 cú **Cutaway / Insert tay chạm vào Hero Prop** để tránh lỗi nhảy trục (jump cut) khi ghép cận mặt.
- **Đề xuất bàn giao cho %s:** Cập nhật ghi chú quay dư head/tail + thêm điểm nối hành động (Cut on Action) ngay trong bảng Shot List v2."""
                    .formatted(title, author.getName(), author.getName());

            case "art" -> """
### ⚔ Phản biện đối trọng — Soi tính nhất quán Mỹ thuật & Hero Prop cho `%s`
- **Kiểm tra đối chiếu Visual Bible trên Shot List v1:**
  1. Ở các cú máy đầu (Hồi 1), cần nhấn mạnh **Practical Light lạnh (`#2C3E50` / `#D6EAF8`)** tách biệt rõ với ánh **vàng hổ phách (`#E67E22`)** ở Hồi 3 để Color Script chuyển nhiệt rõ rệt.
  2. **Hero Prop** cần xuất hiện rõ chất liệu bề mặt (texture) ở ít nhất 1 cú cận đặc tả (CU/ECU) để khán giả nhận diện ngay không cần giải thích.
- **Ranh giới vai trò:** Tôi chỉ chốt yếu tố màu sắc/đạo cụ/chất liệu; việc chọn ống kính và góc máy giao toàn quyền cho **%s** cập nhật ở v2."""
                    .formatted(title, author.getName());

            case "director" -> """
### ⚖ Đạo diễn phân xử & Chốt đầu việc chỉnh sửa bản v2 (`%s`)
- **Tổng hợp phản biện từ tổ đối trọng:** Các góp ý đều bảo vệ đúng linh hồn cảm xúc và khả thi trong quy mô `%s`.
- **Quyết định bắt buộc cập nhật vào bản v2 của %s:**
  1. Giữ nguyên tổng thời lượng mục tiêu **`%s`**, không kéo dài thêm cảnh mới.
  2. Tích hợp trọn vẹn các chi tiết hành vi vi mô / điểm nối Continuity mà tổ đối trọng vừa chỉ ra.
  3. Giữ đúng ranh giới vai trò: không lấn sân sang đầu việc của tổ khác."""
                    .formatted(title, safe(room.getProductionScale(), "tinh gọn"), author.getName(), safe(room.getTargetDuration(), "60 giây"));

            default -> """
### ⚔ Phản biện đối trọng từ %s cho chặng %s
- Đã rà soát bản nháp v1 của **%s** trên dự án **%s**: đề xuất tăng độ khớp giữa nhịp cảm xúc, tính khả thi sản xuất và ranh giới bàn giao với các tổ kế tiếp để bản v2 sắc nét hơn."""
                    .formatted(critic.getName(), stage.getLabel(), author.getName(), title);
        };
    }

    public String simulateRevisionV2(MeetingRoom room, AgentRole author, PipelineStage stage) {
        String base = simulateStage(room, author, stage, "Đã tiếp thu đầy đủ phản biện đối trọng & phán quyết của Đạo diễn (Bản v2)");
        String refinementNote = switch (stage) {
            case STAGE_3_SCREENPLAY_DIALOGUE -> """

### ✨ Điểm nâng cấp ở Bản v2 (Sau Kiểm toán Tâm lý & Đạo diễn phân xử)
- Đã bổ sung **hành vi phòng vệ vô thức** (ngừng nhịp tay, siết nhẹ vật cầm) trước câu thoại gắt ở Hồi 1 để làm rõ áp lực tự ti thay vì sự vô tâm.
- Đã giãn nhịp chuyển cảm xúc ở Hồi 3 thành 3 nấc rõ ràng: *khựng lại hoài nghi → chạm Hero Prop → buông lớp vỏ và chủ động gọi lại*.""";
            case STAGE_5_STORYBOARD_DOP -> """

### ✨ Điểm nâng cấp ở Bản v2 (Sau Rà soát Dựng phim & Mỹ thuật)
- Đã đồng bộ chính xác **Color Script nóng–lạnh** (`#2C3E50` → `#E67E22`) và bổ sung góc đặc tả **texture Hero Prop** ở cao trào.
- Đã thêm chỉ dẫn **quay dư head/tail 2 giây** cho điểm nối **J-Cut / L-Cut** và đảm bảo **Cut on Action** mượt giữa các cú máy liền kề cho tổ Dựng phim.""";
            default -> """

### ✨ Điểm nâng cấp ở Bản v2 (Sau phiên phản biện đối trọng)
- Đã tiếp thu toàn bộ góp ý phản biện và phán quyết của Đạo diễn, khóa chặt tính nhất quán với hồ sơ các chặng trước.""";
        };
        return base + refinementNote;
    }

    private String buildScaledShotList(String title, String duration, String noteBlock) {
        int targetSec = parseSeconds(duration, 60);
        int[] weights = {10, 20, 10, 17, 13, 17, 13}; // sums to 100
        int[] secs = new int[weights.length];
        int allocated = 0;
        for (int i = 0; i < weights.length - 1; i++) {
            secs[i] = Math.max(2, Math.round(targetSec * weights[i] / 100.0f));
            allocated += secs[i];
        }
        secs[weights.length - 1] = Math.max(2, targetSec - allocated);

        return """
### Bảng Shot List & Storyboard — "%s" (%s — Tổng %ds)%s

| Shot # | Cỡ cảnh & Góc máy | Chuyển động & Ống kính | Mô tả khung hình & Blocking | Ánh sáng & Tâm trạng | Thời lượng (s) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | ECU (Đặc tả) / High-angle | Static / 85mm | Bàn tay An siết nhẹ vật dụng; tiền cảnh mờ là chi tiết báo áp lực công việc. | Ánh sáng lạnh sắc nét, bóng đổ sâu. Bức bối. | %ds |
| 2 | MS (Trung cảnh) / Eye-level | Slow Push-in / 50mm | An đứng quay lưng một phần, đáp gọn câu thoại mà không ngoái nhìn. | Key light lạnh lệch 45°, tương phản cao. Xa cách. | %ds |
| 3 | CU (Cận cảnh) / Eye-level | Static / 50mm | An úp điện thoại xuống bàn; mặt bàn phản chiếu ánh đèn mờ (giữ dư tail 2s cho J-Cut). | Low-key tối giản. Nặng nề, đóng khung. | %ds |
| 4 | WS (Toàn cảnh) / Eye-level | Tracking nhẹ / 35mm | Không gian chuyển tiếp rộng và vắng; An bước nhỏ bé từ trái sang phải. | Practical light vàng nhạt phía xa. Lẻ loi. | %ds |
| 5 | MS-OTS (Qua vai) / Eye-level | Handheld êm / 50mm | An khựng lại khi mắt chạm vào Hero Prop đặt đúng đường dẫn ánh nhìn. | Rim light nhẹ tách vai khỏi nền tối. Tò mò, chùng lại. | %ds |
| 6 | CU (Cận cảnh) / Low-angle nhẹ | Slow Tilt-up / 50mm | Tay An nâng Hero Prop nổi rõ chất liệu; máy nghiêng nhẹ lên gương mặt chuyển cảm xúc. | Ánh hổ phách ấm hắt lên khuôn mặt. Vỡ òa lặng lẽ. | %ds |
| 7 | Insert → CU / Eye-level | Static / 85mm | Cận thao tác bấm gọi điện thoại, cắt sang mắt An dịu lại và mỉm cười nhẹ. | Ánh ấm đều, độ tương phản dịu. Hàn gắn. | %ds |

### Ghi chú Continuity & Blocking
- Giữ trục 180° nhất quán toàn phim; hướng chuyển động từ trái → phải biểu trưng tiến trình mở lòng của nhân vật."""
                .formatted(title, duration, targetSec, noteBlock,
                        secs[0], secs[1], secs[2], secs[3], secs[4], secs[5], secs[6]);
    }

    private static int parseSeconds(String duration, int fallback) {
        if (duration == null || duration.isBlank()) return fallback;
        String lower = duration.toLowerCase();
        var m = java.util.regex.Pattern.compile("(\\d+)").matcher(lower);
        if (!m.find()) return fallback;
        int val = Integer.parseInt(m.group(1));
        if (lower.contains("phút") || lower.contains("min")) {
            return Math.min(300, Math.max(30, val * 60));
        }
        return Math.min(300, Math.max(15, val));
    }

    private static boolean isVanConNongRoom(MeetingRoom room) {
        String combined = (safe(room.getTitle(), "") + " " + safe(room.getPremise(), "")).toLowerCase();
        return combined.contains("vẫn còn nóng") || combined.contains("van con nong");
    }

    private static String safe(String val, String fallback) {
        return (val == null || val.isBlank()) ? fallback : val.trim();
    }
}
