import { useChatRuntimeStore } from '../stores/chatRuntimeStore';
import { chatSyncService } from '../service/chat/ChatSyncService';
import { realtimeSession } from '../service/chat/RealtimeSession';

const sendText = (
    conversationId: string,
    content: string
) => chatSyncService.available
    ? chatSyncService.sendText(conversationId, content)
    : Promise.resolve(realtimeSession.sendText(conversationId, content));

export function useChatSocket() {
  const connection = useChatRuntimeStore(
      (state) => state.connection
  );

  const error = useChatRuntimeStore(
      (state) => state.error
  );

  return {
    connection,
    error,
    isConnected: connection === 'CONNECTED',
    sendText,
  };
}