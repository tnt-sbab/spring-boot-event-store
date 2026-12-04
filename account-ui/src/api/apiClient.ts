import axios from 'axios';
import { registerResponseDataAvailableInterceptor } from './ResponseDataAvailableInterceptor';

// All requests go through account-bff. The `poll-url` header it returns is relative to `/account-bff`,
// so using baseURL here makes the polling requests end up at the right place too.
export const apiClient = axios.create({ baseURL: '/account-bff' });

registerResponseDataAvailableInterceptor(apiClient);
