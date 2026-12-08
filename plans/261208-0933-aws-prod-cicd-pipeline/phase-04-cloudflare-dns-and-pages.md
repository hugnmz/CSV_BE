---
title: "Phase 4: Cloudflare DNS & Cloudflare Pages"
status: todo
---

# Phase 4: Cloudflare DNS & Cloudflare Pages

## Overview

Cấu hình tên miền trên Cloudflare (`hungnm.id.vn`), chứng chỉ Cloudflare Origin Certificate cho Caddy trên EC2, khởi tạo dự án Cloudflare Pages phục vụ Frontend (`$0`, zero-downtime) và cập nhật cấu hình Google OAuth cho domain production.

## Requirements

- [ ] DNS Cloudflare định tuyến đúng 3 subdomain: `chosinhvien.hungnm.id.vn` (Cloudflare Pages, Proxied), `api.hungnm.id.vn` (`18.136.159.20`, Proxied + WebSockets ON), `turn.hungnm.id.vn` (`18.136.159.20`, **DNS Only / Grey Cloud**).
- [ ] Cloudflare SSL/TLS chạy chế độ **Full (Strict)** với Origin Certificate cài vào `/etc/caddy/certs/` trên EC2.
- [ ] Dự án Cloudflare Pages dùng chế độ Direct Upload (deploy qua GitHub Actions `wrangler`) để đồng bộ tuyệt đối với cổng duyệt `production` của pipeline CD.
- [ ] Google Cloud Console OAuth chấp nhận origin và callback URL của `https://chosinhvien.hungnm.id.vn`.

## Files to Create / Modify

- No repo code files required (cấu hình hạ tầng Cloudflare & Google Cloud Console; credentials đưa vào GitHub Environment `production` secrets ở Phase 5).

## Implementation Steps

1. **Cấu hình Cloudflare DNS (`hungnm.id.vn`):**
   - `chosinhvien` → CNAME/Pages target do Cloudflare Pages cấp (Proxy Status: **Proxied**).
   - `api` → `A` record trỏ tới `18.136.159.20` (Proxy Status: **Proxied / Đám mây cam**).
   - `turn` → `A` record trỏ tới `18.136.159.20` (Proxy Status: **DNS Only / Đám mây xám** — giữ nguyên để không chặn STUN/TURN UDP & TLS).
   - Trong Cloudflare Dashboard → **Network**: bật **WebSockets** (`ON`) để `/ws` STOMP hoạt động qua proxy.
   - Trong **SSL/TLS → Overview**: chọn **Full (Strict)**.
2. **Tạo và cài Cloudflare Origin Certificate:**
   - Trong **SSL/TLS → Origin Server → Create Certificate**, tạo chứng chỉ 15 năm cho `api.hungnm.id.vn` (hoặc `*.hungnm.id.vn`).
   - Lưu cert và private key lên EC2 qua SSM Session Manager tại `/etc/caddy/certs/origin.pem` và `/etc/caddy/certs/origin.key` (`chmod 600` cho private key).
3. **Khởi tạo Cloudflare Pages Project (`chosinhvien`):**
   - Tạo project `chosinhvien` trên Cloudflare Pages theo mode **Direct Upload** (không nối Git auto-deploy trực tiếp để mọi bản phát hành đều phải đi qua cổng Approve của GitHub Environment `production`).
   - Gắn Custom Domain `chosinhvien.hungnm.id.vn` và đợi chứng chỉ Edge SSL kích hoạt.
   - Tạo Scoped Cloudflare API Token chỉ có quyền `Account → Cloudflare Pages → Edit`; lưu `CLOUDFLARE_API_TOKEN` và `CLOUDFLARE_ACCOUNT_ID` vào GitHub Environment `production` secrets (Phase 5).
4. **Cập nhật Google Cloud Console OAuth:**
   - Authorized JavaScript origins: thêm `https://chosinhvien.hungnm.id.vn`.
   - Authorized redirect URIs: thêm `https://chosinhvien.hungnm.id.vn/auth/callback`.

## Todo

- [ ] Cấu hình DNS `chosinhvien.`, `api.` (Proxied) và kiểm tra giữ nguyên `turn.` (DNS Only)
- [ ] Bật Cloudflare WebSockets và chế độ SSL Full (Strict)
- [ ] Tạo Cloudflare Origin Certificate và cài vào `/etc/caddy/certs/` trên EC2
- [ ] Tạo Cloudflare Pages project `chosinhvien`, gắn custom domain và tạo Scoped API Token
- [ ] Cập nhật Google Cloud Console OAuth origin & redirect URI production

## Success Criteria

- `https://chosinhvien.hungnm.id.vn` phân giải qua Cloudflare với SSL hợp lệ.
- `https://api.hungnm.id.vn` định tuyến tới Caddy EC2 qua Full (Strict) TLS và trả `404` cho `/actuator/health` từ Internet.
- `dig +short turn.hungnm.id.vn` trả thẳng IP `18.136.159.20` (không qua IP proxy Cloudflare).
