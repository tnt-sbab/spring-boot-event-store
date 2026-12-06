import { useQuery } from '@tanstack/react-query';
import { apiClient } from './apiClient';

export interface AccountEvent {
    name: string;
    occurredAt: string;
    revision: number;
    eventPayload: string;
}

// Raw event history from the event store via account-bff, used by the developer events panel.
// Pass enabled=false to postpone fetching until the events are actually needed.
export const useAccountEvents = (accountId: string, enabled = true) =>
    useQuery({
        queryKey: ['AccountEvents', accountId],
        queryFn: async () => (await apiClient.get<AccountEvent[]>(`/api/v1/account-events/${accountId}`)).data,
        enabled,
    });
