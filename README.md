# Đề Tài 11: Client - Server UDP Truyền Phân Số, Mã Hóa DES (`phanso.dat`), Lưu CSDL & Lọc Mẫu Số Nguyên Tố

Đồ án môn **Lập trình mạng** | Học viện Công nghệ Bưu chính Viễn thông Cơ sở tại TP.HCM | Lớp **D24TXCNPM01-N** | Giảng viên hướng dẫn: **Tống Thanh Văn** | **Nhóm 11**.

## 1. Thành viên Nhóm 11 (5 thành viên)

| STT | Họ và tên - MSSV | Nhiệm vụ chính | Tỷ lệ |
|---|---|---|---|
| 1 | Nguyễn Anh Dũng - N24DTCN107 (Nhóm trưởng) | Thiết kế kiến trúc hệ thống, lập trình toàn bộ mã nguồn Java (Client-Server UDP, mã hóa DES phanso.dat, kết nối JDBC) và điều phối demo | 40% |
| 2 | Nguyễn Gia Huy - N24DTCN110 | Phân tích yêu cầu đề tài, nghiên cứu cơ sở lý thuyết giao thức UDP (DatagramSocket), kiểm thử bắt tay kết nối và viết Chương 1, Mục 2.1 | 15% |
| 3 | Võ Thanh Nguyên - N24DTCN118 | Nghiên cứu cơ sở lý thuyết mã hóa khối DES (ECB/CBC, khóa 64-bit), xây dựng kịch bản kiểm thử đúng/sai khóa và viết Mục 2.2 | 15% |
| 4 | Đỗ Tiến Phúc - N24DTCN067 | Thiết kế lược đồ bảng CSDL (request_batches, fractions), đối chiếu dữ liệu mẫu số nguyên tố trên SQL và viết Mục 2.3 | 15% |
| 5 | Phan Lê Duy Thịnh - N24DTCN083 | Xây dựng sơ đồ mạng thực nghiệm, chạy kiểm thử kịch bản LAN, tổng hợp Chương 3 - Chương 4 và thiết kế slide thuyết trình | 15% |
| **TỔNG** | **Tất cả 5 thành viên đều tham gia thuyết trình và vấn đáp** | **Hoàn thiện mã nguồn, CSDL, báo cáo và demo** | **100%** |

## 2. Yêu cầu môi trường và cấu trúc dự án

- **JDK:** Java 21+ (OpenJDK 21 / 25 LTS, biên dịch `--release 21`)
- **Thư viện JDBC đi kèm (`lib/`):** `sqlite-jdbc-3.47.1.0.jar`, `mysql-connector-j-9.1.0.jar`, `slf4j-api-2.0.16.jar`, `slf4j-nop-2.0.16.jar`
- **Cơ sở dữ liệu mặc định:** SQLite (`data/phanso.db`), hỗ trợ chuyển đổi sang MySQL (`localhost:3306/ltm_detai11`)

```text
FinalProject/
├── src/ptit/ltm/detai11/
│   ├── core/            # PhanSo.java, UdpProtocol.java, DesCrypto.java
│   ├── db/              # DatabaseManager.java (SQLite & MySQL JDBC + SQL export)
│   ├── server/          # UdpFractionServer.java, WebMonitorServer.java, ServerFrame.java
│   ├── client/          # UdpFractionClient.java, ClientFrame.java
│   └── DemoCaptureRunner.java
├── test/ptit/ltm/detai11/
│   └── DeTai11TestSuite.java
├── database/            # phanso_sqlite.sql, phanso_mysql.sql
├── data/                # phanso.db (CSDL thực nghiệm 3 lô)
├── docs/
│   ├── BaoCao_Nhom11_DeTai11.docx
│   ├── BaoCao_Nhom11_DeTai11.pdf
│   ├── KICH_BAN_DEMO_VA_DIEM_CONG.md
│   └── diagrams/        # network_topology_3_1.png, des_udp_flow.png, swing_*.png
├── slides/
│   ├── index.html       # Bộ slide HTML5 12 trang (phục vụ qua /slides)
│   ├── ThuyetTrinh_Nhom11_DeTai11.pptx
│   └── assets/          # Ảnh nhúng cho HTML5 deck
├── build-and-test.ps1   # Biên dịch và chạy toàn bộ kiểm thử tự động
├── rebuild-and-run.bat  # Biên dịch lại nhanh src/ (bỏ qua test cũ) và chạy Server + Client
├── run-server.bat       # Khởi chạy ServerFrame (UDP :9888 + WebMonitor :8091)
├── run-client.bat       # Khởi chạy ClientFrame
├── run-demo-both.bat    # Khởi chạy đồng thời ServerFrame và ClientFrame
├── GLOSSARY.md
└── phanso.dat           # Tệp nhị phân bản mã DES (178 byte)
```

