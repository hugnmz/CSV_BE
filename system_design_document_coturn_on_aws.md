# Tài Liệu Đặc Tả Thiết Kế Hệ Thống (SDD)

## Hệ Thống Máy Chủ STUN/TURN (Coturn) cho WebRTC trên AWS

* **Tên miền dịch vụ:** `turn.hungnm.id.vn`

* **Nền tảng hạ tầng:** Amazon Web Services (AWS) – Region `ap-southeast-1` (Singapore)

* **Trạng thái:** Production-Ready

* **Ngày lập tài liệu:** 08/12/2026

## 1. Tổng Quan & Mục Tiêu Thiết Kế

### 1.1. Mục đích

Xây dựng một máy chủ trung chuyển (STUN/TURN/TURNS) độc lập, ổn định và bảo mật để hỗ trợ thiết lập kết nối ngang hàng (P2P) và chuyển tiếp luồng âm thanh/video (Media Relay) cho các ứng dụng WebRTC khi người dùng nằm sau NAT đối xứng (Symmetric NAT) hoặc tường lửa mạng khắt khe.

### 1.2. Yêu cầu phi chức năng (Non-Functional Requirements)

* **Độ trễ thấp (Low Latency):** Đặt máy chủ tại vùng Singapore (`ap-southeast-1`) nhằm đảm bảo độ trễ (RTT) tối ưu (\~70–80 ms) cho người dùng tại Việt Nam và Đông Nam Á.

* **Bảo mật (Security):** Không sử dụng mật khẩu tĩnh trên Client; áp dụng cơ chế xác thực theo thời gian (Time-Limited Credentials), mã hóa TLS (TURNS), chống tấn công SSRF vào mạng nội bộ AWS và giới hạn băng thông chống lạm dụng.

* **Tối ưu chi phí (Cost-Efficiency):** Sử dụng cấu hình máy chủ gọn nhẹ (`t3.micro`), quản lý DNS miễn phí qua Cloudflare và giám sát chặt chẽ lưu lượng Data Transfer Out qua CloudWatch.

## 2. Kiến Trúc Tổng Thể Hệ Thống

### 2.1. Sơ đồ kiến trúc (Architecture Diagram)

```
+-------------------+          1. Yêu cầu Token (HTTPS/JWT)         +-----------------------+
|   WebRTC Client   | --------------------------------------------> |    Backend Server     |
| (Web / Mobile App)| <-------------------------------------------- | (Lưu static-secret)   |
+-------------------+      2. Trả về username + HMAC password       +-----------------------+
         |
         | 3. Kết nối STUN/TURN (UDP/TCP 3478) hoặc TURNS (TLS 5349)
         |    DNS: turn.hungnm.id.vn ---> Cloudflare DNS (DNS Only - Grey Cloud)
         v
+===========================================================================================+
|                           AWS Cloud - Region: ap-southeast-1                              |
|  +-------------------------------------------------------------------------------------+  |
|  | Security Group: coturn-sg (Mở: 22, 80, 3478 TCP/UDP, 5349 TCP/UDP, 49152-65535 UDP) |  |
|  |                                                                                     |  |
|  |   +-----------------------------------------------------------------------------+   |  |
|  |   | Elastic IP: 18.136.159.20  <==== NAT 1-1 ====>  Private IP: 172.31.37.54    |   |  |
|  |   |                                                                             |   |  |
|  |   |  EC2 Instance: coturn-server (t3.micro | Ubuntu 24.04 LTS | EBS 8 GiB)      |   |  |
|  |   |   - Service: coturn (systemd, user: turnserver)                             |   |  |
|  |   |   - SSL/TLS: Let's Encrypt + Certbot Auto-Renew Hook                        |   |  |
|  |   +-----------------------------------------------------------------------------+   |  |
|  +-------------------------------------------------------------------------------------+  |
|                                            |                                              |
|                                            | Metrics (NetworkOut, CPU)                    |
|                                            v                                              |
|                          +------------------------------------+                           |
|                          | Amazon CloudWatch Alarm + AWS SNS  | ---> Email Cảnh Báo       |
|                          +------------------------------------+                           |
+===========================================================================================+

```

### 2.2. Luồng hoạt động (Data & Signaling Flow)

1. **Cấp quyền (Authentication):** Trước khi bắt đầu cuộc gọi, Client gọi API từ Backend. Backend sử dụng `static-auth-secret` để sinh cặp `username` (có gắn thời điểm hết hạn) và `credential` (mã băm HMAC-SHA1).

