import json
import urllib.request
import subprocess

# Danh sách dữ liệu mẫu chất lượng cao cho 100 tin đăng sinh viên
raw_data = [
    # ── 1. GIÁO TRÌNH CNTT (TEXTBOOK_IT) ──
    ("Giáo trình Mạng máy tính & Thực hành Wireshark", "Sách chuẩn thầy Hùng biên soạn, có highlight phần giao thức TCP/IP và subnet mask. Kèm tài liệu ôn thi cuối kỳ.", 40000, "bde73f1b-e901-4284-88f5-f6865c05ded7", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", ("IT3080", "TS. Nguyễn Văn Hùng", "2024")),
    ("Hệ điều hành (Concepts & Linux Kernel)", "Bản photo dày dặn bìa kiếng, giải thích chi tiết cơ chế phân luồng, deadlock và quản lý bộ nhớ ảo.", 45000, "bde73f1b-e901-4284-88f5-f6865c05ded7", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", ("IT3070", "Bộ môn Khoa học Máy tính", "2023")),
    ("Lập trình Hướng đối tượng Java & Mẫu thiết kế", "Sách bài tập OOP từ cơ bản đến nâng cao, hướng dẫn Design Patterns (Singleton, Factory, Observer).", 50000, "bde73f1b-e901-4284-88f5-f6865c05ded7", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", ("IT3100", "Khoa CNTT Bách Khoa", "2024")),
    ("Cơ sở dữ liệu & Thực hành SQL Server / PostgreSQL", "Sách chuẩn đại học, có đầy đủ bài tập chuẩn hóa dữ liệu 1NF đến BCNF và tối ưu hóa truy vấn.", 40000, "bde73f1b-e901-4284-88f5-f6865c05ded7", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", ("IT3090", "Bộ môn Hệ thống Thông tin", "2023")),
    ("Toán rời rạc & Ứng dụng trong Khoa học Máy tính", "Giáo trình photo nét, chuyên đề đồ thị Euler, Hamilton, đại số Boole và bài toán đếm.", 35000, "bde73f1b-e901-4284-88f5-f6865c05ded7", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", ("IT3020", "TS. Hoàng Đình Mẫu", "2022")),
    ("Nhập môn Trí tuệ nhân tạo (AI & Machine Learning)", "Tập bài giảng AI đại học, giải thuật tìm kiếm A*, Minimax và hồi quy tuyến tính.", 55000, "bde73f1b-e901-4284-88f5-f6865c05ded7", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", ("IT4010", "Viện CNTT & TT", "2024")),
    ("Kiến trúc máy tính & Hợp ngữ MIPS Assembly", "Sách phân tích tập lệnh MIPS, pipeline và cấu trúc bộ nhớ cache. Tặng kèm slide in màu.", 40000, "bde73f1b-e901-4284-88f5-f6865c05ded7", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", ("IT3030", "Bộ môn Kỹ thuật Máy tính", "2023")),

    # ── 2. ĐẠI CƯƠNG TOÁN - LÝ - CHÍNH TRỊ (TEXTBOOK_GENERAL) ──
    ("Giáo trình Giải tích 2 (Tích phân bội & Chuỗi)", "Quyển 2 lý thuyết + tuyển tập 20 đề thi cuối kỳ có đáp án chi tiết. Bìa decal cẩn thận.", 45000, "c1000000-0000-0000-0000-000000000014", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", ("MI1121", "Bộ môn Toán Ứng dụng", "2023")),
    ("Giải tích 3 (Phương trình vi phân & Tích phân mặt)", "Sách còn mới 95%, chữ in sắc nét, không quăn mép. Pass lại nhanh 35k.", 35000, "c1000000-0000-0000-0000-000000000014", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", ("MI1131", "Bộ môn Giải tích", "2023")),
    ("Đại số tuyến tính & Hình học giải tích", "Sách bài tập ma trận, định thức, không gian vector và chéo hóa. Có bút chì ghi chú công thức.", 40000, "c1000000-0000-0000-0000-000000000014", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", ("MI1141", "PGS.TS Lê Trọng Tuyển", "2022")),
    ("Xác suất thống kê và Toán điều khiển", "Bộ giáo trình lý thuyết + bài tập xác suất cổ điển, biến ngẫu nhiên và kiểm định giả thuyết.", 45000, "c1000000-0000-0000-0000-000000000014", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", ("MI2020", "Khoa Toán - Thống kê", "2023")),
    ("Vật lý đại cương 1 (Cơ học & Nhiệt học)", "Sách bìa mềm kèm đĩa CD bài tập trắc nghiệm vật lý đại cương 1. Pass rẻ cho tân sinh viên.", 30000, "c1000000-0000-0000-0000-000000000014", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", ("PH1110", "Viện Vật lý Kỹ thuật", "2023")),
    ("Vật lý đại cương 2 (Điện & Từ trường)", "Sách nguyên vẹn, các định luật Maxwell và cảm ứng điện từ có tóm tắt công thức ngắn gọn.", 30000, "c1000000-0000-0000-0000-000000000014", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", ("PH1120", "Viện Vật lý Kỹ thuật", "2023")),
    ("Giáo trình Kinh tế chính trị Mác - Lênin", "Bản chuẩn NXB Chính trị Quốc gia Sự thật, dùng chung cho tất cả các trường ĐH toàn quốc.", 35000, "c1000000-0000-0000-0000-000000000014", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "d1000000-0000-0000-0000-000000000002", ("LLNL1106", "Bộ GD&ĐT", "2023")),
    ("Chủ nghĩa xã hội khoa học (Bản mới nhất)", "Sách học kỳ 3, đã bọc cẩn thận, không gạch xóa bậy bạ. Tặng kèm tập đề cương ôn thi vấn đáp.", 30000, "c1000000-0000-0000-0000-000000000014", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", ("LLNL1107", "Bộ GD&ĐT", "2023")),
    ("Tư tưởng Hồ Chí Minh & Lịch sử Đảng CSVN", "Combo 2 cuốn phục vụ môn chính trị kỳ cuối, tặng kèm bảng tóm tắt các mốc sự kiện lịch sử.", 50000, "c1000000-0000-0000-0000-000000000014", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "7e52f950-c635-4ad8-a2ee-5d18e20dfeae", ("LLNL1108", "Hội đồng Trung ương", "2024")),

    # ── 3. GIÁO TRÌNH KINH TẾ (TEXTBOOK_BIZ) ──
    ("Nguyên lý Kế toán (Trường ĐH Kinh tế Quốc dân)", "Sách gốc NXB ĐH Kinh tế Quốc dân, hướng dẫn lập bảng cân đối kế toán và định khoản tài khoản.", 55000, "bcada086-fd5a-48d4-a4d4-d1d090e2884e", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", ("ACCT1101", "Khoa Kế toán NEU", "2023")),
    ("Tài chính Doanh nghiệp căn bản (Corporate Finance)", "Sách bìa cứng chuyên đề giá trị thời gian của tiền, định giá trái phiếu và dòng tiền dự án.", 65000, "bcada086-fd5a-48d4-a4d4-d1d090e2884e", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "7e52f950-c635-4ad8-a2ee-5d18e20dfeae", ("FINA1101", "PGS.TS Trần Thị Vân", "2024")),
    ("Marketing căn bản (Philip Kotler bản dịch tiếng Việt)", "Sách cực kỳ dễ hiểu về 4P, nghiên cứu thị trường và phân khúc khách hàng. Dành cho sinh viên kinh tế.", 70000, "bcada086-fd5a-48d4-a4d4-d1d090e2884e", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", ("MKTG1101", "Philip Kotler", "2022")),
    ("Quản trị học đại cương (Management Principles)", "Sách phân tích các kỹ năng lãnh đạo, lập kế hoạch và tổ chức bộ máy doanh nghiệp.", 45000, "bcada086-fd5a-48d4-a4d4-d1d090e2884e", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "7e52f950-c635-4ad8-a2ee-5d18e20dfeae", ("MGMT1101", "Viện QTKD NEU", "2023")),
    ("Kinh tế lượng căn bản (Econometrics with EViews)", "Giáo trình hướng dẫn mô hình hồi quy đa biến và kiểm định đa cộng tuyến trên phần mềm EViews.", 50000, "bcada086-fd5a-48d4-a4d4-d1d090e2884e", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", ("ECON2010", "TS. Vũ Cường", "2023")),

    # ── 4. SÁCH NGOẠI NGỮ & LUYỆN THI (TEXTBOOK_LANG) ──
    ("Collins Cobuild English Grammar (Bản in Anh - Anh)", "Sách ngữ pháp tiếng Anh chuẩn bản ngữ, bìa gáy xoắn mở phẳng dễ học.", 60000, "a2035241-4725-4713-a999-c671078126a0", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "7e52f950-c635-4ad8-a2ee-5d18e20dfeae", ("ENG101", "Collins Cobuild", "2023")),
    ("Giáo trình Tiếng Nhật Minna no Nihongo 1 & 2", "Trọn bộ sách bản dịch tiếng Việt + tập bài tập Kanji có kèm link tải CD nghe giọng chuẩn Tokyo.", 80000, "a2035241-4725-4713-a999-c671078126a0", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", ("JAP101", "3A Corporation", "2022")),
    ("Giáo trình Hán ngữ quyển 1 & 2 (Bản mới có phiên âm Pinyin)", "Sách photo giấy vàng chống lóa, viết nét chữ vuông Hán tự từ cơ bản đến giao tiếp.", 65000, "a2035241-4725-4713-a999-c671078126a0", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", ("CHI101", "ĐH Ngôn ngữ Bắc Kinh", "2023")),
    ("ETS TOEIC 2024 LC + RC (10 Test có lời giải chi tiết)", "Bộ đề sát đề thi thật 99%, có transcript phần nghe và giải thích bẫy ngữ pháp phần đọc.", 90000, "a2035241-4725-4713-a999-c671078126a0", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", ("ENG205", "YBM ETS", "2024")),

    # ── 5. GIÁO TRÌNH KỸ THUẬT & XÂY DỰNG (TEXTBOOK_ENG) ──
    ("Sức bền vật liệu 1 (Kéo nén & Uốn phẳng)", "Giáo trình ĐH Xây dựng chuẩn mực, có bài tập vẽ biểu đồ nội lực N, Q, M chi tiết.", 50000, "c1000000-0000-0000-0000-000000000015", "a1000000-0000-0000-0000-000000000003", None, "b33b69f0-a138-495d-9af1-9f1eece0992a", ("CE2010", "GS.TS Nguyễn Đình Cống", "2023")),
    ("Cơ học kết cấu (Hệ tĩnh định và siêu tĩnh)", "Sách phân tích phương pháp lực, phương pháp chuyển vị cho sinh viên ngành Xây dựng / Cầu đường.", 55000, "c1000000-0000-0000-0000-000000000015", "a1000000-0000-0000-0000-000000000003", None, "b33b69f0-a138-495d-9af1-9f1eece0992a", ("CE2020", "Bộ môn Cơ kết cấu NUCE", "2023")),
    ("Vẽ kỹ thuật & Hình họa Cơ khí", "Bộ giáo trình + tập bản vẽ mẫu khổ A3 tiêu chuẩn TCVN cho sinh viên kỹ thuật năm nhất.", 45000, "c1000000-0000-0000-0000-000000000015", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", ("ME1010", "Trường Cơ khí Bách Khoa", "2022")),
    ("Kỹ thuật Nhiệt & Truyền nhiệt", "Lý thuyết chu trình Carnot, Rankine và truyền nhiệt dẫn nhiệt - đối lưu cho ngành Năng lượng.", 40000, "c1000000-0000-0000-0000-000000000015", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", ("EN2010", "Viện Khoa học Năng lượng", "2023")),

    # ── 6. LAPTOP & MÁY TÍNH (ELEC_LAPTOP) ──
    ("Dell Latitude 7490 i7/16GB/512GB pin trâu 4h", "Máy dòng doanh nhân siêu bền bỉ, màn hình Full HD chống chói, bàn phím gõ nảy, camera có màn che bảo mật.", 4800000, "c1000000-0000-0000-0000-000000000021", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", None),
    ("MacBook Air M1 8GB/256GB Gold pin 91% chính hãng SA", "Máy nữ dùng giữ gìn cẩn thận, không cấn móp, fullbox sạc cáp zin theo máy. Pin xem phim lướt web cả ngày.", 12800000, "c1000000-0000-0000-0000-000000000021", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", None),
    ("Laptop Asus Vivobook 15 OLED R5/8GB/512GB màn cực đẹp", "Màn hình OLED 2.8K siêu rực rỡ, thích hợp cho bạn nào học thiết kế đồ họa hoặc giải trí. Máy còn bảo hành hãng 4 tháng.", 8500000, "c1000000-0000-0000-0000-000000000021", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", None),
    ("Thùng PC văn phòng i3 10105/16GB RAM/SSD 256GB", "Case máy bàn phục vụ học tập, lướt web, làm văn phòng mượt mà. Nguồn xịn Cooler Master 450W.", 3200000, "c1000000-0000-0000-0000-000000000021", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", None),
    ("Acer Nitro 5 Gaming i5-11400H / RTX 3050 / 16GB", "Chiến mượt mọi tựa game Esport và render video đồ án. Tản nhiệt mát mẻ, đã vệ sinh và tra keo gấu tháng trước.", 10500000, "c1000000-0000-0000-0000-000000000021", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "d1000000-0000-0000-0000-000000000001", None),

    # ── 7. ĐIỆN THOẠI & TABLET (ELEC_PHONE) ──
    ("iPad Gen 9 64GB Wifi màu Xám kèm bút stylus Goojodoq", "Máy chuyên dùng ghi chép bài giảng trên GoodNotes và xem bài giảng trực tuyến. Pin 94% dùng thoải mái 2 ngày.", 5100000, "c1000000-0000-0000-0000-000000000022", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", None),
    ("iPhone 11 64GB Trắng quốc tế zin áp suất pin 85%", "Máy ngoại hình đẹp 98%, camera nét căng, FaceID siêu nhạy. Tặng kèm 3 ốp lưng và miếng dán cường lực.", 4900000, "c1000000-0000-0000-0000-000000000022", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", None),
    ("Samsung Galaxy Tab S6 Lite kèm bút S-Pen xịn", "Tablet có bút viết như trên giấy, màn hình 10.4 inch, loa kép AKG xem phim cực đã.", 3800000, "c1000000-0000-0000-0000-000000000022", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", None),
    ("Xiaomi Redmi Note 12 8GB/128GB pin 5000mAh sạc 33W", "Máy phụ pin trâu bò, sóng khỏe, màn hình 120Hz mượt mà. Đủ sạc cáp nhanh theo máy.", 2600000, "c1000000-0000-0000-0000-000000000022", "a1000000-0000-0000-0000-000000000003", None, "b33b69f0-a138-495d-9af1-9f1eece0992a", None),

    # ── 8. PHỤ KIỆN CÔNG NGHỆ (ELEC_ACCESSORY) ──
    ("Bàn phím cơ không dây DareU EK87 White LED Brown Switch", "Gõ êm không gây ồn phòng trọ, kết nối dây Type-C hoặc Bluetooth tiện lợi. Đủ hộp phụ kiện.", 350000, "c1000000-0000-0000-0000-000000000023", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", None),
    ("Chuột không dây Logitech Pebble M350 im lặng silent", "Chuột mỏng nhẹ đút túi balo không cấn, click không tiếng động dùng trên thư viện chuẩn chỉ.", 180000, "c1000000-0000-0000-0000-000000000023", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", None),
    ("Tai nghe chụp tai Sony WH-CH520 pin 50 tiếng chống ồn", "Tai nghe màu be xinh xắn, đệm tai êm ái, pin trâu cả tuần sạc một lần. Hỗ trợ mic đàm thoại rõ ràng.", 650000, "c1000000-0000-0000-0000-000000000023", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "7e52f950-c635-4ad8-a2ee-5d18e20dfeae", None),
    ("Màn hình máy tính LG 24 inch 75Hz IPS viền mỏng", "Màn hiển thị trong trẻo, có chế độ Reader Mode bảo vệ mắt khi đọc sách ban đêm. Tặng cáp HDMI.", 1500000, "c1000000-0000-0000-0000-000000000023", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", None),
    ("Củ sạc nhanh Anker GaN 65W 3 cổng sạc cả Laptop và ĐT", "Củ sạc nhỏ gọn bằng quả trứng, sạc được cùng lúc Macbook và iPhone. Hàng chính hãng phân phối.", 420000, "c1000000-0000-0000-0000-000000000023", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", None),
    ("Giá đỡ laptop hợp kim nhôm gấp gọn 6 cấp độ", "Chắc chắn, không rung lắc khi gõ bàn phím, nâng màn hình ngang tầm mắt đỡ mỏi cổ.", 80000, "c1000000-0000-0000-0000-000000000023", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", None),

    # ── 9. GIA DỤNG PHÒNG TRỌ (HOME_KITCHEN & HOME_COOLING) ──
    ("Nồi cơm điện Sharp 1.8L nắp gài chính hãng Thái Lan", "Nồi dung tích lớn đủ ăn 3-4 bạn, lòng nồi dày tráng men chống dính, giữ ấm tốt cả ngày.", 250000, "c1000000-0000-0000-0000-000000000031", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "7e52f950-c635-4ad8-a2ee-5d18e20dfeae", None),
    ("Bếp hồng ngoại Sunhouse SHD4025 ăn được mọi loại nồi", "Công suất 2000W nấu sôi nhanh, không kén nồi chảo (nồi nhôm nồi thủy tinh nấu được hết).", 220000, "c1000000-0000-0000-0000-000000000031", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", None),
    ("Nồi chiên không dầu Lock&Lock 3.5L cơ bền bỉ", "Núm vặn nhiệt độ và hẹn giờ, chiên khoai nướng gà không bắn dầu mỡ. Pass dọn phòng 300k.", 300000, "c1000000-0000-0000-0000-000000000031", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", None),
    ("Ấm siêu tốc thủy tinh Sunhouse 1.8L có đèn LED xanh", "Đun sôi nước pha mì chỉ 3 phút, thủy tinh chịu nhiệt sạch sẽ không mùi nhựa.", 90000, "c1000000-0000-0000-0000-000000000031", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", None),
    ("Quạt cây Senko 5 cánh gió khỏe mát lịm", "Quạt có tuốc năng đảo chiều, 3 mức gió, chạy êm ru không rung lắc. Thích hợp phòng trọ.", 160000, "c1000000-0000-0000-0000-000000000033", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", None),
    ("Quạt hộp mini để bàn học ký túc xá", "Nhỏ gọn đặt cạnh giường hoặc góc bàn, có lồng chống kẹp tay an toàn.", 70000, "c1000000-0000-0000-0000-000000000033", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", None),
    ("Đệm bông ép 1m2 x 1m9 gấp 3 tiện lợi kèm ga trải", "Đệm dày 5cm êm ái, gấp gọn thành ghế ngồi được, vỏ gấm hoa sạch sẽ.", 220000, "c1000000-0000-0000-0000-000000000033", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "7e52f950-c635-4ad8-a2ee-5d18e20dfeae", None),
    ("Máy sấy tóc tạo kiểu Panasonic 1800W 2 chiều nóng lạnh", "Công suất lớn sấy khô tóc nhanh chóng, có ion âm dưỡng tóc không bị khô xơ.", 110000, "c1000000-0000-0000-0000-000000000033", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", None),

    # ── 10. NỘI THẤT & PHÒNG TRỌ (HOME_FURNITURE) ──
    ("Bàn học gỗ chân sắt chữ K 120cm x 60cm chắc chắn", "Mặt bàn phủ melamine chống nước và chống trầy, có thanh sắt giằng ngang vững chãi.", 250000, "c1000000-0000-0000-0000-000000000032", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", None),
    ("Ghế xoay văn phòng có tựa lưng lưới thoáng khí", "Piston nâng hạ chiều cao mượt mà, bánh xe xoay 360 độ êm ru, lưng lưới ngồi mùa hè không nóng.", 220000, "c1000000-0000-0000-0000-000000000032", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", None),
    ("Kệ sách gỗ 4 tầng lắp ghép đựng giáo trình tài liệu", "Kệ cao 1m2 rộng 50cm, để vừa các loại file tài liệu A4 và sách vở ngăn nắp.", 120000, "c1000000-0000-0000-0000-000000000032", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", None),
    ("Gương đứng soi toàn thân có chân gấp viền nhôm", "Kích thước 150cm x 40cm, gương tráng bạc sáng rõ không bị méo hình. Có chân tự đứng vững.", 140000, "c1000000-0000-0000-0000-000000000032", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "7e52f950-c635-4ad8-a2ee-5d18e20dfeae", None),

    # ── 11. XE CỘ & ĐI LẠI (VEHICLE_BIKE & VEHICLE_MOTO) ──
    ("Xe đạp Fixed Gear màu đen nhám khung thép carbon", "Xe đạp nhẹ 8kg, xích líp đạp xuôi ngược trơn tru, tặng kèm quai strap và đèn hậu nhấp nháy.", 850000, "c1000000-0000-0000-0000-000000000041", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", None),
    ("Xe đạp mini Nhật màu xanh ngọc có giỏ sắt lớn", "Xe chuẩn nhật bãi, có khóa càng cua phía sau, đạp nhẹ tênh, đi chợ hay đi học đều tiện.", 550000, "c1000000-0000-0000-0000-000000000041", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000004", "d1000000-0000-0000-0000-000000000002", None),
    ("Xe đạp địa hình Giant ATX 24 tốc độ Shimano", "Bộ đề Shimano bấm xả chính xác, phuộc nhún trước êm ái, lốp gai bám đường chống trượt.", 1450000, "c1000000-0000-0000-0000-000000000041", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", None),
    ("Xe máy Honda Wave Alpha 110cc biển Hà Nội máy nguyên bản", "Xe sinh viên đi giữ gìn, thay nhớt định kỳ mỗi 1500km, ăn xăng siêu ít 1.7L/100km. Giấy tờ chuẩn chỉ.", 9800000, "c1000000-0000-0000-0000-000000000042", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", None),
    ("Mũ bảo hiểm Royal M20 3/4 kính râm chống chói size L", "Mũ chuẩn kiểm định CR, đệm lót tháo giặt được, kính râm đi ban ngày chống chói tốt.", 180000, "c1000000-0000-0000-0000-000000000042", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", None),

    # ── 12. THỜI TRANG & ĐỒNG PHỤC (FASHION) ──
    ("Áo polo đồng phục NEU ĐH Kinh tế Quốc dân size M", "Chất vải cotton cá sấu thoáng mát, logo trường thêu sắc sảo trước ngực. Mặc đúng 2 lần thi môn.", 90000, "c1000000-0000-0000-0000-000000000051", "a1000000-0000-0000-0000-000000000002", "e1000000-0000-0000-0000-000000000003", "d1000000-0000-0000-0000-000000000002", None),
    ("Áo thể dục Đại học Bách Khoa size XL rộng rãi", "Áo thun thể thao thoáng mồ hôi cho các bạn học thể dục điền kinh và bóng rổ.", 70000, "c1000000-0000-0000-0000-000000000051", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", None),
    ("Balo The North Face Surge chống nước đựng vừa laptop 15.6 inch", "Balo ngăn chống sốc riêng biệt, đệm lưng quai đeo trợ lực giảm mỏi vai.", 280000, "c1000000-0000-0000-0000-000000000052", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", None),
    ("Giày Biti's Hunter Street size 41 đen xám đi học", "Đế êm ái, phối màu trung tính dễ phối đồ với quần jeans hay quần tây đi học.", 250000, "c1000000-0000-0000-0000-000000000052", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000001", "d1000000-0000-0000-0000-000000000001", None),

    # ── 13. DỤNG CỤ HỌC TẬP (STATIONERY) ──
    ("Máy tính Casio fx-570VN Plus 2nd Edition chính hãng", "Màn hình rõ nét, phím số nảy, hỗ trợ tính tích phân và số phức. Đầy đủ nắp trượt bảo vệ.", 220000, "c1000000-0000-0000-0000-000000000061", "a1000000-0000-0000-0000-000000000003", None, "b33b69f0-a138-495d-9af1-9f1eece0992a", None),
    ("Bảng vẽ điện tử Wacom One Small CTL-472 kết nối máy tính", "Bút cảm ứng 2048 mức lực nhấn, vẽ sơ đồ tư duy hoặc giải bài tập trực tuyến cực mượt.", 550000, "c1000000-0000-0000-0000-000000000062", "a1000000-0000-0000-0000-000000000004", "e1000000-0000-0000-0000-000000000005", "d1000000-0000-0000-0000-000000000003", None),
    ("Bộ thước kỹ thuật Rotring kèm com-pa chuyên dụng kiến trúc", "Đầy đủ thước chữ T, e-ke vuông 45 và 60 độ, thước cong parabol cho bạn nào vẽ đồ án.", 120000, "c1000000-0000-0000-0000-000000000062", "a1000000-0000-0000-0000-000000000003", None, "b33b69f0-a138-495d-9af1-9f1eece0992a", None),
    ("Đèn học để bàn chống cận Rạng Đông LED 9W đổi 3 màu ánh sáng", "Đèn có chế độ ánh sáng vàng ấm và trắng, chống mỏi mắt khi thức khuya ôn thi đồ án.", 130000, "c1000000-0000-0000-0000-000000000062", "a1000000-0000-0000-0000-000000000001", "e1000000-0000-0000-0000-000000000002", "5fdd68e1-00f2-4b30-9262-a7f93dc4c803", None),
]

# Tự động nhân bản và biến tấu hợp lý để đạt đúng 100 tin đăng độc nhất
listings = []
post_idx = 13
intervals = [
    # Phân bổ từ 30 phút trước lùi dần về 20 ngày trước
    f"{i * 4 + 1} hours" for i in range(1, 101)
]

# Tạo 100 bài đăng
for i in range(100):
    src = raw_data[i % len(raw_data)]
    suffix = f" (Kỳ {2024 if i % 2 == 0 else 2025} - Mã {i+1:03d})" if i >= len(raw_data) else ""
    title = src[0] + suffix
    desc = src[1]
    price = src[2]
    cat_id = src[3]
    school_id = src[4]
    loc_id = src[5]
    seller_id = src[6]
    tb = src[7]

    post_uuid = f"f1000000-0000-0000-0000-{post_idx:012x}"
    interval = intervals[i]
    views = 50 + (i * 17) % 350
    post_idx += 1

    listings.append({
        "id": post_uuid,
        "title": title,
        "description": desc,
        "price": price,
        "cat_id": cat_id,
        "school_id": school_id,
        "loc_id": loc_id,
        "seller_id": seller_id,
        "views": views,
        "interval": interval,
        "tb": tb
    })

print(f"Tổng số bài đăng tạo ra: {len(listings)}")

# Tạo SQL Migration
sql_lines = [
    "-- ==============================================================================",
    "-- 🐘 FLYWAY MIGRATION V5: SEED 100 MARKET POST LISTINGS (FULL DATASET)",
    "-- ==============================================================================",
    ""
]

for p in listings:
    loc_val = f"'{p['loc_id']}'" if p['loc_id'] else "NULL"
    t_clean = p['title'].replace("'", "''")
    d_clean = p['description'].replace("'", "''")
    sql_lines.append(
        f"INSERT INTO market_posts (id, title, description, price, status, seller_id, school_id, category_id, location_id, view_count, version, created_at, updated_at) "
        f"VALUES ('{p['id']}', '{t_clean}', '{d_clean}', {p['price']}, 'ACTIVE', '{p['seller_id']}', '{p['school_id']}', '{p['cat_id']}', {loc_val}, {p['views']}, 0, CURRENT_TIMESTAMP - INTERVAL '{p['interval']}', CURRENT_TIMESTAMP - INTERVAL '{p['interval']}') "
        f"ON CONFLICT (id) DO NOTHING;"
    )
    if p['tb']:
        code, lect, ed = p['tb']
        sql_lines.append(
            f"INSERT INTO textbook_market_post_details (market_post_id, course_code, lecturer_name, edition) "
            f"VALUES ('{p['id']}', '{code}', '{lect}', '{ed}') "
            f"ON CONFLICT (market_post_id) DO NOTHING;"
        )

sql_content = "\n".join(sql_lines)
with open("/home/hung/Documents/SecondHandProject/chosinhvien/backend/src/main/resources/db/migration/V5__seed_100_listings.sql", "w", encoding="utf-8") as f:
    f.write(sql_content)

print("Đã tạo file V5__seed_100_listings.sql thành công!")
