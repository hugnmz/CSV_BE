// ─── Enums ───────────────────────────────────────────────────────────────────
export type MarketPostStatus = 'DRAFT' | 'ACTIVE' | 'SOLD' | 'HIDDEN' | 'DELETED';

// ─── Listing Summary (dùng cho Feed / danh sách) ─────────────────────────────
export interface MarketPostSummary {
  id: string;
  title: string;
  description: string;
  price: number;
  status: MarketPostStatus;
  thumbnailUrl: string | null;
  createdAt: string;
  viewCount: number;
  commentCount: number;
  sellerId: string;
  sellerName: string;
  sellerAvatarUrl: string | null;
  sellerReputationScore: number;
  schoolName: string | null;
  categoryName: string | null;
  isTextbook: boolean;
  courseCode: string | null;
  originalPrice?: number;
  condition?: string;
  isWanted?: boolean;
}

// ─── Listing Detail (dùng cho SC-13 — trang chi tiết tin đăng) ───────────────
export interface SellerSummary {
  id: string;
  fullName: string;
  avatarUrl: string | null;
  reputationScore: number;
  verifiedStudent: boolean;
}

export interface MediaAsset {
  id: string;
  url: string;
  thumbnailUrl?: string | null;
  mediaType?: 'IMAGE' | 'VIDEO' | 'FILE';
  originalName: string;
  mimeType: string;
  fileSize?: number;
  width?: number | null;
  height?: number | null;
  durationMs?: number | null;
}

export interface TextbookDetail {
  courseCode: string | null;
  lecturerName: string | null;
  edition: string | null;
}

export interface MarketPostDetail {
  id: string;
  title: string;
  description: string;
  price: number;
  status: MarketPostStatus;
  viewCount: number;
  version: number;
  createdAt: string;
  updatedAt: string;
  seller: SellerSummary;
  category: { id: string; name: string; code: string; isTextbook: boolean };
  location: { id: string; name: string; address: string } | null;
  mediaAssets: MediaAsset[];
  textbookDetail: TextbookDetail | null;
}

// ─── Danh mục (Category) ─────────────────────────────────────────────────────
export interface CategoryItem {
  id: string;
  code: string;
  name: string;
  parentId: string | null;
  isTextbook: boolean;
  iconUrl: string | null;
  children?: CategoryItem[];
}

// ─── Bộ lọc tìm kiếm tin đăng ────────────────────────────────────────────────
export interface MarketPostFilter {
  keyword?: string;
  categoryId?: string;
  schoolId?: string;
  locationId?: string;
  minPrice?: number;
  maxPrice?: number;
  courseCode?: string;
  status?: MarketPostStatus;
  cursor?: string;
  limit?: number;
  sortBy?: string;
  sortDirection?: 'ASC' | 'DESC';
}

// ─── Phân trang Cursor (Infinite Scroll) ─────────────────────────────────────
export interface CursorPageResponse<T> {
  content: T[];
  nextCursor: string | null;
  hasNext: boolean;
  pageSize: number;
}

// ─── Bình luận (Comment) ─────────────────────────────────────────────────────
export interface CommentAuthor {
  id: string;
  fullName: string;
  avatarUrl: string | null;
}

export interface CommentItem {
  id: string;
  marketPostId: string;
  author: CommentAuthor;
  content: string | null;
  parentId: string | null;
  depth: number;
  replyToCommentId: string | null;
  replyToAuthor: CommentAuthor | null;
  replyCount: number;
  isDeleted: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface CommentDeleteResult {
  id: string;
  hasReplies: boolean;
}

export interface UpdateListingPayload {
  title: string;
  description: string;
  price: number;
  version: number;
  locationId?: string | null;
  mediaAssetIds?: string[];
  textbookDetail?: {
    courseCode?: string;
    lecturerName?: string;
    edition?: string;
  };
}