## 3. Hướng dẫn biên dịch, kiểm thử và chạy ứng dụng

### Bước 1: Biên dịch và chạy bộ kiểm thử tự động
```powershell
powershell -ExecutionPolicy Bypass -File .\build-and-test.ps1
```
Kết quả chuẩn xác nhận **6/6 Seams** (5 lõi + 1 MySQL live tự động bỏ qua khi chạy SQLite độc lập): `PhanSo & UdpProtocol`, `DesCrypto ECB/CBC`, `DatabaseManager SQLite & SQL Export`, `Real Localhost UDP End-to-End` (kèm kiểm thử biên `T1-T6`), `WebMonitorServer HTTP & Path Traversal Guard`, và `Live MySQL 9.7 UDP Roundtrip`.

### Bước 2: Chạy ứng dụng giao diện Swing
- Chạy song song cả Server và Client trên một máy:
  ```bat
  run-demo-both.bat
  ```
- Khi cần sửa code nóng lúc bảo vệ (biên dịch lại nhanh `src/` và mở ngay Server + Client mà không chạy test cũ):
  ```bat
  rebuild-and-run.bat
  ```
- Hoặc chạy riêng từng phía trên các máy khác nhau trong mạng LAN:
  - Máy chủ: `run-server.bat` (mở cổng UDP `9888` và Web Monitor `http://127.0.0.1:8091/`)
  - Máy khách: `run-client.bat` (nhập IP của Server và cổng `9888`, nhấn **Kiểm tra & Kết nối**)

### Bước 3: Chạy Web Monitor và xem Slide trình chiếu qua HTTP
Khi `ServerFrame` chạy, trình duyệt có thể mở trực tiếp:
- Dashboard giám sát thời gian thực: `http://127.0.0.1:8091/`
- Bộ slide thuyết trình HTML5: `http://127.0.0.1:8091/slides/`

Hoặc khởi chạy riêng Web Monitor ở chế độ headless:
```powershell
java --enable-native-access=ALL-UNNAMED -cp "out;lib/*" ptit.ltm.detai11.server.WebMonitorServer --headless-monitor --port 8091
```

## 4. Checklist nộp bài Google Classroom (`cu4r5fp5`)

- [x] Mã nguồn Java đầy đủ, biên dịch sạch với `--release 21` qua `build-and-test.ps1` (6/6 Seams: 5 lõi + 1 MySQL live tự động bỏ qua khi chạy SQLite độc lập)
- [x] Tệp CSDL thực tế `data/phanso.db` và 2 kịch bản SQL: `database/phanso_sqlite.sql`, `database/phanso_mysql.sql`
- [x] Tệp bản mã mẫu `phanso.dat` (header `PS11`, verified 178 byte)
- [x] Báo cáo hoàn chỉnh: `docs/BaoCao_Nhom11_DeTai11.docx` và `docs/BaoCao_Nhom11_DeTai11.pdf`
- [x] Bộ slide thuyết trình 12 trang (đủ 5 thành viên, bảng 100%): `slides/ThuyetTrinh_Nhom11_DeTai11.pptx` và `slides/index.html`
- [x] Sơ đồ thực nghiệm & ảnh chụp thực tế: `docs/diagrams/network_topology_3_1.png`, `des_udp_flow.png`, `swing_server_real.png`, `swing_client_real.png`, `swing_wrong_key_real.png`
- [x] Kịch bản demo video & hướng dẫn Điểm Cộng NAT Port: `docs/KICH_BAN_DEMO_VA_DIEM_CONG.md`
- [ ] Video quay màn hình demo 3 đến 5 phút (thực hiện theo kịch bản trong `docs/KICH_BAN_DEMO_VA_DIEM_CONG.md`)
- [x] Đã điền đầy đủ MSSV cho cả 5 thành viên và đồng bộ trang bìa chuẩn PTIT (GVHD: Tống Thanh Văn)
