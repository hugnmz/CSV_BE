import { create } from 'zustand';
import type { Conversation } from '../types/chat.types';

export interface ActiveChat {
  conversation: Conversation;
  isMinimized: boolean;
}

interface ChatState {
  // Danh sách các cuộc trò chuyện đang hoạt động trên dock
  activeChats: ActiveChat[];

  // Getter tương thích ngược cho các component cũ
  activeConversation: Conversation | null;
  isChatBoxOpen: boolean;

  isDrawerOpen: boolean;
  unreadCount: number;

  openChat: (conversation: Conversation) => void;
  closeChat: (conversationId?: string) => void;
  minimizeChat: (conversationId: string) => void;
  restoreChat: (conversationId: string) => void;
  toggleMinimize: (conversationId: string) => void;
  closeAllChats: () => void;
  toggleDrawer: () => void;
  setDrawerOpen: (isOpen: boolean) => void;
  setUnreadCount: (count: number) => void;
  decrementUnread: () => void;
}

export const useChatStore = create<ChatState>((set) => ({
  activeChats: [],
  activeConversation: null,
  isChatBoxOpen: false,
  isDrawerOpen: false,
  unreadCount: 0,

  openChat: (conversation) =>
    set((state) => {
      const existingIndex = state.activeChats.findIndex(
        (c) => c.conversation.id === conversation.id
      );

      let newActiveChats: ActiveChat[];

      if (existingIndex !== -1) {
        // Cuộc trò chuyện đã tồn tại trong danh sách:
        // Đưa lên đầu và mở rộng (isMinimized: false)
        const updatedChat: ActiveChat = {
          conversation: {
            ...state.activeChats[existingIndex].conversation,
            ...conversation,
          },
          isMinimized: false,
        };
        const others = state.activeChats.filter(
          (c) => c.conversation.id !== conversation.id
        );
        newActiveChats = [updatedChat, ...others];
      } else {
        // Cuộc trò chuyện mới:
        const newChat: ActiveChat = {
          conversation,
          isMinimized: false,
        };

        // Nếu đã có 2 khung chat đang mở, tự động thu nhỏ khung cũ nhất để tránh chật màn hình
        const openChats = state.activeChats.filter((c) => !c.isMinimized);
        let adjustedOldChats = state.activeChats;

        if (openChats.length >= 2) {
          const oldestOpenId = openChats[openChats.length - 1].conversation.id;
          adjustedOldChats = state.activeChats.map((c) =>
            c.conversation.id === oldestOpenId ? { ...c, isMinimized: true } : c
          );
        }

        newActiveChats = [newChat, ...adjustedOldChats];
      }

      const active =
        newActiveChats.find((c) => !c.isMinimized)?.conversation ||
        newActiveChats[0]?.conversation ||
        null;

      return {
        activeChats: newActiveChats,
        activeConversation: active,
        isChatBoxOpen: newActiveChats.length > 0,
        isDrawerOpen: false, // Tự động đóng drawer nếu đang mở
      };
    }),

  closeChat: (conversationId) =>
    set((state) => {
      if (!conversationId) {
        const remaining = state.activeChats.slice(1);
        const active =
          remaining.find((c) => !c.isMinimized)?.conversation ||
          remaining[0]?.conversation ||
          null;
        return {
          activeChats: remaining,
          activeConversation: active,
          isChatBoxOpen: remaining.length > 0,
        };
      }

      const remaining = state.activeChats.filter(
        (c) => c.conversation.id !== conversationId
      );
      const active =
        remaining.find((c) => !c.isMinimized)?.conversation ||
        remaining[0]?.conversation ||
        null;

      return {
        activeChats: remaining,
        activeConversation: active,
        isChatBoxOpen: remaining.length > 0,
      };
    }),

  minimizeChat: (conversationId) =>
    set((state) => {
      const updated = state.activeChats.map((c) =>
        c.conversation.id === conversationId ? { ...c, isMinimized: true } : c
      );
      const active = updated.find((c) => !c.isMinimized)?.conversation || null;
      return {
        activeChats: updated,
        activeConversation: active,
      };
    }),

  restoreChat: (conversationId) =>
    set((state) => {
      const openChats = state.activeChats.filter(
        (c) => !c.isMinimized && c.conversation.id !== conversationId
      );
      let adjustedChats = state.activeChats;

      if (openChats.length >= 2) {
        const oldestOpenId = openChats[openChats.length - 1].conversation.id;
        adjustedChats = adjustedChats.map((c) =>
          c.conversation.id === oldestOpenId ? { ...c, isMinimized: true } : c
        );
      }

      const updated = adjustedChats.map((c) =>
        c.conversation.id === conversationId ? { ...c, isMinimized: false } : c
      );

      const target = updated.find((c) => c.conversation.id === conversationId);
      return {
        activeChats: updated,
        activeConversation: target?.conversation || null,
        isChatBoxOpen: true,
      };
    }),

  toggleMinimize: (conversationId) =>
    set((state) => {
      const target = state.activeChats.find((c) => c.conversation.id === conversationId);
      if (!target) return state;

      if (target.isMinimized) {
        const openChats = state.activeChats.filter(
          (c) => !c.isMinimized && c.conversation.id !== conversationId
        );
        let adjustedChats = state.activeChats;

        if (openChats.length >= 2) {
          const oldestOpenId = openChats[openChats.length - 1].conversation.id;
          adjustedChats = adjustedChats.map((c) =>
            c.conversation.id === oldestOpenId ? { ...c, isMinimized: true } : c
          );
        }

        const updated = adjustedChats.map((c) =>
          c.conversation.id === conversationId ? { ...c, isMinimized: false } : c
        );

        return {
          activeChats: updated,
          activeConversation: target.conversation,
          isChatBoxOpen: true,
        };
      } else {
        const updated = state.activeChats.map((c) =>
          c.conversation.id === conversationId ? { ...c, isMinimized: true } : c
        );
        const active = updated.find((c) => !c.isMinimized)?.conversation || null;
        return {
          activeChats: updated,
          activeConversation: active,
        };
      }
    }),

  closeAllChats: () =>
    set({
      activeChats: [],
      activeConversation: null,
      isChatBoxOpen: false,
    }),

  toggleDrawer: () =>
    set((state) => ({
      isDrawerOpen: !state.isDrawerOpen,
    })),

  setDrawerOpen: (isOpen) =>
    set({
      isDrawerOpen: isOpen,
    }),

  setUnreadCount: (count) =>
    set({
      unreadCount: Math.max(0, count),
    }),

  decrementUnread: () =>
    set((state) => ({
      unreadCount: Math.max(0, state.unreadCount - 1),
    })),
}));
