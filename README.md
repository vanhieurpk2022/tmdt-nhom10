# tmdt-nhom10

## Hướng dẫn Cài đặt

### Tải về dự án

Clone repository về máy:

```bash
git clone https://github.com/<tên-tổ-chức-hoặc-user>/tmdt-nhom10.git
cd tmdt-nhom10
```

> Thay `<tên-tổ-chức-hoặc-user>` bằng đường dẫn thực tế của repo.

### Frontend

Để chạy được React + TypeScript, mở cmd tại thư mục `frontend`:

```bash
npm.cmd run dev
```

Trong PowerShell, gọi `npm.cmd` để chạy trực tiếp, không cần đổi Execution Policy của máy.

### Backend

Để chạy được backend, cần chạy Docker để tiến hành cài đặt MySQL:

```bash
# Khởi động
docker compose up -d

# Dừng
docker compose stop
```

Sau khi MySQL đã chạy, bật backend từ IDE hoặc dùng Maven đã cài: `mvn.cmd -o spring-boot:run` tại thư mục `backend`.

### Chatbot

Chatbot đọc `/products/chatbot-catalog` từ BE cho mỗi câu hỏi. Giá, dung tích, tồn kho và link luôn lấy từ catalog hiện tại. Không cần chạy `build_index.py` hay dựng lại FAISS từ SQL mẫu.

