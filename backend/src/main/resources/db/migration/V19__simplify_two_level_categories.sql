-- ==============================================================================
-- FLYWAY MIGRATION V19: SIMPLIFY CATEGORIES TO CLEAN 2-LEVEL HIERARCHY
-- Remap toàn bộ market_posts trước khi dọn node thừa để tuyệt đối không mất bài đăng
-- ==============================================================================

-- 1. Chuẩn hóa tên 6 danh mục gốc (Level 1) cho ngắn gọn, dễ quét
UPDATE categories SET name = 'Giáo trình & Sách học' WHERE code = 'TEXTBOOK';
UPDATE categories SET name = 'Thiết bị điện tử'      WHERE code = 'ELECTRONICS';
UPDATE categories SET name = 'Đồ dùng phòng trọ'     WHERE code = 'HOME_APPLIANCES';
UPDATE categories SET name = 'Xe cộ'                 WHERE code = 'VEHICLES';
UPDATE categories SET name = 'Thời trang & Phụ kiện' WHERE code = 'FASHION';
UPDATE categories SET name = 'Đồ dùng học tập'       WHERE code = 'STATIONERY';

-- 2. Chuẩn hóa tên danh mục con (Level 2) về các nhóm tổng quát, bỏ phân loại quá chi li
-- 2.1 Giáo trình & Sách học
UPDATE categories SET name = 'Đại cương'                 WHERE code = 'TEXTBOOK_GENERAL';
UPDATE categories SET name = 'CNTT & Kỹ thuật'           WHERE code = 'TEXTBOOK_IT';
UPDATE categories SET name = 'Kinh tế & Xã hội'          WHERE code = 'TEXTBOOK_BIZ';
UPDATE categories SET name = 'Ngoại ngữ & Luyện thi'     WHERE code = 'TEXTBOOK_LANG';

-- 2.2 Thiết bị điện tử
UPDATE categories SET name = 'Laptop & PC'               WHERE code = 'ELEC_LAPTOP';
UPDATE categories SET name = 'Điện thoại & Tablet'       WHERE code = 'ELEC_PHONE';
UPDATE categories SET name = 'Phụ kiện & Linh kiện'      WHERE code = 'ELEC_ACCESSORY';

-- 2.3 Đồ dùng phòng trọ
UPDATE categories SET name = 'Đồ nhà bếp'                WHERE code = 'HOME_KITCHEN';
UPDATE categories SET name = 'Bàn ghế & Nội thất'        WHERE code = 'HOME_FURNITURE';
UPDATE categories SET name = 'Đồ gia dụng khác'          WHERE code = 'HOME_COOLING';

-- 2.4 Xe cộ
UPDATE categories SET name = 'Xe đạp & Xe điện'          WHERE code = 'VEHICLE_BIKE';
UPDATE categories SET name = 'Xe máy & Phụ kiện'         WHERE code = 'VEHICLE_MOTO';

-- 2.5 Thời trang & Phụ kiện
UPDATE categories SET name = 'Quần áo'                   WHERE code = 'FASHION_UNIFORM';
UPDATE categories SET name = 'Balo & Túi xách'           WHERE code = 'FASHION_BAG';
INSERT INTO categories (id, code, name, parent_id, is_textbook)
VALUES (
    'c1000000-0000-0000-0000-000000000053',
    'FASHION_SHOES',
    'Giày dép',
    (SELECT id FROM categories WHERE code = 'FASHION'),
    FALSE
)
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name;

-- 2.6 Đồ dùng học tập
UPDATE categories SET name = 'Dụng cụ học tập'           WHERE code = 'STAT_DRAWING';
UPDATE categories SET name = 'Thiết bị hỗ trợ học tập'   WHERE code = 'STAT_CALCULATOR';

-- 3. Gộp TEXTBOOK_ENG -> TEXTBOOK_IT an toàn (remap bài đăng trước, chỉ xóa khi không còn tham chiếu)
UPDATE market_posts
SET category_id = (SELECT id FROM categories WHERE code = 'TEXTBOOK_IT')
WHERE category_id = (SELECT id FROM categories WHERE code = 'TEXTBOOK_ENG')
  AND EXISTS (SELECT 1 FROM categories WHERE code = 'TEXTBOOK_IT');

DELETE FROM categories c
WHERE c.code = 'TEXTBOOK_ENG'
  AND NOT EXISTS (SELECT 1 FROM market_posts mp WHERE mp.category_id = c.id)
  AND NOT EXISTS (SELECT 1 FROM categories child WHERE child.parent_id = c.id);