2. **Thu thập lộ trình (ICE Gathering):** Client gửi yêu cầu lên `turn.hungnm.id.vn` qua cổng `3478` (UDP/TCP) hoặc `5349` (TLS) kèm cặp thông tin xác thực.

3. **Ưu tiên kết nối:**

   * Trình duyệt luôn ưu tiên kết nối trực tiếp theo thứ tự: `host` (cùng LAN) $\rightarrow$ `srflx` (STUN đục lỗ NAT, không tốn băng thông AWS).

   * Chỉ khi kết nối P2P thất bại, lưu lượng media mới đi qua `relay` (TURN Allocation) sử dụng dải cổng động `49152–65535` trên EC2.

## 3. Chi Tiết Hạ Tầng & Mạng (Infrastructure & Networking)

### 3.1. Tài nguyên AWS

| Thành phần | Thông số cấu hình | Ghi chú | 
| ----- | ----- | ----- | 
| **Region** | `ap-southeast-1` (Singapore) | Tối ưu đường truyền về Việt Nam | 
| **EC2 Instance** | `t3.micro` (2 vCPU, 1 GiB RAM) | Tên: `coturn-server` | 
| **Hệ điều hành** | Ubuntu 24.04 LTS | Quản trị qua SSH Key Pair (`corturn-vpc.pem`) | 
| **Lưu trữ (EBS)** | 8 GiB `gp3` / `gp2` | Chứa OS, cấu hình Coturn và chứng chỉ SSL | 
| **Private IP** | `172.31.37.54` | Địa chỉ nội bộ trong VPC | 
| **Public IP (EIP)** | `18.136.159.20` | IP tĩnh gắn cố định (NAT 1-1 với Private IP) | 

### 3.2. Cấu hình DNS (Cloudflare)

* **Bản ghi:** `A` Record

* **Name:** `turn` (tạo thành `turn.hungnm.id.vn`)

* **Target:** `18.136.159.20`

* **Proxy Status:** **DNS Only (Tắt đám mây cam)**. *Lý do:* Cloudflare Proxy chỉ hỗ trợ lưu lượng HTTP/HTTPS; bật Proxy sẽ chặn toàn bộ giao thức STUN/TURN và dải cổng UDP.

### 3.3. Tường lửa (Security Group: `coturn-sg`)

