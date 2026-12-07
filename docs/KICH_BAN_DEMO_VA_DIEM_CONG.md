# Kịch Bản Demo Video (3 đến 5 Phút), Hướng Dẫn Điểm Cộng NAT Port & Bộ 12 Câu Hỏi Vấn Đáp

Tài liệu hướng dẫn trình diễn trực tiếp, quay video nghiệm thu và chuẩn bị vấn đáp cho **Nhóm 11 - Đề tài 11** (Lớp `D24TXCNPM01-N`, Giảng viên hướng dẫn: **Tống Thanh Văn**, 5 thành viên: Nguyễn Anh Dũng - N24DTCN107 [40%], Nguyễn Gia Huy - N24DTCN110 [15%], Võ Thanh Nguyên - N24DTCN118 [15%], Đỗ Tiến Phúc - N24DTCN067 [15%], Phan Lê Duy Thịnh - N24DTCN083 [15%], tổng 100%).

## 1. Kịch bản Demo Video (Thời lượng 3 đến 5 phút)

### Chuẩn bị trước khi bấm quay
1. Kiểm tra biên dịch và kiểm thử tự động trong terminal PowerShell tại thư mục gốc dự án:
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\build-and-test.ps1
   ```
   Xác nhận kết quả đạt 6/6 Seams (5 lõi + 1 MySQL live tự động bỏ qua khi chạy SQLite độc lập) với `failed=0`.
2. Đóng các cửa sổ Java cũ nếu còn chạy để cổng mặc định `9888` (UDP) và `8091` (HTTP) sẵn sàng.
3. Chạy `run-demo-both.bat` để mở đồng thời `ServerFrame` và `ClientFrame`. Mở trình duyệt tại `http://127.0.0.1:8091/` (Web Monitor) và `http://127.0.0.1:8091/slides/` (Slide thuyết trình).
4. Lưu ý khi giảng viên yêu cầu sửa code nóng trong lúc bảo vệ (ví dụ đổi quy tắc lọc hoặc rút gọn phân số): sau khi lưu file Java, chạy `rebuild-and-run.bat` để biên dịch lại nhanh `src/` (bỏ qua test cũ) và mở lại ngay Server + Client.

### Phân cảnh quay chi tiết (4 phút 30 giây)

| Mốc thời gian | Người nói / Thao tác | Nội dung thực hiện trên màn hình | Điểm nhấn cần quay rõ |
|---|---|---|---|
| `00:00 - 00:50` | Nguyễn Anh Dũng (Nhóm trưởng) | Giới thiệu nhanh đề tài 11, chạy `build-and-test.ps1`. Trên `ClientFrame` (khi `ServerFrame` chưa bật Server): nhập `127.0.0.1`, cổng `9888`, nhấn **Kiểm tra & Kết nối** để thấy lỗi timeout sau `2000 ms`. Sau đó bật Server và kết nối lại thành công. | Màn hình PowerShell pass toàn bộ kiểm thử; huy hiệu Client chuyển sang xanh `Đã kết nối` và giữ một Socket UDP xuyên suốt. |
| `00:50 - 01:50` | Nguyễn Gia Huy | Giải thích mô hình `PhanSo` không rút gọn và cấu trúc gói `SUBMIT` trong `UdpProtocol`. Trên `ClientFrame`, nhập `n = 20` và nhấn **Sinh ngẫu nhiên & Gửi Server** (khi `ServerFrame` tắt **Tự động giải mã** và chọn `CBC`, khóa `PTIT2026`, IV `87654321`). | Server nhận gói `SUBMIT`, ghi `phanso.dat`, hiển thị hex bản mã trên vùng xem trước; Client nhận `ACK`. |
| `01:50 - 02:55` | Võ Thanh Nguyên | Kiểm chứng xử lý sai khóa: nhập khóa giải mã `SAIKHOA1` trên `ServerFrame` và nhấn **Giải mã phanso.dat & Gửi Client**. Sau đó sửa lại khóa đúng `PTIT2026` (giữ chế độ `CBC`, IV `87654321`) và nhấn giải mã lại. | Lần 1: Server hiện thanh cảnh báo đỏ, Client nhận gói `ERROR`. Lần 2: Server hiện đủ 20 phân số gốc (không rút gọn) và bảng lọc mẫu nguyên tố; Client nhận gói `RESULT`. |
| `02:55 - 03:45` | Đỗ Tiến Phúc | Chuyển sang tab **Lịch sử CSDL & Nhật ký** trên `ServerFrame`, đồng thời F5 trang `http://127.0.0.1:8091/` (Web Monitor). | Đối chiếu mã lô mới nhất, số lượng mẫu nguyên tố và phần hex của `phanso.dat` khớp giữa Swing và Web Monitor. |
| `03:45 - 04:30` | Phan Lê Duy Thịnh | Giới thiệu nhanh mở rộng mạng LAN (`192.168.1.0/24`), kịch bản Ubuntu VM NAT Port và kết thúc phần trình bày. | Toàn cảnh 2 cửa sổ Swing + Web Monitor + thư mục `database/` chứa SQL xuất ra. |

