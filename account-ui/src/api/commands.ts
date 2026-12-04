import { useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './apiClient';

// Commands are sent to account-command-service via account-bff. The returned promise does not resolve until
// the interceptor has seen that the read model has caught up, so it is safe to refetch in onSuccess.

export const useOpenAccount = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: async () => (await apiClient.post<string>('/api/v1/command/accounts')).data,
        onSuccess: () => queryClient.invalidateQueries({ queryKey: ['Accounts'] }),
    });
};

type MoneyCommand = 'deposit' | 'withdraw';

export const useMoneyCommand = (accountId: string, command: MoneyCommand) => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: (amount: number) => apiClient.put(`/api/v1/command/accounts/${accountId}/${command}`, { amount }),
        onSuccess: () =>
            Promise.all([
                queryClient.invalidateQueries({ queryKey: ['Account'] }),
                queryClient.invalidateQueries({ queryKey: ['Accounts'] }),
                queryClient.invalidateQueries({ queryKey: ['AccountEvents', accountId] }),
            ]),
    });
};
