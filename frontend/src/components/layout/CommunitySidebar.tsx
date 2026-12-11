import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { ChevronDown, Loader2, MessageCircle, Search, X } from 'lucide-react';
import { schoolApi } from '../../api/schoolApi';
import type { PeerUser } from '../../api/schoolApi';
import { accountApi } from '../../api/accountApi';
import { chatApi } from '../../api/chatApi';
import { useAuthStore } from '../../stores/authStore';
import { useChatStore } from '../../stores/chatStore';
import { Avatar, VerifiedBadge } from '../ui';

export default function CommunitySidebar() {
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const { openChat } = useChatStore();

  const [searchInput, setSearchInput] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [selectedSchoolId, setSelectedSchoolId] = useState('');
  const [chattingUserId, setChattingUserId] = useState<string | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => setDebouncedQuery(searchInput.trim()), 300);
    return () => clearTimeout(timer);
  }, [searchInput]);

  const isSearching = debouncedQuery.length > 0 || selectedSchoolId.length > 0;

  // Danh sách trường cho bộ lọc gọn
  const { data: schools = [] } = useQuery({
    queryKey: ['schools'],
    queryFn: schoolApi.getAllSchools,
    staleTime: 10 * 60 * 1000,
    enabled: isAuthenticated,
  });

  // Tìm kiếm sinh viên (PostgreSQL unaccent + pg_trgm)
  const searchQuery = useQuery({
    queryKey: ['user-search', debouncedQuery, selectedSchoolId],
    queryFn: ({ signal }) =>
      accountApi.searchUsers(
        { q: debouncedQuery || undefined, schoolId: selectedSchoolId || undefined, page: 0, size: 8 },
        signal,
      ),
    enabled: isAuthenticated && isSearching,
    staleTime: 30_000,
  });

  // Danh sách đồng môn mặc định khi chưa tìm kiếm
  const {
    data: peersData,
    fetchNextPage,
    hasNextPage,
    isFetchingNextPage,
    isLoading: loadingPeers,
  } = useInfiniteQuery({
    queryKey: ['myPeers'],
    queryFn: ({ pageParam }) => schoolApi.getMyPeers(pageParam, 5),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.nextCursor ?? undefined : undefined),
    enabled: isAuthenticated && !isSearching,
  });

  const peers: PeerUser[] = peersData?.pages.flatMap((page) => page.content) ?? [];
  const searchResults = searchQuery.data?.items ?? [];

  const handleQuickChat = async (e: React.MouseEvent, targetUserId: string) => {
    e.preventDefault();
    e.stopPropagation();
    if (chattingUserId) return;
    try {
      setChattingUserId(targetUserId);
      const conversation = await chatApi.getOrCreateConversation({ partnerId: targetUserId });
      openChat(conversation);
    } catch {
      // Bỏ qua lỗi mạng tạm thời
    } finally {
      setChattingUserId(null);
    }
  };

  return (
    <aside className="w-64 flex-shrink-0 font-sans h-full overflow-y-auto pb-6 select-none pr-1">
      <div className="bg-white border border-slate-200/80 rounded-2xl p-4 shadow-xs space-y-3.5">
        {/* Tiêu đề */}
        <div className="flex items-center justify-between pb-2 border-b border-slate-100">
          <h3 className="font-bold text-slate-900 text-xs uppercase tracking-wider">
            Kết nối cộng đồng
          </h3>
          <span className="w-2 h-2 rounded-full bg-emerald-500" aria-hidden="true" />
        </div>

        {/* Tìm kiếm sinh viên + Lọc trường */}
        <div className="space-y-2">
          <div className="relative flex items-center bg-slate-50 border border-slate-200 focus-within:bg-white focus-within:border-orange-400 focus-within:ring-2 focus-within:ring-orange-500/10 rounded-xl px-2.5 py-1.5 transition-all">
            <Search className="w-3.5 h-3.5 text-slate-400 mr-1.5 flex-shrink-0" />
            <input
              type="text"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              placeholder="Tìm sinh viên..."
              aria-label="Tìm kiếm sinh viên"
              className="w-full bg-transparent text-xs text-slate-900 placeholder:text-slate-400 outline-none"
            />
            {searchInput && (
              <button
                type="button"
                onClick={() => setSearchInput('')}
                aria-label="Xóa từ khóa"
                className="text-slate-400 hover:text-slate-600 p-0.5 cursor-pointer"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>

          {schools.length > 0 && (
            <select
              value={selectedSchoolId}
              onChange={(e) => setSelectedSchoolId(e.target.value)}
              aria-label="Lọc theo trường"
              className="w-full bg-slate-50 border border-slate-200 focus:bg-white focus:border-orange-400 rounded-xl px-2.5 py-1.5 text-[11px] text-slate-600 outline-none cursor-pointer"
            >
              <option value="">Tất cả trường</option>
              {schools.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </select>
          )}
        </div>

        {/* Kết quả tìm kiếm HOẶC Đồng môn */}
        {isSearching ? (
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <p className="text-[11px] font-bold text-slate-400 uppercase tracking-wider">
                Kết quả ({searchQuery.data?.totalItems ?? 0})
              </p>
              <button
                type="button"
                onClick={() => {
                  setSearchInput('');
                  setSelectedSchoolId('');
                }}
                className="text-[11px] text-orange-600 hover:underline cursor-pointer"
              >
                Đặt lại
              </button>
            </div>

            {searchQuery.isLoading ? (
              <div className="flex items-center gap-1.5 text-xs text-slate-400 py-2">
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
                <span>Đang tìm...</span>
              </div>
            ) : searchResults.length === 0 ? (
              <p className="text-xs text-slate-400 py-2">Không tìm thấy sinh viên phù hợp.</p>
            ) : (
              <div className="space-y-1">
                {searchResults.map((student) => (
                  <Link
                    key={student.id}
                    to={`/users/${student.id}`}
                    className="flex items-center gap-2.5 p-1.5 -mx-1.5 rounded-xl hover:bg-slate-50 transition-colors group"
                  >
                    <Avatar src={student.avatarUrl} name={student.fullName} size="sm" />
                    <div className="min-w-0 flex-1 leading-tight">
                      <div className="flex items-center gap-1">
                        <p className="text-xs font-semibold text-slate-800 truncate group-hover:text-orange-600 transition-colors">
                          {student.fullName}
                        </p>
                        {student.verifiedStudent && <VerifiedBadge />}
                      </div>
                      <p className="text-[10px] text-slate-400 truncate">
                        {student.schoolName || 'Sinh viên'}
                      </p>
                    </div>
                    <button
                      type="button"
                      onClick={(e) => void handleQuickChat(e, student.id)}
                      disabled={chattingUserId === student.id}
                      aria-label={`Nhắn tin cho ${student.fullName}`}
                      title="Nhắn tin"
                      className="p-1.5 rounded-lg text-slate-400 hover:text-orange-600 hover:bg-orange-50 transition-colors cursor-pointer flex-shrink-0"
                    >
                      {chattingUserId === student.id ? (
                        <Loader2 className="w-3.5 h-3.5 animate-spin" />
                      ) : (
                        <MessageCircle className="w-3.5 h-3.5" />
                      )}
                    </button>
                  </Link>
                ))}
              </div>
            )}
          </div>
        ) : (
          <div className="space-y-2">
            <p className="text-[11px] font-bold text-slate-400 uppercase tracking-wider">
              Đồng môn ({peers.length})
            </p>

            {loadingPeers ? (
              <div className="flex items-center gap-1.5 text-xs text-slate-400 py-2">
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
                <span>Đang tải...</span>
              </div>
            ) : peers.length === 0 ? (
              <p className="text-xs text-slate-400 py-1">Chưa có đồng môn cùng trường.</p>
            ) : (
              <div className="space-y-1">
                {peers.map((student) => (
                  <Link
                    key={student.id}
                    to={`/users/${student.id}`}
                    className="flex items-center gap-2.5 p-1.5 -mx-1.5 rounded-xl hover:bg-slate-50 transition-colors group"
                  >
                    <Avatar src={student.avatarUrl} name={student.fullName} size="sm" />
                    <div className="leading-tight truncate flex-1">
                      <p className="text-xs font-semibold text-slate-800 truncate group-hover:text-orange-600 transition-colors">
                        {student.fullName}
                      </p>
                      <p className="text-[10px] text-slate-400 truncate">
                        {student.schoolName || student.schoolCode || 'Cùng trường'}
                      </p>
                    </div>
                    <button
                      type="button"
                      onClick={(e) => void handleQuickChat(e, student.id)}
                      disabled={chattingUserId === student.id}
                      aria-label={`Nhắn tin cho ${student.fullName}`}
                      title="Nhắn tin"
                      className="p-1.5 rounded-lg text-slate-400 hover:text-orange-600 hover:bg-orange-50 transition-colors cursor-pointer flex-shrink-0"
                    >
                      {chattingUserId === student.id ? (
                        <Loader2 className="w-3.5 h-3.5 animate-spin" />
                      ) : (
                        <MessageCircle className="w-3.5 h-3.5" />
                      )}
                    </button>
                  </Link>
                ))}

                {hasNextPage && (
                  <button
                    type="button"
                    onClick={() => void fetchNextPage()}
                    disabled={isFetchingNextPage}
                    className="w-full mt-2 pt-2 border-t border-slate-100 text-[11px] font-semibold text-orange-600 hover:text-orange-700 flex items-center justify-center gap-1 cursor-pointer disabled:opacity-50"
                  >
                    <span>{isFetchingNextPage ? 'Đang tải...' : 'Xem thêm'}</span>
                    <ChevronDown className="w-3 h-3" />
                  </button>
                )}
              </div>
            )}
          </div>
        )}
      </div>
    </aside>
  );
}
