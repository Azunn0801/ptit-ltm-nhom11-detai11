# Hệ Thống Lọc Phân Số Mẫu Nguyên Tố Qua UDP & DES (Đề Tài 11)

Ngữ cảnh nghiệp vụ của hệ thống client-server truyền tải lô phân số qua giao thức UDP kết hợp mã hóa DES và lưu trữ cơ sở dữ liệu.

## Language

**Phân Số (`PhanSo`)**:
Cặp số nguyên gồm tử số và mẫu số dương, biểu diễn ở dạng nguyên bản chưa rút gọn.
_Avoid_: Rút gọn phân số, số thập phân, tỷ lệ.

**Mẫu Số Nguyên Tố (`PrimeDenominator`)**:
Tính chất của một `PhanSo` có mẫu số là số nguyên tố (số nguyên lớn hơn hoặc bằng 2 và chỉ chia hết cho 1 và chính nó).
_Avoid_: Tử số nguyên tố, số lẻ, ước chung.

**Lô Phân Số (`FractionBatch`)**:
Tập hợp các `PhanSo` được sinh hoặc nhập theo một mã lô duy nhất để truyền đi, kiểm tra và lưu vết trong một phiên xử lý.
_Avoid_: Danh sách đơn lẻ, gói tin thô, mảng dữ liệu.

**Bắt Tay UDP (`UdpHandshake`)**:
Bước trao đổi gói tin kiểm tra kết nối trước khi truyền dữ liệu nhằm xác nhận máy chủ UDP đang sẵn sàng tiếp nhận `FractionBatch`.
_Avoid_: Kết nối TCP, phiên đăng nhập, bắt tay 3 bước.

**Bản Mã DES (`phanso.dat`)**:
Tệp nhị phân lưu trữ nội dung `FractionBatch` đã được mã hóa bằng thuật toán DES kèm siêu dữ liệu chế độ mã hóa và vector khởi tạo.
_Avoid_: Tệp văn bản thuần, bản ghi cơ sở dữ liệu, tệp cấu hình.

**Thông Số Giải Mã (`DecryptionParams`)**:
Bộ tham số gồm khóa bí mật, chế độ mã hóa và vector khởi tạo dùng để khôi phục `FractionBatch` từ `phanso.dat`.
_Avoid_: Mật khẩu người dùng, chứng chỉ số, chuỗi kết nối.
