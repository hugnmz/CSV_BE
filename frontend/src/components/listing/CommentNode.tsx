import { useState } from 'react';
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { CornerDownRight, Loader2, Pencil, Send, Trash2, X } from 'lucide-react';
import { listingApi } from '../../api/listingApi';
import type { CommentItem } from '../../types/listing.types';
import { useAuthStore } from '../../stores/authStore';
import { Avatar } from '../ui';
import { UserHoverCard } from '../common/UserHoverCard';

interface CommentNodeProps {
  listingId: string;
  sellerId: string;
  comment: CommentItem;
  isLocked: boolean;
  onReplyCreated?: (parentId: string) => void;
  onMutated?: () => void;
}

function formatRelativeTime(dateStr: string): string {
  const diff = Date.now() - new Date(dateStr).getTime();
  const minutes = Math.floor(diff / 60_000);
  if (minutes < 1) return 'Vừa xong';
  if (minutes < 60) return `${minutes} phút`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} giờ`;
  const days = Math.floor(hours / 24);
  if (days < 30) return `${days} ngày`;
  return new Date(dateStr).toLocaleDateString('vi-VN');
}

export default function CommentNode({
  listingId,
  sellerId,
  comment,
  isLocked,
  onReplyCreated,
  onMutated,
}: CommentNodeProps) {
  const queryClient = useQueryClient();
  const { user: currentUser, isAuthenticated } = useAuthStore();

  const [expanded, setExpanded] = useState(false);
  const [replyOpen, setReplyOpen] = useState(false);
  const [replyText, setReplyText] = useState('');
  const [editing, setEditing] = useState(false);
  const [editText, setEditText] = useState(comment.content ?? '');
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  const isAuthor = !!currentUser && currentUser.id === comment.author.id;
  const isPostOwner = !!currentUser && currentUser.id === sellerId;
  const canDelete = isAuthor || isPostOwner;
  const isSeller = comment.author.id === sellerId;
  const isEdited =
    !comment.isDeleted &&
    new Date(comment.updatedAt).getTime() - new Date(comment.createdAt).getTime() > 2000;

  // Lazy-load con trực tiếp chỉ khi người dùng bấm mở nhánh
  const repliesQuery = useInfiniteQuery({
    queryKey: ['comment-replies', listingId, comment.id],
    queryFn: ({ pageParam }) => listingApi.getCommentReplies(listingId, comment.id, pageParam, 10),
    initialPageParam: 0,
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.page + 1 : undefined),
    enabled: expanded && comment.depth < 2,
  });

  const replies: CommentItem[] = repliesQuery.data?.pages.flatMap((p) => p.items) ?? [];
  const totalLoadedReplies = replies.length;

  const replyMutation = useMutation({
    mutationFn: (text: string) => listingApi.createComment(listingId, text, comment.id),
    onSuccess: (created) => {
      setLocalError(null);
      setReplyText('');
      setReplyOpen(false);
      // Tầng 0/1: mở nhánh của chính node này; tầng 2: refresh nhánh tầng 2 của cha tầng 1
      const targetParentId = created.parentId ?? comment.id;
      if (comment.depth < 2) {
        setExpanded(true);
      }
      void queryClient.invalidateQueries({
        queryKey: ['comment-replies', listingId, targetParentId],
      });
      void queryClient.invalidateQueries({ queryKey: ['listing-comments', listingId] });
      onReplyCreated?.(targetParentId);
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể gửi phản hồi.';
      setLocalError(msg);
    },
  });

  const editMutation = useMutation({
    mutationFn: (text: string) => listingApi.updateComment(listingId, comment.id, text),
    onSuccess: () => {
      setLocalError(null);
      setEditing(false);
      void queryClient.invalidateQueries({ queryKey: ['listing-comments', listingId] });
      if (comment.parentId) {
        void queryClient.invalidateQueries({
          queryKey: ['comment-replies', listingId, comment.parentId],
        });
      }
      onMutated?.();
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể sửa bình luận.';
      setLocalError(msg);
    },
  });

  const deleteMutation = useMutation({
    mutationFn: () => listingApi.deleteComment(listingId, comment.id),
    onSuccess: () => {
      setConfirmDelete(false);
      void queryClient.invalidateQueries({ queryKey: ['listing-comments', listingId] });
      if (comment.parentId) {
        void queryClient.invalidateQueries({
          queryKey: ['comment-replies', listingId, comment.parentId],
        });
      }
      onMutated?.();
    },
    onError: (err: unknown) => {
      setConfirmDelete(false);
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể xóa bình luận.';
      setLocalError(msg);
    },
  });

  const handleSubmitReply = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = replyText.trim();
    if (!trimmed) return;
    replyMutation.mutate(trimmed);
  };

  const handleSubmitEdit = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = editText.trim();
    if (!trimmed) return;
    editMutation.mutate(trimmed);
  };

  const replyCount = Math.max(comment.replyCount, totalLoadedReplies);

  return (
    <div className="space-y-2">
      <div className="flex items-start gap-2.5">
        {/* Avatar */}
        {comment.isDeleted ? (
          <div className="w-7 h-7 rounded-full bg-slate-100 border border-slate-200 flex-shrink-0 mt-0.5" />
        ) : (
          <UserHoverCard
            userId={comment.author.id}
            userName={comment.author.fullName}
            avatarUrl={comment.author.avatarUrl}
          >
            <Avatar
              src={comment.author.avatarUrl}
              name={comment.author.fullName}
              size="sm"
              className="mt-0.5 cursor-pointer"
            />
          </UserHoverCard>
        )}

        {/* Nội dung + Hành động */}
        <div className="flex-1 min-w-0">
          {comment.isDeleted ? (
            <div className="inline-block rounded-2xl bg-slate-50 border border-slate-200/70 px-3 py-2 text-xs text-slate-400 italic">
              Bình luận này đã bị xóa
            </div>
          ) : editing ? (
            <form onSubmit={handleSubmitEdit} className="space-y-1.5">
              <textarea
                value={editText}
                onChange={(e) => setEditText(e.target.value)}
                rows={2}
                maxLength={1000}
                autoFocus
                className="w-full bg-white border border-orange-400 focus:ring-2 focus:ring-orange-500/15 rounded-xl px-3 py-2 text-xs text-slate-900 outline-none resize-none"
              />
              <div className="flex items-center gap-2">
                <button
                  type="submit"
                  disabled={editMutation.isPending || !editText.trim()}
                  className="px-3 py-1 rounded-lg bg-orange-500 hover:bg-orange-600 text-white text-[11px] font-semibold cursor-pointer disabled:opacity-50"
                >
                  {editMutation.isPending ? 'Đang lưu...' : 'Lưu'}
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setEditing(false);
                    setEditText(comment.content ?? '');
                  }}
                  className="px-2.5 py-1 rounded-lg text-slate-500 hover:bg-slate-100 text-[11px] font-medium cursor-pointer"
                >
                  Hủy
                </button>
              </div>
            </form>
          ) : (
            <>
              <div className="inline-block max-w-full rounded-2xl bg-slate-100/80 px-3.5 py-2">
                <div className="flex items-center gap-1.5 flex-wrap">
                  <UserHoverCard
                    userId={comment.author.id}
                    userName={comment.author.fullName}
                    avatarUrl={comment.author.avatarUrl}
                  >
                    <span className="text-xs font-semibold text-slate-900 hover:text-orange-600 transition-colors cursor-pointer">
                      {comment.author.fullName}
                    </span>
                  </UserHoverCard>
                  {isSeller && (
                    <span className="px-1.5 py-0.5 rounded-md bg-orange-100 text-orange-700 text-[10px] font-semibold">
                      Người bán
                    </span>
                  )}
                </div>
                <p className="text-xs text-slate-700 leading-relaxed whitespace-pre-wrap break-words mt-0.5">
                  {comment.replyToAuthor && (
                    <span className="font-semibold text-blue-600 mr-1">
                      @{comment.replyToAuthor.fullName}
                    </span>
                  )}
                  {comment.content}
                </p>
              </div>

              {/* Thanh hành động nhỏ gọn */}
              <div className="flex items-center gap-3 mt-1 ml-2 text-[11px] text-slate-500">
                <span className="text-slate-400">{formatRelativeTime(comment.createdAt)}</span>
                {isEdited && <span className="text-slate-400">· Đã sửa</span>}

                {isAuthenticated && !isLocked && (
                  <button
                    type="button"
                    onClick={() => {
                      setReplyOpen((v) => !v);
                      setLocalError(null);
                    }}
                    className="font-semibold hover:text-orange-600 transition-colors cursor-pointer"
                  >
                    Trả lời
                  </button>
                )}

                {isAuthor && !isLocked && (
                  <button
                    type="button"
                    onClick={() => {
                      setEditing(true);
                      setEditText(comment.content ?? '');
                      setLocalError(null);
                    }}
                    className="inline-flex items-center gap-0.5 hover:text-slate-800 transition-colors cursor-pointer"
                    aria-label="Sửa bình luận"
                  >
                    <Pencil className="w-3 h-3" />
                    <span>Sửa</span>
                  </button>
                )}

                {canDelete && !confirmDelete && (
                  <button
                    type="button"
                    onClick={() => setConfirmDelete(true)}
                    className="inline-flex items-center gap-0.5 hover:text-rose-600 transition-colors cursor-pointer"
                    aria-label="Xóa bình luận"
                  >
                    <Trash2 className="w-3 h-3" />
                    <span>Xóa</span>
                  </button>
                )}

                {confirmDelete && (
                  <span className="inline-flex items-center gap-1.5 text-rose-600 font-medium">
                    <span>Xóa?</span>
                    <button
                      type="button"
                      disabled={deleteMutation.isPending}
                      onClick={() => deleteMutation.mutate()}
                      className="underline font-semibold cursor-pointer disabled:opacity-50"
                    >
                      Có
                    </button>
                    <button
                      type="button"
                      onClick={() => setConfirmDelete(false)}
                      className="text-slate-500 hover:text-slate-700 cursor-pointer"
                    >
                      Không
                    </button>
                  </span>
                )}
              </div>
            </>
          )}

          {localError && (
            <p role="alert" className="text-[11px] text-rose-600 mt-1 ml-2">
              {localError}
            </p>
          )}

          {/* Ô trả lời inline */}
          {replyOpen && !isLocked && (
            <form onSubmit={handleSubmitReply} className="mt-2 flex items-center gap-2">
              <div className="flex-1 flex items-center bg-white border border-slate-200 focus-within:border-orange-500 focus-within:ring-2 focus-within:ring-orange-500/10 rounded-xl px-3 py-1.5">
                <span className="text-[11px] font-semibold text-blue-600 mr-1.5 flex-shrink-0">
                  @{comment.author.fullName}
                </span>
                <input
                  type="text"
                  value={replyText}
                  onChange={(e) => setReplyText(e.target.value)}
                  maxLength={1000}
                  autoFocus
                  placeholder="Viết phản hồi..."
                  className="flex-1 min-w-0 bg-transparent text-xs text-slate-900 placeholder:text-slate-400 outline-none"
                />
                <button
                  type="button"
                  onClick={() => {
                    setReplyOpen(false);
                    setReplyText('');
                  }}
                  aria-label="Hủy trả lời"
                  className="text-slate-400 hover:text-slate-600 p-0.5 cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
              <button
                type="submit"
                disabled={replyMutation.isPending || !replyText.trim()}
                aria-label="Gửi phản hồi"
                className="p-2 rounded-xl bg-orange-500 hover:bg-orange-600 text-white disabled:opacity-40 cursor-pointer transition-colors"
              >
                {replyMutation.isPending ? (
                  <Loader2 className="w-3.5 h-3.5 animate-spin" />
                ) : (
                  <Send className="w-3.5 h-3.5" />
                )}
              </button>
            </form>
          )}

          {/* Nút mở nhánh replies lazy-load (chỉ cho tầng 0 và tầng 1) */}
          {comment.depth < 2 && replyCount > 0 && !expanded && (
            <button
              type="button"
              onClick={() => setExpanded(true)}
              className="mt-1.5 ml-2 inline-flex items-center gap-1.5 text-xs font-semibold text-slate-600 hover:text-orange-600 transition-colors cursor-pointer"
            >
              <CornerDownRight className="w-3.5 h-3.5 text-slate-400" />
              <span>Xem {replyCount} câu trả lời</span>
            </button>
          )}
        </div>
      </div>

      {/* Nhánh con đã mở (tối đa 3 tầng: 0 -> 1 -> 2) */}
      {expanded && comment.depth < 2 && (
        <div
          className={`${
            comment.depth === 0 ? 'ml-8' : 'ml-7'
          } pl-3 border-l-2 border-slate-200/80 space-y-2.5`}
        >
          {repliesQuery.isLoading ? (
            <div className="flex items-center gap-1.5 text-xs text-slate-400 py-1">
              <Loader2 className="w-3.5 h-3.5 animate-spin" />
              <span>Đang tải...</span>
            </div>
          ) : (
            <>
              {replies.map((child) => (
                <CommentNode
                  key={child.id}
                  listingId={listingId}
                  sellerId={sellerId}
                  comment={child}
                  isLocked={isLocked}
                  onReplyCreated={(targetParentId) => {
                    if (targetParentId === comment.id) {
                      void repliesQuery.refetch();
                    }
                  }}
                  onMutated={() => void repliesQuery.refetch()}
                />
              ))}

              {repliesQuery.hasNextPage && (
                <button
                  type="button"
                  disabled={repliesQuery.isFetchingNextPage}
                  onClick={() => void repliesQuery.fetchNextPage()}
                  className="text-xs font-semibold text-orange-600 hover:text-orange-700 cursor-pointer disabled:opacity-50"
                >
                  {repliesQuery.isFetchingNextPage ? 'Đang tải...' : 'Xem thêm câu trả lời'}
                </button>
              )}
            </>
          )}
        </div>
      )}
    </div>
  );
}