- FE gọi qua `/chatbot` (Vite proxy sang cổng 8000).
- Chạy cục bộ bằng `chatbot/run.bat`. Với Docker, dùng chung project `chatbot`: `docker compose -p chatbot -f docker-compose.chatbot.yml up -d --build ollama chatbot`. Container/image đã có có thể chạy bằng `up -d --no-build --pull never ollama chatbot` với cùng project và file compose. Hai file compose dùng chung volume model `tmdt-nhom10_ollama_data`.
- Tư vấn dùng model chat `LLM_MODEL` (mặc định `qwen2.5:3b`); tìm kiếm ngữ nghĩa dùng `EMBEDDING_MODEL` (mặc định `embeddinggemma:300m-qat-q8_0`, khoảng 338 MB). Đây là chạy suy luận trên model đã huấn luyện, không phải train lại bằng CPU.
- Không tự tải model. Dịch vụ tải model thuộc profile `models`, chỉ chạy khi chủ động chọn profile đó.
- Câu hỏi số liệu rõ ràng được tính trực tiếp từ BE: đếm sản phẩm, tồn kho, giá, xếp hạng xưởng, liệt kê theo điều kiện và số lượng khách yêu cầu. Không gọi model chỉ để chép lại số liệu. Câu tư vấn lọc trước các điều kiện mua hàng (xưởng, giá, dung tích, còn hàng, mùi đã chọn hoặc loại trừ), tìm ngữ nghĩa khi cần, rồi gọi model một lần để giải thích hoặc hỏi thêm. Không bắt buộc trả sản phẩm. Câu thống kê phức tạp chưa nhận diện được mới dùng model lập kế hoạch JSON với các thao tác/ID được kiểm tra.
- Model chỉ viết lời tư vấn chung và chọn ID; tên, xưởng, dung tích, giá, tồn kho và đường dẫn từng sản phẩm được ứng dụng gắn từ catalog. Không cho model tự sinh thêm thuộc tính sản phẩm hoặc dùng tên sản phẩm làm bằng chứng cho công dụng/xuất xứ. Mức tiền trong lời tư vấn phải khớp giá được cấp hoặc ngân sách khách nêu. Đầu ra sai ID/giá, tự sinh thuộc tính/link hoặc hỏi lặp nhu cầu được yêu cầu sửa một lần rồi kiểm tra lại; vẫn cần đánh giá chất lượng tư vấn thực tế.
- Câu hỏi có mục đích như “sản phẩm nào giúp dễ ngủ” đi qua tư vấn, không bị xem như yêu cầu liệt kê đơn thuần. Câu “ừ/vâng” sau câu hỏi được nối với yêu cầu trước, kể cả khi lịch sử cũ đã chứa câu hỏi lặp; câu hỏi lặp cũ không được đưa lại làm ví dụ cho model. Khi khách đã hỏi chọn sản phẩm theo tiêu chí xác định và có kết quả, câu trả lời phải có lựa chọn thay vì tiếp tục hỏi lại nhu cầu đó. Các nhóm nhu cầu chỉ hỗ trợ tìm mùi; không xác nhận tác dụng điều trị hay bảo đảm giấc ngủ.
- Với nhu cầu chung không nêu số lượng, danh sách gửi cho model lấy các nhóm mùi khác nhau, mỗi nhóm ưu tiên sản phẩm có giá thấp nhất phù hợp bộ lọc. Khi khách nêu số lượng, giữ các lựa chọn từ nhiều xưởng để đáp ứng số lượng đó. Nếu phần diễn giải sai nhưng ID hợp lệ, chỉ viết lại từ tên/xưởng của các sản phẩm đã chọn; không đưa câu trả lời sai vào bước viết lại. Nếu vẫn chưa viết được lời tư vấn phù hợp, trả thông tin sản phẩm đã đối chiếu kèm thông báo rõ phần tư vấn AI chưa sẵn sàng. Bài đánh giá model không tính trường hợp dự phòng này là tư vấn thành công.
- Không dùng thời hạn xếp hạng 0,6 giây cho hội thoại AI. `CHAT_TIMEOUT` giới hạn toàn lượt tư vấn (mặc định 240 giây với model 3B chạy CPU), xử lý một lượt AI tại một thời điểm để tránh dồn tải CPU. FE chờ tối đa 250 giây. `LLM_KEEP_ALIVE` mặc định 15 phút để tránh nạp lại Qwen mỗi lượt. Lỗi model không âm thầm biến thành ba đề xuất cố định.
- Máy ít RAM dùng context 4K, batch nhỏ, mmap và tắt weight repacking. Compose cho giữ tối đa hai model, mỗi model xử lý một lượt; embedding nhỏ không chủ động giải phóng Qwen khi tìm kiếm. Nếu cấu hình lại BGE lớn, ứng dụng vẫn giải phóng Qwen trước bước embedding để giảm áp lực RAM.
- Vector của tên/mô tả công khai được lưu nhỏ gọn tại `chatbot/runtime/embeddings.sqlite3` (tối đa 1024 mục), không lưu hội thoại, giá hay tồn kho vào file này. Cache dùng cả digest model và nội dung tài liệu làm khóa, tự tạo lại khi thay model/mô tả. Vector câu hỏi chỉ lưu tạm trong RAM. Compose gắn thư mục runtime để cache còn sau khi tạo lại container; không cần FAISS hay SQL mẫu.
- FE nhận trạng thái xử lý qua `POST /api/chat/events` (NDJSON), sau đó nhận câu trả lời đã kiểm tra. Đây là tiến trình xử lý, không phải phát từng token chưa kiểm chứng. Khi xóa hội thoại hoặc rời giao diện, request và lời gọi Ollama đang chờ được hủy. Thẻ sản phẩm hiển thị thông tin một lần, giữ đầy đủ nội dung cho lịch sử hội thoại.
- Chế độ `includeUnavailable=true` của catalog dùng cho thống kê sản phẩm công khai, gồm cả hết hàng; mỗi sản phẩm chỉ đếm một lần dù có nhiều dung tích. Danh sách xưởng lấy từ `/factories` để bao gồm cả xưởng mới chưa có sản phẩm. Xếp hạng đếm cả các xưởng đồng hạng.
- Model tự chọn số sản phẩm cần tư vấn, giới hạn hiển thị theo `TOP_K` hoặc số lượng khách yêu cầu, tối đa 12. Liệt kê dài hiển thị tối đa 12 kết quả kèm tổng số và đường dẫn xem thêm.
- Khi thiếu hoặc tắt model chat, chỉ có chế độ tra cứu dự phòng bằng catalog và một số mẫu câu; không tương đương tư vấn AI. `GET http://localhost:8000/health` báo `status=limited`, `model_ready=false`, `chat_model_ready=false` trong trường hợp này, dù model embedding vẫn sẵn sàng. Health trả HTTP 200 nếu catalog truy cập được; model đã cài không đồng nghĩa đã nạp vào RAM.
- Khi chạy Python ngoài Docker, có thể đặt `CATALOG_URL=http://localhost:8080/products/chatbot-catalog`. Trong Docker, mặc định dùng `host.docker.internal`.

### Kiểm tra

- BE: `mvn.cmd -o test` tại `backend`.
- FE: `npm.cmd run lint` và `node_modules\\.bin\\tsc.cmd --project tsconfig.app.json --noEmit --incremental false` tại `frontend`.
- Chatbot: `python -B -m unittest -v test_chatbot test_conversation test_streaming test_vector_cache` tại `chatbot`; không tải model hoặc tạo chỉ mục để chạy các kiểm thử này. Kiểm thử model dùng phản hồi giả lập để kiểm tra luồng và ràng buộc. Thử model đã cài với catalog thật: `python -B evaluate_chatbot.py --mode consult --model qwen2.5:3b` (không tải thêm model, không ghi đơn hàng).
- Giao thức streaming và hiển thị chatbot: `node --test test/chatbotStream.test.mjs test/chatPresentation.test.mjs` tại `frontend` (Node 24 hỗ trợ đọc TypeScript trực tiếp).

