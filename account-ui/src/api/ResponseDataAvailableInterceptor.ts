import type { AxiosInstance, AxiosResponse } from 'axios';

const POLL_DELAY_MS = 500;
const MAX_POLL_ATTEMPTS = 40;

const wait = (delay: number) => new Promise((resolve) => setTimeout(resolve, delay));

// The query service answers 204 until it has processed the revision, and 200 once the data is available.
const isStillWaiting = (response: AxiosResponse) => response.status === 204;

/**
 * Commands are eventually consistent: the account-command-service answers as soon as the event is stored,
 * but the read model (GraphQL) is updated a bit later. When a response contains a `poll-url` header,
 * this interceptor delays the response until the read model has caught up. Whoever awaits the
 * command can therefore refetch data right away and be sure to get fresh results.
 */
export function registerResponseDataAvailableInterceptor(client: AxiosInstance, delay = POLL_DELAY_MS): void {
    client.interceptors.response.use(async (response) => {
        const pollUrl = response.headers['poll-url'];
        if (pollUrl !== undefined) {
            for (let attempt = 0; attempt < MAX_POLL_ATTEMPTS; attempt++) {
                const status = await client.get(pollUrl);
                if (!isStillWaiting(status)) {
                    break;
                }
                await wait(delay);
            }
        }
        return response;
    });
}
