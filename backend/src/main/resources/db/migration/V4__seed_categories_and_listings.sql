-- ==============================================================================
-- 🐘 FLYWAY MIGRATION V4: SEED CATEGORIES, SUBCATEGORIES & SAMPLE MARKET POSTS
-- Chợ Sinh Viên (chosinhvien) - Retro Typewriter / University Stationery Theme
-- ==============================================================================

-- 1. CẬP NHẬT TRƯỜNG HỌC CHO CÁC TÀI KHOẢN ĐÃ CÓ (NẾU ĐANG NULL)
UPDATE users SET school_id = 'a1000000-0000-0000-0000-000000000001' WHERE email = 'lalala123hung@gmail.com' AND school_id IS NULL;
UPDATE users SET school_id = 'a1000000-0000-0000-0000-000000000002' WHERE email = 'ngiap9701@gmail.com' AND school_id IS NULL;
UPDATE users SET school_id = 'a1000000-0000-0000-0000-000000000003' WHERE email = 'chillguyso28@gmail.com' AND school_id IS NULL;

-- 2. TẠO CÁC TÀI KHOẢN SINH VIÊN MẪU (DÙNG HEX DIGITS HỢP LỆ CHO UUID)
INSERT INTO users (id, email, full_name, avatar_url, reputation_score, verified_student, status, school_id) VALUES
('d1000000-0000-0000-0000-000000000001', 'minhquan.hust@chosinhvien.vn', 'Nguyễn Minh Quân', 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=150', 4.9, TRUE, 'ACTIVE', 'a1000000-0000-0000-0000-000000000001'),
('d1000000-0000-0000-0000-000000000002', 'lantrinh.neu@chosinhvien.vn', 'Trần Lan Trinh', 'https://images.unsplash.com/photo-1517841905240-472988babdf9?w=150', 5.0, TRUE, 'ACTIVE', 'a1000000-0000-0000-0000-000000000002'),
('d1000000-0000-0000-0000-000000000003', 'hoangnam.uet@chosinhvien.vn', 'Lê Hoàng Nam', 'https://images.unsplash.com/photo-1539571696357-5a69c17a67c6?w=150', 4.8, TRUE, 'ACTIVE', 'a1000000-0000-0000-0000-000000000004'),
('5fdd68e1-00f2-4b30-9262-a7f93dc4c803', 'lalala123hung@gmail.com', 'Mạnh Hùng', 'https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=150', 4.9, TRUE, 'ACTIVE', 'a1000000-0000-0000-0000-000000000001'),
('7e52f950-c635-4ad8-a2ee-5d18e20dfeae', 'ngiap9701@gmail.com', 'Ngô Giáp', 'https://images.unsplash.com/photo-1570295999919-56ceb5ecca61?w=150', 4.7, TRUE, 'ACTIVE', 'a1000000-0000-0000-0000-000000000002'),
('b33b69f0-a138-495d-9af1-9f1eece0992a', 'chillguyso28@gmail.com', 'Chill Guy', 'https://images.unsplash.com/photo-1527980965255-d3b416303d12?w=150', 4.8, TRUE, 'ACTIVE', 'a1000000-0000-0000-0000-000000000003')
ON CONFLICT (id) DO NOTHING;

INSERT INTO user_roles (user_id, role_id) VALUES
('d1000000-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111'),
('d1000000-0000-0000-0000-000000000002', '11111111-1111-1111-1111-111111111111'),
('d1000000-0000-0000-0000-000000000003', '11111111-1111-1111-1111-111111111111'),
('5fdd68e1-00f2-4b30-9262-a7f93dc4c803', '11111111-1111-1111-1111-111111111111'),
('7e52f950-c635-4ad8-a2ee-5d18e20dfeae', '11111111-1111-1111-1111-111111111111'),
('b33b69f0-a138-495d-9af1-9f1eece0992a', '11111111-1111-1111-1111-111111111111')
ON CONFLICT (user_id, role_id) DO NOTHING;

-- 3. ĐỒNG BỘ UUID CHUẨN CHO DANH MỤC CON GIÁO TRÌNH V2 VÀ BỔ SUNG GỐC & CON
UPDATE categories SET id = 'bde73f1b-e901-4284-88f5-f6865c05ded7' WHERE code = 'TEXTBOOK_IT';
UPDATE categories SET id = 'bcada086-fd5a-48d4-a4d4-d1d090e2884e' WHERE code = 'TEXTBOOK_BIZ';
UPDATE categories SET id = 'a2035241-4725-4713-a999-c671078126a0' WHERE code = 'TEXTBOOK_LANG';

INSERT INTO categories (id, code, name, is_textbook, icon_url) VALUES
('c1000000-0000-0000-0000-000000000006', 'STATIONERY', 'Đồ dùng học tập & Kỹ thuật', FALSE, '/icons/stationery.svg')
ON CONFLICT (code) DO NOTHING;

-- 3.1 Subcategories của Giáo trình (c1000000-0000-0000-0000-000000000001)
INSERT INTO categories (id, code, name, parent_id, is_textbook) VALUES
('c1000000-0000-0000-0000-000000000014', 'TEXTBOOK_GENERAL', 'Giáo trình Đại cương (Toán, Lý, Triết)', 'c1000000-0000-0000-0000-000000000001', TRUE),
('c1000000-0000-0000-0000-000000000015', 'TEXTBOOK_ENG', 'Giáo trình Kỹ thuật & Công nghệ', 'c1000000-0000-0000-0000-000000000001', TRUE)
ON CONFLICT (code) DO NOTHING;

-- 3.2 Subcategories của Thiết bị điện tử (c1000000-0000-0000-0000-000000000002)
INSERT INTO categories (id, code, name, parent_id, is_textbook) VALUES
('c1000000-0000-0000-0000-000000000021', 'ELEC_LAPTOP', 'Laptop & Máy tính để bàn', 'c1000000-0000-0000-0000-000000000002', FALSE),
('c1000000-0000-0000-0000-000000000022', 'ELEC_PHONE', 'Điện thoại & Máy tính bảng', 'c1000000-0000-0000-0000-000000000002', FALSE),
('c1000000-0000-0000-0000-000000000023', 'ELEC_ACCESSORY', 'Chuột, Phím, Tai nghe & Màn hình', 'c1000000-0000-0000-0000-000000000002', FALSE)
ON CONFLICT (code) DO NOTHING;

-- 3.3 Subcategories của Đồ gia dụng phòng trọ (c1000000-0000-0000-0000-000000000003)
INSERT INTO categories (id, code, name, parent_id, is_textbook) VALUES
('c1000000-0000-0000-0000-000000000031', 'HOME_KITCHEN', 'Nồi cơm, Bếp từ & Đồ nấu ăn', 'c1000000-0000-0000-0000-000000000003', FALSE),
('c1000000-0000-0000-0000-000000000032', 'HOME_FURNITURE', 'Bàn học, Ghế xoay & Giá sách', 'c1000000-0000-0000-0000-000000000003', FALSE),
('c1000000-0000-0000-0000-000000000033', 'HOME_COOLING', 'Quạt điện, Đệm & Đồ sinh hoạt', 'c1000000-0000-0000-0000-000000000003', FALSE)
ON CONFLICT (code) DO NOTHING;

-- 3.4 Subcategories của Xe cộ (c1000000-0000-0000-0000-000000000004)
INSERT INTO categories (id, code, name, parent_id, is_textbook) VALUES
('c1000000-0000-0000-0000-000000000041', 'VEHICLE_BIKE', 'Xe đạp & Xe đạp điện', 'c1000000-0000-0000-0000-000000000004', FALSE),
('c1000000-0000-0000-0000-000000000042', 'VEHICLE_MOTO', 'Xe máy & Phụ kiện xe', 'c1000000-0000-0000-0000-000000000004', FALSE)
ON CONFLICT (code) DO NOTHING;

-- 3.5 Subcategories của Thời trang & Đồng phục (c1000000-0000-0000-0000-000000000005)
INSERT INTO categories (id, code, name, parent_id, is_textbook) VALUES
('c1000000-0000-0000-0000-000000000051', 'FASHION_UNIFORM', 'Áo đồng phục & Áo thể dục trường', 'c1000000-0000-0000-0000-000000000005', FALSE),
('c1000000-0000-0000-0000-000000000052', 'FASHION_BAG', 'Balo, Cặp laptop & Giày dép', 'c1000000-0000-0000-0000-000000000005', FALSE)
ON CONFLICT (code) DO NOTHING;

-- 3.6 Subcategories của Đồ dùng học tập (c1000000-0000-0000-0000-000000000006)
INSERT INTO categories (id, code, name, parent_id, is_textbook) VALUES
('c1000000-0000-0000-0000-000000000061', 'STAT_CALCULATOR', 'Máy tính bỏ túi Casio', 'c1000000-0000-0000-0000-000000000006', FALSE),
('c1000000-0000-0000-0000-000000000062', 'STAT_DRAWING', 'Thước vẽ & Dụng cụ kỹ thuật', 'c1000000-0000-0000-0000-000000000006', FALSE)
ON CONFLICT (code) DO NOTHING;

-- 4. BỔ SUNG ĐỊA ĐIỂM GIAO DỊCH (LOCATIONS - DÙNG PREFIX e1...)
INSERT INTO locations (id, school_id, name, address) VALUES
('e1000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000001', 'Thư viện Tạ Quang Bửu', 'Đại học Bách Khoa Hà Nội'),
('e1000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000001', 'KTX Bách Khoa (Khu B10)', 'Khu KTX ĐH Bách Khoa Hà Nội'),
('e1000000-0000-0000-0000-000000000003', 'a1000000-0000-0000-0000-000000000002', 'Tòa nhà Thế Kỷ', 'Đại học Kinh tế Quốc dân'),
('e1000000-0000-0000-0000-000000000004', 'a1000000-0000-0000-0000-000000000002', 'KTX NEU (Trần Đại Nghĩa)', 'KTX Đại học Kinh tế Quốc dân'),
('e1000000-0000-0000-0000-000000000005', 'a1000000-0000-0000-0000-000000000004', 'Nhà E3 - ĐH Công nghệ', '144 Xuân Thủy, Cầu Giấy, Hà Nội')
ON CONFLICT (id) DO NOTHING;

-- 5. SEED DANH SÁCH BÀI ĐĂNG (MARKET_POSTS - DÙNG PREFIX f1...)
-- Cung cấp 12 bài đăng sinh viên phong phú, đầy đủ thể loại, phân bổ mốc thời gian createdAt khác nhau để test Cursor
INSERT INTO market_posts (id, title, description, price, status, seller_id, school_id, category_id, location_id, view_count, version, created_at, updated_at) VALUES
-- Bài 1: Giáo trình CNTT Bách Khoa
('f1000000-0000-0000-0000-000000000001',
 'Giáo trình Cấu trúc Dữ liệu & Giải thuật (Thầy Hùng biên soạn)',
 'Sách photo bìa kiếng còn rất mới, có ghi chú giải thuật đồ thị và cây AVL ở chương 4. Pass lại cho anh em K68 học kỳ này. Giao dịch trực tiếp tại Thư viện Tạ Quang Bửu.',
 45000.00, 'ACTIVE',
 'd1000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000001',
 (SELECT id FROM categories WHERE code = 'TEXTBOOK_IT'), 'e1000000-0000-0000-0000-000000000001',
 184, 0, CURRENT_TIMESTAMP - INTERVAL '1 hour', CURRENT_TIMESTAMP - INTERVAL '1 hour'),

-- Bài 2: Giáo trình Đại cương Giải tích 1
('f1000000-0000-0000-0000-000000000002',
 'Giáo trình Giải tích 1 & Tuyển tập đề thi có lời giải',
 'Trọn bộ 2 quyển Giải tích 1 lý thuyết + bài tập có lời giải. Đã bọc decal, không rách trang nào. Tặng kèm tập đề thi giữa kỳ và cuối kỳ các năm trước.',
 50000.00, 'ACTIVE',
 COALESCE((SELECT id FROM users WHERE email = 'lalala123hung@gmail.com'), '5fdd68e1-00f2-4b30-9262-a7f93dc4c803'), 'a1000000-0000-0000-0000-000000000001',
 'c1000000-0000-0000-0000-000000000014', 'e1000000-0000-0000-0000-000000000002',
 230, 0, CURRENT_TIMESTAMP - INTERVAL '2 hours', CURRENT_TIMESTAMP - INTERVAL '2 hours'),

-- Bài 3: Cần mua Giáo trình Triết học Mác - Lênin (Tin CẦN MUA - giá 0)
('f1000000-0000-0000-0000-000000000003',
 '[CẦN MUA] Giáo trình Triết học Mác - Lênin (Bộ GD&ĐT)',
 'Mình cần tìm mua gấp bản mới nhất của Bộ GD&ĐT để ôn thi tuần sau. Bạn nào học xong kỳ trước không dùng nữa pass lại cho mình nhé, khu vực Bách Kinh Xây mình qua lấy ngay.',
 0.00, 'ACTIVE',
 'd1000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000002',
 'c1000000-0000-0000-0000-000000000014', 'e1000000-0000-0000-0000-000000000003',
 96, 0, CURRENT_TIMESTAMP - INTERVAL '3 hours', CURRENT_TIMESTAMP - INTERVAL '3 hours'),

-- Bài 4: Laptop ThinkPad T480s cho sinh viên
('f1000000-0000-0000-0000-000000000004',
 'Thanh lý ThinkPad T480s i5/16GB/256GB pin 4h gõ phím cực êm',
 'Máy mình dùng làm đồ án tốt nghiệp xong giờ muốn nâng cấp lên máy bàn. Bàn phím gõ êm vô địch, màn hình IPS sáng đẹp, đã dán skin bảo vệ. Phù hợp cho bạn nào học CNTT hoặc văn phòng.',
 5200000.00, 'ACTIVE',
 'd1000000-0000-0000-0000-000000000003', 'a1000000-0000-0000-0000-000000000004',
 'c1000000-0000-0000-0000-000000000021', 'e1000000-0000-0000-0000-000000000005',
 412, 0, CURRENT_TIMESTAMP - INTERVAL '5 hours', CURRENT_TIMESTAMP - INTERVAL '5 hours'),

-- Bài 5: Màn hình phụ Dell cắm code
('f1000000-0000-0000-0000-000000000005',
 'Màn hình phụ Dell 24 inch IPS 75Hz (Fullbox chân xoay dọc)',
 'Màn hình phụ chuyên cắm thêm code, màu sắc chuẩn, không điểm chết, chân đế nâng hạ xoay dọc được. Đầy đủ cáp nguồn và cáp HDMI đi kèm.',
 1650000.00, 'ACTIVE',
 COALESCE((SELECT id FROM users WHERE email = 'lalala123hung@gmail.com'), '5fdd68e1-00f2-4b30-9262-a7f93dc4c803'), 'a1000000-0000-0000-0000-000000000001',
 'c1000000-0000-0000-0000-000000000023', 'e1000000-0000-0000-0000-000000000001',
 189, 0, CURRENT_TIMESTAMP - INTERVAL '7 hours', CURRENT_TIMESTAMP - INTERVAL '7 hours'),

-- Bài 6: Đồ nấu ăn phòng trọ NEU
('f1000000-0000-0000-0000-000000000006',
 'Combo Nồi cơm điện Sunhouse 1.2L + Bếp từ đơn tặng kèm chảo',
 'Dọn phòng trọ về quê nên pass lại combo nấu nướng cho bạn tân sinh viên. Bếp dùng tốt, phím cảm ứng nhạy, nồi chống dính còn nguyên.',
 280000.00, 'ACTIVE',
 'd1000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000002',
 'c1000000-0000-0000-0000-000000000031', 'e1000000-0000-0000-0000-000000000004',
 305, 0, CURRENT_TIMESTAMP - INTERVAL '10 hours', CURRENT_TIMESTAMP - INTERVAL '10 hours'),

-- Bài 7: Xe đạp thể thao Asama
('f1000000-0000-0000-0000-000000000007',
 'Xe đạp thể thao Asama màu xám, phanh líp hoạt động trơn tru',
 'Xe mình mua đi học từ KTX sang trường, có lắp thêm giỏ xe và khóa dây. Lốp mới thay tháng trước, đạp nhẹ và êm. Xem xe tại KTX Bách Khoa.',
 650000.00, 'ACTIVE',
 'd1000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000001',
 'c1000000-0000-0000-0000-000000000041', 'e1000000-0000-0000-0000-000000000002',
 240, 0, CURRENT_TIMESTAMP - INTERVAL '14 hours', CURRENT_TIMESTAMP - INTERVAL '14 hours'),

-- Bài 8: Máy tính Casio 580VN X
('f1000000-0000-0000-0000-000000000008',
 'Máy tính Casio fx-580VN X chính hãng Bitex (Chưa bong tem)',
 'Dùng qua kỳ thi ĐH và các môn đại cương giờ không dùng đến nữa. Phím số rõ nét, giải phương trình 4 ẩn và ma trận cực nhanh.',
 350000.00, 'ACTIVE',
 COALESCE((SELECT id FROM users WHERE email = 'chillguyso28@gmail.com'), 'b33b69f0-a138-495d-9af1-9f1eece0992a'), 'a1000000-0000-0000-0000-000000000003',
 'c1000000-0000-0000-0000-000000000061', NULL,
 178, 0, CURRENT_TIMESTAMP - INTERVAL '18 hours', CURRENT_TIMESTAMP - INTERVAL '18 hours'),

-- Bài 9: Giáo trình Kinh tế Vi mô & Vĩ mô
('f1000000-0000-0000-0000-000000000009',
 'Giáo trình Kinh tế Vi mô & Vĩ mô (ĐH Kinh tế Quốc dân)',
 'Sách chuẩn của NXB Đại học Kinh tế Quốc dân, có tóm tắt công thức và sơ đồ tư duy bằng giấy note dán kèm bên trong.',
 60000.00, 'ACTIVE',
 'd1000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000002',
 (SELECT id FROM categories WHERE code = 'TEXTBOOK_BIZ'), 'e1000000-0000-0000-0000-000000000003',
 142, 0, CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP - INTERVAL '1 day'),

-- Bài 10: Trọn bộ Cambridge IELTS
('f1000000-0000-0000-0000-000000000010',
 'Trọn bộ Cambridge IELTS 15-18 + Bản giải chi tiết (Có file Audio)',
 'Bộ 4 cuốn luyện đề IELTS, sách photo giấy dày chống lóa, chưa viết bút mực. Quét mã QR ở bìa sau là tải được trọn bộ Audio nghe.',
 120000.00, 'ACTIVE',
 COALESCE((SELECT id FROM users WHERE email = 'ngiap9701@gmail.com'), '7e52f950-c635-4ad8-a2ee-5d18e20dfeae'), 'a1000000-0000-0000-0000-000000000002',
 (SELECT id FROM categories WHERE code = 'TEXTBOOK_LANG'), 'e1000000-0000-0000-0000-000000000003',
 320, 0, CURRENT_TIMESTAMP - INTERVAL '2 days', CURRENT_TIMESTAMP - INTERVAL '2 days'),

-- Bài 11: Áo khoác gió Bách Khoa
('f1000000-0000-0000-0000-000000000011',
 'Áo khoác gió đồng phục Bách Khoa size L mới 98%',
 'Áo gió 2 lớp ấm áp, logo trường in sắc nét trước ngực. Mình chỉ mặc vài lần dịp đầu khóa, giờ để tủ không dùng nên pass lại.',
 150000.00, 'ACTIVE',
 'd1000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000001',
 'c1000000-0000-0000-0000-000000000051', 'e1000000-0000-0000-0000-000000000001',
 210, 0, CURRENT_TIMESTAMP - INTERVAL '3 days', CURRENT_TIMESTAMP - INTERVAL '3 days'),

-- Bài 12: Bàn học gấp gọn sinh viên
('f1000000-0000-0000-0000-000000000012',
 'Bàn học gấp gọn gỗ ép + Ghế bệt lười tựa lưng 5 cấp độ',
 'Bàn có khe cắm iPad và chỗ để cốc nước, chân bàn có đệm mút chống trượt. Ghế tựa êm ái ngồi học bài hoặc đọc sách không bị mỏi lưng.',
 190000.00, 'ACTIVE',
 COALESCE((SELECT id FROM users WHERE email = 'lalala123hung@gmail.com'), '5fdd68e1-00f2-4b30-9262-a7f93dc4c803'), 'a1000000-0000-0000-0000-000000000001',
 'c1000000-0000-0000-0000-000000000032', 'e1000000-0000-0000-0000-000000000002',
 165, 0, CURRENT_TIMESTAMP - INTERVAL '4 days', CURRENT_TIMESTAMP - INTERVAL '4 days')
ON CONFLICT (id) DO NOTHING;

-- 6. CHI TIẾT GIÁO TRÌNH (TEXTBOOK_MARKET_POST_DETAILS - Ràng buộc BR-06)
INSERT INTO textbook_market_post_details (market_post_id, course_code, lecturer_name, edition) VALUES
('f1000000-0000-0000-0000-000000000001', 'IT3011', 'TS. Nguyễn Văn Hùng', 'Tái bản 2024'),
('f1000000-0000-0000-0000-000000000002', 'MI1111', 'Bộ môn Toán Ứng dụng', 'Bản chuẩn 2023'),
('f1000000-0000-0000-0000-000000000003', 'LLNL1105', 'Bộ Giáo dục & Đào tạo', 'Tái bản 2023'),
('f1000000-0000-0000-0000-000000000009', 'ECON1101', 'PGS.TS Nguyễn Văn Dũng', 'Tái bản 2024'),
('f1000000-0000-0000-0000-000000000010', 'ENG201', 'Cambridge Assessment English', 'Bản in 2023')
ON CONFLICT (market_post_id) DO NOTHING;