---

## 2. Hướng dẫn triển khai Máy ảo Ubuntu & NAT Port Forwarding (Mục Điểm Cộng)

Mục tiêu của phần Điểm Cộng là tách `UdpFractionServer` (hoặc `WebMonitorServer` / MySQL) sang máy ảo Ubuntu Linux hoặc kết nối từ máy Client khác trong mạng LAN. Do `UdpFractionServer` đã gắn socket lên `0.0.0.0:9888`, không cần chỉnh sửa mã nguồn Java.

### Phương án A: Ubuntu VM dùng card mạng Bridged (Khuyên dùng cho Demo LAN)
1. Trong VMware Workstation hoặc VirtualBox, chọn Network Adapter của Ubuntu VM là **Bridged Adapter** (gắn vào card Wi-Fi hoặc Ethernet thật).
2. Khởi động Ubuntu VM, kiểm tra địa chỉ IP LAN được router cấp (ví dụ `192.168.1.50`):
   ```bash
   ip -4 addr show
   ```
3. Cài OpenJDK (nếu chưa có) và mở cổng tường lửa `ufw` cho UDP `9888` và HTTP `8091`:
   ```bash
   sudo ufw allow 9888/udp
   sudo ufw allow 8091/tcp
   sudo ufw allow 3306/tcp
   sudo ufw status
   ```
4. Sao chép thư mục `FinalProject` vào Ubuntu VM, biên dịch và chạy Server (hoặc chạy headless WebMonitor):
   ```bash
   mkdir -p out
   javac -encoding UTF-8 -cp "lib/*" -d out $(find src -name "*.java")
   java --enable-native-access=ALL-UNNAMED -cp "out:lib/*" ptit.ltm.detai11.server.ServerFrame
   ```
5. Trên máy Windows thật, chạy `run-client.bat`, nhập Server IP là `192.168.1.50`, cổng `9888` và thực hiện bắt tay `PING/PONG`.

### Phương án B: Máy ảo dùng NAT kết hợp Port Forwarding & `netsh interface portproxy`
Khi môi trường mạng phòng học chặn cấp thêm IP Bridged, dùng cấu hình NAT:
1. **Chuyển tiếp cổng UDP `9888` trong Hypervisor (VirtualBox / VMware):**
   - **VirtualBox:** Vào *Settings -> Network -> Adapter 1 (NAT) -> Advanced -> Port Forwarding*, thêm rule:
     - `UDP-DeTai11`: Protocol `UDP`, Host IP `0.0.0.0`, Host Port `9888`, Guest IP `10.0.2.15`, Guest Port `9888`.
     - `WebMonitor`: Protocol `TCP`, Host IP `0.0.0.0`, Host Port `8091`, Guest IP `10.0.2.15`, Guest Port `8091`.
   - **VMware Workstation:** Mở *Virtual Network Editor -> VMnet8 (NAT) -> NAT Settings -> Port Forwarding*, thêm rule UDP `9888` và TCP `8091` trỏ về IP nội bộ của Ubuntu VM (ví dụ `192.168.233.128`).
2. **Mở Windows Defender Firewall trên máy Host Windows (chạy PowerShell với quyền Administrator):**
   ```powershell
   New-NetFirewallRule -DisplayName "PTIT DeTai11 UDP 9888" -Direction Inbound -Protocol UDP -LocalPort 9888 -Action Allow
   New-NetFirewallRule -DisplayName "PTIT DeTai11 Web 8091" -Direction Inbound -Protocol TCP -LocalPort 8091 -Action Allow
   ```
3. **Cấu hình `netsh interface portproxy` cho luồng TCP (Web Monitor `8091` hoặc MySQL `3306`) khi cần chuyển tiếp giữa các giao diện mạng trên Windows:**
   ```powershell
   # Ví dụ chuyển tiếp cổng TCP 8091 trên giao diện LAN 192.168.1.10 tới Ubuntu VM 192.168.233.128:8091
   netsh interface portproxy add v4tov4 listenaddress=0.0.0.0 listenport=8091 connectaddress=192.168.233.128 connectport=8091
   netsh interface portproxy show v4tov4
   ```
   *(Lưu ý kỹ thuật: `netsh interface portproxy` trên Windows chỉ hỗ trợ giao thức TCP; vì vậy với cổng UDP `9888` phải thực hiện chuyển tiếp trực tiếp qua NAT Port Forwarding của VMware/VirtualBox hoặc dùng chế độ Bridged).*
