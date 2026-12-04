import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

export default defineConfig({
    plugins: [react(), tailwindcss()],
    server: {
        port: 3000,
        // Same origin as the UI in development, so no CORS setup is needed in account-bff.
        proxy: {
            '/account-bff': 'http://localhost:8888',
        },
    },
    test: {
        environment: 'node',
    },
});
