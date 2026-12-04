import { apiClient } from './apiClient';

// Used by the generated TanStack Query hooks (see codegen.yml). GraphQL is only used for reading data.
export const fetcher =
    <TData, TVariables>(query: string, variables?: TVariables, _options?: RequestInit['headers']) =>
    async (): Promise<TData> => {
        const { data } = await apiClient.post('/api/v1/graphql', { query, variables });

        if (data.errors) {
            throw new Error(data.errors[0].message);
        }

        return data.data;
    };
