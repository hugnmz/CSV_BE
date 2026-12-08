import React from 'react';
import { useChatStore } from '../../stores/chatStore';
import { ChatWindow } from './ChatWindow';
import { MiniChatCapsule } from './MiniChatCapsule';

/**
 * ChatBoxModal đóng vai trò là ChatDock đa nhiệm phong cách Facebook Messenger:
 * - Hỗ trợ nhiều cuộc trò chuyện cùng lúc (multi-chat dock).
 * - Các cửa sổ chat mở rộng và các thanh capsule thu nhỏ được xếp thẳng hàng cạnh nhau (side-by-side).
 * - Tuyệt đối không đè lên nhau nhờ Flexbox layout tự nhiên (flex-row-reverse items-end gap-3).
 * - Mỗi cuộc trò chuyện là 1 thực thể biệt lập, không bị lẫn lộn nội dung giữa các người dùng.
 */
export const ChatBoxModal: React.FC = () => {
  const { activeChats, minimizeChat, restoreChat, closeChat } = useChatStore();

  if (!activeChats || activeChats.length === 0) {
    return null;
  }

  return (
    <div
      aria-label="Thanh trò chuyện đa nhiệm"
      className="fixed bottom-0 right-4 z-50 flex flex-row-reverse items-end gap-3 pointer-events-none max-w-[calc(100vw-2rem)] overflow-x-auto pb-4 pt-2 px-1"
    >
      {activeChats.map((chat) =>
        chat.isMinimized ? (
          <MiniChatCapsule
            key={chat.conversation.id}
            conversation={chat.conversation}
            onRestore={() => restoreChat(chat.conversation.id)}
            onClose={() => closeChat(chat.conversation.id)}
          />
        ) : (
          <ChatWindow
            key={chat.conversation.id}
            conversation={chat.conversation}
            onMinimize={() => minimizeChat(chat.conversation.id)}
            onClose={() => closeChat(chat.conversation.id)}
          />
        )
      )}
    </div>
  );
};