4. **Dọn cấu hình sau khi Demo xong:**
   ```powershell
   netsh interface portproxy delete v4tov4 listenaddress=0.0.0.0 listenport=8091
   ```

---

## 3. Bộ 12 Câu Hỏi Vấn Đáp (Phân theo 5 thành viên)

### Nhóm câu hỏi cho Nguyễn Anh Dũng (Kiến trúc tổng thể & Một Socket UDP Client)
1. **Hỏi:** Tại sao giao thức tầng ứng dụng cần thêm bước `PING/PONG` trước `SUBMIT` trong khi UDP vốn phi kết nối?
   - **Đáp:** Vì `DatagramSocket.send()` trên UDP không báo lỗi ngay nếu Server chưa chạy hoặc sai cổng (trừ trường hợp nhận ICMP Port Unreachable không đồng bộ). Bước `PING/PONG` với `soTimeout = 2000 ms` xác nhận máy chủ đang lắng nghe đúng địa chỉ/cổng trước khi cho phép người dùng sinh và gửi dữ liệu.
2. **Hỏi:** Tại sao `UdpFractionClient` chỉ giữ một `DatagramSocket` duy nhất thay vì tạo socket mới mỗi lần gửi `SUBMIT`, và vì sao sau `ping()` lại đặt `setSoTimeout(0)`?
   - **Đáp:** Khi Server nhận `SUBMIT`, Server lưu `InetSocketAddress` của Client để gửi `ACK`, `RESULT` hoặc `ERROR` về đúng IP và cổng nguồn đó. Giữ nguyên một `DatagramSocket` giúp luồng lắng nghe nền trên Client nhận được phản hồi bất đồng bộ. Đặt `soTimeout = 0` khi bắt đầu `startListening()` giúp socket không bị ngắt timeout trong lúc chờ người dùng giải mã thủ công 2 bước trên giao diện Server.
3. **Hỏi:** Kích thước một gói `SUBMIT` với `n <= 2000` liên quan thế nào đến MTU 1.500 byte của Ethernet và trần 65.507 byte của UDP?
   - **Đáp:** Trên mạng LAN/Ethernet chuẩn (MTU = `1.500` byte, tải trọng UDP không phân mảnh tối đa `1.472` byte), chỉ từ `n > ~210` phân số gói tin đã bị phân mảnh ở tầng IP (IP Fragmentation); tại `n = 2.000` (khoảng 13-14 KB) gói tách thành khoảng 10 mảnh IP. Còn trần kích thước tối đa `65.507` byte của một `DatagramPacket` IPv4 (`65.535 - 20 - 8`) phải tới khoảng `n ≈ 9.300` phân số mới chạm tới. Để mở rộng quy mô lớn mà vẫn tránh phân mảnh IP trên LAN, hướng phát triển là chia nhỏ lô ở tầng ứng dụng theo ngưỡng `<= 1.400` byte (khoảng 200 phân số/gói kèm `seq_no` và ACK).

### Nhóm câu hỏi cho Nguyễn Gia Huy (Mô hình `PhanSo`, `UdpProtocol` & Tổng quan)
4. **Hỏi:** Nếu Client sinh phân số `-6/2` hoặc `4/8`, hệ thống có rút gọn thành `-3/1` hay `1/2` trước khi lưu CSDL không?
   - **Đáp:** Không. Theo yêu cầu bài toán và quy ước trong `GLOSSARY.md`, `PhanSo` giữ nguyên dạng thô chưa rút gọn bằng GCD để khi đối chiếu bảng Client, bản giải mã từ `phanso.dat` và bảng `fractions` trong DB luôn trùng khớp từng tử số và mẫu số.
5. **Hỏi:** Điều kiện kiểm tra đầu vào của `PhanSo` là gì?
   - **Đáp:** Constructor của record `PhanSo(int tuSo, int mauSo)` kiểm tra `mauSo <= 0` sẽ ném `IllegalArgumentException`. Phương thức `generateRandom(int count)` kiểm tra `1 <= count <= 2000`, sinh tử số trong `[-99, 99]` và mẫu số trong `[1, 99]`.
