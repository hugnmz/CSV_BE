export const chatKeys = {
    all: ['chat'] as const,

    account: (accountId: string) =>
        ['chat', accountId] as const,

    conversations: (accountId: string) =>
        ['chat', accountId, 'conversations'] as const,

    messages: (accountId: string, conversationId: string) =>
        ['chat', accountId, 'messages', conversationId] as const,
};