import { useChatRuntimeStore } from '../stores/chatRuntimeStore';
import { chatOutboxService } from '../service/chat/ChatOutboxService';

const sendText = (conversationId: string, content: string) =>
  chatOutboxService.sendText(conversationId, content);

export function useChatSocket() {
  const connection = useChatRuntimeStore(state => state.connection);
  const error = useChatRuntimeStore(state => state.error);

  return {
    connection,
    error,
    isConnected: connection === 'CONNECTED',
    sendText,
  };
}
