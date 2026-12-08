-- ==============================================================================
-- 🐘 FLYWAY MIGRATION V2: SEED INITIAL DATA — CHỢ SINH VIÊN (chosinhvien)
-- ==============================================================================

-- 1. SEED ROLES
INSERT INTO roles (id, code, name, description) VALUES
('11111111-1111-1111-1111-111111111111', 'USER',  'Người dùng', 'Người dùng thông thường: đăng tin, chat, đánh giá, báo cáo'),
('33333333-3333-3333-3333-333333333333', 'ADMIN', 'Quản trị viên', 'Toàn quyền: duyệt báo cáo, duyệt thẻ SV, ẩn tin bất kỳ, khóa tài khoản');

-- 2. SEED PERMISSIONS
INSERT INTO permissions (id, code, name, description) VALUES
-- Quyền của USER thông thường
(uuid_generate_v4(), 'LISTING_CREATE',  'Đăng tin mới',              'Quyền đăng tin trao đổi sản phẩm'),
(uuid_generate_v4(), 'LISTING_EDIT',    'Chỉnh sửa tin của mình',    'Quyền chỉnh sửa tin đăng cá nhân'),
(uuid_generate_v4(), 'LISTING_DELETE',  'Xóa tin của mình',          'Quyền ẩn hoặc xóa tin đăng của mình'),
(uuid_generate_v4(), 'CHAT_SEND',       'Gửi tin nhắn',              'Quyền gửi tin nhắn trò chuyện'),
(uuid_generate_v4(), 'REVIEW_CREATE',   'Đánh giá đối tác',          'Quyền gửi đánh giá uy tín sau giao dịch'),
(uuid_generate_v4(), 'REPORT_CREATE',   'Tạo báo cáo vi phạm',       'Quyền báo cáo vi phạm'),
(uuid_generate_v4(), 'COMMENT_CREATE',  'Đăng bình luận',            'Quyền bình luận công khai trên tin đăng'),
-- Quyền chỉ dành cho ADMIN
(uuid_generate_v4(), 'ADMIN_MODERATE_REPORTS',   'Xử lý báo cáo',            'Quyền duyệt và xử lý các báo cáo vi phạm'),
(uuid_generate_v4(), 'ADMIN_VERIFY_STUDENT',     'Duyệt thẻ sinh viên',      'Quyền duyệt/từ chối yêu cầu xác thực thẻ sinh viên'),
(uuid_generate_v4(), 'ADMIN_HIDE_ANY_LISTING',   'Ẩn tin đăng bất kỳ',       'Quyền ẩn hoặc xóa tin đăng của bất kỳ người dùng nào'),
(uuid_generate_v4(), 'ADMIN_MANAGE_USERS',       'Quản lý người dùng',        'Quyền khóa/mở tài khoản người dùng');

-- Gán quyền USER thông thường cho role USER
INSERT INTO role_permissions (role_id, permission_id)
SELECT '11111111-1111-1111-1111-111111111111', id
FROM permissions
WHERE code IN ('LISTING_CREATE', 'LISTING_EDIT', 'LISTING_DELETE',
               'CHAT_SEND', 'REVIEW_CREATE', 'REPORT_CREATE', 'COMMENT_CREATE');

-- Gán TOÀN BỘ quyền cho ADMIN
INSERT INTO role_permissions (role_id, permission_id)
SELECT '33333333-3333-3333-3333-333333333333', id FROM permissions;

-- 3. SEED DANH MỤC SẢN PHẨM (CATEGORIES)
INSERT INTO categories (id, code, name, is_textbook, icon_url) VALUES
('c1000000-0000-0000-0000-000000000001', 'TEXTBOOK', 'Giáo trình & Sách học', TRUE, '/icons/textbook.svg'),
('c1000000-0000-0000-0000-000000000002', 'ELECTRONICS', 'Thiết bị điện tử (Laptop, ĐT...)', FALSE, '/icons/electronics.svg'),
('c1000000-0000-0000-0000-000000000003', 'HOME_APPLIANCES', 'Đồ gia dụng & Phòng trọ', FALSE, '/icons/home.svg'),
('c1000000-0000-0000-0000-000000000004', 'VEHICLES', 'Xe đạp & Xe máy', FALSE, '/icons/vehicles.svg'),
('c1000000-0000-0000-0000-000000000005', 'FASHION', 'Thời trang & Phụ kiện', FALSE, '/icons/fashion.svg');

-- Danh mục con của Giáo trình
INSERT INTO categories (id, code, name, parent_id, is_textbook) VALUES
(uuid_generate_v4(), 'TEXTBOOK_IT', 'Giáo trình Công nghệ thông tin', 'c1000000-0000-0000-0000-000000000001', TRUE),
(uuid_generate_v4(), 'TEXTBOOK_BIZ', 'Giáo trình Kinh tế & Quản trị', 'c1000000-0000-0000-0000-000000000001', TRUE),
(uuid_generate_v4(), 'TEXTBOOK_LANG', 'Sách Ngoại ngữ & Luyện thi', 'c1000000-0000-0000-0000-000000000001', TRUE);

-- 4. SEED DANH SÁCH TRƯỜNG ĐẠI HỌC (SCHOOLS)
INSERT INTO schools (id, code, name, logo_url) VALUES
('a1000000-0000-0000-0000-000000000001', 'HUST', 'Đại học Bách Khoa Hà Nội', '/logos/hust.png'),
('a1000000-0000-0000-0000-000000000002', 'NEU', 'Đại học Kinh tế Quốc dân', '/logos/neu.png'),
('a1000000-0000-0000-0000-000000000003', 'NUCE', 'Đại học Xây dựng Hà Nội', '/logos/nuce.png'),
('a1000000-0000-0000-0000-000000000004', 'VNU_UET', 'Trường ĐH Công nghệ - ĐHQGHN', '/logos/uet.png'),
('a1000000-0000-0000-0000-000000000005', 'FTU', 'Đại học Ngoại thương', '/logos/ftu.png');

-- Địa điểm giao dịch mặc định cho Bách Khoa
INSERT INTO locations (id, school_id, name, address) VALUES
(uuid_generate_v4(), 'a1000000-0000-0000-0000-000000000001', 'Cổng Trần Đại Nghĩa', 'Đại học Bách Khoa Hà Nội'),
(uuid_generate_v4(), 'a1000000-0000-0000-0000-000000000001', 'Thư viện Tạ Quang Bửu', 'Đại học Bách Khoa Hà Nội');
