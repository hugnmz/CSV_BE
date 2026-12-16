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
import { cn } from '../../lib/utils';

export interface CommunityDirectoryProps {
  onNavigate?: () => void;
  className?: string;
}

export function CommunityDirectory({ onNavigate, className }: CommunityDirectoryProps) {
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

  const { data: schools = [] } = useQuery({
    queryKey: ['schools'],
    queryFn: schoolApi.getAllSchools,
    staleTime: 10 * 60 * 1000,
    enabled: isAuthenticated,
  });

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
      onNavigate?.();
    } catch {
      // Bỏ qua lỗi mạng tạm thời
    } finally {
      setChattingUserId(null);
    }
  };

  return (
    <div className={cn('space-y-4 select-none', className)}>
      <div className="space-y-2">
        <div className="relative flex items-center rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 transition-colors focus-within:border-orange-500 focus-within:bg-white focus-within:ring-2 focus-within:ring-orange-500/15">
          <Search className="mr-2 h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
          <input
            type="text"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            placeholder="Tìm sinh viên..."
            aria-label="Tìm kiếm sinh viên"
            className="w-full bg-transparent text-base sm:text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none"
          />
          {searchInput && (
            <button
              type="button"
              onClick={() => setSearchInput('')}
              aria-label="Xóa từ khóa"
              className="ml-1 rounded-md p-1 text-slate-400 hover:bg-slate-200/70 hover:text-slate-700"
            >
              <X className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
          )}
        </div>

        {schools.length > 0 && (
          <select
            value={selectedSchoolId}
            onChange={(e) => setSelectedSchoolId(e.target.value)}
            aria-label="Lọc theo trường"
            className="min-h-10 w-full rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-base sm:text-xs text-slate-700 transition-colors focus:border-orange-500 focus:bg-white focus:outline-none"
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

      {isSearching ? (
        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <p className="text-xs font-semibold text-slate-500">
              Kết quả ({searchQuery.data?.totalItems ?? 0})
            </p>
            <button
              type="button"
              onClick={() => {
                setSearchInput('');
                setSelectedSchoolId('');
              }}
              className="text-xs font-medium text-orange-600 hover:underline"
            >
              Đặt lại
            </button>
          </div>

          {searchQuery.isLoading ? (
            <div className="flex items-center gap-2 py-2 text-xs text-slate-500">
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
              <span>Đang tìm...</span>
            </div>
          ) : searchResults.length === 0 ? (
            <p className="py-2 text-xs text-slate-500">Không tìm thấy sinh viên phù hợp.</p>
          ) : (
            <div className="space-y-1">
              {searchResults.map((student) => (
                <Link
                  key={student.id}
                  to={`/users/${student.id}`}
                  onClick={onNavigate}
                  className="group flex items-center gap-2.5 rounded-lg p-1.5 -mx-1.5 transition-colors hover:bg-slate-50"
                >
                  <Avatar src={student.avatarUrl} name={student.fullName} size="sm" />
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-1.5">
                      <p className="truncate text-sm font-semibold text-slate-800 group-hover:text-orange-600">
                        {student.fullName}
                      </p>
                      {student.verifiedStudent && <VerifiedBadge />}
                    </div>
                    <p className="truncate text-xs text-slate-500">
                      {student.schoolName || 'Sinh viên'}
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={(e) => void handleQuickChat(e, student.id)}
                    disabled={chattingUserId === student.id}
                    aria-label={`Nhắn tin cho ${student.fullName}`}
                    title="Nhắn tin"
                    className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg text-slate-400 transition-colors hover:bg-orange-50 hover:text-orange-600"
                  >
                    {chattingUserId === student.id ? (
                      <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                    ) : (
                      <MessageCircle className="h-4 w-4" aria-hidden="true" />
                    )}
                  </button>
                </Link>
              ))}
            </div>
          )}
        </div>
      ) : (
        <div className="space-y-2">
          <p className="text-xs font-semibold text-slate-500">Cùng trường ({peers.length})</p>

          {loadingPeers ? (
            <div className="flex items-center gap-2 py-2 text-xs text-slate-500">
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
              <span>Đang tải...</span>
            </div>
          ) : peers.length === 0 ? (
            <p className="py-1 text-xs text-slate-500">Chưa có sinh viên cùng trường.</p>
          ) : (
            <div className="space-y-1">
              {peers.map((student) => (
                <Link
                  key={student.id}
                  to={`/users/${student.id}`}
                  onClick={onNavigate}
                  className="group flex items-center gap-2.5 rounded-lg p-1.5 -mx-1.5 transition-colors hover:bg-slate-50"
                >
                  <Avatar src={student.avatarUrl} name={student.fullName} size="sm" />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-semibold text-slate-800 group-hover:text-orange-600">
                      {student.fullName}
                    </p>
                    <p className="truncate text-xs text-slate-500">
                      {student.schoolName || student.schoolCode || 'Cùng trường'}
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={(e) => void handleQuickChat(e, student.id)}
                    disabled={chattingUserId === student.id}
                    aria-label={`Nhắn tin cho ${student.fullName}`}
                    title="Nhắn tin"
                    className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg text-slate-400 transition-colors hover:bg-orange-50 hover:text-orange-600"
                  >
                    {chattingUserId === student.id ? (
                      <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                    ) : (
                      <MessageCircle className="h-4 w-4" aria-hidden="true" />
                    )}
                  </button>
                </Link>
              ))}

              {hasNextPage && (
                <button
                  type="button"
                  onClick={() => void fetchNextPage()}
                  disabled={isFetchingNextPage}
                  className="mt-2 flex min-h-9 w-full items-center justify-center gap-1 border-t border-slate-100 pt-2 text-xs font-semibold text-orange-600 hover:text-orange-700 disabled:opacity-50"
                >
                  <span>{isFetchingNextPage ? 'Đang tải...' : 'Xem thêm'}</span>
                  <ChevronDown className="h-3.5 w-3.5" aria-hidden="true" />
                </button>
              )}
            </div>
          )}
        </div>
      )}
    </div>
  );
}

export default function CommunitySidebar() {
  return (
    <aside className="w-full rounded-xl border border-slate-200/80 bg-white p-4 shadow-2xs">
      <div className="mb-3.5 flex items-center justify-between border-b border-slate-100 pb-2.5">
        <h2 className="text-xs font-semibold text-slate-500">Cộng đồng</h2>
        <span className="h-2 w-2 rounded-full bg-emerald-500" aria-hidden="true" />
      </div>
      <CommunityDirectory />
    </aside>
  );
}