6. **Hỏi:** Tại sao trong `UdpProtocol.parseResult`, câu lệnh tách chuỗi lại dùng `raw.split("\\|", 5)` có tham số giới hạn `5`?
   - **Đáp:** Khi một lô không có phân số mẫu nguyên tố nào (`k = 0`), gói tin gửi về có dạng `RESULT|<batchId>|<n>|0|` kết thúc bằng dấu `|`. Nếu dùng `split("\\|")` không có tham số limit, Java tự động bỏ qua phần tử rỗng ở cuối khiến mảng chỉ còn 4 phần tử và gây lỗi kiểm tra độ dài. Tham số `5` giữ nguyên chuỗi rỗng ở trường thứ 5.

### Nhóm câu hỏi cho Võ Thanh Nguyên (Mã hóa DES & `phanso.dat`)
7. **Hỏi:** Điểm khác biệt giữa chế độ `DES/ECB/PKCS5Padding` và `DES/CBC/PKCS5Padding` khi ghi tệp `phanso.dat` là gì?
   - **Đáp:** Chế độ ECB mã hóa độc lập từng khối 8 byte nên hai lô có phần đầu giống nhau (`PS11_DATA:`) luôn cho cùng 8 byte bản mã đầu (`14 00 56 FE 48 FC 62 B9` trong lô `DEMO-ECB-01` và `DEMO-ECB-03`). Chế độ CBC sử dụng thêm IV 8 byte XOR vào khối đầu và xâu chuỗi khối trước vào khối sau nên bản mã thay đổi hoàn toàn khi đổi IV.
8. **Hỏi:** Tại sao ngoài ngoại lệ `BadPaddingException`, lớp `DesCrypto` còn gắn thêm tiền tố `PS11_DATA:` vào bản rõ?
   - **Đáp:** Với khóa sai, có xác suất khoảng 1/256 byte cuối sau giải mã ngẫu nhiên có giá trị hợp lệ theo chuẩn đệm PKCS5Padding (như `0x01`), khiến `cipher.doFinal()` không báo lỗi. Tiền tố `PS11_DATA:` đóng vai trò sentinel kiểm chứng ngữ nghĩa để phát hiện sai khóa chính xác 100%.

### Nhóm câu hỏi cho Đỗ Tiến Phúc (CSDL JDBC & Số nguyên tố)
9. **Hỏi:** Lược đồ CSDL lưu trữ những trạng thái nào của một lô phân số?
   - **Đáp:** Bảng `request_batches` lưu ba trạng thái chính: `ENCRYPTED_PENDING` (vừa nhận `SUBMIT` và ghi `phanso.dat`), `DECRYPTED_OK` (giải mã thành công và đã cập nhật `prime_count`), và `DECRYPT_ERROR` (giải mã sai khóa, sai IV hoặc sai chế độ).
10. **Hỏi:** Thuật toán `PhanSo.isPrime(int n)` hoạt động ra sao và xử lý số `1`, `2`, `9` như thế nào?
    - **Đáp:** Số `n < 2` (bao gồm `1`) trả về `false`; `n == 2` trả về `true`; các số chẵn `> 2` loại ngay ở `n % 2 == 0`; các số lẻ còn lại kiểm tra ước từ `3` tới `floor(sqrt(n))` với bước nhảy `2` (nên `9` bị loại tại `d = 3`). Độ phức tạp thời gian là `O(sqrt(n))`.

### Nhóm câu hỏi cho Phan Lê Duy Thịnh (Web Monitor, LAN & NAT)
11. **Hỏi:** `WebMonitorServer` giao tiếp với dữ liệu đang chạy như thế nào và làm sao tránh lỗi đọc file ngoài thư mục `slides/`?
    - **Đáp:** `WebMonitorServer` dùng `com.sun.net.httpserver.HttpServer` lắng nghe cổng `8091`, đọc dữ liệu trực tiếp từ `DatabaseManager` và tệp `phanso.dat` để trả JSON tại `/api/state`. Với đường dẫn `/slides/*`, hàm `handleSlides` từ chối mọi đường dẫn chứa `..` hoặc `\` và kiểm tra `target.startsWith(rootAbs)` trước khi đọc tệp, ngăn chặn lỗ hổng Path Traversal.
12. **Hỏi:** Vì sao `netsh interface portproxy` không dùng trực tiếp được cho UDP `9888` khi cấu hình NAT trên Windows?
    - **Đáp:** Công cụ `netsh interface portproxy` của Windows chỉ chuyển tiếp luồng TCP (dùng tốt cho Web Monitor `8091` hoặc MySQL `3306`). Đối với gói tin UDP `9888`, cần cấu hình NAT Port Forwarding ngay trong hypervisor (VMware/VirtualBox) hoặc chuyển card mạng máy ảo sang chế độ Bridged Adapter để nhận IP trực tiếp từ mạng LAN.
