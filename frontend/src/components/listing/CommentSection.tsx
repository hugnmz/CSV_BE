import { useState } from 'react';
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Loader2, MessageSquare, Send } from 'lucide-react';
import { Link } from 'react-router-dom';
import { listingApi } from '../../api/listingApi';
import type { CommentItem } from '../../types/listing.types';
import { useAuthStore } from '../../stores/authStore';
import { Avatar } from '../ui';
import CommentNode from './CommentNode';

interface CommentSectionProps {
  listingId: string;
  sellerId: string;
  isLocked: boolean;
}

export default function CommentSection({ listingId, sellerId, isLocked }: CommentSectionProps) {
  const queryClient = useQueryClient();
  const { user: currentUser, isAuthenticated } = useAuthStore();
  const [content, setContent] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const {
    data,
    isLoading,
    hasNextPage,
    isFetchingNextPage,
    fetchNextPage,
  } = useInfiniteQuery({
    queryKey: ['listing-comments', listingId],
    queryFn: ({ pageParam }) => listingApi.getComments(listingId, pageParam, 15),
    initialPageParam: 0,
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.page + 1 : undefined),
    enabled: !!listingId,
  });

  const rootComments: CommentItem[] = data?.pages.flatMap((p) => p.items) ?? [];
  const totalRootCount = data?.pages[0]?.totalItems ?? 0;

  const createMutation = useMutation({
    mutationFn: (text: string) => listingApi.createComment(listingId, text),
    onSuccess: () => {
      setContent('');
      setErrorMsg(null);
      void queryClient.invalidateQueries({ queryKey: ['listing-comments', listingId] });
      void queryClient.invalidateQueries({ queryKey: ['listings'] });
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể gửi bình luận lúc này.';
      setErrorMsg(msg);
    },
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = content.trim();
    if (!trimmed) return;
    createMutation.mutate(trimmed);
  };

  return (
    <section
      id="comments"
      className="bg-white border border-slate-200/80 rounded-2xl p-5 shadow-xs space-y-4 scroll-mt-20"
    >
      <div className="flex items-center justify-between pb-2.5 border-b border-slate-100">
        <h3 className="text-xs font-bold uppercase tracking-wider text-slate-500 flex items-center gap-1.5">
          <MessageSquare className="w-3.5 h-3.5 text-orange-500" />
          <span>Bình luận ({totalRootCount})</span>
        </h3>
      </div>

      {/* Form nhập bình luận gốc */}
      {isLocked ? (
        <p className="text-xs text-amber-700 bg-amber-50 border border-amber-200/70 rounded-xl px-3 py-2">
          Bài đăng đang ẩn — tạm khóa bình luận.
        </p>
      ) : isAuthenticated ? (
        <form onSubmit={handleSubmit} className="space-y-1.5">
          <div className="flex items-center gap-2">
            <Avatar src={currentUser?.avatarUrl} name={currentUser?.fullName ?? 'U'} size="sm" />
            <input
              type="text"
              value={content}
              onChange={(e) => setContent(e.target.value)}
              maxLength={1000}
              placeholder="Viết bình luận..."
              className="flex-1 bg-slate-50 border border-slate-200 focus:bg-white focus:border-orange-500 focus:ring-2 focus:ring-orange-500/10 rounded-xl px-3.5 py-2 text-xs text-slate-900 placeholder:text-slate-400 outline-none transition-all"
            />
            <button
              type="submit"
              disabled={createMutation.isPending || !content.trim()}
              aria-label="Gửi bình luận"
              className="px-3.5 py-2 bg-orange-500 hover:bg-orange-600 disabled:opacity-40 text-white rounded-xl text-xs font-semibold transition-colors flex items-center justify-center cursor-pointer"
            >
              {createMutation.isPending ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Send className="w-3.5 h-3.5" />
              )}
            </button>
          </div>
          {errorMsg && (
            <p role="alert" className="text-[11px] text-rose-600 pl-9">
              {errorMsg}
            </p>
          )}
        </form>
      ) : (
        <p className="text-xs text-slate-500 bg-slate-50 rounded-xl px-3.5 py-2.5">
          <Link to="/login" className="font-semibold text-orange-600 hover:underline">
            Đăng nhập
          </Link>{' '}
          để tham gia bình luận.
        </p>
      )}

      {/* Danh sách bình luận tầng 0 */}
      <div className="space-y-4">
        {isLoading ? (
          <div className="flex items-center gap-2 text-xs text-slate-400 py-3">
            <Loader2 className="w-4 h-4 animate-spin" />
            <span>Đang tải bình luận...</span>
          </div>
        ) : rootComments.length === 0 ? (
          <p className="text-xs text-slate-400 py-2">Chưa có bình luận nào.</p>
        ) : (
          <>
            {rootComments.map((cm) => (
              <CommentNode
                key={cm.id}
                listingId={listingId}
                sellerId={sellerId}
                comment={cm}
                isLocked={isLocked}
              />
            ))}

            {hasNextPage && (
              <button
                type="button"
                disabled={isFetchingNextPage}
                onClick={() => void fetchNextPage()}
                className="w-full py-2 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-semibold text-slate-600 transition-colors cursor-pointer disabled:opacity-50"
              >
                {isFetchingNextPage ? 'Đang tải thêm...' : 'Xem thêm bình luận'}
              </button>
            )}
          </>
        )}
      </div>
    </section>
  );
}
