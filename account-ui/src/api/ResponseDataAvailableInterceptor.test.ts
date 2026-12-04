import axios, { type AxiosAdapter, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios';
import { describe, expect, it } from 'vitest';
import { registerResponseDataAvailableInterceptor } from './ResponseDataAvailableInterceptor';

const respond = (config: InternalAxiosRequestConfig, status: number, headers = {}): AxiosResponse => ({
    data: undefined,
    status,
    statusText: '',
    headers,
    config,
});

describe('ResponseDataAvailableInterceptor', () => {
    it('polls the poll-url until the data is available before resolving', async () => {
        const requested: string[] = [];
        let pollCount = 0;
        const adapter: AxiosAdapter = async (config) => {
            requested.push(`${config.method} ${config.baseURL}${config.url}`);
            if (config.url === '/api/v1/command/accounts/1/deposit') {
                return respond(config, 204, { 'poll-url': '/api/v1/accounts/1/revision/3' });
            }
            return respond(config, ++pollCount < 3 ? 204 : 200);
        };
        const client = axios.create({ baseURL: '/account-bff', adapter });
        registerResponseDataAvailableInterceptor(client, 1);

        await client.put('/api/v1/command/accounts/1/deposit', { amount: 10 });

        expect(pollCount).toBe(3);
        expect(requested.at(-1)).toBe('get /account-bff/api/v1/accounts/1/revision/3');
    });

    it('does not poll when there is no poll-url header', async () => {
        let requests = 0;
        const adapter: AxiosAdapter = async (config) => {
            requests++;
            return respond(config, 200);
        };
        const client = axios.create({ adapter });
        registerResponseDataAvailableInterceptor(client, 1);

        await client.get('/anything');

        expect(requests).toBe(1);
    });
});