| Giao thức | Cổng (Port) | Nguồn (Source) | Mục đích | 
| ----- | ----- | ----- | ----- | 
| **TCP** | `22` | IP quản trị / `0.0.0.0/0` | Truy cập SSH quản trị máy chủ | 
| **TCP** | `80` | `0.0.0.0/0` | Xác minh HTTP-01 Challenge cho Certbot (Let's Encrypt) | 
| **TCP / UDP** | `3478` | `0.0.0.0/0` | Cổng lắng nghe STUN và TURN tiêu chuẩn | 
| **TCP / UDP** | `5349` | `0.0.0.0/0` | Cổng lắng nghe TURNS (mã hóa TLS/DTLS) | 
| **UDP** | `49152–65535` | `0.0.0.0/0` | Dải cổng động cấp phát cho các phiên chuyển tiếp (Relay) | 

## 4. Thiết Kế Cấu Hình & Bảo Mật (Security Architecture)

### 4.1. Cơ chế xác thực tạm thời (`use-auth-secret`)

Hệ thống loại bỏ hoàn toàn mật khẩu tĩnh để tránh rủi ro bị lộ qua mã nguồn Frontend:

* **Quy tắc sinh `username`:** `<Unix_Timestamp_Het_Han>:<User_ID>` (khuyến nghị thời gian sống TTL từ **300 đến 600 giây**).

* **Quy tắc sinh `credential`:**
  

  $$
  \text{credential} = \text{Base64}\big(\text{HMAC-SHA1}(\text{key}=\text{static\_auth\_secret},\ \text{data}=\text{username})\big)
  $$

* Coturn tự xác thực nội bộ bằng `static-auth-secret` mà không cần truy vấn cơ sở dữ liệu ngoài.

### 4.2. Chứng chỉ SSL/TLS & Tự động gia hạn

* **Nhà cung cấp:** Let's Encrypt (cấp qua `certbot --standalone`).

* **Xử lý phân quyền:** Dịch vụ `coturn` chạy dưới user hệ thống `turnserver` (không có quyền `root` để đọc `/etc/letsencrypt/live/`).

* **Deploy Hook (`/etc/letsencrypt/renewal-hooks/deploy/coturn.sh`):** Tự động thực thi sau mỗi chu kỳ gia hạn (60 ngày) để sao chép `fullchain.pem` và `privkey.pem` sang `/etc/coturn/certs/`, gán quyền sở hữu `turnserver:turnserver`, đặt quyền đọc `600` cho private key và khởi động lại `coturn`.

* **Giao thức mã hóa:** Vô hiệu hóa các chuẩn cũ không an toàn (`no-tlsv1`, `no-tlsv1_1`), chỉ chấp nhận TLSv1.2+.

### 4.3. Phòng thủ chống lạm dụng & SSRF (`/etc/turnserver.conf`)

```
# Kết nối & Định danh
listening-port=3478
tls-listening-port=5349
fingerprint
realm=turn.hungnm.id.vn
external-ip=18.136.159.20/172.31.37.54
min-port=49152
max-port=65535

# Xác thực động
lt-cred-mech
use-auth-secret
static-auth-secret=<64_HEX_SECRET_KEY>

# Mã hóa TLS
cert=/etc/coturn/certs/fullchain.pem
pkey=/etc/coturn/certs/privkey.pem
no-cli
no-tlsv1
no-tlsv1_1

# Giới hạn tài nguyên (Chống lạm dụng băng thông)
user-quota=10
total-quota=100
max-bps=300000

# Chống tấn công SSRF vào mạng nội bộ VPC & AWS EC2 Metadata
no-loopback-peers
no-multicast-peers
denied-peer-ip=10.0.0.0-10.255.255.255
denied-peer-ip=172.16.0.0-172.31.255.255
denied-peer-ip=192.168.0.0-192.168.255.255
denied-peer-ip=169.254.0.0-169.254.255.255

```

## 5. Giám Sát, Chi Phí & Vận Hành (Operations)

### 5.1. Giám sát & Cảnh báo (Monitoring)

* **Chỉ số trọng tâm:** `NetworkOut` (Data Transfer Out) trên Amazon CloudWatch — yếu tố quyết định chi phí thực tế của máy chủ TURN (\~\$0.12/GB tại Singapore).

* **CloudWatch Alarm (`coturn-high-network-out`):** Kích hoạt khi tổng `NetworkOut` vượt quá **1 GB/giờ** (`1073741824` bytes), tự động gửi cảnh báo qua **Amazon SNS** tới email quản trị.

### 5.2. Quản lý chi phí khi tạm ngưng sử dụng

* **Stop Instance (Giữ Elastic IP):** Ngừng tính phí EC2 Compute (\~\$7–8/tháng); chỉ tốn \~$4.30–$4.45/tháng (EBS 8 GiB + Elastic IP) và được trừ vào gói AWS Credits. Khi bật lại (`Start`), không cần cấu hình lại.

* **Tối ưu tối đa (Release Elastic IP):** Nếu tạm ngưng dài hạn, giải phóng Elastic IP để giảm chi phí xuống chỉ còn \~\$0.64–$0.80/tháng (EBS). Khi bật lại cần cập nhật IP mới trên Cloudflare DNS và dòng `external-ip` trong `/etc/turnserver.conf`.

### 5.3. Kiểm thử & Khắc phục sự cố (Verification)

* **Kiểm tra trạng thái dịch vụ:** `sudo systemctl status coturn` và `sudo ss -tulnp | grep turnserver`.

* **Kiểm tra chứng chỉ TLS:** `openssl s_client -connect turn.hungnm.id.vn:5349 -servername turn.hungnm.id.vn`.

* **Kiểm tra gia hạn SSL:** `sudo certbot renew --dry-run`.

* **Kiểm tra WebRTC End-to-End:** Sử dụng công cụ Trickle ICE với token tạm; xác nhận thu thập được `srflx` (STUN) và `relay` (TURN/TURNS) với địa chỉ `18.136.159.20`.

## 6. Đặc Tả Tích Hợp Ứng Dụng (Client Configuration)

Cấu trúc `RTCPeerConnection` tiêu chuẩn phía Frontend sau khi nhận `username` và `credential` từ Backend API:

```
const peerConnection = new RTCPeerConnection({
  iceServers: [
    {
      urls: [
        "stun:turn.hungnm.id.vn:3478",
        "turn:turn.hungnm.id.vn:3478?transport=udp",
        "turn:turn.hungnm.id.vn:3478?transport=tcp",
        "turns:turn.hungnm.id.vn:5349?transport=tcp"
      ],
      username: "<TURN_USER_FROM_BACKEND>",
      credential: "<TURN_PASS_FROM_BACKEND>"
    }
  ]
});

```