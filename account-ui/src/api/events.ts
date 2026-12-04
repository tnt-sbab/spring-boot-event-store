import { useQuery } from '@tanstack/react-query';
import { apiClient } from './apiClient';

export interface AccountEvent {
    name: string;
    occurredAt: string;
    revision: number;
    eventPayload: string;
}

// The GraphQL schema has no transactions, so they are read from the event store via account-bff.
// Reading is done directly from the command side, so the list is always up to date.
export const useAccountEvents = (accountId: string) =>
    useQuery({
        queryKey: ['AccountEvents', accountId],
        queryFn: async () => (await apiClient.get<AccountEvent[]>(`/api/v1/account-events/${accountId}`)).data,
    });