### Đặt hàng nhiều xưởng

Một lần đặt giỏ hàng nhiều xưởng tạo một nhóm đặt hàng và một đơn riêng cho mỗi xưởng. Mỗi đơn có tiền hàng, giảm giá và phí vận chuyển riêng; xưởng chỉ được xem, duyệt và hủy đơn của mình. COD thanh toán khi nhận từng đơn; VNPay thanh toán chung, phân bổ tiền và hoàn tiền theo từng đơn con.

Tiến độ xử lý: chờ xác nhận → đã xác nhận → chuẩn bị hàng → bàn giao vận chuyển → đang giao → đã giao. Backend và form quản lý chỉ cho chuyển tiếp từng bước; VNPay phải được xác nhận đã thanh toán trước khi xưởng duyệt. Chỉ được hủy trước khi bàn giao vận chuyển; việc trả hàng/hoàn tiền dùng luồng riêng.

Migration V16 tự tách đơn COD cũ đang chờ có nhiều xưởng nếu chưa có thanh toán, hoàn tiền hoặc khiếu nại. Giữ mã đơn gốc cho một xưởng, chuyển dòng hàng và phiếu xuất kho sang các đơn tương ứng; chia phí vận chuyển/giảm giá theo tỷ trọng, giữ nguyên tổng tiền và tồn kho. Các đơn đã giao, đã thanh toán hoặc đã hủy giữ nguyên lịch sử.

Kiểm thử tích hợp `FactoryOrderWorkflowIntegrationTest` chỉ chạy khi `OILIA_TEST_DATABASE_URL` trỏ đến database thử riêng dạng `jdbc:mysql://localhost:3306/oilia_multi_<10 ký tự hex>`. Bộ kiểm tra bao gồm phân quyền xưởng, chuyển trạng thái, thanh toán/hoàn tiền từng đơn, migration và chống tách trùng.

Giá phối hương gồm nguyên liệu xuất kho theo ml, phí chai đựng và phí phối của xưởng (hoặc phí mặc định cấu hình ở BE). Trang đối soát ghi nhận biên nhận chuyển tiền đã thực hiện, không tự chuyển tiền qua ngân hàng.

Công thức phối hương cũ chưa lưu dung tích nguyên liệu xuất kho cần được mở phối lại để nhận báo giá mới trước khi đặt hàng.

## Kết nối hệ quản trị với cơ sở dữ liệu

<img width="690" height="556" alt="image" src="https://github.com/user-attachments/assets/7e1c0fec-0612-45fa-a74a-16edabc6733c" />

Qua tab **Driver properties**:

<img width="697" height="560" alt="image" src="https://github.com/user-attachments/assets/6a1175d1-b8d1-4a24-895c-eac54f1cd9a7" />

Điều chỉnh: `allowPublicKeyRetrieval` → `True`

## Quản lý xưởng bên admin

- Trang `/admin-workshop` nằm trong menu **Quản lý Xưởng**, dùng API `/admin/factories` có phân quyền ADMIN. Danh sách, tìm kiếm, bộ lọc trạng thái, phân trang và số sản phẩm/đơn hàng đều đọc DB thật.
- Hồ sơ có thông tin liên hệ, tài liệu pháp lý, ngân hàng thụ hưởng và lịch sử thay đổi. Admin sửa thông tin xưởng; tài khoản thụ hưởng vẫn do chủ xưởng cập nhật qua luồng giải ngân hiện có.
- Duyệt hồ sơ chỉ cấp quyền FACTORY/OWNER cho đúng người đăng ký; từ chối không cấp quyền. Nút duyệt ở tổng quan dùng chung service này. Trạng thái có kiểm tra bước chuyển, lý do, khóa dòng và phát hiện dữ liệu đã thay đổi để tránh ghi đè.
- Tạm ngừng/bảo trì/đình chỉ/đóng cửa ngăn nhận đơn mới nhưng giữ quyền xử lý đơn cũ và đối soát. Không xóa xưởng hay lịch sử giao dịch. Migration V17 thêm bảng lịch sử trạng thái, tự chạy khi khởi động backend.
- `AdminFactoryServiceTest` kiểm tra nghiệp vụ; `AdminFactoryManagementIntegrationTest` kiểm tra API, phân quyền, truy vấn và đơn hàng trên database thử có mẫu tên `oilia_multi_<10 ký tự hex>` qua `OILIA_TEST_DATABASE_URL`.

## Báo cáo doanh thu admin và xưởng

Bộ đọc báo cáo lấy tối đa 500 đơn mỗi lượt theo mã đơn và xử lý xong từng lô trước khi đọc tiếp. Cách này giữ đúng phân bổ tiền/hoàn tiền của từng đơn, tránh nạp đồng thời toàn bộ dòng JDBC và đồ thị đơn hàng khi nhiều biểu đồ tải cùng lúc. Lúc mở trang tổng quan không phát thêm yêu cầu làm mới biểu đồ thừa; API báo cáo có thời gian chờ riêng cho dữ liệu lớn.

- Hai dashboard dùng cùng nguồn `/admin/dashboard/report` và `/manager/dashboard/report`. Xưởng được xác định từ tài khoản đăng nhập; tham số `factoryId` không đổi được phạm vi của xưởng.
- Một kỳ xem áp dụng cho KPI, biểu đồ cột, biểu đồ tròn và bảng chi tiết. Kỳ trước có cùng số ngày; tự động chia giờ/ngày/tháng/năm hoặc chọn thủ công tuần, quý. Múi giờ báo cáo là `Asia/Ho_Chi_Minh`.
- Tiền hàng tính từ các dòng sản phẩm, phân bổ giảm giá của đơn theo tỷ trọng từng dòng, không gồm vận chuyển. Số tiền và phần lẻ được phân bổ bằng VND nguyên để tổng dòng luôn bằng tổng đơn.
- Doanh thu ghi nhận khi đơn hoàn tất đủ điều kiện thanh toán. COD cũ đã giao nhưng còn trạng thái thanh toán `PENDING` vẫn được giữ tương thích. Đơn mới lưu mức phí sàn tại lúc đặt; V12 khởi tạo mức lịch sử 8% cho đơn cũ.
- Ngày đặt dùng cho đơn phát sinh; ngày hoàn tất dùng cho tiền hàng; ngày xử lý thành công dùng cho hoàn tiền; ngày biên nhận dùng cho giải ngân. Thời điểm hoàn tất/hoàn tiền ghi UTC được quy đổi về giờ Việt Nam. V13 bổ sung lịch hoàn tất mô phỏng sau ngày đặt 1–4 ngày cho 56 đơn demo cũ của V5, chỉ điền ngày còn trống và nhận diện đúng mẫu seed; không suy diễn thời điểm cho đơn nhập tay.
- Hoàn khoản thu dư/thu muộn không đảo doanh thu của đơn đã giao. Tiền thực hoàn khách có thể gồm vận chuyển, còn điều chỉnh doanh thu chỉ gồm phần hàng và phí sàn tương ứng. Yêu cầu hoàn chưa thành công không giảm doanh thu.
- Số dư là lũy kế đến cuối ngày kết thúc: xưởng được hưởng trừ các khoản giải ngân đã ghi nhận. Khoản cần thu hồi hiển thị riêng, không bù trừ giữa các xưởng. Đây là doanh thu/đối soát, chưa phải lợi nhuận sau giá vốn.
- Bấm cột, phần biểu đồ tròn hoặc dòng xếp hạng để xem dữ liệu nguồn. CSV tổng có đủ mốc thời gian và tổng kỳ; CSV chi tiết xuất toàn bộ kết quả lọc trong một giao dịch đọc, có tổng đối chiếu và bảo vệ ô công thức bảng tính.
- DB đang có bảng đơn hàng được chạy migration trước khi JPA kiểm tra/cập nhật schema. DB rỗng dùng Hibernate tạo schema nền rồi chạy seed/migration; V12 kiểm tra cột/chỉ mục để không tạo trùng. Giữ nguyên migration đã phát hành, không sửa checksum lịch sử.

### Dữ liệu demo cho dashboard

Chạy tại thư mục gốc repo, cần Python 3 và container MySQL `oilia-mysql` đang chạy. Script dùng thư viện chuẩn, không cài thêm gói; mật khẩu được lấy bên trong container.

```powershell
# Xem trước, chưa ghi DB (mặc định lấy ngày hiện tại giờ Việt Nam)
python -B backend/scripts/seed_dashboard_demo.py
# Thêm dữ liệu vào DB local
python -B backend/scripts/seed_dashboard_demo.py --apply
# Bổ sung bộ dữ liệu lớn riêng: khoảng 24.000 đơn trong 5 năm
python -B backend/scripts/seed_dashboard_demo.py --profile large --apply
# Chỉ kiểm tra dữ liệu đã thêm
python -B backend/scripts/seed_dashboard_demo.py --verify
python -B backend/scripts/seed_dashboard_demo.py --profile large --verify
```

- Có thể truyền `--as-of 2026-11-29` để cố định ngày kết thúc. Bộ `standard` trải 3 năm; bộ `large` trải 5 năm, nhiều hơn ở 90 ngày cuối và có tăng trưởng/mùa cao điểm; Labcos có nhiều đơn nhất. Có bán lẻ, phối hương, giảm giá, COD/VNPay mô phỏng, nhiều trạng thái đơn, hoàn trả và giải ngân.
- Hai bộ mang mã riêng `DASH-DEMO-V1` và `DASH-DEMO-LARGE-V1`; mỗi bộ chạy lại giữ nguyên, không thêm trùng. Ghi trong một transaction và kiểm tra tổng tiền, liên kết sản phẩm/biến thể, phạm vi xưởng, thời gian, số tiền hoàn và giới hạn giải ngân. Không phải migration, không tự chạy khi khởi động/pull code.
- Bộ chuẩn dùng 48 khách và 32 công thức; bộ lớn thêm 600 khách và 128 công thức. Khách demo dùng email `@example.invalid`, không có mật khẩu và bị vô hiệu hóa đăng nhập. Công thức demo được lưu đúng thành phần/ml cùng xưởng, ở trạng thái không mở bán. Giữ nguyên sản phẩm, giá, kho bán lẻ, kho ml và tài khoản ngân hàng hiện có.
- Đơn có ghi chú demo; các biên nhận ghi rõ không chuyển tiền. Thanh toán mô phỏng dùng provider/merchant `DEMO`, trạng thái đóng, không vào hàng đợi VNPay. Không gửi email, không giữ/trừ kho và không gọi ngân hàng/cổng thanh toán.
- Dashboard đọc trực tiếp dữ liệu này, nên chỉ dùng trên DB đồ án/demo. Sau khi seed, tải lại trang admin/xưởng; chọn 7/30/90 ngày, năm hoặc tất cả để xem các mức phân bố.

### Dữ liệu demo cho gợi ý mua kèm

```powershell
# Xem trước độ phủ các sản phẩm với ngưỡng Apriori hiện tại
python -B backend/scripts/seed_bought_together_demo.py
# Thêm lịch sử các bộ mùi mua sỉ/trải nghiệm vào DB local
python -B backend/scripts/seed_bought_together_demo.py --apply
# Kiểm tra dữ liệu và liệt kê ví dụ các sản phẩm đã có gợi ý
python -B backend/scripts/seed_bought_together_demo.py --verify
```

- Bộ `DASH-DEMO-BOUGHT-V1` bổ sung đơn demo đã giao/đã thanh toán, cùng xưởng và có nhiều sản phẩm được mua chung lặp lại. Có thay đổi số lượng, biến thể, giảm giá và một số sản phẩm được bỏ khỏi bộ để các giỏ không hoàn toàn giống nhau. Các bộ này minh họa hành vi mua sỉ; không phải kết luận về nhu cầu khách hàng thực tế.
- Script tính cả lịch sử hiện có và số giỏ sắp thêm để các luật vẫn đạt support tối thiểu 2%, confidence 20% và lift > 1. Không sửa thuật toán hay dùng danh sách sản phẩm dự phòng. Mỗi sản phẩm được chọn cần có ít nhất 4 kết quả hợp lệ sau seed; sản phẩm ẩn, phối riêng, chưa cấu hình hoặc hết hàng không được chọn.
- Số đơn phụ thuộc dữ liệu đang có. Với DB demo hiện tại, bộ này thêm 21.540 đơn cho 20 bộ mùi, giúp 267 sản phẩm của 8 xưởng có gợi ý. Chạy lại không thêm trùng. Giao dịch ghi DB, kiểm tra tiền/ngày/xưởng, khách demo, kho và biên nhận mô phỏng áp dụng cùng quy tắc của script dashboard phía trên.
- Nên chạy bộ dashboard trước rồi mới chạy bộ mua kèm. Khi tăng nhiều đơn ngẫu nhiên sau đó, mẫu số support cũng tăng, nên cần kiểm tra lại bằng `--verify`.
